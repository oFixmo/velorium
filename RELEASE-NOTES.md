## 0.2.6 — 2026-12-06
Fixed a crash when Polydium is installed: Polydium replays its deferred sky render after Velorium's level pass has closed, and Velorium threw an exception instead of reopening it. Velorium now detects Polydium and resurrects the closed pass for that replay; when Polydium is not installed, behaviour is unchanged. Also corrected the version string in the mod metadata. No other changes from 0.2.5.

# Velorium 0.1.0 — Release Notes

**Mod:** Velorium (renamed from Velorum — see §3) · **Version:** 0.1.0 · **Minecraft:** 26.3 ·
**Author:** fixmo · **License:** LGPL-3.0-only · **Loaders:** Fabric + NeoForge in one jar

## 1. Deliverables (exact filenames for Google Drive)

| File | What it is |
|---|---|
| `velorium-0.1.0_mc26.3.jar` | The release mod jar (1,874,864 bytes, 772 classes — the same class count as the original dev jar). Verified from the built artifact: `fabric.mod.json` id `velorium`, name `Velorium`, version `0.1.0`, authors `["fixmo"]`, license `LGPL-3.0-only`; `neoforge.mods.toml` matches. |
| `velorium-0.1.0-source.zip` | Clean, rebuildable source: the fixed source tree + the Gradle scaffold (`build.gradle`, `settings.gradle`, `gradle.properties`) + the two synthetic test packs under `testpacks/`. No build outputs, no downloaded dependencies, no game jars. |
| `RELEASE-NOTES.md` | This file. |
| `evidence/` | In-game test logs and screenshots cited below. |

## 2. How it was built

The decompiled source (Vineflower reconstruction of `velorum-0.1.0-dev_mc26.3.jar`, proven method-complete against the original: 772/772 classes) was compiled with a purpose-built Gradle 9.3 scaffold on JDK 25. Three source sets were required — a real structural finding, not a preference:

- **common** (446 files) compiles against the *vanilla* 26.3 client jar,
- **fabric** (9 files) against vanilla + Fabric loader 0.20.1 / Fabric API modules,
- **neoforge** (4 files) against the *NeoForge-patched* client jar (NeoForge 26.3.0.75-beta),

because NeoForge's patch changes `RenderPass.setViewport` in a way the common code only implements in vanilla form, while the neoforge module uses `TextureAtlas.getTextures()`, which exists only in the patched jar. Minecraft 26.3 ships with official (Mojang) names, so no mapping layer was needed. Rebuild: see the header of `build.gradle` (fetch the 26.3 client + libraries, run the NeoForge installer once for the patched jar, then `gradle build`).

## 3. Rename: Velorum → Velorium

Applied everywhere: display name, mod id (`velorium`), Java package `dev.velorium`, mixin config names, `assets/velorium/`, config directory, build-identity resource, artifact name. A case-insensitive sweep of the built jar finds **zero** old-name entries. Survivors, each deliberate:

- Five `github.com/velorum-shaders/velorum` URL lines (fabric.mod.json homepage/sources/issues; mods.toml displayURL/issueTrackerURL) — kept because renaming them would invent a repository address. **Fixmo should confirm this repo is his** and update if not.
- Historical filenames in the source zip's docs (`velorum-0.1.0-dev_mc26.3.jar`, the audit's file paths) — they describe the original artifact and were left as history, with a rename note appended.

## 4. Shader-engine fixes from the audit (already in the tree)

- **DERIV-1** — compute-derivative macros (`GL_KHR_compute_shader_derivatives` etc.) were missing from the shader preamble, so packs feature-testing them in compute took the wrong branch.
- **DERIV-2** — compute shaders calling `dFdx`/`dFdy`/`fwidth` failed shaderc compilation; the translator auto-enables the extension. **Completed during this release's in-game testing — see §6.**
- **VOL-1** — `textureLod` was dropped when sampling flattened 3D (volume) textures.
- **PTGI-1** — packs declaring `iris.features.required = REVERSED_CULLING` were refused at load even though reversed culling is implemented.
- **DECOMP-1** — one Vineflower artifact in `KeptPack.java`.

## 5. Compile fixes (decompiler artifacts only — no behaviour changes)

