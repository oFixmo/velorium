package dev.velorium.render;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkDescriptorPoolCreateInfo;
import org.lwjgl.vulkan.VkDescriptorPoolSize;
import org.lwjgl.vulkan.VkDescriptorSetAllocateInfo;
import org.lwjgl.vulkan.VkWriteDescriptorSet;
import org.lwjgl.vulkan.VkWriteDescriptorSet.Buffer;

public final class DescriptorSetPools {
   private static final int SETS_PER_POOL = 64;
   private static final int TYPES = 11;
   private final VulkanDevice device;
   private final List<List<Long>> slots = new ArrayList<>();
   private final int[] cursors;

   public DescriptorSetPools(VulkanDevice device, int slots) {
      this.device = device;
      this.cursors = new int[slots];

      for (int i = 0; i < slots; i++) {
         this.slots.add(new ArrayList<>());
      }
   }

   public long allocate(int slot, long setLayout, Buffer writes) {
      List<Long> pools = this.slots.get(slot);
      MemoryStack stack = MemoryStack.stackPush();

      long var15;
      try {
         LongBuffer set = stack.callocLong(1);
         VkDescriptorSetAllocateInfo info = VkDescriptorSetAllocateInfo.calloc(stack).sType$Default().pSetLayouts(stack.longs(setLayout));

         while (true) {
            boolean fresh = this.cursors[slot] == pools.size();
            if (fresh) {
               pools.add(this.create(writes));
            }

            info.descriptorPool(pools.get(this.cursors[slot]));
            int result = VK10.vkAllocateDescriptorSets(this.device.vkDevice(), info, set);
            if (result == 0) {
               var15 = set.get(0);
               break;
            }

            boolean full = result == -1000069000 || result == -12;
            if (!full || fresh) {
               String message = "Can't allocate a descriptor set";
               VulkanUtils.crashIfFailure(this.device, result, message);
               throw new IllegalStateException(VulkanUtils.resultToString(result) + ": " + message);
            }

            this.cursors[slot]++;
         }
      } catch (Throwable var14) {
         if (stack != null) {
            try {
               stack.close();
            } catch (Throwable var13) {
               var14.addSuppressed(var13);
            }
         }

         throw var14;
      }

      if (stack != null) {
         stack.close();
      }

      return var15;
   }

   public void reset(int slot) {
      for (long pool : this.slots.get(slot)) {
         VK10.vkResetDescriptorPool(this.device.vkDevice(), pool, 0);
      }

      this.cursors[slot] = 0;
   }

   public void destroy() {
      for (int slot = 0; slot < this.slots.size(); slot++) {
         for (long pool : this.slots.get(slot)) {
            VK10.vkDestroyDescriptorPool(this.device.vkDevice(), pool, null);
         }

         this.slots.get(slot).clear();
         this.cursors[slot] = 0;
      }
   }

   private long create(Buffer writes) {
      int[] counts = new int[11];
      int kinds = 0;

      for (int i = writes.position(); i < writes.limit(); i++) {
         VkWriteDescriptorSet write = (VkWriteDescriptorSet)writes.get(i);
         int type = write.descriptorType();
         if (type < 0 || type >= 11) {
            throw new IllegalStateException("No pool size for descriptor type " + type);
         }

         if (counts[type] == 0) {
            kinds++;
         }

         counts[type] += write.descriptorCount();
      }

      MemoryStack stack = MemoryStack.stackPush();

      long var9;
      try {
         org.lwjgl.vulkan.VkDescriptorPoolSize.Buffer sizes = VkDescriptorPoolSize.calloc(kinds, stack);
         int at = 0;

         for (int typex = 0; typex < 11; typex++) {
            if (counts[typex] > 0) {
               ((VkDescriptorPoolSize)sizes.get(at)).type(typex).descriptorCount(counts[typex] * 64);
               at++;
            }
         }

         VkDescriptorPoolCreateInfo info = VkDescriptorPoolCreateInfo.calloc(stack).sType$Default().maxSets(64).pPoolSizes(sizes);
         LongBuffer pool = stack.callocLong(1);
         VulkanUtils.crashIfFailure(this.device, VK10.vkCreateDescriptorPool(this.device.vkDevice(), info, null, pool), "Can't create a descriptor pool");
         var9 = pool.get(0);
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
   }
}
