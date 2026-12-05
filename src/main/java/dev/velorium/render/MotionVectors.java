package dev.velorium.render;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice.MappedView;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.RenderPipeline.Snippet;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.Velorium;
import dev.velorium.uniform.ClipSpace;
import dev.velorium.uniform.WorldState;
import java.util.Optional;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3dc;

final class MotionVectors {
   private static final Identifier VERTEX_ID = Identifier.fromNamespaceAndPath("velorium", "pack/motion_vectors_vertex");
   private static final Identifier FRAGMENT_ID = Identifier.fromNamespaceAndPath("velorium", "pack/motion_vectors_fragment");
   private static final String SCENE = "DepthSampler";
   private static final String UNIFORM_BLOCK = "OfMotionVectors";
   private static final int BLOCK_BYTES = 144;
   private static final int VERTICES = 6;
   private static final GpuFormat FORMAT = GpuFormat.RG16_FLOAT;
   private static final String LABEL = "Velorium motion vectors";
   private static final String VERTEX = "#version 460 core\n\nin vec3 Position;\n\nvoid main() {\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n";
   private static final String FRAGMENT = String.format(
      "#version 460 core\n\nuniform sampler2D DepthSampler;\n\nlayout(std140) uniform OfMotionVectors {\n\tmat4 of_FromScreen;\n\tmat4 of_ToPreviousClip;\n\tvec2 of_Size;\n\tvec2 of_InverseSize;\n};\n\nlayout(location = 0) out vec2 ofFragData0;\n\nvoid main() {\n\tvec2 uv = gl_FragCoord.xy * of_InverseSize;\n\tfloat depth = (texture(DepthSampler, uv).r - %s) / %s;\n\n\tvec4 here = of_FromScreen * vec4(uv * 2.0 - 1.0, depth, 1.0);\n\tvec4 before = of_ToPreviousClip * (here / here.w);\n\n\t// Behind the previous camera, so there is no previous pixel to point at. Nought says\n\t// the pixel did not move, which is wrong and bounded; anything else off screen would\n\t// be a coordinate an upscaler would go and sample.\n\tif (before.w <= 0.0) {\n\t\tofFragData0 = vec2(0.0);\n\t\treturn;\n\t}\n\n\tvec2 was = (before.xy / before.w) * 0.5 + 0.5;\n\tofFragData0 = (was - uv) * of_Size;\n}\n",
      ClipSpace.REVERSED.w,
      ClipSpace.REVERSED.z
   );
   private static final ShaderSource SOURCE = GraphicsApi.source(
      (id, type) -> {
         if (type == ShaderType.FRAGMENT) {
            return FRAGMENT_ID.equals(id) ? FRAGMENT : null;
         } else {
            return VERTEX_ID.equals(id)
               ? "#version 460 core\n\nin vec3 Position;\n\nvoid main() {\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n"
               : null;
         }
      }
   );
   private final Matrix4f fromScreen = new Matrix4f();
   private final Matrix4f toPreviousClip = new Matrix4f();
   private RenderPipeline pipeline;
   private TargetSurface vectors;
   private MappableRingBuffer block;
   private boolean broken;
   private int brokenWidth;
   private int brokenHeight;
   private boolean refused;
   private boolean drawn;
   private boolean fresh;

   void standDown() {
      this.drawn = false;
      this.release();
   }

   GpuTextureView view() {
      return this.drawn ? this.vectors.view() : null;
   }

