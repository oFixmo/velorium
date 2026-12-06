package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vulkan.VulkanBackend;
import com.mojang.blaze3d.vulkan.VulkanPhysicalDevice;
import com.mojang.blaze3d.vulkan.init.VulkanFeature;
import com.mojang.blaze3d.vulkan.init.VulkanPNextStruct;
import dev.velorium.Velorium;
import dev.velorium.glsl.SharedMemory;
import dev.velorium.glsl.VendorExtensions;
import dev.velorium.pack.model.ProgramStage;
import dev.velorium.render.BufferBlending;
import dev.velorium.render.GeometryStage;
import dev.velorium.render.WideSamplerSets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK11;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceFeatures;
import org.lwjgl.vulkan.VkPhysicalDeviceFeatures2;
import org.lwjgl.vulkan.VkPhysicalDevicePortabilitySubsetFeaturesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties2;
import org.lwjgl.vulkan.VkPhysicalDeviceSubgroupProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceVulkan11Features;
import org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Features;
import org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Properties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

// 26.2 form: there is no FeatureSet composite here — the backend builds a
// plain set of VulkanFeature records (struct, name, LWJGL field offset)
// plus the extension names, and hands both to its private device factory.
// The wrap augments those two collections with the probed features and
// vendor extensions before the factory runs, which is the same composite
// by another shape.
@Mixin({VulkanBackend.class})
public abstract class VulkanBackendMixin {
   @Unique
   private static final VulkanPNextStruct PORTABILITY_SUBSET_FEATURES_STRUCT = new VulkanPNextStruct(1000163000, VkPhysicalDevicePortabilitySubsetFeaturesKHR.SIZEOF);
   @Unique
   private static final VulkanFeature VERTEX_STORES = new VulkanFeature(VulkanBackend.VK10_FEATURES_STRUCT, "vertexPipelineStoresAndAtomics", VkPhysicalDeviceFeatures.VERTEXPIPELINESTORESANDATOMICS);
   @Unique
   private static final VulkanFeature FRAGMENT_STORES = new VulkanFeature(VulkanBackend.VK10_FEATURES_STRUCT, "fragmentStoresAndAtomics", VkPhysicalDeviceFeatures.FRAGMENTSTORESANDATOMICS);
   @Unique
   private static final VulkanFeature EXTENDED_FORMATS = new VulkanFeature(VulkanBackend.VK10_FEATURES_STRUCT, "shaderStorageImageExtendedFormats", VkPhysicalDeviceFeatures.SHADERSTORAGEIMAGEEXTENDEDFORMATS);
   @Unique
   private static final VulkanFeature WRITE_WITHOUT_FORMAT = new VulkanFeature(VulkanBackend.VK10_FEATURES_STRUCT, "shaderStorageImageWriteWithoutFormat", VkPhysicalDeviceFeatures.SHADERSTORAGEIMAGEWRITEWITHOUTFORMAT);
   @Unique
   private static final VulkanFeature INDEPENDENT_BLEND = new VulkanFeature(VulkanBackend.VK10_FEATURES_STRUCT, "independentBlend", VkPhysicalDeviceFeatures.INDEPENDENTBLEND);
   @Unique
   private static final VulkanFeature SHADER_FLOAT16 = new VulkanFeature(VulkanBackend.VK12_FEATURES_STRUCT, "shaderFloat16", VkPhysicalDeviceVulkan12Features.SHADERFLOAT16);
   @Unique
   private static final VulkanFeature SHADER_INT8 = new VulkanFeature(VulkanBackend.VK12_FEATURES_STRUCT, "shaderInt8", VkPhysicalDeviceVulkan12Features.SHADERINT8);
   @Unique
   private static final VulkanFeature SHADER_INT16 = new VulkanFeature(VulkanBackend.VK10_FEATURES_STRUCT, "shaderInt16", VkPhysicalDeviceFeatures.SHADERINT16);
   @Unique
   private static final VulkanFeature SUBGROUP_EXTENDED = new VulkanFeature(VulkanBackend.VK12_FEATURES_STRUCT, "shaderSubgroupExtendedTypes", VkPhysicalDeviceVulkan12Features.SHADERSUBGROUPEXTENDEDTYPES);
   @Unique
   private static final VulkanFeature STORAGE_16 = new VulkanFeature(VulkanBackend.VK11_FEATURES_STRUCT, "storageBuffer16BitAccess", VkPhysicalDeviceVulkan11Features.STORAGEBUFFER16BITACCESS);
   @Unique
   private static final VulkanFeature UNIFORM_STORAGE_16 = new VulkanFeature(VulkanBackend.VK11_FEATURES_STRUCT, "uniformAndStorageBuffer16BitAccess", VkPhysicalDeviceVulkan11Features.UNIFORMANDSTORAGEBUFFER16BITACCESS);
   @Unique
   private static final VulkanFeature STORAGE_8 = new VulkanFeature(VulkanBackend.VK12_FEATURES_STRUCT, "storageBuffer8BitAccess", VkPhysicalDeviceVulkan12Features.STORAGEBUFFER8BITACCESS);
   @Unique
   private static final VulkanFeature UNIFORM_STORAGE_8 = new VulkanFeature(VulkanBackend.VK12_FEATURES_STRUCT, "uniformAndStorageBuffer8BitAccess", VkPhysicalDeviceVulkan12Features.UNIFORMANDSTORAGEBUFFER8BITACCESS);
   @Unique
   private static final VulkanFeature GEOMETRY_SHADER = new VulkanFeature(VulkanBackend.VK10_FEATURES_STRUCT, "geometryShader", VkPhysicalDeviceFeatures.GEOMETRYSHADER);
   @Unique
   private static final Map<ProgramStage, Integer> STAGE_BITS = Map.of(
      ProgramStage.VERTEX,
      1,
      ProgramStage.FRAGMENT,
      16,
      ProgramStage.GEOMETRY,
      8,
      ProgramStage.COMPUTE,
      32,
      ProgramStage.TESSELLATION_CONTROL,
      2,
      ProgramStage.TESSELLATION_EVALUATION,
      4
   );
   @Unique
   private static final VulkanFeature MUTABLE_COMPARISON = new VulkanFeature(PORTABILITY_SUBSET_FEATURES_STRUCT, "mutableComparisonSamplers", VkPhysicalDevicePortabilitySubsetFeaturesKHR.MUTABLECOMPARISONSAMPLERS);
   @Unique
   private static final String PORTABILITY_EXTENSION = "VK_KHR_portability_subset";
   @Unique
   private static final String COMPARISON = "the comparison sampler a pack's shadow lookups are bound with is outside what the device promises, which the validation layer refuses";
   @Unique
   private static final String VOXELS = "voxel lighting will not write";
   @Unique
   private static final String NARROW = "a pack computing in 16 or 8 bit types cannot be built";
   @Unique
   private static final String NARROW_SUBGROUP = "a pack reducing 16 or 8 bit values across a subgroup cannot be built";
   @Unique
   private static final String PER_BUFFER = "a pack requiring PER_BUFFER_BLENDING is refused and every other one keeps a single blend function for all the targets a pass writes";
   @Unique
   private static final String GEOMETRY = "a program shipping a geometry stage is refused unless that stage only hands each corner on, which is folded into the fragment stage";

