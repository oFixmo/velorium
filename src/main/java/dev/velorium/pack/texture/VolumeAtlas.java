package dev.velorium.pack.texture;

import dev.velorium.pack.model.PackTexture;
import dev.velorium.pack.model.PixelType;

public final class VolumeAtlas {
   public static final int GUTTER = 1;
   private final int width;
   private final int height;
   private final int depth;
   private final int tilesPerRow;
   private final int rows;
   private final PixelType type;
   private final int components;
   private final boolean clamp;

   private VolumeAtlas(int width, int height, int depth, PixelType type, int components, boolean clamp) {
      this.width = width;
      this.height = height;
      this.depth = depth;
      this.tilesPerRow = (int)Math.ceil(Math.sqrt(depth));
      this.rows = (depth + this.tilesPerRow - 1) / this.tilesPerRow;
      this.type = type;
      this.components = components;
      this.clamp = clamp;
   }

   public static VolumeAtlas of(PackTexture.Raw raw, boolean clamp) {
      if (!serves(raw)) {
         throw new IllegalArgumentException(
            "A volume of "
               + raw.sizeX()
               + "x"
               + raw.sizeY()
               + "x"
               + raw.sizeZ()
               + " in "
               + raw.pixelFormat()
               + " "
               + raw.pixelType()
               + " is not one this lays out flat"
         );
      } else {
         return new VolumeAtlas(raw.sizeX(), raw.sizeY(), raw.sizeZ(), raw.pixelType(), raw.pixelFormat().components(), clamp);
      }
   }

   public static boolean serves(PackTexture.Raw raw) {
      return raw.shape() == PackTexture.Shape.TEXTURE_3D
         && raw.sizeX() > 0
         && raw.sizeY() > 0
         && raw.sizeZ() > 0
         && RawTexels.holds(raw.pixelType(), raw.pixelFormat());
   }

   public boolean fits() {
      return RawTexels.fits(this.atlasWidth(), this.atlasHeight(), this.texelBytes());
   }

   public int index(int x, int y, int z) {
      return x + y * this.width + z * this.width * this.height;
   }

   public int texel(int x, int y, int z) {
      int column = z % this.tilesPerRow * this.tileStride() + 1 + x;
      int row = z / this.tilesPerRow * this.tileHeight() + 1 + y;
      return row * this.atlasWidth() + column;
   }

   public byte[] spread(byte[] blob) {
      int in = this.components * this.channelBytes();
      long texels = (long)this.width * this.height * this.depth;
      if (blob.length < texels * in) {
         throw new IllegalArgumentException(
            "A volume of " + this.width + "x" + this.height + "x" + this.depth + " needs " + texels * in + " bytes and this blob holds " + blob.length
         );
      } else {
         int out = this.texelBytes();
         byte[] one = RawTexels.one(this.type);
         byte[] atlas = new byte[this.atlasWidth() * this.atlasHeight() * out];

         for (int z = 0; z < this.depth; z++) {
            for (int v = -1; v < this.height + 1; v++) {
               for (int u = -1; u < this.width + 1; u++) {
                  int x = this.past(u, this.width);
                  int y = this.past(v, this.height);
                  int to = this.texel(u, v, z) * out;
                  System.arraycopy(blob, this.index(x, y, z) * in, atlas, to, in);
                  if (this.components <= 3) {
                     System.arraycopy(one, 0, atlas, to + 3 * this.channelBytes(), one.length);
                  }
               }
            }
         }

         return atlas;
      }
   }

   private int past(int at, int size) {
      return this.clamp ? Math.clamp((long)at, 0, size - 1) : Math.floorMod(at, size);
   }

   public int tileStride() {
      return this.width + 2;
   }

   public int tileHeight() {
      return this.height + 2;
   }

   public int tilesPerRow() {
      return this.tilesPerRow;
   }

   public int atlasWidth() {
      return this.tilesPerRow * this.tileStride();
   }

   public int atlasHeight() {
      return this.rows * this.tileHeight();
   }

   public int width() {
      return this.width;
   }

   public int height() {
      return this.height;
   }

   public int depth() {
      return this.depth;
   }

   public PixelType type() {
      return this.type;
   }

   public int components() {
      return this.components;
   }

   public boolean clamp() {
      return this.clamp;
   }

   public int channelBytes() {
      return this.type.channelBytes();
   }

   public int texelBytes() {
      return 4 * this.channelBytes();
   }
}
