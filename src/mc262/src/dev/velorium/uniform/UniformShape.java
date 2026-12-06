package dev.velorium.uniform;

public enum UniformShape {
   FLOAT(1),
   INT(1),
   VEC2(2),
   VEC3(3),
   VEC4(4),
   IVEC2(2),
   IVEC3(3),
   IVEC4(4),
   MAT3(9),
   MAT4(16),
   FOG(8);

   private static final Val ZERO = new Val();
   private final int rank;

   private UniformShape(int rank) {
      this.rank = rank;
   }

   public static UniformShape of(String glslType) {
      return switch (glslType) {
         case "float" -> FLOAT;
         case "int", "uint", "bool" -> INT;
         case "vec2" -> VEC2;
         case "vec3" -> VEC3;
         case "vec4" -> VEC4;
         case "ivec2", "uvec2", "bvec2" -> IVEC2;
         case "ivec3", "uvec3", "bvec3" -> IVEC3;
         case "ivec4", "uvec4", "bvec4" -> IVEC4;
         case "mat3", "mat3x3" -> MAT3;
         case "mat4", "mat4x4" -> MAT4;
         case "OfFog" -> FOG;
         default -> null;
      };
   }

   public int rank() {
      return this.rank;
   }

   public void zero(UniformSink sink) {
      this.write(sink, ZERO);
   }

   public void write(UniformSink sink, Val value) {
      switch (this) {
         case FLOAT:
            sink.putFloat(value.f(0));
            break;
         case INT:
            sink.putInt(value.i(0));
            break;
         case VEC2:
            sink.putVec2(value.f(0), value.f(1));
            break;
         case VEC3:
            sink.putVec3(value.f(0), value.f(1), value.f(2));
            break;
         case VEC4:
            sink.putVec4(value.f(0), value.f(1), value.f(2), value.f(3));
            break;
         case IVEC2:
            sink.putIVec2(value.i(0), value.i(1));
            break;
         case IVEC3:
            sink.putIVec3(value.i(0), value.i(1), value.i(2));
            break;
         case IVEC4:
            sink.putIVec4(value.i(0), value.i(1), value.i(2), value.i(3));
            break;
         case MAT3:
            mat3(sink, value);
            break;
         case MAT4:
            mat4(sink, value);
            break;
         case FOG:
            sink.align(16)
               .putVec4(value.f(0), value.f(1), value.f(2), value.f(3))
               .putFloat(value.f(4))
               .putFloat(value.f(5))
               .putFloat(value.f(6))
               .putFloat(value.f(7))
               .align(16);
      }
   }

   private static void mat4(UniformSink sink, Val value) {
      if (value.rank() == MAT4.rank) {
         sink.putMat4(value.mat4());
      } else if (value.rank() == MAT3.rank) {
         sink.putVec4(value.f(0), value.f(1), value.f(2), 0.0F)
            .putVec4(value.f(3), value.f(4), value.f(5), 0.0F)
            .putVec4(value.f(6), value.f(7), value.f(8), 0.0F)
            .putVec4(0.0F, 0.0F, 0.0F, 1.0F);
      } else {
         sink.putVec4(value.f(0), value.f(1), value.f(2), value.f(3))
            .putVec4(value.f(4), value.f(5), value.f(6), value.f(7))
            .putVec4(value.f(8), value.f(9), value.f(10), value.f(11))
            .putVec4(value.f(12), value.f(13), value.f(14), value.f(15));
      }
   }

   private static void mat3(UniformSink sink, Val value) {
      if (value.rank() == MAT3.rank) {
         sink.putMat3(value.mat3());
      } else if (value.rank() == MAT4.rank) {
         sink.putVec3(value.f(0), value.f(1), value.f(2))
            .align(16)
            .putVec3(value.f(4), value.f(5), value.f(6))
            .align(16)
            .putVec3(value.f(8), value.f(9), value.f(10))
            .align(16);
      } else {
         sink.putVec3(value.f(0), value.f(1), value.f(2))
            .align(16)
            .putVec3(value.f(3), value.f(4), value.f(5))
            .align(16)
            .putVec3(value.f(6), value.f(7), value.f(8))
            .align(16);
      }
   }
}
