package dev.velorium;

public final class PolydiumBeside {
   private static final String MARKER = "org/polyfrost/polydium/client/perf/SkyFarPlane.class";
   private static volatile Boolean installed;

   private PolydiumBeside() {
   }

   public static boolean installed() {
      Boolean known = installed;
      if (known == null) {
         known = PolydiumBeside.class.getClassLoader().getResource(MARKER) != null;
         installed = known;
      }

      return known;
   }
}
