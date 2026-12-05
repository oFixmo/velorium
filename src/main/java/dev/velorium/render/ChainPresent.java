package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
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

final class ChainPresent {
   private static final Identifier VERTEX_ID = Identifier.fromNamespaceAndPath("velorium", "pack/present_vertex");
   private static final Identifier FRAGMENT_ID = Identifier.fromNamespaceAndPath("velorium", "pack/present_fragment");
   private static final String SAMPLER = "InSampler";
   private static final String LABEL = "Velorium chain present";
   private static final GpuFormat SCREEN_FORMAT = GpuFormat.RGBA8_UNORM;
   private static final int VERTICES = 6;
   private static final String VERTEX = "#version 460 core\n\nin vec3 Position;\nin vec2 UV0;\n\nout vec2 ofTexCoord;\n\nvoid main() {\n\tofTexCoord = UV0;\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n";
   private static final String FRAGMENT = "#version 460 core\n\nuniform sampler2D InSampler;\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nvoid main() {\n\tofFragData0 = vec4(texture(InSampler, ofTexCoord).rgb, 1.0);\n}\n";
   private final ChainPlan.Attachment from;
   private final RenderPipeline pipeline;
   private final ShaderSource source;
   private boolean reported;

   ChainPresent(ChainPlan.Attachment from) {
      this.from = from;
      this.source = GraphicsApi.source(
         (id, type) -> {
            if (type == ShaderType.FRAGMENT) {
               return FRAGMENT_ID.equals(id)
                  ? "#version 460 core\n\nuniform sampler2D InSampler;\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nvoid main() {\n\tofFragData0 = vec4(texture(InSampler, ofTexCoord).rgb, 1.0);\n}\n"
                  : null;
            } else {
               return VERTEX_ID.equals(id)
                  ? "#version 460 core\n\nin vec3 Position;\nin vec2 UV0;\n\nout vec2 ofTexCoord;\n\nvoid main() {\n\tofTexCoord = UV0;\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n"
                  : null;
            }
         }
      );
      this.pipeline = RenderPipeline.builder(new Snippet[0])
         .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/chain_present"))
         .withVertexShader(VERTEX_ID)
         .withFragmentShader(FRAGMENT_ID)
         .withBindGroupLayout(BindGroupLayouts.GLOBALS)
         .withBindGroupLayout(GraphicsApi.samplers("InSampler"))
         .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
         .withColorTargetState(new ColorTargetState(Optional.empty(), SCREEN_FORMAT, 7))
         .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
         .withCull(false)
         .build();
   }

   CompiledRenderPipeline compiled(GpuDevice device) {
      return GraphicsApi.compile(device, this.pipeline, this.source);
   }

   boolean prepare(GpuDevice device) {
      if (GraphicsApi.valid(this.compiled(device))) {
         return true;
      } else {
         if (!this.reported) {
            this.reported = true;
            Velorium.logger()
               .error(
                  "The pass that brings {} to the screen did not compile, and this pack serves no final, so nothing the chain wrote is shown",
                  TargetName.canonical(this.from.target())
               );
         }

         return false;
      }
   }

   boolean draw(CommandEncoder encoder, GpuBuffer quad, GpuTextureView into, ColorTargets targets) {
      GpuTextureView view = targets.view(this.from.target(), this.from.side());
      if (quad != null && into != null && view != null) {
         RenderPass pass = encoder.createRenderPass(() -> "Velorium chain present", into, Optional.empty());

         try {
            GraphicsApi.setPipeline(pass, this.pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setVertexBuffer(0, quad.slice());
            GraphicsApi.bindTexture(pass, "InSampler", view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.draw(6, 1, 0, 0);
         } catch (Throwable var10) {
            if (pass != null) {
               try {
                  pass.close();
               } catch (Throwable var9) {
                  var10.addSuppressed(var9);
               }
            }

            throw var10;
         }

         if (pass != null) {
            pass.close();
         }

         return true;
      } else {
         return false;
      }
   }
}
