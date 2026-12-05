package dev.velorium.uniform.expr;

import dev.velorium.uniform.UniformCatalog;
import dev.velorium.uniform.UniformShape;
import dev.velorium.uniform.UniformSource;
import dev.velorium.uniform.Val;
import dev.velorium.uniform.WorldState;
import dev.velorium.uniform.expr.kroppeb.stareval.element.ExpressionElement;
import dev.velorium.uniform.expr.kroppeb.stareval.expression.Expression;
import dev.velorium.uniform.expr.kroppeb.stareval.expression.VariableExpression;
import dev.velorium.uniform.expr.kroppeb.stareval.function.FunctionContext;
import dev.velorium.uniform.expr.kroppeb.stareval.function.FunctionReturn;
import dev.velorium.uniform.expr.kroppeb.stareval.function.Type;
import dev.velorium.uniform.expr.kroppeb.stareval.parser.Parser;
import dev.velorium.uniform.expr.kroppeb.stareval.resolver.ExpressionResolver;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector2i;
import org.joml.Vector3f;
import org.joml.Vector3i;
import org.joml.Vector4f;
import org.joml.Vector4i;

public final class CustomUniforms implements FunctionContext, FrameClock {
   private static final Map<String, Type> TYPES = Map.of(
      "bool", Type.Boolean, "float", Type.Float, "int", Type.Int, "vec2", VectorType.VEC2, "vec3", VectorType.VEC3, "vec4", VectorType.VEC4
   );
   private final Map<String, CustomUniforms.Input> engineInputs = new LinkedHashMap<>();
   private final Map<String, CustomUniforms.Derived> declared = new LinkedHashMap<>();
   private final Map<CustomUniforms.Node, List<CustomUniforms.Node>> dependsOn = new LinkedHashMap<>();
   private final Set<String> exposedNames = new LinkedHashSet<>();
   private final List<CustomUniforms.Node> order = new ArrayList<>();
   private final Set<CustomUniforms.Node> live = new LinkedHashSet<>();
   private final List<String> problems = new ArrayList<>();
   private WorldState world;
   private float deltaSeconds;

   private CustomUniforms() {
   }

   public static CustomUniforms.Builder builder() {
      return new CustomUniforms.BuilderImpl();
   }

   public void update(WorldState world, float dt) {
      this.world = world;
      this.deltaSeconds = dt;
      List<CustomUniforms.Node> failed = null;

      for (CustomUniforms.Node node : this.order) {
         try {
            node.refresh();
         } catch (RuntimeException var7) {
            if (failed == null) {
               failed = new ArrayList<>();
            }

            failed.add(node);
            this.problems.add(node.name + ": no longer evaluated, it threw on frame " + world.frameCounter() + ", " + reason(var7));
         }
      }

      if (failed != null) {
         this.drop(failed);
      }
   }

   public List<String> drainProblems() {
      if (this.problems.isEmpty()) {
         return List.of();
      } else {
         List<String> drained = List.copyOf(this.problems);
         this.problems.clear();
         return drained;
      }
   }

   private void drop(List<CustomUniforms.Node> failed) {
      Set<CustomUniforms.Node> dead = new LinkedHashSet<>(failed);
      boolean growing = true;

      while (growing) {
         growing = false;

         for (CustomUniforms.Node node : this.order) {
            if (!dead.contains(node)) {
               for (CustomUniforms.Node dependency : this.dependsOn.getOrDefault(node, List.of())) {
                  if (dead.contains(dependency)) {
                     dead.add(node);
                     this.problems.add(node.name + ": no longer evaluated either, it reads " + dependency.name);
                     growing = true;
                     break;
                  }
               }
            }
         }
      }

      this.live.removeAll(dead);
      this.order.removeAll(dead);
   }

   @Override
   public float deltaSeconds() {
      return this.deltaSeconds;
   }

   public UniformSource source(String name) {
      CustomUniforms.Derived node = this.declared.get(name);
      return node != null && this.live.contains(node) ? (var1x, out) -> node.writeInto(out) : null;
   }

