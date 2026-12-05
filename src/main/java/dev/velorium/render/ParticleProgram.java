package dev.velorium.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import dev.velorium.glsl.PackProgram;
import dev.velorium.pack.target.ChainPlan;
import dev.velorium.pack.target.TargetPlan;
import java.util.List;
import java.util.Set;

final class ParticleProgram extends FamilyProgram {
   private static final String FAMILY = "particles";
   private static final String NAMESPACE = "velorium";
   private static final Set<String> ANSWERED = Set.of();

   private ParticleProgram(GeometryProgram body) {
      super(body);
   }

   static ParticleProgram of(
      PackProgram.Loaded loaded,
      ParticleDraw.Element element,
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
      RenderPipeline game = element.pipeline();
      return new ParticleProgram(
         new GeometryProgram(
            new GeometryProgram.Pass(
               "particles",
               element.element(),
               "velorium",
               ANSWERED,
               false,
               GraphicsApi.colorTarget(game).blendFunction(),
               !element.afterDeferred(),
               false,
               element.afterDeferred(),
               game.getPrimitiveTopology(),
               game.isCull(),
               game.getDepthStencilState(),
               element.stage(),
               null,
               null,
               false
            ),
            bound,
            values,
            load,
            DefaultVertexFormat.PARTICLE,
            writes,
            targets,
            chainRuns
         )
      );
   }

   RenderPipeline prepare(GpuDevice device) {
      return this.body.prepare(device, null, null, null, null, null);
   }

   void texture(GpuTextureView view, GpuSampler sampler) {
      this.body.atlas(view);
      this.body.sampler(sampler);
   }

   boolean plain() {
      return this.body.plain();
   }

   RenderPipeline reshape(GpuDevice device, VertexFormat layout) {
      return this.body.reshape(device, layout);
   }
}
