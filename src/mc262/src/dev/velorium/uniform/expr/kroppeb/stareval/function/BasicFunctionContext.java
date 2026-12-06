package dev.velorium.uniform.expr.kroppeb.stareval.function;

import dev.velorium.uniform.expr.kroppeb.stareval.expression.Expression;
import dev.velorium.uniform.expr.kroppeb.stareval.expression.VariableExpression;
import java.util.LinkedHashMap;
import java.util.Map;

public class BasicFunctionContext implements FunctionContext {
   private final Map<String, Expression> variables = new LinkedHashMap<>();

   public void setVariable(String name, Expression value) {
      this.variables.put(name, value);
   }

   public void setIntVariable(String name, int value) {
      this.setVariable(name, (VariableExpression) (c, r) -> r.intReturn = value);
   }

   public void setFloatVariable(String name, float value) {
      this.setVariable(name, (VariableExpression) (c, r) -> r.floatReturn = value);
   }

   @Override
   public Expression getVariable(String name) {
      Expression expression = this.variables.get(name);
      if (expression == null) {
         throw new RuntimeException("Variable hasn't been set: " + name);
      } else {
         return expression;
      }
   }

   @Override
   public boolean hasVariable(String name) {
      return this.variables.containsKey(name);
   }
}
