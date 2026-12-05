package dev.velorium.render.storage;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import dev.velorium.Velorium;
import dev.velorium.mixin.access.CommandEncoderAccessor;
import dev.velorium.mixin.access.GpuDeviceAccessor;
import dev.velorium.mixin.access.VulkanCommandEncoderAccessor;
import dev.velorium.pack.model.ImageInformation;
import dev.velorium.pack.model.PackTexture;
import dev.velorium.pack.model.TargetFormat;
import dev.velorium.pack.texture.CustomImageView;
import dev.velorium.pack.texture.CustomImages;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkClearColorValue;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkFormatProperties;
import org.lwjgl.vulkan.VkImageCopy;
import org.lwjgl.vulkan.VkImageCreateInfo;
import org.lwjgl.vulkan.VkImageFormatListCreateInfo;
import org.lwjgl.vulkan.VkImageMemoryBarrier;
import org.lwjgl.vulkan.VkImageSubresourceRange;
import org.lwjgl.vulkan.VkImageViewCreateInfo;
import org.lwjgl.vulkan.VkImageCopy.Buffer;

public final class StorageImages implements AutoCloseable {
   private static volatile StorageImages current = none();
   private static final Map<TargetFormat, Boolean> VIEWABLE = new ConcurrentHashMap<>();
   private static final boolean CLEAR_AT_BIRTH = Boolean.parseBoolean(System.getProperty("velorium.clearStorageAtBirth", "true"));
   private final ImageInformation.Reading declared;
   private final List<StorageImages.Allocated> allocated = new ArrayList<>();
   private volatile Map<String, StorageImages.Bound> bindings = Map.of();
   private volatile Map<String, StorageImages.Allocated> imagesByName = Map.of();
   private final Map<String, StorageImages.Bound> typedBindings = new ConcurrentHashMap<>();
   private int lastWidth;
   private int lastHeight;
   private boolean laidOut;
   private boolean refusedForGood;

   public StorageImages(ImageInformation.Reading declared) {
      this.declared = declared;
   }

   static StorageImages none() {
      return new StorageImages(ImageInformation.Reading.empty());
   }

   public static StorageImages.Bound bound(String name) {
      return current.lookup(name);
   }

   public static boolean storageBinding(String name) {
      StorageImages.Bound bound = bound(name);
      return bound != null && bound.storage();
   }

   public static List<String> unusableViews(Collection<String> names) {
      List<String> unusable = new ArrayList<>();
      VulkanDevice device = vulkan();
      if (device == null) {
         return unusable;
      } else {
         for (String name : names) {
            CustomImageView.parse(name)
               .ifPresent(
                  view -> CustomImages.image(view.original())
                     .map(image -> image.internalFormat().used())
                     .filter(base -> !viewable(device, base) || !viewable(device, view.format()))
                     .ifPresent(var2x -> unusable.add(name))
               );
         }

         return unusable;
      }
   }

   private static boolean viewable(VulkanDevice device, TargetFormat format) {
      return VIEWABLE.computeIfAbsent(format, var2 -> supportsView(device, format));
   }

   void install() {
      current = this;
   }

   private StorageImages.Bound lookup(String name) {
      StorageImages.Bound ordinary = this.bindings.get(name);
      if (ordinary != null) {
         return ordinary;
      } else {
         StorageImages.Bound cached = this.typedBindings.get(name);
         if (cached != null) {
            return cached;
         } else {
            Optional<CustomImageView> request = CustomImageView.parse(name);
            if (request.isEmpty()) {
               return null;
            } else {
               StorageImages.Allocated image = this.imagesByName.get(request.get().original());
               return image == null
                  ? null
                  : this.typedBindings
                     .computeIfAbsent(
                        name,
                        var2x -> new StorageImages.Bound(
                           image.typedView(request.get().format()), image.declared.name().equals(request.get().original()), request.get().format().integer()
                        )
                     );
            }
         }
      }
   }

