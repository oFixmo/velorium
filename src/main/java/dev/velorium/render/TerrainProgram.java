package dev.velorium.render;

import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import dev.velorium.Velorium;
import dev.velorium.glsl.PackProgram;
import dev.velorium.glsl.SodiumVertex;
import dev.velorium.glsl.VertexInputs;
import dev.velorium.pack.model.TargetSize;
import dev.velorium.pack.program.TerrainPass;
import dev.velorium.pack.source.OpenedPack;
import dev.velorium.pack.target.ChainPlan;
import dev.velorium.pack.target.TargetPlan;
import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public final class TerrainProgram extends FamilyProgram {
   private static final String NAMESPACE = "velorium_sodium";
   private static final String FAMILY = "chunk";

   private TerrainProgram(
      TerrainPass pass,
      PackProgram.Loaded loaded,
      PackValues values,
      int load,
      VertexFormat format,
      List<ChainPlan.Attachment> writes,
      ColorTargets targets,
      boolean chainRuns
   ) {
      super(
         new GeometryProgram(
            new GeometryProgram.Pass(
               "chunk",
               pass.name().toLowerCase(Locale.ROOT),
               "velorium_sodium",
               SodiumVertex.ANSWERED,
               pass.shadow(),
               pass.blended() ? Optional.of(BlendFunction.TRANSLUCENT) : Optional.empty(),
               pass.covers(),
               false,
               pass.afterDeferred(),
               PrimitiveTopology.QUADS,
               !pass.shadow(),
               depthState(pass),
               pass.stage(),
               null,
               null,
               false
            ),
            loaded,
            values,
            load,
            format,
            writes,
            targets,
            chainRuns
         )
      );
   }

   @Override
   public boolean warmAhead(AheadCompiler compiler) {
      return false;
   }

   @Override
   public void discardAhead() {
   }

   private static DepthStencilState depthState(TerrainPass pass) {
      return pass.shadow() ? new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, true) : DepthStencilState.DEFAULT;
   }

   static PackProgram.Terrain read(OpenedPack pack, String place, PackValues values) throws IOException {
      VertexInputs inputs = values.separateAo() ? VertexInputs.TERRAIN_SEPARATE_AO : VertexInputs.TERRAIN;
      PackProgram.Terrain read = PackProgram.loadTerrain(pack, place, inputs);
      if (read.programs().isEmpty()) {
         Velorium.logger()
            .warn(
               "{} serves no terrain program with both stages in {}, so the world keeps the game's own shader",
               pack.packPath().getFileName(),
               place.isEmpty() ? "its root" : place
            );
      }

      return read;
   }

   static Map<TerrainPass, TerrainProgram> build(
      Map<TerrainPass, PackProgram.Loaded> loaded,
      PackValues values,
      int load,
      VertexFormat format,
      ChainPlan plan,
      TargetPlan chainTargets,
      boolean chainRuns,
      ColorTargets targets
   ) {
      try {
         Map<TerrainPass, TerrainProgram> programs = new EnumMap<>(TerrainPass.class);
         loaded.forEach(
            (pass, one) -> {
               String servedBy = one.path().substring(one.path().lastIndexOf(47) + 1);
               PackProgram.Loaded bound = one.rebind(
                  chainTargets, pass.afterDeferred() ? chainTargets.schedule().stepAfterDeferred(servedBy) : chainTargets.schedule().step(servedBy)
               );
               List<ChainPlan.Attachment> writes = plan.geometry(pass)
                  .filter(
                     geometry -> {
                        if (geometry.size().equals(TargetSize.ofScreen())) {
                           return true;
                        } else {
                           Velorium.logger()
                              .warn(
                                 "{} writes targets the pack asked to be scaled, so they cannot share a pass with the game's own target and its other draw buffers are written nowhere",
                                 servedBy
                              );
                           return false;
                        }
                     }
                  )
                  .map(ChainPlan.Pass::attachments)
                  .orElse(List.of());
               programs.put(pass, new TerrainProgram(pass, bound, values, load, format, writes, targets, chainRuns));
            }
         );
         return programs;
      } catch (RuntimeException var9) {
         Velorium.logger().error("Could not equip the terrain programs, so the world keeps the game's own shader", var9);
         return Map.of();
      }
   }

   static boolean carries(VertexFormat format, List<String> carried) {
      List<String> elements = format.getElements().stream().<String>map(VertexFormatElement::name).toList();
      if (elements.equals(carried)) {
         return true;
      } else {
         Velorium.logger()
            .error(
               "The chunk mesh carries {} and these programs declare {}, so no terrain program can be drawn and this pack is put away rather than drawn by halves",
               elements,
               carried
            );
         return false;
      }
   }

   RenderPipeline prepare(GpuDevice device, GpuTextureView atlas) {
      return this.body.prepare(device, atlas);
   }

   void sampler(GpuSampler sampler) {
      this.body.sampler(sampler);
   }

   boolean servable() {
      return this.body.servable();
   }

   boolean covers() {
      return this.body.covers();
   }
}
