package dev.velorium.render;

import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.Velorium;
import dev.velorium.pack.model.TargetName;
import dev.velorium.pack.target.TargetSchedule;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.function.BiFunction;

final class TargetCopies {
   static final int FIRST_SAMPLED = 4;
   private final Set<TargetCopies.Key> asked = new LinkedHashSet<>();
   private final Set<String> said = new HashSet<>();
   private final Map<TargetCopies.Key, TargetSurface> copies = new LinkedHashMap<>();
   private final Map<TargetCopies.Key, TargetSurface> sources = new LinkedHashMap<>();
   private final Set<TargetCopies.Key> refused = new LinkedHashSet<>();
   private boolean written;

   void ask(int target, TargetSchedule.Side side) {
      synchronized (this) {
         this.asked.add(new TargetCopies.Key(target, side));
      }
   }

   boolean firstMention(String path, int target, TargetSchedule.Side side) {
      synchronized (this) {
         return this.said.add(path + "|" + target + "|" + side);
      }
   }

   void ensure(BiFunction<Integer, TargetSchedule.Side, TargetSurface> source) {
      List<TargetCopies.Key> keys;
      synchronized (this) {
         keys = List.copyOf(this.asked);
      }

      for (TargetCopies.Key key : keys) {
         if (!this.refused.contains(key)) {
            TargetSurface target = source.apply(key.target(), key.side());
            if (target != null) {
               TargetSurface copy = this.copies.get(key);
               if (copy != null && copy.width() == target.width() && copy.height() == target.height()) {
                  this.sources.put(key, target);
               } else {
                  String name = TargetName.canonical(key.target()) + (key.side() == TargetSchedule.Side.ALT ? " alt" : "");

                  try {
                     if (copy == null) {
                        Velorium.logger()
                           .info(
                              "Allocating a copy of {} as {} at {}x{}, read by a translucent geometry program on the half it writes",
                              new Object[]{name, target.texture().getFormat(), target.width(), target.height()}
                           );
                        this.copies
                           .put(key, new TargetSurface("Velorium " + name + " copy", target.texture().getFormat(), false, target.width(), target.height()));
                     } else {
                        copy.resize(target.width(), target.height());
                     }
                  } catch (GpuDeviceLossException var11) {
                     throw var11;
                  } catch (RuntimeException var12) {
                     this.refused.add(key);
                     TargetSurface failed = this.copies.remove(key);
                     if (failed != null) {
                        failed.close();
                     }

                     this.sources.remove(key);
                     Velorium.logger()
                        .error(
                           "Velorium could not allocate the copy of {} at {}x{}, so the programs reading it on the half they write read one pixel there instead",
                           new Object[]{name, target.width(), target.height(), var12}
                        );
                     continue;
                  }

                  this.written = false;
                  this.sources.put(key, target);
               }
            }
         }
      }
   }

   boolean any() {
      return !this.copies.isEmpty();
   }

   void take(CommandEncoder encoder) {
      for (Entry<TargetCopies.Key, TargetSurface> entry : this.copies.entrySet()) {
         TargetSurface source = this.sources.get(entry.getKey());
         TargetSurface copy = entry.getValue();
         if (source != null && source.texture() != null && copy.texture() != null) {
            encoder.copyTextureToTexture(source.texture(), copy.texture(), 0, 0, 0, 0, 0, copy.width(), copy.height());
         }
      }

      this.written = true;
   }

   void forget() {
      this.written = false;
   }

   GpuTextureView view(int target, TargetSchedule.Side side) {
      if (!this.written) {
         return null;
      } else {
         TargetSurface copy = this.copies.get(new TargetCopies.Key(target, side));
         return copy == null ? null : copy.view();
      }
   }

   void release() {
      this.copies.values().forEach(TargetSurface::close);
      this.copies.clear();
      this.sources.clear();
      this.written = false;
   }

   private record Key(int target, TargetSchedule.Side side) {
   }
}
