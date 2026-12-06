package dev.velorium.uniform;

import org.joml.Matrix3fc;
import org.joml.Matrix4fc;

public interface UniformSink {
   default UniformSink member(String name, int elements, boolean supplied) {
      return this;
   }

   UniformSink align(int var1);

   UniformSink putFloat(float var1);

   UniformSink putInt(int var1);

   UniformSink putVec2(float var1, float var2);

   UniformSink putVec3(float var1, float var2, float var3);

   UniformSink putVec4(float var1, float var2, float var3, float var4);

   UniformSink putIVec2(int var1, int var2);

   UniformSink putIVec3(int var1, int var2, int var3);

   UniformSink putIVec4(int var1, int var2, int var3, int var4);

   UniformSink putMat3(Matrix3fc var1);

   UniformSink putMat4(Matrix4fc var1);
}
