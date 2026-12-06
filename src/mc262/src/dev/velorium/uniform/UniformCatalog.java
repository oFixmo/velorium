package dev.velorium.uniform;

import dev.velorium.uniform.values.CameraValues;
import dev.velorium.uniform.values.CelestialValues;
import dev.velorium.uniform.values.DhValues;
import dev.velorium.uniform.values.DrawValues;
import dev.velorium.uniform.values.GeometryValues;
import dev.velorium.uniform.values.MatrixValues;
import dev.velorium.uniform.values.PlayerValues;
import dev.velorium.uniform.values.ShadowGeometryValues;
import dev.velorium.uniform.values.ShadowMatrixValues;
import dev.velorium.uniform.values.TimeValues;
import dev.velorium.uniform.values.WeatherValues;
import dev.velorium.uniform.values.WorldValues;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class UniformCatalog {
   private static volatile UniformCatalog engine;
   private static volatile UniformCatalog geometry;
   private static volatile UniformCatalog shadowGeometry;
   private final Map<String, UniformCatalog.Entry> entries;

   private UniformCatalog(Map<String, UniformCatalog.Entry> entries) {
      this.entries = entries;
   }

   public static UniformCatalog engine() {
      UniformCatalog built = engine;
      if (built != null) {
         return built;
      } else {
         synchronized (UniformCatalog.class) {
            if (engine == null) {
               UniformCatalog.Builder builder = builder();
               DrawValues.register(builder);
               CameraValues.register(builder);
               MatrixValues.register(builder);
               ShadowMatrixValues.register(builder);
               DhValues.register(builder);
               CelestialValues.register(builder);
               TimeValues.register(builder);
               WeatherValues.register(builder);
               WorldValues.register(builder);
               PlayerValues.register(builder);
               coreMatrices(builder);
               engine = builder.build();
            }

            return engine;
         }
      }
   }

   public static UniformCatalog geometry() {
      UniformCatalog built = geometry;
      if (built != null) {
         return built;
      } else {
         synchronized (UniformCatalog.class) {
            if (geometry == null) {
               UniformCatalog.Builder builder = builder(engine());
               GeometryValues.register(builder);
               coreMatrices(builder);
               geometry = builder.build();
            }

            return geometry;
         }
      }
   }

   public static UniformCatalog shadowGeometry() {
      UniformCatalog built = shadowGeometry;
      if (built != null) {
         return built;
      } else {
         synchronized (UniformCatalog.class) {
            if (shadowGeometry == null) {
               UniformCatalog.Builder builder = builder(geometry());
               ShadowGeometryValues.register(builder);
               coreMatrices(builder);
               shadowGeometry = builder.build();
            }

            return shadowGeometry;
         }
      }
   }

   private static void coreMatrices(UniformCatalog.Builder builder) {
      builder.alias("modelViewMatrix", "of_ModelViewMatrix");
      builder.alias("projectionMatrix", "of_ProjectionMatrix");
      builder.alias("textureMatrix", "of_TextureMatrix");
   }

   public static UniformCatalog.Builder builder() {
      return new UniformCatalog.Builder(Map.of());
   }

   public static UniformCatalog.Builder builder(UniformCatalog base) {
      return new UniformCatalog.Builder(base.entries);
   }

   public UniformSource source(String name) {
      UniformCatalog.Entry entry = this.entries.get(name);
      return entry == null ? null : entry.source();
   }

   public UniformShape natural(String name) {
      UniformCatalog.Entry entry = this.entries.get(name);
      return entry == null ? null : entry.natural();
   }

   public Set<String> names() {
      return Collections.unmodifiableSet(this.entries.keySet());
   }

   public static final class Builder {
      private final Map<String, UniformCatalog.Entry> entries;
      private final Set<String> added = new HashSet<>();

      private Builder(Map<String, UniformCatalog.Entry> base) {
         this.entries = new LinkedHashMap<>(base);
      }

      public UniformCatalog.Builder add(String name, UniformShape natural, UniformSource source) {
         if (!this.added.add(name)) {
            throw new IllegalStateException(name + " is registered twice in the same catalogue");
         } else {
            this.entries.put(name, new UniformCatalog.Entry(natural, source));
            return this;
         }
      }

      public UniformCatalog.Builder alias(String name, String existing) {
         UniformCatalog.Entry entry = this.entries.get(existing);
         if (entry == null) {
            throw new IllegalStateException("Cannot make " + name + " a second name for " + existing + ", which is not registered");
         } else {
            return this.add(name, entry.natural(), entry.source());
         }
      }

      public UniformCatalog build() {
         return new UniformCatalog(Collections.unmodifiableMap(new LinkedHashMap<>(this.entries)));
      }
   }

   private record Entry(UniformShape natural, UniformSource source) {
   }
}
