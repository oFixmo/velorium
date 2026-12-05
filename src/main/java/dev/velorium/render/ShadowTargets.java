package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass.RenderArea;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.Velorium;
import dev.velorium.pack.target.PackDirectives;
import dev.velorium.pack.target.TargetDirectives;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import net.minecraft.util.Mth;
import org.joml.Vector4f;
import org.joml.Vector4fc;

final class ShadowTargets {
   private static final double FAR = 1.0;
   private static final int MAX_RESOLUTION = 16384;
   private static final GpuFormat DEPTH_FORMAT = GpuFormat.D32_FLOAT;
   private static final int USAGE = 15;
   static final int MAX_COLOURS = 8;
   private static final String CLEAR_LABEL = "Velorium pending shadow clears";
   private final int resolution;
   private final List<PackDirectives.ShadowColour> asked;
   private final List<GpuFormat> formats;
   private final List<Vector4fc> clearColours;
   private final List<PackDirectives.ShadowDepth> depths;
   private final int ceiling;
   private final List<Integer> live;
   private final boolean[] unstarted = new boolean[8];
   private final TargetSurface[] colours = new TargetSurface[8];
   private GpuTexture depth;
   private GpuTextureView depthView;
   private GpuTextureView depthAttachment;
   private GpuTexture noTranslucents;
   private GpuTextureView noTranslucentsView;
   private GpuTexture keptDepth;
   private final GpuTexture[] keptColour = new GpuTexture[8];
   private boolean kept;
   private boolean warnedCopy;
   private boolean saidRestored;
   private boolean copied;
   private final boolean[] chainWritten = new boolean[2];
   private boolean broken;
   private final Vector4fc[] pendingColour = new Vector4fc[8];
   private boolean pendingDepth;

   ShadowTargets(int resolution, List<PackDirectives.ShadowColour> asked, List<PackDirectives.ShadowDepth> depths, Set<Integer> named, int ceiling) {
      this.resolution = Math.clamp((long)resolution, 1, 16384);
      if (this.resolution != resolution) {
         Velorium.logger()
            .warn(
               "The pack asks for a shadow map of {} texels, which is outside what this engine will allocate, so it is drawn at {}",
               resolution,
               this.resolution
            );
      }

      this.asked = List.copyOf(asked);
      this.formats = this.asked.stream().map(one -> GpuFormats.of(one.format().used())).toList();
      this.clearColours = this.asked.stream().<Vector4fc>map(one -> {
         TargetDirectives.Colour colour = one.clearColour();
         return new Vector4f(colour.r(), colour.g(), colour.b(), one.format().alphaAdded() && !one.declaresClearColour() ? 1.0F : colour.a());
      }).toList();
      this.depths = List.copyOf(depths);
      this.ceiling = Math.clamp((long)ceiling, 1, 8);
      SortedSet<Integer> live = new TreeSet<>(Set.of(0));
      named.stream().filter(index -> index > 0 && index < this.ceiling).forEach(live::add);
      this.live = List.copyOf(live);
   }

   FilterMode depthFilter(boolean withoutTranslucents) {
      return this.depths.get(withoutTranslucents ? 1 : 0).nearest() ? FilterMode.NEAREST : FilterMode.LINEAR;
   }

   boolean depthMipmapped(boolean withoutTranslucents) {
      return !this.depths.get(withoutTranslucents ? 1 : 0).mipmap() ? false : this.chainWritten[withoutTranslucents && this.copied ? 1 : 0];
   }

   boolean colourMipmapped(int index) {
      TargetSurface surface = index >= 0 && index < this.colours.length ? this.colours[index] : null;
      return surface != null && surface.mipped() && surface.chainWritten();
   }

   private int levels(int index) {
      if (!this.depths.get(index).mipmap()) {
         return 1;
      } else {
         return !GpuFormats.blitsBothWays(DEPTH_FORMAT) ? 1 : Math.max(1, Mth.log2(this.resolution));
      }
   }

   private boolean chainRefused() {
      return (this.depths.get(0).mipmap() || this.depths.get(1).mipmap()) && !GpuFormats.blitsBothWays(DEPTH_FORMAT);
   }

   boolean ensure() {
      if (this.broken) {
         return false;
      } else if (this.depth != null) {
         return true;
      } else {
         try {
            int depthLevels = this.levels(0);
            this.depth = RenderSystem.getDevice()
               .createTexture(() -> "Velorium shadow depth", 15, DEPTH_FORMAT, this.resolution, this.resolution, 1, depthLevels);
            this.depthView = RenderSystem.getDevice().createTextureView(this.depth);
            this.depthAttachment = depthLevels > 1 ? RenderSystem.getDevice().createTextureView(this.depth, 0, 1) : this.depthView;

            for (int index : this.live) {
               boolean mipped = this.asked.size() > index && this.asked.get(index).mipmap();
               this.colours[index] = new TargetSurface("Velorium shadowcolor" + index, this.formats.get(index), mipped, this.resolution, this.resolution);
               this.unstarted[index] = true;
            }

            this.clear(RenderSystem.getDevice().createCommandEncoder());
            Velorium.logger()
               .info(
                  "Shadow map allocated at {}x{}, storing the forward depth window, with {}", new Object[]{this.resolution, this.resolution, this.describe()}
               );
            return true;
         } catch (GpuDeviceLossException var5) {
            throw var5;
         } catch (RuntimeException var6) {
            this.broken = true;
            this.release();
            Velorium.logger()
               .error("Velorium could not allocate the shadow map, so no shadow pass will run and every shadowtex lookup keeps reading one pixel", var6);
            return false;
         }
      }
   }

