package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.Velorium;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;

/**
 * The fallback frame: when one of a pack's geometry programs does not
 * compile, the game draws that geometry itself, and the scene seed lays
 * the game's colour into the pack's albedo target — where the deferred
 * stage then lights it with the gbuffer companions the pack's own
 * geometry left there, which at those pixels are the clear colours:
 * no lightmap, no normal. Packs whose layout keeps a lit clear colour
 * (the classic colortex1) survive that; packs like Derivative, whose
 * lightmap target clears to black, shade the game's drawing to black.
 *
 * This class keeps the game's own drawing of those pixels — colour and
 * the seed's gate, frozen at seed time — and lays it over the pack's
 * finished picture at the end of the frame, exactly as the game lit it.
 * It exists only for chains with a refused geometry program; a chain
 * whose programs all compile never captures and never composites.
 */
final class FallbackFrame {
   private static final Identifier VERTEX_ID = Identifier.fromNamespaceAndPath("velorium", "pack/fallback_vertex");
   private static final Identifier CAPTURE_ID = Identifier.fromNamespaceAndPath("velorium", "pack/fallback_capture");
   private static final Identifier COMPOSITE_ID = Identifier.fromNamespaceAndPath("velorium", "pack/fallback_composite");
   private static final String CAPTURE_LABEL = "Velorium fallback frame capture";
   private static final String COMPOSITE_LABEL = "Velorium fallback frame";
   private static final GpuFormat FORMAT = GpuFormat.RGBA8_UNORM;
   private static final String VERTEX = "#version 460 core\n\nin vec3 Position;\nin vec2 UV0;\n\nout vec2 ofTexCoord;\n\nvoid main() {\n\tofTexCoord = UV0;\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n";
   private static final String CAPTURE = String.format(
      Locale.ROOT,
      "#version 460 core\n\nuniform sampler2D InSampler;\nuniform sampler2D CoverageSampler;\nuniform sampler2D DepthSampler;\nuniform sampler2D DistantSampler;\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\n%s\nvoid main() {\n\tfloat live = texture(DepthSampler, ofTexCoord).r;\n\tbool infront = ofInFront(live, texture(CoverageSampler, ofTexCoord).r);\n\tbool farTerrain = texture(DistantSampler, ofTexCoord).r %s;\n\tbool gameDrew = live %s;\n\tif (!infront || (farTerrain && !gameDrew)) {\n\t\tofFragData0 = vec4(0.0, 0.0, 0.0, 0.0);\n\t\treturn;\n\t}\n\n\tofFragData0 = vec4(texture(InSampler, ofTexCoord).rgb, 1.0);\n}\n",
      SceneSeed.IN_FRONT,
      SceneSeed.REAL,
      SceneSeed.REAL
   );
   private static final String COMPOSITE = "#version 460 core\n\nuniform sampler2D SnapshotSampler;\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nvoid main() {\n\tvec4 snap = texture(SnapshotSampler, ofTexCoord);\n\tif (snap.a < 0.5) {\n\t\tdiscard;\n\t}\n\n\tofFragData0 = vec4(snap.rgb, 1.0);\n}\n";
   private final RenderPipeline capturePipeline;
   private final RenderPipeline compositePipeline;
   private final ShaderSource source;
   private TargetSurface snapshot;
   private boolean captured;
   private boolean reported;

