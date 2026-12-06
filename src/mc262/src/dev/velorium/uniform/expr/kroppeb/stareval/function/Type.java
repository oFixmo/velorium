package dev.velorium.uniform.expr.kroppeb.stareval.function;

import dev.velorium.uniform.UniformShape;
import dev.velorium.uniform.expr.MatrixType;
import dev.velorium.uniform.expr.VectorType;
import dev.velorium.uniform.expr.kroppeb.stareval.expression.ConstantExpression;
import java.util.Objects;

public abstract class Type {
   public static final Type.Boolean Boolean = new Type.Boolean();
   public static final Type.Int Int = new Type.Int();
   public static final Type.Float Float = new Type.Float();
   public static final TypedFunction.Parameter BooleanParameter = new TypedFunction.Parameter(Boolean);
   public static final TypedFunction.Parameter IntParameter = new TypedFunction.Parameter(Int);
   public static final TypedFunction.Parameter FloatParameter = new TypedFunction.Parameter(Float);
   public static final Type.Primitive[] AllPrimitives = new Type.Primitive[]{Boolean, Int, Float};

   public static UniformShape convert(Type type) {
      if (type == Int || type == Boolean) {
         return UniformShape.INT;
      } else if (type == Float) {
         return UniformShape.FLOAT;
      } else if (type == VectorType.VEC2) {
         return UniformShape.VEC2;
      } else if (type == VectorType.VEC3) {
         return UniformShape.VEC3;
      } else if (type == VectorType.VEC4) {
         return UniformShape.VEC4;
      } else if (type == VectorType.I_VEC2) {
         return UniformShape.IVEC2;
      } else if (type == VectorType.I_VEC3) {
         return UniformShape.IVEC3;
      } else if (type == VectorType.I_VEC4) {
         return UniformShape.IVEC4;
      } else if (type == MatrixType.MAT3) {
         return UniformShape.MAT3;
      } else {
         return type == MatrixType.MAT4 ? UniformShape.MAT4 : null;
      }
   }

   public static Type of(UniformShape shape) {
      return (Type)(switch (shape) {
         case FLOAT -> Float;
         case INT -> Int;
         case VEC2 -> VectorType.VEC2;
         case VEC3 -> VectorType.VEC3;
         case VEC4 -> VectorType.VEC4;
         case IVEC2 -> VectorType.I_VEC2;
         case IVEC3 -> VectorType.I_VEC3;
         case IVEC4 -> VectorType.I_VEC4;
         case MAT3 -> MatrixType.MAT3;
         case MAT4 -> MatrixType.MAT4;
         case FOG -> null;
      });
   }

   public abstract ConstantExpression createConstant(FunctionReturn var1);

   public abstract Object createArray(int var1);

   public abstract void setValueFromReturn(Object var1, int var2, FunctionReturn var3);

   public abstract void getValueFromArray(Object var1, int var2, FunctionReturn var3);

   @Override
   public abstract String toString();

   public static class Boolean extends Type.Primitive {
      @Override
      public ConstantExpression createConstant(FunctionReturn functionReturn) {
         final boolean value = functionReturn.booleanReturn;
         return new ConstantExpression(this) {
            {
               Objects.requireNonNull(Boolean.this);
            }

            @Override
            public void evaluateTo(FunctionContext context, FunctionReturn functionReturnx) {
               functionReturnx.booleanReturn = value;
            }
         };
      }

      @Override
      public Object createArray(int length) {
         return new boolean[length];
      }

      @Override
      public void setValueFromReturn(Object array, int index, FunctionReturn value) {
         boolean[] arr = (boolean[])array;
         arr[index] = value.booleanReturn;
      }

      @Override
      public void getValueFromArray(Object array, int index, FunctionReturn value) {
         boolean[] arr = (boolean[])array;
         value.booleanReturn = arr[index];
      }

      @Override
      public String toString() {
         return "bool";
      }
   }

   public static class Float extends Type.Primitive {
      @Override
      public ConstantExpression createConstant(FunctionReturn functionReturn) {
         final float value = functionReturn.floatReturn;
         return new ConstantExpression(this) {
            {
               Objects.requireNonNull(Float.this);
            }

            @Override
            public void evaluateTo(FunctionContext context, FunctionReturn functionReturnx) {
               functionReturnx.floatReturn = value;
            }
         };
      }

      @Override
      public Object createArray(int length) {
         return new float[length];
      }

      @Override
      public void setValueFromReturn(Object array, int index, FunctionReturn value) {
         float[] arr = (float[])array;
         arr[index] = value.floatReturn;
      }

      @Override
      public void getValueFromArray(Object array, int index, FunctionReturn value) {
         float[] arr = (float[])array;
         value.floatReturn = arr[index];
      }

      @Override
      public String toString() {
         return "float";
      }
   }

   public static class Int extends Type.Primitive {
      @Override
      public ConstantExpression createConstant(FunctionReturn functionReturn) {
         final int value = functionReturn.intReturn;
         return new ConstantExpression(this) {
            {
               Objects.requireNonNull(Int.this);
            }

            @Override
            public void evaluateTo(FunctionContext context, FunctionReturn functionReturnx) {
               functionReturnx.intReturn = value;
            }
         };
      }

      @Override
      public Object createArray(int length) {
         return new int[length];
      }

      @Override
      public void setValueFromReturn(Object array, int index, FunctionReturn value) {
         int[] arr = (int[])array;
         arr[index] = value.intReturn;
      }

      @Override
      public void getValueFromArray(Object array, int index, FunctionReturn value) {
         int[] arr = (int[])array;
         value.intReturn = arr[index];
      }

      @Override
      public String toString() {
         return "int";
      }
   }

   public static class ObjectType extends Type {
      @Override
      public ConstantExpression createConstant(FunctionReturn functionReturn) {
         final Object object = functionReturn.objectReturn;
         return new ConstantExpression(this) {
            {
               Objects.requireNonNull(ObjectType.this);
            }

            @Override
            public void evaluateTo(FunctionContext context, FunctionReturn functionReturnx) {
               functionReturnx.objectReturn = object;
            }
         };
      }

      @Override
      public Object createArray(int length) {
         return new Object[length];
      }

      @Override
      public void setValueFromReturn(Object array, int index, FunctionReturn value) {
         Object[] arr = (Object[])array;
         arr[index] = value.objectReturn;
      }

      @Override
      public void getValueFromArray(Object array, int index, FunctionReturn value) {
         Object[] arr = (Object[])array;
         value.objectReturn = arr[index];
      }

      @Override
      public String toString() {
         return "Object";
      }
   }

   public abstract static class Primitive extends Type {
   }
}