   void draw(CommandEncoder encoder, GpuDevice device, GpuBuffer quad, GpuTextureView depth, int width, int height, ViewMatrices view, WorldState world) {
      this.drawn = false;
      if (quad != null && depth != null && this.ensure(width, height)) {
         if (this.fresh) {
            this.fresh = false;
         } else {
            RenderPipeline compiled = this.pipeline(device);
            if (compiled != null) {
               this.fromScreen.set(view.rendered()).mul(view.gbufferModelView()).invert();
               Vector3dc now = world.cameraPosition();
               Vector3dc before = world.previousCameraPosition();
               this.toPreviousClip
                  .set(view.previousRendered())
                  .mul(view.gbufferPreviousModelView())
                  .translate((float)(now.x() - before.x()), (float)(now.y() - before.y()), (float)(now.z() - before.z()));
               this.block.rotate();
               MappedView mapped = this.block.currentBuffer().map(false, true);

               try {
                  Std140Builder.intoBuffer(mapped.data())
                     .putMat4f(this.fromScreen)
                     .putMat4f(this.toPreviousClip)
                     .putVec2(width, height)
                     .putVec2(1.0F / width, 1.0F / height);
               } catch (Throwable var18) {
                  if (mapped != null) {
                     try {
                        mapped.close();
                     } catch (Throwable var16) {
                        var18.addSuppressed(var16);
                     }
                  }

                  throw var18;
               }

               if (mapped != null) {
                  mapped.close();
               }

               RenderPass pass = encoder.createRenderPass(() -> "Velorium motion vectors", this.vectors.view(), Optional.empty());

               try {
                  GraphicsApi.setPipeline(pass, compiled);
                  RenderSystem.bindDefaultUniforms(pass);
                  pass.setUniform("OfMotionVectors", this.block.currentBuffer());
                  pass.setVertexBuffer(0, quad.slice());
                  GraphicsApi.bindTexture(pass, "DepthSampler", depth, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                  pass.draw(6, 1, 0, 0);
               } catch (Throwable var17) {
                  if (pass != null) {
                     try {
                        pass.close();
                     } catch (Throwable var15) {
                        var17.addSuppressed(var15);
                     }
                  }

                  throw var17;
               }

               if (pass != null) {
                  pass.close();
               }

               this.drawn = true;
            }
         }
      }
   }

   void release() {
      if (this.vectors != null) {
         this.vectors.close();
         this.vectors = null;
      }

      if (this.block != null) {
         this.block.close();
         this.block = null;
      }

      this.drawn = false;
   }

   private boolean ensure(int width, int height) {
      if (width > 0 && height > 0) {
         if (this.broken && (width != this.brokenWidth || height != this.brokenHeight)) {
            this.broken = false;
         }

         if (this.broken) {
            return false;
         } else {
            if (this.block == null) {
               try {
                  this.block = new MappableRingBuffer(() -> "Velorium motion vectors", 130, 144);
               } catch (GpuDeviceLossException var4) {
                  throw var4;
               } catch (RuntimeException var5) {
                  this.broken = true;
                  this.brokenWidth = width;
                  this.brokenHeight = height;
                  Velorium.logger()
                     .error("Velorium could not allocate the uniform buffer the motion vector pass writes its two matrices into, so nothing reprojects", var5);
                  return false;
               }
            }

            if (this.vectors != null && this.vectors.width() == width && this.vectors.height() == height) {
               return true;
            } else {
               try {
                  if (this.vectors != null) {
                     this.vectors.close();
                     this.vectors = null;
                  }

                  this.vectors = new TargetSurface("Velorium motion vectors", FORMAT, false, width, height);
               } catch (GpuDeviceLossException var6) {
                  throw var6;
               } catch (RuntimeException var7) {
                  this.broken = true;
                  this.brokenWidth = width;
                  this.brokenHeight = height;
                  this.drawn = false;
                  Velorium.logger()
                     .error(
                        "Velorium could not allocate the motion vector image at {}x{}, so nothing reprojects until the screen is another size",
                        new Object[]{width, height, var7}
                     );
                  return false;
               }

               this.fresh = true;
               return true;
            }
         }
      } else {
         return false;
      }
   }

   private RenderPipeline pipeline(GpuDevice device) {
      if (this.refused) {
         return null;
      } else {
         if (this.pipeline == null) {
            this.pipeline = build();
         }

         if (GraphicsApi.valid(GraphicsApi.compile(device, this.pipeline, SOURCE))) {
            return this.pipeline;
         } else {
            this.release();
            this.refused = true;
            this.pipeline = null;
            Velorium.logger().error("The motion vector pass did not compile, so nothing reprojects for the rest of this session");
            return null;
         }
      }
   }

   private static RenderPipeline build() {
      return RenderPipeline.builder(new Snippet[0])
         .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/motion_vectors"))
         .withVertexShader(VERTEX_ID)
         .withFragmentShader(FRAGMENT_ID)
         .withBindGroupLayout(BindGroupLayouts.GLOBALS)
         .withBindGroupLayout(GraphicsApi.blockAndSamplers("OfMotionVectors", "DepthSampler"))
         .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
         .withColorTargetState(new ColorTargetState(Optional.empty(), FORMAT, 15))
         .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
         .withCull(false)
         .build();
   }
}
