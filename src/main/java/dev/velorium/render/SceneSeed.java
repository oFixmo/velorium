package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPass.RenderArea;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.RenderPipeline.Builder;
import com.mojang.renderpearl.api.pipeline.RenderPipeline.Snippet;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.Velorium;
import dev.velorium.pack.model.TargetName;
import dev.velorium.pack.target.ChainPlan;
import dev.velorium.pack.target.TargetSchedule;
import dev.velorium.uniform.ClipSpace;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;
import org.joml.Vector4fc;

final class SceneSeed {
   private static final Identifier VERTEX_ID = Identifier.fromNamespaceAndPath("velorium", "pack/seed_vertex");
   private static final Identifier FRAGMENT_ID = Identifier.fromNamespaceAndPath("velorium", "pack/seed_fragment");
   private static final Identifier EMPTY_FRAGMENT_ID = Identifier.fromNamespaceAndPath("velorium", "pack/seed_empty_fragment");
   private static final String SAMPLER = "InSampler";
   private static final String COVERAGE = "CoverageSampler";
   private static final String DEPTH = "DepthSampler";
   private static final String DISTANT = "DistantSampler";
   private static final String LABEL = "Velorium scene seed";
   private static final String EMPTY_LABEL = "Velorium scene seed gbuffer";
   private static final int SLACK_EPSILONS = 4;
   private static final String IN_FRONT = String.format(
      Locale.ROOT,
      "bool ofInFront(float live, float mask) {\n\treturn %s > abs(mask) * (%d.0 * 1.1920929e-7);\n}\n",
      ClipSpace.REVERSED.z < 0.0F ? "live - mask" : "mask - live",
      4
   );
   private static final String WRITTEN = ClipSpace.REVERSED.z < 0.0F ? ">= 0.0" : "<= 1.0";
   private static final String REAL = ClipSpace.REVERSED.z < 0.0F ? "> 0.0" : "< 1.0";
   private static final int VERTICES = 6;
   private static final String VERTEX = "#version 460 core\n\nin vec3 Position;\nin vec2 UV0;\n\nout vec2 ofTexCoord;\n\nvoid main() {\n\tofTexCoord = UV0;\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n";
   private static final String FRAGMENT = String.format(
      Locale.ROOT,
      "#version 460 core\n\nuniform sampler2D InSampler;\nuniform sampler2D CoverageSampler;\nuniform sampler2D DepthSampler;\nuniform sampler2D DistantSampler;\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\n%s\nvoid main() {\n\tfloat live = texture(DepthSampler, ofTexCoord).r;\n\tbool infront = ofInFront(live, texture(CoverageSampler, ofTexCoord).r);\n\tif (!infront) {\n\t\tdiscard;\n\t}\n\n\tbool farTerrain = texture(DistantSampler, ofTexCoord).r %s;\n\tbool gameDrew = live %s;\n\tif (farTerrain && !gameDrew) {\n\t\tdiscard;\n\t}\n\n\tofFragData0 = texture(InSampler, ofTexCoord);\n}\n",
      IN_FRONT,
      REAL,
      REAL
   );
   private final ChainPlan.Seed seed;
   private final List<SceneSeed.Extra> extras;
   private final RenderPipeline pipeline;
   private final RenderPipeline empties;
   private final ShaderSource source;
   private final String emptyFragment;
   private boolean emptying;
   private boolean reported;
   private boolean saidNoEmptying;

   SceneSeed(ChainPlan.Seed seed, GpuFormat destination, List<SceneSeed.Extra> extras) {
      this.seed = seed;
      this.extras = List.copyOf(extras);
      this.emptyFragment = this.extras.isEmpty() ? null : emptyFragmentOf(this.extras);
      this.source = GraphicsApi.source(
         (id, type) -> {
            if (type == ShaderType.FRAGMENT) {
               if (FRAGMENT_ID.equals(id)) {
                  return FRAGMENT;
               } else {
                  return EMPTY_FRAGMENT_ID.equals(id) ? this.emptyFragment : null;
               }
            } else {
               return VERTEX_ID.equals(id)
                  ? "#version 460 core\n\nin vec3 Position;\nin vec2 UV0;\n\nout vec2 ofTexCoord;\n\nvoid main() {\n\tofTexCoord = UV0;\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n"
                  : null;
            }
         }
      );
      this.pipeline = RenderPipeline.builder(new Snippet[0])
         .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/scene_seed"))
         .withVertexShader(VERTEX_ID)
         .withFragmentShader(FRAGMENT_ID)
         .withBindGroupLayout(BindGroupLayouts.GLOBALS)
         .withBindGroupLayout(GraphicsApi.samplers("InSampler", "CoverageSampler", "DepthSampler", "DistantSampler"))
         .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
         .withColorTargetState(new ColorTargetState(Optional.empty(), destination, 15))
         .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
         .withCull(false)
         .build();
      this.empties = this.extras.isEmpty() ? null : emptiesPipeline(this.extras);
   }

   private static RenderPipeline emptiesPipeline(List<SceneSeed.Extra> extras) {
      Builder builder = RenderPipeline.builder(new Snippet[0])
         .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/seed_empty"))
         .withVertexShader(VERTEX_ID)
         .withFragmentShader(EMPTY_FRAGMENT_ID)
         .withBindGroupLayout(BindGroupLayouts.GLOBALS)
         .withBindGroupLayout(GraphicsApi.samplers("CoverageSampler", "DepthSampler"))
         .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
         .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
         .withCull(false);

      for (int slot = 0; slot < extras.size(); slot++) {
         builder.withColorTargetState(slot, new ColorTargetState(Optional.empty(), extras.get(slot).format(), 15));
      }

      return builder.build();
   }

