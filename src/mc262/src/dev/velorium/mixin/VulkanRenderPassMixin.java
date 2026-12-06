package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.BindGroupLayout.UniformDescription;
import com.mojang.blaze3d.vulkan.VulkanCommandEncoder;
import com.mojang.blaze3d.vulkan.VulkanDevice;
import com.mojang.blaze3d.vulkan.VulkanRenderPass;
import com.mojang.blaze3d.vulkan.VulkanRenderPipeline;
import dev.velorium.mixin.game.VulkanRenderPipelineAccessor;
import dev.velorium.pack.model.TargetName;
import dev.velorium.render.GraphicsApi;
import dev.velorium.render.PushedDescriptor;
import dev.velorium.render.ShadowCompare;
import dev.velorium.render.WideSamplerSets;
import dev.velorium.render.storage.StorageBuffers;
import dev.velorium.render.storage.StorageImages;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkWriteDescriptorSet;
import org.lwjgl.vulkan.VkDescriptorImageInfo.Buffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({VulkanRenderPass.class})
public abstract class VulkanRenderPassMixin {
   @Shadow
   protected VulkanRenderPipeline pipeline;
   @Shadow
   @Final
   private VulkanCommandEncoder encoder;
   @Shadow
   @Final
   private VulkanDevice device;
   @Unique
   @Nullable
   private VulkanRenderPipeline velorium$comparedFor;
   @Unique
   private Set<String> velorium$compared = Set.of();

   @WrapOperation(
      method = {"pushDescriptors"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Ljava/util/List;get(I)Ljava/lang/Object;",
         ordinal = 0
      )}
   )
   private Object velorium$entry(List<?> uniforms, int index, Operation<Object> original) {
      Object uniform = original.call(new Object[]{uniforms, index});
      if (uniform instanceof UniformDescription described) {
         PushedDescriptor.begin(described.name());
      }

      return uniform;
   }

   @WrapOperation(
      method = {"pushDescriptors"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/VkDescriptorImageInfo$Buffer;imageView(J)Lorg/lwjgl/vulkan/VkDescriptorImageInfo$Buffer;"
      )}
   )
   private Buffer velorium$view(Buffer info, long view, Operation<Buffer> original) {
      StorageImages.Bound bound = PushedDescriptor.current().image();
      if (bound != null) {
         view = bound.view();
      }

      return (Buffer)original.call(new Object[]{info, view});
   }

   @WrapOperation(
      method = {"pushDescriptors"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/VkDescriptorImageInfo$Buffer;sampler(J)Lorg/lwjgl/vulkan/VkDescriptorImageInfo$Buffer;"
      )}
   )
   private Buffer velorium$sampler(Buffer info, long sampler, Operation<Buffer> original) {
      PushedDescriptor pushed = PushedDescriptor.current();
      StorageImages.Bound bound = pushed.image();
      String name = pushed.name();
      if ((bound == null || !bound.storage()) && (name == null || !TargetName.imageIndex(name).isPresent())) {
         if (ShadowCompare.noted() && name != null && this.velorium$compared().contains(name)) {
            sampler = ShadowCompare.sampler(this.device);
         }
      } else {
         sampler = 0L;
      }

      return (Buffer)original.call(new Object[]{info, sampler});
   }

   @WrapOperation(
      method = {"pushDescriptors"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/VkDescriptorBufferInfo$Buffer;buffer(J)Lorg/lwjgl/vulkan/VkDescriptorBufferInfo$Buffer;"
      )}
   )
   private org.lwjgl.vulkan.VkDescriptorBufferInfo.Buffer velorium$buffer(
      org.lwjgl.vulkan.VkDescriptorBufferInfo.Buffer info, long buffer, Operation<org.lwjgl.vulkan.VkDescriptorBufferInfo.Buffer> original
   ) {
      StorageBuffers.Bound bound = PushedDescriptor.current().buffer();
      if (bound != null) {
         buffer = bound.buffer();
      }

      return (org.lwjgl.vulkan.VkDescriptorBufferInfo.Buffer)original.call(new Object[]{info, buffer});
   }

   @WrapOperation(
      method = {"pushDescriptors"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/VkDescriptorBufferInfo$Buffer;range(J)Lorg/lwjgl/vulkan/VkDescriptorBufferInfo$Buffer;"
      )}
   )
   private org.lwjgl.vulkan.VkDescriptorBufferInfo.Buffer velorium$range(
      org.lwjgl.vulkan.VkDescriptorBufferInfo.Buffer info, long range, Operation<org.lwjgl.vulkan.VkDescriptorBufferInfo.Buffer> original
   ) {
      StorageBuffers.Bound bound = PushedDescriptor.current().buffer();
      if (bound != null) {
         range = bound.range();
      }

      return (org.lwjgl.vulkan.VkDescriptorBufferInfo.Buffer)original.call(new Object[]{info, range});
   }

   @WrapOperation(
      method = {"pushDescriptors"},
      require = 3,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/VkWriteDescriptorSet;descriptorType(I)Lorg/lwjgl/vulkan/VkWriteDescriptorSet;"
      )}
   )
   private VkWriteDescriptorSet velorium$type(VkWriteDescriptorSet set, int type, Operation<VkWriteDescriptorSet> original) {
      PushedDescriptor pushed = PushedDescriptor.current();
      StorageImages.Bound image = pushed.image();
      String name = pushed.name();
      if (type == 1 && (image != null && image.storage() || name != null && TargetName.imageIndex(name).isPresent())) {
         type = 3;
      }

      if (type == 6 && pushed.buffer() != null) {
         type = 7;
      }

      return (VkWriteDescriptorSet)original.call(new Object[]{set, type});
   }

   @WrapOperation(
      method = {"pushDescriptors"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/KHRPushDescriptor;vkCmdPushDescriptorSetKHR(Lorg/lwjgl/vulkan/VkCommandBuffer;IJILorg/lwjgl/vulkan/VkWriteDescriptorSet$Buffer;)V"
      )}
   )
   private void velorium$pushOrBind(
      VkCommandBuffer commands, int bindPoint, long layout, int set, org.lwjgl.vulkan.VkWriteDescriptorSet.Buffer writes, Operation<Void> original
   ) {
      com.mojang.blaze3d.vulkan.VulkanBindGroupLayout heldLayout = this.pipeline == null ? null : ((VulkanRenderPipelineAccessor)(Object)this.pipeline).velorium$layout();
      long setLayout = heldLayout == null ? 0L : heldLayout.handle();
      if (WideSamplerSets.allocated(setLayout)) {
         WideSamplerSets.bind(this.encoder, commands, bindPoint, layout, set, setLayout, writes);
      } else {
         original.call(new Object[]{commands, bindPoint, layout, set, writes});
      }
   }

   @Unique
   private Set<String> velorium$compared() {
      if (this.pipeline != this.velorium$comparedFor) {
         this.velorium$comparedFor = this.pipeline;
         RenderPipeline described = GraphicsApi.describing(this.pipeline);
         this.velorium$compared = described == null ? Set.of() : ShadowCompare.compared(described);
      }

      return this.velorium$compared;
   }
}