   public UniformShape shape(String name) {
      CustomUniforms.Derived node = this.declared.get(name);
      return node == null ? null : Type.convert(node.type);
   }

   public Set<String> exposed() {
      Set<String> names = new LinkedHashSet<>();

      for (String name : this.declared.keySet()) {
         if (this.source(name) != null) {
            names.add(name);
         }
      }

      return Collections.unmodifiableSet(names);
   }

   public UniformCatalog layerOn(UniformCatalog engine) {
      UniformCatalog.Builder builder = UniformCatalog.builder(engine);

      for (String name : this.exposed()) {
         builder.add(name, this.shape(name), this.source(name));
      }

      return builder.build();
   }

   @Override
   public boolean hasVariable(String name) {
      return this.engineInputs.containsKey(name) || this.declared.containsKey(name);
   }

   @Override
   public Expression getVariable(String name) {
      CustomUniforms.Node node = this.engineInputs.get(name);
      if (node == null) {
         node = this.declared.get(name);
      }

      if (node == null) {
         throw new IllegalStateException("Unknown variable: " + name);
      } else {
         return node;
      }
   }

   private void resolve(UniformCatalog engine, Map<String, CustomUniforms.Declaration> declarations, List<String> problems) {
      ExpressionResolver resolver = new ExpressionResolver(ExprFunctions.functions, name -> this.typeOf(engine, declarations, name));

      for (CustomUniforms.Declaration declaration : declarations.values()) {
         if (engine.source(declaration.name()) != null) {
            problems.add(declaration.name() + ": shadows a value the engine already answers");
         } else {
            try {
               Expression expression = resolver.resolveExpression(declaration.type(), declaration.tree());
               this.declared.put(declaration.name(), new CustomUniforms.Derived(declaration.name(), declaration.type(), expression));
               if (declaration.exposed()) {
                  this.exposedNames.add(declaration.name());
               }
            } catch (Exception var8) {
               problems.add(declaration.name() + ": " + reason(var8));
            }
         }
      }

      this.sort(problems);
      this.prune();
   }

   private Type typeOf(UniformCatalog engine, Map<String, CustomUniforms.Declaration> declarations, String name) {
      CustomUniforms.Input input = this.engineInputs.get(name);
      if (input != null) {
         return input.type;
      } else {
         UniformSource source = engine.source(name);
         UniformShape shape = engine.natural(name);
         if (source != null && shape != null) {
            Type type = Type.of(shape);
            if (type != null) {
               this.engineInputs.put(name, new CustomUniforms.Input(name, type, source));
               return type;
            }
         }

         CustomUniforms.Declaration declaration = declarations.get(name);
         return declaration == null ? null : declaration.type();
      }
   }

   private void sort(List<String> problems) {
      Map<CustomUniforms.Node, List<CustomUniforms.Node>> requiredBy = new LinkedHashMap<>();
      Map<CustomUniforms.Node, Integer> remaining = new LinkedHashMap<>();
      Set<CustomUniforms.Node> broken = new LinkedHashSet<>();

      for (CustomUniforms.Node node : this.engineInputs.values()) {
         requiredBy.put(node, new ArrayList<>());
      }

      for (CustomUniforms.Node node : this.declared.values()) {
         requiredBy.put(node, new ArrayList<>());
      }

      FunctionReturn scratch = new FunctionReturn();

      for (CustomUniforms.Derived node : this.declared.values()) {
         Set<VariableExpression> variables = new LinkedHashSet<>();
         node.expression.listVariables(variables);
         List<CustomUniforms.Node> dependencies = new ArrayList<>();

         for (VariableExpression variable : variables) {
            if (variable.partialEval(this, scratch) instanceof CustomUniforms.Node dependency) {
               dependencies.add(dependency);
            } else {
               broken.add(node);
            }
         }

         if (!dependencies.isEmpty()) {
            this.dependsOn.put(node, dependencies);
            remaining.put(node, dependencies.size());

            for (CustomUniforms.Node dependency : dependencies) {
               requiredBy.get(dependency).add(node);
            }
         }
      }

      Deque<CustomUniforms.Node> free = new ArrayDeque<>();

      for (CustomUniforms.Node node : requiredBy.keySet()) {
         if (!remaining.containsKey(node)) {
            free.add(node);
         }
      }

      while (!free.isEmpty()) {
         CustomUniforms.Node nodex = free.removeLast();
         if (broken.contains(nodex)) {
            broken.addAll(requiredBy.get(nodex));
         } else {
            this.order.add(nodex);
         }

         for (CustomUniforms.Node dependent : requiredBy.get(nodex)) {
            if (remaining.merge(dependent, -1, Integer::sum) == 0) {
               remaining.remove(dependent);
               free.add(dependent);
            }
         }
      }

      for (CustomUniforms.Node nodex : broken) {
         problems.add(nodex.name + ": dropped, it or something it reads could not be resolved");
      }

      for (CustomUniforms.Node nodex : remaining.keySet()) {
         problems.add(nodex.name + ": dropped, it takes part in a circular reference");
      }
   }

