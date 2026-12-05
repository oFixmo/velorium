package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.RenderPipeline.Snippet;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.Velorium;
import dev.velorium.uniform.ClipSpace;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;
import org.joml.Vector4f;

final class PackDepth {
   private static final Identifier VERTEX_ID = Identifier.fromNamespaceAndPath("velorium", "pack/depth_window_vertex");
   private static final Identifier FRAGMENT_ID = Identifier.fromNamespaceAndPath("velorium", "pack/depth_window_fragment");
   private static final Identifier DISTANT_FRAGMENT_ID = Identifier.fromNamespaceAndPath("velorium", "pack/distant_window_fragment");
   private static final String SAMPLER = "InSampler";
   private static final String BLENDED = "InBlended";
   private static final String CARRIED = "InCarried";
   private static final String PURE = "InPure";
   private static final int VERTICES = 6;
   private static final GpuFormat FORMAT = GpuFormat.R32_FLOAT;
   private static final Vector4f FAR_PLANE = new Vector4f(1.0F, 1.0F, 1.0F, 1.0F);
   private static final String LABEL = "Velorium depth window";
   private static final String DISTANT_LABEL = "Velorium far terrain depth window";
   private static final String VERTEX = "#version 460 core\n\nin vec3 Position;\nin vec2 UV0;\n\nout vec2 ofTexCoord;\n\nvoid main() {\n\tofTexCoord = UV0;\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n";
   private static final String FRAGMENT = String.format(
      Locale.ROOT,
      "#version 460 core\n\nuniform sampler2D InSampler;\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nvoid main() {\n\tofFragData0 = vec4(%s * texture(InSampler, ofTexCoord).r + %s);\n}\n",
      ClipSpace.REVERSED.z,
      ClipSpace.REVERSED.w
   );
   private static final String DISTANT_FRAGMENT = String.format(
      Locale.ROOT,
      "#version 460 core\n\nuniform sampler2D InBlended;\nuniform sampler2D InCarried;\nuniform sampler2D InPure;\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nvoid main() {\n\tfloat blended = texture(InBlended, ofTexCoord).r;\n\tfloat far = blended > texture(InCarried, ofTexCoord).r\n\t\t\t? blended\n\t\t\t: texture(InPure, ofTexCoord).r;\n\n\tofFragData0 = vec4(%s * far + %s);\n}\n",
      ClipSpace.REVERSED.z,
      ClipSpace.REVERSED.w
   );
   private static final ShaderSource SOURCE = GraphicsApi.source(
      (id, type) -> {
         if (type == ShaderType.FRAGMENT) {
            if (DISTANT_FRAGMENT_ID.equals(id)) {
               return DISTANT_FRAGMENT;
            } else {
               return FRAGMENT_ID.equals(id) ? FRAGMENT : null;
            }
         } else {
            return VERTEX_ID.equals(id)
               ? "#version 460 core\n\nin vec3 Position;\nin vec2 UV0;\n\nout vec2 ofTexCoord;\n\nvoid main() {\n\tofTexCoord = UV0;\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n"
               : null;
         }
      }
   );
   private RenderPipeline pipeline;
   private boolean refused;
   private RenderPipeline distantPipeline;
   private boolean distantRefused;
   private TargetSurface opaque;
   private TargetSurface scene;
   private TargetSurface preHand;
   private TargetSurface distantOpaque;
   private TargetSurface distantScene;
   private boolean opaqueWritten;
   private boolean sceneWritten;
   private boolean preHandWritten;
   private boolean distantOpaqueWritten;
   private boolean distantSceneWritten;
   private boolean distantHoldsFar;
   private boolean preHandKept;
   private boolean distantOpaqueKept;
   private boolean distantSceneKept;
   private boolean frameBefore;
   private boolean broken;
   private boolean preHandBroken;
   private boolean distantBroken;
   private int distantBrokenWidth;
   private int distantBrokenHeight;
   private int brokenWidth;
   private int brokenHeight;

   boolean takeOpaque(CommandEncoder encoder, GpuDevice device, GpuBuffer quad, GpuTextureView live, int width, int height) {
      if (this.ensure(width, height) && this.fill(encoder, device, quad, live, this.opaque)) {
         this.opaqueWritten = true;
         return true;
      } else {
         return false;
      }
   }

   boolean takeScene(CommandEncoder encoder, GpuDevice device, GpuBuffer quad, GpuTextureView live, int width, int height) {
      if (this.ensure(width, height) && this.fill(encoder, device, quad, live, this.scene)) {
         this.sceneWritten = true;
         return true;
      } else {
         return false;
      }
   }

