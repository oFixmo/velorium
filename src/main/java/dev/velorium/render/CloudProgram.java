package dev.velorium.render;

import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.velorium.glsl.PackProgram;
import dev.velorium.pack.model.RenderStage;
import dev.velorium.pack.target.ChainPlan;
import dev.velorium.pack.target.TargetPlan;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.renderer.BindGroupLayouts;

final class CloudProgram extends FamilyProgram {
   private static final String FAMILY = "cloud";
   private static final String NAMESPACE = "velorium";

   private CloudProgram(GeometryProgram body) {
      super(body);
   }

   static CloudProgram of(
      PackProgram.Loaded loaded,
      boolean fancy,
      PackValues values,
      int load,
      List<ChainPlan.Attachment> writes,
      TargetPlan chainTargets,
      ColorTargets targets,
      boolean chainRuns
   ) {
      String servedBy = loaded.path().substring(loaded.path().lastIndexOf(47) + 1);
      PackProgram.Loaded bound = loaded.rebind(chainTargets, chainTargets.schedule().stepAfterDeferred(servedBy));
      return new CloudProgram(
         new GeometryProgram(
            new GeometryProgram.Pass(
               "cloud",
               fancy ? "fancy" : "flat",
               "velorium",
               Set.of(),
               false,
               Optional.of(BlendFunction.TRANSLUCENT),
               false,
               false,
               true,
               PrimitiveTopology.QUADS,
               fancy,
               DepthStencilState.DEFAULT,
               RenderStage.CLOUDS,
               BindGroupLayouts.CLOUD_INFO,
               null,
               false
            ),
            bound,
            values,
            load,
            null,
            writes,
            targets,
            chainRuns
         )
      );
   }

   RenderPipeline prepare(GpuDevice device) {
      return this.body.prepare(device, null);
   }
}
