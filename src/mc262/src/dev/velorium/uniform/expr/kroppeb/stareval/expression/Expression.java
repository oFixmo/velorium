package dev.velorium.uniform.expr.kroppeb.stareval.expression;

import dev.velorium.uniform.expr.kroppeb.stareval.function.FunctionContext;
import dev.velorium.uniform.expr.kroppeb.stareval.function.FunctionReturn;
import java.util.Collection;

public interface Expression {
   void evaluateTo(FunctionContext var1, FunctionReturn var2);

   default Expression partialEval(FunctionContext context, FunctionReturn functionReturn) {
      return this;
   }

   void listVariables(Collection<? super VariableExpression> var1);
}
