package dev.velorium.render;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice.MappedView;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSampler;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import dev.velorium.Velorium;
import dev.velorium.glsl.PackProgram;
import dev.velorium.glsl.SharedMemory;
import dev.velorium.glsl.TranslatedUnit;
import dev.velorium.mixin.access.CommandEncoderAccessor;
import dev.velorium.mixin.access.GpuDeviceAccessor;
import dev.velorium.mixin.access.VulkanCommandEncoderAccessor;
import dev.velorium.pack.model.ProgramNames;
import dev.velorium.pack.model.ProgramStage;
import dev.velorium.pack.model.RenderStage;
import dev.velorium.pack.model.TargetName;
import dev.velorium.pack.model.TextureStage;
import dev.velorium.pack.source.OpenedPack;
import dev.velorium.pack.target.SamplerPlan;
import dev.velorium.pack.target.TargetSchedule;
import dev.velorium.pack.texture.CustomImages;
import dev.velorium.render.storage.GpuRecording;
import dev.velorium.render.storage.StorageBuffers;
import dev.velorium.render.storage.StorageImages;
import dev.velorium.uniform.ClipSpace;
import dev.velorium.uniform.UniformCatalog;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.Shaderc;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.vulkan.KHRPushDescriptor;
import org.lwjgl.vulkan.KHRSynchronization2;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkBufferCreateInfo;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkComputePipelineCreateInfo;
import org.lwjgl.vulkan.VkDependencyInfo;
import org.lwjgl.vulkan.VkDescriptorBufferInfo;
import org.lwjgl.vulkan.VkDescriptorImageInfo;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkMemoryBarrier2;
import org.lwjgl.vulkan.VkPipelineLayoutCreateInfo;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkWriteDescriptorSet;
import org.lwjgl.vulkan.VkMemoryBarrier2.Buffer;

final class PackCompute implements AutoCloseable {
   private static final int SHADERC_VULKAN_1_2 = 4202496;
   private static final int SHADERC_COMPUTE = 2;
   private static final String MODULE_CACHE_STAGE = "COMPUTE/shaderc-opt2-vulkan1.2";
   private static final int PUSH_DESCRIPTORS = 32;
   private static final Pattern COLOUR_IMAGE = Pattern.compile("\\bcolorimg(\\d+)\\b");
   private final List<PackCompute.Pass> passes;
   private final List<PackCompute.Pass> setupPasses;
   private final Map<String, List<PackCompute.Pass>> chained;
   private final Map<String, List<PackCompute.Pass>> alone;
   private final Set<Integer> storageTargets;
   private boolean announced;
   private boolean setupRan;
   private final Set<String> announcedChains = new LinkedHashSet<>();

   private PackCompute(
      List<PackCompute.Pass> passes,
      List<PackCompute.Pass> setupPasses,
      Map<String, List<PackCompute.Pass>> chained,
      Map<String, List<PackCompute.Pass>> alone,
      Set<Integer> storageTargets
   ) {
      this.passes = List.copyOf(passes);
      this.setupPasses = List.copyOf(setupPasses);
      this.chained = Map.copyOf(chained);
      this.alone = Map.copyOf(alone);
      this.storageTargets = Set.copyOf(storageTargets);
   }

   static PackCompute none() {
      return new PackCompute(List.of(), List.of(), Map.of(), Map.of(), Set.of());
   }

   Set<Integer> storageTargets() {
      return this.storageTargets;
   }

   boolean hangsOff(String program) {
      return this.chained.containsKey(program);
   }

   boolean readsCenterDepth() {
      return readsCenterDepth(this.chained) || readsCenterDepth(this.alone);
   }

