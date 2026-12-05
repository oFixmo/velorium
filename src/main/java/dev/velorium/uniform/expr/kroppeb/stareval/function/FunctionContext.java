package dev.velorium.uniform.expr.kroppeb.stareval.function;

import dev.velorium.uniform.expr.kroppeb.stareval.expression.Expression;

public interface FunctionContext {
   Expression getVariable(String var1);

   boolean hasVariable(String var1);
}