   FallbackFrame() {
      this.source = GraphicsApi.source(
         (id, type) -> {
            if (type == ShaderType.FRAGMENT) {
               if (CAPTURE_ID.equals(id)) {
                  return CAPTURE;
               } else {
                  return COMPOSITE_ID.equals(id) ? COMPOSITE : null;
               }
            } else {
               return VERTEX_ID.equals(id) ? VERTEX : null;
            }
         }
      );
      this.capturePipeline = RenderPipeline.builder(new RenderPipeline.Snippet[0])
         .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/fallback_capture"))
         .withVertexShader(VERTEX_ID)
         .withFragmentShader(CAPTURE_ID)
         .withBindGroupLayout(BindGroupLayouts.GLOBALS)
         .withBindGroupLayout(GraphicsApi.samplers("InSampler", "CoverageSampler", "DepthSampler", "DistantSampler"))
         .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
         .withColorTargetState(new ColorTargetState(Optional.empty(), FORMAT, 15))
         .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
         .withCull(false)
         .build();
      this.compositePipeline = RenderPipeline.builder(new RenderPipeline.Snippet[0])
         .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/fallback_composite"))
         .withVertexShader(VERTEX_ID)
         .withFragmentShader(COMPOSITE_ID)
         .withBindGroupLayout(BindGroupLayouts.GLOBALS)
         .withBindGroupLayout(GraphicsApi.samplers("SnapshotSampler"))
         .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
         .withColorTargetState(new ColorTargetState(Optional.empty(), FORMAT, 7))
         .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
         .withCull(false)
         .build();
   }

   boolean prepare(GpuDevice device) {
      boolean ok = GraphicsApi.valid(GraphicsApi.compile(device, this.capturePipeline, this.source))
         && GraphicsApi.valid(GraphicsApi.compile(device, this.compositePipeline, this.source));
      if (!ok && !this.reported) {
         this.reported = true;
         Velorium.logger()
            .error(
               "The fallback frame did not compile, so what the game draws in this pack's place is lit by the pack from its gbuffer companions, as it was before"
            );
      }

      return ok;
   }

   boolean captured() {
      return this.captured;
   }

   void forget() {
      this.captured = false;
   }

   boolean capture(
      CommandEncoder encoder, GpuBuffer quad, GpuTextureView scene, GpuTextureView covered, GpuTextureView live, GpuTextureView distant
   ) {
      if (quad == null || scene == null || covered == null || live == null || distant == null) {
         return false;
      } else {
         int width = scene.getWidth(0);
         int height = scene.getHeight(0);
         if (this.snapshot == null) {
            this.snapshot = new TargetSurface(CAPTURE_LABEL, FORMAT, false, width, height);
         } else if (this.snapshot.width() != width || this.snapshot.height() != height) {
            this.snapshot.resize(width, height);
         }

         GpuTextureView into = this.snapshot.view();
         if (into == null) {
            return false;
         } else {
            RenderPass pass = encoder.createRenderPass(() -> CAPTURE_LABEL, into, Optional.empty());

            try {
               GraphicsApi.setPipeline(pass, this.capturePipeline);
               RenderSystem.bindDefaultUniforms(pass);
               pass.setVertexBuffer(0, quad.slice());
               GraphicsApi.bindTexture(pass, "InSampler", scene, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
               GraphicsApi.bindTexture(pass, "CoverageSampler", covered, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
               GraphicsApi.bindTexture(pass, "DepthSampler", live, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
               GraphicsApi.bindTexture(pass, "DistantSampler", distant, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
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

            this.captured = true;
            return true;
         }
      }
   }

   boolean composite(CommandEncoder encoder, GpuBuffer quad, GpuTextureView into) {
      this.captured = false;
      if (quad == null || into == null || this.snapshot == null) {
         return false;
      } else {
         GpuTextureView snap = this.snapshot.view();
         if (snap == null) {
            return false;
         } else {
            RenderPass pass = encoder.createRenderPass(() -> COMPOSITE_LABEL, into, Optional.empty());

            try {
               GraphicsApi.setPipeline(pass, this.compositePipeline);
               RenderSystem.bindDefaultUniforms(pass);
               pass.setVertexBuffer(0, quad.slice());
               GraphicsApi.bindTexture(pass, "SnapshotSampler", snap, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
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
         }
      }
   }

   void close() {
      if (this.snapshot != null) {
         this.snapshot.close();
         this.snapshot = null;
      }

      this.captured = false;
   }
}