   boolean takePreHand(CommandEncoder encoder, GpuDevice device, GpuBuffer quad, GpuTextureView live, int width, int height) {
      if (this.ensure(width, height) && this.ensurePreHand(width, height) && this.fill(encoder, device, quad, live, this.preHand)) {
         this.preHandWritten = true;
         return true;
      } else {
         return false;
      }
   }

   boolean takeDistantOpaque(CommandEncoder encoder, GpuDevice device, GpuBuffer quad, GpuTextureView distant, int width, int height) {
      if (this.ensureDistant(width, height) && this.fill(encoder, device, quad, distant, this.distantOpaque)) {
         this.distantOpaqueWritten = true;
         this.distantHoldsFar = false;
         return true;
      } else {
         return false;
      }
   }

   boolean takeDistantScene(
      CommandEncoder encoder, GpuDevice device, GpuBuffer quad, GpuTextureView blended, GpuTextureView carried, GpuTextureView pure, int width, int height
   ) {
      if (!this.ensureDistant(width, height)) {
         return false;
      } else {
         boolean filled = blended != null && carried != null
            ? this.fillDistant(encoder, device, quad, blended, carried, pure)
            : this.fill(encoder, device, quad, pure, this.distantScene);
         if (!filled) {
            return false;
         } else {
            this.distantSceneWritten = true;
            this.distantHoldsFar = false;
            return true;
         }
      }
   }

   boolean takeDistantNothing(CommandEncoder encoder, int width, int height) {
      if (!this.ensureDistant(width, height)) {
         return false;
      } else {
         if (!this.distantHoldsFar) {
            encoder.clearColorTexture(this.distantOpaque.texture(), FAR_PLANE);
            encoder.clearColorTexture(this.distantScene.texture(), FAR_PLANE);
            this.distantHoldsFar = true;
         }

         this.distantOpaqueWritten = true;
         this.distantSceneWritten = true;
         return true;
      }
   }

   GpuTextureView opaque() {
      return this.opaqueWritten ? this.opaque.view() : null;
   }

   GpuTextureView scene() {
      return this.sceneWritten ? this.scene.view() : null;
   }

   GpuTextureView preHand() {
      return !this.preHandWritten && (!this.frameBefore || !this.preHandKept) ? null : this.preHand.view();
   }

   boolean distantRefused() {
      return this.distantRefused;
   }

   GpuTextureView distantOpaque() {
      return !this.distantOpaqueWritten && (!this.frameBefore || !this.distantOpaqueKept) ? null : this.distantOpaque.view();
   }

   GpuTextureView distantScene() {
      return !this.distantSceneWritten && (!this.frameBefore || !this.distantSceneKept) ? null : this.distantScene.view();
   }

   void forgetDistant() {
      this.distantOpaqueKept = this.distantOpaqueWritten;
      this.distantSceneKept = this.distantSceneWritten;
      this.distantOpaqueWritten = false;
      this.distantSceneWritten = false;
   }

   void frameBefore(boolean before, int width, int height) {
      this.frameBefore = before;
      if (before) {
         this.forgetOutgrown(width, height);
      }
   }

   void forgetOutgrown(int width, int height) {
      if (outgrown(this.opaque, width, height)) {
         this.opaqueWritten = false;
      }

      if (outgrown(this.preHand, width, height)) {
         this.preHandKept = false;
      }

      if (outgrown(this.distantOpaque, width, height)) {
         this.distantOpaqueKept = false;
      }

      if (outgrown(this.distantScene, width, height)) {
         this.distantSceneKept = false;
      }
   }

   private static boolean outgrown(TargetSurface surface, int width, int height) {
      return surface != null && (surface.width() != width || surface.height() != height);
   }

   void forgetPreHand(boolean held) {
      this.preHandKept = this.preHandWritten;
      this.preHandWritten = false;
      if (!held) {
         this.preHand = close(this.preHand);
         this.preHandKept = false;
         this.preHandBroken = false;
      }
   }

   void release() {
      this.releaseWorld();
      this.distantOpaque = close(this.distantOpaque);
      this.distantScene = close(this.distantScene);
      this.distantOpaqueWritten = false;
      this.distantSceneWritten = false;
      this.distantOpaqueKept = false;
      this.distantSceneKept = false;
      this.distantHoldsFar = false;
      this.distantBroken = false;
   }

   private void releaseWorld() {
      this.opaque = close(this.opaque);
      this.scene = close(this.scene);
      this.preHand = close(this.preHand);
      this.opaqueWritten = false;
      this.sceneWritten = false;
      this.preHandWritten = false;
      this.preHandKept = false;
      this.preHandBroken = false;
   }

