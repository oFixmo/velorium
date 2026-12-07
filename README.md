# Velorium

**Velorium runs OptiFine/Iris-format shaderpacks on Minecraft's native Vulkan renderer.**

Minecraft 26.3 renders with Vulkan. Velorium is a shader engine built directly for
that renderer: it loads shaderpacks written in the OptiFine/Iris format — the packs
the community already has — translates their GLSL to SPIR-V, and runs them through
the game's Vulkan pipeline via Sodium. One jar works on both Fabric and NeoForge.

Supports Minecraft 26.3 and 26.2.

![Velorium showcase](media/showcase.gif)



- **Author:** fixmo
- **License:** All Rights Reserved (ARR) (see `LICENSE`; third-party attributions in `NOTICE`)
- **Minecraft:** 26.3 (client only)

## What it does

- **Full pack program model** — the complete gbuffers / shadow / composite / final
  program families, including fallback chains, plus Distant Horizons programs
  (`dh_*`) when Distant Horizons is present.
- **Compute programs** — pack compute shaders are supported, including derivative
  functions in compute (`dFdx` / `dFdy` / `fwidth` and the Fine/Coarse variants).
- **Custom images and SSBOs** — pack-declared storage images (up to 16, including
  `r32ui` and `rgba32f` formats) and shader storage buffers, as packs expect.
- **The Iris uniform set** — around 155 registered uniforms (camera, matrices,
  shadow matrices, weather, celestial and world state), so packs read the values
  they were written against.
- **Shadow features** — reversed/safe-zone shadow culling (`shadow.culling`),
  shadow filtering directives, and multi-frame shadow amortisation.
- **Temporal accumulation and upscaling** — history buffers for pack composite
  chains; AMD FidelityFX FSR 1.0 upscaling/sharpening (MIT, see credits); and a
  temporal Upscaling option — Off / Quality (67%) / Balanced (59%) / Performance
  (50%) / Ultra Performance (33%) / Custom (25–100% slider) — that rebuilds the
  window image from current and previous frames using motion vectors and a
  depth-based disocclusion test. (An FSR 2-class temporal reconstruction built on
  the engine's own accumulation — not AMD's FSR 2 shader set; no sub-pixel jitter.)
- **3D textures** — static volume textures are supported (flattened to atlases
  internally), including explicit-LOD sampling.

## Requirements

- Minecraft **26.3** (client only)
- **Sodium 0.9.3-beta.2 or the 0.9.4 line** (required — Velorium renders through
  Sodium; both hook shapes are detected at startup and supported, and an
  unrecognised future shape degrades gracefully with a logged warning)
- Fabric Loader ≥ 0.19.3 **or** NeoForge 26.3.x
- On Fabric: Fabric API (key-mapping and lifecycle modules)

## Status — 0.2.6 (2026-12-06)

Velorium is in active development. Current state, stated plainly:

- **0.2.5 (crash fix):** with Iris 1.12 installed, the game crashed on load —
  Sodium reported "Multiple overlays for option
  'sodium:quality.filtering_mode'! Sources: iris and velorium" (FLAWLOG
  item 41). Sodium allows exactly one overlay per option; Iris 1.12 began
  overlaying the same filtering option Velorium overlays, and on the
  Vulkan-native game both registered (Velorium's old gate only skipped when
  Iris was the drawing backend; here Iris is installed but inert). The
  FILTERING overlay is now registered only when the Iris jar is absent
  (classpath probe, `IrisBeside`); when Iris is present, its overlay — with
  an identical policy — stands for both. FILTERING is the only option
  Velorium overlays; every other Velorium setting is its own `velorium:*`
  option. Rig-verified: the exact crash reproduced on 0.2.4 with Iris
  1.12.3 in the mod set, and 0.2.5 loads clean with that set. No rendering
  changes.
- **0.2.4:** FSR upscaling now has an explicit on/off toggle in the settings
  (config key `fsr`), and it is **off by default**. Off means the FSR 1
  EASU + RCAS passes are bypassed (plain bilinear upscale; the sharpening
  slider is greyed out); on restores the exact 0.2.3 upscaling behaviour.
  The change applies on the next frame. The End temporal-fold profile stays
  at the 0.2.3 values — a stronger experimental damping (0.2.4-EXP) was
  tested on a real PC and gave 0% improvement, so it was rejected; the
  iterationT End shimmer remains open (see Still open).
