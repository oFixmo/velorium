package dev.velorium.render.storage;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import dev.velorium.Velorium;
import dev.velorium.mixin.access.CommandEncoderAccessor;
import dev.velorium.mixin.access.GpuDeviceAccessor;
import dev.velorium.mixin.access.VulkanCommandEncoderAccessor;
import dev.velorium.pack.model.BufferObject;
import dev.velorium.pack.texture.CustomStorage;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkBufferCreateInfo;
import org.lwjgl.vulkan.VkCommandBuffer;

public final class StorageBuffers implements AutoCloseable {
   private static volatile StorageBuffers current = none();
   private final BufferObject.Reading declared;
   private final List<StorageBuffers.Allocated> allocated = new ArrayList<>();
   private Map<Integer, StorageBuffers.Bound> bindings = Map.of();
   private GpuBuffer dummy;
   private int lastWidth;
   private int lastHeight;

   public StorageBuffers(BufferObject.Reading declared) {
      this.declared = declared;
   }

   static StorageBuffers none() {
      return new StorageBuffers(BufferObject.Reading.empty());
   }

   public static boolean named(String name) {
      return CustomStorage.named(name);
   }

   public static StorageBuffers.Bound bound(String name) {
      return current.lookup(name);
   }

   private StorageBuffers.Bound lookup(String name) {
      if (this.bindings.isEmpty()) {
         return null;
      } else {
         int index = CustomStorage.indexOf(name);
         return index < 0 ? null : this.bindings.get(index);
      }
   }

   private void rebind() {
      Map<Integer, StorageBuffers.Bound> bound = new HashMap<>();

      for (StorageBuffers.Allocated buffer : this.allocated) {
         bound.putIfAbsent(buffer.declared.index(), new StorageBuffers.Bound(buffer.buffer, buffer.bytes));
      }

      this.bindings = Map.copyOf(bound);
   }

   void install() {
      current = this;
   }

   public void ensure(int screenWidth, int screenHeight) {
      this.install();
      if (!this.declared.buffers().isEmpty()) {
         boolean first = this.allocated.isEmpty();
         boolean resized = screenWidth != this.lastWidth || screenHeight != this.lastHeight;
         if (first || resized) {
            VulkanDevice vulkan = vulkan();
            GpuDevice device = RenderSystem.tryGetDevice();
            if (vulkan != null && device != null) {
               this.ensurePlaceholder(device);

               try {
                  this.allocate(vulkan, first, resized, screenWidth, screenHeight);
               } finally {
                  this.rebind();
               }

               this.lastWidth = screenWidth;
               this.lastHeight = screenHeight;
               this.zero(device);
            }
         }
      }
   }

   private void allocate(VulkanDevice vulkan, boolean first, boolean resized, int screenWidth, int screenHeight) {
      if (first) {
         for (BufferObject buffer : this.declared.buffers()) {
            if (!buffer.relative()) {
               this.allocated.add(StorageBuffers.Allocated.create(vulkan, buffer, aligned(buffer.size())));
               Velorium.logger().info("storage buffer {}", buffer.describe());
            }
         }
      }

      if (first || resized) {
         List<StorageBuffers.Allocated> kept = new ArrayList<>();

         for (StorageBuffers.Allocated bufferx : this.allocated) {
            if (bufferx.relative) {
               bufferx.destroy(vulkan);
            } else {
               kept.add(bufferx);
            }
         }

         this.allocated.clear();
         this.allocated.addAll(kept);

         for (BufferObject bufferxx : this.declared.buffers()) {
            if (bufferxx.relative()) {
               long bytes = aligned((long)(screenWidth * bufferxx.scaleX()) * (long)(screenHeight * bufferxx.scaleY()) * bufferxx.size());
               this.allocated.add(StorageBuffers.Allocated.create(vulkan, bufferxx, Math.max(bytes, 4L)));
               Velorium.logger().info("storage buffer {} at {} bytes", bufferxx.describe(), bytes);
            }
         }
      }
   }

   private void ensurePlaceholder(GpuDevice device) {
      if (this.dummy == null) {
         this.dummy = device.createBuffer(() -> "velorium ssbo placeholder", 128, 16L);
      }
   }

   public static void bind(RenderPass pass, List<String> names) {
      if (!names.isEmpty()) {
         GpuBufferSlice slice = current.placeholder();
         if (slice != null) {
            for (String name : names) {
               pass.setUniform(name, slice);
            }
         }
      }
   }

   private GpuBufferSlice placeholder() {
      return this.dummy == null ? null : this.dummy.slice(0L, 16L);
   }