   private void rebind() {
      Map<String, StorageImages.Bound> bound = new HashMap<>();
      Map<String, StorageImages.Allocated> named = new HashMap<>();

      for (StorageImages.Allocated image : this.allocated) {
         boolean integer = image.declared.internalFormat().used().integer();
         bound.putIfAbsent(image.declared.name(), new StorageImages.Bound(image.view, true, integer));
         image.declared.sampler().ifPresent(sampler -> bound.putIfAbsent(sampler, new StorageImages.Bound(image.view, false, integer)));
         named.putIfAbsent(image.declared.name(), image);
         image.declared.sampler().ifPresent(sampler -> named.putIfAbsent(sampler, image));
      }

      this.bindings = Map.copyOf(bound);
      this.imagesByName = Map.copyOf(named);
      this.typedBindings.clear();
   }

   public boolean refusedForGood() {
      return this.refusedForGood;
   }

   public void ensure(int screenWidth, int screenHeight) {
      this.install();
      if (!this.declared.images().isEmpty()) {
         boolean first = this.allocated.isEmpty();
         boolean resized = screenWidth != this.lastWidth || screenHeight != this.lastHeight;
         if (first || resized) {
            VulkanDevice vulkan = vulkan();
            if (vulkan != null) {
               try {
                  this.allocate(vulkan, first, resized, screenWidth, screenHeight);
               } catch (RuntimeException var7) {
                  this.allocated.forEach(image -> image.destroy(vulkan));
                  this.allocated.clear();
                  this.laidOut = false;
                  this.rebind();
                  throw var7;
               }

               this.lastWidth = screenWidth;
               this.lastHeight = screenHeight;
               this.rebind();
               this.layoutIfNeeded();
            }
         }
      }
   }

   private void allocate(VulkanDevice vulkan, boolean first, boolean resized, int screenWidth, int screenHeight) {
      if (first) {
         for (ImageInformation image : this.declared.images()) {
            if (!image.relative()) {
               boolean movable = this.movable(image);

               try {
                  this.allocated.add(StorageImages.Allocated.create(vulkan, image, image.width(), image.height(), Math.max(image.depth(), 1), movable));
                  Velorium.logger()
                     .info(
                        "storage image {}{}",
                        image.describe(),
                        movable
                           ? ", moved onto each frame's camera block for " + scratchCost(image) + " more"
                           : (image.clear() && image.depth() > 1 ? ", left on the frame that filled it" : "")
                     );
               } catch (GpuDeviceLossException var14) {
                  throw var14;
               } catch (RuntimeException var15) {
                  this.refusedForGood = true;
                  throw refused(image, var15);
               }
            }
         }
      }

      if (first || resized) {
         List<StorageImages.Allocated> kept = new ArrayList<>();

         for (StorageImages.Allocated imagex : this.allocated) {
            if (imagex.relative) {
               imagex.destroy(vulkan);
               this.laidOut = false;
            } else {
               kept.add(imagex);
            }
         }

         this.allocated.clear();
         this.allocated.addAll(kept);

         for (ImageInformation imagexx : this.declared.images()) {
            if (imagexx.relative()) {
               int width = Math.max(1, (int)(screenWidth * imagexx.relativeWidth()));
               int height = Math.max(1, (int)(screenHeight * imagexx.relativeHeight()));

               try {
                  this.allocated.add(StorageImages.Allocated.create(vulkan, imagexx, width, height, 1, false));
                  Velorium.logger().info("storage image {} at {}x{}", new Object[]{imagexx.describe(), width, height});
               } catch (GpuDeviceLossException var12) {
                  throw var12;
               } catch (RuntimeException var13) {
                  throw refused(imagexx, var13);
               }
            }
         }
      }
   }

   private static IllegalStateException refused(ImageInformation image, RuntimeException cause) {
      return new IllegalStateException(
         "storage image " + image.describe() + " could not be allocated, and a program declaring it cannot be drawn without it", cause
      );
   }