   private static boolean readsCenterDepth(Map<String, List<PackCompute.Pass>> computes) {
      for (List<PackCompute.Pass> passes : computes.values()) {
         for (PackCompute.Pass pass : passes) {
            for (TranslatedUnit.Uniform sampler : pass.compute.loaded().program().samplers()) {
               if (sampler.name().equals(SamplerPlan.centerDepth())) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   static PackCompute load(
      OpenedPack pack,
      String place,
      List<String> computes,
      int load,
      UniformCatalog shadowCatalog,
      UniformCatalog chainCatalog,
      Set<String> running,
      Set<String> passing
   ) {
      List<PackCompute.Pass> passes = new ArrayList<>();
      List<PackCompute.Pass> setupPasses = new ArrayList<>();
      Map<String, List<PackCompute.Pass>> chained = new LinkedHashMap<>();
      Map<String, List<PackCompute.Pass>> alone = new LinkedHashMap<>();
      Set<Integer> storageTargets = new LinkedHashSet<>();

      for (String name : computes) {
         boolean shadow = ProgramNames.shadowComposite(ProgramNames.familyOf(name));
         boolean isSetup = "setup".equals(ProgramNames.familyOf(name));
         Optional<String> base = ProgramNames.computeBase(name);
         if (shadow || isSetup || !base.isEmpty()) {
            boolean standalone = !shadow && !isSetup && passing.contains(base.get());
            if (!shadow && !isSetup && !standalone && !running.contains(base.get())) {
               Velorium.logger()
                  .warn("compute {} is not dispatched: nothing of this chain runs {}, and the plan's notes say what took it out", name, base.get());
            } else {
               String path = place.isEmpty() ? name : place + "/" + name;

               try {
                  Optional<PackProgram.Compute> compute = PackProgram.loadCompute(pack, path);
                  if (!compute.isEmpty()) {
                     List<String> unusable = StorageImages.unusableViews(
                        compute.get().loaded().program().samplers().stream().map(TranslatedUnit.Uniform::name).toList()
                     );
                     if (!unusable.isEmpty()) {
                        Velorium.logger()
                           .warn("compute {} is not dispatched: it reads {} through a view this device cannot sample and store in that format", path, unusable);
                     } else {
                        List<String> unread = compute.get().unresolved();
                        if (!unread.isEmpty()) {
                           Velorium.logger().info("compute {} reads no number for {}, so that directive counts as absent", path, String.join(", ", unread));
                        }

                        if (!compute.get().sized()) {
                           Velorium.logger()
                              .warn(
                                 "compute {} is not dispatched: it leaves its work group count to the engine and writes its local size as something other than a number, so how much work it asks for cannot be read",
                                 path
                              );
                        } else {
                           PackCompute.Pass pass = new PackCompute.Pass(
                              compute.get(), shadow ? shadowCatalog : chainCatalog, load, path, shadow ? null : (isSetup ? "setup" : base.get())
                           );
                           if (shadow) {
                              passes.add(pass);
                              Velorium.logger().info("Loaded shadow compute {} ({})", path, sizing(compute.get()));
                           } else if (isSetup) {
                              setupPasses.add(pass);
                              storageTargets.addAll(colourImagesOf(compute.get()));
                              Velorium.logger().info("Loaded setup compute {} ({})", path, sizing(compute.get()));
                           } else if (standalone) {
                              alone.computeIfAbsent(base.get(), var0x -> new ArrayList<>()).add(pass);
                              storageTargets.addAll(colourImagesOf(compute.get()));
                              Velorium.logger()
                                 .info(
                                    "Loaded compute {} at the moment of {}, which draws nothing here ({})",
                                    new Object[]{path, base.get(), sizing(compute.get())}
                                 );
                           } else {
                              chained.computeIfAbsent(base.get(), var0x -> new ArrayList<>()).add(pass);
                              storageTargets.addAll(colourImagesOf(compute.get()));
                              Velorium.logger().info("Loaded compute {} before {} ({})", new Object[]{path, base.get(), sizing(compute.get())});
                           }

                           List<String> defaulted = compute.get().loaded().samplers().defaulted();
                           if (!defaulted.isEmpty()) {
                              Velorium.logger()
                                 .info("{} reads {} by default under {}", new Object[]{path, TargetName.canonical(0), String.join(", ", defaulted)});
                           }
                        }
                     }
                  }
               } catch (RuntimeException | IOException var25) {
                  Velorium.logger().warn("compute {} could not be translated: {}", path, var25.toString());
               }
            }
         }
      }

      setupPasses.sort(
         Comparator.<PackCompute.Pass, Integer>comparing(p -> ProgramNames.parse(p.name).map(ProgramNames.ProgramName::slot).orElse(0))
            .thenComparing(passx -> ProgramNames.computeLetter(passx.name))
      );
      chained.values().forEach(list -> list.sort(Comparator.comparing(passx -> ProgramNames.computeLetter(passx.name))));
      alone.values().forEach(list -> list.sort(Comparator.comparing(passx -> ProgramNames.computeLetter(passx.name))));
      return new PackCompute(passes, setupPasses, chained, alone, storageTargets);
   }

   private static Set<Integer> colourImagesOf(PackProgram.Compute compute) {
      Set<Integer> indices = new LinkedHashSet<>();
      TranslatedUnit unit = compute.loaded().program().stages().get(ProgramStage.COMPUTE);
      if (unit == null) {
         return indices;
      } else {
         Matcher matcher = COLOUR_IMAGE.matcher(unit.text());

         while (matcher.find()) {
            indices.add(Integer.parseInt(matcher.group(1)));
         }

         return indices;
      }
   }

   void dispatchBefore(
      String program,
      CommandEncoder encoder,
      GpuDevice device,
      PackValues values,
      ColorTargets targets,
      TargetSchedule.Bound step,
      GpuTextureView depth,
      GpuTextureView distant,
      int width,
      int height
   ) {
      this.dispatchChain(this.chained.get(program), program, encoder, device, values, targets, step, depth, distant, width, height);
   }

   void dispatchAlone(
      String program,
      CommandEncoder encoder,
      GpuDevice device,
      PackValues values,
      ColorTargets targets,
      TargetSchedule.Bound step,
      GpuTextureView depth,
      GpuTextureView distant,
      int width,
      int height
   ) {
      this.dispatchChain(this.alone.get(program), program, encoder, device, values, targets, step, depth, distant, width, height);
   }

   Set<String> standingAlone() {
      return this.alone.keySet();
   }

   private void dispatchChain(
      List<PackCompute.Pass> attached,
      String program,
      CommandEncoder encoder,
      GpuDevice device,
      PackValues values,
      ColorTargets targets,
      TargetSchedule.Bound step,
      GpuTextureView depth,
      GpuTextureView distant,
      int width,
      int height
   ) {
      if (attached != null && !attached.isEmpty()) {
         GeometryHold.flush(() -> "the compute dispatch at " + program);
         GpuRecording.endPass(encoder);
         VulkanCommandEncoder recorder = recorder(encoder);
         VulkanDevice vulkan = vulkan(device);
         if (recorder != null && vulkan != null) {
            VkCommandBuffer commands = ((VulkanCommandEncoderAccessor)recorder).velorium$commandBuffer();
            MemoryStack stack = MemoryStack.stackPush();

            try {
               beforeChainCompute(commands, stack);
            } catch (Throwable var21) {
               if (stack != null) {
                  try {
                     stack.close();
                  } catch (Throwable var19) {
                     var21.addSuppressed(var19);
                  }
               }

               throw var21;
            }

            if (stack != null) {
               stack.close();
            }

            for (PackCompute.Pass pass : attached) {
               try {
                  pass.dispatch(vulkan, recorder, commands, values, targets, width, height, step, depth, distant);
               } catch (GpuDeviceLossException var22) {
                  throw var22;
               } catch (RuntimeException var23) {
                  if (pass.failed.add(var23.toString())) {
                     Velorium.logger().warn("compute {} failed: {}", pass.path, var23.toString());
                  }
               }
            }

            stack = MemoryStack.stackPush();

            try {
               afterChainCompute(commands, stack);
            } catch (Throwable var20) {
               if (stack != null) {
                  try {
                     stack.close();
                  } catch (Throwable var18) {
                     var20.addSuppressed(var18);
                  }
               }

               throw var20;
            }

            if (stack != null) {
               stack.close();
            }

            if (this.announcedChains.add(program)) {
               Velorium.logger().info("Dispatched {} compute pass(es) at {}", attached.size(), program);
            }
         }
      }
   }

   void dispatch(PackValues values, ColorTargets targets) {
      if ((!this.passes.isEmpty() || !this.setupPasses.isEmpty()) && targets.usable()) {
         GpuDevice device = RenderSystem.tryGetDevice();
         if (device != null) {
            CommandEncoder encoder = device.createCommandEncoder();
            GeometryHold.flush(() -> "the shadow compute dispatch");
            GpuRecording.endPass(encoder);
            VulkanCommandEncoder recorder = recorder(encoder);
            VulkanDevice vulkan = vulkan(device);
            if (recorder != null && vulkan != null) {
               VkCommandBuffer commands = ((VulkanCommandEncoderAccessor)recorder).velorium$commandBuffer();
               values.convention(ClipSpace.FORWARD);
               values.modelView(null, null);
               values.projection(null);
               values.passColour(null);
               values.renderStage(RenderStage.NONE);
               MemoryStack stack = MemoryStack.stackPush();

               try {
                  afterShadowGeometry(commands, stack);
               } catch (Throwable var20) {
                  if (stack != null) {
                     try {
                        stack.close();
                     } catch (Throwable var17) {
                        var20.addSuppressed(var17);
                     }
                  }

                  throw var20;
               }

               if (stack != null) {
                  stack.close();
               }

               Minecraft minecraft = Minecraft.getInstance();
               RenderTarget main = minecraft == null ? null : minecraft.gameRenderer.mainRenderTarget();
               int width = main == null ? 0 : main.width;
               int height = main == null ? 0 : main.height;
               if (!this.setupRan && !this.setupPasses.isEmpty()) {
                  this.setupRan = true;

                  for (PackCompute.Pass pass : this.setupPasses) {
                     try {
                        pass.dispatch(vulkan, recorder, commands, values, targets, width, height, null, null, null);
                     } catch (GpuDeviceLossException var23) {
                        throw var23;
                     } catch (RuntimeException var24) {
                        if (pass.failed.add(var24.toString())) {
                           Velorium.logger().warn("setup compute {} failed: {}", pass.path, var24.toString());
                        }
                     }
                  }

                  MemoryStack stackx = MemoryStack.stackPush();

                  try {
                     afterChainCompute(commands, stackx);
                  } catch (Throwable var19) {
                     if (stackx != null) {
                        try {
                           stackx.close();
                        } catch (Throwable var16) {
                           var19.addSuppressed(var16);
                        }
                     }

                     throw var19;
                  }

                  if (stackx != null) {
                     stackx.close();
                  }

                  Velorium.logger().info("Dispatched {} setup compute pass(es)", this.setupPasses.size());
               }

               for (PackCompute.Pass pass : this.passes) {
                  try {
                     pass.dispatch(vulkan, recorder, commands, values, targets, width, height, null, null, null);
                  } catch (GpuDeviceLossException var21) {
                     throw var21;
                  } catch (RuntimeException var22) {
                     if (pass.failed.add(var22.toString())) {
                        Velorium.logger().warn("shadow compute {} failed: {}", pass.path, var22.toString());
                     }
                  }
               }

               MemoryStack stackx = MemoryStack.stackPush();

               try {
                  afterCompute(commands, stackx);
               } catch (Throwable var18) {
                  if (stackx != null) {
                     try {
                        stackx.close();
                     } catch (Throwable var15) {
                        var18.addSuppressed(var15);
                     }
                  }

                  throw var18;
               }

               if (stackx != null) {
                  stackx.close();
               }

               if (!this.announced) {
                  this.announced = true;
                  Velorium.logger().info("Dispatched {} shadow compute pass(es) at the head of the frame", this.passes.size());
               }
            }
         }
      }
   }

   @Override
   public void close() {
      this.passes.forEach(PackCompute.Pass::close);
      this.setupPasses.forEach(PackCompute.Pass::close);
      this.chained.values().forEach(list -> list.forEach(PackCompute.Pass::close));
      this.alone.values().forEach(list -> list.forEach(PackCompute.Pass::close));
   }

   private static VulkanCommandEncoder recorder(CommandEncoder encoder) {
      return ((CommandEncoderAccessor)encoder).velorium$backend() instanceof VulkanCommandEncoder vulkan ? vulkan : null;
   }

   private static VulkanDevice vulkan(GpuDevice device) {
      return ((GpuDeviceAccessor)device).velorium$backend() instanceof VulkanDevice found ? found : null;
   }

   private static String sizing(PackProgram.Compute compute) {
      if (compute.fixed()) {
         return compute.groupsX() + "x" + compute.groupsY() + "x" + compute.groupsZ() + " groups";
      } else {
         String covered = compute.relative() ? compute.renderX() + " by " + compute.renderY() + " of the screen" : "the whole screen";
         return covered + ", " + compute.localX() + "x" + compute.localY() + " pixels to a group";
      }
   }

   private static GpuTextureView engineView(ColorTargets targets, String name) {
      ShadowTargets shadow = targets.shadow();

      return switch (name) {
         case "noisetex" -> targets.noise();
         case "shadowtex0", "shadowtex0HW" -> orWhite(targets, shadow == null ? null : shadow.depth());
         case "shadowtex1", "shadowtex1HW" -> orWhite(targets, shadow == null ? null : shadow.depthWithoutTranslucents());
         default -> SamplerPlan.isShadowColour(name) ? orWhite(targets, shadow == null ? null : shadow.colour(SamplerPlan.shadowColour(name))) : null;
      };
   }

   private static GpuTextureView orWhite(ColorTargets targets, GpuTextureView view) {
      return view == null ? targets.white() : view;
   }

   private static long samplerFor(ColorTargets targets, SamplerPlan samplers, String name) {
      boolean noise = "noisetex".equals(name);
      FilterMode var10000;
      if (noise) {
         var10000 = FilterMode.LINEAR;
      } else {
         switch (samplers.binding(name).kind()) {
            case SHADOW_COLOUR:
               var10000 = FilterMode.LINEAR;
               break;
            case SHADOW_DEPTH:
               var10000 = targets.shadow().depthFilter(samplers.withoutTranslucents(name));
               break;
            default:
               var10000 = PackPass.customImageFilter(name);
         }
      }

      FilterMode filter = var10000;
      boolean mipmaps = !noise
         && (
            samplers.binding(name).kind() == SamplerPlan.Kind.SHADOW_DEPTH && targets.shadow().depthMipmapped(samplers.withoutTranslucents(name))
               || samplers.binding(name).kind() == SamplerPlan.Kind.SHADOW_COLOUR && targets.shadow().colourMipmapped(samplers.binding(name).index())
         );
      return ((VulkanGpuSampler)PackPass.sampler(noise, filter, mipmaps)).vkSampler();
   }

   private static void afterShadowGeometry(VkCommandBuffer commands, MemoryStack stack) {
      shaderBarrier(commands, stack, 34816L, 25769803776L, 2048L, 30064771072L);
   }

   private static void afterCompute(VkCommandBuffer commands, MemoryStack stack) {
      shaderBarrier(commands, stack, 2048L, 17179869184L, 34816L, 30064771072L);
   }

   private static void beforeChainCompute(VkCommandBuffer commands, MemoryStack stack) {
      shaderBarrier(commands, stack, 32768L, 17179869440L, 2048L, 30064771072L);
   }

   private static void afterChainCompute(VkCommandBuffer commands, MemoryStack stack) {
      shaderBarrier(commands, stack, 2048L, 17179869184L, 34816L, 12884902272L);
   }

   private static void shaderBarrier(VkCommandBuffer commands, MemoryStack stack, long srcStage, long srcAccess, long dstStage, long dstAccess) {
      Buffer barrier = VkMemoryBarrier2.calloc(1, stack).sType$Default();
      barrier.srcStageMask(srcStage);
      barrier.srcAccessMask(srcAccess);
      barrier.dstStageMask(dstStage);
      barrier.dstAccessMask(dstAccess);
      VkDependencyInfo dependency = VkDependencyInfo.calloc(stack).sType$Default();
      dependency.pMemoryBarriers(barrier);
      KHRSynchronization2.vkCmdPipelineBarrier2KHR(commands, dependency);
   }

   private static final class Pass {
      private final PackProgram.Compute compute;
      private final PackUniforms uniforms;
      private final String path;
      private final String name;
      private final String program;
      private final TextureStage textureStage;
      private final String label;
      private final Set<String> failed = new LinkedHashSet<>();
      private MappableRingBuffer block;
      private long shaderModule;
      private long setLayout;
      private boolean allocatedSets;
      private long pipelineLayout;
      private long pipeline;
      private List<ComputeShader.Binding> entries = List.of();
      private boolean compiled;
      private long sharedBytes;
      private long sharedBuffer;
      private long sharedAllocation;

      private Pass(PackProgram.Compute compute, UniformCatalog catalog, int load, String path, String program) {
         this.compute = compute;
         this.path = path;
         this.name = path.substring(path.lastIndexOf(47) + 1);
         this.program = program;
         this.textureStage = program == null ? TextureStage.SHADOWCOMP : TextureStage.of(program).orElse(null);
         this.label = "pack/" + load + "/" + path + "/compute";
         this.uniforms = new PackUniforms(compute.loaded().program().uniforms(), catalog);
      }

      private void dispatch(
         VulkanDevice vulkan,
         VulkanCommandEncoder recorder,
         VkCommandBuffer commands,
         PackValues values,
         ColorTargets targets,
         int width,
         int height,
         TargetSchedule.Bound step,
         GpuTextureView depth,
         GpuTextureView distant
      ) {
         if (!this.compiled) {
            this.compile(vulkan);
         }

         if (this.pipeline != 0L) {
            this.writeBlock(values);
            MemoryStack stack = MemoryStack.stackPush();

            try {
               PackCompute.shaderBarrier(commands, stack, 2048L, 17179869248L, 2048L, 30064771104L);
               VK12.vkCmdBindPipeline(commands, 1, this.pipeline);
               this.pushDescriptors(recorder, commands, stack, targets, step, depth, distant);
               int[] groups = this.compute.groupsAt(width, height);
               VK12.vkCmdDispatch(commands, groups[0], groups[1], groups[2]);
            } catch (Throwable var15) {
               if (stack != null) {
                  try {
                     stack.close();
                  } catch (Throwable var14) {
                     var15.addSuppressed(var14);
                  }
               }

               throw var15;
            }

            if (stack != null) {
               stack.close();
            }

            if (this.block != null) {
               this.block.rotate();
            }
         }
      }

      private void compile(VulkanDevice vulkan) {
         this.compiled = true;
         TranslatedUnit unit = this.compute.loaded().program().stages().get(ProgramStage.COMPUTE);
         if (unit != null) {
            ComputeShader.Compiled compiled;
            try {
               compiled = ComputeShader.build(
                  vulkan, this.label, this.sharedMemory(unit.text()), "COMPUTE/shaderc-opt2-vulkan1.2", PackCompute.Pass::compileSpirv
               );
            } catch (GpuDeviceLossException var8) {
               throw var8;
            } catch (Exception var9) {
               Velorium.logger().warn("compute {} SPIR-V failed: {}", this.path, var9.toString());
               return;
            }

            if (compiled != null) {
               this.shaderModule = compiled.module();
               this.entries = compiled.entries();
               if (this.entries.size() > 32) {
                  Velorium.logger()
                     .warn(
                        "compute {} pushes {} descriptors in one set, past the {} a device commonly allows at once",
                        new Object[]{this.path, this.entries.size(), 32}
                     );
               }

               try {
                  MemoryStack stack = MemoryStack.stackPush();

                  try {
                     this.createLayout(vulkan, stack);
                     this.createPipeline(vulkan, stack);
                     this.createSharedBuffer(vulkan, stack);
                  } catch (Throwable var10) {
                     if (stack != null) {
                        try {
                           stack.close();
                        } catch (Throwable var7) {
                           var10.addSuppressed(var7);
                        }
                     }

                     throw var10;
                  }

                  if (stack != null) {
                     stack.close();
                  }
               } catch (GpuDeviceLossException var11) {
                  throw var11;
               } catch (RuntimeException var12) {
                  this.destroy(vulkan);
                  Velorium.logger().warn("compute {} pipeline failed: {}", this.path, var12.toString());
               }

               if (this.pipeline != 0L) {
                  Velorium.logger().info("Compiled compute {} ({})", this.path, PackCompute.sizing(this.compute));
               }
            }
         }
      }

      private String sharedMemory(String translated) {
         if (SharedMemory.moltenVk() && SharedMemory.mentioned(translated)) {
            String preprocessed = preprocess(translated);
            if (preprocessed == null) {
               return translated;
            } else {
               SharedMemory.Reading reading = SharedMemory.read(preprocessed);
               if (reading.unread() != null) {
                  Velorium.logger()
                     .warn(
                        "compute {} declares shared memory this engine cannot size, {}, so it keeps its threadgroup memory on Metal",
                        this.path,
                        reading.unread()
                     );
                  return translated;
               } else if (!reading.over()) {
                  return translated;
               } else if (this.compute.groupsX() == 1 && this.compute.groupsY() == 1 && this.compute.groupsZ() == 1) {
                  this.sharedBytes = reading.bufferBytes();
                  Velorium.logger()
                     .info(
                        "compute {} asks Metal for {} bytes of threadgroup memory, past the {} it allows, so its shared variables are served from a storage buffer of {} bytes",
                        new Object[]{this.path, reading.threadgroupBytes(), 32768L, this.sharedBytes}
                     );
                  return reading.moved();
               } else {
                  Velorium.logger()
                     .warn(
                        "compute {} asks Metal for {} bytes of threadgroup memory, past the {} it allows, and does not dispatch a single work group, where one buffer would not be the memory each group has of its own, so Metal refuses it",
                        new Object[]{this.path, reading.threadgroupBytes(), 32768L}
                     );
                  return translated;
               }
            }
         } else {
            return translated;
         }
      }

      private static ByteBuffer compileSpirv(String source) {
         long compiler = Shaderc.shaderc_compiler_initialize();
         long options = compileOptions();
         ByteBuffer sourceBuffer = MemoryUtil.memUTF8(source, false);
         ByteBuffer filename = MemoryUtil.memUTF8("shadowcomp.csh");
         ByteBuffer entry = MemoryUtil.memUTF8("main");
         long result = 0L;

         ByteBuffer spirv;
         try {
            result = Shaderc.shaderc_compile_into_spv(compiler, sourceBuffer, 2, filename, entry, options);
            int status = Shaderc.shaderc_result_get_compilation_status(result);
            if (status == 0) {
               spirv = Shaderc.shaderc_result_get_bytes(result);
               ByteBuffer copy = MemoryUtil.memCalloc(spirv.remaining());
               MemoryUtil.memCopy(spirv, copy);
               return copy;
            }

            Velorium.logger().warn("compute shaderc: {}", Shaderc.shaderc_result_get_error_message(result));
            spirv = null;
         } finally {
            if (result != 0L) {
               Shaderc.shaderc_result_release(result);
            }

            MemoryUtil.memFree(entry);
            MemoryUtil.memFree(filename);
            MemoryUtil.memFree(sourceBuffer);
            Shaderc.shaderc_compile_options_release(options);
            Shaderc.shaderc_compiler_release(compiler);
         }

         return spirv;
      }

      private static long compileOptions() {
         long options = Shaderc.shaderc_compile_options_initialize();
         Shaderc.shaderc_compile_options_set_target_env(options, 0, 4202496);
         Shaderc.shaderc_compile_options_set_auto_bind_uniforms(options, true);
         Shaderc.shaderc_compile_options_set_auto_map_locations(options, true);
         Shaderc.shaderc_compile_options_set_generate_debug_info(options);
         Shaderc.shaderc_compile_options_set_optimization_level(options, 2);
         return options;
      }

      private static String preprocess(String source) {
         long compiler = Shaderc.shaderc_compiler_initialize();
         long options = compileOptions();
         ByteBuffer sourceBuffer = MemoryUtil.memUTF8(source, false);
         ByteBuffer filename = MemoryUtil.memUTF8("shadowcomp.csh");
         ByteBuffer entry = MemoryUtil.memUTF8("main");
         long result = 0L;

         String var11;
         try {
            result = Shaderc.shaderc_compile_into_preprocessed_text(compiler, sourceBuffer, 2, filename, entry, options);
            if (result == 0L) {
               return null;
            }

            ByteBuffer bytes = Shaderc.shaderc_result_get_bytes(result);
            if (Shaderc.shaderc_result_get_compilation_status(result) != 0 || bytes == null) {
               return null;
            }

            var11 = StandardCharsets.UTF_8.decode(bytes).toString();
         } finally {
            if (result != 0L) {
               Shaderc.shaderc_result_release(result);
            }

            MemoryUtil.memFree(entry);
            MemoryUtil.memFree(filename);
            MemoryUtil.memFree(sourceBuffer);
            Shaderc.shaderc_compile_options_release(options);
            Shaderc.shaderc_compiler_release(compiler);
         }

         return var11;
      }

      private void createSharedBuffer(VulkanDevice vulkan, MemoryStack stack) {
         if (this.sharedBytes > 0L) {
            VkBufferCreateInfo bufferInfo = VkBufferCreateInfo.calloc(stack).sType$Default();
            bufferInfo.size(this.sharedBytes);
            bufferInfo.usage(32);
            bufferInfo.sharingMode(0);
            VmaAllocationCreateInfo allocationInfo = VmaAllocationCreateInfo.calloc(stack);
            allocationInfo.usage(8);
            LongBuffer bufferPtr = stack.callocLong(1);
            PointerBuffer allocationPtr = stack.callocPointer(1);
            VulkanUtils.crashIfFailure(
               vulkan, Vma.vmaCreateBuffer(vulkan.vma(), bufferInfo, allocationInfo, bufferPtr, allocationPtr, null), "compute shared memory"
            );
            this.sharedBuffer = bufferPtr.get(0);
            this.sharedAllocation = allocationPtr.get(0);
         }
      }

      private boolean servesShared(String name) {
         return this.sharedBytes > 0L && "OfSharedMemory".equals(name);
      }

      private void createLayout(VulkanDevice vulkan, MemoryStack stack) {
         int count = Math.max(1, this.entries.size());
         org.lwjgl.vulkan.VkDescriptorSetLayoutBinding.Buffer bindings = VkDescriptorSetLayoutBinding.calloc(this.entries.isEmpty() ? 0 : count, stack);

         for (int i = 0; i < this.entries.size(); i++) {
            ComputeShader.Binding entry = this.entries.get(i);
            boolean storage = CustomImages.storage(entry.name())
               || StorageImages.storageBinding(entry.name())
               || PackCompute.COLOUR_IMAGE.matcher(entry.name()).matches();
            int type;
            if (entry.buffer()) {
               type = !StorageBuffers.named(entry.name()) && !this.servesShared(entry.name()) ? 6 : 7;
            } else {
               type = storage ? 3 : 1;
            }

            ((VkDescriptorSetLayoutBinding)bindings.get(i)).binding(i).descriptorType(type).descriptorCount(1).stageFlags(32);
         }

         VkDescriptorSetLayoutCreateInfo layoutInfo = VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default().flags(1).pBindings(bindings);
         this.allocatedSets = WideSamplerSets.dropPush(layoutInfo, this.label);
         LongBuffer layoutPtr = stack.callocLong(1);
         VulkanUtils.crashIfFailure(vulkan, VK12.vkCreateDescriptorSetLayout(vulkan.vkDevice(), layoutInfo, null, layoutPtr), "compute set layout");
         this.setLayout = layoutPtr.get(0);
         LongBuffer setLayouts = stack.callocLong(1).put(0, this.setLayout);
         VkPipelineLayoutCreateInfo pipelineLayoutInfo = VkPipelineLayoutCreateInfo.calloc(stack).sType$Default().pSetLayouts(setLayouts);
         LongBuffer pipelineLayoutPtr = stack.callocLong(1);
         VulkanUtils.crashIfFailure(
            vulkan, VK12.vkCreatePipelineLayout(vulkan.vkDevice(), pipelineLayoutInfo, null, pipelineLayoutPtr), "compute pipeline layout"
         );
         this.pipelineLayout = pipelineLayoutPtr.get(0);
      }

      private void createPipeline(VulkanDevice vulkan, MemoryStack stack) {
         VkPipelineShaderStageCreateInfo stage = VkPipelineShaderStageCreateInfo.calloc(stack).sType$Default();
         stage.stage(32);
         stage.module(this.shaderModule);
         stage.pName(stack.UTF8("main"));
         VkComputePipelineCreateInfo pipelineInfo = VkComputePipelineCreateInfo.calloc(stack).sType$Default();
         pipelineInfo.stage(stage);
         pipelineInfo.layout(this.pipelineLayout);
         org.lwjgl.vulkan.VkComputePipelineCreateInfo.Buffer infos = VkComputePipelineCreateInfo.calloc(1, stack);
         infos.put(0, pipelineInfo);
         LongBuffer pipelinePtr = stack.callocLong(1);
         VulkanUtils.crashIfFailure(vulkan, VK12.vkCreateComputePipelines(vulkan.vkDevice(), 0L, infos, null, pipelinePtr), "compute pipeline");
         this.pipeline = pipelinePtr.get(0);
      }

      private void writeBlock(PackValues values) {
         int bytes = Math.max(16, this.uniforms.size());
         if (this.block == null) {
            this.block = new MappableRingBuffer(() -> "velorium shadowcomp " + this.path, 130, bytes);
         }

         MappedView view = this.block.currentBuffer().map(false, true);

         try {
            ByteBuffer data = view.data();
            data.position(0);
            this.uniforms.write(Std140Builder.intoBuffer(data), values.world());
         } catch (Throwable var7) {
            if (view != null) {
               try {
                  view.close();
               } catch (Throwable var6) {
                  var7.addSuppressed(var6);
               }
            }

            throw var7;
         }

         if (view != null) {
            view.close();
         }
      }

      private void pushDescriptors(
         VulkanCommandEncoder recorder,
         VkCommandBuffer commands,
         MemoryStack stack,
         ColorTargets targets,
         TargetSchedule.Bound step,
         GpuTextureView depth,
         GpuTextureView distant
      ) {
         if (!this.entries.isEmpty()) {
            org.lwjgl.vulkan.VkWriteDescriptorSet.Buffer writes = VkWriteDescriptorSet.calloc(this.entries.size(), stack);
            int i = 0;

            ComputeShader.Binding entry;
            while (true) {
               if (i >= this.entries.size()) {
                  if (this.allocatedSets) {
                     WideSamplerSets.bind(recorder, commands, 1, this.pipelineLayout, 0, this.setLayout, writes);
                     return;
                  }

                  KHRPushDescriptor.vkCmdPushDescriptorSetKHR(commands, 1, this.pipelineLayout, 0, writes);
                  return;
               }

               entry = this.entries.get(i);
               VkWriteDescriptorSet write = ((VkWriteDescriptorSet)writes.get(i)).sType$Default();
               write.dstBinding(i);
               write.dstArrayElement(0);
               write.descriptorCount(1);
               if (entry.buffer()) {
                  if (this.servesShared(entry.name())) {
                     org.lwjgl.vulkan.VkDescriptorBufferInfo.Buffer bufferInfo = VkDescriptorBufferInfo.calloc(1, stack);
                     bufferInfo.buffer(this.sharedBuffer);
                     bufferInfo.offset(0L);
                     bufferInfo.range(this.sharedBytes);
                     write.descriptorType(7);
                     write.pBufferInfo(bufferInfo);
                  } else if (StorageBuffers.named(entry.name())) {
                     StorageBuffers.Bound bound = StorageBuffers.bound(entry.name());
                     if (bound == null) {
                        throw new IllegalStateException("Missing storage buffer " + entry.name());
                     }

                     org.lwjgl.vulkan.VkDescriptorBufferInfo.Buffer bufferInfo = VkDescriptorBufferInfo.calloc(1, stack);
                     bufferInfo.buffer(bound.buffer());
                     bufferInfo.offset(0L);
                     bufferInfo.range(bound.range());
                     write.descriptorType(7);
                     write.pBufferInfo(bufferInfo);
                  } else {
                     int bytes = Math.max(16, this.uniforms.size());
                     GpuBufferSlice slice = this.block.currentBuffer().slice(0L, bytes);
                     org.lwjgl.vulkan.VkDescriptorBufferInfo.Buffer bufferInfo = VkDescriptorBufferInfo.calloc(1, stack);
                     bufferInfo.buffer(((VulkanGpuBuffer)slice.buffer()).vkBuffer());
                     bufferInfo.offset(slice.offset());
                     bufferInfo.range(slice.length());
                     write.descriptorType(6);
                     write.pBufferInfo(bufferInfo);
                  }
               } else {
                  StorageImages.Bound bound = StorageImages.bound(entry.name());
                  org.lwjgl.vulkan.VkDescriptorImageInfo.Buffer imageInfo = VkDescriptorImageInfo.calloc(1, stack);
                  ColorTargets.PackBinding supplied = bound == null ? targets.packTexture(this.textureStage, entry.name()) : null;
                  if (supplied != null && supplied.view() instanceof VulkanGpuTextureView served) {
                     imageInfo.sampler(((VulkanGpuSampler)PackPass.sampler(supplied.repeat(), supplied.filter(), supplied.mipmaps())).vkSampler());
                     imageInfo.imageView(served.vkImageView());
                     imageInfo.imageLayout(1);
                     write.descriptorType(1);
                     write.pImageInfo(imageInfo);
                  } else {
                     SamplerPlan.Binding taken = this.compute.loaded().samplers().binding(entry.name());
                     if (bound == null
                        && taken.kind() == SamplerPlan.Kind.PACK_TEXTURE
                        && !taken.defaulted()
                        && targets.black() instanceof VulkanGpuTextureView blank) {
                        imageInfo.sampler(PackCompute.samplerFor(targets, this.compute.loaded().samplers(), entry.name()));
                        imageInfo.imageView(blank.vkImageView());
                        imageInfo.imageLayout(1);
                        write.descriptorType(1);
                        write.pImageInfo(imageInfo);
                     } else if (bound != null || !colourTarget(write, imageInfo, entry.name(), targets, this.compute.loaded().samplers(), step, this.program)) {
                        if (bound == null) {
                           if (switch (SamplerPlan.classify(entry.name())) {
                              case DEPTH -> PackPass.depth(entry.name(), targets, depth);
                              case DISTANT_DEPTH -> PackPass.distant(entry.name(), targets, distant);
                              case CENTER_DEPTH -> PackPass.centerDepth(targets);
                              default -> null;
                           } instanceof VulkanGpuTextureView served) {
                              imageInfo.sampler(PackCompute.samplerFor(targets, this.compute.loaded().samplers(), entry.name()));
                              imageInfo.imageView(served.vkImageView());
                              imageInfo.imageLayout(1);
                              write.descriptorType(1);
                              write.pImageInfo(imageInfo);
                           } else if (PackCompute.engineView(targets, entry.name()) instanceof VulkanGpuTextureView served) {
                              imageInfo.sampler(PackCompute.samplerFor(targets, this.compute.loaded().samplers(), entry.name()));
                              imageInfo.imageView(served.vkImageView());
                              imageInfo.imageLayout(1);
                              write.descriptorType(1);
                              write.pImageInfo(imageInfo);
                           } else {
                              SamplerPlan.Binding byDefault = this.compute.loaded().samplers().binding(entry.name());
                              if (!byDefault.defaulted()) {
                                 break;
                              }

                              String screen = TargetName.canonical(0);
                              if (byDefault.kind() != SamplerPlan.Kind.COLORTEX
                                 || !colourTarget(write, imageInfo, screen, targets, this.compute.loaded().samplers(), step, this.program)) {
                                 ColorTargets.PackBinding laid = targets.packTexture(this.textureStage, screen);
                                 if (laid != null && laid.view() instanceof VulkanGpuTextureView served) {
                                    imageInfo.sampler(((VulkanGpuSampler)PackPass.sampler(laid.repeat(), laid.filter(), laid.mipmaps())).vkSampler());
                                    imageInfo.imageView(served.vkImageView());
                                    imageInfo.imageLayout(1);
                                    write.descriptorType(1);
                                    write.pImageInfo(imageInfo);
                                 } else {
                                    if (!(targets.black() instanceof VulkanGpuTextureView blank)) {
                                       break;
                                    }

                                    imageInfo.sampler(PackCompute.samplerFor(targets, this.compute.loaded().samplers(), entry.name()));
                                    imageInfo.imageView(blank.vkImageView());
                                    imageInfo.imageLayout(1);
                                    write.descriptorType(1);
                                    write.pImageInfo(imageInfo);
                                 }
                              }
                           }
                        } else {
                           boolean storage = bound.storage();
                           imageInfo.sampler(storage ? 0L : PackCompute.samplerFor(targets, this.compute.loaded().samplers(), entry.name()));
                           imageInfo.imageView(bound.view());
                           imageInfo.imageLayout(1);
                           write.descriptorType(storage ? 3 : 1);
                           write.pImageInfo(imageInfo);
                        }
                     }
                  }
               }

               i++;
            }

            throw new IllegalStateException("Missing storage image " + entry.name());
         }
      }

      private static boolean colourTarget(
         VkWriteDescriptorSet write,
         org.lwjgl.vulkan.VkDescriptorImageInfo.Buffer imageInfo,
         String name,
         ColorTargets targets,
         SamplerPlan samplers,
         TargetSchedule.Bound step,
         String program
      ) {
         Matcher image = PackCompute.COLOUR_IMAGE.matcher(name);
         if (image.matches()) {
            int index = Integer.parseInt(image.group(1));
            TargetSchedule.Side side = step == null
               ? (targets.schedule().flippedAtEnd().contains(index) ? TargetSchedule.Side.ALT : TargetSchedule.Side.MAIN)
               : step.read(index);
            TargetSurface surface = targets.surface(index, side);
            if (surface != null && surface.storage() && surface.storageView() instanceof VulkanGpuTextureView view) {
               imageInfo.sampler(0L);
               imageInfo.imageView(view.vkImageView());
               imageInfo.imageLayout(1);
               write.descriptorType(3);
               write.pImageInfo(imageInfo);
               return true;
            } else {
               throw new IllegalStateException(name + " is not a target created writable from a compute");
            }
         } else {
            OptionalInt index = TargetName.index(name);
            if (index.isEmpty()) {
               return false;
            } else {
               TargetSchedule.Side side = step == null
                  ? (targets.schedule().flippedAtEnd().contains(index.getAsInt()) ? TargetSchedule.Side.ALT : TargetSchedule.Side.MAIN)
                  : step.read(index.getAsInt());
               TargetSurface surface = targets.surface(index.getAsInt(), side);
               if (surface != null && surface.view() instanceof VulkanGpuTextureView view) {
                  boolean mipmaps = surface.chainWritten() && (targets.lodReads(program).contains(index.getAsInt()) || targets.isMipmapped(index.getAsInt()));
                  imageInfo.sampler(((VulkanGpuSampler)PackPass.sampler(false, targets.filter(index.getAsInt()), mipmaps)).vkSampler());
                  imageInfo.imageView(view.vkImageView());
                  imageInfo.imageLayout(1);
                  write.descriptorType(1);
                  write.pImageInfo(imageInfo);
                  return true;
               } else if (targets.black() instanceof VulkanGpuTextureView blank) {
                  imageInfo.sampler(PackCompute.samplerFor(targets, samplers, name));
                  imageInfo.imageView(blank.vkImageView());
                  imageInfo.imageLayout(1);
                  write.descriptorType(1);
                  write.pImageInfo(imageInfo);
                  return true;
               } else {
                  return false;
               }
            }
         }
      }

      private void close() {
         GpuDevice device = RenderSystem.tryGetDevice();
         VulkanDevice vulkan = device == null ? null : PackCompute.vulkan(device);
         if (vulkan != null) {
            this.destroy(vulkan);
         }

         if (this.block != null) {
            GpuRecording.destroyLater(this.block::close);
            this.block = null;
         }
      }

      private void destroy(VulkanDevice vulkan) {
         long pipeline = this.pipeline;
         long pipelineLayout = this.pipelineLayout;
         long setLayout = this.setLayout;
         long shaderModule = this.shaderModule;
         long sharedBuffer = this.sharedBuffer;
         long sharedAllocation = this.sharedAllocation;
         this.pipeline = 0L;
         this.pipelineLayout = 0L;
         this.setLayout = 0L;
         this.shaderModule = 0L;
         this.sharedBuffer = 0L;
         this.sharedAllocation = 0L;
         GpuRecording.destroyLater(() -> {
            if (sharedBuffer != 0L) {
               Vma.vmaDestroyBuffer(vulkan.vma(), sharedBuffer, sharedAllocation);
            }

            if (pipeline != 0L) {
               VK12.vkDestroyPipeline(vulkan.vkDevice(), pipeline, null);
            }

            if (pipelineLayout != 0L) {
               VK12.vkDestroyPipelineLayout(vulkan.vkDevice(), pipelineLayout, null);
            }

            if (setLayout != 0L) {
               VK12.vkDestroyDescriptorSetLayout(vulkan.vkDevice(), setLayout, null);
            }

            if (shaderModule != 0L) {
               VK12.vkDestroyShaderModule(vulkan.vkDevice(), shaderModule, null);
            }
         });
      }
   }
}
