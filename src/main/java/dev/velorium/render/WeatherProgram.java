package dev.velorium.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.glsl.PackProgram;
import dev.velorium.pack.target.ChainPlan;
import dev.velorium.pack.target.TargetPlan;
import java.util.List;
import java.util.Set;

final class WeatherProgram extends FamilyProgram {
   private static final String FAMILY = "weather";
   private static final String NAMESPACE = "velorium";
   private static final Set<String> ANSWERED = Set.of();

   private WeatherProgram(GeometryProgram body) {
      super(body);
   }

   static WeatherProgram of(
      PackProgram.Loaded loaded,
      WeatherDraw.Element element,
      PackValues values,
      int load,
      List<ChainPlan.Attachment> writes,
      TargetPlan chainTargets,
      ColorTargets targets,
      boolean chainRuns
   ) {
      String servedBy = loaded.path().substring(loaded.path().lastIndexOf(47) + 1);
      PackProgram.Loaded bound = loaded.rebind(chainTargets, chainTargets.schedule().stepAfterDeferred(servedBy));
      RenderPipeline game = element.pipeline();
      return new WeatherProgram(
         new GeometryProgram(
            new GeometryProgram.Pass(
               "weather",
               element.element(),
               "velorium",
               ANSWERED,
               false,
               GraphicsApi.colorTarget(game).blendFunction(),
               false,
               false,
               true,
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
}
