package dev.velorium.glsl;

import dev.velorium.pack.model.AlphaTest;
import dev.velorium.pack.model.ImageInformation;
import dev.velorium.pack.model.ProgramNames;
import dev.velorium.pack.model.ProgramStage;
import dev.velorium.pack.model.TargetFormat;
import dev.velorium.pack.model.TargetName;
import dev.velorium.pack.option.EngineDefines;
import dev.velorium.pack.source.IncludeExpander;
import dev.velorium.pack.target.ConstDirectives;
import dev.velorium.pack.target.DrawBuffers;
import dev.velorium.pack.target.SamplerPlan;
import dev.velorium.pack.target.SamplerTypes;
import dev.velorium.pack.texture.CustomImageView;
import dev.velorium.pack.texture.CustomImages;
import dev.velorium.pack.texture.VolumeAtlas;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeMap;
import java.util.Map.Entry;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

public final class GlslTranslator {
   static final String FOG_COORD = "of_FogFragCoord";
   static final String FRONT_COLOUR = "of_FrontColor";
   static final String ENTITY_COLOR = "entityColor";
   static final List<String> ENTITY_IDS = List.copyOf(LegacyGlsl.ENTITY_UNIFORMS.keySet());
   static final String OVERLAY = "ofOverlay";
   private static final int MAX_FRAGMENT_OUTPUTS = 8;
   static final String ORDER_OUTPUTS = "ofOrderOutputs";
   static final String PACK_MAIN = "ofPackMain";
   static final String DEPTH_CONV = "of_DepthConv";
   static final String SHADOW_COMPARE = "ofShadowCompare";
   private static final Set<String> COMPARABLE_LOOKUPS = Set.of("texture", "textureLod", "textureOffset", "textureLodOffset");
   private static final Set<String> DERIVATIVE_CALLS = Set.of(
      "dFdx", "dFdy", "fwidth", "dFdxFine", "dFdyFine", "fwidthFine", "dFdxCoarse", "dFdyCoarse", "fwidthCoarse"
   );
   private static final String COMPUTE_DERIVATIVES = "GL_KHR_compute_shader_derivatives";
   private static final boolean SOFT_COMPARE = Boolean.getBoolean("velorium.softShadowCompare");
   private static volatile boolean softCompareArmed;
   private static volatile boolean shadowChainZero;
   private static volatile boolean shadowChainOne;
   private static volatile Set<Integer> packShadowColorChains = Set.of();
   private static volatile Set<Integer> packColorChains = Set.of();
   static final String REDUCED_SIN = "ofReducedSin";
   static final String REDUCED_COS = "ofReducedCos";
   private static volatile boolean reduceTrig = true;
   private static final AtomicInteger TRIG_SITES = new AtomicInteger();
   static final String HASH = "ofHash";
   private static final String CENTER_DEPTH = "centerDepthSmooth";
   private static final String CENTER_DEPTH_TYPE = "float";
   private static final String SAMPLER_2D = "sampler2D";
   private static final String DRAW_MODEL_VIEW = "(of_CameraBob * of_GameModelView)";
   static final String LOOKUP = "texture";
   static final String LEVELLED_LOOKUP = "textureLod";
   private static final String SHADOW_SHAPE = "Shadow";
   private static final Set<String> LEVELLED_SHADOW_SHAPES = Set.of("1DShadow", "1DArrayShadow", "2DShadow");
   private static final String BASE_LEVEL = "0.0";
   private static final String MIPMAP_SUFFIX = "MipmapEnabled";
   private static final String TEX_SHRINK = "of_TexShrink";
   private static final String PASS_COLOUR = "of_PassColour";
   private static final int MAX_SOURCE_CHARACTERS = 4000000;
   private static final int MAX_MACRO_HOPS = 8;
   private final IncludeExpander.ExpandedUnit unit;
   private final ProgramStage stage;
   private final Map<String, String> engineDefines;
   private final VertexInputs inputs;
   private final List<String> bound;
   private final String program;
   private final VolumeFlattening volumes;
   private final AlphaTest alphaTest;
   private final boolean coverage;
   private final TokenStream tokens;
   private final VaryingSplit splits;
   private final Set<String> packMacros = new HashSet<>();
   private final Set<Integer> macroParameterTokens = new HashSet<>();
   private final Map<String, Set<String>> macroBodies = new HashMap<>();
   private final Map<String, String> macroAliases = new HashMap<>();
   private final Map<String, Boolean> macroConstant = new HashMap<>();
   private final Set<String> declaredNames = new HashSet<>();
   private final Set<String> shadowedBuiltins = new HashSet<>();
   private final Map<String, String> blockMembers = new LinkedHashMap<>();
   private final Map<String, String> samplers = new LinkedHashMap<>();
   private final Map<String, String> memoryQualifiers = new LinkedHashMap<>();
   private final Map<String, String> imageFormats = new LinkedHashMap<>();
   private final List<TranslatedUnit.StorageBlock> storageBlocks = new ArrayList<>();
   private final List<GlslTranslator.Scoped> comparisonSamplers = new ArrayList<>();
   private final List<GlslTranslator.Scoped> hardwareComparisonSamplers = new ArrayList<>();
   private final List<GlslTranslator.Scoped> retypedSamplers = new ArrayList<>();
   private final List<GlslTranslator.Scoped> samplerParameters = new ArrayList<>();
   private final Set<GlslTranslator.Scoped> unlevelledParameters = new LinkedHashSet<>();
   private final List<GlslTranslator.SamplerParameter> typedParameters = new ArrayList<>();
   private final Map<Integer, GlslTranslator.Output> packOutputs = new TreeMap<>();
   private final Set<String> injectedNames = new HashSet<>();
   private final List<String> conflicts = new ArrayList<>();
   private final List<Integer> drawBuffers = new ArrayList<>();
   private final Map<String, String> synthesized = new LinkedHashMap<>();
   private boolean coreProfile;
   private final List<GlslTranslator.FileScope> declaredInputs = new ArrayList<>();
   private final Set<String> declaredOutputs = new LinkedHashSet<>();
   private final List<GlslTranslator.FileScope> declaredOutputScopes = new ArrayList<>();
   private final Set<String> droppedInputs = new LinkedHashSet<>();
   private final Map<String, String> unprovidedInputs = new LinkedHashMap<>();
   private final Map<String, String> owedOutputs = new LinkedHashMap<>();
   private Set<String> declaredAfter = Set.of();
   private Set<String> used = Set.of();
   private boolean mainWrapped;
   private int maxFragmentOutput = -1;
   private boolean legacySlotZero;
   private boolean ordered;
   private int dynamicFragData;
   private int shadowCalls;
   private int unwrappedShadowCalls;
   private int softRewrites;
   private int trigCalls;
   private int trigSites;
   private int hashCalls;
   private final Set<String> packBuiltinCalls = new HashSet<>();
   private int gameTextureMatrix;
   private int gameModelView;
   private int strippedExtensions;
   private final Set<String> extensions = new LinkedHashSet<>();
   private boolean computeDerivativeLayout;
   private boolean depthEpilogue;
   private boolean terrainPrologue;
   private boolean distantPrologue;
   private boolean alphaEpilogue;
   private boolean entityWrapped;
   private boolean linesWrapped;
   private boolean makesOverlayColour;
   private boolean covers;
   private boolean namesFragDepth;
   private int packMainName = -1;
   private int[] regions = new int[0];
   private int depthLookups;
   private int parameterLookups;
   private int pinnedLookups;
   private int unpinnedParameterLookups;
   private int fragCoordZ;
   private int fragCoordXyz;
   private int fragCoordUnhandled;
   private int fragDepthWrites;
   private int fragDepthUnhandled;
   private static final Set<String> INTERPOLATION_QUALIFIERS = Set.of("flat", "smooth", "noperspective");
   private static final Set<String> OTHER_QUALIFIERS = Set.of("centroid", "sample", "invariant", "precise", "highp", "mediump", "lowp");

   public static void reduceTrig(boolean on) {
      reduceTrig = on;
      TRIG_SITES.set(0);
   }

   public static int trigSites() {
      return TRIG_SITES.get();
   }

   private GlslTranslator(
      IncludeExpander.ExpandedUnit unit,
      ProgramStage stage,
      Map<String, String> engineDefines,
      VertexInputs inputs,
      List<String> bound,
      AlphaTest alphaTest,
      boolean coverage,
      String program,
      Map<String, VolumeAtlas> volumes
   ) {
      this.unit = unit;
      this.stage = stage;
      this.engineDefines = engineDefines;
      this.inputs = inputs;
      this.bound = List.copyOf(bound);
      this.alphaTest = alphaTest;
      this.coverage = coverage;
      this.program = program;
      String text = unit.text();
      if (text.length() > 4000000) {
         throw new IllegalStateException(unit.entry() + " expands to " + text.length() + " characters, past the 4000000 a unit is allowed");
      } else {
         this.tokens = new TokenStream(GlslLexer.lex(text));
         this.splits = new VaryingSplit(this.tokens, unit, stage, this::fileScopeDeclaration, this.macroAliases);
         this.volumes = new VolumeFlattening(this.tokens, unit, volumes, this.packMacros, this.macroAliases);
      }
   }

   public static TranslatedUnit translate(IncludeExpander.ExpandedUnit unit, ProgramStage stage) {
      return translate(unit, stage, "");
   }

   public static TranslatedUnit translate(IncludeExpander.ExpandedUnit unit, ProgramStage stage, String program) {
      GlslTranslator.Stage prepared = prepare(unit, stage, VertexInputs.WORLD, AlphaTest.OFF, program);
      return prepared.render(prepared.uniforms(), prepared.samplers(), prepared.varyings());
   }

   public static GlslTranslator.Stage prepare(IncludeExpander.ExpandedUnit unit, ProgramStage stage, VertexInputs inputs, AlphaTest alphaTest, String program) {
      return prepare(unit, stage, inputs, inputs.elements(), alphaTest, false, program);
   }

   public static GlslTranslator.Stage prepare(
      IncludeExpander.ExpandedUnit unit, ProgramStage stage, VertexInputs inputs, List<String> bound, AlphaTest alphaTest, boolean coverage, String program
   ) {
      return prepare(unit, stage, inputs, bound, alphaTest, coverage, program, Map.of());
   }

   public static GlslTranslator.Stage prepare(
      IncludeExpander.ExpandedUnit unit,
      ProgramStage stage,
      VertexInputs inputs,
      List<String> bound,
      AlphaTest alphaTest,
      boolean coverage,
      String program,
      Map<String, VolumeAtlas> volumes
   ) {
      GlslTranslator translator = new GlslTranslator(
         unit, stage, EngineDefines.table(EngineDefines.machine()), inputs, bound, alphaTest, coverage, program, volumes
      );
      translator.rewrite();
      return new GlslTranslator.Stage(translator);
   }

   public static void askSoftCompare(boolean asked) {
      softCompareArmed = asked;
   }

   public static void askShadowChains(boolean shadowtex0, boolean shadowtex1) {
      shadowChainZero = shadowtex0;
      shadowChainOne = shadowtex1;
   }

   public static void askChains(boolean shadowtex0, boolean shadowtex1, Collection<Integer> shadowColours, Collection<Integer> colorTargets) {
      shadowChainZero = shadowtex0;
      shadowChainOne = shadowtex1;
      packShadowColorChains = Set.copyOf(shadowColours);
      packColorChains = Set.copyOf(colorTargets);
   }

   private static boolean softCompare() {
      return SOFT_COMPARE || softCompareArmed;
   }

   public static String emissionSwitches() {
      return (reduceTrig ? "trig-reduced" : "trig-driver")
         + (softCompare() ? " compare-in-shader" : " compare-on-sampler")
         + " shadow-chain-"
         + (shadowChainZero ? 49 : 48)
         + (shadowChainOne ? 49 : 48)
         + " shadow-color-chain-"
         + packShadowColorChains
         + " color-chain-"
         + packColorChains
         + " custom-views-v1:"
         + CustomImages.key();
   }

   private void rewrite() {
      this.collectMacroNames();
      this.collectDeclarations();
      this.collectComparisonSamplers();
      this.collectSamplerParameters();
      this.collectStorageBlocks();
      this.collectDrawBuffers();
      this.synthesizeAttributes();
      this.dropVersionAndExtensions();
      this.enableComputeDerivatives();
      this.settleRedefinedMacros();
      this.dropRedeclaredVertexBlock();
      this.flattenInterfaceBlocks();
      this.hideAbsentExtensionMacros();
      this.rewriteIdentifiers();
      this.rewriteGoldbergHash();
      this.volumes.flatten();
      this.convertDepth();
      this.dropPrecision();
      this.demoteNonConstantInitialisers();
      this.rewriteFragmentOutputs();
      this.liftFragmentOutputs();
      this.moveCenterDepth();
      this.liftUniforms();
      this.nameCustomImageViews();
      this.pinLookupLevels();
      this.planAlphaEpilogue();
      this.planCoverage();
      this.regions = this.regions();
      this.orderFragmentOutputs();
      this.wrapMain();
      this.splits.split();
      this.wrapMainForSplits();
      this.collectVaryings();
      this.used = this.usedNames();
      this.declaredAfter = this.declaredUnderAType();
      TRIG_SITES.addAndGet(this.trigSites);
   }

   private TranslatedUnit render(
      List<TranslatedUnit.Uniform> block,
      List<TranslatedUnit.Uniform> samplers,
      Set<String> varyings,
      Set<String> shadowed,
      Map<String, String> sharedMemory,
      Map<String, String> sharedFormats
   ) {
      Map<String, String> memory = new LinkedHashMap<>(sharedMemory);
      memory.putAll(this.memoryQualifiers);
      Map<String, String> formats = new LinkedHashMap<>(sharedFormats);
      formats.putAll(this.imageFormats);
      Emitter emitter = this.emitter(memory, formats);
      return new TranslatedUnit(
         this.unit.entry(),
         this.stage,
         emitter.header(block, samplers, varyings, shadowed) + this.body(shadowed) + "\n" + emitter.wrapper(varyings, shadowed),
         this.notes(),
         List.copyOf(this.drawBuffers),
         List.copyOf(block),
         List.copyOf(samplers)
      );
   }

   private String body(Set<String> shadowed) {
      this.undefineRedefinedMacros();
      if (shadowed.isEmpty()) {
         return this.tokens.join();
      } else {
         StringBuilder text = new StringBuilder();

         for (int index = 0; index < this.tokens.size(); index++) {
            GlslLexer.Token token = this.tokens.get(index);
            boolean rename = token.kind() == GlslLexer.Kind.IDENTIFIER
               && shadowed.contains(token.text())
               && !token.macroName()
               && (token.directive() == null || !LegacyGlsl.OPAQUE_DIRECTIVES.contains(token.directive()));
            text.append(rename ? "ofOwn_" + token.text() : token.text());
         }

         return text.toString();
      }
   }

