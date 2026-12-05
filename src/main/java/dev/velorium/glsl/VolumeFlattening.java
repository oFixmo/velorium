package dev.velorium.glsl;

import dev.velorium.pack.source.IncludeExpander;
import dev.velorium.pack.target.SamplerPlan;
import dev.velorium.pack.target.SamplerTypes;
import dev.velorium.pack.texture.VolumeAtlas;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;

final class VolumeFlattening {
   private static final String VOLUME_LOOKUP = "ofTexture3D_";
   private static final int LOOKUP_ARGUMENTS = 2;
   private static final int LEVELLED_ARGUMENTS = 3;
   private final TokenStream tokens;
   private final IncludeExpander.ExpandedUnit unit;
   private final Map<String, VolumeAtlas> volumes;
   private final Set<String> packMacros;
   private final Map<String, String> macroAliases;
   private final Map<String, VolumeAtlas> readVolumes = new LinkedHashMap<>();
   private int volumeLookups;
   private int volumesLeftAlone;

   VolumeFlattening(
      TokenStream tokens, IncludeExpander.ExpandedUnit unit, Map<String, VolumeAtlas> volumes, Set<String> packMacros, Map<String, String> macroAliases
   ) {
      this.tokens = tokens;
      this.unit = unit;
      this.volumes = Collections.unmodifiableMap(new LinkedHashMap<>(volumes));
      this.packMacros = packMacros;
      this.macroAliases = macroAliases;
   }

   Map<String, VolumeAtlas> read() {
      return this.readVolumes;
   }

   int lookups() {
      return this.volumeLookups;
   }

   int leftAlone() {
      return this.volumesLeftAlone;
   }

   void flatten() {
      if (!this.volumes.isEmpty()) {
         int[] lines = this.tokens.lineNumbers();
         this.volumes.forEach((name, atlas) -> this.flattenOne(name, atlas, lines));
      }
   }

