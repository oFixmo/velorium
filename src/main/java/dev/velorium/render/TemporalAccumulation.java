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
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.resources.Identifier;

public final class TemporalAccumulation {
   private static final String SETTING_FILE = "temporal-fold";
   public static final boolean DEFAULT_WANTED = false;
   private static Boolean wanted;
   private static final Identifier VERTEX_ID = Identifier.fromNamespaceAndPath("velorium", "pack/temporal_vertex");
   private static final Identifier FRAGMENT_ID = Identifier.fromNamespaceAndPath("velorium", "pack/temporal_fragment");
   private static final Identifier COPY_FRAGMENT_ID = Identifier.fromNamespaceAndPath("velorium", "pack/temporal_depth_fragment");
   private static final String CURRENT = "InSampler";
   private static final String HISTORY = "PrevSampler";
   private static final String VECTORS = "MotionSampler";
   private static final String DEPTH = "DepthSampler";
   private static final String PREV_DEPTH = "PrevDepthSampler";
   private static final String UNIFORM_BLOCK = "OfTemporal";
   private static final int BLOCK_BYTES = 32;
   private static final int VERTICES = 6;
   private static final int SURFACES = 2;
   private static final float NEW_WEIGHT = 0.1F;
   private static final float END_NEW_WEIGHT = 0.05F;
   private static final float END_CLAMP_TIGHTEN = 0.5F;
   private static final String END_WORLD = "minecraft:the_end";
   private static final GpuFormat FORMAT = GpuFormat.RGBA16_FLOAT;
   private static final String LABEL = "Velorium temporal accumulation";
   private static final String VERTEX = "#version 460 core\n\nin vec3 Position;\n\nvoid main() {\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n";
   private static final String FRAGMENT = String.format(
      "#version 460 core\n\nuniform sampler2D InSampler;\nuniform sampler2D PrevSampler;\nuniform sampler2D MotionSampler;\nuniform sampler2D DepthSampler;\nuniform sampler2D PrevDepthSampler;\n\nlayout(std140) uniform OfTemporal {\n\tvec2 of_InverseSize;\n\tvec2 of_InverseRenderSize;\n\tfloat of_NewWeight;\n\tfloat of_DepthTest;\n\tfloat of_ClampTighten;\n};\n\nlayout(location = 0) out vec4 ofFragData0;\n\nfloat linearDepth(float raw) {\n\treturn (raw - %s) / %s;\n}\n\nvoid main() {\n\tvec2 uv = gl_FragCoord.xy * of_InverseSize;\n\tvec4 here = texture(InSampler, uv);\n\n\tvec2 motion = texture(MotionSampler, uv).rg * of_InverseRenderSize;\n\tvec2 was = uv + motion;\n\n\t// Off screen a frame ago, so there is no history for this pixel and the fold would\n\t// be against whatever the clamp to edge hands back, which is a stripe of the border\n\t// smeared inwards along every edge the camera turns towards.\n\t//\n\t// Written as the negation of \"inside\" rather than as four outside tests, because a\n\t// NaN compares false against BOTH, so the four-test form lets a NaN coordinate\n\t// through into the history fetch while this one rejects it.\n\tif (!(was.x >= 0.0 && was.x <= 1.0 && was.y >= 0.0 && was.y <= 1.0)) {\n\t\tofFragData0 = here;\n\n\t\treturn;\n\t}\n\n\tfloat weight = of_NewWeight;\n\n\t// A surface this frame's depth says was not where the vector points last frame\n\t// has no past to fold in: what sits at that address in the history is whatever\n\t// covered it, or the far side of a corner the camera just rounded. Depth is\n\t// compared in the same reversed window the motion pass linearises with, so a\n\t// static surface under a moving camera agrees with itself to well under the\n\t// threshold and only a genuinely different surface trips it.\n\tif (of_DepthTest > 0.5) {\n\t\tfloat hereDepth = linearDepth(texture(DepthSampler, uv).r);\n\t\tfloat wasDepth = linearDepth(texture(PrevDepthSampler, was).r);\n\t\tif (abs(hereDepth - wasDepth) > max(0.01, 0.10 * hereDepth)) {\n\t\t\tweight = 1.0;\n\t\t}\n\t}\n\n\tvec3 before = texture(PrevSampler, was).rgb;\n\n\tif (weight < 1.0) {\n\t\tvec3 low = here.rgb;\n\t\tvec3 high = here.rgb;\n\t\tfor (int x = -1; x <= 1; x++) {\n\t\t\tfor (int y = -1; y <= 1; y++) {\n\t\t\t\tvec3 neighbour =\n\t\t\t\t\t\ttexture(InSampler, uv + vec2(x, y) * of_InverseSize).rgb;\n\t\t\t\tlow = min(low, neighbour);\n\t\t\t\thigh = max(high, neighbour);\n\t\t\t}\n\t\t}\n\n\t\t// A tightened box (the End profile) first pulls the neighbourhood\n\t\t// range towards this frame's own value, so history that sits inside\n\t\t// a wide flat neighbourhood is still cut back towards the present.\n\t\tif (of_ClampTighten < 1.0) {\n\t\t\tlow = mix(here.rgb, low, of_ClampTighten);\n\t\t\thigh = mix(here.rgb, high, of_ClampTighten);\n\t\t}\n\n\t\tvec3 clamped = clamp(before, low, high);\n\n\t\t// The further the clamp had to drag the history to fit this frame's\n\t\t// neighbourhood, the less of it can be this surface, so take more of the\n\t\t// new frame: changed detail settles in a frame or two instead of trailing.\n\t\tweight = max(weight, clamp(length(clamped - before) * 3.0, 0.0, 1.0));\n\t\tbefore = clamped;\n\t}\n\n\tofFragData0 = vec4(mix(before, here.rgb, weight), here.a);\n}\n",
      ClipSpace.REVERSED.w,
      ClipSpace.REVERSED.z
   );
   private static final String COPY_FRAGMENT = "#version 460 core\n\nuniform sampler2D DepthSampler;\n\nlayout(std140) uniform OfTemporal {\n\tvec2 of_InverseSize;\n\tvec2 of_InverseRenderSize;\n\tfloat of_NewWeight;\n\tfloat of_DepthTest;\n\tfloat of_ClampTighten;\n};\n\nlayout(location = 0) out vec4 ofFragData0;\n\nvoid main() {\n\tvec2 uv = gl_FragCoord.xy * of_InverseRenderSize;\n\tofFragData0 = vec4(texture(DepthSampler, uv).r, 0.0, 0.0, 1.0);\n}\n";
   private static final ShaderSource SOURCE = GraphicsApi.source(
      (id, type) -> {
         if (type == ShaderType.FRAGMENT) {
            if (FRAGMENT_ID.equals(id)) {
               return FRAGMENT;
            } else {
               return COPY_FRAGMENT_ID.equals(id) ? COPY_FRAGMENT : null;
            }
         } else {
            return VERTEX_ID.equals(id) ? VERTEX : null;
         }
      }
   );
   private RenderPipeline pipeline;
   private RenderPipeline copyPipeline;
   private TargetSurface[] history;
   private TargetSurface prevDepth;
   private MappableRingBuffer block;
   private boolean refused;
   private boolean copyRefused;
   private int current;
   private boolean primed;
   private boolean depthPrimed;
   private boolean announced;
   private boolean announcedMissing;
   private String foldedWorld;