   private void zero(GpuDevice device) {
      CommandEncoder encoder = device.createCommandEncoder();
      GpuRecording.endPass(encoder);
      VkCommandBuffer commands = commands(encoder);
      if (commands != null) {
         boolean filled = false;

         for (StorageBuffers.Allocated buffer : this.allocated) {
            if (!buffer.zeroed) {
               VK12.vkCmdFillBuffer(commands, buffer.buffer, 0L, buffer.bytes, 0);
               buffer.zeroed = true;
               filled = true;
               Velorium.logger().info("storage buffer {} zeroed whole at {} bytes", buffer.declared.describe(), buffer.bytes);
            }
         }

         if (filled) {
            MemoryStack stack = MemoryStack.stackPush();

            try {
               GpuRecording.afterTransfer(commands, stack);
            } catch (Throwable var9) {
               if (stack != null) {
                  try {
                     stack.close();
                  } catch (Throwable var8) {
                     var9.addSuppressed(var8);
                  }
               }

               throw var9;
            }

            if (stack != null) {
               stack.close();
            }
         }
      }
   }

   private static long aligned(long size) {
      return Math.max(4L, size + 3L & -4L);
   }

   private static VkCommandBuffer commands(CommandEncoder encoder) {
      return ((CommandEncoderAccessor)encoder).velorium$backend() instanceof VulkanCommandEncoder vulkan
         ? ((VulkanCommandEncoderAccessor)vulkan).velorium$commandBuffer()
         : null;
   }

   @Override
   public void close() {
      if (current == this) {
         current = none();
      }

      VulkanDevice vulkan = vulkan();
      if (vulkan != null) {
         this.allocated.forEach(buffer -> buffer.destroy(vulkan));
      }

      this.allocated.clear();
      this.bindings = Map.of();
      if (this.dummy != null) {
         this.dummy.close();
         this.dummy = null;
      }

      this.lastWidth = 0;
      this.lastHeight = 0;
   }

   private static VulkanDevice vulkan() {
      GpuDevice device = RenderSystem.tryGetDevice();
      if (device == null) {
         return null;
      } else {
         return ((GpuDeviceAccessor)device).velorium$backend() instanceof VulkanDevice vulkan ? vulkan : null;
      }
   }

   private static final class Allocated {
      private final BufferObject declared;
      private final boolean relative;
      private final long bytes;
      private long buffer;
      private long allocation;
      private boolean zeroed;

      private Allocated(BufferObject declared, boolean relative, long bytes, long buffer, long allocation) {
         this.declared = declared;
         this.relative = relative;
         this.bytes = bytes;
         this.buffer = buffer;
         this.allocation = allocation;
      }

      private static StorageBuffers.Allocated create(VulkanDevice vulkan, BufferObject declared, long bytes) {
         MemoryStack stack = MemoryStack.stackPush();

         StorageBuffers.Allocated var9;
         try {
            VkBufferCreateInfo bufferInfo = VkBufferCreateInfo.calloc(stack).sType$Default();
            bufferInfo.size(bytes);
            bufferInfo.usage(34);
            bufferInfo.sharingMode(0);
            VmaAllocationCreateInfo allocationInfo = VmaAllocationCreateInfo.calloc(stack);
            allocationInfo.usage(8);
            LongBuffer bufferPtr = stack.callocLong(1);
            PointerBuffer allocationPtr = stack.callocPointer(1);
            VulkanUtils.crashIfFailure(
               vulkan, Vma.vmaCreateBuffer(vulkan.vma(), bufferInfo, allocationInfo, bufferPtr, allocationPtr, null), "storage buffer " + declared.index()
            );
            var9 = new StorageBuffers.Allocated(declared, declared.relative(), bytes, bufferPtr.get(0), allocationPtr.get(0));
         } catch (Throwable var11) {
            if (stack != null) {
               try {
                  stack.close();
               } catch (Throwable var10) {
                  var11.addSuppressed(var10);
               }
            }

            throw var11;
         }

         if (stack != null) {
            stack.close();
         }

         return var9;
      }

      private void destroy(VulkanDevice vulkan) {
         long buffer = this.buffer;
         long allocation = this.allocation;
         this.buffer = 0L;
         this.allocation = 0L;
         if (buffer != 0L) {
            GpuRecording.destroyLater(() -> Vma.vmaDestroyBuffer(vulkan.vma(), buffer, allocation));
         }
      }
   }

   public record Bound(long buffer, long range) {
   }
}
