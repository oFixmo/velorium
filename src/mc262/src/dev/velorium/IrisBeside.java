package dev.velorium;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.PreferredGraphicsApi;

public final class IrisBeside {
   private static final String MARKER = "net/irisshaders/iris/Iris.class";
   private static volatile Boolean installed;
   private static volatile Boolean askedVulkan;

   private IrisBeside() {
   }

   public static boolean installed() {
      Boolean known = installed;
      if (known == null) {
         known = IrisBeside.class.getClassLoader().getResource("net/irisshaders/iris/Iris.class") != null;
         installed = known;
      }

      return known;
   }

   public static void loaded(Options options) {
      if (askedVulkan == null) {
         askedVulkan = options.preferredGraphicsBackend().get() == PreferredGraphicsApi.VULKAN;
      }
   }

   public static boolean draws() {
      if (!installed()) {
         return false;
      } else {
         Boolean asked = askedVulkan;
         if (asked == null) {
            Minecraft minecraft = Minecraft.getInstance();
            asked = minecraft != null && minecraft.options.preferredGraphicsBackend().get() == PreferredGraphicsApi.VULKAN;
         }

         return !asked;
      }
   }
}
