package dev.velorium.render;

import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.commands.RenderPass.RenderArea;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor.Attachment;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.render.timing.PassTimings;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import org.joml.Vector4fc;

public final class GeometryHold {
   private static final int JOINS = -1;
   private static final int NO_HOLD = -2;
   private static final int COUNT_DIFFERS = -3;
   private static final int DEPTH_DIFFERS = -4;
   private static final int AREA_DIFFERS = -5;
   private static RenderPass current;
   private static GpuTexture[] colours;
   private static GpuTexture depth;
   private static int areaX;
   private static int areaY;
   private static int areaW;
   private static int areaH;
   private static boolean opening;
   private static boolean drawing;
   private static Supplier<String> ended;

   private GeometryHold() {
   }

   public static boolean opening() {
      return opening;
   }

   public static RenderPass open(CommandEncoder encoder, RenderPassDescriptor descriptor) {
      int fit = fit(descriptor);
      if (fit == -1) {
         resetArea(current);
         drawing = true;
         return current;
      } else {
         if (PassTimings.censusArmed()) {
            PassTimings.censusReopen(descriptor.label(), name(fit));
         }

         flush(null);
         opening = true;

         RenderPass var3;
         try {
            current = encoder.createRenderPass(descriptor);
            remember(descriptor);
            drawing = true;
            var3 = current;
         } finally {
            opening = false;
         }

         return var3;
      }
   }

   public static boolean keep(RenderPass pass) {
      boolean held = pass == current;
      if (held) {
         drawing = false;
      }

      return held;
   }

   public static RenderPass leftover(RenderPassDescriptor descriptor) {
      if (!opening && current != null && !clears(descriptor) && fit(descriptor) == -1 && leftoverLabel(descriptor)) {
         resetArea(current);
         drawing = true;
         return current;
      } else {
         return null;
      }
   }

   public static void flush(Supplier<String> cause) {
      RenderPass pass = current;
      if (pass != null) {
         ended = cause;
      }

      current = null;
      drawing = false;
      colours = null;
      depth = null;
      if (pass != null) {
         pass.close();
      }
   }

   public static void flushIdle(Supplier<String> cause) {
      if (!drawing) {
         flush(cause);
      }
   }

   private static int fit(RenderPassDescriptor descriptor) {
      if (current != null && colours != null) {
         List<Attachment<Optional<Vector4fc>>> listed = descriptor.colorAttachments();
         if (listed.size() != colours.length) {
            return -3;
         } else {
            for (int index = 0; index < colours.length; index++) {
               Attachment<Optional<Vector4fc>> attachment = listed.get(index);
               GpuTexture texture = texture(attachment);
               if (texture != colours[index]) {
                  return index;
               }
            }

            GpuTexture nextDepth = descriptor.depthAttachment() == null ? null : descriptor.depthAttachment().textureView().texture();
            if (nextDepth != depth) {
               return -4;
            } else {
               RenderArea area = GraphicsApi.renderArea(descriptor);
               boolean sameArea = area != null && area.x() == areaX && area.y() == areaY && area.width() == areaW && area.height() == areaH;
               return sameArea ? -1 : -5;
            }
         }
      } else {
         return -2;
      }
   }

   private static String name(int fit) {
      if (fit >= 0) {
         return "its colour image " + fit + " is not the one held";
      } else {
         return switch (fit) {
            case -5 -> "its area is not the one held";
            case -4 -> "its depth image is not the one held";
            case -3 -> "it writes a different number of colour images";
            case -2 -> ended == null ? "nothing was being held" : "the hold ended on " + (String)ended.get();
            default -> "it joins";
         };
      }
   }

   private static void remember(RenderPassDescriptor descriptor) {
      List<Attachment<Optional<Vector4fc>>> listed = descriptor.colorAttachments();
      colours = new GpuTexture[listed.size()];

      for (int index = 0; index < listed.size(); index++) {
         colours[index] = texture(listed.get(index));
      }

      depth = descriptor.depthAttachment() == null ? null : descriptor.depthAttachment().textureView().texture();
      RenderArea area = GraphicsApi.renderArea(descriptor);
      if (area == null) {
         areaX = 0;
         areaY = 0;
         areaW = 0;
         areaH = 0;
      } else {
         areaX = area.x();
         areaY = area.y();
         areaW = area.width();
         areaH = area.height();
      }
   }

   private static GpuTexture texture(Attachment<Optional<Vector4fc>> attachment) {
      if (attachment == null) {
         return null;
      } else {
         GpuTextureView view = attachment.textureView();
         return view == null ? null : view.texture();
      }
   }

   private static void resetArea(RenderPass pass) {
      pass.disableScissor();
   }

   private static boolean leftoverLabel(RenderPassDescriptor descriptor) {
      Supplier<String> label = descriptor.label();
      if (label == null) {
         return false;
      } else {
         String name = label.get();
         return name != null && (name.startsWith("Immediate draw") || name.equals("distantHorizons:GenericObjectRenderer"));
      }
   }

   private static boolean clears(RenderPassDescriptor descriptor) {
      for (Attachment<Optional<Vector4fc>> attachment : descriptor.colorAttachments()) {
         if (attachment != null && present(attachment.clearValue())) {
            return true;
         }
      }

      Attachment<OptionalDouble> depthAttachment = descriptor.depthAttachment();
      return depthAttachment != null && present(depthAttachment.clearValue());
   }

   private static boolean present(Object clear) {
      return switch (clear) {
         case Optional<?> colour -> colour.isPresent();
         case OptionalDouble depth -> depth.isPresent();
         case null, default -> false;
      };
   }
}