   private void prune() {
      Deque<CustomUniforms.Node> pending = new ArrayDeque<>();

      for (String name : this.exposedNames) {
         CustomUniforms.Derived node = this.declared.get(name);
         if (node != null && this.order.contains(node)) {
            pending.add(node);
         }
      }

      while (!pending.isEmpty()) {
         CustomUniforms.Node node = pending.removeLast();
         if (this.live.add(node)) {
            pending.addAll(this.dependsOn.getOrDefault(node, List.of()));
         }
      }

      this.order.retainAll(this.live);
   }

   private static String reason(Throwable e) {
      String message = e.getMessage();
      return message != null && !message.isBlank() ? message : e.getClass().getSimpleName();
   }

   public interface Builder {
      CustomUniforms.Builder declare(String var1, String var2, String var3, boolean var4);

      CustomUniforms build(UniformCatalog var1, List<String> var2);
   }

   private static final class BuilderImpl implements CustomUniforms.Builder {
      private final Map<String, CustomUniforms.Declaration> declarations = new LinkedHashMap<>();
      private final List<String> refused = new ArrayList<>();

      @Override
      public CustomUniforms.Builder declare(String name, String type, String expression, boolean exposed) {
         if (this.declarations.containsKey(name)) {
            this.refused.add(name + ": declared more than once, the later one is ignored");
            return this;
         } else {
            Type declared = CustomUniforms.TYPES.get(type);
            if (declared == null) {
               this.refused.add(name + ": " + type + " is not a type a custom uniform may take");
               return this;
            } else {
               ExpressionElement tree;
               try {
                  tree = Parser.parse(expression, ExprGrammar.options);
               } catch (Exception var8) {
                  this.refused.add(name + ": " + CustomUniforms.reason(var8) + " (= " + expression + ")");
                  return this;
               }

               this.declarations.put(name, new CustomUniforms.Declaration(name, declared, tree, exposed));
               return this;
            }
         }
      }

      @Override
      public CustomUniforms build(UniformCatalog engine, List<String> problems) {
         problems.addAll(this.refused);
         CustomUniforms uniforms = new CustomUniforms();
         uniforms.resolve(engine, this.declarations, problems);
         return uniforms;
      }
   }

   private record Declaration(String name, Type type, ExpressionElement tree, boolean exposed) {
   }

   private final class Derived extends CustomUniforms.Node {
      private final Expression expression;
      private final FunctionReturn held;

      private Derived(String name, Type type, Expression expression) {
         Objects.requireNonNull(CustomUniforms.this);
         super(name, type);
         this.held = new FunctionReturn();
         this.expression = expression;
      }

      @Override
      void refresh() {
         this.expression.evaluateTo(CustomUniforms.this, this.held);
         if (this.type == Type.Boolean) {
            this.setBoolean(this.held.booleanReturn);
         } else if (this.type == Type.Int) {
            this.setInt(this.held.intReturn);
         } else if (this.type == Type.Float) {
            this.setFloat(this.held.floatReturn);
         } else if (this.object instanceof Vector2f v) {
            v.set((Vector2f)this.held.objectReturn);
         } else if (this.object instanceof Vector3f v) {
            v.set((Vector3f)this.held.objectReturn);
         } else if (this.object instanceof Vector4f v) {
            v.set((Vector4f)this.held.objectReturn);
         }
      }
   }

