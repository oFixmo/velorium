package dev.velorium.uniform.expr.kroppeb.stareval.function;

import dev.velorium.uniform.expr.kroppeb.stareval.expression.Expression;

@FunctionalInterface
public interface FF2BFunction extends TypedFunction {
   boolean eval(float var1, float var2);

   @Override
   default void evaluateTo(Expression[] params, FunctionContext context, FunctionReturn functionReturn) {
      params[0].evaluateTo(context, functionReturn);
      float a = functionReturn.floatReturn;
      params[1].evaluateTo(context, functionReturn);
      float b = functionReturn.floatReturn;
      functionReturn.booleanReturn = this.eval(a, b);
   }

   @Override
   default Type getReturnType() {
      return Type.Boolean;
   }

   @Override
   default TypedFunction.Parameter[] getParameters() {
      return new TypedFunction.Parameter[]{Type.FloatParameter, Type.FloatParameter};
   }
}
