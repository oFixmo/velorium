package dev.velorium.render;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.RenderPipeline.Snippet;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.Velorium;
import dev.velorium.pack.model.TargetName;
import dev.velorium.pack.target.ChainPlan;
import java.util.Optional;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;
import org.joml.Vector4f;
import org.joml.Vector4fc;

final class FeatureLayer {
   private static final Identifier VERTEX_ID = Identifier.fromNamespaceAndPath("velorium", "pack/features_vertex");
   private static final Identifier FRAGMENT_ID = Identifier.fromNamespaceAndPath("velorium", "pack/features_fragment");
   private static final String SAMPLER = "InSampler";
   private static final String LABEL = "Velorium feature layer";
   private static final Vector4fc TRANSPARENT = new Vector4f(0.0F, 0.0F, 0.0F, 0.0F);
   private static final GpuFormat FORMAT = GpuFormat.RGBA8_UNORM;
   private static final int VERTICES = 6;
   private static final String VERTEX = "#version 460 core\n\nin vec3 Position;\nin vec2 UV0;\n\nout vec2 ofTexCoord;\n\nvoid main() {\n\tofTexCoord = UV0;\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n";
   private static final String FRAGMENT = "#version 460 core\n\nuniform sampler2D InSampler;\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nvoid main() {\n\tofFragData0 = texture(InSampler, ofTexCoord);\n}\n";
   private final ChainPlan.Attachment into;
   private final RenderPipeline pipeline;
   private final ShaderSource source;
   private TextureTarget layer;
   private boolean broken;
   private boolean reported;
   private int brokenWidth;
   private int brokenHeight;

   FeatureLayer(ChainPlan.Attachment into, GpuFormat destination) {
      this.into = into;
      this.source = GraphicsApi.source(
         (id, type) -> {
            if (type == ShaderType.FRAGMENT) {
               return FRAGMENT_ID.equals(id)
                  ? "#version 460 core\n\nuniform sampler2D InSampler;\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nvoid main() {\n\tofFragData0 = texture(InSampler, ofTexCoord);\n}\n"
                  : null;
            } else {
               return VERTEX_ID.equals(id)
                  ? "#version 460 core\n\nin vec3 Position;\nin vec2 UV0;\n\nout vec2 ofTexCoord;\n\nvoid main() {\n\tofTexCoord = UV0;\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n"
                  : null;
            }
         }
      );
      this.pipeline = RenderPipeline.builder(new Snippet[0])
         .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/feature_layer"))
         .withVertexShader(VERTEX_ID)
         .withFragmentShader(FRAGMENT_ID)
         .withBindGroupLayout(BindGroupLayouts.GLOBALS)
         .withBindGroupLayout(GraphicsApi.samplers("InSampler"))
         .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
         .withColorTargetState(new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA), destination, 15))
         .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
         .withCull(false)
         .build();
   }

   GpuTextureView open(GpuDevice device, int width, int height) {
      GeometryHold.flush(() -> "Velorium feature layer allocation");
      if (width > 0 && height > 0) {
         if (this.broken && (width != this.brokenWidth || height != this.brokenHeight)) {
            this.broken = false;
         }

         if (this.broken) {
            return null;
         } else {
            if (this.layer != null && (this.layer.width != width || this.layer.height != height)) {
               this.layer.destroyBuffers();
               this.layer = null;
            }

            if (this.layer == null) {
               try {
                  this.layer = GraphicsApi.textureTarget("Velorium features", width, height, false, FORMAT);
               } catch (GpuDeviceLossException var5) {
                  throw var5;
               } catch (RuntimeException var6) {
                  this.broken = true;
                  this.brokenWidth = width;
                  this.brokenHeight = height;
                  Velorium.logger()
                     .error(
                        "Velorium could not allocate the feature layer at {}x{}, so the game's translucent features stay on the game's target until the screen is another size",
                        new Object[]{width, height, var6}
                     );
                  return null;
               }
            }

            device.createCommandEncoder().clearColorTexture(this.layer.getColorTexture(), TRANSPARENT);
            return this.layer.getColorTextureView();
         }
      } else {
         return null;
      }
   }

   boolean prepare(GpuDevice device) {
      if (GraphicsApi.valid(GraphicsApi.compile(device, this.pipeline, this.source))) {
         return true;
      } else {
         if (!this.reported) {
            this.reported = true;
            Velorium.logger()
               .error(
                  "The feature layer did not compile, so the game's translucent features are not composed onto {}", TargetName.canonical(this.into.target())
               );
         }

         return false;
      }
   }

   ChainPlan.Attachment into() {
      return this.into;
   }

   void compose(CommandEncoder encoder, GpuBuffer quad, GpuTextureView into, Optional<Vector4fc> clear) {
      if (this.layer != null && quad != null && into != null) {
         RenderPass pass = encoder.createRenderPass(() -> "Velorium feature layer", into, clear);

         try {
            GraphicsApi.setPipeline(pass, this.pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setVertexBuffer(0, quad.slice());
            GraphicsApi.bindTexture(pass, "InSampler", this.layer.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.draw(6, 1, 0, 0);
         } catch (Throwable var9) {
            if (pass != null) {
               try {
                  pass.close();
               } catch (Throwable var8) {
                  var9.addSuppressed(var8);
               }
            }

            throw var9;
         }

         if (pass != null) {
            pass.close();
         }
      }
   }

   void release() {
      if (this.layer != null) {
         this.layer.destroyBuffers();
         this.layer = null;
      }
   }
}
