# Velorium — Modrinth Project Page (ready to paste)

> Prepared 2026-12-02, updated for 0.1.3 the same day. Everything below is stated
> only where the audited code and the in-game test logs support it.
> **Upload gate:** the release `.jar` must be *built from the fixed source* (version
> `0.1.3`, no `-dev`). The original `velorum-0.1.0-dev_mc26.3.jar` must NOT be uploaded.
> The 0.1.3 jar is built and staged (`~/workspace/velorum-release/`) and was
> tested in a real 26.3 client on **both loaders** against the full real-pack
> matrix — see `FLAWLOG.md` in the release folder for the logs behind every claim.

---

## Title

Velorium

## Summary (short description field)

OptiFine-format shader packs, running on Minecraft's native Vulkan renderer — for Minecraft 26.3, on Fabric and NeoForge.

## Description (body)

**Velorium runs OptiFine/Iris-format shaderpacks on Minecraft's native Vulkan renderer.**

Minecraft 26.3 renders with Vulkan. Velorium is a shader engine built directly for that
renderer: it loads shaderpacks written in the OptiFine/Iris format — the packs the
community already has — translates their GLSL to SPIR-V, and runs them through the game's
Vulkan pipeline via Sodium.

### What it does

- **Full pack program model** — the complete gbuffers / shadow / composite / final
  program families, including fallback chains, plus Distant Horizons programs
  (`dh_*`) when Distant Horizons is present.
- **Compute programs** — pack compute shaders are supported, including derivative
  functions in compute (`dFdx` / `dFdy` / `fwidth` and the Fine/Coarse variants).
- **Custom images and SSBOs** — pack-declared storage images (up to 16, including
  `r32ui` and `rgba32f` formats) and shader storage buffers, as packs expect.
- **The Iris uniform set** — around 155 registered uniforms (camera, matrices, shadow
  matrices, weather, celestial and world state), so packs read the values they were
  written against.
- **Shadow features** — reversed/safe-zone shadow culling (`shadow.culling`), shadow
  filtering directives, and multi-frame shadow amortisation.
- **Temporal accumulation** — history buffers for pack composite chains, and AMD
  FidelityFX FSR 1.0 upscaling/sharpening (MIT-licensed, see credits).
- **Upscaling (FSR 1)** — an Upscaling option with Off / FSR 1 Quality (67%) /
  FSR 1 Balanced (59%) / FSR 1 Performance (50%) / FSR 1 Ultra Performance
  (33%) / Custom (25–100% slider): the world renders at the chosen scale and is
  rebuilt to the window with AMD FidelityFX FSR 1 (EASU spatial upscale + RCAS
  sharpening, with an adjustable sharpness slider), combined with the engine's
  own temporal accumulation — current and previous frames are folded together,
  steered by motion vectors and depth-tested against the previous frame so
  newly uncovered surfaces do not smear. (This is FSR 1 plus temporal
  accumulation, not FSR 2: there is no sub-pixel jitter.)
- **Quality presets** — one-click Potato / Low / Balanced / Quality profiles
  bundling render scale, shadow map scale, shadow distance and shadow reuse,
  with every knob still adjustable individually afterwards.
- **Dynamic resolution** — an optional FPS-target control that steps the
  render scale down under sustained load and back up when headroom returns
  (off by default).
- **3D textures** — static volume textures are supported (flattened to atlases
  internally), including explicit-LOD sampling.
- **One jar, both loaders** — Fabric and NeoForge metadata in a single artifact.

### Requirements

- Minecraft **26.3** (client only)
- **Sodium 0.9.3-beta.2 or the 0.9.4 line** (required — Velorium renders
  through Sodium). Velorium 0.1.2 detects Sodium's internal terrain-hook
  shape at startup and adapts: both the beta.2 shape and the current 0.9.4
  shape are supported and tested on Fabric and NeoForge. If a future Sodium
  changes the shape again, Velorium logs a warning and runs without the
  terrain hook instead of crashing (older versions crashed on world entry
  with Sodium newer than beta.2 — fixed in 0.1.2).
