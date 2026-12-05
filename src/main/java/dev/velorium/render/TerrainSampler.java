package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.util.UncheckedAutoCloseable;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;

public final class TerrainSampler {
   private static final Map<Integer, GpuSampler> BY_ANISOTROPY = new HashMap<>();
   private static volatile boolean breaksAnisotropy;

   private TerrainSampler() {
   }

   public static void breaksAnisotropy(boolean breaks) {
      breaksAnisotropy = breaks;
   }

   public static GpuSampler get() {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft != null && RenderSystem.tryGetDevice() != null) {
         int anisotropy = !breaksAnisotropy && minecraft.options.textureFiltering().get() == TextureFilteringMethod.ANISOTROPIC
            ? minecraft.options.maxAnisotropyValue()
            : 1;
         return BY_ANISOTROPY.computeIfAbsent(
            anisotropy,
            asked -> RenderSystem.getDevice()
               .createSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.NEAREST, FilterMode.NEAREST, asked, OptionalDouble.empty())
         );
      } else {
         return null;
      }
   }

   public static void release() {
      BY_ANISOTROPY.values().forEach(UncheckedAutoCloseable::close);
      BY_ANISOTROPY.clear();
   }
}