   private final class Input extends CustomUniforms.Node {
      private final UniformSource source;
      private final Val value;

      private Input(String name, Type type, UniformSource source) {
         Objects.requireNonNull(CustomUniforms.this);
         super(name, type);
         this.value = new Val();
         this.source = source;
      }

      @Override
      void refresh() {
         this.source.read(CustomUniforms.this.world, this.value);
         if (this.type == Type.Int) {
            this.setInt(this.value.i(0));
         } else if (this.type == Type.Float) {
            this.setFloat(this.value.f(0));
         } else if (this.object instanceof Vector2f v) {
            v.set(this.value.f(0), this.value.f(1));
         } else if (this.object instanceof Vector3f v) {
            v.set(this.value.f(0), this.value.f(1), this.value.f(2));
         } else if (this.object instanceof Vector4f v) {
            v.set(this.value.f(0), this.value.f(1), this.value.f(2), this.value.f(3));
         } else if (this.object instanceof Vector2i v) {
            v.set(this.value.i(0), this.value.i(1));
         } else if (this.object instanceof Vector3i v) {
            v.set(this.value.i(0), this.value.i(1), this.value.i(2));
         } else if (this.object instanceof Vector4i v) {
            v.set(this.value.i(0), this.value.i(1), this.value.i(2), this.value.i(3));
         } else if (this.object instanceof Matrix3f m) {
            m.set(this.value.mat3());
         } else if (this.object instanceof Matrix4f m) {
            m.set(this.value.mat4());
         }
      }
   }

   private abstract static class Node implements VariableExpression {
      final String name;
      final Type type;
      final Object object;
      private boolean booleanValue;
      private int intValue;
      private float floatValue;

      Node(String name, Type type) {
         this.name = name;
         this.type = type;
         this.object = carrier(type);
      }

      private static Object carrier(Type type) {
         if (type == VectorType.VEC2) {
            return new Vector2f();
         } else if (type == VectorType.VEC3) {
            return new Vector3f();
         } else if (type == VectorType.VEC4) {
            return new Vector4f();
         } else if (type == VectorType.I_VEC2) {
            return new Vector2i();
         } else if (type == VectorType.I_VEC3) {
            return new Vector3i();
         } else if (type == VectorType.I_VEC4) {
            return new Vector4i();
         } else if (type == MatrixType.MAT3) {
            return new Matrix3f();
         } else {
            return type == MatrixType.MAT4 ? new Matrix4f() : null;
         }
      }

      abstract void refresh();

      @Override
      public final void evaluateTo(FunctionContext context, FunctionReturn functionReturn) {
         if (this.type == Type.Boolean) {
            functionReturn.booleanReturn = this.booleanValue;
         } else if (this.type == Type.Int) {
            functionReturn.intReturn = this.intValue;
         } else if (this.type == Type.Float) {
            functionReturn.floatReturn = this.floatValue;
         } else {
            functionReturn.objectReturn = this.object;
         }
      }

      final void writeInto(Val out) {
         if (this.type == Type.Boolean) {
            out.set(this.booleanValue);
         } else if (this.type == Type.Int) {
            out.set(this.intValue);
         } else if (this.type == Type.Float) {
            out.set(this.floatValue);
         } else if (this.object instanceof Vector2f v) {
            out.set(v.x, v.y);
         } else if (this.object instanceof Vector3f v) {
            out.set(v.x, v.y, v.z);
         } else if (this.object instanceof Vector4f v) {
            out.set(v.x, v.y, v.z, v.w);
         }
      }

      final void setBoolean(boolean value) {
         this.booleanValue = value;
      }

      final void setInt(int value) {
         this.intValue = value;
      }

      final void setFloat(float value) {
         this.floatValue = value;
      }
   }
}