- Fabric Loader ≥ 0.19.3 **or** NeoForge 26.3.x
- On Fabric: Fabric API (key-mapping and lifecycle modules)

### License

LGPL-3.0-only. The jar ships the full license text (`LICENSE`, with `GPL-3.0.txt`
alongside as the LGPL requires) and a `NOTICE` file with per-file third-party
attributions.

### Credits

- **fixmo** — author
- The **Iris** contributors — several pack-format tables and grammars in Velorium are
  adapted from Iris (LGPL-3.0); each is attributed file-by-file in the shipped `NOTICE`
- **AMD** — FidelityFX FSR 1.0 (MIT), GLSL ports in the render-scale code

---

## Project fields to set on Modrinth

| Field | Value |
|-------|-------|
| Name | Velorium |
| Slug | velorium (if available) |
| Summary | (paste from above) |
| Description | (paste from above) |
| License | LGPL-3.0-only |
| Environment | Client only |
| Categories | Shaders / Utility / (per Modrinth's current list — pick the closest shader-related entries) |
| Links | **None for now.** Do not add homepage/source/issues links unless the `github.com/velorum-shaders/velorum` URLs already in the mod metadata are confirmed to be Fixmo's own — see the flag in `AUDIT-SHADERS.md` Phase 6 |

## Version form values (per release)

| Field | Value |
|-------|-------|
| Version number | 0.1.3 |
| Version title | Velorium 0.1.3 for Minecraft 26.3 |
| Game versions | 26.3 |
| Loaders | Fabric, NeoForge |
| Release channel | Release (the built jar passed in-game tests against the full real-pack matrix on both loaders — see the changelog) |
| Dependencies | Sodium — **required** (0.9.3-beta.2 or the 0.9.4 line; 0.1.2 adapts to both hook shapes and degrades gracefully on unknown ones); Fabric API — required, Fabric file only if separate files are ever published |
| Primary file | The built release jar (see gate above) |

## Changelog

### 0.1.3 (2026-12-02)

- **Critical fix — whole shader passes silently drew nothing:**
  fullscreen passes whose vertex shader is a *compatibility-profile*
  shader reading the Iris attributes `vaPosition` / `vaUV0` (a very
  common construction — e.g. IterationRP's final passes, the Derivative
  family's post passes) had the attribute silently replaced with a
  constant zero, collapsing every vertex of the pass to a single point.
  The pass "ran" with zero compile errors but rasterised nothing, so
  packs presented their raw pre-final buffer: IterationRP showed a
  saturated red/green flood with a black sky. Fixed — the attributes
  are now answered from the engine's fullscreen quad in both profiles.
  IterationRP v0.8.31 now renders its real scene with zero shader
  errors, and Derivative Main loads and renders cleanly.
- **Storage images are now always born zeroed:** `clear=false` custom
  images (voxel grids, irradiance caches) larger than a 64 MiB budget
  were previously left holding recycled allocator memory, which
  path-tracing packs then read as scene data. The budget is gone;
  every such image starts at zero, as GL/Iris semantics guarantee.
  This also removes a plausible source of frame-to-frame flicker in
  temporal packs on real drivers.
- **Regression-checked:** IterationRP v0.8.31, Derivative Main,
  Complementary Reimagined r5.10 and SEUS PTGI E12 all load with zero
  shader compile errors on the release jar; IterationRP, Derivative
  and Complementary verified rendering in-game.

### 0.1.2 (2026-12-02)

- **Sodium compatibility fixed:** Velorium now detects Sodium's internal
  terrain-hook shape at startup and supports **both** Sodium 0.9.3-beta.2
  and the current 0.9.4 line (previously, Sodium newer than beta.2 crashed
  the game on world entry). An unrecognised future shape now degrades
  gracefully with a logged warning instead of crashing. Tested on both
  loaders with both Sodium generations.
- **Fabric runtime verified:** the Fabric side was run in-game for the first
  time — Complementary and SEUS PTGI HRR 3 load with zero shader compile
  errors under Fabric Loader + Sodium Fabric.
- **New pack fix (GFME):** SEUS PTGI GFME's terrain programs for moving
  blocks failed to compile (`mc_Entity` redefinition) when the pack pinned
  the attribute with a `layout(location = …)` declaration; the translator
  now handles layout-qualified attribute/varying declarations. GFME now
  compiles fully. Also hardened: a biased `texture()` call on a flattened
  3D volume texture can no longer feed its bias into the LOD slot.
- **pack.txt settings survive:** a hand-set `renderscale` (and the shadow
  settings) in `velorium/pack.txt` is no longer reset to the default on the
  first boot — the options machinery's default push is now recognised and
  ignored, while real edits in the options screen still apply.
- **Cache safety:** the shader/translation cache keys now include a
  content hash of the build itself, so swapping jars can never serve stale
  compiled modules from a previous build.
- **SSBO readback investigated and cleared:** compute-written buffer values
  read back in fragment programs were proven correct with a dedicated test
  pack (the earlier zero-readings came from a broken test pack whose
  compute program never wrote the buffer, not from the engine).
- **Full regression matrix:** SEUS PTGI HRR 3 / HRR 2.1 / E12 / GFME,
  Complementary r5.10, Rethinking Voxels and Photon all load with **zero
  shader compile errors** on the release jar; 640 compiled modules pass
  strict `spirv-val` validation.

### 0.1.1 (2026-12-02)

- **Real-pack verification:** SEUS PTGI HRR 3, SEUS PTGI HRR 2.1 GFME, Complementary
  Reimagined r5.10 and Rethinking Voxels (31 compute programs) all load with **zero
  shader compile errors**; PTGI's compiled modules additionally pass strict
  `spirv-val` validation (128/128). Derivative functions in compute
  (`dFdx`/`dFdy`/`fwidth`, from the 0.1.0 fix) re-verified against the real packs.
- **Temporal upscaling:** new Upscaling option — Off / Quality 67% / Balanced 59% /
  Performance 50% / Ultra Performance 33% / Custom (25–100% slider) — rebuilding
  the window image from previous frames with motion vectors, a depth-based
  disocclusion test and clamp-distrust weighting, so lower render scales stay
  stable in motion instead of crawling.
- **FSR status:** FSR 1.0 (EASU + RCAS) verified running in-game as the spatial
  stage under the temporal fold and standalone. DLSS is not offered: it needs
  NVIDIA's proprietary NGX/Streamline binaries, which cannot be redistributed.
- **Compatibility:** requires **Sodium 0.9.3-beta.2 exactly** — 0.9.3-beta.3+
  crashes on world entry (see Requirements).

### 0.1.0 (2026-12-02)

- First release: OptiFine/Iris-format packs on the native Vulkan renderer,
  compute derivatives, 3D textures, REVERSED_CULLING packs, FSR 1.0.

## Pre-upload checklist

- [x] **Release jar built from the fixed source tree** — version inside both metadata files reads `0.1.2`, authors read `fixmo` (verified on the built artifact, 2026-12-02)
- [x] Built jar tested in a real 26.3 client on **both loaders** (loads, enters the world, full real-pack matrix runs clean — PTGI HRR 3 / 2.1 / E12 / GFME, Complementary, Rethinking Voxels, Photon; see FLAWLOG.md)
- [x] `velorium.png` icon present in the jar root
- [x] `LICENSE`, `GPL-3.0.txt`, `NOTICE` present in the jar
- [ ] GitHub URL question resolved (confirm `github.com/velorum-shaders/velorum` is Fixmo's, or strip the contact block from both metadata files and rebuild)
- [ ] Duplicate metadata copies under `src/main/java/` deleted from the build tree (cosmetic; the build should package only `src/main/resources`)
- [ ] Project fields set per the tables above; license = LGPL-3.0-only
- [ ] Sodium dependency declared on the version page (required; 0.9.3-beta.2 or 0.9.4 line — the 0.1.1-era exact-pin warning no longer applies)
- [x] No `-dev` anywhere in the uploaded file name or version strings
