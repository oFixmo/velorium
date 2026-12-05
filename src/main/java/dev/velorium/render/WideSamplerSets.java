package dev.velorium.render;

import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import dev.velorium.Velorium;
import java.nio.IntBuffer;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkWriteDescriptorSet;
import org.lwjgl.vulkan.VkWriteDescriptorSet.Buffer;

public final class WideSamplerSets {
   private static final int PUSH = 1;
   private static final int[] STAGES = new int[]{1, 8, 16, 32};
   private static final Set<Long> ALLOCATED = ConcurrentHashMap.newKeySet();
   private static final Set<String> SAID = ConcurrentHashMap.newKeySet();
   private static volatile boolean moltenVk;
   private static volatile int perStageSamplers = Integer.MAX_VALUE;
   private static volatile int tableSamplers;
   private static volatile boolean any;

   private WideSamplerSets() {
   }

   public static void serve(boolean moltenVkDriver, int maxPerStageSamplers, int maxTableSamplers) {
      perStageSamplers = maxPerStageSamplers;
      tableSamplers = maxTableSamplers;
      moltenVk = moltenVkDriver;
   }

   public static boolean dropPush(VkDescriptorSetLayoutCreateInfo info, String name) {
      if (moltenVk && (info.flags() & 1) != 0) {
         int widest = widestStage(info.pBindings());
         if (widest <= perStageSamplers) {
            return false;
         } else if (widest > tableSamplers) {
            if (SAID.add(name)) {
               Velorium.logger()
                  .warn(
                     "{} reads {} samplers in one stage, past the {} MoltenVK can push, and this device binds sets through no argument buffer taking more, so it stays pushed and Metal refuses it",
                     new Object[]{name, widest, perStageSamplers}
                  );
            }

            return false;
         } else {
            info.flags(info.flags() & -2);
            if (SAID.add(name)) {
               Velorium.logger()
                  .info(
                     "{} reads {} samplers in one stage, past the {} MoltenVK can push, so its descriptor set is allocated and bound through an argument buffer",
                     new Object[]{name, widest, perStageSamplers}
                  );
            }

            return true;
         }
      } else {
         return false;
      }
   }

   public static void created(long handle, boolean allocated) {
      if (allocated) {
         ALLOCATED.add(handle);
         any = true;
      } else if (any) {
         ALLOCATED.remove(handle);
      }
   }

   public static boolean allocated(long setLayout) {
      return any && ALLOCATED.contains(setLayout);
   }

   public static void bind(VulkanCommandEncoder encoder, VkCommandBuffer commands, int bindPoint, long pipelineLayout, int set, long setLayout, Buffer writes) {
      long allocated = ((WideSamplerSets.SetAllocator)encoder).velorium$allocateSet(setLayout, writes);

      for (int i = writes.position(); i < writes.limit(); i++) {
         ((VkWriteDescriptorSet)writes.get(i)).dstSet(allocated);
      }

      VK10.vkUpdateDescriptorSets(commands.getDevice(), writes, null);
      MemoryStack stack = MemoryStack.stackPush();

      try {
         VK10.vkCmdBindDescriptorSets(commands, bindPoint, pipelineLayout, set, stack.longs(allocated), (IntBuffer)null);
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
   }

   private static int widestStage(org.lwjgl.vulkan.VkDescriptorSetLayoutBinding.Buffer bindings) {
      if (bindings == null) {
         return 0;
      } else {
         int widest = 0;

         for (int stage : STAGES) {
            int held = 0;

            for (int i = bindings.position(); i < bindings.limit(); i++) {
               VkDescriptorSetLayoutBinding binding = (VkDescriptorSetLayoutBinding)bindings.get(i);
               if (binding.descriptorType() == 1 && (binding.stageFlags() & stage) != 0) {
                  held += binding.descriptorCount();
               }
            }

            widest = Math.max(widest, held);
         }

         return widest;
      }
   }

   public interface SetAllocator {
      long velorium$allocateSet(long var1, Buffer var3);
   }
}