   private List<TranslatedUnit.Uniform> ownBlock() {
      List<TranslatedUnit.Uniform> block = new ArrayList<>();

      for (Entry<String, String> member : LegacyGlsl.FIXED_FUNCTION_MEMBERS.entrySet()) {
         if (this.used.contains(member.getKey())) {
            block.add(TranslatedUnit.Uniform.of(member.getKey(), member.getValue()));
         }
      }

      for (Entry<String, String> memberx : LegacyGlsl.CORE_MATRICES.entrySet()) {
         if (this.used.contains(memberx.getKey()) && !this.declaredNames.contains(memberx.getKey())) {
            block.add(TranslatedUnit.Uniform.of(memberx.getKey(), memberx.getValue()));
         }
      }

      if (LegacyGlsl.drawsEntities(this.program) && !this.inputs.overlay()) {
         for (Entry<String, String> memberxx : LegacyGlsl.ENTITY_UNIFORMS.entrySet()) {
            if (this.used.contains(memberxx.getKey()) && !this.declaredNames.contains(memberxx.getKey())) {
               block.add(TranslatedUnit.Uniform.of(memberxx.getKey(), memberxx.getValue()));
            }
         }
      }

      if (this.inputs == VertexInputs.GLINT && this.used.contains("of_Color")) {
         block.add(TranslatedUnit.Uniform.of("of_GlintAlpha", "float of_GlintAlpha"));
      }

      if (this.used.contains("of_CameraBob")) {
         block.add(TranslatedUnit.Uniform.of("of_CameraBob", "mat4 of_CameraBob"));
      }

      if (this.linesWrapped) {
         for (String name : List.of("viewWidth", "viewHeight")) {
            if (!this.declaredNames.contains(name)) {
               block.add(TranslatedUnit.Uniform.of(name, "float " + name));
            }
         }
      }

      // The reference loaders prepend the standard uniforms to every stage,
      // so a pack may read one it never declares (Derivative's deferred
      // vertex reads frameTimeCounter out of a shared header that declares
      // it only for other programs). Declare the ones this stage reads but
      // never declares; the value side answers them by name. entityColor is
      // the one exception on overlay draws, where the game supplies it
      // itself and liftUniforms has already struck it from the block.
      for (Entry<String, String> member : LegacyGlsl.STANDARD_UNIFORMS.entrySet()) {
         if (this.used.contains(member.getKey())
            && !this.declaredNames.contains(member.getKey())
            && !this.blockMembers.containsKey(member.getKey())
            && !(this.inputs.overlay() && member.getKey().equals("entityColor"))) {
            block.add(TranslatedUnit.Uniform.of(member.getKey(), member.getValue()));
         }
      }

      block.addAll(asUniforms(this.blockMembers));
      return block;
   }

   static List<TranslatedUnit.Uniform> asUniforms(Map<String, String> declarations) {
      return declarations.entrySet().stream().map(entry -> TranslatedUnit.Uniform.of(entry.getKey(), entry.getValue())).toList();
   }

