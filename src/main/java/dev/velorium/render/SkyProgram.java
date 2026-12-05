package dev.velorium.render;

import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.glsl.PackProgram;
import dev.velorium.glsl.SkyVertex;
import dev.velorium.pack.target.ChainPlan;
import dev.velorium.pack.target.TargetPlan;
import java.util.List;
import java.util.Set;
import org.joml.Matrix4fc;
import org.joml.Vector4fc;

final class SkyProgram extends FamilyProgram {
   private static final String FAMILY = "sky";
   private static final String NAMESPACE = "velorium";

   private SkyProgram(GeometryProgram body) {
      super(body);
   }

   static SkyProgram of(
      PackProgram.Loaded loaded,
      SkyDraw.Element element,
      PackValues values,
      int load,
      List<ChainPlan.Attachment> writes,
      TargetPlan chainTargets,
      ColorTargets targets,
      boolean chainRuns
   ) {
      String servedBy = loaded.path().substring(loaded.path().lastIndexOf(47) + 1);
      PackProgram.Loaded bound = loaded.rebind(chainTargets, chainTargets.schedule().step(servedBy));
      return new SkyProgram(
         new GeometryProgram(
            new GeometryProgram.Pass(
               "sky",
               element.element(),
               "velorium",
               Set.copyOf(SkyVertex.ATTRIBUTES),
               false,
               element.blend(),
               element.covers(),
               true,
               false,
               element.topology(),
               true,
               null,
               element.stage(),
               null,
               null,
               false
            ),
            bound,
            values,
            load,
            element.format(),
            writes,
            targets,
            chainRuns
         )
      );
   }

   RenderPipeline prepare(GpuDevice device, Matrix4fc modelView, Vector4fc colour) {
      return this.body.prepare(device, null, modelView, null, colour, null);
   }

   void texture(GpuTextureView view, GpuSampler sampler) {
      this.body.atlas(view);
      this.body.sampler(sampler);
   }
}
