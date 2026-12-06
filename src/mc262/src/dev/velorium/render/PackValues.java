package dev.velorium.render;

import dev.velorium.Velorium;
import dev.velorium.glsl.GlslTranslator;
import dev.velorium.pack.id.BlockIds;
import dev.velorium.pack.id.NameIds;
import dev.velorium.pack.model.BufferObject;
import dev.velorium.pack.model.ImageInformation;
import dev.velorium.pack.model.RenderStage;
import dev.velorium.pack.option.OptionIndex;
import dev.velorium.pack.option.SettingSet;
import dev.velorium.pack.source.OpenedPack;
import dev.velorium.pack.source.ShaderPackSource;
import dev.velorium.pack.source.ShaderProperties;
import dev.velorium.pack.source.ShadowCasters;
import dev.velorium.pack.source.ShadowCullState;
import dev.velorium.pack.target.PackDirectives;
import dev.velorium.pack.texture.CustomStorage;
import dev.velorium.uniform.NoiseTexture;
import dev.velorium.uniform.UniformCatalog;
import dev.velorium.uniform.UniformGaps;
import dev.velorium.uniform.WorldState;
import dev.velorium.uniform.expr.CustomUniforms;
import dev.velorium.uniform.values.CelestialValues;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.IntStream;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4fc;

public final class PackValues {
   private static final int CHUNK_BLOCKS = 16;
   private final FrameState state = new FrameState();
   private final Set<String> declared = new LinkedHashSet<>();
   private final List<String> problems = new ArrayList<>();
   private CustomUniforms customs;
   private ShaderProperties.SkyElements skyElements = new ShaderProperties.SkyElements(true, true, true, true, ShaderProperties.CloudSetting.DEFAULT);
   private ShaderProperties.Weather weather = new ShaderProperties.Weather(true, true);
   private boolean rainDepth;
   private ShadowCasters shadowCasters = ShadowCasters.DEFAULT;
   private boolean dhShadow = true;
   private boolean avoidsDhClouds;
   private ShadowCullState shadowCull = ShadowCullState.DEFAULT;
   private boolean separateAo;
   private boolean breaksAnisotropy;
   private Optional<String> particleOrdering = Optional.empty();
   private NoiseTexture.Image noiseImage;
   private PackImages packImages = PackImages.none();
   private ImageInformation.Reading storageImages = ImageInformation.Reading.empty();
   private BufferObject.Reading bufferObjects = BufferObject.Reading.empty();
   private UniformCatalog catalog = UniformCatalog.engine();
   private UniformCatalog geometry = UniformCatalog.geometry();
   private UniformCatalog shadowGeometry = UniformCatalog.shadowGeometry();

   private PackValues() {
   }

   public static PackValues read(OpenedPack pack, String dimension) throws IOException {
      PackValues values = new PackValues();
      ShaderPackSource source = pack.source();
      OptionIndex options = pack.options();
      ShaderProperties properties = pack.properties();
      SettingSet settings = pack.settings();
      values.state.directives(PackDirectives.read(source, settings, dimension));
      Set<Integer> shadowColorChains = new TreeSet<>();

      for (int i = 0; i < 8; i++) {
         if (values.state.directives().shadowColour(i).mipmap()) {
            shadowColorChains.add(i);
         }
      }

      GlslTranslator.askChains(values.state.directives().shadowDepthMipmap(0), values.state.directives().shadowDepthMipmap(1), shadowColorChains, Set.of());
      values.state.endFlashShadows(properties.endFlashShadows(settings.globalDefines(options)));
      values.state.oldHandLight(properties.oldHandLight(settings.globalDefines(options)));
      values.skyElements = properties.skyElements(settings.globalDefines(options));
      values.weather = properties.weather(settings.globalDefines(options));
      values.rainDepth = properties.rainDepth(settings.globalDefines(options));
      values.shadowCasters = properties.shadowCasters(settings.globalDefines(options));
      values.dhShadow = properties.dhShadow(settings.globalDefines(options));
      ShaderProperties.CloudSetting dhClouds = properties.dhClouds(settings.globalDefines(options));
      values.avoidsDhClouds = dhClouds == ShaderProperties.CloudSetting.OFF
         || dhClouds == ShaderProperties.CloudSetting.DEFAULT && values.skyElements.clouds() == ShaderProperties.CloudSetting.OFF;
      values.shadowCull = properties.shadowCull(settings.globalDefines(options));
      values.separateAo = properties.separateAo(settings.globalDefines(options));
      values.breaksAnisotropy = properties.breaksAnisotropy(settings.globalDefines(options));
      values.particleOrdering = properties.particleOrdering(settings.globalDefines(options));
      values.declare(properties, settings.globalDefines(options));
      values.readNoise(properties, source, settings.globalDefines(options));
      values.packImages = PackImages.read(properties, settings.globalDefines(options), source);
      values.storageImages = properties.imageDirectives(settings.globalDefines(options));
      values.bufferObjects = properties.bufferObjects(settings.globalDefines(options));
      CustomStorage.install(values.bufferObjects);
      FaceShading.install(properties.oldLighting(settings.globalDefines(options)));
      BlockStateIds.install(BlockIds.read(source, settings.globalDefines(options)));
      PackNameIds.install(
         NameIds.read(source, settings.globalDefines(options), NameIds.Kind.ENTITY), NameIds.read(source, settings.globalDefines(options), NameIds.Kind.ITEM)
      );
      return values;
   }