   private void collectMacroNames() {
      Set<String> glReserved = new HashSet<>();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.HASH) {
            String directive = token.directive();
            if ("define".equals(directive) || "undef".equals(directive)) {
               int name = this.tokens.macroNameAfter(index);
               if (name >= 0) {
                  String macroName = this.tokens.get(name).text();
                  if (macroName.startsWith("GL_")) {
                     glReserved.add(macroName);
                  }
               }
            }
         }
      }

      if (!glReserved.isEmpty()) {
         for (int indexx = 0; indexx < this.tokens.size(); indexx++) {
            GlslLexer.Token token = this.tokens.get(indexx);
            if (glReserved.contains(token.text())) {
               this.tokens.replace(indexx, "VL_" + token.text());
            }
         }
      }

      int[] lines = this.tokens.lineNumbers();

      for (int indexxx = 0; indexxx < this.tokens.size(); indexxx++) {
         GlslLexer.Token token = this.tokens.get(indexxx);
         if (token.kind() == GlslLexer.Kind.HASH && LegacyGlsl.NAMING_DIRECTIVES.contains(token.directive())) {
            int name = this.tokens.macroNameAfter(indexxx);
            if (name >= 0) {
               this.tokens.naming(name);
               if (token.directive().equals("define")) {
                  this.markMacroParameters(name);
                  String macro = this.tokens.get(name).text();
                  this.packMacros.add(macro);
                  this.macroBodies.computeIfAbsent(macro, var0 -> new HashSet<>()).addAll(this.bodyNames(name));
                  if (this.unit.isLive(lines[indexxx])) {
                     this.macroAliases.merge(macro, this.aliasOf(name).orElse(""), (first, second) -> (String)(first.equals(second) ? first : ""));
                  }
               }
            }
         }
      }
   }

   private Optional<String> aliasOf(int name) {
      String target = null;

      for (int scan = name + 1; scan < this.tokens.size(); scan++) {
         GlslLexer.Token token = this.tokens.get(scan);
         if (token.kind() != GlslLexer.Kind.NEWLINE) {
            if (!token.trivia()) {
               if (token.kind() != GlslLexer.Kind.IDENTIFIER || target != null) {
                  return Optional.empty();
               }

               target = token.text();
            }
            continue;
         }
         break;
      }

      return Optional.ofNullable(target);
   }

   static String storageWord(GlslLexer.Token token, Map<String, String> aliases) {
      if (token.kind() != GlslLexer.Kind.IDENTIFIER) {
         return null;
      } else {
         String word = !token.text().equals("in") && !token.text().equals("out") ? aliases.getOrDefault(token.text(), "") : token.text();
         return !word.equals("in") && !word.equals("out") ? null : word;
      }
   }

   private Set<String> bodyNames(int name) {
      Set<String> parameters = new HashSet<>();
      int scan = this.macroParameters(name, parameters);

      Set<String> names;
      for (names = new HashSet<>(); scan < this.tokens.size(); scan++) {
         GlslLexer.Token token = this.tokens.get(scan);
         if (token.kind() == GlslLexer.Kind.NEWLINE) {
            break;
         }

         if (token.kind() == GlslLexer.Kind.IDENTIFIER && !parameters.contains(token.text())) {
            names.add(token.text());
         }
      }

      return names;
   }

   private int macroParameters(int name, Set<String> parameters) {
      int scan = name + 1;
      if (scan < this.tokens.size() && this.tokens.get(scan).operator("(")) {
         scan++;

         for (; scan < this.tokens.size(); scan++) {
            GlslLexer.Token token = this.tokens.get(scan);
            if (token.kind() == GlslLexer.Kind.NEWLINE || token.operator(")")) {
               break;
            }

            if (token.kind() == GlslLexer.Kind.IDENTIFIER) {
               parameters.add(token.text());
            }
         }

         return scan;
      } else {
         return scan;
      }
   }

   private void markMacroParameters(int name) {
      Set<String> parameters = new HashSet<>();
      int scan = this.macroParameters(name, parameters);
      if (!parameters.isEmpty()) {
         for (int index = name + 1; index < scan; index++) {
            this.macroParameterTokens.add(index);
         }

         for (; scan < this.tokens.size(); scan++) {
            GlslLexer.Token token = this.tokens.get(scan);
            if (token.kind() == GlslLexer.Kind.NEWLINE) {
               return;
            }

            if (token.kind() == GlslLexer.Kind.IDENTIFIER && parameters.contains(token.text())) {
               this.macroParameterTokens.add(scan);
            }
         }
      }
   }

   private void collectDeclarations() {
      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.IDENTIFIER && token.directive() == null) {
            int before = this.tokens.significantBefore(index);
            if (before >= 0 && LegacyGlsl.TYPE_NAMES.contains(this.tokens.get(before).text())) {
               this.declaredNames.add(token.text());
               this.declaredNames.addAll(this.continuationDeclarators(index));
               if (LegacyGlsl.POST_120_BUILTINS.contains(token.text()) && this.tokens.callOpener(index) >= 0) {
                  this.shadowedBuiltins.add(token.text());
               }
            }
         }
      }
   }

   private List<String> continuationDeclarators(int first) {
      int end = this.tokens.statementEnd(first);
      if (end < 0) {
         return List.of();
      } else {
         List<String> names = new ArrayList<>();
         int depth = 0;
         boolean expectName = false;

         for (int index = this.tokens.significantAfter(first); index >= 0 && index <= end; index = this.tokens.significantAfter(index)) {
            GlslLexer.Token token = this.tokens.get(index);
            if (token.operator("(") || token.operator("[") || token.operator("{")) {
               depth++;
            } else if (!token.operator(")") && !token.operator("]") && !token.operator("}")) {
               if (depth == 0 && token.operator(",")) {
                  expectName = true;
               } else if (expectName) {
                  if (token.kind() != GlslLexer.Kind.IDENTIFIER || !this.declaratorFollows(index)) {
                     return names;
                  }

                  names.add(token.text());
                  expectName = false;
               }
            } else {
               if (depth == 0) {
                  return names;
               }

               depth--;
            }
         }

         return names;
      }
   }

   private boolean declaratorFollows(int name) {
      int next = this.tokens.significantAfter(name);
      if (next < 0) {
         return false;
      } else {
         GlslLexer.Token token = this.tokens.get(next);
         return token.operator(",") || token.operator(";") || token.operator("=") || token.operator("[");
      }
   }

   private void collectDrawBuffers() {
      DrawBuffers.parse(this.unit).stream().limit(8L).forEach(this.drawBuffers::add);
   }

   private void dropVersionAndExtensions() {
      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.HASH) {
            if (token.directive().equals("extension")) {
               this.strippedExtensions++;
               String named = this.extensionNamed(index);
               if (named != null && !VendorExtensions.absent(named, this.stage)) {
                  this.extensions.add(named);
               }
            } else {
               if (!token.directive().equals("version")) {
                  continue;
               }

               this.coreProfile = this.declaresCoreProfile(index);
            }

            this.tokens.blankDirective(index);
         }
      }
   }

   private void enableComputeDerivatives() {
      if (this.stage != ProgramStage.COMPUTE || VendorExtensions.absent(COMPUTE_DERIVATIVES, this.stage)) {
         return;
      }

      if (!this.extensions.contains(COMPUTE_DERIVATIVES)) {
         for (int index = 0; index < this.tokens.size(); index++) {
            GlslLexer.Token token = this.tokens.get(index);
            if (token.kind() == GlslLexer.Kind.IDENTIFIER
               && token.directive() == null
               && DERIVATIVE_CALLS.contains(token.text())
               && !this.packMacros.contains(token.text())
               && !this.declaredNames.contains(token.text())
               && this.tokens.callOpener(index) >= 0) {
               this.extensions.add(COMPUTE_DERIVATIVES);
               break;
            }
         }
      }

      // DERIV-2 completion (found by the in-game test, 2026-12-02): enabling
      // GL_KHR_compute_shader_derivatives is not enough for shaderc — a
      // compute shader must also declare which derivative group it uses, or
      // every dFdx/dFdy/fwidth call is rejected with "requires a
      // derivative_group_quads* or derivative_group_linear* layout
      // qualifier". Packs written for GL never declare it (GL does not ask
      // for one), so when the extension ends up enabled and the pack did not
      // pick a group itself, the emitter declares the quad group, which is
      // the 2x2 semantics fragment-style derivative code expects.
      if (this.extensions.contains(COMPUTE_DERIVATIVES) && !this.declaresDerivativeGroup()) {
         this.computeDerivativeLayout = true;
      }
   }

   private boolean declaresDerivativeGroup() {
      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.IDENTIFIER
            && token.directive() == null
            && (token.text().equals("derivative_group_quads")
               || token.text().equals("derivative_group_linear")
               || token.text().equals("derivative_group_quadsKHR")
               || token.text().equals("derivative_group_linearKHR"))) {
            return true;
         }
      }

      return false;
   }

   private void settleRedefinedMacros() {
      Map<String, List<Integer>> sites = new LinkedHashMap<>();
      Map<String, List<String>> bodies = new LinkedHashMap<>();
      int[] lines = this.tokens.lineNumbers();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.HASH && "define".equals(token.directive()) && this.unit.isLive(lines[index])) {
            int name = this.tokens.macroNameAfter(index);
            if (name >= 0) {
               String named = this.tokens.get(name).text();
               sites.computeIfAbsent(named, ignored -> new ArrayList<>()).add(index);
               bodies.computeIfAbsent(named, ignored -> new ArrayList<>()).add(this.macroBody(name));
            }
         }
      }

      sites.forEach((namedx, at) -> {
         List<String> written = bodies.get(namedx);
         if (at.size() >= 2 && !written.stream().allMatch(written.get(0)::equals) && !this.usedBetween(namedx, at.get(0), at.get(at.size() - 1))) {
            for (int which = 0; which < at.size() - 1; which++) {
               this.tokens.blankDirective(at.get(which));
            }
         }
      });
   }

   private void undefineRedefinedMacros() {
      int[] lines = this.tokens.lineNumbers();
      Map<String, String> inForce = new HashMap<>();
      Map<Integer, String> redefinitions = new LinkedHashMap<>();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.HASH && this.unit.isLive(lines[index])) {
            boolean define = "define".equals(token.directive());
            if (define || "undef".equals(token.directive())) {
               int name = this.tokens.macroNameAfter(index);
               if (name >= 0) {
                  String named = this.tokens.get(name).text();
                  if (!define) {
                     inForce.remove(named);
                  } else {
                     String body = this.macroBody(name);
                     String previous = inForce.put(named, body);
                     if (previous != null && !previous.equals(body) && token.text().equals("#")) {
                        redefinitions.put(index, named);
                     }
                  }
               }
            }
         }
      }

      redefinitions.forEach((indexx, namedx) -> this.tokens.replace(indexx, "#undef " + namedx + "\n" + this.tokens.get(indexx).text()));
   }

   private boolean usedBetween(String named, int first, int last) {
      int[] lines = this.tokens.lineNumbers();

      for (int index = first + 1; index < last; index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.IDENTIFIER && !token.macroName() && named.equals(token.text()) && this.unit.isLive(lines[index])) {
            return true;
         }
      }

      return false;
   }

   private void dropRedeclaredVertexBlock() {
      if (this.stage == ProgramStage.VERTEX) {
         int[] lines = this.tokens.lineNumbers();

         for (int index = 0; index < this.tokens.size(); index++) {
            GlslLexer.Token token = this.tokens.get(index);
            if (token.directive() == null && token.identifier("gl_PerVertex") && this.unit.isLive(lines[index])) {
               int keyword = this.tokens.significantBefore(index);
               if (keyword >= 0 && this.tokens.get(keyword).identifier("out")) {
                  int brace = this.tokens.significantAfter(index);
                  if (brace >= 0 && this.tokens.get(brace).operator("{")) {
                     int close = this.tokens.matchingBracket(brace);
                     int end = close < 0 ? -1 : this.tokens.significantAfter(close);

                     while (end >= 0 && !this.tokens.get(end).operator(";")) {
                        end = this.tokens.significantAfter(end);
                     }

                     if (end >= 0) {
                        this.tokens.blankRange(keyword, end);
                     }
                  }
               }
            }
         }
      }
   }

   private void flattenInterfaceBlocks() {
      int[] lines = this.tokens.lineNumbers();
      List<TokenStream.Insertion> insertions = new ArrayList<>();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.directive() == null && (token.identifier("in") || token.identifier("out")) && this.unit.isLive(lines[index])) {
            int name = this.blockNameAfter(index);
            if (name >= 0 && !this.tokens.get(name).text().startsWith("gl_")) {
               int brace = this.tokens.significantAfter(name);
               if (brace >= 0 && this.tokens.get(brace).operator("{")) {
                  int close = this.tokens.matchingBracket(brace);
                  int after = close < 0 ? -1 : this.tokens.significantAfter(close);
                  if (after >= 0) {
                     String instance = null;
                     int end = after;
                     List<GlslLexer.Token> corners = List.of();
                     if (this.tokens.get(after).kind() == GlslLexer.Kind.IDENTIFIER) {
                        instance = this.tokens.get(after).text();
                        end = this.tokens.significantAfter(after);
                        if (end >= 0 && this.tokens.get(end).operator("[") && token.identifier("in") && this.stage == ProgramStage.GEOMETRY) {
                           int closing = this.tokens.matchingBracket(end);
                           if (closing < 0) {
                              index = close;
                              continue;
                           }

                           List<GlslLexer.Token> suffix = new ArrayList<>();

                           for (int at = end; at <= closing; at++) {
                              GlslLexer.Token piece = this.tokens.get(at);
                              if (!piece.trivia() && piece.kind() != GlslLexer.Kind.NEWLINE) {
                                 suffix.add(piece);
                              }
                           }

                           corners = List.copyOf(suffix);
                           end = this.tokens.significantAfter(closing);
                        }
                     }

                     if (end >= 0 && this.tokens.get(end).operator(";")) {
                        int start = index;
                        List<String> carried = new ArrayList<>();
                        boolean patch = false;

                        for (int before = this.tokens.significantBefore(index); before >= 0; before = this.tokens.significantBefore(before)) {
                           GlslLexer.Token qualifier = this.tokens.get(before);
                           if (qualifier.identifier("patch")) {
                              patch = true;
                           } else if (qualifier.kind() != GlslLexer.Kind.IDENTIFIER
                              || !INTERPOLATION_QUALIFIERS.contains(qualifier.text()) && !OTHER_QUALIFIERS.contains(qualifier.text())) {
                              if (!qualifier.operator(")")) {
                                 break;
                              }

                              int layout = this.layoutBefore(before);
                              if (layout < 0) {
                                 break;
                              }

                              before = layout;
                           } else {
                              carried.add(0, qualifier.text());
                           }

                           start = before;
                        }

                        if (patch) {
                           index = close;
                        } else {
                           List<GlslTranslator.BlockMember> members = new ArrayList<>();
                           List<Integer> declaration = new ArrayList<>();
                           boolean readable = true;

                           for (int atx = brace + 1; atx < close && readable; atx++) {
                              GlslLexer.Token piece = this.tokens.get(atx);
                              if (piece.directive() == null && !piece.trivia() && piece.kind() != GlslLexer.Kind.NEWLINE && !piece.text().isEmpty()) {
                                 if (!piece.operator(";")) {
                                    declaration.add(atx);
                                 } else {
                                    GlslTranslator.BlockMember member = this.readBlockMember(declaration);
                                    readable = member != null;
                                    members.add(member);
                                    declaration.clear();
                                 }
                              }
                           }

                           if (!corners.isEmpty() && members.stream().flatMap(memberx -> memberx.names().stream()).anyMatch(atxx -> {
                              int next = this.tokens.significantAfter(atxx);
                              return next >= 0 && this.tokens.get(next).operator("[");
                           })) {
                              readable = false;
                           }

                           if (readable && declaration.isEmpty()) {
                              String storage = token.text();
                              String prefix = instance == null ? "" : "of_" + this.tokens.get(name).text() + "_";
                              List<String> names = new ArrayList<>();

                              for (GlslTranslator.BlockMember member : members) {
                                 this.flattenMember(member, storage, carried, prefix, corners, names, insertions);
                              }

                              this.blankCode(start, brace);
                              this.blankCode(close, end);
                              if (instance != null && corners.isEmpty()) {
                                 this.rewriteBlockReads(instance, prefix, names);
                              } else if (instance != null) {
                                 this.rewriteCornerReads(instance, prefix, names);
                              }

                              index = close;
                           } else {
                              index = close;
                           }
                        }
                     } else {
                        index = close;
                     }
                  }
               }
            }
         }
      }

      this.tokens.insertTokens(insertions);
   }

   private int blockNameAfter(int storage) {
      for (int scan = storage + 1; scan < this.tokens.size(); scan++) {
         GlslLexer.Token token = this.tokens.get(scan);
         if (!token.trivia() && token.kind() != GlslLexer.Kind.NEWLINE && token.directive() == null && !token.identifier("in") && !token.identifier("out")) {
            return token.kind() == GlslLexer.Kind.IDENTIFIER ? scan : -1;
         }
      }

      return -1;
   }

   private int layoutBefore(int closing) {
      int depth = 0;

      for (int scan = closing; scan >= 0; scan--) {
         GlslLexer.Token token = this.tokens.get(scan);
         if (token.kind() == GlslLexer.Kind.OPERATOR && token.directive() == null) {
            if (token.operator(")")) {
               depth++;
            } else if (token.operator("(")) {
               if (--depth == 0) {
                  int keyword = this.tokens.significantBefore(scan);
                  return keyword >= 0 && this.tokens.get(keyword).identifier("layout") ? keyword : -1;
               }
            }
         }
      }

      return -1;
   }

   private GlslTranslator.BlockMember readBlockMember(List<Integer> declaration) {
      int part = 0;
      int layoutAt = -1;
      Set<String> qualifiers = new HashSet<>();

      while (part < declaration.size()) {
         int at = declaration.get(part);
         GlslLexer.Token piece = this.tokens.get(at);
         if (piece.identifier("layout")) {
            int closing = this.tokens.matchingBracket(this.tokens.callOpener(at));
            if (closing < 0 || layoutAt >= 0) {
               return null;
            }

            layoutAt = at;

            while (part < declaration.size() && declaration.get(part) <= closing) {
               part++;
            }
         } else {
            if (piece.kind() == GlslLexer.Kind.IDENTIFIER && (INTERPOLATION_QUALIFIERS.contains(piece.text()) || OTHER_QUALIFIERS.contains(piece.text()))) {
               qualifiers.add(piece.text());
               part++;
               continue;
            }
            break;
         }
      }

      if (part < declaration.size() && this.tokens.get(declaration.get(part)).kind() == GlslLexer.Kind.IDENTIFIER) {
         int typeAt = declaration.get(part++);
         List<Integer> names = new ArrayList<>();

         boolean expectName;
         for (expectName = true; part < declaration.size(); part++) {
            int at = declaration.get(part);
            GlslLexer.Token piece = this.tokens.get(at);
            if (expectName) {
               if (piece.kind() != GlslLexer.Kind.IDENTIFIER) {
                  return null;
               }

               names.add(at);
               expectName = false;
            } else if (piece.operator("[")) {
               int closing = this.tokens.matchingBracket(at);
               if (closing < 0) {
                  return null;
               }

               while (part + 1 < declaration.size() && declaration.get(part + 1) <= closing) {
                  part++;
               }
            } else {
               if (!piece.operator(",")) {
                  return null;
               }

               expectName = true;
            }
         }

         return !names.isEmpty() && !expectName ? new GlslTranslator.BlockMember(typeAt, names, layoutAt, qualifiers) : null;
      } else {
         return null;
      }
   }

   private void flattenMember(
      GlslTranslator.BlockMember member,
      String storage,
      List<String> carried,
      String prefix,
      List<GlslLexer.Token> corners,
      List<String> names,
      List<TokenStream.Insertion> insertions
   ) {
      if (member.layoutAt() >= 0) {
         this.dropLocationLayout(member.layoutAt());
      }

      for (int nameAt : member.names()) {
         String name = this.tokens.get(nameAt).text();
         names.add(name);
         this.tokens.replace(nameAt, prefix + name);

         for (GlslLexer.Token piece : corners) {
            insertions.add(new TokenStream.Insertion(nameAt + 1, piece));
         }
      }

      boolean interpolated = member.qualifiers().stream().anyMatch(INTERPOLATION_QUALIFIERS::contains);

      for (String qualifier : carried) {
         boolean interpolation = INTERPOLATION_QUALIFIERS.contains(qualifier);
         if (interpolation ? !interpolated : !member.qualifiers().contains(qualifier)) {
            insertions.add(new TokenStream.Insertion(member.typeAt(), new GlslLexer.Token(GlslLexer.Kind.IDENTIFIER, qualifier, null)));
            insertions.add(new TokenStream.Insertion(member.typeAt(), new GlslLexer.Token(GlslLexer.Kind.SPACE, " ", null)));
         }
      }

      insertions.add(new TokenStream.Insertion(member.typeAt(), new GlslLexer.Token(GlslLexer.Kind.IDENTIFIER, storage, null)));
      insertions.add(new TokenStream.Insertion(member.typeAt(), new GlslLexer.Token(GlslLexer.Kind.SPACE, " ", null)));
   }

   private void blankCode(int start, int end) {
      for (int at = start; at <= end; at++) {
         if (this.tokens.get(at).directive() == null) {
            this.tokens.blankRange(at, at);
         }
      }
   }

   private void rewriteCornerReads(String instance, String prefix, List<String> members) {
      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (!token.macroName() && token.identifier(instance) && !this.fieldAccess(index)) {
            int open = this.tokens.significantAfter(index);
            if (open >= 0 && this.tokens.get(open).operator("[")) {
               int closing = this.tokens.matchingBracket(open);
               int dot = closing < 0 ? -1 : this.tokens.significantAfter(closing);
               if (dot >= 0 && this.tokens.get(dot).operator(".")) {
                  int member = this.tokens.significantAfter(dot);
                  if (member >= 0 && this.tokens.get(member).kind() == GlslLexer.Kind.IDENTIFIER && members.contains(this.tokens.get(member).text())) {
                     this.tokens.replace(index, prefix + this.tokens.get(member).text());
                     this.tokens.blank(dot);
                     this.tokens.blank(member);
                  }
               }
            }
         }
      }
   }

   private void rewriteBlockReads(String instance, String prefix, List<String> members) {
      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (!token.macroName() && token.identifier(instance) && !this.fieldAccess(index)) {
            int dot = this.tokens.significantAfter(index);
            if (dot >= 0 && this.tokens.get(dot).operator(".")) {
               int member = this.tokens.significantAfter(dot);
               if (member >= 0 && this.tokens.get(member).kind() == GlslLexer.Kind.IDENTIFIER && members.contains(this.tokens.get(member).text())) {
                  this.tokens.replace(index, prefix + this.tokens.get(member).text());
                  this.tokens.blank(dot);
                  this.tokens.blank(member);
               }
            }
         }
      }
   }

   private boolean fieldAccess(int index) {
      for (int scan = index - 1; scan >= 0; scan--) {
         GlslLexer.Token token = this.tokens.get(scan);
         if (token.kind() == GlslLexer.Kind.NEWLINE) {
            return false;
         }

         if (!token.trivia()) {
            return token.operator(".");
         }
      }

      return false;
   }

   private void dropLocationLayout(int layout) {
      this.dropLayoutOf(layout, Set.of("location", "component"));
   }

   private void hideAbsentExtensionMacros() {
      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.directive() != null && token.kind() == GlslLexer.Kind.IDENTIFIER && VendorExtensions.absent(token.text(), this.stage)) {
            this.tokens.replace(index, VendorExtensions.hidden(token.text()));
         }
      }
   }

   private void dropLayoutOf(int layout, Set<String> keys) {
      int open = this.tokens.callOpener(layout);
      int close = this.tokens.matchingBracket(open);
      if (open >= 0 && close >= 0) {
         boolean opensEntry = true;

         for (int part : this.tokens.significantRange(open + 1, close - 1)) {
            GlslLexer.Token token = this.tokens.get(part);
            if (opensEntry && (token.kind() != GlslLexer.Kind.IDENTIFIER || !keys.contains(token.text()))) {
               return;
            }

            opensEntry = token.operator(",");
         }

         this.tokens.blankRange(layout, close);
      }
   }

   private String macroBody(int name) {
      StringBuilder body = new StringBuilder();

      for (int index = name + 1; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.NEWLINE) {
            break;
         }

         if (!token.trivia()) {
            body.append(token.text());
         }
      }

      return body.toString();
   }

   private boolean declaresCoreProfile(int directive) {
      int version = 0;
      String profile = null;

      for (int index = directive + 1; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.NEWLINE) {
            break;
         }

         if (token.kind() == GlslLexer.Kind.NUMBER && version == 0 && token.text().chars().allMatch(Character::isDigit)) {
            version = Integer.parseInt(token.text());
         } else if (token.kind() == GlslLexer.Kind.IDENTIFIER && !token.text().equals("version")) {
            profile = token.text();
         }
      }

      return "core".equals(profile) || profile == null && version >= 150;
   }

   private String extensionNamed(int directive) {
      for (int index = directive + 1; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.NEWLINE) {
            return null;
         }

         if (token.kind() == GlslLexer.Kind.IDENTIFIER && !token.text().equals("extension")) {
            return token.text().equals("all") ? null : token.text();
         }
      }

      return null;
   }

   private boolean reservedQualifierAt(int index, String name) {
      // Of the reserved names, only "sample" is also a word of the language:
      // in front of in/out/inout it is the interpolation qualifier and must
      // stand. Everywhere else a pack is using it as a name of its own (a
      // variable in Eclipse's composite1 is called sample) and it renames
      // like the others.
      if (!name.equals("sample")) {
         return false;
      } else {
         int next = this.tokens.significantAfter(index);
         if (next < 0) {
            return false;
         } else {
            String following = this.tokens.get(next).text();
            return following.equals("in") || following.equals("out") || following.equals("inout");
         }
      }
   }

   private void rewriteIdentifiers() {
      List<TokenStream.Closing> closings = new ArrayList<>();
      int[] lines = this.tokens.lineNumbers();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.IDENTIFIER) {
            String directive = token.directive();
            if (directive == null || !LegacyGlsl.OPAQUE_DIRECTIVES.contains(directive) && !token.macroName()) {
               String name = token.text();
               if (!this.packMacros.contains(name)) {
                  if (this.shadowedBuiltins.contains(name)) {
                     this.tokens.replace(index, "of_" + name);
                  } else if ((!name.equals("gl_TextureMatrix") || !LegacyGlsl.bindsGameTransforms(this.program) || !this.rewriteGameTextureMatrix(index))
                     && (!name.equals("gl_TextureMatrix") || this.inputs != VertexInputs.DISTANT || !this.rewriteDistantTextureMatrix(index))
                     && (!LegacyGlsl.readsDrawModelView(this.program) || !this.rewriteGameModelView(index, name))) {
                     if (name.equals("gl_FrontColor") && this.stage == ProgramStage.VERTEX) {
                        this.tokens.replace(index, "of_FrontColor");
                     } else {
                        String fixed = LegacyGlsl.FIXED_FUNCTION.get(name);
                        if (fixed != null) {
                           this.tokens.replace(index, fixed);
                        } else if (name.equals("gl_VertexID") || name.equals("gl_InstanceID")) {
                           this.tokens.replace(index, name.equals("gl_VertexID") ? "gl_VertexIndex" : "gl_InstanceIndex");
                        } else if (!name.equals("ftransform") || !this.rewriteFtransform(index)) {
                           if (name.equals("EmitVertex") && this.stage == ProgramStage.GEOMETRY && this.tokens.callOpener(index) >= 0) {
                              this.tokens.replace(index, "of_EmitVertex");
                              this.takeDepthConv();
                              this.depthEpilogue = true;
                           } else {
                              String shadow = LegacyGlsl.SHADOW_FUNCTIONS.get(name);
                              if (shadow != null && this.tokens.callOpener(index) >= 0) {
                                 int close = this.tokens.matchingBracket(this.tokens.callOpener(index));
                                 if (close < 0) {
                                    this.unwrappedShadowCalls++;
                                 }

                                 if (close >= 0) {
                                    int first = this.tokens.significantAfter(this.tokens.callOpener(index));
                                    String argument = first >= 0 && this.tokens.get(first).kind() == GlslLexer.Kind.IDENTIFIER
                                       ? this.tokens.get(first).text()
                                       : null;
                                    boolean hardware = argument != null && this.hardwareComparisonAt(argument, lines[index]);
                                    boolean compared = argument != null && !hardware && this.comparisonAt(argument, lines[index]);
                                    if (compared && shadow.equals("textureProj")) {
                                       this.unwrappedShadowCalls++;
                                       compared = false;
                                    }

                                    if (compared) {
                                       this.softRewrites++;
                                    }

                                    closings.add(new TokenStream.Closing(index, "vec4(", directive));
                                    this.tokens.replace(index, compared ? "ofShadowCompare" : shadow);
                                    closings.add(new TokenStream.Closing(close + 1, ")", null));
                                    this.shadowCalls++;
                                    continue;
                                 }
                              }

                              String modern = LegacyGlsl.DEPRECATED_FUNCTIONS.get(name);
                              if (modern != null && this.tokens.callOpener(index) >= 0) {
                                 this.tokens.replace(index, modern);
                              } else {
                                 if ((name.equals("sin") || name.equals("cos")) && this.tokens.callOpener(index) >= 0 && !this.declaredNames.contains(name)) {
                                    this.trigSites++;
                                    if (reduceTrig) {
                                       this.tokens.replace(index, name.equals("sin") ? "ofReducedSin" : "ofReducedCos");
                                       this.trigCalls++;
                                       continue;
                                    }
                                 }

                                 String packed = PackBuiltins.helper(name);
                                 if (packed != null && VendorExtensions.moltenVk() && this.tokens.callOpener(index) >= 0 && !this.declaredNames.contains(name)) {
                                    this.tokens.replace(index, packed);
                                    this.packBuiltinCalls.add(name);
                                 } else {
                                    String named = LegacyGlsl.RESERVED_NAMES.get(name);
                                    if (named != null
                                       && "define".equals(directive)
                                       && !this.macroParameterTokens.contains(index)
                                       && this.tokens.callOpener(index) < 0
                                       && !this.reservedQualifierAt(index, name)) {
                                       this.tokens.replace(index, named);
                                    } else if (directive == null) {
                                       if (name.equals("varying")) {
                                          this.tokens.replace(index, this.stage == ProgramStage.VERTEX ? "out" : "in");
                                       } else if (name.equals("attribute")) {
                                          this.tokens.replace(index, "in");
                                       } else {
                                          String reserved = LegacyGlsl.RESERVED_NAMES.get(name);
                                          if (reserved != null && this.tokens.callOpener(index) < 0 && !this.reservedQualifierAt(index, name)) {
                                             this.tokens.replace(index, reserved);
                                          }
                                       }
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      this.tokens.insertClosings(closings);
   }

   private void rewriteGoldbergHash() {
      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.identifier("fract") && token.directive() == null) {
            int fractOpen = this.tokens.callOpener(index);
            int sine = fractOpen < 0 ? -1 : this.tokens.significantAfter(fractOpen);
            if (sine >= 0 && this.goldbergSine(this.tokens.get(sine))) {
               int sineOpen = this.tokens.callOpener(sine);
               int dot = sineOpen < 0 ? -1 : this.tokens.significantAfter(sineOpen);
               if (dot >= 0 && this.tokens.get(dot).identifier("dot")) {
                  int dotOpen = this.tokens.callOpener(dot);
                  int dotClose = this.tokens.matchingBracket(dotOpen);
                  int comma = this.firstCallComma(dotOpen);
                  int argStart = dotOpen < 0 ? -1 : this.tokens.significantAfter(dotOpen);
                  int argEnd = comma < 0 ? -1 : this.tokens.significantBefore(comma);
                  int sineClose = this.tokens.matchingBracket(sineOpen);
                  int times = sineClose < 0 ? -1 : this.tokens.significantAfter(sineClose);
                  int scale = times < 0 ? -1 : this.tokens.significantAfter(times);
                  int fractClose = this.tokens.matchingBracket(fractOpen);
                  if (argStart >= 0
                     && argEnd >= argStart
                     && times >= 0
                     && scale >= 0
                     && fractClose >= 0
                     && this.tokens.get(times).operator("*")
                     && goldbergScale(this.tokens.get(scale))
                     && this.literalVector(comma + 1, dotClose - 1)) {
                     int afterScale = this.tokens.significantAfter(scale);
                     if (afterScale == fractClose) {
                        boolean reduced = this.tokens.get(sine).identifier("ofReducedSin");
                        String argument = this.tokenText(argStart, argEnd);
                        this.tokens.blankRange(index, fractClose);
                        this.tokens.inject(index, "ofHash(" + argument + ")");
                        if (this.trigSites > 0) {
                           this.trigSites--;
                        }

                        if (reduced && this.trigCalls > 0) {
                           this.trigCalls--;
                        }

                        this.hashCalls++;
                     }
                  }
               }
            }
         }
      }
   }

   private boolean goldbergSine(GlslLexer.Token token) {
      return token.identifier("ofReducedSin") || token.identifier("sin") && !this.declaredNames.contains("sin") && !this.packMacros.contains("sin");
   }

   private boolean literalVector(int start, int end) {
      boolean number = false;

      for (int at = start; at <= end; at++) {
         GlslLexer.Token token = this.tokens.get(at);
         if (!token.trivia() && token.kind() != GlslLexer.Kind.NEWLINE) {
            if (token.kind() == GlslLexer.Kind.NUMBER) {
               number = true;
            } else if (token.kind() == GlslLexer.Kind.IDENTIFIER) {
               if (!token.identifier("vec2") && !token.identifier("vec3") && !token.identifier("vec4")) {
                  return false;
               }
            } else if (!token.operator("(") && !token.operator(")") && !token.operator(",") && !token.operator("-") && !token.operator("+")) {
               return false;
            }
         }
      }

      return number;
   }

   private static boolean goldbergScale(GlslLexer.Token token) {
      if (token.kind() != GlslLexer.Kind.NUMBER) {
         return false;
      } else {
         String text = token.text();
         if (text.endsWith("f") || text.endsWith("F")) {
            text = text.substring(0, text.length() - 1);
         }

         try {
            return Math.abs(Double.parseDouble(text) - 43758.5453) < 2.0;
         } catch (NumberFormatException var3) {
            return false;
         }
      }
   }

   private int firstCallComma(int open) {
      int close = this.tokens.matchingBracket(open);
      if (open >= 0 && close >= 0) {
         int depth = 0;

         for (int scan = open; scan < close; scan++) {
            GlslLexer.Token inner = this.tokens.get(scan);
            if (inner.kind() == GlslLexer.Kind.OPERATOR) {
               if (inner.operator("(") || inner.operator("[") || inner.operator("{")) {
                  depth++;
               } else if (!inner.operator(")") && !inner.operator("]") && !inner.operator("}")) {
                  if (inner.operator(",") && depth == 1) {
                     return scan;
                  }
               } else {
                  depth--;
               }
            }
         }

         return -1;
      } else {
         return -1;
      }
   }

   private String tokenText(int start, int end) {
      StringBuilder text = new StringBuilder();

      for (int at = start; at <= end; at++) {
         text.append(this.tokens.get(at).text());
      }

      return text.toString();
   }

   private boolean rewriteGameTextureMatrix(int index) {
      int open = this.tokens.significantAfter(index);
      if (open >= 0 && this.tokens.get(open).operator("[")) {
         int unit = this.tokens.significantAfter(open);
         int close = this.tokens.matchingBracket(open);
         if (unit >= 0 && close >= 0 && this.tokens.significantAfter(unit) == close && this.tokens.get(unit).text().equals("0")) {
            this.tokens.inject(index, "of_GameTextureMatrix");
            this.tokens.blank(open);
            this.tokens.blank(unit);
            this.tokens.blank(close);
            this.injectedNames.add("of_GameTextureMatrix");
            this.gameTextureMatrix++;
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private boolean rewriteDistantTextureMatrix(int index) {
      int open = this.tokens.significantAfter(index);
      if (open >= 0 && this.tokens.get(open).operator("[")) {
         int unit = this.tokens.significantAfter(open);
         int close = this.tokens.matchingBracket(open);
         if (unit >= 0
            && close >= 0
            && this.tokens.significantAfter(unit) == close
            && (this.tokens.get(unit).text().equals("0") || this.tokens.get(unit).text().equals("1") || this.tokens.get(unit).text().equals("2"))) {
            this.tokens.inject(index, "mat4(1.0)");
            this.tokens.blank(open);
            this.tokens.blank(unit);
            this.tokens.blank(close);
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private boolean rewriteGameModelView(int index, String name) {
      if (name.equals("gl_ModelViewMatrix")) {
         this.tokens.inject(index, "(of_CameraBob * of_GameModelView)");
      } else if (name.equals("modelViewMatrix")) {
         if (this.declaring(index)) {
            return false;
         }

         this.tokens.inject(index, "(of_CameraBob * of_GameModelView)");
      } else {
         if (!name.equals("gl_ModelViewProjectionMatrix")) {
            return false;
         }

         this.tokens.inject(index, "(of_ProjectionMatrix * (of_CameraBob * of_GameModelView))");
         this.injectedNames.add("of_ProjectionMatrix");
      }

      this.injectedNames.add("of_CameraBob");
      this.injectedNames.add("of_GameModelView");
      this.gameModelView++;
      return true;
   }

   private boolean declaring(int index) {
      int before = this.tokens.significantBefore(index);
      return before >= 0 && LegacyGlsl.TYPE_NAMES.contains(this.tokens.get(before).text());
   }

   private boolean rewriteFtransform(int index) {
      int open = this.tokens.callOpener(index);
      int close = this.tokens.matchingBracket(open);
      if (close >= 0 && this.tokens.significantAfter(open) == close) {
         if (LegacyGlsl.readsDrawModelView(this.program)) {
            this.tokens.inject(index, "(of_ProjectionMatrix * (of_CameraBob * of_GameModelView) * of_Vertex)");
            this.injectedNames.add("of_ProjectionMatrix");
            this.injectedNames.add("of_CameraBob");
            this.injectedNames.add("of_GameModelView");
            this.gameModelView++;
         } else {
            this.tokens.inject(index, "(of_ModelViewProjectionMatrix * of_Vertex)");
            this.injectedNames.add("of_ModelViewProjectionMatrix");
         }

         this.injectedNames.add("of_Vertex");
         this.tokens.blank(open);
         this.tokens.blank(close);
         return true;
      } else {
         return false;
      }
   }

   private void convertDepth() {
      List<TokenStream.Closing> closings = new ArrayList<>();
      int[] lines = this.tokens.lineNumbers();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.IDENTIFIER) {
            if (this.stage == ProgramStage.FRAGMENT && token.identifier("gl_FragDepth")) {
               this.namesFragDepth = true;
            }

            String directive = token.directive();
            if ((directive == null || !LegacyGlsl.OPAQUE_DIRECTIVES.contains(directive) && !token.macroName()) && !this.packMacros.contains(token.text())) {
               if (LegacyGlsl.DEPTH_LOOKUPS.contains(token.text())) {
                  if (!this.rewriteShadowCompare(index, lines[index])) {
                     this.countDepthLookup(index, lines[index]);
                  }
               } else if (this.stage == ProgramStage.FRAGMENT) {
                  if (token.identifier("gl_FragCoord")) {
                     this.convertFragCoord(index);
                  } else if (token.identifier("gl_FragDepth")) {
                     this.convertFragDepth(index, closings);
                  }
               }
            }
         }
      }

      this.tokens.insertClosings(closings);
   }

   private boolean rewriteShadowCompare(int index, int line) {
      if (this.comparisonSamplers.isEmpty() && this.hardwareComparisonSamplers.isEmpty()) {
         return false;
      } else {
         int open = this.tokens.callOpener(index);
         int first = open < 0 ? -1 : this.tokens.significantAfter(open);
         if (first >= 0 && this.tokens.get(first).kind() == GlslLexer.Kind.IDENTIFIER) {
            String argument = this.tokens.get(first).text();
            if (this.hardwareComparisonAt(argument, line)) {
               return true;
            } else if (!this.comparisonAt(argument, line)) {
               return false;
            } else {
               String name = this.tokens.get(index).text();
               if (!COMPARABLE_LOOKUPS.contains(name)) {
                  this.unwrappedShadowCalls++;
                  return true;
               } else {
                  this.tokens.replace(index, "ofShadowCompare");
                  this.softRewrites++;
                  return true;
               }
            }
         } else {
            return false;
         }
      }
   }

   private void countDepthLookup(int index, int line) {
      int open = this.tokens.callOpener(index);
      int first = open < 0 ? -1 : this.tokens.significantAfter(open);
      if (first >= 0 && this.tokens.get(first).kind() == GlslLexer.Kind.IDENTIFIER) {
         String name = this.tokens.get(first).text();
         if (SamplerPlan.classify(name) == SamplerPlan.Kind.DEPTH) {
            this.depthLookups++;
         } else if (scoped(this.samplerParameters, name, line)) {
            this.parameterLookups++;
         }
      }
   }

   private void pinLookupLevels() {
      if (this.stage == ProgramStage.FRAGMENT && !this.program.isEmpty()) {
         boolean fullScreen = this.fullScreenPass();
         Set<String> chained = this.chainedSamplers();
         Set<String> pinned = new HashSet<>();

         for (Entry<String, String> sampler : this.samplers.entrySet()) {
            String name = sampler.getKey();
            if (!chained.contains(name) && levelled(sampler.getValue()) && (fullScreen || servedOutOfATarget(name))) {
               pinned.add(name);
            }
         }

         Set<GlslTranslator.Scoped> proven = this.provenParameters(pinned, fullScreen && chained.isEmpty());
         int[] lines = this.tokens.lineNumbers();
         List<TokenStream.Closing> levels = new ArrayList<>();

         for (int index = 0; index < this.tokens.size(); index++) {
            GlslLexer.Token token = this.tokens.get(index);
            if (token.kind() == GlslLexer.Kind.IDENTIFIER
               && token.directive() == null
               && !token.macroName()
               && LegacyGlsl.LEVELLED_LOOKUPS.contains(token.text())
               && !this.packMacros.contains(token.text())) {
               int open = this.tokens.callOpener(index);
               int close = this.tokens.matchingBracket(open);
               int first = this.tokens.significantAfter(open);
               if (close >= 0 && first >= 0 && this.tokens.get(first).kind() == GlslLexer.Kind.IDENTIFIER) {
                  String name = this.tokens.get(first).text();
                  int line = lines[index];
                  if (!this.packMacros.contains(name) && !this.comparisonAt(name, line)) {
                     if (scoped(this.samplerParameters, name, line)) {
                        if (!scoped(proven, name, line)) {
                           this.unpinnedParameterLookups++;
                           continue;
                        }
                     } else if (!pinned.contains(name) || writesItsOwnLevel(token.text()) && this.keepsWrittenLevel(name)) {
                        continue;
                     }

                     if (this.pinLookup(index, open, close, levels)) {
                        this.pinnedLookups++;
                     }
                  }
               }
            }
         }

         this.tokens.insertClosings(levels);
      }
   }

   private Set<GlslTranslator.Scoped> provenParameters(Set<String> pinned, boolean all) {
      Set<GlslTranslator.Scoped> proven = new LinkedHashSet<>();
      if (all) {
         for (GlslTranslator.Scoped parameter : this.samplerParameters) {
            if (!this.unlevelledParameters.contains(parameter)) {
               proven.add(parameter);
            }
         }

         return proven;
      } else {
         List<GlslTranslator.SamplerParameter> waiting = new ArrayList<>();
         Set<String> functions = new HashSet<>();

         for (GlslTranslator.SamplerParameter parameterx : this.typedParameters) {
            if (!this.unlevelledParameters.contains(parameterx.scope())) {
               waiting.add(parameterx);
               functions.add(parameterx.function());
            }
         }

         Map<String, List<Integer>> sites = this.sitesOf(functions);
         int[] lines = this.tokens.lineNumbers();
         boolean grew = true;

         while (grew) {
            grew = false;
            Iterator<GlslTranslator.SamplerParameter> pending = waiting.iterator();

            while (pending.hasNext()) {
               GlslTranslator.SamplerParameter parameterxx = pending.next();
               if (proven.contains(parameterxx.scope())) {
                  pending.remove();
               } else if (this.callsHandOver(parameterxx, pinned, proven, lines, sites.getOrDefault(parameterxx.function(), List.of()))) {
                  proven.add(parameterxx.scope());
                  pending.remove();
                  grew = true;
               }
            }
         }

         return proven;
      }
   }

   private Map<String, List<Integer>> sitesOf(Set<String> names) {
      Map<String, List<Integer>> found = new HashMap<>();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.IDENTIFIER && names.contains(token.text())) {
            found.computeIfAbsent(token.text(), var0 -> new ArrayList<>()).add(index);
         }
      }

      return found;
   }

   private boolean callsHandOver(
      GlslTranslator.SamplerParameter parameter, Set<String> pinned, Set<GlslTranslator.Scoped> proven, int[] lines, List<Integer> sites
   ) {
      boolean called = false;

      for (int index : sites) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.directive() != null) {
            return false;
         }

         int open = this.tokens.callOpener(index);
         int before = this.tokens.significantBefore(index);
         if (open >= 0 && (before < 0 || this.tokens.get(before).kind() != GlslLexer.Kind.IDENTIFIER || !returnsAType(this.tokens.get(before).text()))) {
            int close = this.tokens.matchingBracket(open);
            if (close < 0) {
               return false;
            }

            List<Integer> commas = this.topLevelCommas(open, close);
            if (commas.size() < parameter.position()) {
               return false;
            }

            int start = parameter.position() == 0 ? open : commas.get(parameter.position() - 1);
            int end = commas.size() > parameter.position() ? commas.get(parameter.position()) : close;
            int argument = this.tokens.significantAfter(start);
            if (argument < 0 || this.tokens.significantAfter(argument) != end || this.tokens.get(argument).kind() != GlslLexer.Kind.IDENTIFIER) {
               return false;
            }

            String name = this.tokens.get(argument).text();
            int line = lines[argument];
            boolean handed = scoped(this.samplerParameters, name, line) ? scoped(proven, name, line) : pinned.contains(name);
            if (!handed) {
               return false;
            }

            called = true;
         }
      }

      return called;
   }

   private static boolean returnsAType(String word) {
      return LegacyGlsl.TYPE_NAMES.contains(word);
   }

   private Set<String> chainedSamplers() {
      Set<Integer> targets = new HashSet<>(packColorChains);

      for (ConstDirectives.Directive directive : ConstDirectives.read(this.unit)) {
         boolean on = directive.value().equals("true");
         if (directive.type().equals("bool") && (on || directive.value().equals("false"))) {
            Optional<TargetName.Suffixed> split = TargetName.split(directive.name());
            if (split.isPresent() && split.get().suffix().equals("MipmapEnabled")) {
               if (on) {
                  targets.add(split.get().index());
               } else {
                  targets.remove(split.get().index());
               }
            }
         }
      }

      Set<String> chained = new HashSet<>();

      for (String name : this.samplers.keySet()) {
         OptionalInt index = TargetName.index(name);
         if (index.isPresent() && targets.contains(index.getAsInt())) {
            chained.add(name);
         } else if (SamplerPlan.isShadowColour(name)) {
            int shadowIndex = SamplerPlan.shadowColour(name);
            if (packShadowColorChains.contains(shadowIndex)) {
               chained.add(name);
            }
         }
      }

      return chained;
   }

   private static boolean writesItsOwnLevel(String lookup) {
      return lookup.equals("textureLod") || lookup.equals("textureLodOffset");
   }

   private boolean keepsWrittenLevel(String name) {
      if (SamplerPlan.classify(name) == SamplerPlan.Kind.SHADOW_DEPTH) {
         if (!name.equals("shadow")) {
            return SamplerPlan.withoutTranslucents(name, false) ? shadowChainOne : shadowChainZero;
         } else {
            return shadowChainZero && shadowChainOne;
         }
      } else if (SamplerPlan.classify(name) == SamplerPlan.Kind.SHADOW_COLOUR) {
         return packShadowColorChains.contains(SamplerPlan.shadowColour(name));
      } else if (SamplerPlan.classify(name) != SamplerPlan.Kind.COLORTEX) {
         return false;
      } else {
         OptionalInt index = TargetName.index(name);
         return index.isPresent() && packColorChains.contains(index.getAsInt());
      }
   }

   private static boolean servedOutOfATarget(String name) {
      return switch (SamplerPlan.classify(name)) {
         case COLORTEX, DEPTH, NOISE, DISTANT_DEPTH, SHADOW_DEPTH, SHADOW_COLOUR -> true;
         default -> false;
      };
   }

   private static boolean levelled(String declaration) {
      for (String word : declaration.split(" ", -1)) {
         String shape = SamplerTypes.shapeOf(word);
         if (shape != null) {
            return !shape.contains("Rect")
               && !shape.contains("Buffer")
               && !shape.contains("MS")
               && (!shape.endsWith("Shadow") || LEVELLED_SHADOW_SHAPES.contains(shape));
         }
      }

      return false;
   }

   private boolean pinLookup(int index, int open, int close, List<TokenStream.Closing> levels) {
      List<Integer> commas = this.topLevelCommas(open, close);
      String directive = this.tokens.get(index).directive();
      String var7 = this.tokens.get(index).text();
      switch (var7) {
         case "texture":
         case "textureGrad":
            if (commas.isEmpty()) {
               return false;
            }

            this.tokens.replace(index, "textureLod");
            this.dropArgumentsFrom(commas, 2, close);
            levels.add(new TokenStream.Closing(close, ", 0.0", directive));
            break;
         case "textureOffset":
            if (commas.size() < 2) {
               return false;
            }

            this.tokens.replace(index, "textureLodOffset");
            this.dropArgumentsFrom(commas, 3, close);
            levels.add(new TokenStream.Closing(commas.get(1), ", 0.0", directive));
            break;
         case "textureGradOffset":
            if (commas.size() != 4) {
               return false;
            }

            this.tokens.replace(index, "textureLodOffset");
            this.setArgument(commas, 2, close, "0.0");
            this.dropArgument(commas, 3, close);
            break;
         default:
            if (commas.size() < 2) {
               return false;
            }

            this.setArgument(commas, 2, close, "0.0");
      }

      return true;
   }

   private List<Integer> topLevelCommas(int open, int close) {
      List<Integer> commas = new ArrayList<>();
      int depth = 0;

      for (int scan = open + 1; scan < close; scan++) {
         GlslLexer.Token token = this.tokens.get(scan);
         if (token.kind() == GlslLexer.Kind.OPERATOR) {
            if (token.operator("(") || token.operator("[") || token.operator("{")) {
               depth++;
            } else if (token.operator(")") || token.operator("]") || token.operator("}")) {
               depth--;
            } else if (depth == 0 && token.operator(",")) {
               commas.add(scan);
            }
         }
      }

      return commas;
   }

   private void dropArgumentsFrom(List<Integer> commas, int at, int close) {
      if (commas.size() >= at) {
         this.tokens.blankRange(commas.get(at - 1), close - 1);
      }
   }

   private void dropArgument(List<Integer> commas, int at, int close) {
      int end = commas.size() > at ? commas.get(at) - 1 : close - 1;
      this.tokens.blankRange(commas.get(at - 1), end);
   }

   private void setArgument(List<Integer> commas, int at, int close, String text) {
      int first = this.tokens.significantAfter(commas.get(at - 1));
      int end = commas.size() > at ? commas.get(at) - 1 : close - 1;
      this.tokens.blankRange(commas.get(at - 1) + 1, end);
      this.tokens.inject(first, text);
   }

   private void convertFragCoord(int index) {
      int dot = this.tokens.significantAfter(index);
      int swizzle = dot >= 0 && this.tokens.get(dot).operator(".") ? this.tokens.significantAfter(dot) : -1;
      if (swizzle >= 0 && this.tokens.get(swizzle).kind() == GlslLexer.Kind.IDENTIFIER) {
         String field = this.tokens.get(swizzle).text();
         if (field.equals("z")) {
            this.tokens.inject(index, "(of_DepthConv.z * gl_FragCoord.z + of_DepthConv.w)");
            this.fragCoordZ++;
         } else {
            if (!field.equals("xyz")) {
               if (namesDepth(field)) {
                  this.fragCoordUnhandled++;
               }

               return;
            }

            this.tokens.inject(index, "vec3(gl_FragCoord.xy, of_DepthConv.z * gl_FragCoord.z + of_DepthConv.w)");
            this.fragCoordXyz++;
         }

         this.tokens.blank(dot);
         this.tokens.blank(swizzle);
         this.takeDepthConv();
      } else {
         this.fragCoordUnhandled++;
      }
   }

   private static boolean namesDepth(String field) {
      return field.indexOf(122) >= 0 || field.indexOf(98) >= 0 || field.indexOf(112) >= 0;
   }

   private void convertFragDepth(int index, List<TokenStream.Closing> closings) {
      if (this.tokens.get(index).directive() != null) {
         this.fragDepthUnhandled++;
      } else {
         int eq = this.tokens.significantAfter(index);
         int after = this.tokens.significantAfter(eq);
         boolean assignment = eq >= 0 && this.tokens.get(eq).operator("=") && (after < 0 || !this.tokens.get(after).operator("="));
         int end = assignment ? this.tokens.statementEnd(eq) : -1;
         if (end < 0) {
            this.fragDepthUnhandled++;
         } else {
            String directive = this.tokens.get(eq).directive();
            this.tokens.inject(eq, "= (of_DepthConv.z * (");
            closings.add(new TokenStream.Closing(end, ") + of_DepthConv.w)", directive));
            this.takeDepthConv();
            this.fragDepthWrites++;
         }
      }
   }

   private void takeDepthConv() {
      this.record(this.blockMembers, "of_DepthConv", "vec4 of_DepthConv");
      this.injectedNames.add("of_DepthConv");
   }

   private void takeTexShrink() {
      this.record(this.blockMembers, "of_TexShrink", "vec2 of_TexShrink");
      this.injectedNames.add("of_TexShrink");
   }

   private void takeCameraSubPos() {
      this.record(this.blockMembers, "of_CameraSubPos", "vec3 of_CameraSubPos");
      this.injectedNames.add("of_CameraSubPos");
   }

   private void takePassColour() {
      this.record(this.blockMembers, "of_PassColour", "vec4 of_PassColour");
      this.injectedNames.add("of_PassColour");
   }

   private void demoteNonConstantInitialisers() {
      int parens = 0;

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.directive() == null) {
            if (token.operator("(")) {
               parens++;
            } else if (token.operator(")")) {
               parens--;
            } else if (parens == 0 && token.identifier("const")) {
               int end = this.tokens.statementEnd(index);
               if (end >= 0 && this.nonConstantInitialiser(index, end)) {
                  this.tokens.blank(index);
               }
            }
         }
      }
   }

   private boolean nonConstantInitialiser(int keyword, int end) {
      boolean seenEquals = false;

      for (int scan = keyword; scan <= end; scan++) {
         GlslLexer.Token token = this.tokens.get(scan);
         if (token.operator("=")) {
            seenEquals = true;
         } else if (seenEquals && token.kind() == GlslLexer.Kind.IDENTIFIER && !this.constantName(token.text(), new HashSet<>())) {
            return true;
         }
      }

      return false;
   }

   private boolean constantName(String name, Set<String> path) {
      if (LegacyGlsl.TYPE_NAMES.contains(name)) {
         return true;
      } else if (!this.packMacros.contains(name)) {
         return false;
      } else {
         Boolean judged = this.macroConstant.get(name);
         if (judged != null) {
            return judged;
         } else if (path.contains(name)) {
            return true;
         } else if (path.size() >= 8) {
            return false;
         } else {
            path.add(name);

            boolean var10;
            try {
               boolean constant = true;

               for (String inside : this.macroBodies.getOrDefault(name, Set.of())) {
                  if (!this.constantName(inside, path)) {
                     constant = false;
                     break;
                  }
               }

               this.macroConstant.put(name, constant);
               var10 = constant;
            } finally {
               path.remove(name);
            }

            return var10;
         }
      }
   }

   private void dropPrecision() {
      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.IDENTIFIER && token.directive() == null) {
            if (LegacyGlsl.PRECISION_QUALIFIERS.contains(token.text())) {
               this.tokens.blank(index);
            } else if (token.identifier("precision")) {
               int qualifier = this.tokens.significantAfter(index);
               if (qualifier >= 0 && LegacyGlsl.PRECISION_QUALIFIERS.contains(this.tokens.get(qualifier).text())) {
                  int end = this.tokens.statementEnd(index);
                  if (end >= 0) {
                     this.tokens.blankRange(index, end);
                  }
               }
            }
         }
      }
   }

   private void rewriteFragmentOutputs() {
      if (this.stage == ProgramStage.FRAGMENT) {
         boolean fragColor = false;

         for (int index = 0; index < this.tokens.size(); index++) {
            GlslLexer.Token token = this.tokens.get(index);
            if (token.kind() == GlslLexer.Kind.IDENTIFIER) {
               if (token.identifier("gl_FragColor")) {
                  this.tokens.inject(index, "ofFragData0");
                  fragColor = true;
               } else if (token.identifier("gl_FragData")) {
                  int slot = this.literalIndexAfter(index);
                  if (slot < 0) {
                     this.dynamicFragData++;
                  } else {
                     int open = this.tokens.significantAfter(index);
                     int number = this.tokens.significantAfter(open);
                     this.tokens.inject(index, "ofFragData" + slot);
                     this.tokens.blank(open);
                     this.tokens.blank(number);
                     this.tokens.blank(this.tokens.significantAfter(number));
                     this.maxFragmentOutput = Math.max(this.maxFragmentOutput, slot);
                     this.legacySlotZero |= slot == 0;
                  }
               }
            }
         }

         if (fragColor) {
            this.maxFragmentOutput = Math.max(this.maxFragmentOutput, 0);
            this.legacySlotZero = true;
         }
      }
   }

   private int literalIndexAfter(int index) {
      int open = this.tokens.significantAfter(index);
      if (open >= 0 && this.tokens.get(open).operator("[")) {
         int number = this.tokens.significantAfter(open);
         if (number >= 0 && this.tokens.get(number).kind() == GlslLexer.Kind.NUMBER) {
            int close = this.tokens.significantAfter(number);
            if (close >= 0 && this.tokens.get(close).operator("]")) {
               String text = this.tokens.get(number).text();
               if (text.length() <= 2 && text.chars().allMatch(Character::isDigit)) {
                  int slot = Integer.parseInt(text);
                  return slot < 8 ? slot : -1;
               } else {
                  return -1;
               }
            } else {
               return -1;
            }
         } else {
            return -1;
         }
      } else {
         return -1;
      }
   }

   private void liftFragmentOutputs() {
      if (this.stage == ProgramStage.FRAGMENT) {
         int[] lines = this.tokens.lineNumbers();

         for (int index = 0; index < this.tokens.size(); index++) {
            GlslLexer.Token token = this.tokens.get(index);
            if (token.identifier("out") && token.directive() == null && this.unit.isLive(lines[index]) && this.opensDeclaration(index)) {
               this.liftOutput(index);
            }
         }

         for (int location : this.packOutputs.keySet()) {
            this.maxFragmentOutput = Math.max(this.maxFragmentOutput, location);
         }
      }
   }

   private boolean opensDeclaration(int index) {
      int before = this.tokens.significantBefore(index);
      if (before < 0) {
         return true;
      } else {
         GlslLexer.Token token = this.tokens.get(before);
         return token.operator(";") || token.operator("}") || token.operator(")");
      }
   }

   private void liftOutput(int keyword) {
      int start = this.tokens.statementStart(keyword);
      int end = this.tokens.statementEnd(keyword);
      if (start >= 0 && end >= 0) {
         List<Integer> parts = this.tokens.significantRange(start, end);
         int cursor = parts.indexOf(keyword);
         if (cursor >= 0 && parts.size() == cursor + 4) {
            String type = this.tokens.get(parts.get(cursor + 1)).text();
            GlslLexer.Token name = this.tokens.get(parts.get(cursor + 2));
            if (LegacyGlsl.TYPE_NAMES.contains(type) && name.kind() == GlslLexer.Kind.IDENTIFIER && this.tokens.get(parts.get(cursor + 3)).operator(";")) {
               int location = this.literalLocation(parts, cursor);
               if (location >= 0 && location < 8) {
                  GlslTranslator.Output output = new GlslTranslator.Output(name.text(), LegacyGlsl.widened(type));
                  if (this.packOutputs.putIfAbsent(location, output) == null) {
                     this.tokens.blankRange(start, end);
                  }
               }
            }
         }
      }
   }

   private int literalLocation(List<Integer> parts, int keyword) {
      for (int at = 0; at + 2 < keyword; at++) {
         if (this.tokens.get(parts.get(at)).identifier("location")) {
            GlslLexer.Token number = this.tokens.get(parts.get(at + 2));
            String text = number.text();
            if (this.tokens.get(parts.get(at + 1)).operator("=")
               && number.kind() == GlslLexer.Kind.NUMBER
               && text.length() <= 2
               && text.chars().allMatch(Character::isDigit)) {
               return Integer.parseInt(text);
            }
         }
      }

      return -1;
   }

   private void orderFragmentOutputs() {
      if (this.stage == ProgramStage.FRAGMENT && this.maxFragmentOutput >= 0) {
         if (this.wrapsFragment()) {
            this.ordered = true;
         } else {
            int brace = this.mainBrace();
            if (brace >= 0) {
               this.tokens.inject(brace, "{ ofOrderOutputs();");
               this.ordered = true;
            }
         }
      }
   }

   private void planAlphaEpilogue() {
      if (this.stage == ProgramStage.FRAGMENT && this.alphaTest.tests() && this.legacySlotZero) {
         GlslTranslator.Output first = this.packOutputs.get(0);
         if (first == null || first.type().equals("vec4")) {
            this.packMainName = this.mainName();
            this.alphaEpilogue = this.packMainName >= 0;
         }
      }
   }

   private void planCoverage() {
      if (this.stage == ProgramStage.FRAGMENT && this.coverage && this.maxFragmentOutput >= 0 && this.maxFragmentOutput + 1 < 8) {
         if (this.packMainName < 0) {
            this.packMainName = this.mainName();
         }

         this.covers = this.packMainName >= 0;
      }
   }

   private boolean wrapsFragment() {
      return this.alphaEpilogue || this.covers;
   }

   private void wrapMain() {
      if (this.stage == ProgramStage.FRAGMENT) {
         if (this.wrapsFragment()) {
            this.tokens.replace(this.packMainName, "ofPackMain");
            this.mainWrapped = true;
         }
      } else if (this.stage == ProgramStage.VERTEX) {
         if (this.inputs == VertexInputs.SKY) {
            this.takePassColour();
         }

         boolean terrain = this.inputs.terrain();
         boolean distant = this.inputs == VertexInputs.DISTANT;
         boolean depth = this.namesClipPosition();
         boolean overlay = this.inputs.overlay();
         boolean lines = this.inputs == VertexInputs.LINES;
         if (terrain || distant || depth || overlay || lines) {
            int name = this.mainName();
            if (name >= 0) {
               this.tokens.replace(name, "ofPackMain");
               this.terrainPrologue = terrain;
               this.distantPrologue = distant;
               this.entityWrapped = overlay;
               this.linesWrapped = lines;
               if (lines) {
                  this.injectedNames.add("viewWidth");
                  this.injectedNames.add("viewHeight");
               }

               if (terrain) {
                  this.takeTexShrink();
                  this.takeCameraSubPos();
               }

               if (depth) {
                  this.takeDepthConv();
                  this.depthEpilogue = true;
               }

               this.mainWrapped = true;
            }
         }
      }
   }

   private void wrapMainForSplits() {
      if (!this.mainWrapped && this.splits.any()) {
         int name = this.mainName();
         if (name < 0) {
            name = this.mainNameAfterOutputOrder();
         }

         if (name >= 0) {
            this.tokens.replace(name, "ofPackMain");
            this.mainWrapped = true;
         }
      }
   }

   private int mainNameAfterOutputOrder() {
      int[] lines = this.tokens.lineNumbers();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.identifier("main") && token.directive() == null && this.unit.isLive(lines[index])) {
            int close = this.tokens.matchingBracket(this.tokens.callOpener(index));
            int brace = this.tokens.significantAfter(close);
            if (brace >= 0) {
               GlslLexer.Token after = this.tokens.get(brace);
               if (after.kind() == GlslLexer.Kind.RAW && after.text().startsWith("{")) {
                  return index;
               }
            }
         }
      }

      return -1;
   }

   private void wrapMainForOwedOutputs() {
      if (!this.mainWrapped) {
         int name = this.mainName();
         if (name >= 0) {
            this.tokens.replace(name, "ofPackMain");
            this.mainWrapped = true;
         }
      }
   }

   private void synthesizeAttributes() {
      if (this.stage == ProgramStage.VERTEX && this.inputs.synthesizes()) {
         int[] lines = this.tokens.lineNumbers();

         for (int index = 0; index < this.tokens.size(); index++) {
            GlslLexer.Token token = this.tokens.get(index);
            if (token.directive() == null && this.unit.isLive(lines[index])) {
               if (token.identifier("attribute")) {
                  this.synthesizeOne(index, false);
               } else if (token.identifier("in")) {
                  this.synthesizeOne(index, true);
               }
            }
         }
      }
   }

   private void synthesizeOne(int keyword, boolean known) {
      GlslTranslator.FileScope declared = this.fileScopeDeclaration(keyword);
      if (declared != null && (!known || !declared.names().stream().noneMatch(VertexPrologue.SYNTHESIZED::contains))) {
         declared.names().forEach(name -> {
            if (!this.headerDeclares(name)) {
               this.synthesized.putIfAbsent(name, declared.type());
            }
         });
         this.tokens.blankRange(declared.start(), declared.end());
      }
   }

   private boolean headerDeclares(String name) {
      return this.inputs.overlay() && ("entityColor".equals(name) || ENTITY_IDS.contains(name));
   }

   private void collectVaryings() {
      if (this.stage != ProgramStage.COMPUTE) {
         int[] lines = this.tokens.lineNumbers();

         for (int index = 0; index < this.tokens.size(); index++) {
            GlslLexer.Token token = this.tokens.get(index);
            if (token.directive() == null && this.unit.isLive(lines[index])) {
               String storage = storageWord(token, this.macroAliases);
               if ("out".equals(storage)) {
                  GlslTranslator.FileScope declared = this.fileScopeDeclaration(index);
                  if (declared != null) {
                     this.declaredOutputs.addAll(declared.names());
                     this.declaredOutputScopes.add(declared);
                  }
               } else if ("in".equals(storage) && this.stage != ProgramStage.VERTEX) {
                  GlslTranslator.FileScope declared = this.fileScopeDeclaration(index);
                  if (declared != null) {
                     this.declaredInputs.add(declared);
                  }
               }
            }
         }
      }
   }

   private void dropUnprovidedInputs(Set<String> provided) {
      this.dropUnprovidedSplits(provided);
      List<GlslTranslator.FileScope> unprovided = this.declaredInputs
         .stream()
         .filter(declaredx -> declaredx.names().stream().noneMatch(provided::contains))
         .toList();
      if (!unprovided.isEmpty()) {
         Set<String> candidates = new HashSet<>();
         unprovided.forEach(declaredx -> candidates.addAll(declaredx.names()));
         Set<String> read = this.readNames(candidates);
         boolean dropped = false;

         for (GlslTranslator.FileScope declared : unprovided) {
            if (declared.names().stream().noneMatch(read::contains)) {
               this.tokens.blankRange(declared.start(), declared.end());
               this.droppedInputs.addAll(declared.names());
               dropped = true;
            } else {
               for (String name : declared.names()) {
                  if (declared.declarators().getOrDefault(name, "").equals(declared.type() + " " + name)) {
                     this.unprovidedInputs.put(name, declared.qualifier().isEmpty() ? declared.type() : declared.qualifier() + " " + declared.type());
                  }
               }
            }
         }

         if (dropped) {
            this.used = this.usedNames();
            this.declaredAfter = this.declaredUnderAType();
         }
      }
   }

   private void dropUnprovidedSplits(Set<String> provided) {
      for (String name : this.splits.splitInputs()) {
         if (!this.splits.interfaceNamesOf(name).stream().anyMatch(provided::contains)
            && this.readNames(Set.of(name)).isEmpty()
            && this.splits.forgetInput(name)) {
            this.droppedInputs.add(name);
         }
      }
   }

   private void withholdUndeclaredOutputs(Set<String> declared) {
      for (GlslTranslator.FileScope scope : this.declaredOutputScopes) {
         if (!scope.names().stream().anyMatch(declared::contains)) {
            for (int index : this.tokens.significantRange(scope.start(), scope.end())) {
               String text = this.tokens.get(index).text();
               if (!text.equals("out") && !LegacyGlsl.INTERPOLATION_QUALIFIERS.contains(text)) {
                  break;
               }

               this.tokens.blank(index);
            }

            this.declaredOutputs.removeAll(scope.names());
         }
      }
   }

   private Set<String> readNames(Set<String> candidates) {
      boolean[] declaration = new boolean[this.tokens.size()];

      for (GlslTranslator.FileScope declared : this.declaredInputs) {
         for (int index = declared.start(); index <= declared.end(); index++) {
            declaration[index] = true;
         }
      }

      int[] region = this.regions;
      int[] lines = this.tokens.lineNumbers();
      Map<String, Set<Integer>> shadowed = new HashMap<>();
      Set<String> read = new HashSet<>();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.IDENTIFIER && !declaration[index] && this.unit.isLive(lines[index]) && candidates.contains(token.text())) {
            int before = this.tokens.significantBefore(index);
            boolean declares = before >= 0 && LegacyGlsl.TYPE_NAMES.contains(this.tokens.get(before).text());
            if (declares && region[index] >= 0) {
               shadowed.computeIfAbsent(token.text(), ignored -> new HashSet<>()).add(region[index]);
            } else if (!declares && !shadowed.getOrDefault(token.text(), Set.of()).contains(region[index])) {
               read.add(token.text());
            }
         }
      }

      return read;
   }

   private int[] regions() {
      int[] region = new int[this.tokens.size()];
      Arrays.fill(region, -1);
      int depth = 0;
      int current = -1;

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.directive() == null && token.operator("{")) {
            if (depth == 0) {
               current++;
               int from = this.tokens.statementStart(index);

               for (int back = from < 0 ? index : from; back <= index; back++) {
                  region[back] = current;
               }
            }

            depth++;
         } else if (token.directive() == null && token.operator("}")) {
            depth--;
         }

         if (depth > 0) {
            region[index] = current;
         }
      }

      return region;
   }

   private GlslTranslator.FileScope fileScopeDeclaration(int keyword) {
      return this.fileScopeDeclaration(keyword, LegacyGlsl.TYPE_NAMES);
   }

   private GlslTranslator.FileScope fileScopeDeclaration(int keyword, Set<String> types) {
      int end = this.tokens.statementEnd(keyword);
      int start = end < 0 ? -1 : this.tokens.statementStart(keyword);
      if (start < 0) {
         return null;
      } else {
         List<Integer> parts = this.tokens.significantRange(start, end);
         int cursor = parts.indexOf(keyword);
         if (cursor < 0) {
            return null;
         } else {
            List<String> qualifiers = new ArrayList<>();

            for (int before = 0; before < cursor; before++) {
               String text = this.tokens.get(parts.get(before)).text();
               if ("layout".equals(text) && before + 1 < cursor && this.tokens.get(parts.get(before + 1)).operator("(")) {
                  // A leading layout(...) group (a pack pinning an attribute
                  // or varying location, as GFME does for mc_Entity) belongs
                  // to the declaration: skip it whole, or the declaration
                  // fails to parse here, is never synthesised or blanked,
                  // and the prologue's own declaration of the same name
                  // collides with it as a redefinition.
                  int close = this.tokens.matchingBracket(parts.get(before + 1));
                  if (close < 0) {
                     return null;
                  }

                  while (before < cursor && parts.get(before) != close) {
                     before++;
                  }

                  if (before >= cursor) {
                     return null;
                  }
               } else if (!LegacyGlsl.INTERPOLATION_QUALIFIERS.contains(text)) {
                  return null;
               } else {
                  qualifiers.add(text);
               }
            }

            cursor++;

            for (;
               cursor < parts.size()
                  && (
                     isQualifier(this.tokens.get(parts.get(cursor))) || LegacyGlsl.INTERPOLATION_QUALIFIERS.contains(this.tokens.get(parts.get(cursor)).text())
                  );
               cursor++
            ) {
               String text = this.tokens.get(parts.get(cursor)).text();
               if (LegacyGlsl.INTERPOLATION_QUALIFIERS.contains(text)) {
                  qualifiers.add(text);
               }
            }

            if (cursor < parts.size() && this.tokens.get(parts.get(cursor)).kind() == GlslLexer.Kind.IDENTIFIER) {
               String type = this.tokens.get(parts.get(cursor)).text();
               if (!types.contains(type)) {
                  return null;
               } else {
                  Map<String, String> found = new LinkedHashMap<>();
                  return !this.readDeclarators(parts, cursor + 1, type, "", "", found)
                     ? null
                     : new GlslTranslator.FileScope(List.copyOf(found.keySet()), type, String.join(" ", qualifiers), found, start, end);
               }
            } else {
               return null;
            }
         }
      }
   }

   private boolean namesClipPosition() {
      for (GlslLexer.Token token : this.tokens) {
         if (token.identifier("gl_Position")) {
            return true;
         }
      }

      return false;
   }

   private int mainBrace() {
      int name = this.mainName();
      return name < 0 ? -1 : this.tokens.significantAfter(this.tokens.matchingBracket(this.tokens.callOpener(name)));
   }

   private int mainName() {
      int[] lines = this.tokens.lineNumbers();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.identifier("main") && token.directive() == null && this.unit.isLive(lines[index])) {
            int close = this.tokens.matchingBracket(this.tokens.callOpener(index));
            int brace = this.tokens.significantAfter(close);
            if (brace >= 0 && this.tokens.get(brace).operator("{")) {
               return index;
            }
         }
      }

      return -1;
   }

   private void liftUniforms() {
      int[] lines = this.tokens.lineNumbers();
      Map<String, String> aliases = new HashMap<>();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.HASH && this.unit.isLive(lines[index])) {
            int name = this.tokens.macroNameAfter(index);
            if (name >= 0 && "define".equals(token.directive())) {
               String alias = this.aliasOf(name).orElse("");
               if (alias.isEmpty()) {
                  aliases.remove(this.tokens.get(name).text());
               } else {
                  aliases.put(this.tokens.get(name).text(), alias);
               }
            } else if (name >= 0 && "undef".equals(token.directive())) {
               aliases.remove(this.tokens.get(name).text());
            }
         }

         if (token.identifier("uniform") && token.directive() == null && this.unit.isLive(lines[index])) {
            this.liftOne(index, aliases);
         }
      }

      if (this.inputs.overlay()) {
         this.blockMembers.remove("entityColor");
         ENTITY_IDS.forEach(this.blockMembers::remove);
      }
   }

   private void liftOne(int keyword, Map<String, String> aliases) {
      int end = this.tokens.statementEnd(keyword);
      if (end >= 0) {
         int start = this.tokens.statementStart(keyword);
         if (start >= 0) {
            List<Integer> parts = this.tokens.significantRange(start, end);
            int keywordAt = parts.indexOf(keyword);
            if (keywordAt >= 0) {
               List<String> memory = new ArrayList<>();

               for (int part = 0; part < keywordAt; part++) {
                  rememberMemoryQualifier(memory, this.tokens.get(parts.get(part)));
               }

               int cursor;
               for (cursor = keywordAt + 1; cursor < parts.size() && isQualifier(this.tokens.get(parts.get(cursor))); cursor++) {
                  rememberMemoryQualifier(memory, this.tokens.get(parts.get(cursor)));
               }

               if (cursor < parts.size() && this.tokens.get(parts.get(cursor)).kind() == GlslLexer.Kind.IDENTIFIER) {
                  String type = this.tokens.get(parts.get(cursor)).text();
                  boolean opaque = LegacyGlsl.isOpaqueType(type);
                  String format = opaque && LegacyGlsl.isImageType(type) ? this.imageFormat(parts, keywordAt) : "";
                  if (this.readDeclarators(
                     parts, cursor + 1, type, opaque ? String.join(" ", memory) : "", format, opaque ? this.samplers : this.blockMembers, aliases
                  )) {
                     this.tokens.blankRange(start, end);
                  }
               }
            }
         }
      }
   }

   private void nameCustomImageViews() {
      Map<String, String> renames = new LinkedHashMap<>();
      Map<String, String> renamed = new LinkedHashMap<>();
      this.samplers.forEach((name, declaration) -> {
         String emitted = name;
         Optional<ImageInformation> image = CustomImages.image(name);
         if (image.isPresent()) {
            String type = declaration.substring(0, declaration.indexOf(32));
            TargetFormat base = image.get().internalFormat().used();
            Optional<TargetFormat> requested = CustomImageView.requested(base, type, this.imageFormats.get(name));
            if (requested.isPresent() && requested.get() != base) {
               if (!CustomImageView.compatible(base, requested.get())) {
                  throw new IllegalArgumentException("Incompatible image view for " + name + ": " + base + " as " + requested.get());
               }

               emitted = new CustomImageView(name, requested.get()).name();
               renames.put(name, emitted);
               String qualifiers = this.memoryQualifiers.remove(name);
               if (qualifiers != null) {
                  this.memoryQualifiers.put(emitted, qualifiers);
               }

               String format = this.imageFormats.remove(name);
               if (format != null) {
                  this.imageFormats.put(emitted, format);
               }

               declaration = type + " " + emitted + declaration.substring(type.length() + 1 + name.length());
            }
         }

         renamed.put(emitted, declaration);
      });
      if (!renames.isEmpty()) {
         this.samplers.clear();
         this.samplers.putAll(renamed);

         for (int at = 0; at < this.tokens.size(); at++) {
            GlslLexer.Token token = this.tokens.get(at);
            String replacement = renames.get(token.text());
            if (replacement != null
               && token.kind() == GlslLexer.Kind.IDENTIFIER
               && !token.macroName()
               && (token.directive() == null || "define".equals(token.directive()))) {
               this.tokens.replace(at, replacement);
            }
         }

         this.macroAliases.replaceAll((var1x, value) -> renames.getOrDefault(value, value));
      }
   }

   private String imageFormat(List<Integer> parts, int keywordAt) {
      for (int part = 0; part < keywordAt; part++) {
         GlslLexer.Token token = this.tokens.get(parts.get(part));
         if (token.kind() == GlslLexer.Kind.IDENTIFIER && CustomImages.isLayoutFormat(token.text())) {
            return token.text();
         }
      }

      return "";
   }

   private void collectComparisonSamplers() {
      int[] lines = this.tokens.lineNumbers();
      int depth = 0;
      int parameters = -1;
      boolean arithmetic = softCompare() || this.stage == ProgramStage.COMPUTE;
      List<Integer> parameterTypes = new ArrayList<>();
      List<GlslTranslator.Scoped> parameterNames = new ArrayList<>();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.directive() == null && token.operator("(")) {
            if (depth == 0) {
               parameters = index;
            }

            depth++;
         } else if (token.directive() == null && token.operator(")")) {
            depth--;
         }

         if (token.kind() == GlslLexer.Kind.IDENTIFIER && token.directive() == null && this.unit.isLive(lines[index])) {
            String plain = withoutComparison(token.text());
            if (!plain.equals(token.text()) && LegacyGlsl.isOpaqueType(token.text())) {
               int last = depth > 0 ? this.tokens.functionEnd(parameters) : this.tokens.size() - 1;
               List<GlslTranslator.Scoped> introduced = new ArrayList<>();
               boolean bindable = !arithmetic;

               for (int scan = this.tokens.significantAfter(index); scan >= 0; scan = this.tokens.significantAfter(scan)) {
                  GlslLexer.Token next = this.tokens.get(scan);
                  if (next.operator(";") || depth > 0 && (next.operator(",") || next.operator(")"))) {
                     break;
                  }

                  if (next.kind() == GlslLexer.Kind.IDENTIFIER) {
                     introduced.add(new GlslTranslator.Scoped(next.text(), lines[index], lines[last]));
                     if (depth == 0 && (SamplerPlan.classify(next.text()) != SamplerPlan.Kind.SHADOW_DEPTH || CustomImages.named(next.text()))) {
                        bindable = false;
                     }
                  }
               }

               if (depth > 0) {
                  parameterTypes.add(index);
                  parameterNames.addAll(introduced);
               } else if (bindable) {
                  this.hardwareComparisonSamplers.addAll(introduced);
               } else {
                  this.tokens.replace(index, plain);
                  this.comparisonSamplers.addAll(introduced);
                  this.retypedSamplers.addAll(introduced);
               }
            }
         }
      }

      if (!this.hardwareComparisonSamplers.isEmpty()) {
         this.hardwareComparisonSamplers.addAll(parameterNames);
      } else {
         for (int index : parameterTypes) {
            this.tokens.replace(index, withoutComparison(this.tokens.get(index).text()));
         }

         this.comparisonSamplers.addAll(parameterNames);
      }
   }

   private void collectSamplerParameters() {
      int[] lines = this.tokens.lineNumbers();
      int depth = 0;
      int parameters = -1;
      int position = 0;

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.directive() == null && token.operator("(")) {
            if (depth == 0) {
               parameters = index;
               position = 0;
            }

            depth++;
         } else if (token.directive() == null && token.operator(")")) {
            depth--;
         } else if (token.directive() == null && depth == 1 && token.operator(",")) {
            position++;
         }

         if (depth > 0 && parameters >= 0 && token.directive() == null && token.kind() == GlslLexer.Kind.IDENTIFIER && LegacyGlsl.isOpaqueType(token.text())) {
            int name = this.tokens.significantAfter(index);
            if (name >= 0 && this.tokens.get(name).kind() == GlslLexer.Kind.IDENTIFIER) {
               GlslTranslator.Scoped parameter = new GlslTranslator.Scoped(
                  this.tokens.get(name).text(), lines[index], lines[this.tokens.functionEnd(parameters)]
               );
               this.samplerParameters.add(parameter);
               if (!levelled(token.text())) {
                  this.unlevelledParameters.add(parameter);
               }

               int function = this.tokens.significantBefore(parameters);
               if (function >= 0 && this.tokens.get(function).kind() == GlslLexer.Kind.IDENTIFIER) {
                  this.typedParameters.add(new GlslTranslator.SamplerParameter(this.tokens.get(function).text(), position, parameter));
               }
            }
         }
      }
   }

   private void moveCenterDepth() {
      if (this.stage != ProgramStage.COMPUTE && this.movesCenterDepth() && !this.packMacros.contains("centerDepthSmooth")) {
         int[] lines = this.tokens.lineNumbers();
         List<Integer> members = new ArrayList<>();
         List<Integer> reads = new ArrayList<>();

         for (int index = 0; index < this.tokens.size(); index++) {
            GlslLexer.Token token = this.tokens.get(index);
            if (token.kind() == GlslLexer.Kind.IDENTIFIER
               && token.text().equals("centerDepthSmooth")
               && token.directive() == null
               && this.unit.isLive(lines[index])) {
               int type = this.declarationType(index);
               if (type < 0) {
                  reads.add(index);
               } else if (this.uniformFloat(type)) {
                  members.add(index);
               }
            }
         }

         if (!members.isEmpty()) {
            String texel = SamplerPlan.centerDepth();
            members.forEach(this::detachMember);
            this.samplers.put(texel, "sampler2D " + texel);
            reads.forEach(read -> this.tokens.inject(read, "texture(" + texel + ", vec2(0.5)).r"));
         }
      }
   }

   private boolean movesCenterDepth() {
      return this.fullScreenPass();
   }

   private boolean fullScreenPass() {
      String family = ProgramNames.familyOf(this.program);
      return !this.program.isEmpty() && !ProgramNames.geometry(family) && !ProgramNames.shadowComposite(family);
   }

   private int declarationType(int name) {
      int cursor = name;

      while (cursor > 0) {
         int before = this.tokens.significantBefore(cursor);
         if (before < 0) {
            return -1;
         }

         GlslLexer.Token token = this.tokens.get(before);
         if (LegacyGlsl.TYPE_NAMES.contains(token.text())) {
            return before;
         }

         if (!token.operator(",")) {
            return -1;
         }

         int previous = this.tokens.significantBefore(before);
         if (previous < 0 || this.tokens.get(previous).kind() != GlslLexer.Kind.IDENTIFIER) {
            return -1;
         }

         cursor = previous;
      }

      return -1;
   }

   private boolean uniformFloat(int type) {
      if (!this.tokens.get(type).text().equals("float")) {
         return false;
      } else {
         int cursor = this.tokens.significantBefore(type);

         while (cursor >= 0 && isQualifier(this.tokens.get(cursor))) {
            cursor = this.tokens.significantBefore(cursor);
         }

         return cursor >= 0 && this.tokens.get(cursor).identifier("uniform");
      }
   }

   private void detachMember(int name) {
      int before = this.tokens.significantBefore(name);
      if (before >= 0 && this.tokens.get(before).operator(",")) {
         this.tokens.blank(before);
         this.tokens.blank(name);
      } else {
         int after = this.tokens.significantAfter(name);
         if (after >= 0 && this.tokens.get(after).operator(",")) {
            this.tokens.blank(name);
            this.tokens.blank(after);
         } else {
            int start = this.tokens.statementStart(name);
            int end = this.tokens.statementEnd(name);
            if (start >= 0 && end >= 0) {
               this.tokens.blankRange(start, end);
            }
         }
      }
   }

   private void collectStorageBlocks() {
      int[] lines = this.tokens.lineNumbers();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.identifier("buffer") && token.directive() == null && this.unit.isLive(lines[index])) {
            int name = this.tokens.significantAfter(index);
            if (name >= 0 && this.tokens.get(name).kind() == GlslLexer.Kind.IDENTIFIER) {
               int brace = this.tokens.significantAfter(name);
               if (brace >= 0 && this.tokens.get(brace).operator("{")) {
                  int binding = this.layoutBinding(index);
                  this.note(this.tokens.get(name).text(), binding);
                  int close = this.tokens.matchingBracket(brace);
                  int instance = close < 0 ? -1 : this.tokens.significantAfter(close);
                  if (instance >= 0 && this.tokens.get(instance).kind() == GlslLexer.Kind.IDENTIFIER) {
                     this.note(this.tokens.get(instance).text(), binding);
                  }
               }
            }
         }
      }
   }

   private void note(String name, int binding) {
      if (this.storageBlocks.stream().noneMatch(block -> block.name().equals(name))) {
         this.storageBlocks.add(new TranslatedUnit.StorageBlock(name, binding));
      }
   }

   private int layoutBinding(int bufferIndex) {
      int start = 0;

      for (int scan = bufferIndex - 1; scan >= 0; scan--) {
         if (this.tokens.get(scan).operator(";")) {
            start = scan + 1;
            break;
         }
      }

      for (int scanx = start; scanx < bufferIndex; scanx++) {
         if (this.tokens.get(scanx).identifier("binding")) {
            int equals = this.tokens.significantAfter(scanx);
            if (equals >= 0 && this.tokens.get(equals).operator("=")) {
               int number = this.tokens.significantAfter(equals);
               if (number >= 0 && this.tokens.get(number).kind() == GlslLexer.Kind.NUMBER) {
                  try {
                     return Integer.parseInt(this.tokens.get(number).text());
                  } catch (NumberFormatException var7) {
                     return -1;
                  }
               }
            }
         }
      }

      return -1;
   }

   private boolean comparisonAt(String name, int line) {
      return scoped(this.comparisonSamplers, name, line);
   }

   private boolean hardwareComparisonAt(String name, int line) {
      return scoped(this.hardwareComparisonSamplers, name, line);
   }

   private static boolean scoped(Collection<GlslTranslator.Scoped> names, String name, int line) {
      for (GlslTranslator.Scoped scoped : names) {
         if (scoped.name().equals(name) && line >= scoped.from() && line <= scoped.to()) {
            return true;
         }
      }

      return false;
   }

   private static String withoutComparison(String type) {
      String shape = SamplerTypes.shapeOf(type);
      return shape != null && shape.endsWith("Shadow") ? type.substring(0, type.length() - "Shadow".length()) : type;
   }

   private boolean readDeclarators(List<Integer> parts, int from, String type, String memory, String format, Map<String, String> target) {
      return this.readDeclarators(parts, from, type, memory, format, target, Map.of());
   }

   private boolean readDeclarators(
      List<Integer> parts, int from, String type, String memory, String format, Map<String, String> target, Map<String, String> aliases
   ) {
      int cursor = from;
      boolean any = false;

      while (cursor < parts.size()) {
         GlslLexer.Token token = this.tokens.get(parts.get(cursor));
         if (token.operator(";")) {
            break;
         }

         if (token.kind() != GlslLexer.Kind.IDENTIFIER) {
            return false;
         }

         String name = liftedName(token.text(), aliases);
         if (!memory.isEmpty()) {
            this.memoryQualifiers.put(name, memory);
         }

         if (!format.isEmpty()) {
            this.imageFormats.put(name, format);
         }

         StringBuilder declaration = new StringBuilder(type).append(' ').append(name);
         cursor++;

         while (cursor < parts.size() && this.tokens.get(parts.get(cursor)).operator("[")) {
            int close = this.tokens.matchingBracket(parts.get(cursor));
            if (close < 0) {
               return false;
            }

            while (cursor < parts.size() && parts.get(cursor) <= close) {
               declaration.append(this.tokens.get(parts.get(cursor)).text());
               cursor++;
            }
         }

         if (cursor < parts.size() && this.tokens.get(parts.get(cursor)).operator("=")) {
            while (cursor < parts.size()) {
               GlslLexer.Token skipped = this.tokens.get(parts.get(cursor));
               if (skipped.operator(",") || skipped.operator(";")) {
                  break;
               }

               cursor++;
            }
         }

         this.record(target, name, declaration.toString());
         any = true;
         if (cursor < parts.size() && this.tokens.get(parts.get(cursor)).operator(",")) {
            cursor++;
         }
      }

      return any;
   }

   private static String liftedName(String name, Map<String, String> aliases) {
      String original = name;
      Set<String> seen = new HashSet<>();

      while (aliases.containsKey(name)) {
         if (!seen.add(name)) {
            return original;
         }

         name = aliases.get(name);
      }

      return name;
   }

   private void record(Map<String, String> target, String name, String declaration) {
      String existing = target.putIfAbsent(name, declaration);
      if (existing != null && !existing.equals(declaration)) {
         this.conflicts.add(name);
      }
   }

   private Emitter emitter(Map<String, String> memory, Map<String, String> formats) {
      return new Emitter(
         this.stage,
         this.inputs,
         this.bound,
         this.alphaTest,
         this.extensions,
         this.engineDefines,
         memory,
         formats,
         this.used,
         this.declaredNames,
         this.synthesized,
         this.volumes.read(),
         this.packOutputs,
         this.maxFragmentOutput,
         this.owedOutputs,
         this.splits,
         this.gameTextureMatrix,
         this.gameModelView,
         this.softRewrites,
         this.trigCalls,
         this.hashCalls,
         this.packBuiltinCalls,
         this.mainWrapped,
         this.depthEpilogue,
         this.terrainPrologue,
         this.distantPrologue,
         this.entityWrapped,
         this.linesWrapped,
         this.alphaEpilogue,
         this.covers,
         this.wrapsFragment(),
         this.ordered,
         this.namesFragDepth,
         this.makesOverlayColour,
         this.coreProfile,
         this.computeDerivativeLayout
      );
   }

   private Set<String> declaredUnderAType() {
      Set<String> names = new HashSet<>();
      this.packOutputs.values().forEach(output -> names.add(output.name()));

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.kind() == GlslLexer.Kind.IDENTIFIER && token.directive() == null) {
            int before = this.tokens.significantBefore(index);
            if (before >= 0 && LegacyGlsl.TYPE_NAMES.contains(this.tokens.get(before).text())) {
               names.add(token.text());
            }
         }
      }

      return names;
   }

   private Set<String> sampledNames() {
      boolean[] declared = new boolean[this.tokens.size()];
      int[] lines = this.tokens.lineNumbers();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.identifier("uniform") && token.directive() == null && this.unit.isLive(lines[index])) {
            GlslTranslator.FileScope scope = this.fileScopeDeclaration(index);
            if (scope != null) {
               for (int at = scope.start(); at <= scope.end() && at < declared.length; at++) {
                  declared[at] = true;
               }
            }
         }
      }

      Set<String> sampled = new LinkedHashSet<>();

      for (int indexx = 0; indexx < this.tokens.size(); indexx++) {
         if (!declared[indexx]) {
            GlslLexer.Token token = this.tokens.get(indexx);
            if (token.kind() == GlslLexer.Kind.IDENTIFIER) {
               String name = liftedName(token.text(), this.macroAliases);
               if (this.samplers.containsKey(name)) {
                  sampled.add(name);
               }
            }
         }
      }

      return sampled;
   }

   private Set<String> usedNames() {
      Set<String> names = new HashSet<>(this.injectedNames);

      for (GlslLexer.Token token : this.tokens) {
         if (token.kind() == GlslLexer.Kind.IDENTIFIER) {
            names.add(token.text());
         }
      }

      return names;
   }

   private TranslatedUnit.Notes notes() {
      return new TranslatedUnit.Notes(
         this.maxFragmentOutput + 1,
         this.dynamicFragData,
         this.conflicts.size(),
         this.shadowCalls,
         this.unwrappedShadowCalls,
         this.strippedExtensions,
         this.depthEpilogue ? 1 : 0,
         this.alphaEpilogue ? 1 : 0,
         this.covers ? 1 : 0,
         this.depthLookups,
         this.parameterLookups,
         this.pinnedLookups,
         this.unpinnedParameterLookups,
         this.fragCoordZ,
         this.fragCoordXyz,
         this.fragCoordUnhandled,
         this.fragDepthWrites,
         this.fragDepthUnhandled,
         List.copyOf(this.conflicts),
         this.comparedSamplers(),
         this.hardwareComparedSamplers(),
         this.retypedSamplers(),
         List.copyOf(this.storageBlocks),
         this.volumes.lookups(),
         this.volumes.leftAlone(),
         this.trigCalls,
         this.gameTextureMatrix,
         this.gameModelView
      );
   }

   private List<String> comparedSamplers() {
      return this.descriptors(Stream.concat(this.comparisonSamplers.stream(), this.hardwareComparisonSamplers.stream()));
   }

   private List<String> hardwareComparedSamplers() {
      return this.descriptors(this.hardwareComparisonSamplers.stream());
   }

   private List<String> retypedSamplers() {
      return this.descriptors(this.retypedSamplers.stream());
   }

   private List<String> descriptors(Stream<GlslTranslator.Scoped> scoped) {
      return scoped.map(GlslTranslator.Scoped::name).distinct().filter(this.samplers::containsKey).toList();
   }

   private static void rememberMemoryQualifier(List<String> memory, GlslLexer.Token token) {
      String text = token.text();
      if (token.kind() == GlslLexer.Kind.IDENTIFIER && LegacyGlsl.MEMORY_QUALIFIERS.contains(text) && !memory.contains(text)) {
         memory.add(text);
      }
   }

   static boolean isQualifier(GlslLexer.Token token) {
      return token.kind() == GlslLexer.Kind.IDENTIFIER
         && (LegacyGlsl.MEMORY_QUALIFIERS.contains(token.text()) || LegacyGlsl.PRECISION_QUALIFIERS.contains(token.text()));
   }

   private record BlockMember(int typeAt, List<Integer> names, int layoutAt, Set<String> qualifiers) {
   }

   record FileScope(List<String> names, String type, String qualifier, Map<String, String> declarators, int start, int end) {
      FileScope(List<String> names, String type, String qualifier, Map<String, String> declarators, int start, int end) {
         names = List.copyOf(names);
         declarators = Map.copyOf(declarators);
         this.names = names;
         this.type = type;
         this.qualifier = qualifier;
         this.declarators = declarators;
         this.start = start;
         this.end = end;
      }
   }

   record Output(String name, String type) {
   }

   private record SamplerParameter(String function, int position, GlslTranslator.Scoped scope) {
   }

   private record Scoped(String name, int from, int to) {
   }

   public static final class Stage {
      private final GlslTranslator translator;

      private Stage(GlslTranslator translator) {
         this.translator = translator;
      }

      public ProgramStage stage() {
         return this.translator.stage;
      }

      public List<TranslatedUnit.Uniform> uniforms() {
         return this.translator.ownBlock();
      }

      public List<TranslatedUnit.Uniform> samplers() {
         return GlslTranslator.asUniforms(this.translator.samplers);
      }

      public Set<String> sampled() {
         return this.translator.sampledNames();
      }

      public void dropDepthEpilogue() {
         this.translator.depthEpilogue = false;
      }

      public Map<String, String> memoryQualifiers() {
         return Collections.unmodifiableMap(new LinkedHashMap<>(this.translator.memoryQualifiers));
      }

      public Map<String, String> imageFormats() {
         return Collections.unmodifiableMap(new LinkedHashMap<>(this.translator.imageFormats));
      }

      public Map<String, String> synthesized() {
         return Collections.unmodifiableMap(new LinkedHashMap<>(this.translator.synthesized));
      }

      public Set<String> reads() {
         if (this.translator.inputs == VertexInputs.DISTANT) {
            return DistantVertex.reads(this.translator.used, this.translator.synthesized);
         } else {
            return this.translator.inputs.terrain()
               ? SodiumVertex.reads(this.translator.used, this.translator.synthesized, this.translator.inputs.separateAo())
               : Set.of();
         }
      }

      public Set<String> varyings() {
         Set<String> named = new LinkedHashSet<>();
         if (this.translator.used.contains("of_FogFragCoord")) {
            named.add("of_FogFragCoord");
         }

         if (this.translator.inputs.overlay() && this.translator.stage != ProgramStage.GEOMETRY) {
            if (this.translator.used.contains("entityColor")) {
               named.add("entityColor");
            }

            for (String identifier : GlslTranslator.ENTITY_IDS) {
               if (this.translator.used.contains(identifier)) {
                  named.add(identifier);
               }
            }
         }

         return Set.copyOf(named);
      }

      public void makesOverlayColour(Set<String> varyings) {
         if (this.translator.entityWrapped && varyings.contains("entityColor")) {
            this.translator.makesOverlayColour = true;
            this.translator.samplers.put("ofOverlay", "sampler2D ofOverlay");
         }
      }

      public Set<String> declared() {
         return this.translator.declaredAfter;
      }

      public Set<String> lifted() {
         return this.translator.blockMembers.keySet();
      }

      public Set<String> provides() {
         Set<String> names = new LinkedHashSet<>(this.translator.declaredOutputs);
         names.addAll(this.translator.splits.interfaceNames(false));
         return Set.copyOf(names);
      }

      public Set<String> requires() {
         Set<String> names = new LinkedHashSet<>();
         this.translator.declaredInputs.forEach(declared -> names.addAll(declared.names()));
         names.addAll(this.translator.splits.interfaceNames(true));
         names.removeAll(this.translator.droppedInputs);
         return Set.copyOf(names);
      }

      public void withhold(Set<String> declared) {
         this.translator.withholdUndeclaredOutputs(declared);
      }

      public void dropUnprovidedInputs(Set<String> provided) {
         this.translator.dropUnprovidedInputs(provided);
      }

      public Map<String, String> unprovided() {
         return Collections.unmodifiableMap(new LinkedHashMap<>(this.translator.unprovidedInputs));
      }

      public void owe(Map<String, String> declarations) {
         declarations.forEach((name, qualified) -> {
            if (!name.startsWith("gl_") && !this.translator.declaredOutputs.contains(name)) {
               this.translator.owedOutputs.put(name, qualified);
               this.translator.declaredOutputs.add(name);
            }
         });
         if (!this.translator.owedOutputs.isEmpty()) {
            this.translator.wrapMainForOwedOutputs();
         }
      }

      public TranslatedUnit render(List<TranslatedUnit.Uniform> block, List<TranslatedUnit.Uniform> samplers, Set<String> varyings) {
         return this.render(block, samplers, varyings, Set.of());
      }

      public TranslatedUnit render(List<TranslatedUnit.Uniform> block, List<TranslatedUnit.Uniform> samplers, Set<String> varyings, Set<String> shadowed) {
         return this.translator.render(block, samplers, varyings, shadowed, this.translator.memoryQualifiers, this.translator.imageFormats);
      }

      public TranslatedUnit render(
         List<TranslatedUnit.Uniform> block,
         List<TranslatedUnit.Uniform> samplers,
         Set<String> varyings,
         Set<String> shadowed,
         Map<String, String> sharedMemory,
         Map<String, String> sharedFormats
      ) {
         return this.translator.render(block, samplers, varyings, shadowed, sharedMemory, sharedFormats);
      }
   }
}