   public void clearMarked(CommandEncoder encoder) {
      GpuRecording.endPass(encoder);
      VkCommandBuffer commands = commands(encoder);
      if (commands != null) {
         MemoryStack stack = MemoryStack.stackPush();

         try {
            GpuRecording.beforeTransfer(commands, stack);

            for (StorageImages.Allocated image : this.allocated) {
               if (image.declared.clear()) {
                  clearImage(commands, stack, image);
               }
            }

            GpuRecording.afterTransfer(commands, stack);
         } catch (Throwable var7) {
            if (stack != null) {
               try {
                  stack.close();
               } catch (Throwable var6) {
                  var7.addSuppressed(var6);
               }
            }

            throw var7;
         }

         if (stack != null) {
            stack.close();
         }
      }
   }

   private static String scratchCost(ImageInformation image) {
      long texels = (long)Math.max(image.width(), 1) * Math.max(image.height(), 1) * Math.max(image.depth(), 1);
      long bytes = texels * image.internalFormat().used().bytesPerPixel();
      return bytes >= 1048576L ? bytes / 1048576L + " MiB" : bytes / 1024L + " KiB";
   }

   private boolean movable(ImageInformation image) {
      if (image.clear() && !image.relative() && image.depth() > 1) {
         for (ImageInformation other : this.declared.images()) {
            if (!other.clear() && !other.relative() && other.width() == image.width() && other.height() == image.height() && other.depth() == image.depth()) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public void reanchor(CommandEncoder encoder, int dx, int dy, int dz) {
      if (dx != 0 || dy != 0 || dz != 0) {
         GpuRecording.endPass(encoder);
         VkCommandBuffer commands = commands(encoder);
         if (commands != null) {
            MemoryStack stack = MemoryStack.stackPush();

            try {
               GpuRecording.beforeTransfer(commands, stack);

               for (StorageImages.Allocated image : this.allocated) {
                  if (image.scratch != 0L) {
                     if (Math.abs(dx) < image.width && Math.abs(dy) < image.height && Math.abs(dz) < image.depth) {
                        move(commands, stack, image, dx, dy, dz);
                     } else {
                        clearImage(commands, stack, image);
                     }
                  }
               }

               GpuRecording.afterTransfer(commands, stack);
            } catch (Throwable var10) {
               if (stack != null) {
                  try {
                     stack.close();
                  } catch (Throwable var9) {
                     var10.addSuppressed(var9);
                  }
               }

               throw var10;
            }

            if (stack != null) {
               stack.close();
            }
         }
      }
   }

   private static void move(VkCommandBuffer commands, MemoryStack stack, StorageImages.Allocated image, int dx, int dy, int dz) {
      int fromX = Math.max(dx, 0);
      int fromY = Math.max(dy, 0);
      int fromZ = Math.max(dz, 0);
      int spanX = image.width - Math.abs(dx);
      int spanY = image.height - Math.abs(dy);
      int spanZ = image.depth - Math.abs(dz);
      Buffer kept = VkImageCopy.calloc(1, stack);
      VkImageCopy carried = (VkImageCopy)kept.get(0);
      layers(carried);
      carried.srcOffset().set(fromX, fromY, fromZ);
      carried.dstOffset().set(fromX, fromY, fromZ);
      carried.extent().set(spanX, spanY, spanZ);
      VK12.vkCmdCopyImage(commands, image.image, 1, image.scratch, 1, kept);
      GpuRecording.betweenTransfers(commands, stack);
      Buffer shifted = VkImageCopy.calloc(1, stack);
      VkImageCopy region = (VkImageCopy)shifted.get(0);
      layers(region);
      region.srcOffset().set(fromX, fromY, fromZ);
      region.dstOffset().set(Math.max(-dx, 0), Math.max(-dy, 0), Math.max(-dz, 0));
      region.extent().set(spanX, spanY, spanZ);
      VK12.vkCmdCopyImage(commands, image.scratch, 1, image.image, 1, shifted);
   }

   private static void layers(VkImageCopy region) {
      region.srcSubresource().set(1, 0, 0, 1);
      region.dstSubresource().set(1, 0, 0, 1);
   }

   private void layoutIfNeeded() {
      if (!this.laidOut && !this.allocated.isEmpty()) {
         GpuDevice device = RenderSystem.tryGetDevice();
         if (device != null) {
            CommandEncoder encoder = device.createCommandEncoder();
            GpuRecording.endPass(encoder);
            VkCommandBuffer commands = commands(encoder);
            if (commands != null) {
               List<StorageImages.Allocated> born = new ArrayList<>();
               MemoryStack stack = MemoryStack.stackPush();

               try {
                  for (StorageImages.Allocated image : this.allocated) {
                     if (!image.laidOut) {
                        image.laidOut = true;
                        born.add(image);
                        int count = image.scratch == 0L ? 1 : 2;
                        org.lwjgl.vulkan.VkImageMemoryBarrier.Buffer barriers = VkImageMemoryBarrier.calloc(count, stack).sType$Default();

                        for (int at = 0; at < count; at++) {
                           VkImageMemoryBarrier barrier = (VkImageMemoryBarrier)barriers.get(at);
                           barrier.sType$Default();
                           barrier.oldLayout(0);
                           barrier.newLayout(1);
                           barrier.srcAccessMask(0);
                           barrier.dstAccessMask(6240);
                           barrier.srcQueueFamilyIndex(-1);
                           barrier.dstQueueFamilyIndex(-1);
                           barrier.image(at == 0 ? image.image : image.scratch);
                           barrier.subresourceRange().set(1, 0, 1, 0, 1);
                        }

                        VK12.vkCmdPipelineBarrier(commands, 1, 65536, 0, null, null, barriers);
                     }
                  }

                  this.clearBornImages(commands, stack, born);
               } catch (Throwable var13) {
                  if (stack != null) {
                     try {
                        stack.close();
                     } catch (Throwable var12) {
                        var13.addSuppressed(var12);
                     }
                  }

                  throw var13;
               }

               if (stack != null) {
                  stack.close();
               }

               this.laidOut = true;
            }
         }
      }
   }

   private void clearBornImages(VkCommandBuffer commands, MemoryStack stack, List<StorageImages.Allocated> born) {
      List<StorageImages.Allocated> emptying = new ArrayList<>();

      for (StorageImages.Allocated image : born) {
         if (!image.declared.clear()) {
            if (!CLEAR_AT_BIRTH) {
               Velorium.logger().info("Storage volume {} is left as the allocator handed it back, property=velorium.clearStorageAtBirth", image.declared.name());
            } else {
               // A pack is written against OpenGL semantics, where a fresh texture reads as
               // zero until something writes it. That has to hold for every volume, however
               // large: a budget here once left the big voxel and irradiance volumes of
               // path-tracing packs holding allocator garbage, which their tracing passes
               // then read as scene data (saturated colour floods, phantom blocks).
               emptying.add(image);
            }
         }
      }

      if (!emptying.isEmpty()) {
         for (StorageImages.Allocated imagex : emptying) {
            clearImage(commands, stack, imagex);
         }

         GpuRecording.afterTransfer(commands, stack);
         Velorium.logger().info("{} storage volume(s) emptied as they were created, property=velorium.clearStorageAtBirth", emptying.size());
      }
   }

   private static void clearImage(VkCommandBuffer commands, MemoryStack stack, StorageImages.Allocated image) {
      VkClearColorValue colour = VkClearColorValue.calloc(stack);
      if (image.declared.internalFormat().used().integer()) {
         IntBuffer ints = colour.int32();
         ints.put(0, 0).put(1, 0).put(2, 0).put(3, 0);
      } else {
         colour.float32().put(0, 0.0F).put(1, 0.0F).put(2, 0.0F).put(3, 0.0F);
      }

      VkImageSubresourceRange range = VkImageSubresourceRange.calloc(stack);
      range.set(1, 0, 1, 0, 1);
      VK12.vkCmdClearColorImage(commands, image.image, 1, colour, range);
   }

   private static VkCommandBuffer commands(CommandEncoder encoder) {
      return ((CommandEncoderAccessor)encoder).velorium$backend() instanceof VulkanCommandEncoder vulkan
         ? ((VulkanCommandEncoderAccessor)vulkan).velorium$commandBuffer()
         : null;
   }

   int count() {
      return this.allocated.size();
   }

   @Override
   public void close() {
      if (current == this) {
         current = none();
      }

      VulkanDevice vulkan = vulkan();
      if (vulkan != null) {
         this.allocated.forEach(image -> image.destroy(vulkan));
      }

      this.allocated.clear();
      this.bindings = Map.of();
      this.imagesByName = Map.of();
      this.typedBindings.clear();
      this.lastWidth = 0;
      this.lastHeight = 0;
      this.laidOut = false;
   }

   private static VulkanDevice vulkan() {
      GpuDevice device = RenderSystem.tryGetDevice();
      if (device == null) {
         return null;
      } else {
         return ((GpuDeviceAccessor)device).velorium$backend() instanceof VulkanDevice vulkan ? vulkan : null;
      }
   }

   private static boolean supportsView(VulkanDevice device, TargetFormat format) {
      MemoryStack stack = MemoryStack.stackPush();

      boolean var5;
      try {
         VkFormatProperties properties = VkFormatProperties.calloc(stack);
         VK12.vkGetPhysicalDeviceFormatProperties(device.vkDevice().getPhysicalDevice(), vkFormat(format), properties);
         int required = 3;
         if (format == TargetFormat.R32_UINT || format == TargetFormat.R32_SINT) {
            required |= 4;
         }

         var5 = (properties.optimalTilingFeatures() & required) == required;
      } catch (Throwable var7) {
         if (stack != null) {
            try {
               stack.close();
            } catch (Throwable var6) {
               var7.addSuppressed(var6);
            }
         }

         throw var7;
      }

      if (stack != null) {
         stack.close();
      }

      return var5;
   }

   private static int imageType(PackTexture.Shape shape) {
      return switch (shape) {
         case TEXTURE_1D -> 0;
         case TEXTURE_3D -> 2;
         case TEXTURE_2D, TEXTURE_RECTANGLE -> 1;
      };
   }

   private static int viewType(PackTexture.Shape shape) {
      return switch (shape) {
         case TEXTURE_1D -> 0;
         case TEXTURE_3D -> 2;
         case TEXTURE_2D, TEXTURE_RECTANGLE -> 1;
      };
   }

   private static int vkFormat(TargetFormat format) {
      return switch (format) {
         case R8_UNORM -> 9;
         case R8_SNORM -> 10;
         case RG8_UNORM -> 16;
         case RG8_SNORM -> 17;
         case RGBA8_UNORM -> 37;
         case RGBA8_SNORM -> 38;
         case R16_UNORM -> 70;
         case R16_SNORM -> 71;
         case RG16_UNORM -> 77;
         case RG16_SNORM -> 78;
         case RGBA16_UNORM -> 91;
         case RGBA16_SNORM -> 92;
         case R8_UINT -> 13;
         case R8_SINT -> 14;
         case RG8_UINT -> 20;
         case RG8_SINT -> 21;
         case RGBA8_UINT -> 41;
         case RGBA8_SINT -> 42;
         case R16_UINT -> 74;
         case R16_SINT -> 75;
         case RG16_UINT -> 81;
         case RG16_SINT -> 82;
         case RGBA16_UINT -> 95;
         case RGBA16_SINT -> 96;
         case R32_UINT -> 98;
         case R32_SINT -> 99;
         case RG32_UINT -> 101;
         case RG32_SINT -> 102;
         case RGBA32_UINT -> 107;
         case RGBA32_SINT -> 108;
         case R16_FLOAT -> 76;
         case RG16_FLOAT -> 83;
         case RGBA16_FLOAT -> 97;
         case R32_FLOAT -> 100;
         case RG32_FLOAT -> 103;
         case RGBA32_FLOAT -> 109;
         case RGB10A2_UNORM -> 64;
         case RGB10A2_UINT -> 68;
         case RG11B10_FLOAT -> 122;
      };
   }

   private static final class Allocated {
      private final ImageInformation declared;
      private final boolean relative;
      private final int width;
      private final int height;
      private final int depth;
      private long image;
      private long allocation;
      private long view;
      private final Map<TargetFormat, Long> alternateViews = new HashMap<>();
      private List<TargetFormat> allowedViews = List.of();
      private long scratch;
      private long scratchAllocation;
      private boolean laidOut;

      private Allocated(ImageInformation declared, boolean relative, int width, int height, int depth, long image, long allocation, long view) {
         this.declared = declared;
         this.relative = relative;
         this.width = width;
         this.height = height;
         this.depth = depth;
         this.image = image;
         this.allocation = allocation;
         this.view = view;
      }

      private static StorageImages.Allocated create(VulkanDevice vulkan, ImageInformation declared, int width, int height, int depth, boolean movable) {
         int vkFormat = StorageImages.vkFormat(declared.internalFormat().used());
         int type = StorageImages.imageType(declared.shape());
         int viewType = StorageImages.viewType(declared.shape());
         int extentWidth = Math.max(width, 1);
         int extentHeight = Math.max(height, 1);
         int extentDepth = Math.max(depth, 1);
         MemoryStack stack = MemoryStack.stackPush();

         StorageImages.Allocated e;
         try {
            TargetFormat base = declared.internalFormat().used();
            List<TargetFormat> compatible = Arrays.stream(TargetFormat.values())
               .filter(format -> CustomImageView.compatible(base, format))
               .filter(format -> StorageImages.supportsView(vulkan, format))
               .toList();
            if (!compatible.contains(base)) {
               Velorium.logger()
                  .warn(
                     "Storage image {} is declared {}, which this device does not both sample and store, so it takes no view in another format",
                     declared.name(),
                     base
                  );
               compatible = List.of(base);
            }

            VkImageCreateInfo imageInfo = VkImageCreateInfo.calloc(stack).sType$Default();
            if (compatible.size() > 1) {
               VkImageFormatListCreateInfo formats = VkImageFormatListCreateInfo.calloc(stack)
                  .sType$Default()
                  .pViewFormats(stack.ints(compatible.stream().mapToInt(StorageImages::vkFormat).toArray()));
               imageInfo.flags(8).pNext(formats.address());
            }

            imageInfo.imageType(type);
            imageInfo.extent().set(extentWidth, extentHeight, extentDepth);
            imageInfo.mipLevels(1);
            imageInfo.arrayLayers(1);
            imageInfo.format(vkFormat);
            imageInfo.tiling(0);
            imageInfo.initialLayout(0);
            imageInfo.usage(15);
            imageInfo.sharingMode(0);
            imageInfo.samples(1);
            VmaAllocationCreateInfo allocationInfo = VmaAllocationCreateInfo.calloc(stack);
            allocationInfo.usage(8);
            LongBuffer imagePtr = stack.callocLong(1);
            PointerBuffer allocationPtr = stack.callocPointer(1);
            VulkanUtils.crashIfFailure(
               vulkan, Vma.vmaCreateImage(vulkan.vma(), imageInfo, allocationInfo, imagePtr, allocationPtr, null), "storage image " + declared.name()
            );
            long image = imagePtr.get(0);
            long allocation = allocationPtr.get(0);
            VkImageViewCreateInfo viewInfo = VkImageViewCreateInfo.calloc(stack).sType$Default();
            viewInfo.image(image);
            viewInfo.viewType(viewType);
            viewInfo.format(vkFormat);
            viewInfo.subresourceRange().set(1, 0, 1, 0, 1);
            LongBuffer viewPtr = stack.callocLong(1);

            try {
               VulkanUtils.crashIfFailure(vulkan, VK12.vkCreateImageView(vulkan.vkDevice(), viewInfo, null, viewPtr), "storage image view " + declared.name());
            } catch (RuntimeException var30) {
               Vma.vmaDestroyImage(vulkan.vma(), image, allocation);
               throw var30;
            }

            StorageImages.Allocated allocated = new StorageImages.Allocated(
               declared, declared.relative(), extentWidth, extentHeight, extentDepth, image, allocation, viewPtr.get(0)
            );
            allocated.allowedViews = compatible;
            if (movable) {
               try {
                  VulkanUtils.crashIfFailure(
                     vulkan,
                     Vma.vmaCreateImage(vulkan.vma(), imageInfo, allocationInfo, imagePtr, allocationPtr, null),
                     "storage image scratch " + declared.name()
                  );
                  allocated.scratch = imagePtr.get(0);
                  allocated.scratchAllocation = allocationPtr.get(0);
               } catch (GpuDeviceLossException var28) {
                  throw var28;
               } catch (RuntimeException var29) {
                  Velorium.logger().warn("storage image {} keeps a frame of lag, its scratch could not be allocated: {}", declared.name(), var29.toString());
               }
            }

            e = allocated;
         } catch (Throwable var31) {
            if (stack != null) {
               try {
                  stack.close();
               } catch (Throwable var27) {
                  var31.addSuppressed(var27);
               }
            }

            throw var31;
         }

         if (stack != null) {
            stack.close();
         }

         return e;
      }

      private synchronized long typedView(TargetFormat format) {
         if (format == this.declared.internalFormat().used()) {
            return this.view;
         } else {
            Long cached = this.alternateViews.get(format);
            if (cached != null) {
               return cached;
            } else {
               VulkanDevice device = StorageImages.vulkan();
               if (this.allowedViews.contains(format) && this.image != 0L && device != null) {
                  MemoryStack stack = MemoryStack.stackPush();

                  long var9;
                  try {
                     VkImageViewCreateInfo info = VkImageViewCreateInfo.calloc(stack)
                        .sType$Default()
                        .image(this.image)
                        .viewType(StorageImages.viewType(this.declared.shape()))
                        .format(StorageImages.vkFormat(format));
                     info.subresourceRange().set(1, 0, 1, 0, 1);
                     LongBuffer result = stack.callocLong(1);
                     VulkanUtils.crashIfFailure(
                        device, VK12.vkCreateImageView(device.vkDevice(), info, null, result), "typed storage image view " + this.declared.name()
                     );
                     long created = result.get(0);
                     this.alternateViews.put(format, created);
                     Velorium.logger()
                        .info("Custom image {} uses a {} view of {} memory", new Object[]{this.declared.name(), format, this.declared.internalFormat().used()});
                     var9 = created;
                  } catch (Throwable var12) {
                     if (stack != null) {
                        try {
                           stack.close();
                        } catch (Throwable var11) {
                           var12.addSuppressed(var11);
                        }
                     }

                     throw var12;
                  }

                  if (stack != null) {
                     stack.close();
                  }

                  return var9;
               } else {
                  Velorium.logger().warn("Custom image {} has no {} view here, so its own is bound", this.declared.name(), format);
                  return this.view;
               }
            }
         }
      }

      private synchronized void destroy(VulkanDevice vulkan) {
         long view = this.view;
         List<Long> alternate = List.copyOf(this.alternateViews.values());
         this.alternateViews.clear();
         long image = this.image;
         long allocation = this.allocation;
         long scratch = this.scratch;
         long scratchAllocation = this.scratchAllocation;
         this.view = 0L;
         this.image = 0L;
         this.allocation = 0L;
         this.scratch = 0L;
         this.scratchAllocation = 0L;
         GpuRecording.destroyLater(() -> {
            for (long typed : alternate) {
               VK12.vkDestroyImageView(vulkan.vkDevice(), typed, null);
            }

            if (view != 0L) {
               VK12.vkDestroyImageView(vulkan.vkDevice(), view, null);
            }

            if (image != 0L) {
               Vma.vmaDestroyImage(vulkan.vma(), image, allocation);
            }

            if (scratch != 0L) {
               Vma.vmaDestroyImage(vulkan.vma(), scratch, scratchAllocation);
            }
         });
      }
   }

   public record Bound(long view, boolean storage, boolean integer) {
   }
}
