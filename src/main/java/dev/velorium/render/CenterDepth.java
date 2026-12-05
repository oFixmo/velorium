package dev.velorium.render;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice.MappedView;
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
import dev.velorium.uniform.Smoothed;
import java.util.Optional;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.resources.Identifier;

final class CenterDepth {
   private static final Identifier VERTEX_ID = Identifier.fromNamespaceAndPath("velorium", "pack/center_depth_vertex");
   private static final Identifier FRAGMENT_ID = Identifier.fromNamespaceAndPath("velorium", "pack/center_depth_fragment");
   private static final String SCENE = "InSampler";
   private static final String BEFORE = "PrevSampler";
   private static final String UNIFORM_BLOCK = "OfCenterDepth";
   private static final int BLOCK_BYTES = 16;
   private static final int VERTICES = 6;
   private static final GpuFormat FORMAT = GpuFormat.R32_FLOAT;
   private static final int SURFACES = 2;
   private static final String LABEL = "Velorium centre depth";
   private static final String VERTEX = "#version 460 core\n\nin vec3 Position;\nin vec2 UV0;\n\nout vec2 ofTexCoord;\n\nvoid main() {\n\tofTexCoord = UV0;\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n";
   private static final String FRAGMENT = "#version 460 core\n\nuniform sampler2D InSampler;\nuniform sampler2D PrevSampler;\n\nlayout(std140) uniform OfCenterDepth {\n\tfloat of_CenterBlend;\n};\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nvoid main() {\n\tfloat here = texture(InSampler, ofTexCoord).r;\n\tfloat before = texture(PrevSampler, ofTexCoord).r;\n\n\tif (isnan(before)) {\n\t\tbefore = here;\n\t}\n\n\tofFragData0 = vec4(mix(before, here, of_CenterBlend));\n}\n";
   private static final ShaderSource SOURCE = GraphicsApi.source(
      (id, type) -> {
         if (type == ShaderType.FRAGMENT) {
            return FRAGMENT_ID.equals(id)
               ? "#version 460 core\n\nuniform sampler2D InSampler;\nuniform sampler2D PrevSampler;\n\nlayout(std140) uniform OfCenterDepth {\n\tfloat of_CenterBlend;\n};\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nvoid main() {\n\tfloat here = texture(InSampler, ofTexCoord).r;\n\tfloat before = texture(PrevSampler, ofTexCoord).r;\n\n\tif (isnan(before)) {\n\t\tbefore = here;\n\t}\n\n\tofFragData0 = vec4(mix(before, here, of_CenterBlend));\n}\n"
               : null;
         } else {
            return VERTEX_ID.equals(id)
               ? "#version 460 core\n\nin vec3 Position;\nin vec2 UV0;\n\nout vec2 ofTexCoord;\n\nvoid main() {\n\tofTexCoord = UV0;\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n"
               : null;
         }
      }
   );
   private RenderPipeline pipeline;
   private boolean refused;
   private TargetSurface[] texels;
   private MappableRingBuffer factor;
   private int current;
   private boolean primed;

   GpuTextureView view() {
      return this.primed ? this.texels[this.current].view() : null;
   }

   void sample(CommandEncoder encoder, GpuDevice device, GpuBuffer quad, GpuTextureView opaque, float halfLife, float seconds) {
      if (quad != null && opaque != null && this.ensure()) {
         RenderPipeline compiled = this.pipeline(device);
         if (compiled != null) {
            int into = 1 - this.current;
            float blend = this.blend(halfLife, seconds);
            this.factor.rotate();
            MappedView view = this.factor.currentBuffer().map(false, true);

            try {
               Std140Builder.intoBuffer(view.data()).putFloat(blend);
            } catch (Throwable var16) {
               if (view != null) {
                  try {
                     view.close();
                  } catch (Throwable var14) {
                     var16.addSuppressed(var14);
                  }
               }

               throw var16;
            }

            if (view != null) {
               view.close();
            }

            RenderPass pass = encoder.createRenderPass(() -> "Velorium centre depth", this.texels[into].view(), Optional.empty());

            try {
               GraphicsApi.setPipeline(pass, compiled);
               RenderSystem.bindDefaultUniforms(pass);
               pass.setUniform("OfCenterDepth", this.factor.currentBuffer());
               pass.setVertexBuffer(0, quad.slice());
               GraphicsApi.bindTexture(pass, "InSampler", opaque, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
               GraphicsApi.bindTexture(pass, "PrevSampler", this.texels[this.current].view(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
               pass.draw(6, 1, 0, 0);
            } catch (Throwable var15) {
               if (pass != null) {
                  try {
                     pass.close();
                  } catch (Throwable var13) {
                     var15.addSuppressed(var13);
                  }
               }

               throw var15;
            }

            if (pass != null) {
               pass.close();
            }

            this.current = into;
            this.primed = true;
         }
      }
   }

   private float blend(float halfLife, float seconds) {
      if (!this.primed) {
         return 1.0F;
      } else {
         return seconds > 0.0F ? Smoothed.blend(halfLife, seconds) : 0.0F;
      }
   }

   void release() {
      if (this.texels != null) {
         for (TargetSurface texel : this.texels) {
            if (texel != null) {
               texel.close();
            }
         }

         this.texels = null;
      }

      if (this.factor != null) {
         this.factor.close();
         this.factor = null;
      }

      this.current = 0;
      this.primed = false;
   }

   private boolean ensure() {
      if (this.refused) {
         return false;
      } else if (this.texels != null) {
         return true;
      } else {
         try {
            this.texels = new TargetSurface[2];
            this.texels[0] = new TargetSurface("Velorium centre depth", FORMAT, false, 1, 1);
            this.texels[1] = new TargetSurface("Velorium centre depth, the frame before", FORMAT, false, 1, 1);
            this.factor = new MappableRingBuffer(() -> "Velorium centre depth", 130, 16);
            return true;
         } catch (GpuDeviceLossException var2) {
            throw var2;
         } catch (RuntimeException var3) {
            this.release();
            this.refused = true;
            Velorium.logger()
               .error(
                  "Velorium could not allocate the two texels the smoothed centre depth is kept in, so every read of centerDepthSmooth in this pack stands at the far plane",
                  var3
               );
            return false;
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
            this.release();
            this.refused = true;
            this.pipeline = null;
            Velorium.logger().error("The centre depth pass did not compile, so every read of centerDepthSmooth in this pack stands at the far plane");
            return null;
         }
      }
   }

   private static RenderPipeline build() {
      return RenderPipeline.builder(new Snippet[0])
         .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/center_depth"))
         .withVertexShader(VERTEX_ID)
         .withFragmentShader(FRAGMENT_ID)
         .withBindGroupLayout(BindGroupLayouts.GLOBALS)
         .withBindGroupLayout(GraphicsApi.blockAndSamplers("OfCenterDepth", "InSampler", "PrevSampler"))
         .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
         .withColorTargetState(new ColorTargetState(Optional.empty(), FORMAT, 15))
         .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
         .withCull(false)
         .build();
   }
}
