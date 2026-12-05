package dev.velorium.render;

import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.glsl.EntityVertex;
import dev.velorium.glsl.LinesVertex;
import dev.velorium.glsl.MovingBlockVertex;
import dev.velorium.glsl.PackProgram;
import dev.velorium.pack.model.ProgramFallbacks;
import dev.velorium.pack.target.ChainPlan;
import dev.velorium.pack.target.TargetPlan;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.joml.Matrix4fc;

final class EntityProgram extends FamilyProgram {
   private static final String FAMILY = "entity";
   private static final String NAMESPACE = "velorium";

   private static Set<String> answered(EntityDraw.Element element) {
      if (element.glint() || element.text()) {
         return Set.of();
      } else if (element.movingBlock()) {
         return MovingBlockVertex.ANSWERED;
      } else {
         return element.lines() ? LinesVertex.ANSWERED : EntityVertex.ANSWERED;
      }
   }

   private EntityProgram(GeometryProgram body) {
      super(body);
   }

   static EntityProgram of(
      PackProgram.Loaded loaded,
      EntityDraw.Element element,
      PackValues values,
      int load,
      List<ChainPlan.Attachment> writes,
      TargetPlan chainTargets,
      ColorTargets targets,
      boolean chainRuns
   ) {
      String servedBy = loaded.path().substring(loaded.path().lastIndexOf(47) + 1);
      boolean shadow = element.shadow();
      boolean afterStage = element.afterStage();
      PackProgram.Loaded bound = loaded.rebind(
         chainTargets, afterStage ? chainTargets.schedule().stepAfterDeferred(servedBy) : chainTargets.schedule().step(servedBy)
      );
      RenderPipeline game = element.pipeline();
      return new EntityProgram(
         new GeometryProgram(
            new GeometryProgram.Pass(
               "entity",
               element.element(),
               "velorium",
               answered(element),
               shadow,
               shadow ? Optional.empty() : BlendFunctions.of(ProgramFallbacks.blendOverride(element.program()), GraphicsApi.colorTarget(game).blendFunction()),
               element.covers(),
               false,
               afterStage,
               game.getPrimitiveTopology(),
               game.isCull(),
               shadow ? intoMap(game.getDepthStencilState()) : game.getDepthStencilState(),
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

   private static DepthStencilState intoMap(DepthStencilState state) {
      return state == null
         ? null
         : new DepthStencilState(mirrored(state.depthTest()), state.writeDepth(), -state.depthBiasScaleFactor(), -state.depthBiasConstant());
   }

   private static CompareOp mirrored(CompareOp op) {
      return switch (op) {
         case LESS_THAN -> CompareOp.GREATER_THAN;
         case LESS_THAN_OR_EQUAL -> CompareOp.GREATER_THAN_OR_EQUAL;
         case GREATER_THAN -> CompareOp.LESS_THAN;
         case GREATER_THAN_OR_EQUAL -> CompareOp.LESS_THAN_OR_EQUAL;
         default -> op;
      };
   }

   RenderPipeline prepare(GpuDevice device, Matrix4fc modelView, Matrix4fc bob, Matrix4fc projection) {
      return this.body.prepare(device, null, modelView, bob, null, projection);
   }

   void texture(GpuTextureView view, GpuSampler sampler) {
      this.body.atlas(view);
      this.body.sampler(sampler);
   }

   boolean plain() {
      return this.body.plain();
   }

   boolean readsGameTransforms() {
      return this.body.readsGameTransforms();
   }
}