- **0.2.3 (maintenance):** entities no longer render as pure-black silhouettes
  under Derivative (FLAWLOG item 37). Derivative's own entity shader fails to
  compile under the pack's default settings (a pack bug); the content the game
  draws as a fallback reached the chain's colour buffer without its lighting
  companions, so the deferred pass shaded it black. The new `FallbackFrame`
  path snapshots the game's drawn colour when any geometry program of a chain
  is refused and composites it over the finished frame, so refused content
  keeps the game's own lighting. Chains whose programs compile are
  bit-identical — the path never activates for them. Rig-verified with
  Derivative on its default settings; E12, iterationT and Complementary
  unaffected. This build also carries the two temporal changes from the
  experimental 0.2.2 build: the temporal-fold history resets on dimension
  change, and the fold damps more strongly in the End when enabled. That
  damping does **not** fix the iterationT End shimmer (see Still open).
- **0.2.1 (maintenance):** a Vulkan synchronisation gap fixed — the pass-close
  barrier for substituted passes now includes the shader storage-buffer access
  classes, matching the engine's compute-pass barriers. Hardens rendering for
  packs that use storage buffers. No other rendering changes.
- **0.2.0 (performance):** FSR 1 upscaling completed (RCAS sharpness slider,
  honestly named presets), one-click quality presets
  (Potato / Low / Balanced / Quality), dynamic resolution scaling with an FPS
  target, and a memory diet on the Potato preset.
- **Fixed in 0.1.9 (GI-CHECKER-1):** a stale `texture.deferred.colortex0` directive in SEUS PTGI E12's settings claimed the terrain-colour buffer for a caustics texture, so the deferred lighting passes multiplied all light by a dark-blue caustics sprite sheet instead of terrain albedo — the checkerboard / crushed-terrain defect. One engine-side fix in the sampler planning; rig-verified terrain luminance ~90–93 (was 28–35 crushed; healthy band 80–110), no checkerboard, no regressions across Derivative, Complementary, HRR and IterationRP.
- **Fixed in 0.1.4 (SODIUM-CAMSUB-1):** the Sodium terrain-vertex reconstruction
  was missing Sodium's fractional camera offset, so pack terrain vertices could
  sit up to one block away from where packs compute them. For SEUS PTGI's
  voxeliser — which rejects any vertex not landing on an exact block corner —
  that discarded all voxelisation at most camera positions. The offset is now
  subtracted in the vertex prologue, and PTGI's voxel volume verifiably contains
  the real scene geometry. The same fix covers the PTGI HRR packs' voxelisation.
- **Fixed in 0.1.3:** compatibility-profile fullscreen passes (e.g. IterationRP's
  final passes, the Derivative family's post passes) silently rasterised zero
  fragments; IterationRP now renders its real scene, and storage images are
  always born zeroed.
- **Still open:** the 0.1.9 checkerboard fix is verified on the test rig, but
  SEUS PTGI E12 is **not** claimed working on real hardware until it is
  confirmed on a real PC. Top open items: distant grass rendering the melon
  texture past ~28 blocks (Derivative + the Velorium Path Tracing resource
  pack), temporal shimmer on End stone under iterationT while moving in the
  End, and a night-rendering glitch that has not yet been reproduced on the
  test rig.
- Real-pack regression is run on every release jar; see `FLAWLOG.md` for the
  full defect log with evidence and `RELEASE-NOTES.md` for per-version detail.

## Building

The Gradle scaffold is in the repo root (`build.gradle` documents the exact
steps in its header): fetch the Minecraft 26.3 client + libraries, run the
NeoForge installer once for the patched client jar, then `gradle build`.
Three source sets (common / fabric / neoforge) are required because NeoForge's
patch changes client APIs the common code implements in vanilla form. The
Minecraft 26.2 (Fabric) port lives in `src/mc262/` — the delta tree that is
mapped over the 26.3 sources by `src/mc262/map.py`. Four PNG assets are not
in this snapshot (the push tool accepts text only); they are in the release
jars and source zips.

## Documentation

- `FLAWLOG.md` — every defect found, its mechanism, and the evidence for each fix
- `RELEASE-NOTES.md` — per-version release notes
- `MODRINTH.md` — the Modrinth project page draft

## Credits

- **fixmo** — author
- The **Iris** contributors — several pack-format tables and grammars in Velorium
  are adapted from Iris (LGPL-3.0); each is attributed file-by-file in `NOTICE`
- **AMD** — FidelityFX FSR 1.0 (MIT), GLSL ports in the render-scale code