   void clear(CommandEncoder encoder) {
      this.stash();
      this.flushPending(encoder);
   }

   void defer() {
      this.stash();
   }

   Optional<Vector4fc> takeColourClear(int index) {
      Vector4fc colour = this.pendingColour[index];
      this.pendingColour[index] = null;
      return colour == null ? Optional.empty() : Optional.of(colour);
   }

   OptionalDouble takeDepthClear() {
      if (!this.pendingDepth) {
         return OptionalDouble.empty();
      } else {
         this.pendingDepth = false;
         return OptionalDouble.of(1.0);
      }
   }

   void flushPending(CommandEncoder encoder) {
      if (this.depth != null) {
         List<GpuTextureView> colours = new ArrayList<>(this.live.size());
         List<Vector4fc> colourValues = new ArrayList<>(this.live.size());

         for (int index : this.live) {
            if (this.pendingColour[index] != null) {
               GpuTextureView view = this.colour(index);
               if (view != null) {
                  colours.add(view);
                  colourValues.add(this.pendingColour[index]);
                  this.pendingColour[index] = null;
               }
            }
         }

         boolean depth = this.pendingDepth;
         this.pendingDepth = false;
         if (!colours.isEmpty() || depth) {
            if (colours.isEmpty()) {
               encoder.clearDepthTexture(this.depth, 1.0);
            } else {
               PassDescriptor descriptor = PassDescriptor.create(() -> "Velorium pending shadow clears");

               for (int indexx = 0; indexx < colours.size(); indexx++) {
                  descriptor.withColorAttachment(colours.get(indexx), Optional.of(colourValues.get(indexx)));
               }

               if (depth) {
                  descriptor.withDepthAttachment(this.depthAttachment, OptionalDouble.of(1.0));
               }

               descriptor.withRenderArea(new RenderArea(0, 0, this.resolution, this.resolution));
               encoder.createRenderPass(descriptor.build()).close();
            }
         }
      }
   }

   private void stash() {
      this.copied = false;
      this.pendingDepth = false;

      for (int index : this.live) {
         this.pendingColour[index] = null;
      }

      if (this.depth != null) {
         this.chainWritten[0] = false;
         this.chainWritten[1] = false;
         this.pendingDepth = true;

         for (int index : this.live) {
            if (this.colours[index] != null && this.wanted(index)) {
               this.pendingColour[index] = this.clearColours.get(index);
            }
         }
      }
   }

   private boolean wanted(int index) {
      if (!this.asked.get(index).clear() && !this.unstarted[index]) {
         return false;
      } else {
         this.unstarted[index] = false;
         return true;
      }
   }

   private String describe() {
      StringBuilder text = new StringBuilder();

      for (int index : this.live) {
         text.append(text.isEmpty() ? "" : " and ")
            .append("shadowcolor")
            .append(index)
            .append(" as ")
            .append(this.formats.get(index))
            .append(this.asked.get(index).clear() ? "" : ", which the pack keeps between frames");
      }

      int zero = this.levels(0);
      int one = this.levels(1);
      if (zero > 1 || one > 1) {
         text.append(", and the pack asks for a chain the light fills every frame, ")
            .append(zero)
            .append(" levels where it reads shadowtex0 and ")
            .append(one)
            .append(" where it reads shadowtex1");
      } else if (this.chainRefused()) {
         text.append(", and the pack asks for a chain this device will not fill on a depth format, so the map carries one level and every lookup reads it");
      }

      return text.toString();
   }

   void copyWithoutTranslucents(CommandEncoder encoder) {
      if (this.depth != null && !this.broken) {
         if (this.noTranslucents == null) {
            this.noTranslucents = RenderSystem.getDevice()
               .createTexture(() -> "Velorium shadowtex1", 7, this.depth.getFormat(), this.resolution, this.resolution, 1, this.levels(1));
            this.noTranslucentsView = RenderSystem.getDevice().createTextureView(this.noTranslucents);
         }

         encoder.copyTextureToTexture(this.depth, this.noTranslucents, 0, 0, 0, 0, 0, this.resolution, this.resolution);
         this.copied = true;
      }
   }