Compilation went 109 unique errors → 3 → 0. All fixes restore what the original bytecode says; none change shader-engine behaviour:

1. `ExprFunctions.java` — **77 sites**: explicit casts to the stareval functional interfaces restored on lambdas/method-refs (SAM types recovered 1:1 from the original jar's invokedynamic descriptors, 77/77 sequence-verified).
2. `BasicFunctionContext.java` — **2 sites**: `(VariableExpression)` casts restored.
3. `(Object)` cast hops restored — **12 sites** across 8 mixin/accessor classes where Vineflower had stripped an intermediate cast.
4. `@Nullable` repositioning — **9 error sites** (5 files): moved onto the inner segment of qualified types.
5. `PackList.java` — illegal import of protected `AbstractSelectionList.Entry` deleted.
6. `SettingsScreen.java` — one `(GuiEventListener)` cast removed (broke a generic bound).
7. `ShadowTargets.java` — explicit `<Vector4fc>` stream type witness added.
8. `VaryingSplit.java` — one lambda captured the wrong loop variable (`split` → `splitx`).
9. `PbrAtlas.java` — final-copy variable for two lambda captures.
10. Metadata layout — 30 duplicate non-Java files removed from `src/main/java/`; `neoforge.mods.toml` moved to `src/main/resources/META-INF/`.
11. Build-identity stamp — `velorium-build-identity` content changed from the dev value `5bb921b.dirty` to `0.1.0` (deliberate release-metadata change).

## 6. ⚠ Behaviour fix made during this release: DERIV-2 completed

The in-game test (§7) proved the audit's DERIV-2 fix was **incomplete**: the translator enabled `GL_KHR_compute_shader_derivatives`, but shaderc also requires the shader to declare a derivative-group layout — `layout(derivative_group_quadsKHR) in;` — which GL-era packs never write (GL does not ask for one). Every compute `dFdx` therefore still failed in-game with:

```
error: 'dFdx' : requires a derivative_group_quads* or derivative_group_linear* layout qualifier
error: 'GL_KHR_compute_shader_derivatives' : requires one of derivative_group_quadsKHR or derivative_group_linearKHR layout qualifiers
```

Fix (2 files, ~35 lines): `GlslTranslator.enableComputeDerivatives()` now also records when the extension ends up enabled for a compute shader whose source declares no derivative group of its own, and `Emitter.header()` emits `layout(derivative_group_quadsKHR) in;` in that case (quad group = the 2×2 semantics fragment-style derivative code expects). This is a shader-engine behaviour change beyond compilation, flagged here per the release rules; it only affects compute shaders that use derivatives, and only by making them compile as the audit intended. After the fix, the same pack compiles clean and dispatches (evidence: `evidence/client-deriv-probe.log` — "Compiled compute composite_a", and the only remaining shaderc error is the deliberate macro probe described in §7).

## 7. In-game proof (Stage 2)

Environment: genuine Minecraft 26.3 client under Xvfb on this VM, **NeoForge 26.3.0.75-beta**, software Vulkan (lavapipe, ~5–7 fps — loading/rendering without errors is the proof bar). Singleplayer world (see §8 for multiplayer). The FML early window was disabled via the supported `earlyWindowControl = false` config because its SDL render backend cannot initialise on this VM.

**Required pairing — read this:** the mod was built against **Sodium 0.9.3-beta.2**. In Sodium 0.9.3-beta.3 and later (incl. 0.9.4-beta.2), Sodium changed `ShaderChunkRenderer.begin(...)` from `(pass, fog, sampler, stage)` to `(pass, stage)`, and Velorium's mixin — byte-identical in the original dev jar, verified by `javap` — no longer applies and the game crashes on world entry. This skew is inherited from the original build, not introduced by the rebuild; the release was tested with Sodium **mc26.3-0.9.3-beta.2** (both loaders' builds of that version carry the matching signature). Supporting newer Sodium needs the mixin handler adapted upstream.

Tests run (synthetic packs in the source zip under `testpacks/`):