   public static boolean wanted() {
      if (wanted == null) {
         wanted = read();
      }

      return wanted;
   }

   public static void setWanted(boolean asked) {
      wanted = asked;

      try {
         Path file = file();
         Files.createDirectories(file.getParent());
         Files.writeString(file, asked + "\n");
      } catch (RuntimeException | IOException var2) {
         Velorium.logger().warn("Could not store the temporal fold, it holds for this session only", var2);
      }
   }

   private static boolean read() {
      try {
         Path file = file();
         return !Files.isRegularFile(file) ? false : Boolean.parseBoolean(Files.readString(file).trim());
      } catch (RuntimeException | IOException var1) {
         return false;
      }
   }

   private static Path file() {
      return Velorium.platform().gameDirectory().resolve("velorium").resolve("temporal-fold");
   }

   GpuTextureView fold(
      CommandEncoder encoder,
      GpuDevice device,
      GpuBuffer quad,
      GpuTextureView scene,
      GpuTextureView vectors,
      GpuTextureView depth,
      int width,
      int height,
      int renderWidth,
      int renderHeight,
      String world
   ) {
      if (!wanted()) {
         return null;
      } else if (vectors == null) {
         if (!this.announcedMissing) {
            this.announcedMissing = true;
            Velorium.logger()
               .warn(
                  "Temporal fold asked for but the engine wrote no motion vectors this frame, so the picture is the plain upscale: either the window has just changed size, or the vector pass could not allocate or did not compile, both of which say so on their own line"
               );
         }

         return null;
      } else if (quad != null && scene != null && renderWidth > 0 && renderHeight > 0 && this.ensure(width, height)) {
         RenderPipeline compiled = this.pipeline(device);
         if (compiled == null) {
            return null;
         } else {
            int into = 1 - this.current;
            if (world == null ? this.foldedWorld != null : !world.equals(this.foldedWorld)) {
               // The history belongs to another dimension: what it holds is
               // that dimension's last frame, and folding it into this one
               // blends two worlds wherever their depths happen to agree.
               // Start this dimension unprimed instead, the state a resize
               // already gives the fold, and let it prime on this frame.
               this.primed = false;
               this.depthPrimed = false;
               this.foldedWorld = world;
            }

            boolean end = END_WORLD.equals(world);
            float baseWeight = end ? END_NEW_WEIGHT : NEW_WEIGHT;
            float weight = this.primed ? baseWeight : 1.0F;
            boolean depthReady = depth != null && this.ensureDepth(renderWidth, renderHeight);
            boolean depthTest = this.primed && this.depthPrimed && depthReady;
            this.block.rotate();
            MappedView mapped = this.block.currentBuffer().map(false, true);

            try {
               Std140Builder.intoBuffer(mapped.data())
                  .putVec2(1.0F / width, 1.0F / height)
                  .putVec2(1.0F / renderWidth, 1.0F / renderHeight)
                  .putFloat(weight)
                  .putFloat(depthTest ? 1.0F : 0.0F)
                  .putFloat(end ? END_CLAMP_TIGHTEN : 1.0F);
            } catch (Throwable var19) {
               if (mapped != null) {
                  try {
                     mapped.close();
                  } catch (Throwable var17) {
                     var19.addSuppressed(var17);
                  }
               }

               throw var19;
            }

            if (mapped != null) {
               mapped.close();
            }

            RenderPass pass = encoder.createRenderPass(() -> "Velorium temporal accumulation", this.history[into].view(), Optional.empty());

            try {
               GraphicsApi.setPipeline(pass, compiled);
               RenderSystem.bindDefaultUniforms(pass);
               pass.setUniform("OfTemporal", this.block.currentBuffer());
               pass.setVertexBuffer(0, quad.slice());
               GraphicsApi.bindTexture(pass, "InSampler", scene, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
               GraphicsApi.bindTexture(pass, "PrevSampler", this.history[this.current].view(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
               GraphicsApi.bindTexture(pass, "MotionSampler", vectors, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
               GraphicsApi.bindTexture(pass, "DepthSampler", depth != null ? depth : scene, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
               GraphicsApi.bindTexture(
                  pass, "PrevDepthSampler", this.prevDepth != null ? this.prevDepth.view() : scene, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)
               );
               pass.draw(6, 1, 0, 0);
            } catch (Throwable var18) {
               if (pass != null) {
                  try {
                     pass.close();
                  } catch (Throwable var16) {
                     var18.addSuppressed(var16);
                  }
               }

               throw var18;
            }

            if (pass != null) {
               pass.close();
            }

            if (depth != null && this.prevDepth != null) {
               this.copyDepth(encoder, device, quad, depth);
            }

            this.current = into;
            this.primed = true;
            if (!this.announced) {
               this.announced = true;
               Velorium.logger()
                  .info(
                     "Temporal fold armed: {}x{} folded from a {}x{} world, {} of each new frame, reprojected by the engine's motion vectors, with a depth test against last frame for disocclusion",
                     new Object[]{width, height, renderWidth, renderHeight, baseWeight}
                  );
            }

            return this.history[into].view();
         }
      } else {
         return null;
      }
   }

   void release() {
      if (this.history != null) {
         for (TargetSurface one : this.history) {
            if (one != null) {
               one.close();
            }
         }

         this.history = null;
      }

      if (this.prevDepth != null) {
         this.prevDepth.close();
         this.prevDepth = null;
      }

      if (this.block != null) {
         this.block.close();
         this.block = null;
      }

      this.current = 0;
      this.primed = false;
      this.depthPrimed = false;
      this.foldedWorld = null;
   }

   /** Keeps the surface that holds last frame's depth at render size the right size. */
   private boolean ensureDepth(int renderWidth, int renderHeight) {
      if (this.copyRefused) {
         return false;
      } else if (this.prevDepth != null && this.prevDepth.width() == renderWidth && this.prevDepth.height() == renderHeight) {
         return true;
      } else {
         try {
            if (this.prevDepth != null) {
               this.prevDepth.close();
               this.prevDepth = null;
            }

            this.prevDepth = new TargetSurface("Velorium temporal accumulation, last frame's depth", FORMAT, false, renderWidth, renderHeight);
            this.depthPrimed = false;
            return true;
         } catch (GpuDeviceLossException var4) {
            throw var4;
         } catch (RuntimeException var5) {
            this.copyRefused = true;
            Velorium.logger()
               .error(
                  "Velorium could not allocate the temporal fold's depth history at {}x{}, so the fold runs without its disocclusion test for this session",
                  new Object[]{renderWidth, renderHeight, var5}
               );
            return false;
         }
      }
   }

   /** Copies this frame's depth into the history the next frame's fold tests against. */
   private void copyDepth(CommandEncoder encoder, GpuDevice device, GpuBuffer quad, GpuTextureView depth) {
      if (!this.copyRefused) {
         if (this.copyPipeline == null) {
            this.copyPipeline = buildCopy();
         }

         boolean compiled;
         try {
            compiled = GraphicsApi.valid(GraphicsApi.compile(device, this.copyPipeline, SOURCE));
         } catch (GpuDeviceLossException var7) {
            throw var7;
         } catch (RuntimeException var8) {
            compiled = false;
         }

         if (!compiled) {
            this.copyRefused = true;
            this.copyPipeline = null;
            Velorium.logger().error("The temporal fold's depth copy did not compile, so the fold runs without its disocclusion test for this session");
         } else {
            RenderPass pass = encoder.createRenderPass(() -> "Velorium temporal accumulation, depth kept", this.prevDepth.view(), Optional.empty());

            try {
               GraphicsApi.setPipeline(pass, this.copyPipeline);
               RenderSystem.bindDefaultUniforms(pass);
               pass.setUniform("OfTemporal", this.block.currentBuffer());
               pass.setVertexBuffer(0, quad.slice());
               GraphicsApi.bindTexture(pass, "DepthSampler", depth, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
               pass.draw(6, 1, 0, 0);
            } catch (Throwable var9) {
               if (pass != null) {
                  try {
                     pass.close();
                  } catch (Throwable var6) {
                     var9.addSuppressed(var6);
                  }
               }

               throw var9;
            }

            if (pass != null) {
               pass.close();
            }

            this.depthPrimed = true;
         }
      }
   }

   private boolean ensure(int width, int height) {
      if (width > 0 && height > 0 && !this.refused) {
         if (this.history != null && this.history[0].width() == width && this.history[0].height() == height) {
            return true;
         } else {
            try {
               this.release();
               this.history = new TargetSurface[2];
               this.history[0] = new TargetSurface("Velorium temporal accumulation", FORMAT, false, width, height);
               this.history[1] = new TargetSurface("Velorium temporal accumulation, the frame before", FORMAT, false, width, height);
               this.block = new MappableRingBuffer(() -> "Velorium temporal accumulation", 130, 32);
               return true;
            } catch (GpuDeviceLossException var4) {
               throw var4;
            } catch (RuntimeException var5) {
               this.release();
               this.refused = true;
               Velorium.logger()
                  .error("Velorium could not allocate the temporal fold's history at {}x{}, so it stays off for this session", new Object[]{width, height, var5});
               return false;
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

         RuntimeException thrown = null;

         try {
            if (GraphicsApi.valid(GraphicsApi.compile(device, this.pipeline, SOURCE))) {
               return this.pipeline;
            }
         } catch (GpuDeviceLossException var4) {
            throw var4;
         } catch (RuntimeException var5) {
            thrown = var5;
         }

         this.release();
         this.refused = true;
         this.pipeline = null;
         Velorium.logger().error("The temporal fold did not compile, so it stays off for this session", thrown);
         return null;
      }
   }

   private static RenderPipeline build() {
      return RenderPipeline.builder(new Snippet[0])
         .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/temporal"))
         .withVertexShader(VERTEX_ID)
         .withFragmentShader(FRAGMENT_ID)
         .withBindGroupLayout(BindGroupLayouts.GLOBALS)
         .withBindGroupLayout(GraphicsApi.blockAndSamplers("OfTemporal", "InSampler", "PrevSampler", "MotionSampler", "DepthSampler", "PrevDepthSampler"))
         .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
         .withColorTargetState(new ColorTargetState(Optional.empty(), FORMAT, 15))
         .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
         .withCull(false)
         .build();
   }

   private static RenderPipeline buildCopy() {
      return RenderPipeline.builder(new Snippet[0])
         .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/temporal_depth"))
         .withVertexShader(VERTEX_ID)
         .withFragmentShader(COPY_FRAGMENT_ID)
         .withBindGroupLayout(BindGroupLayouts.GLOBALS)
         .withBindGroupLayout(GraphicsApi.blockAndSamplers("OfTemporal", "DepthSampler"))
         .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
         .withColorTargetState(new ColorTargetState(Optional.empty(), FORMAT, 15))
         .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
         .withCull(false)
         .build();
   }
}