   private void flattenOne(String name, VolumeAtlas atlas, int[] lines) {
      List<Integer> declarations = new ArrayList<>();
      Map<Integer, Integer> lookups = new LinkedHashMap<>();
      boolean elsewhere = this.packMacros.contains(name);
      Set<String> spellings = this.spellingsOf(name);

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.IDENTIFIER && spellings.contains(token.text()) && this.unit.isLive(lines[index])) {
            if (token.directive() != null) {
               if (token.text().equals(name) && !this.aliasBody(index)) {
                  elsewhere = true;
               }
            } else {
               int callee = this.plainLookup(index);
               if (token.text().equals(name) && this.volumeDeclaration(index)) {
                  declarations.add(index);
               } else if (callee >= 0) {
                  lookups.put(index, callee);
               } else {
                  elsewhere = true;
               }
            }
         }
      }

      if (!declarations.isEmpty()) {
         if (elsewhere) {
            this.volumesLeftAlone++;
         } else {
            String forged = SamplerPlan.forged(name);

            for (int declaration : declarations) {
               this.tokens.replace(this.tokens.significantBefore(declaration), "sampler2D");
               this.tokens.replace(declaration, forged);
            }

            lookups.forEach((argument, callee) -> {
               this.tokens.replace(callee, "ofTexture3D_" + name);
               this.tokens.replace(argument, forged);
            });
            this.volumeLookups = this.volumeLookups + lookups.size();
            if (!lookups.isEmpty()) {
               this.readVolumes.put(name, atlas);
            }
         }
      }
   }

   private Set<String> spellingsOf(String name) {
      Set<String> spellings = new HashSet<>();
      spellings.add(name);
      boolean grew = true;

      while (grew) {
         grew = false;

         for (Entry<String, String> alias : this.macroAliases.entrySet()) {
            if (spellings.contains(alias.getValue()) && spellings.add(alias.getKey())) {
               grew = true;
            }
         }
      }

      return spellings;
   }

   private boolean aliasBody(int index) {
      for (int scan = index - 1; scan >= 0; scan--) {
         GlslLexer.Token token = this.tokens.get(scan);
         if (!token.trivia()) {
            return token.macroName() && this.tokens.get(index).text().equals(this.macroAliases.get(token.text()));
         }
      }

      return false;
   }

   private boolean volumeDeclaration(int index) {
      int type = this.tokens.significantBefore(index);
      if (type >= 0 && this.tokens.get(type).kind() == GlslLexer.Kind.IDENTIFIER && "3D".equals(SamplerTypes.shapeOf(this.tokens.get(type).text()))) {
         int cursor = this.tokens.significantBefore(type);

         while (cursor >= 0 && GlslTranslator.isQualifier(this.tokens.get(cursor))) {
            cursor = this.tokens.significantBefore(cursor);
         }

         return cursor >= 0 && this.tokens.get(cursor).identifier("uniform");
      } else {
         return false;
      }
   }

   private int plainLookup(int index) {
      int open = this.tokens.significantBefore(index);
      if (open >= 0 && this.tokens.get(open).operator("(")) {
         int callee = this.tokens.significantBefore(open);
         if (callee >= 0 && (this.tokens.get(callee).identifier("texture") || this.tokens.get(callee).identifier("textureLod"))) {
            int close = this.tokens.matchingBracket(open);
            if (close < 0) {
               return -1;
            } else {
               int arguments = this.arguments(open, close);
               // Only textureLod may carry a third argument into the forged
               // helper: texture's third argument is a bias, not a level, and
               // feeding it into the levelled helper's level slot would
               // silently change the sampling. A biased texture() call marks
               // the volume used elsewhere, so it stays a real 3D texture.
               boolean levelled = this.tokens.get(callee).identifier("textureLod");
               return arguments != 2 && (arguments != 3 || !levelled) ? -1 : callee;
            }
         } else {
            return -1;
         }
      } else {
         return -1;
      }
   }

   private int arguments(int open, int close) {
      int depth = 0;
      int count = 1;

      for (int index = open; index < close; index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.OPERATOR && token.directive() == null) {
            String text = token.text();
            if (text.equals("(") || text.equals("[")) {
               depth++;
            } else if (text.equals(")") || text.equals("]")) {
               depth--;
            } else if (depth == 1 && text.equals(",")) {
               count++;
            }
         }
      }

      return count;
   }

   static List<String> helper(String name, VolumeAtlas atlas) {
      List<String> lines = new ArrayList<>();
      lines.addAll(function(name, atlas, false));
      lines.addAll(function(name, atlas, true));
      return lines;
   }

   private static List<String> function(String name, VolumeAtlas atlas, boolean levelled) {
      String depth = whole(atlas.depth());
      String last = Integer.toString(atlas.depth() - 1);
      String tiles = Integer.toString(atlas.tilesPerRow());
      List<String> lines = new ArrayList<>();
      lines.add("vec4 ofTexture3D_" + name + "(sampler2D ofMap, vec3 ofAt" + (levelled ? ", float ofLevel" : "") + ") {");
      lines.add(atlas.clamp() ? "\tvec3 ofQ = clamp(ofAt, 0.0, 1.0);" : "\tvec3 ofQ = fract(ofAt);");
      lines.add("\tfloat ofZ = ofQ.z * " + depth + " - 0.5;");
      lines.add("\tfloat ofBase = floor(ofZ);");
      lines.add("\tvec2 ofIn = ofQ.xy * vec2(" + whole(atlas.width()) + ", " + whole(atlas.height()) + ") + " + whole(1) + ";");
      if (atlas.clamp()) {
         lines.add("\tint ofNear = clamp(int(ofBase), 0, " + last + ");");
         lines.add("\tint ofFar = clamp(int(ofBase) + 1, 0, " + last + ");");
      } else {
         lines.add("\tint ofNear = int(mod(ofBase, " + depth + "));");
         lines.add("\tint ofFar = int(mod(ofBase + 1.0, " + depth + "));");
      }

      lines.add("\tvec2 ofTile = vec2(" + whole(atlas.tileStride()) + ", " + whole(atlas.tileHeight()) + ");");
      lines.add("\tvec2 ofSize = vec2(" + whole(atlas.atlasWidth()) + ", " + whole(atlas.atlasHeight()) + ");");
      lines.add("\tvec2 ofA = (vec2(ofNear % " + tiles + ", ofNear / " + tiles + ") * ofTile + ofIn) / ofSize;");
      lines.add("\tvec2 ofB = (vec2(ofFar % " + tiles + ", ofFar / " + tiles + ") * ofTile + ofIn) / ofSize;");
      lines.add(
         levelled
            ? "\treturn mix(textureLod(ofMap, ofA, ofLevel), textureLod(ofMap, ofB, ofLevel), clamp(ofZ - ofBase, 0.0, 1.0));"
            : "\treturn mix(texture(ofMap, ofA), texture(ofMap, ofB), clamp(ofZ - ofBase, 0.0, 1.0));"
      );
      lines.add("}");
      return lines;
   }

   private static String whole(int value) {
      return value + ".0";
   }
}
