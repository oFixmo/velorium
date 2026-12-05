package dev.velorium.sodium;

import net.caffeinemc.mods.sodium.client.render.viewport.frustum.Frustum;

public final class ShadowCull implements Frustum {
   private final Frustum planes;
   private final float distance;
   private final float safeZone;

   public ShadowCull(Frustum planes, float distance, float safeZone) {
      this.planes = planes;
      this.distance = distance;
      this.safeZone = safeZone;
   }

   public boolean testAab(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
      return this.inside(minX, minY, minZ, maxX, maxY, maxZ) && this.planes.testAab(minX, minY, minZ, maxX, maxY, maxZ);
   }

   public int intersectAab(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
      if (!this.inside(minX, minY, minZ, maxX, maxY, maxZ)) {
         return -3;
      } else {
         int shape = this.planes.intersectAab(minX, minY, minZ, maxX, maxY, maxZ);
         if (shape != -2) {
            return shape;
         } else {
            return !within(this.distance, minX, minY, minZ, maxX, maxY, maxZ)
                  && (!(this.safeZone >= 0.0F) || !within(this.safeZone, minX, minY, minZ, maxX, maxY, maxZ))
               ? -1
               : -2;
         }
      }
   }

   public boolean testSection(float x, float y, float z) {
      return this.planes.testSection(x, y, z);
   }

   public boolean testSectionExpanded(float x, float y, float z, float extend) {
      return this.planes.testSectionExpanded(x, y, z, extend);
   }

   private boolean inside(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
      return maxX >= -this.distance
         && minX <= this.distance
         && maxY >= -this.distance
         && minY <= this.distance
         && maxZ >= -this.distance
         && minZ <= this.distance;
   }

   private static boolean within(float half, float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
      return minX >= -half && maxX <= half && minY >= -half && maxY <= half && minZ >= -half && maxZ <= half;
   }
}
