package dev.velorium.render;

import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import dev.velorium.dh.DhLods;
import dev.velorium.glsl.DistantVertex;
import dev.velorium.glsl.PackProgram;
import dev.velorium.pack.target.ChainPlan;
import dev.velorium.pack.target.TargetPlan;
import java.util.List;
import java.util.Optional;
import org.joml.Matrix4fc;

final class DistantProgram extends FamilyProgram {
   private static final String FAMILY = "far terrain";
   private static final String NAMESPACE = "velorium";
   private static final DepthStencilState DEPTH = new DepthStencilState(CompareOp.GREATER_THAN, true);
   private static final DepthStencilState SHADOW_DEPTH = new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, true);

   private DistantProgram(GeometryProgram body) {
      super(body);
   }

   static DistantProgram of(
      PackProgram.Loaded loaded,
      DistantDraw.Element element,
      List<String> carried,
      PackValues values,
      int load,
      List<ChainPlan.Attachment> writes,
      TargetPlan chainTargets,
      ColorTargets targets,
      boolean chainRuns
   ) {
      String servedBy = loaded.path().substring(loaded.path().lastIndexOf(47) + 1);
      PackProgram.Loaded bound = loaded.rebind(
         chainTargets, element.afterDeferred() ? chainTargets.schedule().stepAfterDeferred(servedBy) : chainTargets.schedule().step(servedBy)
      );
      VertexFormat format = DistantMesh.format(carried);
      return new DistantProgram(
         new GeometryProgram(
            new GeometryProgram.Pass(
               "far terrain",
               element.element(),
               "velorium",
               DistantVertex.ANSWERED,
               element.shadow(),
               element.afterDeferred() ? Optional.of(BlendFunction.TRANSLUCENT) : Optional.empty(),
               false,
               false,
               element.afterDeferred(),
               PrimitiveTopology.TRIANGLES,
               !element.afterDeferred() && !element.shadow(),
               element.shadow() ? SHADOW_DEPTH : DEPTH,
               element.stage(),
               null,
               "OfDistantSection",
               !element.shadow()
            ),
            bound,
            values,
            load,
            format,
            writes,
            targets,
            chainRuns
         )
      );
   }

   RenderPipeline prepare(GpuDevice device, Matrix4fc projection) {
      return this.body.prepare(device, null, null, null, null, projection);
   }

   boolean plain() {
      return this.body.plain();
   }

   @Override
   public boolean warmAhead(AheadCompiler compiler) {
      return !DhLods.usable() ? false : super.warmAhead(compiler);
   }
}
