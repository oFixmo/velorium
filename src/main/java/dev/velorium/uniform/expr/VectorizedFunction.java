package dev.velorium.uniform.expr;

import dev.velorium.uniform.expr.kroppeb.stareval.expression.Expression;
import dev.velorium.uniform.expr.kroppeb.stareval.expression.VariableExpression;
import dev.velorium.uniform.expr.kroppeb.stareval.function.FunctionContext;
import dev.velorium.uniform.expr.kroppeb.stareval.function.FunctionReturn;
import dev.velorium.uniform.expr.kroppeb.stareval.function.Type;
import dev.velorium.uniform.expr.kroppeb.stareval.function.TypedFunction;
import java.util.Collection;
import java.util.Objects;

public class VectorizedFunction implements TypedFunction {
   final TypedFunction inner;
   final int size;
   final VectorType.ArrayVector returnType;
   final TypedFunction.Parameter[] parameters;
   private final VectorizedFunction.ElementAccessExpression[] vectorAccessors;
   private int index;
   private final VectorType.ArrayVector.IntObjectObjectObjectConsumer<VectorizedFunction, FunctionContext, FunctionReturn> mapper = (ix, self, ctx, fr) -> {
      self.index = ix;
      self.inner.evaluateTo(self.vectorAccessors, ctx, fr);
   };

   public VectorizedFunction(TypedFunction inner, int size) {
      this.inner = inner;
      this.size = size;
      this.returnType = new VectorType.ArrayVector(inner.getReturnType(), size);
      TypedFunction.Parameter[] innerTypes = inner.getParameters();
      this.parameters = new TypedFunction.Parameter[innerTypes.length];
      this.vectorAccessors = new VectorizedFunction.ElementAccessExpression[innerTypes.length];

      for (int i = 0; i < innerTypes.length; i++) {
         this.parameters[i] = new TypedFunction.Parameter(new VectorType.ArrayVector(innerTypes[i].type(), size));
         this.vectorAccessors[i] = new VectorizedFunction.ElementAccessExpression(innerTypes[i].type());
      }
   }

   @Override
   public Type getReturnType() {
      return this.returnType;
   }

   @Override
   public TypedFunction.Parameter[] getParameters() {
      return this.parameters;
   }

   @Override
   public void evaluateTo(Expression[] params, FunctionContext context, FunctionReturn functionReturn) {
      for (int p = 0; p < params.length; p++) {
         Expression param = params[p];
         param.evaluateTo(context, functionReturn);
         this.vectorAccessors[p].vector = functionReturn.objectReturn;
      }

      this.returnType.map(this, context, functionReturn, this.mapper);
   }

   class ElementAccessExpression implements Expression {
      final Type parameterType;
      Object vector;

      ElementAccessExpression(Type parameterType) {
         Objects.requireNonNull(VectorizedFunction.this);
         super();
         this.parameterType = parameterType;
      }

      @Override
      public void evaluateTo(FunctionContext context, FunctionReturn functionReturn) {
         this.parameterType.getValueFromArray(this.vector, VectorizedFunction.this.index, functionReturn);
      }

      @Override
      public void listVariables(Collection<? super VariableExpression> variables) {
         throw new IllegalStateException();
      }
   }
}