   void generateMipmaps(CommandEncoder encoder) {
      if (this.depth != null && !this.broken) {
         this.chainWritten[0] = MipmapReduction.generate(encoder, this.depth);
         this.chainWritten[1] = this.noTranslucents != null && MipmapReduction.generate(encoder, this.noTranslucents);

         for (int index : this.live) {
            TargetSurface surface = this.colours[index];
            if (surface != null && surface.mipped()) {
               MipmapReduction.generate(encoder, surface);
            }
         }
      }
   }

   void keep(CommandEncoder encoder) {
      if (this.depth != null && !this.broken && this.copyable(this.depth)) {
         if (this.keptDepth == null) {
            this.keptDepth = this.store("Velorium kept shadow depth", this.depth.getFormat());
         }

         encoder.copyTextureToTexture(this.depth, this.keptDepth, 0, 0, 0, 0, 0, this.resolution, this.resolution);

         for (int index : this.live) {
            GpuTexture colour = this.colourTexture(index);
            if (colour != null) {
               if (this.keptColour[index] == null) {
                  this.keptColour[index] = this.store("Velorium kept shadowcolor" + index, colour.getFormat());
               }

               encoder.copyTextureToTexture(colour, this.keptColour[index], 0, 0, 0, 0, 0, this.resolution, this.resolution);
            }
         }

         if (!this.kept) {
            Velorium.logger().info("Shadow map store taken, so a later frame may put the opaque world back instead of walking for it");
         }

         this.kept = true;
      }
   }

   boolean restore(CommandEncoder encoder) {
      if (this.kept && this.depth != null && !this.broken && this.keptDepth != null) {
         encoder.copyTextureToTexture(this.keptDepth, this.depth, 0, 0, 0, 0, 0, this.resolution, this.resolution);

         for (int index : this.live) {
            GpuTexture colour = this.colourTexture(index);
            if (colour != null && this.keptColour[index] != null) {
               encoder.copyTextureToTexture(this.keptColour[index], colour, 0, 0, 0, 0, 0, this.resolution, this.resolution);
            }
         }

         this.copied = false;
         this.chainWritten[0] = false;
         this.chainWritten[1] = false;

         for (int indexx : this.live) {
            TargetSurface surface = this.colours[indexx];
            if (surface != null) {
               surface.chainWritten(false);
            }
         }

         if (!this.saidRestored) {
            this.saidRestored = true;
            Velorium.logger().info("Shadow map put back from the store, so this frame draws only what moves and the water");
         }

         return true;
      } else {
         return false;
      }
   }

   boolean hasKept() {
      return this.kept && !this.broken;
   }

   private GpuTexture store(String name, GpuFormat format) {
      return RenderSystem.getDevice().createTexture(() -> name, 3, format, this.resolution, this.resolution, 1, 1);
   }

   private GpuTexture colourTexture(int index) {
      TargetSurface surface = this.colours[index];
      return surface == null ? null : surface.texture();
   }

   private boolean copyable(GpuTexture depth) {
      if ((depth.usage() & 1) != 0) {
         return true;
      } else {
         if (!this.warnedCopy) {
            this.warnedCopy = true;
            Velorium.logger().warn("The shadow map cannot be copied into on this device, so it is drawn every frame and the reuse setting does nothing");
         }

         return false;
      }
   }

   GpuTextureView depth() {
      return this.depthView;
   }

   GpuTextureView depthAttachment() {
      return this.depthAttachment;
   }

   GpuTextureView depthWithoutTranslucents() {
      return this.copied ? this.noTranslucentsView : this.depth();
   }

   GpuTextureView colour(int index) {
      if (index >= 0 && index < 8) {
         TargetSurface surface = this.colours[index];
         return surface == null ? null : surface.view();
      } else {
         return null;
      }
   }

   int resolution() {
      return this.resolution;
   }

   int colourCeiling() {
      return this.ceiling;
   }

   GpuFormat format(int index) {
      return this.formats.get(index);
   }

   void release() {
      this.copied = false;
      this.chainWritten[0] = false;
      this.chainWritten[1] = false;
      if (this.depthAttachment != null && this.depthAttachment != this.depthView) {
         this.depthAttachment.close();
      }

      this.depthAttachment = null;
      if (this.depthView != null) {
         this.depthView.close();
         this.depthView = null;
      }

      if (this.depth != null) {
         this.depth.close();
         this.depth = null;
      }

      for (int index = 0; index < 8; index++) {
         if (this.colours[index] != null) {
            this.colours[index].close();
            this.colours[index] = null;
         }
      }

      if (this.noTranslucentsView != null) {
         this.noTranslucentsView.close();
         this.noTranslucentsView = null;
      }

      if (this.noTranslucents != null) {
         this.noTranslucents.close();
         this.noTranslucents = null;
      }

      this.kept = false;
      if (this.keptDepth != null) {
         this.keptDepth.close();
         this.keptDepth = null;
      }

      for (int indexx = 0; indexx < 8; indexx++) {
         if (this.keptColour[indexx] != null) {
            this.keptColour[indexx].close();
            this.keptColour[indexx] = null;
         }
      }
   }
}