   public NoiseTexture.Image noiseImage() {
      return this.noiseImage;
   }

   PackImages packImages() {
      return this.packImages;
   }

   ImageInformation.Reading storageImages() {
      return this.storageImages;
   }

   public UniformCatalog catalog() {
      return this.catalog;
   }

   public UniformCatalog geometryCatalog() {
      return this.geometry;
   }

   public UniformCatalog shadowGeometryCatalog() {
      return this.shadowGeometry;
   }

   public void convention(Vector4fc convention) {
      this.state.convention(convention);
   }

   public void modelView(Matrix4fc matrix, Matrix4fc bob) {
      this.state.passModelView(matrix, bob);
   }

   public void projection(Matrix4fc matrix) {
      this.state.passProjection(matrix);
   }

   public void passColour(Vector4fc colour) {
      this.state.passColour(colour);
   }

   public void passAlphaTest(float reference) {
      this.state.passAlphaTest(reference);
   }

   public void renderStage(RenderStage stage) {
      this.state.renderStage(stage);
   }

   public Matrix4f shadowFrustum(Matrix4f dest) {
      ViewMatrices view = this.state.view();
      return dest.set(view.drawnShadowProjection()).mul(view.drawnShadowModelView());
   }

   public ShadowCullPlan shadowCullPlan(int userChunks, int renderDistanceChunks, Vector3f light, Matrix4f camera, boolean voxelised) {
      ViewMatrices view = this.state.view();
      camera.set(view.gbufferProjection()).mul(view.gbufferModelView());
      PackDirectives directives = this.state.directives();
      float multiplier = directives.shadowDistanceRenderMul();
      float safeZone = -1.0F;

      return new ShadowCullPlan(this.shadowCull, voxelised, CelestialValues.shadowLightVector(this.state, light), camera, switch (this.shadowCull) {
         case DISTANCE -> {
            float distance = directives.shadowDistance() * multiplier;
            yield !(distance <= 0.0F) && !(distance > renderDistanceChunks * 16.0F) ? distance : -1.0F;
         }
         case SAFE_ZONE -> {
            float effective = multiplier < 0.0F ? 1.0F : multiplier;
            safeZone = directives.voxelDistance() * effective;
            yield directives.shadowDistance() * effective;
         }
         default -> this.shadowRenderDistance(userChunks, renderDistanceChunks);
      }, safeZone);
   }

   public void drawnShadowPair(Matrix4f modelView, Matrix4f projection) {
      ViewMatrices view = this.state.view();
      modelView.set(view.drawnShadowModelView());
      projection.set(view.drawnShadowProjection());
   }

   public int noiseResolution() {
      return Math.round(this.state.noiseTextureResolution());
   }

   public int shadowResolution() {
      return this.state.directives().shadowMapResolution();
   }

   public float shadowRenderDistance(int userChunks, int renderDistanceChunks) {
      return this.distanceFor(this.state.directives().shadowDistanceRenderMul(), userChunks, renderDistanceChunks);
   }

   private float distanceFor(float multiplier, int userChunks, int renderDistanceChunks) {
      float blocks = multiplier < 0.0F ? userChunks * 16.0F : this.state.directives().shadowDistance() * multiplier;
      return blocks >= renderDistanceChunks * 16.0F ? -1.0F : blocks;
   }

   public OptionalInt forcedShadowRenderDistanceChunks() {
      PackDirectives directives = this.state.directives();
      if (!directives.forcesShadowRenderDistance()) {
         return OptionalInt.empty();
      } else {
         int blocks = (int)(directives.shadowDistance() * directives.shadowDistanceRenderMul());
         return OptionalInt.of((blocks + 16 - 1) / 16);
      }
   }

   public float entityShadowDistance(int userChunks, int renderDistanceChunks) {
      float multiplier = this.state.directives().entityShadowDistanceMul();
      return multiplier != 1.0F && !(multiplier < 0.0F)
         ? this.distanceFor(this.state.directives().shadowDistanceRenderMul() * multiplier, userChunks, renderDistanceChunks)
         : this.shadowRenderDistance(userChunks, renderDistanceChunks);
   }

