package dev.velorium;

import java.io.InputStream;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Picks which ShaderChunkRenderer mixin generation applies, by reading the
 * descriptors Sodium actually ships instead of assuming one.
 *
 * Sodium changed ShaderChunkRenderer twice over the 0.9.3/0.9.4 line:
 * begin() lost its FogParameters and GpuSampler parameters and
 * compileProgram() gained a ShaderCompilationParameters parameter. A mixin
 * written against either generation fails descriptor validation against the
 * other, and because the config runs with defaultRequire 1 that failure is a
 * hard crash at world entry, not a skipped hook. So the legacy variant
 * (sodium.MixinShaderChunkRenderer) applies only when the four-argument
 * begin() is present, the current variant
 * (sodium.MixinShaderChunkRendererCurrent) only when the two-argument
 * begin() is present, and on a Sodium whose shape is neither, neither
 * applies: the terrain programs keep Sodium's own rendering and a warning
 * says so, which is a degradation, not a crash.
 */
public final class VeloriumMixinPlugin implements IMixinConfigPlugin {
   private static final String TARGET = "net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer";
   private static final String TARGET_RESOURCE = "/net/caffeinemc/mods/sodium/client/render/chunk/ShaderChunkRenderer.class";
   private static final String LEGACY_MIXIN = "dev.velorium.mixin.sodium.MixinShaderChunkRenderer";
   private static final String CURRENT_MIXIN = "dev.velorium.mixin.sodium.MixinShaderChunkRendererCurrent";
   private static final String LEGACY_BEGIN =
      "(Lnet/caffeinemc/mods/sodium/client/render/chunk/terrain/TerrainRenderPass;Lnet/caffeinemc/mods/sodium/client/util/FogParameters;Lcom/mojang/renderpearl/api/textures/GpuSampler;Lnet/minecraft/client/renderer/oit/OitStage;)V";
   private static final String CURRENT_BEGIN =
      "(Lnet/caffeinemc/mods/sodium/client/render/chunk/terrain/TerrainRenderPass;Lnet/minecraft/client/renderer/oit/OitStage;)V";
   public static final int VARIANT_UNDECIDED = -1;
   public static final int VARIANT_LEGACY = 0;
   public static final int VARIANT_CURRENT = 1;
   public static final int VARIANT_UNKNOWN = 2;
   private static volatile int variant = VARIANT_UNDECIDED;

   /** True when the running Sodium is the current (0.9.4-line) shape. */
   public static boolean currentSodium() {
      return variant() == VARIANT_CURRENT;
   }

   /** The decided variant, deciding on first use if the plugin has not run yet. */
   public static int variant() {
      int decided = variant;
      if (decided == VARIANT_UNDECIDED) {
         decided = decide();
         variant = decided;
      }

      return decided;
   }

   @Override
   public void onLoad(String mixinPackage) {
      variant();
   }

   @Override
   public String getRefMapperConfig() {
      return null;
   }

   @Override
   public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
      if (!TARGET.equals(targetClassName)) {
         return true;
      } else if (LEGACY_MIXIN.equals(mixinClassName)) {
         return variant() == VARIANT_LEGACY;
      } else {
         return !CURRENT_MIXIN.equals(mixinClassName) || variant() == VARIANT_CURRENT;
      }
   }

   @Override
   public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
   }

   @Override
   public List<String> getMixins() {
      return null;
   }

   @Override
   public void preApply(String targetClassName, org.objectweb.asm.tree.ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
   }

   @Override
   public void postApply(String targetClassName, org.objectweb.asm.tree.ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
   }

   /** The target class's bytes, from whichever loader can see Sodium. */
   private static byte[] readTargetBytes() {
      ClassLoader[] loaders = {
         VeloriumMixinPlugin.class.getClassLoader(), Thread.currentThread().getContextClassLoader(), ClassLoader.getSystemClassLoader()
      };

      for (ClassLoader loader : loaders) {
         if (loader != null) {
            try (InputStream stream = loader.getResourceAsStream(TARGET_RESOURCE.substring(1))) {
               if (stream != null) {
                  return stream.readAllBytes();
               }
            } catch (RuntimeException | java.io.IOException ignored) {
            }
         }
      }

      try (InputStream stream = VeloriumMixinPlugin.class.getResourceAsStream(TARGET_RESOURCE)) {
         return stream == null ? null : stream.readAllBytes();
      } catch (RuntimeException | java.io.IOException failure) {
         Velorium.logger().warn("Velorium could not read Sodium's ShaderChunkRenderer to pick a terrain hook generation", failure);
         return null;
      }
   }

   private static int decide() {
      boolean legacy = false;
      boolean current = false;
      byte[] classBytes = readTargetBytes();

      try {
         if (classBytes != null) {
            boolean[] found = new boolean[2];
            new ClassReader(classBytes).accept(
               new ClassVisitor(Opcodes.ASM9) {
                  @Override
                  public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                     if ("begin".equals(name)) {
                        if (LEGACY_BEGIN.equals(descriptor)) {
                           found[0] = true;
                        } else if (CURRENT_BEGIN.equals(descriptor)) {
                           found[1] = true;
                        }
                     }

                     return null;
                  }
               },
               ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES
            );
            legacy = found[0];
            current = found[1];
         }
      } catch (RuntimeException failure) {
         Velorium.logger().warn("Velorium could not parse Sodium's ShaderChunkRenderer to pick a terrain hook generation", failure);
      }

      if (legacy && !current) {
         Velorium.logger().info("Sodium terrain hook: legacy ShaderChunkRenderer shape (four-argument begin), legacy mixin applies");
         return VARIANT_LEGACY;
      } else if (current && !legacy) {
         Velorium.logger().info("Sodium terrain hook: current ShaderChunkRenderer shape (two-argument begin), current mixin applies");
         return VARIANT_CURRENT;
      } else {
         Velorium.logger()
            .warn(
               "Sodium's ShaderChunkRenderer matches neither shape Velorium hooks (legacy begin found: {}, current begin found: {}), so neither terrain mixin applies: shaderpack terrain programs stay off and Sodium renders the terrain itself, but the game runs. Update Velorium or Sodium to a pairing it knows",
               new Object[]{legacy, current}
            );
         return VARIANT_UNKNOWN;
      }
   }
}
