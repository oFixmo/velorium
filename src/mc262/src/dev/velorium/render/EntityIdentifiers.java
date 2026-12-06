package dev.velorium.render;

public final class EntityIdentifiers {
   private static final int NONE = 0;
   private static final int LANE = 16;
   private static final long LANE_MASK = 65535L;
   private static volatile int entity = 0;
   private static volatile int blockEntity = 0;
   private static volatile int item = 0;

   private EntityIdentifiers() {
   }

   public static void entity(int id) {
      entity = id;
   }

   public static void blockEntity(int id) {
      blockEntity = id;
   }

   public static void item(int id) {
      item = id;
   }

   public static int entity() {
      return entity;
   }

   public static int blockEntity() {
      return blockEntity;
   }

   public static int item() {
      return item;
   }

   public static long packed() {
      return entity & 65535L | (blockEntity & 65535L) << 16 | (item & 65535L) << 32;
   }

   public static void restore(long packed) {
      entity = (short)packed;
      blockEntity = (short)(packed >>> 16);
      item = (short)(packed >>> 32);
   }

   public static void clear() {
      entity = 0;
      blockEntity = 0;
      item = 0;
   }
}