   public List<PackDirectives.ShadowColour> shadowColours() {
      return IntStream.range(0, 8).mapToObj(index -> this.state.directives().shadowColour(index)).toList();
   }

   public List<PackDirectives.ShadowDepth> shadowDepths() {
      return List.of(this.state.directives().shadowDepth(0), this.state.directives().shadowDepth(1));
   }

   public float sunPathRotation() {
      return this.state.directives().sunPathRotation();
   }

   public ShaderProperties.SkyElements skyElements() {
      return this.skyElements;
   }

   public ShaderProperties.Weather weather() {
      return this.weather;
   }

   public boolean rainDepth() {
      return this.rainDepth;
   }

   public ShadowCasters shadowCasters() {
      return this.shadowCasters;
   }

   public boolean dhShadow() {
      return this.dhShadow;
   }

   public boolean avoidsDhClouds() {
      return this.avoidsDhClouds;
   }

   public boolean separateAo() {
      return this.separateAo;
   }

   public boolean breaksAnisotropy() {
      return this.breaksAnisotropy;
   }

   public Optional<String> particleOrdering() {
      return this.particleOrdering;
   }

   public WorldState world() {
      return this.state;
   }

   ViewMatrices view() {
      return this.state.view();
   }

   public void advance() {
      this.state.advance();
      this.customs.update(this.state, this.state.frameTime());
      this.customs.drainProblems().forEach(problem -> Velorium.logger().warn("The pack's own {}", problem));
   }

   public void leaveWorld() {
      this.state.leaveWorld();
   }

   public List<String> notes() {
      List<String> notes = new ArrayList<>();
      if (!this.declared.isEmpty()) {
         notes.add("The pack declares " + this.declared.size() + " values of its own, " + this.customs.exposed().size() + " of which reach a shader");
      }

      this.problems.forEach(problem -> notes.add("Dropped the pack's own " + problem));
      this.storageImages.images().forEach(image -> notes.add("storage image " + image.describe()));
      this.storageImages.dropped().forEach(dropped -> notes.add("Dropped " + dropped));
      this.bufferObjects.buffers().forEach(buffer -> notes.add("storage buffer " + buffer.describe()));
      this.bufferObjects.dropped().forEach(dropped -> notes.add("Dropped " + dropped));
      notes.addAll(this.packImages.notes());
      return notes;
   }

   public PackValues.Gaps classify(List<String> unanswered) {
      List<String> engine = new ArrayList<>();
      List<String> pack = new ArrayList<>();
      List<String> nobody = new ArrayList<>();

      for (String name : unanswered) {
         if (this.declared.contains(name)) {
            pack.add(name);
         } else if (UniformGaps.unanswerable(name) != null) {
            nobody.add(name);
         } else {
            engine.add(name);
         }
      }

      return new PackValues.Gaps(List.copyOf(engine), List.copyOf(pack), List.copyOf(nobody));
   }

   public static Map<String, List<String>> standIns(List<String> members) {
      Map<String, List<String>> named = new LinkedHashMap<>();

      for (String member : members) {
         String reason = UniformGaps.standIn(member);
         if (reason != null) {
            named.computeIfAbsent(reason, var0x -> new ArrayList<>()).add(member);
         }
      }

      named.replaceAll((var0x, names) -> List.copyOf(names));
      return Collections.unmodifiableMap(named);
   }

   private void readNoise(ShaderProperties properties, ShaderPackSource source, Map<String, String> defines) {
      String path = properties.noiseTexturePath(defines).orElse(null);
      if (path != null) {
         Optional<Path> file = source.file(path);
         if (file.isEmpty()) {
            this.problems.add("noise image: texture.noise names " + path + " and no such file is in the pack, so the generated field stands in");
         } else {
            try {
               this.noiseImage = NoiseTexture.decode(source.bytes(file.get()));
            } catch (RuntimeException | IOException var7) {
               this.problems.add("noise image " + path + ": " + var7.getMessage() + ", so the generated field stands in");
            }
         }
      }
   }

   private void declare(ShaderProperties properties, Map<String, String> defines) {
      CustomUniforms.Builder builder = CustomUniforms.builder();

      for (ShaderProperties.CustomUniform line : properties.customUniforms(defines)) {
         this.declared.add(line.name());
         builder.declare(line.name(), line.type(), line.expression(), line.exposed());
      }

      this.customs = builder.build(UniformCatalog.engine(), this.problems);
      this.catalog = this.customs.layerOn(UniformCatalog.engine());
      this.geometry = this.customs.layerOn(UniformCatalog.geometry());
      this.shadowGeometry = this.customs.layerOn(UniformCatalog.shadowGeometry());
   }

   public record Gaps(List<String> engine, List<String> pack, List<String> nobody) {
   }
}
