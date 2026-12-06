package dev.velorium.uniform;

@FunctionalInterface
public interface UniformSource {
   void read(WorldState var1, Val var2);

   default void read(WorldState world, Val out, int element) {
      this.read(world, out);
   }
}