   private boolean ensure(int width, int height) {
      if (width > 0 && height > 0) {
         if (this.broken && (width != this.brokenWidth || height != this.brokenHeight)) {
            this.broken = false;
         }

         if (this.broken) {
            return false;
         } else if (this.opaque != null && this.opaque.width() == width && this.opaque.height() == height) {
            return true;
         } else {
            try {
               this.releaseWorld();
               this.opaque = new TargetSurface("Velorium depth before the translucents", FORMAT, false, width, height);
               this.scene = new TargetSurface("Velorium depth with the translucents", FORMAT, false, width, height);
            } catch (GpuDeviceLossException var4) {
               throw var4;
            } catch (RuntimeException var5) {
               this.broken = true;
               this.brokenWidth = width;
               this.brokenHeight = height;
               this.releaseWorld();
               Velorium.logger()
                  .error(
                     "Velorium could not allocate the two depth images the pack reads at {}x{}, so every depthtex lookup of this pack reads the far plane until the screen is another size",
                     new Object[]{width, height, var5}
                  );
               return false;
            }

            Velorium.logger()
               .info(
                  "The world's depth is converted into the pack's window in two images at {}x{}, {} MiB",
                  new Object[]{width, height, (this.opaque.bytes() + this.scene.bytes()) / 1048576L}
               );
            return true;
         }
      } else {
         return false;
      }
   }

   private boolean ensurePreHand(int width, int height) {
      if (this.preHandBroken) {
         return false;
      } else if (this.preHand != null && this.preHand.width() == width && this.preHand.height() == height) {
         return true;
      } else {
         try {
            this.preHandKept = false;
            this.preHand = close(this.preHand);
            this.preHand = new TargetSurface("Velorium depth before the hand", FORMAT, false, width, height);
         } catch (GpuDeviceLossException var4) {
            throw var4;
         } catch (RuntimeException var5) {
            this.preHandBroken = true;
            this.preHand = close(this.preHand);
            Velorium.logger()
               .error(
                  "Velorium could not allocate the depth image the pack reads past the hand with at {}x{}, so until the screen is another size depthtex2 answers exactly as depthtex1 does: the world with the hand in it where that one is served, and the far plane elsewhere, the hand's own pass included; the centre depth is folded from that same image, so a depth of field focuses on the held item again",
                  new Object[]{width, height, var5}
               );
            return false;
         }

         Velorium.logger()
            .info(
               "The depth before the hand is converted into the pack's window in one more image at {}x{}, {} MiB",
               new Object[]{width, height, this.preHand.bytes() / 1048576L}
            );
         return true;
      }
   }

   private boolean ensureDistant(int width, int height) {
      if (width > 0 && height > 0) {
         if (this.distantBroken && (width != this.distantBrokenWidth || height != this.distantBrokenHeight)) {
            this.distantBroken = false;
         }

         if (this.distantBroken) {
            return false;
         } else if (this.distantOpaque != null && this.distantOpaque.width() == width && this.distantOpaque.height() == height) {
            return true;
         } else {
            try {
               this.distantOpaqueWritten = false;
               this.distantSceneWritten = false;
               this.distantOpaqueKept = false;
               this.distantSceneKept = false;
               this.distantHoldsFar = false;
               this.distantOpaque = close(this.distantOpaque);
               this.distantScene = close(this.distantScene);
               this.distantOpaque = new TargetSurface("Velorium far terrain depth before its water", FORMAT, false, width, height);
               this.distantScene = new TargetSurface("Velorium far terrain depth with its water", FORMAT, false, width, height);
            } catch (GpuDeviceLossException var4) {
               throw var4;
            } catch (RuntimeException var5) {
               this.distantBroken = true;
               this.distantBrokenWidth = width;
               this.distantBrokenHeight = height;
               this.distantOpaque = close(this.distantOpaque);
               this.distantScene = close(this.distantScene);
               Velorium.logger()
                  .error(
                     "Velorium could not allocate the two depth images the pack reads the far terrain out of at {}x{}, so every dhDepthTex lookup of this pack reads the far plane until the screen is another size",
                     new Object[]{width, height, var5}
                  );
               return false;
            }

            Velorium.logger()
               .info(
                  "The far terrain's depth is converted into the pack's window in two more images at {}x{}, {} MiB",
                  new Object[]{width, height, (this.distantOpaque.bytes() + this.distantScene.bytes()) / 1048576L}
               );
            return true;
         }
      } else {
         return false;
      }
   }