- **Compute derivatives (DERIV-1 + DERIV-2)** — `VeloriumTestDeriv`: `composite_a.csh` calls `dFdx`/`dFdy`/`fwidth` in compute with no `#extension` declared → compiles and dispatches ("Compiled compute composite_a", "Dispatched 2 compute pass(es) at composite"). A mirror probe `composite_b.csh` puts an undefined function call *inside* `#ifdef GL_KHR_compute_shader_derivatives`: it fails with exactly that call unresolved, proving the macro is defined for compute shaders (DERIV-1). Before the §6 fix, `composite_a` produced the layout-qualifier errors quoted there.
- **PTGI-style pack (PTGI-1 + VOL-1)** — `VeloriumTestPTGI`: declares `iris.features.required = REVERSED_CULLING`, `shadow.culling = reversed`, a `TEXTURE_3D` raw texture sampled with `textureLod`, plus shadow/gbuffers/composite/final programs. **The pack loads (pre-fix it was refused), compiles with zero shaderc errors, and renders the world** (18 render passes on its first full frame; `evidence/client-ptgi.log`, `evidence/shot-ptgi-world.png`). A real SEUS PTGI HRR build was **not** obtainable in this environment; this synthetic PTGI-style pack is the substitution, stated plainly. VOL-1's primary proof remains the audit's translator harness; in-game, the volume texture + `textureLod` compile and run without errors.
- The world visibly renders through the pack pipeline in the screenshots (terrain, foliage, entities, HUD). The test world's saved player position is lethal, so the screenshots show the death screen over a correctly rendered world.

## 8. What remains unproven / open observations (honest list)