   private static String emptyFragmentOf(List<SceneSeed.Extra> extras) {
      StringBuilder outputs = new StringBuilder();
      StringBuilder empties = new StringBuilder();

      for (int slot = 0; slot < extras.size(); slot++) {
         outputs.append("layout(location = ").append(slot).append(") out vec4 ofFragData").append(slot).append(";\n");
         empties.append("\n\tofFragData").append(slot).append(" = ").append(literal(extras.get(slot).empty())).append(';');
      }

      return String.format(
         Locale.ROOT,
         "#version 460 core\n\nuniform sampler2D CoverageSampler;\nuniform sampler2D DepthSampler;\n\nin vec2 ofTexCoord;\n\n%s\n%s\nvoid main() {\n\tfloat mask = texture(CoverageSampler, ofTexCoord).r;\n\tbool mine = mask %s;\n\tbool infront = ofInFront(texture(DepthSampler, ofTexCoord).r, mask);\n\tif (!mine || !infront) {\n\t\tdiscard;\n\t}\n%s\n}\n",
         outputs,
         IN_FRONT,
         WRITTEN,
         empties
      );
   }

   private static String literal(Vector4fc colour) {
      return String.format(Locale.ROOT, "vec4(%s, %s, %s, %s)", colour.x(), colour.y(), colour.z(), colour.w());
   }

   List<Integer> emptied() {
      return this.extras.stream().map(SceneSeed.Extra::target).toList();
   }

   boolean prepare(GpuDevice device) {
      if (!GraphicsApi.valid(GraphicsApi.compile(device, this.pipeline, this.source))) {
         if (!this.reported) {
            this.reported = true;
            Velorium.logger().error("The scene seed did not compile, {} keeps its clear colour", TargetName.canonical(this.seed.target()));
         }

         return false;
      } else {
         this.emptying = this.empties != null && GraphicsApi.valid(GraphicsApi.compile(device, this.empties, this.source));
         if (this.empties != null && !this.emptying && !this.saidNoEmptying) {
            this.saidNoEmptying = true;
            Velorium.logger()
               .error(
                  "The scene seed's gbuffer pass did not compile, so {} keep what the pack's own terrain wrote where the game drew in front of it, and the deferred stage lights the game's colour with them",
                  this.emptied().stream().map(TargetName::canonical).toList()
               );
         }

         return true;
      }
   }

   boolean draw(
      CommandEncoder encoder, GpuBuffer quad, GpuTextureView scene, GpuTextureView covered, GpuTextureView live, GpuTextureView distant, ColorTargets targets
   ) {
      GpuTextureView into = targets.view(this.seed.target(), this.seed.side());
      if (quad != null && scene != null && covered != null && live != null && distant != null && into != null) {
         RenderPass pass = encoder.createRenderPass(() -> "Velorium scene seed", into, Optional.empty());

         try {
            GraphicsApi.setPipeline(pass, this.pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setVertexBuffer(0, quad.slice());
            GraphicsApi.bindTexture(pass, "InSampler", scene, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            GraphicsApi.bindTexture(pass, "CoverageSampler", covered, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            GraphicsApi.bindTexture(pass, "DepthSampler", live, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            GraphicsApi.bindTexture(pass, "DistantSampler", distant, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.draw(6, 1, 0, 0);
         } catch (Throwable var13) {
            if (pass != null) {
               try {
                  pass.close();
               } catch (Throwable var12) {
                  var13.addSuppressed(var12);
               }
            }

            throw var13;
         }

         if (pass != null) {
            pass.close();
         }

         return !this.emptying || this.empty(encoder, quad, covered, live, targets);
      } else {
         return false;
      }
   }

   private boolean empty(CommandEncoder encoder, GpuBuffer quad, GpuTextureView covered, GpuTextureView live, ColorTargets targets) {
      PassDescriptor descriptor = PassDescriptor.create(() -> "Velorium scene seed gbuffer");
      int width = 0;
      int height = 0;

      for (SceneSeed.Extra extra : this.extras) {
         GpuTextureView view = targets.view(extra.target(), extra.side());
         if (view == null) {
            return false;
         }

         if (width == 0) {
            width = view.getWidth(0);
            height = view.getHeight(0);
         } else if (view.getWidth(0) != width || view.getHeight(0) != height) {
            return false;
         }

         descriptor.withColorAttachment(view);
      }

      descriptor.withRenderArea(new RenderArea(0, 0, width, height));
      RenderPass pass = encoder.createRenderPass(descriptor.build());

      try {
         GraphicsApi.setPipeline(pass, this.empties);
         RenderSystem.bindDefaultUniforms(pass);
         pass.setVertexBuffer(0, quad.slice());
         GraphicsApi.bindTexture(pass, "CoverageSampler", covered, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
         GraphicsApi.bindTexture(pass, "DepthSampler", live, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
         pass.draw(6, 1, 0, 0);
      } catch (Throwable var13) {
         if (pass != null) {
            try {
               pass.close();
            } catch (Throwable var12) {
               var13.addSuppressed(var12);
            }
         }

         throw var13;
      }

      if (pass != null) {
         pass.close();
      }

      return true;
   }

   record Extra(int target, TargetSchedule.Side side, GpuFormat format, Vector4fc empty) {
   }
}
