package dev.velorium.uniform.expr;

import dev.velorium.uniform.expr.kroppeb.stareval.Util;
import dev.velorium.uniform.expr.kroppeb.stareval.expression.Expression;
import dev.velorium.uniform.expr.kroppeb.stareval.function.AbstractTypedFunction;
import dev.velorium.uniform.expr.kroppeb.stareval.function.FunctionContext;
import dev.velorium.uniform.expr.kroppeb.stareval.function.FunctionReturn;
import dev.velorium.uniform.expr.kroppeb.stareval.function.Type;
import java.util.Arrays;

public class VectorConstructor extends AbstractTypedFunction {
   public VectorConstructor(Type inner, int size) {
      super(new VectorType.ArrayVector(inner, size), Util.make(new Type[size], params -> Arrays.fill(params, inner)));
   }

   public VectorType.ArrayVector getReturnType() {
      return (VectorType.ArrayVector)super.getReturnType();
   }

   @Override
   public void evaluateTo(Expression[] params, FunctionContext context, FunctionReturn functionReturn) {
      VectorType.ArrayVector vectorType = this.getReturnType();
      vectorType.map(params, context, functionReturn, (i, p, ctx, fr) -> p[i].evaluateTo(ctx, fr));
   }
}