- **Fabric runtime not exercised in-game.** The jar's Fabric side is compile-verified and shares the common engine; the in-game runs used NeoForge (one loader run is what this VM's time budget allowed). 
- **Multiplayer join to a vanilla server failed in this VM** (client closed "during protocol change", server logged nothing) with the NeoForge client; singleplayer was used instead. Not tested against a NeoForge server. The same client build joins its integrated server normally.
- **Compute→fragment SSBO readback:** in the deriv pack, values written by a *compute* program were not visible to the composite fragment program, while fragment→fragment SSBO sharing across programs works (A/B evidence: `evidence/shot-ssbo-ab-test.png` — bottom-right square green = final read composite's fragment-written buffer; top-left red = compute-written buffer read as zeros). The compute programs compile and dispatch; the data path is engine-internal and **identical in the original dev jar** (none of that code was touched by the audit fixes or the rebuild). Flagged for Fixmo's attention as a possible engine bug affecting packs that pass data from compute to fragment via `bufferObject`.
- **Sodium ≥ 0.9.3-beta.3 incompatibility** — see §7. Inherited from the original build.
- The engine's translation/module caches are keyed by mod version (`0.1.0`); during development, stale translations can survive a jar swap until the cache under `velorium/` is cleared. Fresh installs are unaffected.
- SEUS PTGI HRR (the real pack) remains untested — see §7 substitution note.

## 9. Provenance

Source reconstructed from Fixmo's own `velorum-0.1.0-dev_mc26.3.jar` with Vineflower; audit in `AUDIT-SHADERS.md` (in the velorum-src workspace, with a rename note and a DERIV-2-completion addendum). No code was taken from any other mod.

---

## 10. Addendum — 0.1.1 (2026-12-02, later the same day)

Fixmo user-tested 0.1.0 on his own PC/GPU and reported SEUS PTGI and derivative
shaders still not working. 0.1.1 is the response; the full record is
`FIXLOG-PTGI.md` in this folder. Summary:

- **The real packs were obtained and tested** (the §7/§8 substitution is
  retired): SEUS PTGI HRR 3, SEUS PTGI HRR 2.1 GFME 1.22, SEUS PTGI E12,
  Complementary Reimagined r5.10, Rethinking Voxels beta9 — exact sources and
  hashes in the FIXLOG. On the reference rig (NeoForge 26.3.0.75-beta +
  **Sodium 0.9.3-beta.2** + lavapipe) every pack compiles with **zero shaderc
  errors**, and PTGI's modules pass strict `spirv-val` validation (128/128).
  No translator fix was needed; the 0.1.0 derivative/PTGI fixes hold against
  the real packs. What this VM still cannot exercise is a real GPU driver —
  if the failure persists on Fixmo's machine with Sodium 0.9.3-beta.2
  confirmed, the next suspects are the §8 items (notably the compute→fragment
  SSBO readback, which can make PTGI-class packs render wrong while compiling
  clean) and the Fabric runtime, which remains untested in-game.
- **Temporal upscaling added** (Fixmo's change order): Upscaling option —
  Off / Quality 67% / Balanced 59% / Performance 50% / Ultra Performance 33% /
  Custom (25–100% slider), persisted in `velorium/upscaling.txt`. The temporal
  fold gained a depth-based disocclusion test and clamp-distrust weighting.
  Proven in-game at Quality (world renders at 857x482) and Performance
  (640x360) with the fold armed — logs and Native/Quality/Performance
  screenshots in `evidence/`. It is an FSR 2-class reconstruction on the
  engine's own accumulation, **not** stock FSR 2 (no sub-pixel jitter, no
  reactive mask, camera-only motion vectors) — the FIXLOG lists the exact
  differences. FSR 1.0 remains the spatial stage and is verified in-game.
  DLSS is not offered (NVIDIA's proprietary NGX/Streamline binaries cannot be
  redistributed).
- **Pairing (repeated from §7 because it decides whether the mod "works"):**
  Sodium **0.9.3-beta.2 exactly**. Sodium ≥ 0.9.3-beta.3 crashes world entry.
- Artifact: `velorium-0.1.1_mc26.3.jar` (774 classes; Modrinth readiness pass
  on the built jar is recorded in the FIXLOG — all checks green). Source:
  `velorium-0.1.1-source.zip`.

## 11. Addendum — 0.1.2 (2026-12-02, flaw-removal pass)

Fixmo's order: "recheck and remove all flaws in velorium". The full record is
`FLAWLOG.md` in this folder; every register item is fixed, proven not-a-flaw,
or documented with evidence. Summary:

- **Sodium pairing restriction LIFTED.** The §10 warning is retired: 0.1.2
  detects Sodium's terrain-hook shape at startup and works on **both**
  Sodium 0.9.3-beta.2 and the 0.9.4 line, on both loaders (the beta.2-only
  crash was reproduced on 0.1.1 + 0.9.4-beta.1 first, then fixed). An
  unknown future Sodium shape degrades gracefully with a logged warning
  instead of crashing.
- **The §10 prime suspect is cleared.** The compute→fragment SSBO readback
  was proven correct with a dedicated A/B test pack on both Sodium
  generations; the original zero-readings came from the old test pack never
  writing the buffer. All engine barrier masks were also audited against
  LWJGL's sync2 constants — correct.
- **Fabric runtime tested in-game for the first time:** Complementary and
  PTGI HRR 3, zero shader errors, world joined, screenshots in
  `evidence/0.1.2/`.
- **New latent flaw found by the sweep and fixed (ATTR-1):** GFME's moving-
  block terrain failed to compile (`mc_Entity` redefinition) because the
  pack declares the attribute with a `layout(location = …)` prefix the
  translator's declaration parser rejected. Fixed; GFME compiles fully.
  (The failure also existed on 0.1.1 — the FIXLOG's GFME result was scoped
  to the foreground compile set.) Plus a hardening fix (VOL-2) for biased
  `texture()` on flattened volume textures.
- **pack.txt renderscale quirk fixed:** hand-set values are no longer reset
  to 100 by the options machinery's first-boot default push; the push is
  recognised and refused, real options-screen edits still apply.
- **Cache staleness fixed:** cache keys/editions now derive from a SHA-256
  content hash of the compiled classes, so a swapped jar can never be
  served stale modules.
- **Upscaling jitter assessed, not added:** the fold/vector side is
  jitter-ready, but there is no single projection choke point shared by
  Sodium terrain, vanilla entities, the pack gbuffers and the vector pass —
  a half-jittered frame would be worse than none. FLAWLOG §5 has the full
  reasoning.
- **Regression gate:** the full real-pack matrix (PTGI HRR 3 / HRR 2.1 /
  E12 / GFME, Complementary, Rethinking Voxels, Photon) compiles with zero
  shader errors on the shipped jar across NeoForge+beta.2, NeoForge+0.9.4
  and Fabric+0.9.4; `spirv-val` passes 640/640 cached modules; upscaling
  Quality (857×482) and Performance (640×360) re-verified.
- Artifact: `velorium-0.1.2_mc26.3.jar` (777 classes, build identity
  `0.1.2+b44a281715189fc5`). Source: `velorium-0.1.2-source.zip`.
- Still owed (unchanged): Fixmo's `latest.log` + loader/Sodium versions
  from his PC — with the readback cleared and the Sodium crash class
  removed, that log is the next evidence if PTGI still misbehaves for him.

## 12. Addendum — 0.1.3 (2026-12-02, user-reported failures pass)

Fixmo tested 0.1.2 on his own PC (RTX 5070) and reported: SEUS PTGI HRR
flickers; "Derivatives 25.1.0" fails to load its shaders; IterationRP
shows red/green blocks and a black sky; and the official SEUS PTGI E12
does not work. Full record: `FLAWLOG.md` items 8–12 in this folder.

- **Root cause found and fixed (COMPAT-FS-1).** Fullscreen passes whose
  vertex shader is a *compatibility-profile* shader reading the Iris
  attributes `vaPosition`/`vaUV0` had the attribute silently replaced
  with constant zero — every vertex collapsed to one clip-space point,
  so the pass rasterised nothing while logging no error. IterationRP's
  two final passes are exactly this shape, which is why the screen
  showed its raw pre-final buffer (red/green flood, black sky). The
  attribute answering is no longer profile-gated. **Proof:**
  IterationRP v0.8.31 renders its real scene on 0.1.3, zero shader
  errors (screenshots in `evidence/0.1.3/`).
- **Storage images always born zeroed (IMG-BIRTH-1).** A 64 MiB budget
  meant large `clear=false` voxel/irradiance volumes started life
  holding recycled allocator memory that path-tracing passes read as
  scene data. Budget removed. (Real defect, but proven *not* to be the
  IterationRP cause; it is a plausible contributor to the HRR flicker
  on real drivers — confidence stated honestly in the FLAWLOG.)
- **Derivative 25.1.0 could not be obtained** — the pack was removed
  from Modrinth/CurseForge/PlanetMinecraft and every avenue was tried
  and documented (FLAWLOG item 11). The family's closest genuine file,
  Derivative Main d24.4.4 (Wayback Machine archive of the deleted
  Modrinth CDN object, sha256 recorded in the FLAWLOG), **loads with
  zero errors and renders** on 0.1.3. If Fixmo supplies his 25.1.0
  copy it can be verified directly.
- **PTGI E12 — honest status.** It compiles and runs end-to-end with
  zero errors, but visible path-traced output was **not** demonstrated
  in the rig (near-black cave frame; per-feature verdict table in
  FLAWLOG item 12). E12 does not use the fixed defect (it uses legacy
  `ftransform()` built-ins), so its PC failure is a separate, still
  undiagnosed mechanism. "PTGI works" is not claimed.
- **PTGI HRR flicker — honest status.** Not reproducible on lavapipe;
  the audited suspects (shadow amortisation, copy-back, compute
  barriers, birth state) are cleared with evidence, and IMG-BIRTH-1 is
  the one fixed defect that plausibly feeds it on a real driver. The
  rig's lavapipe now also dies natively under HRR 3 before sustained
  frames can be captured.
- **Still owed from Fixmo:** his `latest.log` + loader/Sodium versions
  — the deciding evidence if Symptoms 1 or 4 persist on his PC.
- Deliverables: `velorium-0.1.3_mc26.3.jar` (build identity
  `0.1.3+5e3179dcc0dc8d44`, 777 classes) and `velorium-0.1.3-source.zip`,
  staged in this folder. Not uploaded anywhere — the parent agent
  delivers.

## 13. Addendum — 0.1.4 (2026-12-03, partial delivery per Fixmo's "do it partially to do fast")

- **One engine defect fixed and verified — SODIUM-CAMSUB-1**
  (FLAWLOG item 13). Velorium's Sodium terrain-vertex reconstruction
  was missing Sodium's fractional camera offset (`− u_CameraOffset`),
  so every pack terrain vertex sat up to one block away from where
  packs compute it should be (error = the camera position's
  fractional part, per axis). For SEUS PTGI's voxeliser — which
  rejects any vertex not landing on an exact block corner — that
  discarded **all** voxelisation at most camera positions: the PTGI
  volume was empty and there was nothing to path-trace, on any
  driver. The fix adds the `of_CameraSubPos` built-in uniform and
  subtracts it in the vertex prologue. Verified in the rig: the E12
  volume map went from all-black (0.1.3) to the test room's exact
  geometry — floor, walls, ceiling in their correct slices
  (`evidence/0.1.4/e12-volume-map-fixed.png`). The same fix covers
  the PTGI HRR packs' voxelisation.
- **E12 is still not fully lit — stated plainly.** The tracer now
  runs on a real volume and its raw output is structurally correct,
  but its returned radiance is ~1000× below the scale `deferred10`
  expects, so the presented room is still near-black (improved:
  region mean 2.2 → 3.9). The fault is localized to the trace's
  returned values, upstream of the filter cascade and the final
  combine; full mechanism and probe evidence in FLAWLOG item 14.
  This is the first job of 0.1.5, together with the HRR flicker
  frame-sequence hunt.
- **Scoped regression on this jar:** E12 (above), IterationRP
  renders bright and coherent (`evidence/0.1.4/`), Complementary
  inconclusive in the rig (client process died silently twice
  mid-compile; no crash artefacts — environment, recorded honestly
  in FLAWLOG's 0.1.4 regression gate).
- Deliverables: `velorium-0.1.4_mc26.3.jar` (build identity
  `0.1.4+1b8abcecceb5c921`, 777 classes) and
  `velorium-0.1.4-source.zip`, staged in this folder. Not uploaded
  anywhere — the parent agent delivers.

## 14. Addendum — 0.1.5 → 0.2.1 (2026-12-03 → 2026-12-05, summary)

Per-version detail lives in `FLAWLOG.md` (items 13–35) and the Modrinth
changelogs; this addendum is the compressed record.

- **0.1.5–0.1.7:** Sodium camera-convention adaptation (the engine reads the
  running Sodium's own chunk shader and adapts — the movement snap-back on
  Sodium 0.9.3-beta.1 is gone), standard-uniform injection (fixed Derivative's
  deferred chain), and a GLSL reserved-word fix (fixed Eclipse's load).
- **0.1.8:** a no-`#version` shader file crashed the translation cache; fixed.
- **0.1.9:** the checkerboard / crushed-terrain defect in SEUS PTGI E12 was
  root-caused to a stale `texture.deferred.colortex0` directive in the pack's
  own settings claiming the terrain-colour buffer for a caustics texture; the
  engine-side sampler-plan fix retires such directives for colour targets the
  geometry chain writes. Rig-verified (terrain luminance ~90–93 vs 28–35
  crushed); E12 is still not claimed working on real hardware pending a
  real-PC confirmation.
- **0.2.0 (performance):** FSR 1 completed (RCAS sharpness slider 0–100,
  honest preset names), one-click quality presets (Potato / Low / Balanced /
  Quality), dynamic resolution scaling with an FPS target (off by default,
  50% floor), and a memory diet on Potato (temporal fold off, retiring its
  two RGBA16F history surfaces). Correctness-verified on the rig; no FPS
  numbers are claimed until measured on iGPU-class hardware. FSR 2 remains
  blocked (no sub-pixel jitter in the engine; camera-only motion vectors) and
  FSR 3 frame generation is out of scope for a mod.
- **0.2.1 (maintenance):** pass-close barrier for substituted passes now
  includes the shader storage-buffer access classes (FLAWLOG item 35).
- Both Minecraft 26.3 and 26.2 builds ship for every version from 0.1.8 on.

## 15. Addendum — 0.2.3 (2026-12-06, maintenance)

- **Derivative black entities fixed (FLAWLOG item 37).** Under Derivative's
  default settings, animals and other entities rendered as pure-black
  silhouettes. Root cause, corrected during the fix: Derivative's entity
  shader fails to compile under the pack's own defaults (a pack bug — it
  calls helpers its entity vertex shader never includes). The game's
  fallback drawing did reach the chain — the scene seed target is
  Derivative's albedo target — but without its lighting companions (the
  lightmap targets stay cleared at seeded pixels), so the deferred pass
  shaded the entities with a lightmap of zero: black. The fix is a new
  `FallbackFrame` path in the pack chain: when any geometry program of a
  chain is refused, the game's drawn colour is snapshotted at seed time and
  composited over the finished frame, so refused content keeps the game's
  own exact lighting. Chains whose programs compile never capture or
  composite — bit-identical output. Rig-verified in a pinned pen scene with
  Derivative on default settings (MULTICOLORED_BLOCKLIGHT on): cow-body
  interiors average ~(65, 60, 53) / (70, 67, 58) with ~3% of pixels near
  black, against (13, 17, 16) and 95.3% near-black for the shipped 0.2.1
  control in the same scene. SEUS PTGI E12, iterationT and Complementary
  re-verified unaffected (the fallback path never activates for them).
  The earlier workaround (turning MULTICOLORED_BLOCKLIGHT off in
  Derivative's settings) is no longer needed.
- **Also in 0.2.3:** the two temporal changes from the experimental 0.2.2
  build are now in the release line — the temporal-fold history resets when
  changing dimension, and the fold damps more strongly in the End when
  enabled (any preset except Potato). Stated plainly: these do **not** fix
  the iterationT End shimmer, which was still present on a real PC with the
  experimental build and remains open (FLAWLOG items 34–36 cleared every
  engine layer audited; the hunt continues on the test rig).
- No other changes. No claim is made that SEUS PTGI E12 or Eclipse work on
  real hardware; both remain unconfirmed on a real PC.

## 16. Addendum — 0.2.4 (2026-12-06)

- **FSR on/off toggle, default off.** The upscaling settings gain an explicit
  `fsr` toggle (shown on the Sodium video-settings page). Off — the new
  default — bypasses the FSR 1 EASU + RCAS passes entirely (plain bilinear
  upscale, and the RCAS sharpening slider is greyed out). On restores the
  exact 0.2.3 upscaling behaviour. The setting applies on the next frame;
  no restart needed.
- **End temporal profile unchanged.** The End fold damping stays at the
  0.2.3 values (new-frame weight 0.05, clamp tighten 0.5). A stronger
  experimental profile (0.2.4-EXP: weight 0.025, clamp 0.25) was built,
  rig-checked for ghosting, and tested on a real PC: it gave **0%
  improvement** and was rejected (FLAWLOG items 39–40). The fold-damping
  axis is exhausted — the residual iterationT End shimmer does not travel
  through the fold — and the shimmer remains open.
- No other changes. No claim is made that SEUS PTGI E12 or Eclipse work on
  real hardware; both remain unconfirmed on a real PC.

## 17. Addendum — 0.2.5 (2026-12-06)

- **Startup crash with Iris 1.12 fixed (FLAWLOG item 41, IRIS-OVERLAY-1).**
  With Iris 1.12.3 installed, the game died while building Sodium's config:
  "Multiple overlays for option 'sodium:quality.filtering_mode'! Sources:
  iris and velorium". Sodium permits exactly one overlay per option. Iris
  1.12 registers an overlay for that option; Velorium's own overlay
  registration was gated only on Iris being the drawing backend, so on the
  Vulkan-native game — where Velorium draws and Iris is installed but
  inert — both overlays registered and the config build threw. Pre-1.12
  Iris did not overlay this option, which is why the combination only
  broke after the Iris update. Fix: the FILTERING overlay is registered
  only when the Iris jar is absent (classpath probe in `ConfigEntry`,
  gated by `IrisBeside`); when Iris is present its overlay, which carries
  an identical policy, stands for both. FILTERING is the only option
  Velorium overlays — audited; all other Velorium settings are its own
  `velorium:*` options and cannot collide this way. The exact crash was
  reproduced on the test rig with the shipped 0.2.4 jar and the reported
  mod set (Iris 1.12.3, OneConfig 1.11.0, Polydium 1.4.33 — the latter two
  are bystanders, not parties to the failure); 0.2.5 loads clean with
  that set.
- No other changes. The iterationT End shimmer remains open. No claim is
  made that SEUS PTGI E12 or Eclipse work on real hardware; both remain
  unconfirmed on a real PC.