   private boolean fill(CommandEncoder encoder, GpuDevice device, GpuBuffer quad, GpuTextureView live, TargetSurface into) {
      if (quad != null && live != null && into != null) {
         RenderPipeline compiled = this.pipeline(device);
         if (compiled == null) {
            return false;
         } else {
            RenderPass pass = encoder.createRenderPass(() -> "Velorium depth window", into.view(), Optional.empty());

            try {
               GraphicsApi.setPipeline(pass, compiled);
               RenderSystem.bindDefaultUniforms(pass);
               pass.setVertexBuffer(0, quad.slice());
               GraphicsApi.bindTexture(pass, "InSampler", live, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
               pass.draw(6, 1, 0, 0);
            } catch (Throwable var11) {
               if (pass != null) {
                  try {
                     pass.close();
                  } catch (Throwable var10) {
                     var11.addSuppressed(var10);
                  }
               }

               throw var11;
            }

            if (pass != null) {
               pass.close();
            }

            return true;
         }
      } else {
         return false;
      }
   }

   private boolean fillDistant(CommandEncoder encoder, GpuDevice device, GpuBuffer quad, GpuTextureView blended, GpuTextureView carried, GpuTextureView pure) {
      if (quad != null && this.distantScene != null) {
         RenderPipeline compiled = this.distantPipeline(device);
         if (compiled == null) {
            return this.fill(encoder, device, quad, pure, this.distantScene);
         } else {
            RenderPass pass = encoder.createRenderPass(() -> "Velorium far terrain depth window", this.distantScene.view(), Optional.empty());

            try {
               GraphicsApi.setPipeline(pass, compiled);
               RenderSystem.bindDefaultUniforms(pass);
               pass.setVertexBuffer(0, quad.slice());
               GraphicsApi.bindTexture(pass, "InBlended", blended, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
               GraphicsApi.bindTexture(pass, "InCarried", carried, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
               GraphicsApi.bindTexture(pass, "InPure", pure, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
               pass.draw(6, 1, 0, 0);
            } catch (Throwable var12) {
               if (pass != null) {
                  try {
                     pass.close();
                  } catch (Throwable var11) {
                     var12.addSuppressed(var11);
                  }
               }

               throw var12;
            }

            if (pass != null) {
               pass.close();
            }

            return true;
         }
      } else {
         return false;
      }
   }

   private RenderPipeline distantPipeline(GpuDevice device) {
      if (this.distantRefused) {
         return null;
      } else {
         if (this.distantPipeline == null) {
            this.distantPipeline = buildDistant();
         }

         if (GraphicsApi.valid(GraphicsApi.compile(device, this.distantPipeline, SOURCE))) {
            return this.distantPipeline;
         } else {
            this.distantRefused = true;
            this.distantPipeline = null;
            Velorium.logger()
               .error(
                  "The far terrain's depth conversion did not compile, so dhDepthTex0 answers the far terrain without its water rather than a depth carrying the world"
               );
            return null;
         }
      }
   }

   private RenderPipeline pipeline(GpuDevice device) {
      if (this.refused) {
         return null;
      } else {
         if (this.pipeline == null) {
            this.pipeline = build();
         }

         if (GraphicsApi.valid(GraphicsApi.compile(device, this.pipeline, SOURCE))) {
            return this.pipeline;
         } else {
            this.refused = true;
            this.pipeline = null;
            Velorium.logger()
               .error(
                  "The depth conversion did not compile, so every depthtex lookup of this pack reads the far plane rather than a depth in the wrong direction"
               );
            return null;
         }
      }
   }

   private static RenderPipeline buildDistant() {
      return RenderPipeline.builder(new Snippet[0])
         .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/distant_window"))
         .withVertexShader(VERTEX_ID)
         .withFragmentShader(DISTANT_FRAGMENT_ID)
         .withBindGroupLayout(BindGroupLayouts.GLOBALS)
         .withBindGroupLayout(GraphicsApi.samplers("InBlended", "InCarried", "InPure"))
         .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
         .withColorTargetState(new ColorTargetState(Optional.empty(), FORMAT, 15))
         .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
         .withCull(false)
         .build();
   }

   private static RenderPipeline build() {
      return RenderPipeline.builder(new Snippet[0])
         .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/depth_window"))
         .withVertexShader(VERTEX_ID)
         .withFragmentShader(FRAGMENT_ID)
         .withBindGroupLayout(BindGroupLayouts.GLOBALS)
         .withBindGroupLayout(GraphicsApi.samplers("InSampler"))
         .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
         .withColorTargetState(new ColorTargetState(Optional.empty(), FORMAT, 15))
         .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
         .withCull(false)
         .build();
   }

   private static TargetSurface close(TargetSurface surface) {
      if (surface != null) {
         surface.close();
      }

      return null;
   }
}
