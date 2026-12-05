package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import dev.velorium.Velorium;
import dev.velorium.glsl.GlslTranslator;
import dev.velorium.glsl.PackProgram;
import dev.velorium.glsl.TranslatedUnit;
import dev.velorium.mixin.access.GpuDeviceAccessor;
import dev.velorium.pack.target.SamplerPlan;
import java.nio.LongBuffer;
import java.nio.file.Files;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkSamplerCreateInfo;

public final class ShadowCompare {
   private static final String ARM_FILE = "soft-shadow-compare";
   private static final Map<RenderPipeline, Set<String>> COMPARED = Collections.synchronizedMap(new WeakHashMap<>());
   private static volatile boolean noted;
   private static boolean announced;
   private static long sampler;

   private ShadowCompare() {
   }

   public static void armIfAsked() {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft != null && minecraft.gameDirectory != null) {
         boolean asked = Files.isRegularFile(minecraft.gameDirectory.toPath().resolve("velorium").resolve("soft-shadow-compare"));
         GlslTranslator.askSoftCompare(asked);
         if (asked && !announced) {
            announced = true;
            Velorium.logger()
               .warn(
                  "Every shadow comparison is made in shader arithmetic, asked for by velorium/{}. The image should not move; the shadow lookups are slower. Remove it and reload the pack to put the comparison back on the sampler",
                  "soft-shadow-compare"
               );
         }
      }
   }

   static void note(RenderPipeline pipeline, String path, PackProgram.Loaded loaded) {
      Set<String> names = new LinkedHashSet<>();

      for (TranslatedUnit unit : loaded.program().stages().values()) {
         names.addAll(unit.notes().hardwareCompared());
      }

      if (!names.isEmpty()) {
         for (String name : names) {
            if (loaded.samplers().binding(name).kind() != SamplerPlan.Kind.SHADOW_DEPTH) {
               Velorium.logger()
                  .warn(
                     "{} declares {} as a comparison sampler, and the pack has put something that is not the shadow map behind the name: the comparison runs against it all the same, which is undefined here as it is under Iris",
                     path,
                     name
                  );
            }
         }

         for (TranslatedUnit unit : loaded.program().stages().values()) {
            for (String namex : names) {
               if (!unit.notes().hardwareCompared().contains(namex) && unit.notes().retypedSamplers().contains(namex)) {
                  Velorium.logger()
                     .warn(
                        "{} declares {} as a comparison sampler in one stage and an ordinary one in another. The sampler is the pipeline's, so the ordinary read goes through the comparison too, which is undefined here as it is under Iris",
                        path,
                        namex
                     );
               }
            }
         }

         COMPARED.put(pipeline, Set.copyOf(names));
         noted = true;
      }
   }

   static void noteBeside(RenderPipeline variant, RenderPipeline base) {
      Set<String> names = COMPARED.get(base);
      if (names != null) {
         COMPARED.put(variant, names);
      }
   }

   public static boolean noted() {
      return noted;
   }

   public static Set<String> compared(RenderPipeline pipeline) {
      Set<String> names = COMPARED.get(pipeline);
      return names == null ? Set.of() : names;
   }

   public static long sampler(VulkanDevice device) {
      if (sampler != 0L) {
         return sampler;
      } else {
         MemoryStack stack = MemoryStack.stackPush();

         try {
            VkSamplerCreateInfo info = VkSamplerCreateInfo.calloc(stack)
               .sType$Default()
               .magFilter(1)
               .minFilter(1)
               .mipmapMode(0)
               .addressModeU(2)
               .addressModeV(2)
               .addressModeW(2)
               .compareEnable(true)
               .compareOp(3)
               .minLod(0.0F)
               .maxLod(0.0F);
            LongBuffer handle = stack.mallocLong(1);
            int result = VK12.vkCreateSampler(device.vkDevice(), info, null, handle);
            if (result != 0) {
               throw new IllegalStateException("vkCreateSampler answered " + result);
            }

            sampler = handle.get(0);
         } catch (Throwable var6) {
            if (stack != null) {
               try {
                  stack.close();
               } catch (Throwable var5) {
                  var6.addSuppressed(var5);
               }
            }

            throw var6;
         }

         if (stack != null) {
            stack.close();
         }

         return sampler;
      }
   }

   static void close() {
      COMPARED.clear();
      noted = false;
      if (sampler != 0L) {
         VulkanDevice device = vulkan();
         if (device != null) {
            VK12.vkDestroySampler(device.vkDevice(), sampler, null);
         }

         sampler = 0L;
      }
   }

   private static VulkanDevice vulkan() {
      GpuDevice device = RenderSystem.tryGetDevice();
      if (device == null) {
         return null;
      } else {
         return ((GpuDeviceAccessor)device).velorium$backend() instanceof VulkanDevice vulkan ? vulkan : null;
      }
   }
}