   @WrapOperation(
      method = {"createDevice(JLcom/mojang/blaze3d/shaders/ShaderSource;Lcom/mojang/blaze3d/shaders/GpuDebugOptions;Ljava/lang/Runnable;)Lcom/mojang/blaze3d/systems/GpuDevice;"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/vulkan/VulkanBackend;createDevice(Ljava/util/Collection;Lcom/mojang/blaze3d/vulkan/VulkanPhysicalDevice;Ljava/util/Set;)Lorg/lwjgl/vulkan/VkDevice;"
      )}
   )
   private static VkDevice velorium$deviceFeatures(Collection<String> deviceExtensions, VulkanPhysicalDevice physical, Set<VulkanFeature> enabledFeatures, Operation<VkDevice> original) {
      Set<VulkanFeature> features = new HashSet<>(enabledFeatures);
      Set<String> extensions = new HashSet<>(deviceExtensions);
      List<String> enabled = new ArrayList<>();
      enable(physical, features, VERTEX_STORES, enabled, "voxel lighting will not write");
      enable(physical, features, FRAGMENT_STORES, enabled, "voxel lighting will not write");
      enable(physical, features, EXTENDED_FORMATS, enabled, "voxel lighting will not write");
      enable(physical, features, WRITE_WITHOUT_FORMAT, enabled, "voxel lighting will not write");
      BufferBlending.serve(
         enable(
            physical,
            features,
            INDEPENDENT_BLEND,
            enabled,
            "a pack requiring PER_BUFFER_BLENDING is refused and every other one keeps a single blend function for all the targets a pass writes"
         )
      );
      GeometryStage.serve(
         enable(
            physical,
            features,
            GEOMETRY_SHADER,
            enabled,
            "a program shipping a geometry stage is refused unless that stage only hands each corner on, which is folded into the fragment stage"
         )
      );
      if (physical.hasDeviceExtension("VK_KHR_portability_subset")) {
         enable(
            physical,
            features,
            MUTABLE_COMPARISON,
            enabled,
            "the comparison sampler a pack's shadow lookups are bound with is outside what the device promises, which the validation layer refuses"
         );
      }

      boolean moltenVk = physical.vkPhysicalDeviceDriverProperties().driverID() == 14;
      WideSamplerSets.serve(moltenVk, physical.vkPhysicalDeviceProperties().limits().maxPerStageDescriptorSamplers(), moltenVk ? tableSamplers(physical) : 0);
      VendorExtensions.serveMoltenVk(moltenVk);
      SharedMemory.serve(moltenVk);
      List<String> vendor = VendorExtensions.serve(physical::hasDeviceExtension, extensions::add);
      if (!vendor.isEmpty()) {
         Velorium.logger().info("Vulkan vendor extensions: {}", String.join(", ", vendor));
      }

      Set<ProgramStage> noSubgroups = VendorExtensions.serveSubgroupStages(subgroupStages(physical));
      if (!noSubgroups.isEmpty()) {
         Velorium.logger().info("Vulkan subgroup operations absent from stages: {}", noSubgroups);
      }

      enable(physical, features, SHADER_FLOAT16, enabled, "a pack computing in 16 or 8 bit types cannot be built");
      enable(physical, features, SHADER_INT8, enabled, "a pack computing in 16 or 8 bit types cannot be built");
      enable(physical, features, SHADER_INT16, enabled, "a pack computing in 16 or 8 bit types cannot be built");
      enable(physical, features, SUBGROUP_EXTENDED, enabled, "a pack reducing 16 or 8 bit values across a subgroup cannot be built");
      enable(physical, features, STORAGE_16, enabled, "a pack computing in 16 or 8 bit types cannot be built");
      enable(physical, features, UNIFORM_STORAGE_16, enabled, "a pack computing in 16 or 8 bit types cannot be built");
      enable(physical, features, STORAGE_8, enabled, "a pack computing in 16 or 8 bit types cannot be built");
      enable(physical, features, UNIFORM_STORAGE_8, enabled, "a pack computing in 16 or 8 bit types cannot be built");
      if (!enabled.isEmpty()) {
         Velorium.logger().info("Vulkan device features: {}", String.join(", ", enabled));
      }

      return (VkDevice)original.call(new Object[]{extensions, physical, features});
   }

   @Unique
   private static boolean enable(VulkanPhysicalDevice physical, Set<VulkanFeature> features, VulkanFeature feature, List<String> enabled, String cost) {
      if (!supported(physical, feature)) {
         Velorium.logger().warn("Vulkan device does not support {}, so {}", feature.name(), cost);
         return false;
      } else {
         features.add(feature);
         enabled.add(feature.name());
         return true;
      }
   }

   @Unique
   private static Set<ProgramStage> subgroupStages(VulkanPhysicalDevice physical) {
      MemoryStack stack = MemoryStack.stackPush();

      Object var10;
      try {
         VkPhysicalDeviceSubgroupProperties subgroups = VkPhysicalDeviceSubgroupProperties.calloc(stack).sType$Default();
         VkPhysicalDeviceProperties2 properties = VkPhysicalDeviceProperties2.calloc(stack).sType$Default().pNext(subgroups);
         VK11.vkGetPhysicalDeviceProperties2(physical.vkPhysicalDevice(), properties);
         int bits = subgroups.supportedStages();
         Set<ProgramStage> stages = EnumSet.noneOf(ProgramStage.class);

         for (Entry<ProgramStage, Integer> stage : STAGE_BITS.entrySet()) {
            if ((bits & stage.getValue()) != 0) {
               stages.add(stage.getKey());
            }
         }

         var10 = stages;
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

      return (Set<ProgramStage>)var10;
   }

   @Unique
   private static int tableSamplers(VulkanPhysicalDevice physical) {
      MemoryStack stack = MemoryStack.stackPush();

      int var4;
      try {
         VkPhysicalDeviceVulkan12Properties vulkan12 = VkPhysicalDeviceVulkan12Properties.calloc(stack).sType$Default();
         VkPhysicalDeviceProperties2 properties = VkPhysicalDeviceProperties2.calloc(stack).sType$Default().pNext(vulkan12);
         VK11.vkGetPhysicalDeviceProperties2(physical.vkPhysicalDevice(), properties);
         var4 = vulkan12.maxPerStageDescriptorUpdateAfterBindSamplers();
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

      return var4;
   }

   @Unique
   private static boolean supported(VulkanPhysicalDevice physical, VulkanFeature feature) {
      MemoryStack stack = MemoryStack.stackPush();

      boolean var4;
      try {
         VkPhysicalDeviceFeatures2 queried = VkPhysicalDeviceFeatures2.calloc(stack).sType$Default();
         feature.struct().findOrCreateStructInPNextChain(queried, stack);
         VK12.vkGetPhysicalDeviceFeatures2(physical.vkPhysicalDevice(), queried);
         var4 = feature.get(queried);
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

      return var4;
   }
}
