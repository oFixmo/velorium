# Velorium — Flaw Log for 0.1.2 (full recheck and removal pass, 2026-12-02)

Build under test: `velorium-0.1.2_mc26.3.jar`, build identity
`0.1.2+b44a281715189fc5` (777 classes). Test rig: NeoForge 26.3.0.75-beta and
Fabric Loader 0.20.1, Minecraft 26.3, lavapipe (Mesa 25.2.8) under Xvfb,
1280×720, singleplayer test world. Real packs: SEUS PTGI HRR 3, SEUS PTGI
HRR Test 2.1, SEUS PTGI E12, SEUS PTGI GFME 1.22, Complementary Reimagined
r5.10, Rethinking Voxels r0.1-beta9, Photon v1.4.

Every register item ends in one of: **FIXED** (with proof), **NOT-A-FLAW**
(proof the suspected defect does not exist), or an honest status with the
evidence for why.

---

## 1. SSBO compute→fragment readback — NOT-A-FLAW (the test was broken, the engine is correct)

**Suspicion.** bufferObject values written by a compute program read back as
zeros in fragment programs, while fragment→fragment sharing worked — the
prime suspect for PTGI rendering wrong on real hardware.

**Root cause of the original observation.** The A/B test pack used for the
original evidence (VeloriumTestDeriv) was itself broken: its compute program
only ran the derivative-macro probe and **never wrote the buffer**, so the
fragment side correctly read the buffer's zero-initialised contents. The
engine was never at fault.

**Engine audit.** Every barrier mask on the compute→fragment path was decoded
against LWJGL 3.4.3's real sync2 constants: the PackCompute before/after
chain barriers, the per-dispatch pre-barrier, and the narrowed post-pass
barrier in VulkanCommandEncoderMixin are all correct — correct stage masks,
correct access masks, correct buffer ranges.

**Proof.** Corrected test pack `VeloriumTestSSBO` (in the build tree's
testpacks): the compute program writes values[0]=−1.0, [1]=1.0, [2]=4.0 at
invocation 0; composite.fsh reads them back (top-left quadrant must turn
cyan) and final.fsh is the fragment→fragment control (bottom-right must turn
green). On 0.1.2:

- NeoForge + Sodium 0.9.3-beta.2: TL srgb(0,178,178), BR srgb(0,180,0) —
  `evidence/0.1.2/shot-012-ssbo-beta2.png`
- NeoForge + Sodium 0.9.4-beta.1: TL srgb(0,150,150), BR srgb(0,152,0) —
  `evidence/0.1.2/shot-012-ssbo-beta4.png`
- Final shipped jar, renderscale 50: TL srgb(0,150,150), BR srgb(0,152,0) —
  `evidence/0.1.2/shot-012-ssbo-final.png`

Hues are exact (zero red channel, G==B on the readback quadrant); intensity
varies with scene exposure at capture time. Zero shader errors in all three
logs. **Status: closed — no engine change needed or made.**

## 2. Sodium version skew (world-entry crash on Sodium ≥ beta.3) — FIXED

**Flaw.** The terrain mixin hooked Sodium 0.9.3-beta.2's
`ShaderChunkRenderer.begin(TerrainRenderPass, FogParameters, GpuSampler,
OitStage)`. Newer Sodium changed the signature, the mixin failed to apply,
and the game crashed at world entry. Reproduced on 0.1.1 + Sodium
0.9.4-beta.1: `InvalidInjectionException` on `sodium.MixinShaderChunkRenderer`
— the only failing mixin of all Sodium mixins — followed by a client crash
report at world entry.

**What changed in Sodium (javap-verified on the real jars).** beta.2:
`begin(4 args)` + `compileProgram(pass, stage)`. 0.9.4 line:
`begin(TerrainRenderPass, OitStage)` + `compileProgram(pass, stage,
ShaderCompilationParameters)` — and `ShaderCompilationParameters` is a
*protected static* nested type, so no handler outside Sodium's package can
even name the 3-arg signature. `DefaultChunkRenderer.render(...)` is
byte-identical across both generations and receives the terrain sampler in
both.

**Fix.** A mixin config plugin (`dev.velorium.VeloriumMixinPlugin`) reads
ShaderChunkRenderer's class bytes at startup, ASM-scans the `begin`
descriptors, and decides once — LEGACY (4-arg), CURRENT (2-arg) or UNKNOWN —
logging the verdict and gating the two mixin variants accordingly:

- LEGACY → the original `MixinShaderChunkRenderer`, unchanged.
- CURRENT → new `MixinShaderChunkRendererCurrent`: one `@WrapOperation` on
  the memo `Map.get` (ordinal 0) inside `compileProgram`, returning
  Velorium's pipeline when the pass is Velorium's and passing Sodium's memo
  answer through the same vertex-format veto otherwise — reproducing the
  legacy semantics without naming the protected type. The terrain sampler,
  which the legacy variant captured in `begin`, is fed from
  `DefaultChunkRenderer.render` (identical signature in both generations).
- UNKNOWN → **neither** variant applies; the mod logs a clear warning and
  the game runs without the Sodium terrain hook instead of crashing.
  Graceful degradation by design.

**Proof.** Same 0.1.2 jar, both Sodium generations, in-game:

- beta.2: log verdict "legacy ShaderChunkRenderer shape (four-argument
  begin), legacy mixin applies"; world loads; SSBO proof above.
- 0.9.4-beta.1: verdict "current ShaderChunkRenderer shape (two-argument
  begin), current mixin applies"; **no mixin failure, no crash**; world
  loads; SSBO proof holds; Complementary compiles with 0 errors and the log
  shows 6 terrain program walks through the hooked path.
- Fabric + Sodium 0.9.4-beta.2-fabric: verdict "current", world loads
  (see item 3).

## 3. Fabric runtime untested — TESTED, WORKS (no mod defect found)

The Fabric side had never been run in-game. Rig: Fabric Loader 0.20.1 (Knot)
+ vanilla 26.3 client + Sodium 0.9.4-beta.2-fabric + Fabric API bundle +
Velorium 0.1.2. (Three launch failures along the way were rig classpath
gaps — ASM, asm-commons, sponge-mixin missing from the hand-built Knot
classpath — not mod defects.)

- Complementary: **0 shader compile errors**, world joined, 35/38 leftover
  pipelines compiled ahead of first draw, in-world screenshot
  `evidence/0.1.2/shot-012-fabric-comp.png`.
- SEUS PTGI HRR 3: **0 shader compile errors**, world joined, 53/53 and
  152/152 leftover pipelines compiled ahead — log
  `evidence/0.1.2/client-012-fabric-hrr3.log`.
- The Sodium plugin picked the CURRENT variant on Fabric as designed.

**Status: closed — Fabric is now a tested configuration.**

## 4. pack.txt renderscale normalised to 100 on first boot — FIXED

**Flaw.** A hand-written `renderscale=67` in `velorium/pack.txt` was silently
rewritten to 100 on the first boot, so the user's/pack's setting did not
survive.

**Root cause** (captured with temporary stack-trace instrumentation in the
pack-file writer, since removed). Sodium's config construction at
`Minecraft.onGameLoadFinished` → `ConfigManager.registerConfigsLate` →
`Config.<init>` first loads each option from its binding (our getter
correctly served the file's 67), then calls `resetAllOptionsFromBindings`,
which pushes the option builder's **default (100)** back through our setter
once per boot — after the pack choice had already loaded the file. The push
is the options machinery resetting itself, not a user edit. Two simpler
guards (skip-unchanged writes; ignore pushes before load) failed because
the push is a real value change that arrives *after* load, served by the
machinery itself.

**Fix** (`render/PackChoice.java`). The getters prime the cached values from
pack.txt once before first load. The setters now read the file first, write
only on a real change, and refuse a **machinery push**: a pushed value equal
to the option's built-in default (100 / 100 / 32) while the file says
otherwise *and* neither a Sodium nor a Velorium options screen is open.
Refusals are logged ("Ignoring the render scale 100 pushed by the options
machinery, not chosen in the options screen; the 67 in … stands"). Genuine
edits made in an options screen, and any non-default value, go through
normally.

**Proof.** Boot with `renderscale=67` hand-written (Complementary, beta.2):
after boot the file still reads `renderscale=67`, the refusal line fired,
and the log shows "The world renders at 857x482 for a 1280x720 window,
render scale 67%". A 50% run likewise renders at 640x360 with the file
intact.

## 5. Temporal upscaling: sub-pixel jitter — ASSESSED: architecturally blocked (honest status)

**Assessment of what exists.** The temporal fold (0.1.1) accumulates at
display size with a neighbourhood clamp, clamp-distrust weighting, and a
depth-disocclusion test against the previous frame's depth. Motion vectors
are per-pixel depth reprojection from the captured view matrices —
camera-motion only (no per-object vectors), and there is no reactive mask:
in this pipeline the pack's alpha is consumed by pack blending semantics,
so it is not a reliable reactivity signal. Those two limits stand.

**Why jitter is not added.** Sub-pixel jitter only helps if the *same*
offset is seen bit-identically by every projection consumer in the frame.
Here there are four independent capture points: (1) Sodium's terrain
uniform build, (2) vanilla entity/particle/hand rendering through the
game's Globals UBO, (3) Velorium's own projection capture feeding the pack
gbuffers, and (4) the vector pass. Rendering is immediate-mode with Sodium
interleaved; there is no frame graph and no single choke point where an
offset can be applied once and observed identically by all four, and no
clean restore point before the GUI phase. A half-jittered frame is worse
than none: the mismatched projections trip the disocclusion test every
frame (the fold degenerates) and shimmer at edges. The fold/vector side is
jitter-ready — vectors derive from the same captured matrices, so a jitter
delta would flow through automatically if a future projection-override
hook gives all four consumers one shared projection.

**Status: documented block, no blind implementation.** The existing
disocclusion + clamp-distrust handling is the quality mechanism that ships.

## 6. Shader cache staleness across jar swaps — FIXED

**Flaw.** Two gaps. (a) `ModuleCache` keys already included a build
identity, but that identity was a hand-maintained version string — two
different builds stamped "0.1.1" would share every key and serve each
other's stale modules. (b) `TranslationCache` keys included **no** version
or identity at all; protection relied on the per-edition directory, which
the `-Dvelorium.translationDir` install path bypasses with a fixed
directory.

**Fix.** The assembly now stamps the build identity as
`<version>+<first 16 hex of SHA-256 over all compiled .class files in name
order>` — content-derived, impossible to repeat across different code. Both
caches' edition directories derive from it, and `TranslationCache.keyOf`
now also feeds the cache version and build identity, mirroring
`ModuleCache`.

**Proof.** This pass's successive 0.1.2 rebuilds produced distinct cache
editions side by side (`…_2cc1c8e7c98e758e`, `…_b44a281715189fc5`, …) in
both the module and translation caches, on both loaders — different builds
never share a keyspace. The shipped jar's identity is
`0.1.2+b44a281715189fc5`.

## 7. Fresh sweep — one new flaw found and fixed (ATTR-1), one hardening (VOL-2)

Method: re-audit of the translator/pack pipeline for the same defect
classes as DERIV-1/2, VOL-1, PTGI-1 (silently dropped GLSL features,
missing gates, wrong defaults), plus the full real-pack matrix on the new
build (see Regression gate).

### ATTR-1 (NEW, pre-existing): layout-qualified attribute declarations survived synthesis → `mc_Entity` redefinition — FIXED

**Symptom.** SEUS PTGI GFME's `gbuffers_terrain` failed to compile for the
moving-solid and moving-cutout variants:
`vertex:270: error: 'mc_Entity': redefinition`, and those terrain passes
fell back to the game's own shader. The same failure exists on 0.1.1 (its
FIXLOG's "GFME 0 errors" was scoped to the foreground/first-draw set — this
was latent, not a 0.1.2 regression).

**Root cause.** For moving-block terrain the translator *synthesises*
`mc_Entity` as a constant global, so the pack's own declaration must be
blanked by the declaration parser (`fileScopeDeclaration`). GFME declares
it as `layout(location = 11) in vec4 mc_Entity;` — and the parser returned
null for any token before the storage keyword that wasn't an interpolation
qualifier. `layout` isn't one, so the declaration was never blanked, and
the prologue's synthesised global collided with it.

**Fix.** The parser now skips a leading balanced `layout(...)` group before
the storage keyword. This also repairs the same latent hole for
layout-qualified varyings (the parser is shared by the varying collector).

**Proof.** GFME on the fixed build: 0 "did not compile", 0
ShaderCompileException, 152 of 154 leftover pipelines compiled ahead
(was 150/154 with 2 terrain fallbacks) — log
`evidence/0.1.2/client-012-gfme2.log`. Full matrix re-run after the fix
(below) shows no regression in any other pack.

### VOL-2 (hardening): biased `texture()` on a flattened volume would have fed bias into the LOD slot — FIXED

`VolumeFlattening.plainLookup` accepted 3-argument `texture()` calls on
flattened 3D volume textures, which would have passed texture()'s *bias*
argument into the forged helper's *LOD* slot. Now only `textureLod` may
carry 3 arguments into the helper; a biased `texture()` marks the volume
used-elsewhere and it stays a real 3D texture (the safe native path). No
pack in the matrix uses the affected shape (checked in the PTGI HRR 3 /
E12 / HRR 2.1 sources), so this is latent-defect removal, proven by the
unchanged matrix results.

### Checked clean

- LegacyGlsl's legacy-function table is rename-only (texture2D→texture
  etc.), arguments preserved — no dropped-argument class remains.
- Feature defines in `pack/option/EngineDefines.java` are consistent with
  implementations (custom images, block emission attribute, entity
  translucent, separate hardware samplers, higher shadowcolor, reversed
  culling, SSBO, compute shaders — all unconditional with implementations;
  per-buffer blending is define-gated on the environment and a pack
  *requiring* it is refused with a clear message, by design).

---

## Regression gate — full real-pack matrix on the shipped 0.1.2 jar

| Pack | Loader / Sodium | Shader compile errors | Notes |
|---|---|---|---|
| Complementary r5.10 | NeoForge / beta.2 | 0 | in-world screenshot `shot-012-comp-final.png` |
| Complementary r5.10 | NeoForge / 0.9.4-beta.1 | 0 | current-variant terrain walks logged |
| Complementary r5.10 | Fabric / 0.9.4-beta.2 | 0 | screenshot `shot-012-fabric-comp.png` |
| SEUS PTGI HRR 3 | NeoForge / beta.2 | 0 | 53/53 pipelines, world joined — `client-012-hrr3-final.log` |
| SEUS PTGI HRR 3 | Fabric / 0.9.4-beta.2 | 0 | 53/53 + 152/152 pipelines — `client-012-fabric-hrr3.log` |
| SEUS PTGI HRR 2.1 | NeoForge / beta.2 | 0 | 53/53 pipelines |
| SEUS PTGI E12 | NeoForge / beta.2 | 0 | 53/53 pipelines |
| SEUS PTGI GFME 1.22 | NeoForge / beta.2 | 0 | ATTR-1 fix proof, 152/154 pipelines |
| Rethinking Voxels | NeoForge / beta.2 | 0 | 37/40 pipelines, world joined |
| Photon v1.4 | NeoForge / beta.2 | 0 | 37/40 pipelines, world joined |
| VeloriumTestSSBO | NeoForge / beta.2 + 0.9.4 | 0 | readback proof (item 1) |

- **spirv-val** (`--target-env vulkan1.3`) on the shipped build's cached
  modules: **640/640 pass, 0 fail**.
- **Upscaling modes**: Quality 67% renders at 857×482 and survives in
  pack.txt (item 4); Performance 50% renders at 640×360 (log-verified).
- **Class accounting**: 777 classes = 774 (0.1.1) + VeloriumMixinPlugin +
  its anonymous ASM visitor + MixinShaderChunkRendererCurrent. Jar diff vs
  0.1.1 is exactly the intended changes plus metadata.

## Environment limits hit during this pass (not mod defects)

- An in-world PTGI HRR 3 *screenshot* on NeoForge could not be captured in
  this VM: across four runs the client died after full successful
  compilation (two SIGSEGVs inside lavapipe's LLVM on a compile-worker
  thread, two silent host kills — one later explained by a full VM restart
  mid-pass that also wiped the apt-installed graphics tools, since
  restored). HRR 3's compile evidence is complete in-log on both loaders,
  and the Fabric run compiled all 205 of its pipelines; the 0.1.1 session's
  HRR 3 screenshots stand from the same translator lineage.
- The test world's spawn is a dark cave, so Complementary screenshots show
  the pack rendering a dark scene with the compile overlay — terrain
  engagement on the current-Sodium path is proven by the log's terrain
  program walks.

## Still owed from the user (unchanged)

Fixmo's own `latest.log` from his PC plus his loader/Sodium versions —
the on-his-PC PTGI failure still does not reproduce in this rig on any
loader or Sodium generation, and 0.1.2 removes the one known PC-side crash
class (item 2) and proves the readback path he suspected (item 1). If PTGI
still renders wrong on his PC with 0.1.2, that log is the next evidence
needed.

---

# Addendum — 0.1.3 (2026-12-02, user-reported failures on a real PC)

Build under test: `velorium-0.1.3_mc26.3.jar`, build identity
`0.1.3+5e3179dcc0dc8d44` (777 classes). Same rig as the 0.1.2 pass
(NeoForge 26.3.0.75-beta + Sodium 0.9.3-beta.2 + lavapipe Mesa 25.2.8,
Xvfb, 1280×720, singleplayer test world). Trigger: Fixmo tested 0.1.2 on
his own PC (RTX 5070, real NVIDIA driver) and reported three failures —
SEUS PTGI HRR flickers, "Derivatives 25.1.0" fails to load its shaders,
IterationRP shows red/green blocks and a black sky — plus a fourth from
his follow-up: the official SEUS PTGI E12 does not work either. One root
cause below (item 8) is a defect class that produces **no compile errors
at all** — every broken program compiled clean and the failure only
exists in the rendered frame, which is why the 0.1.2 compile-only gate
did not catch it.

## 8. COMPAT-FS-1: fullscreen vertex attributes (`vaPosition`, `vaUV0`) silently zeroed in compatibility-profile shaders — FIXED (Symptom 3, and the Derivative family's likely failure)

**Symptom (IterationRP v0.8.31, user report + rig reproduction).** The
pack loaded with zero shader compile errors, but the screen showed a
saturated red/green flood and a black sky — the pack's pre-final HDR
buffer presented raw, as if its two final passes did not exist.

**Root cause (proven, not inferred).** IterationRP's `composite80`
(Final_0) and `composite85` (Final_1) — like many of its passes — use the
pack's shared `Post_VS.glsl` vertex shader, which reads the Iris
fullscreen attribute `vaPosition`. `composite85.vsh` is a
`#version 430 compatibility` shader; `composite11.vsh` (working) is
`#version 430`. In the translator's emitter, the fullscreen-attribute
answering (`vaPosition` → the engine's `Position` attribute, `vaUV0` →
`UV0`) was applied **only for core-profile shaders**
(`Emitter.java`: `this.coreProfile ? LegacyGlsl.fullscreenElement(name, type) : null`).
For a compatibility-profile fullscreen program the attribute fell through
to the unanswered-input fallback, which emits a zero-initialised global:
the translated `composite85` vertex shader literally contains
`vec3 vaPosition = vec3(0.0);` where the working `composite11` contains
`#define vaPosition Position` (both dumps inspected in the run's
translation cache). With `vaPosition` identically zero, every vertex of
the pass collapses to the single clip-space point
`vec4(-6.5, -1.5, 0, 1)` — the draw rasterises **zero fragments**, so the
pass is a perfect no-op that still "runs" in every log. Final_1 never
wrote the screen buffer; the present blit showed the last buffer written
by a surviving pass (composite50's raw HDR), which is exactly the
red/green flood + black sky the user reported.

**How it was proven.** A dozen controlled experiments on copies of the
pack (the original was never modified): constant-magenta shaders placed
at composite85 never reached the screen while the same shader at
composite50 did; pass-level tracing showed the draw being issued into
the correct texture with a valid pipeline; the compiled SPIR-V stored
correctly to location 0; removing the tail passes or the front passes
changed nothing; replacing only `composite85.vsh` with a trivial
fullscreen vertex shader made Final_1 render a real scene immediately.
The translated-source diff above is the defect itself.

**Fix.** `Emitter.java` (FULLSCREEN inputs): the fullscreen-attribute
answering is no longer gated on the shader's profile — `vaPosition` and
`vaUV0` are answered from the engine's quad attributes in both core and
compatibility profile shaders, with a comment recording why. One
behaviour change, no other path touched.

**Proof on 0.1.3 (and on the identical rendering code before the version
bump).** IterationRP v0.8.31 (source: download.cdn9mc.com, version
0.8.31, sha256 `334d0b0dadb5e2b927b992f2b93596c4cc1a518305c1e2a9b175c754a4d946e8`):
zero shader compile errors and the pack renders its real scene — cave
interior with lava glow, water and terrain in natural colours
(`evidence/0.1.3/shot-013-fixed1-b.png`, `shot-013-fixed1-c.png`). On the
shipped 0.1.3 jar the run again logs zero shader errors; a daylight
surface frame shows the scene emerging as the pack's smooth-exposure
loop converges at lavapipe's ~1 fps (`shot-013-final-iteration-e.png`).
A micro pack (`VeloriumTestFinal`) confirms the neighbouring
no-declared-draw-buffer path in both MAIN and flipped-ALT forms.

**Residual (honest).** In both IterationRP and Derivative captures on
this rig there is a faint seam cross at the screen centre (through the
crosshair). It appears only in these two heavy packs, only on lavapipe,
and is not explained by the fix above; it is recorded here as an open
observation for a follow-up pass, not silently dropped.

## 9. IMG-BIRTH-1: `clear=false` storage images larger than a 64 MiB budget were born holding allocator garbage — FIXED (found during the Symptom 3 hunt; a Symptom 1 candidate)

**Defect (proven in-log).** `StorageImages.clearBornImages()` zeroed
fresh `clear=false` storage images only within a 64 MiB per-pack budget
(`CLEAR_AT_BIRTH_BUDGET`); past the budget, images were "left as the
allocator handed it back" (the run log said so verbatim). GL/Iris
semantics guarantee a fresh image reads as zero until written.
IterationRP's voxel/irradiance volumes (`img_voxelColor3D` 27 MiB,
`img_voxelData3D` 54 MiB, both irradiance caches, `img_waterDepth2D`)
were born holding whatever the allocator recycled, and the pack's
path-tracing passes read that garbage as scene data.

**Fix.** The budget is removed: every `clear=false` storage image is
zeroed at birth (the `velorium.clearStorageAtBirth=false` opt-out
remains). Post-fix logs read "12 storage volume(s) emptied as they were
created" with zero "left as the allocator handed it back" lines.

**Honesty note.** This defect is real and fixed, but it is **not** the
cause of Symptom 3's flood — the flood persisted unchanged until
COMPAT-FS-1 was fixed. It remains a plausible contributor to
Symptom 1 (see item 10): PTGI HRR's temporal feedback reads its own
voxel/irradiance volumes, and on a real driver (unlike lavapipe, whose
allocator happened to hand back stable pages) garbage-born volumes are
exactly the kind of state that presents as frame-to-frame flicker.
Confidence: medium-low; it cannot be confirmed without the user's log
or a real-driver rig.

## 10. Symptom 1 — SEUS PTGI HRR flicker: audit outcome, no rig reproduction (honest status)

The flicker does not reproduce on lavapipe: HRR's history handling was
audited path by path. Cleared as suspects, with evidence: shadow
amortisation (off by default, and force-disabled for packs that
voxelise into the shadow pass); the swapBack copy-back (goes through
the game's own command encoder, backend-managed barriers); the coarse
sync2 compute barriers in `PackCompute` (present and correctly scoped);
colour-target and SSBO birth state (both zero/clear correctly — and
storage images now too, item 9). PTGI HRR's own programs use the legacy
compatibility built-ins (`ftransform()`, `gl_Vertex`) rather than
`vaPosition`, so COMPAT-FS-1 does not apply to it. On this rig, HRR 3
compiles with zero shader errors but the client now dies inside
lavapipe's native pipeline creation (SIGSEGV in `libvulkan_lvp.so`,
twice) before sustained frames can be captured — a rig limit, not a
mod defect (the same crash class is recorded in the 0.1.2 pass). The
one concrete engine defect found that plausibly feeds temporal
instability on a real driver is IMG-BIRTH-1 (item 9), now fixed. If the
flicker persists on the user's PC with 0.1.3, his `latest.log` is the
next evidence needed — it is still owed.

## 11. Symptom 2 — "Derivatives 25.1.0": the exact pack could not be obtained; the family's closest member loads and renders on 0.1.3

**Acquisition record (every attempt).** "Derivative" by HaringPro was
removed from Modrinth, CurseForge and PlanetMinecraft (it reused SEUS
Renewed code without permission), so no official listing survives.
Attempts on 2026-12-02: web search (multiple phrasings, incl.
"d25.1.0"); the deleted Modrinth project's page (gone) and its CDN
(only the older file id is known); texture-packs.com and
minecraftstorage.com listing pages (load, but expose no direct file —
author-hosted links behind scripts); 9minecraft (carries only
"Derivative Remastered" and "Derivative Lite" — different packs, not
used as substitutes); mcminecraft.net listing (no file); this VM's
egress proxy returns empty bodies for api.modrinth.com and
raw.githubusercontent.com and refuses direct curl to the listing
hosts. The one retrievable genuine file is the Wayback Machine's
archive of the deleted Modrinth CDN object: **Derivative Main
d24.4.4.zip** (`web.archive.org/web/20260210130804/` snapshot of
`cdn.modrinth.com/data/Sdam8Txr/versions/LZuNsnfG/`), 19,935,291 bytes,
sha256 `1c818ca2accc57d47f3191a2ab5b2b1305b05e1373db95588e7de4735f9d848b`.
**25.1.0 itself was not obtained** — if the user can supply his copy,
it can be verified directly; nothing below claims otherwise.

**Result for the family (d24.4.4, labelled as such).** On the shipped
0.1.3 jar: **zero shader compile errors**, chain draws, and the pack
renders a coherent scene (underwater view at the test spawn: water,
sand, terrain, hand — `evidence/0.1.3/shot-013-deriv-b.png`). The
Derivative family's fullscreen passes are compatibility-profile
shaders of the same construction that COMPAT-FS-1 (item 8) silently
killed on 0.1.2 — a pack whose final passes rasterise nothing presents
to a user exactly as "failed to load shaders". Confidence that
COMPAT-FS-1 was the family's 0.1.2 failure: medium (the exact 25.1.0
build is untested because it is unobtainable).

## 12. Symptom 4 — official SEUS PTGI E12: per-feature verdicts (render correctness, not compilation)

E12 (from the Internet Archive item `seus-ptgi-e-wdw`) is
OptiFine-only by design — even Iris cannot run it properly, which is
why the HRR rebuild exists. On 0.1.3 it compiles with **zero shader
errors** and its full chain runs (19 fullscreen passes + final). The
bar set for this item was visible path-traced output, and that bar is
**not met in this rig**: in the test world's cave the presented image
is near-black. A buffer-level probe (custom final displaying the
pack's own targets) shows the geometry stage producing data
(colortex1 packed data and depth both carry the scene), so the failure
is downstream — in the deferred/voxel lighting contribution — or the
cave (no sky access, PTGI's weakest case) simply gives it almost
nothing to trace; the pre-final HDR buffer reads washed rather than
scene-structured, which points at the lighting side. E12 does **not**
use `vaPosition` (its fullscreen passes use `ftransform()` /
`gl_Vertex`, which the engine answers through the fullscreen
prologue), so COMPAT-FS-1 does not change E12. Per-feature verdicts
from its sources:

| E12 feature (from its shader sources) | Engine support | Verdict |
|---|---|---|
| `#version 330 compatibility` everywhere; `gl_FragData`, `texture2D`, `ftransform()`, `gl_MultiTexCoord0` | Translator legacy path + fullscreen prologue defines | **Works** (compiles clean, chain runs) |
| Voxel GI via the shadow pass: scene voxelised into `shadowcolor0/1`, read back as a flattened 3D volume (`texture2DLod(shadowcolor…)` at fixed LODs) | VolumeFlattening + VOL-1/VOL-2 handling (0.1.2) | **Unproven** — data present in gbuffers/depth probes, but no visible bounced light in the cave frame; the OptiFine shadow-pass voxelisation semantics (shadow colour written under the shadow projection with per-face packing) are the part an emulator can only approximate, and this rig cannot separate "approximation too weak" from "cave has nothing to bounce" |
| `flip.composite3/deferred_pre/deferred9.colortex0` ping-pong | TargetSchedule flip model | **Works** (modelled; chain draws) |
| Per-program blends incl. `blend.shadow = ONE ZERO ONE ZERO`, `blend.gbuffers_weather = ONE ONE ONE ONE` | ShaderProperties blend parsing + per-target blend state | **Works** (parsed and applied) |
| `texture.*` overrides: `texture.noise` (blue-noise PNG), block-atlas override for `texture.composite.colortex0`, `texture.gbuffers.gaux2`, `texture.deferred.colortex0` | Custom-texture directives | **Works** (parsed; pack textures load) |
| `program.composite8.enabled=MOTION_BLUR_HQ` (option-conditional program) | `program.*.enabled` parsing | **Works** (parsed) |
| `colortex4/5/7Clear=false` history buffers | Clear directives + kept targets | **Works** (modelled) |
| gaux1–4 auxiliary targets in water/entity programs | gaux target allocation | **Works** (allocated; programs compile) |
| OptiFine uniforms (sunAngle, frameCounter, previous camera matrices, SH sky data computed in the vertex stage) | Uniform catalog | **Works** (supplied; vertex-stage sky SH compiles and runs) |
| Temporal accumulation / denoising of the traced image | History targets + flip model | **Unproven** — at lavapipe's ~1 fps the accumulation cannot be judged fairly |

**Bottom line for E12:** Velorium runs it end-to-end with no errors,
but "PTGI works" is **not claimed** — visible path-traced output was
not demonstrated in this rig, and E12's core trick (OptiFine shadow-
pass voxelisation) is precisely the mechanism with no exact Vulkan
analogue in this engine. What would settle it: a brighter test scene
(open sky + emissives) and/or the user's `latest.log` from his PC.

## Regression gate — 0.1.3 jar (NeoForge + Sodium 0.9.3-beta.2, lavapipe)

| Pack | Shader compile errors | Render evidence |
|---|---|---|
| IterationRP v0.8.31 | 0 | Correct scene (item 8) — `shot-013-fixed1-b/c.png`, `shot-013-final-iteration-e.png` |
| Derivative Main d24.4.4 (family proxy for 25.1.0) | 0 | Coherent scene — `shot-013-deriv-b.png` |
| Complementary Reimagined r5.10 | 0 | Correct cave scene — `shot-013-final-comp-b.png` |
| SEUS PTGI E12 | 0 | Chain runs; near-black cave (item 12) — `shot-013-e12-b.png` |
| SEUS PTGI HRR 3 | 0 (both runs, up to the crash) | Rig limit: lavapipe native SIGSEGV in pipeline creation, twice — no sustained frames capturable today |
| VeloriumTestImage (compute→image→fragment + subgroup micro-pack) | 0 | PASS (exact stored values read back) |
| VeloriumTestFinal (no-draw-buffer final micro-pack) | 0 | PASS in MAIN and flipped-ALT forms |

Jar checks: version `0.1.3` in both metadata files
(`fabric.mod.json`, `neoforge.mods.toml`), build identity
`0.1.3+5e3179dcc0dc8d44`, 777 classes, license LGPL-3.0-only with
LICENSE/NOTICE present, icon present — Modrinth readiness unchanged
from 0.1.2 (the metadata-URL confirmation is still the user's to give).

## Environment limits hit during this pass (not mod defects)

- The VM was replaced mid-pass: the system Mesa/lavapipe install and
  ImageMagick vanished with it. The rig was kept on the identical Mesa
  25.2.8 build by pointing the Vulkan loader at a packaged copy of the
  same driver kept in the workspace
  (`VK_ICD_FILENAMES=…/envlib/lvp_icd.json`); screenshots after the
  replacement were taken with ffmpeg's x11grab instead of ImageMagick.
- Repeated native lavapipe crashes (SIGSEGV in `libvulkan_lvp.so`
  during pipeline creation on compile-worker threads) — IterationRP,
  PTGI HRR 3 and PTGI E12 runs all hit them intermittently; every
  result above comes from a run that survived.
- The test world's player state drifted across the day's many crashed
  sessions (later runs spawn on the surface in daylight rather than in
  the original cave), which is why the final-jar IterationRP proof
  frame is a daylight scene still converging instead of the cave.

## Still owed from the user (unchanged, and now the top blocker for Symptoms 1 and 4)

Fixmo's own `latest.log` from his PC, plus his loader/Sodium versions.
0.1.3 fixes the one defect class proven to kill whole passes silently
(item 8) and the garbage-born storage volumes (item 9). If PTGI HRR
still flickers or E12 still fails on his PC with 0.1.3, that log is
the evidence that separates a remaining engine defect from a
driver-specific one.

---

# 0.1.4 addendum (2026-12-03)

## 13. SODIUM-CAMSUB-1: terrain vertices were missing the fractional camera offset — E12/HRR voxelisation wrote nothing — FIXED, verified in the rig

**Symptom chased:** item 12's open core — official SEUS PTGI E12 ran its
full chain but the presented image was near-black and voxel GI was
unproven.

**Root cause (engine defect, driver-independent).** Sodium's terrain
mesh positions are relative to the camera's *block* position: its own
block shader computes
`position = (_vert_position + u_RegionOffset + draw_translation) - u_CameraOffset`,
where `u_RegionOffset` carries region origin − camera **integer** block
position and `u_CameraOffset` carries the **fractional** remainder
(Sodium 0.9.3-beta.2 `block_layer_opaque.vsh`; `CameraTransform`
truncates: `frac = (float)(v - (int)v)`). Velorium's Sodium vertex
prologue reconstructed `gl_Vertex` as
`ofLocal + of_RegionOffset + ofSectionOrigin(...)` — the
`− u_CameraOffset` term was missing. Every pack terrain vertex was
therefore presented relative to the camera's block position instead of
the camera itself: a sub-block error of (fract(camera) per axis).

**Why it killed E12 specifically.** E12's `shadow.vsh` voxeliser
invalidates any vertex whose world position, scaled ×2, is not within
0.005 of a block corner on **every** axis (its face-classification
gate). With the error present, a vertex fails the gate unless
fract(camera)·2 happens to land on a corner per axis. In the rig test
room the camera's Y fraction was 0.62 → **100% of voxelisation was
discarded**; the volume stayed empty; the path tracer had nothing to
trace. A probe displaying `fract(gl_Vertex.y)` bands in the shadow
pass showed solid terrain at the near-integer band (≈0) while the
pack's own decoded uniforms (engine uniform dump: `cameraPosition`
(0.5, 121.62, 4.5), `of_ModelViewMatrix` ≡ `shadowModelView`, MVP and
inverse mutually exact) proved the pack-side data was right and the
raw vertices were integer-anchored — eliminating the entire
matrix/anchor/snap theory family before the Sodium source check named
the missing term.

**Fix.** New built-in uniform `of_CameraSubPos` (vec3, per-axis
`(float)(c − (int)c)` of `cameraPosition`, Sodium's trunc convention),
registered in the geometry uniform catalog (the shadow catalog layers
on it) and captured by the translator beside the existing
`of_TexShrink` pattern; the Sodium vertex prologue now emits
`of_Vertex = vec4(ofLocal + of_RegionOffset + ofSectionOrigin(...) − of_CameraSubPos, 1.0)`.

**Verification (rig, NeoForge + Sodium 0.9.3-beta.2, lavapipe, sealed
GI test room whose interior light can only come from GI).** A probe
pass mapping the voxel volume slice by slice: on 0.1.3 every slice was
black; on 0.1.4 the floor slab fills at cy=76, the wall rings at
cy=77–80 and the ceiling at cy=81 — the room's exact geometry
(`evidence/0.1.4/e12-volume-map-fixed.png`). Stored cell values are
healthy (stone ≈ 0.34 in the pack's colour² space), and the volume is
correctly visible through the deferred phase's `shadowcolor` binding.
The real pack's room frame improved (region mean 2.2 → 3.9;
`evidence/0.1.4/e12-room-0.1.3-baseline.png` vs `e12-room-0.1.4.png`)
but is **not yet lit** — see item 14. The same defect and fix apply to
the HRR packs' voxelisation (same shadow construction).

## 14. E12 radiance shortfall — remaining defect, localized, NOT fixed in 0.1.4

With voxelisation restored, the genuine E12 chain was probed
pass-by-pass (only output-forcing/relay probes whose write sets match
the genuine passes, so the engine's buffer-flip plan is undisturbed):

- The deferred path tracer's raw output is alive and structurally
  correct: relayed to the screen it shows the room silhouette in faint
  blue noise, mean ≈ 0.01 (`evidence/0.1.4/e12-raw-trace-output.png`).
- The deferred1–9 filter cascade does **not** zero it: relaying
  deferred1 and deferred2–9 as exact passthroughs leaves the final
  image unchanged (still near-black), and the cascade's input
  (post-`deferred` colortex6) is the dark signal above.
- `deferred10` combines in milli-units (it multiplies its result by
  0.001; its sunlight term is ~24 × colour, i.e. ~1000-scale). Its GI
  term is `10 × colortex6 × albedo × 0.001`, so a visible bounce needs
  colortex6 ≈ 10–30. The trace delivers ≈ 0.01 — a **~1000× radiance
  shortfall inside the trace's returned values**, upstream of the
  cascade and of `deferred10`. Ruled out on the way: target formats
  (colortex5 is allocated exactly the RGBA32F the pack declares — the
  only promotion logged is colortex0 RGB8→RGBA8), the volume's stored
  magnitudes for ordinary materials, the deferred-phase volume
  binding/flip, and the final pass (a forced constant through the
  genuine chain displays correctly).

**Status:** the shortfall's exact seat (emissive-cell stored values
vs the trace's emission accumulation) is the first job of the 0.1.5
pass. E12 is **not** claimed fixed: it does not yet show visible
path-traced light. What 0.1.4 proves is that the volume now builds —
the tracer is fed, and the remaining fault is a magnitude problem in
one bounded place, not a dead pipeline.

## Regression gate — 0.1.4 jar (scoped, per the partial-delivery instruction)

- **PTGI E12** (affected pack): volume verified fixed (item 13);
  presented image improved but still dark (item 14).
- **IterationRP** (sanity): renders the GI test room bright and
  coherent, textures exactly registered — the prologue change does
  not disturb the main terrain path
  (`evidence/0.1.4/iterationrp-room-0.1.4.png`).
- **Complementary** (sanity): **inconclusive in this rig** — the
  client process died silently twice ~5 minutes into the run (no
  hs_err, no crash report, no error in the log; the pack reached
  "Drawing Complementary … 7 full screen passes" both times and was
  still lazily compiling). Recorded as an environment failure, not a
  pass and not a fail: the 0.1.4 delta (one vertex-prologue term +
  one uniform) cannot kill a process, and the heavier IterationRP
  renders fine on the same jar.

## Still owed / next

- Target 2 (HRR flicker frame-sequence diffing on HRR 2.1) and the
  item-14 shortfall are the 0.1.5 pass. Note item 13 also repaired
  HRR voxelisation, so the HRR runs should start from the 0.1.4 jar.
- Fixmo's `latest.log` + loader/Sodium versions are still owed and
  still the fastest separator of engine defects from driver ones.

# 0.1.5 addendum (2026-12-03)

## 15. Item 14 resolved as NOT an engine defect: the suspected emissive seat is cleared, every engine link in E12's chain is probe-verified, and the sealed-room darkness is a property of the scene, shared identically by HRR 2.1

The 0.1.4 localisation ("~1000× too little radiance, suspected seat:
emissive-cell stored values vs the trace's emission accumulation") was
tested link by link with patched probe packs (PTGI_E12Diag57–63) in the
sealed GI test room (3 single-cell glowstone emitters, no sun, no sky):

- **Emissive storage is CORRECT — the suspected seat is cleared.**
  Diag60 (in-shader material classification at the real 4096 shadow
  resolution) shows the floor glowstone stored as material 31 with its
  colour, the wall pair likewise, stone as 30. (An early probe at a
  wrong 1024 shadow allocation decimated the volume and briefly
  suggested otherwise; that was a probe artefact — a diag pack that
  replaces deferred10.fsh must re-declare
  `const int shadowMapResolution = 4096;`.)
- **The surface-cache struct path is healthy.** Diag62 forced the
  cache colour written by `deferred` to a constant (0.8, 0.4, 0.1);
  the cache view (Diag58 final) flooded orange — write → pack
  (pow 1/8 + 16-bit packing) → ping-pong flip → read → unpack all work.
- **The primary trace and the final combine are healthy.** Diag63
  forced the trace's hit-cell cache read `C(vec3,vec3)` to a constant
  warm colour; the room lit up through the genuine cascade and
  combine. The trace also demonstrably marches the real volume (the
  0.1.4 raw-trace relay shows the room's silhouette).
- **The cache stays ≈ 0 in the sealed room because the room gives it
  almost nothing to gather.** E12's secondary gather G() is
  gate-limited to floor/ceiling-adjacent pixels by the pack's own
  design, its glowstone term is 0.09 × stored colour per hit, and a
  Monte-Carlo estimate for 3 single-cell emitters puts the room's
  steady-state bounce at ~1–2% of a sunlit surface — i.e. the room is
  below this integrator's floor. **Decisive control: HRR 2.1 in the
  same room is equally near-black** (`evidence/0.1.5/hrr21-room.png`),
  while IterationRP — a different lighting model — lights the same
  room brightly (`evidence/0.1.5/iterationrp-room-0.1.5.png`). The
  room darkness is not E12-specific and not a Velorium defect.
- **Outdoors, E12's path-traced bounce is visibly working.** In a
  sunlit courtyard built over the room (overhang slab casting a hard
  shadow), the shadowed floor reads mean 43.5 against the sunlit
  floor's 50.0 — bounce fills the shadow to ~87% of direct-light
  level, where a no-GI render would be near-black
  (`evidence/0.1.5/e12-courtyard.png`, METRICS.txt). Frame-to-frame
  the image is stable (consecutive-shot diff 0.58 mean max-channel,
  zero pixels above 16).

**Remaining named mechanism (open, not fixed):** in both PTGI packs
(E12 and HRR 2.1) the GI term carries a static, screen-space striped /
2×2-blocky character that is absent from Complementary, Derivative
and IterationRP on the same rig. Measured 2×2-pairing: E12 finals
0.44–0.62 vs E12's raw trace relay 0.25 vs Complementary 0.14,
Derivative 0.09, IterationRP 0.11 — the artefact *grows* through the
pack's filter cascade (deferred1–9, which leans on colortex3's
11-level mip chain), so the next audit belongs there and in the
trace's half-resolution reconstruction, under llvmpipe's fp
behaviour. Every engine-side input to that cascade was verified this
pass: buffer formats match the pack's declarations (colortex5
RGBA32F, colortex6 RGBA16F), sampler filters follow the reference
rule (linear except integer/32F formats), noisetex is the pack's own
64×64 blue noise, eyeBrightnessSmooth is the correct 0–240 scale,
previousCameraPosition tracks exactly, upscaling/fold is off. No
engine change was justified by evidence, so **0.1.5 ships no code
change for this item** — its compiled classes are byte-identical to
0.1.4 (same class-hash `1b8abcecceb5c921` in the build identity).
Fixmo's own-PC PTGI failure remains a separate, still-unverifiable
track: it does not reproduce in this rig at all, and his `latest.log`
+ loader/Sodium versions are still the fastest separator.

## 16. HRR flicker (Target 2): NOT reproduced on the current build in a clean scene — the one alarming sequence was a test-world artefact

Frame-sequence diffing on HRR 2.1 (sunlit courtyard, static camera,
6 shots ≈ 6 s apart, run hrr21courtD): floor-region mean identical
across all 6 shots (42.3), consecutive-frame diffs ≤ 0.19 mean
max-channel with **zero** pixels changing by more than 16/255, in
both floor and sky regions (`evidence/0.1.5/METRICS.txt`,
`hrr21-courtyard-frame1/6.png`). E12's courtyard pair is likewise
stable (0.58). So on the 0.1.4/0.1.5 code there is no temporal
instability in a static scene; the 0.1.3 audit's remaining
hypotheses do not reproduce, and IMG-BIRTH-1 (fixed in 0.1.3) stays
the only engine-side flicker mechanism found to date.

Cautionary artefact, recorded so it is never misread again: an
earlier HRR sequence in the same courtyard showed violent swings
(floor mean 4.8 ↔ 39, sky diffs ≈ 240). Those frames are the player
being teleported between two scenes by two datapack loops — the
world's gitest loop (60 t, room) and this pass's court loop (40 t,
courtyard) beat against the 6 s shot interval; one frame of that
sequence is literally the sealed room. A folder rename does NOT
disable a datapack (any folder with pack.mcmeta loads), which is how
gitest stayed live. It has been restored as the world's only
datapack.

## Regression gate — 0.1.5 jar (NeoForge + Sodium 0.9.3-beta.2, lavapipe)

- **PTGI E12**: room renders identically to 0.1.4
  (`evidence/0.1.5/e12-room-0.1.5.png`); courtyard bounce verified
  (item 15).
- **PTGI HRR 2.1**: courtyard frame sequence stable (item 16) on the
  0.1.4 jar; 0.1.5's classes are byte-identical (same class-hash),
  so the result carries over by construction.
- **IterationRP** (sanity): renders the GI room bright and coherent
  on the 0.1.5 jar (`evidence/0.1.5/iterationrp-room-0.1.5.png`) —
  the COMPAT-FS-1 fix is intact.
- Rig note: lavapipe killed ~half of this pass's runs with native
  SIGSEGVs (hs_err in the run folder) — the documented rig limit,
  not a mod defect; every measurement above is from completed runs.

## Still owed / next

- The cascade/mip-chain audit named in item 15 is the next PTGI
  quality step (after that, the standing roadmap: variance denoise →
  VK_KHR_ray_query).
- Fixmo's `latest.log` + loader/Sodium versions still owed; his copy
  of Derivative 25.1.0 still owed for direct verification.
- GitHub repo creation (oFixmo/velorium) was queued behind this pass
  per Fixmo's 2026-12-03 instruction; the staging tree is ready.

# 0.1.6 addendum (2026-12-03, user-reported on a real PC against 0.1.4)

## 17. Movement flicker on every pack + "PTGI partially working" + block outline wrong — video characterisation (Step 1, before any code change)

Fixmo's evidence video (157 MB DVR capture, 2560×1440 AV1, 66.71 s,
3893 frames ≈ 58.4 fps sampling of his presented frames, RTX 5070,
"Velorium 0.1.4" badge visible in his shader menu):

- **Timeline.** 0–26 s: iterationT 3.2.0 pause menu + Sodium options
  (mostly static). ~26 s: pack switch (Mojang reload screen).
  **27.1–39.3 s: SEUS PTGI E12 gameplay** (folder install; savanna /
  river, continuous flight movement) — the scene is dark and flat for
  full daylight, with the item-15 striped GI character visible on
  terrain: this is what "PTGI partially working" looks like.
  ~44–49 s: shader menu — E12 shown active (red), then he selects
  **IterationRP-Shaders-Patched-v0.8.26** (not the v0.8.31 in
  realpacks). **50.4–65.6 s: IterationRP-Patched gameplay** (bright
  plains, continuous movement). SEUS Renewed is not in this video;
  his folder holds `SEUS-Renewed-v1.0.1 (1).zip` and
  `Derivative [25.1.0].zip`.
- **Static = clean.** Every static segment is rock-stable (luma
  σ ≤ 0.12 over up to 5.8 s; no brightness pulsing, no held-frame
  anomalies). The defect is strictly movement-gated — consistent with
  every rig test to date having passed, because every rig capture to
  date was static or near-static.
- **No whole-frame positional regression at DVR sampling.** Triplet
  best-align test (centre crop, ±6 px search at 960-wide): segment A
  (E12) 0/709 snap-back frames, MAD(i,i−2)/MAD(i,i−1) median 1.49;
  segment B (IterationRP) 3/888 (0.3 %, isolated, at direction
  changes), median 1.34. MAD-series lag-1 autocorrelation +0.75/+0.71
  — smooth, **no period-2 component** in the recorded frames.
- **What this bounds.** The defect is not a ≥1-frame positional
  regression at ~58 Hz sampling. It remains consistent with:
  (a) alternate-presented-frame staleness at a presentation rate
  ≈2× the DVR sampling (period-2 at >100 fps aliases to invisibility
  when the DVR samples every other frame and locks onto one parity);
  (b) a sub-frame positional oscillation of world vs camera (e.g. a
  temporal-reprojection convention that flips between frames — worth
  pixels, not frames); (c) an artefact confined to part of the image
  (GI/shadow layers) rather than the whole frame. All three are
  movement-gated and static-invisible. Discriminating them needs a
  controlled-rate moving-camera capture — the rig, instrumented
  (item 18).
- **Block outline:** not discernible in the video (he flies beyond
  outline reach in both gameplay segments). Rig reproduction at a
  known fractional camera position is the test (item 19).
- Fixmo adds: the flicker happens with **every** pack, not only the
  three first named — so the hunt is in the engine's core frame path
  (presentation / buffer rotation / per-frame state), not in any
  pack's interaction. His `latest.log` was never sent; it would still
  help confirm loader/Sodium versions and any one-time engine
  warnings (e.g. the CameraBob/CapturedProjection lines) on his PC.

## 18. His latest.log (received 2026-12-03 after the video): the rig was testing a different stack than his PC

Fixmo sent his `latest.log` (session 17:12:27–17:14:12 IST, SEUS
Renewed loaded) and the exact `Derivative [25.1.0].zip`. Mined facts:

- **Fabric Loader 0.20.1** — every 0.1.2–0.1.5 rig test ran
  NeoForge. **Sodium 0.9.3-beta.1+mc26.3** — the rig ran beta.2.
  sodium-extra 0.9.6-beta.1 also installed. Velorium 0.1.4 confirmed.
- **Iris 1.11.7+mc26.3 is installed alongside Velorium** (154 mods
  total). No Iris pipeline activity appears in the log — every pack
  load in it is Velorium's — but Iris's mixins apply, and one Sodium
  mixin rule line names both mods: "Force-disabling mixin
  'features.render.world.sky.LevelRendererMixin' … (added by mods
  [iris, velorium])". Co-residence is noted as a confounder, not (per
  item 19) the cause.
- **Zero Velorium WARN/ERROR lines in his whole session.** The
  CameraBob split reports healthy (the bob/tilt line, log line 525).
  **Upscaling off, temporal accumulation off** on his PC — the
  temporal-fold and upscaling suspects are cleared for his setup.
- Velorium detects the **same** Sodium terrain-hook shape on his
  beta.1 as on the rig's beta.2 ("legacy ShaderChunkRenderer shape
  (four-argument begin), legacy mixin applies") — the hook shape is
  not where the versions differ. What differs is one level deeper
  (item 19).
- The frame-cadence hunt the video motivated came back clean where
  it could be run: an instrumented build (FrameProbe, one CSV row
  per FrameState.advance) on the NeoForge rig recorded 30 advances
  with **perfect previous/current pairing (0/29 breaks), frameCounter
  steps of exactly 1, and exactly 1 chain draw : 1 renderLevel :
  1 frame-graph setup per advance**. No stale-frame, double-advance
  or buffer-parity defect exists in that path. (The probe did not
  fire under the Fabric rig's Knot launch — the Fabric frame entry
  evidently differs; the cadence verdict stands on the NeoForge
  recording plus the static-stability of his own video.)
- Derivative 25.1.0, tested directly for the first time (Fabric rig,
  the current build): **loads and renders its real scene** — the
  test room renders with correct geometry and shading, no red/green,
  no raw buffer. This replaces the 0.1.3 family-proxy verdict with a
  direct one: the exact pack is covered by the COMPAT-FS-1 fix.

## 19. SODIUM-CAMSUB-2: the 0.1.4 fix double-subtracts the fractional camera offset on Sodium builds whose translation already carries it (0.9.3-beta.1, 0.9.2) — the movement flicker, the wrong outline, and PTGI's empty voxel volume on his PC — FIXED in 0.1.6

Item 13's fix made the terrain reconstruction subtract
`of_CameraSubPos` (the fractional part of the camera position) from
every Sodium terrain vertex, because Sodium 0.9.3-beta.2 — the build
the fix was derived and verified against — keeps the fraction out of
its per-region translation and subtracts it in its own chunk shader
(`block_layer_opaque.vsh`: `position = (_vert_position + translation)
- u_CameraOffset`, with `u_CameraOffset` declared in `globals.glsl`).

Sodium changed that split mid-line. Diffing the shipped jars:

- **0.9.3-beta.1 (Fixmo's build) and 0.9.2**: no `u_CameraOffset`
  anywhere — no uniform, no subtraction. Their
  `DefaultChunkRenderer.getCameraTranslation` is
  `chunkBlockPos - cameraBlockPos - cameraPos` — **the fraction is
  folded into the per-region translation itself**. (Their
  `CameraTransform` int/frac split, truncation convention included,
  is otherwise identical to beta.2's.)
- **0.9.3 release, 0.9.3-beta.2, 0.9.3-beta.5, 0.9.4-beta.1,
  0.9.4-beta.2**: `getCameraTranslation` drops the fraction from the
  translation and the shader subtracts `u_CameraOffset` instead.

Velorium reads the per-region translation straight from Sodium's
draw data (the `OfSodiumRegion` push constant) and, since 0.1.4,
subtracts the fraction a second time in its own prologue. On beta.2+
that is exactly right. **On beta.1 it subtracts the fraction twice**:
every terrain vertex lands at world − camera − fract(camera) instead
of world − camera. One mechanism, all three of his symptoms:

- **Movement flicker on every pack.** The displacement is exactly
  fract(cameraPosition) (truncation convention): zero-to-one block,
  varying continuously as he moves and snapping at every integer
  boundary — the world slides against the camera and snaps back,
  "flickering me back". Standing still it is a constant sub-block
  shift nobody can see, which is why every static rig capture passed
  and why the video's triplet test found no whole-frame regression:
  the terrain layer alone is displaced, sub-frame, inside an
  otherwise correct frame.
- **Block outline wrong.** The outline is drawn through the game's
  own line path, which never had the error — so the box sits exactly
  fract(cameraPosition) away from the block face it should hug, and
  swims as he moves.
- **SEUS PTGI only partially working.** PTGI's shadow/voxel pass
  re-renders terrain through the same prologue; displaced vertices
  miss the exact block corners its voxeliser demands (the item-13
  test), so the volume comes back empty or wrong on his PC while
  the visible scene still renders — path tracing with nothing
  correct to trace.

**Fix (0.1.6).** The reconstruction now asks which convention the
running Sodium uses, reading the answer off Sodium's own chunk
shader (`SodiumCameraConvention`: the running build's
`block_layer_opaque.vsh` is loaded through the same multi-loader
walk the mixin plugin uses; `u_CameraOffset` present ⇒ subtract,
absent ⇒ the translation already carries it, do not subtract again;
unreadable ⇒ keep subtracting, as current builds require, with a
warning). The decision is logged once per launch in plain words.
Keying on the shader's content rather than a version string covers
every build in the table above, including future ones.

**Verification (his exact stack replicated in the rig: Fabric
Loader 0.20.1 + Sodium 0.9.3-beta.1 + lavapipe).** A server-side
datapack steps the player through four fractional positions facing
the test room's glowstone column (world x∈[0,1]) —
A (0.02, 120, −3.63), B (0.52, 120, −3.63), C (−0.48, 120, −3.63),
D (0.52, 120, −3.13) — and the column's image edges are measured in
the pre-fix build (0.1.6+fda668a344dd2366, the 0.1.4 prologue) and
the fixed build:

- **Before:** the column's centre sits 242 px left of its fixed
  position at B and 143 px left at D. In the before frames' own
  block scale (column width 452 px at B, 279 px at D) those are
  **0.54 and 0.51 blocks at fract(x) = 0.52** — the double-subtracted
  fraction, measured. At A (fract(x) = 0.02) the displacement
  collapses to ~23 px ≈ 0, as the mechanism predicts. The column
  also renders too close (B width ratio before/after 452/311 →
  apparent depth 1.63 against the true 2.37; the z fraction predicts
  2.37 − 0.63 = 1.74). The block outline floats off the targeted
  block onto the neighbouring stone (B and D frames,
  `evidence/0.1.6/dirbefore-B.png`, `dirbefore-D.png`).
- **After:** the column's centre lands at 644 px (B) and 634 px (D)
  against a screen centre of 640 — on the crosshair — and A and C
  land where their camera offsets put them; the outline sits on the
  crosshair's block (`evidence/0.1.6/dirafter-C.png`). The launch
  log carries the decision in plain words on this stack: "This
  Sodium build already carries the fractional camera offset in its
  per-region translation, so the terrain reconstruction does not
  subtract it a second time".
- **Beta.2 control:** on the NeoForge rig (Sodium 0.9.3-beta.2) the
  fixed build logs the other branch — "This Sodium build subtracts
  the fractional camera offset in its chunk shader, so the terrain
  reconstruction subtracts it the same way" — and composes the
  chain. The prologue it emits on that branch is the 0.1.4 line
  unchanged, so the 0.1.4/0.1.5 beta.2 regression evidence (item
  13's exact E12 volume map, IterationRP rendering, COMPAT-FS-1
  packs) carries over by construction. A fresh beta.2 screenshot
  pair was attempted twice and lost both times to rig-environment
  failures (a client killed mid-run; a service restart), so the
  beta.2 control rests on the branch log plus the identical
  generated code, stated plainly rather than dressed up.
- The instrumented FrameProbe used for the item-18 cadence check
  was removed again before release; the shipped jar contains no
  diagnostic scaffolding. The exact shipped build
  (0.1.6+42d0f5d7434fcf0e) was smoke-run on his stack afterwards:
  Derivative 25.1.0 renders its real scene with the column centred
  on the crosshair (`evidence/0.1.6/release-smoke-derivative-fabric.png`).

## Regression gate — 0.1.6 jar (scoped, per the partial-delivery instruction)

- His stack (Fabric 0.20.1 + Sodium 0.9.3-beta.1): terrain
  displacement measured 0.51–0.54 blocks pre-fix at fract 0.52 →
  centred on the crosshair post-fix; outline back on its block.
- Derivative 25.1.0 (his exact zip): loads and renders its real
  scene on the current build — the COMPAT-FS-1 verdict is now
  direct, not by family proxy (item 18).
- Sodium beta.2+ branch: generated terrain prologue byte-identical
  to 0.1.4's; 0.1.4's wins (E12 voxelisation exact, IterationRP,
  HRR) are on that branch and carry over.
- Frame cadence (item 18): pairing/counter/draw cadence proven
  clean on the NeoForge rig; no change made there.

## Still owed / next

- Fixmo's verdict on his RTX 5070 PC is the real gate for item 19,
  as it was for item 13: the rig proves the mechanism and the fix
  on his exact loader/Sodium combination, but lavapipe is not his
  driver. If any judder survives on his PC with 0.1.6, the
  remaining named suspects are the co-resident mods his log shows
  and the rig cannot fully replicate (Iris 1.11.7's mixins beside
  Velorium, dynamic_fps, vmp) — a test with those removed would
  separate them.
- The item-15 striped-GI cosmetic audit (cascade/colortex3 mip
  chain) is still open and untouched by this pass.
- Metadata URLs still point to github.com/velorum-shaders/velorum;
  the GitHub repo creation still waits on Fixmo's approval tap
  (parent agent owns delivery).


# 0.1.7 addendum (2026-12-03, user-reported on a real PC against 0.1.6)

## 20. His 0.1.6 session, mined in full: two packs dead on arrival, everything else clean

- Session 2026-12-03 20:18:27–20:22:01 IST: Fabric Loader 0.20.1,
  Sodium 0.9.3-beta.1, Velorium 0.1.6, 2560×1440, upscaling OFF at
  every load. The CAMSUB-2 convention detection fired correctly —
  the log's own line reads "This Sodium build already carries the
  fractional camera offset in its per-region translation, so the
  terrain reconstruction does not subtract it a second time" — so
  the double-subtraction behind item 19 is dead on his PC.
- Pack sequence in the session: iterationT 3.2.0 OK · SEUS PTGI E12
  OK · IterationRP-Shaders-Patched-v0.8.26 OK · Derivative [25.1.0]
  FAILED (world0/deferred, item 21) · EclipseShaders FAILED
  (composite1, item 22) · SEUS PTGI HRR 3 compiled (warnings only) ·
  SEUS-Renewed-v1.0.1 OK. Exactly two ShaderCompileExceptions in the
  whole 2,715-line log, and no other Velorium errors.
- Video (111.2 s, 2560×1440 AV1, ~59.7 fps; 1 fps frames plus
  full-rate motion metrics over all 6,645 frames): shader-menu
  browsing, then SEUS Renewed gameplay — bright, coherent flight
  over plains/savanna/river with the minimap up. Per symptom:
  (a) movement snap-back — the systematic per-frame reversal
  signature the pre-fix terrain displacement produced is NOT
  present: 15 sign-reversal pairs in 2,270 gameplay frames, the
  background level of his 0.1.5-session video's motion segments;
  (b) PTGI — E12 loaded clean in this session; (c) outline — not
  observable in this video (no block targeting shown). The one
  candidate artefact, a dark square on the ground at ~80 s, is NOT
  a defect: at native resolution the spot is a dark water/grass
  patch under motion blur (at most 9 near-black pixels in the
  region scan) — an artefact of the downscaled review frames.
- Correction to the item 18/19 Derivative verdict, recorded
  plainly: the rig's own 0.1.6 Derivative logs each contain 20
  ShaderCompileExceptions, including "world0/deferred did not
  compile, nothing of this pack will be drawn". Derivative's
  deferred stage was already broken in 0.1.6 on every stack; the
  "loads and renders its real scene" verdict was true only of the
  passes that survived it. The defect predates his PC report — the
  rig logs held it and it was missed.

## 21. UNIFORM-1: standard uniforms a pack reads but never declares were not declared by the engine either — Derivative's deferred died on 'frameTimeCounter' — FIXED in 0.1.7

- Mechanism: Derivative's lib/Head/Common.inc reads
  frameTimeCounter (in GetEndSunVector); world0/deferred's include
  tree never reaches lib/Head/Uniforms.inc, the header that
  declares it for the pack's other programs. The reference loaders
  prepend the standard uniforms to every stage, and the pack is
  written against that. Velorium's value side already answered
  every standard uniform by name from its catalogues, but the
  declaration side only injected the fixed-function members, the
  core matrices and the entity ids — so a used-but-undeclared
  standard uniform stayed undeclared and the stage died, taking
  the pack's whole deferred chain with it.
- Fix: a standard-uniform table (LegacyGlsl.STANDARD_UNIFORMS:
  every non-alias uniform the catalogues answer, with the
  reference declaration; the player-state flags the reference
  declares bool are declared bool, which keeps the catalogued int
  shape's std140 footprint), injected by GlslTranslator.ownBlock
  under the same used-and-undeclared rule as the core matrices,
  skipping names already lifted from the pack and keeping
  entityColor's overlay carve-out. Names the engine deliberately
  cannot answer (the UniformGaps list) are excluded, as are the
  of_* engine uniforms and the rewritten matrix aliases.
- Verified on his replicated stack (Fabric 0.20.1 + Sodium
  beta.1): Derivative 25.1.0 now compiles with zero
  frameTimeCounter errors, builds its full deferred chain and
  renders its real scene (glowstone wall with bloom in the test
  room); the translated deferred block carries
  `float frameTimeCounter;` as a proper member. The exact shipped
  0.1.7 jar was smoke-run the same way after staging.

## 22. RESERVED-1: a pack variable named `sample` died on the GLSL 460 reserved word — Eclipse drew nothing at all — FIXED in 0.1.7

- EclipseShaders composite1.fsh declares a local
  `vec3 sample = sampleHemisphereCosineDistributed(...)`. `sample`
  is a reserved word in GLSL 460 (the interpolation qualifier);
  the pack author's loader evidently accepted it, and Velorium's
  reserved-word renames covered only texture/sampler/image. One
  syntax error ("unexpected SAMPLE, expecting COMMA or SEMICOLON")
  killed the whole pack.
- Fix: the rename set gains sample→ofSample and filter→ofFilter,
  with a qualifier guard — `sample` standing in front of
  in/out/inout is the language's own qualifier and is left alone.
- Verified: the shipped 0.1.6 jar reproduces the exact failure on
  the rig (composite1 fragment:538, unexpected SAMPLE); the 0.1.7
  build compiles Eclipse with zero ShaderCompileExceptions and
  builds its chain.

## 23. PACK-BUG-1 (not an engine defect): Derivative's own gbuffers_entities vertex cannot compile on any loader — recorded, no engine change

- Entities.vert, under MULTICOLORED_BLOCKLIGHT == 1 (the pack's
  default), includes lib/util/voxelMapHelper.glsl, whose volume
  test calls maxOf and rcp — helpers defined only in
  lib/Head/Common.inc, which Entities.vert never includes (its
  fragment stage does). The vertex therefore fails standalone on
  the reference loaders identically, and entities fall back to the
  game's shader there too. On his PC the defect was masked: the
  pack died earlier at deferred (item 21), so the entity warmup
  never ran. With deferred fixed, the rig shows 33 warmup refusals
  — one per game pipeline variant the entities program was offered
  for — each degrading gracefully to the game's own shader for
  that draw, which is the reference behaviour. The pack's
  spider-eye voxel feature is dead on every loader until its
  author includes Common.inc in Entities.vert. No engine change:
  a loader must not invent pack-internal functions.

## Regression gate — 0.1.7 jar (scoped)

- His stack (Fabric 0.20.1 + Sodium 0.9.3-beta.1), rig-verified:
  Derivative — zero frameTimeCounter errors, full chain, renders
  its scene; Eclipse — zero exceptions (the 0.1.6 jar reproduces
  its failure on the same rig); SEUS PTGI E12 — full chain
  (11 deferred passes), zero exceptions, so the standard-uniform
  injection does not disturb a healthy pack.
- Sodium beta.2 branch: the class diff between the shipped 0.1.6
  jar and 0.1.7 is exactly GlslTranslator (with its inner classes)
  and LegacyGlsl. SodiumVertex and the convention check are
  byte-identical, so the 0.1.6 rule — the beta.2 terrain prologue
  byte-identical to 0.1.4's — survives untouched.
- Build identity 0.1.7+0c4e26229496a714, 778 classes; the class
  hash is identical to the rig-verified candidate build (only the
  version strings in the resources changed afterwards).

## Still owed / next

- Fixmo's verdict on his RTX 5070 PC is the real gate, as it was
  for items 13 and 19. If any judder survives there it is not the
  terrain displacement (dead, item 20); the remaining named
  suspects are his co-resident mods (Iris 1.11.7 beside Velorium,
  dynamic_fps, vmp), which the rig cannot fully replicate.
- The item-15 striped-GI cosmetic audit (cascade/colortex3 mip
  chain) is still open and untouched by this pass.
- Metadata URLs still point to github.com/velorum-shaders/velorum;
  the GitHub repo creation still waits on Fixmo's approval tap
  (parent agent owns delivery).

## 24. PORT-262-A: 26.2's VulkanDevice shader cache is a plain HashMap — Velorium's parallel warmup killed the pack-load worker with a ConcurrentModificationException — FIXED in the 26.2 build

- **Found:** first in-world pack load on the 26.2 port: "The
  pack-load worker died" — ConcurrentModificationException at
  HashMap.computeIfAbsent inside VulkanDevice.getOrCompileShader,
  reached from Velorium's parallel compile workers.
- **Cause:** on 26.3 the device pipeline/shader caches the warmup
  leans on are thread-safe; on 26.2 VulkanDevice.shaderCache is a
  plain HashMap (pipelineCache is an IdentityHashMap). The same
  Velorium warmup that is safe on 26.3 races on 26.2.
- **Fix (26.2 tree only):** GraphicsApi.DEVICE_COMPILE_LOCK — the
  port serialises its precompilePipeline calls on it, and
  VulkanDeviceGeometryMixin wraps both precompilePipeline and
  compilePipeline on the same lock, so Mojang's own callers are
  serialised too. After the fix: zero worker deaths across the
  whole 26.2 pack matrix.

## 25. SODIUM-ARENA-1: both 26.2 Sodium lines hardcode the arena stride from ChunkMeshFormats.COMPACT — Velorium's 32-byte terrain vertex crashed region upload ("Unsupported stride: 32") — FIXED in the 26.2 build

- **Found:** first Sodium terrain upload on 26.2:
  IllegalArgumentException "Unsupported stride: 32" at
  ArenaAggregator.getDataTypeForStride.
- **Cause:** Sodium 0.9.2 and 0.9.4-beta.1 for 26.2 both build
  their ArenaAggregator with the stride of ChunkMeshFormats.
  COMPACT (20 bytes on 26.2) baked in at construction. Velorium's
  extended chunk mesh is 32 bytes (COMPACT + a_BlockId,
  a_MidTexCoord, a_TangentFrame). Sodium 0.9.3 (26.3) reads the
  live format natively, which is why the 26.3 tree needs no such
  mixin. DataType.stride is load-bearing throughout allocation,
  so the correction has to land at construction, not at upload.
- **Fix (26.2 tree only):** new mixin sodium/MixinArenaAggregator
  redirects the VertexFormat.getVertexSize() call inside
  ArenaAggregator.<init> to ChunkMeshFormats.getCurrent()'s size
  (falling back to the format's own size when no current format
  is set). After the fix: terrain uploads and renders on both
  26.2 Sodium lines' convention branches.

## 26. SODIUM-PASS-1: 26.2 Sodium creates its own single-attachment terrain pass and validates it — the pack's multi-target pipeline was refused ("Render pass color attachment count must match pipeline color target state count") — FIXED in the 26.2 build

- **Found:** every Sodium terrain draw on 26.2 crashed the frame:
  IllegalStateException at RenderPass.setPipeline, from
  DefaultChunkRenderer.render.
- **Cause:** on 26.3 Sodium receives the LevelPass Velorium hands
  it (Velorium's own pass type, no attachment-count validation).
  On 26.2 DefaultChunkRenderer creates its OWN pass through the
  CommandEncoder convenience overload — one colour attachment
  (the target's) — and calls the real RenderPass.setPipeline,
  which validates the pipeline's colour-target count against the
  pass. A deferred pack pipeline declares several targets, so
  validation refused it. Two traps on the way to the fix: the
  hold must open AFTER ShaderChunkRenderer.begin() has chosen
  the pass's program (a HEAD inject reads the previous pass's
  state and opens nothing), and the match must NOT require
  Sodium's colour texture to equal the hold's first colour — the
  hold's colour 0 is the chain's colortex0, not the game's
  target, and redirecting the draw into the pack's targets is
  the entire point. The depth texture is the correct anchor.
- **Fix (26.2 tree only):** MixinDefaultChunkRenderer opens the
  GeometryHold at the createRenderPass invoke inside render()
  (the sampler feed stays at HEAD, where the legacy generation
  needs it), and GeometryHold.terrain() answers the descriptor
  overload for a creation labelled "Terrain" whose single listed
  colour is uncontradicted and whose depth equals the held
  depth, returning the held pass; RenderPassMixin keeps that
  pass's close() a no-op while Sodium holds it, as on 26.3.
  Verified: PTGI E12 and Derivative full runs, zero frame
  crashes, terrain drawn into the packs' targets.

## 27. VOL-1B (26.2, attempted and reverted): IntermediaryShaderModule.rebind() re-runs the VOL-1 dimensions validation — the correction compiles, but lavapipe dies compiling the resulting pipeline; the clean fallback is kept

- **Found:** IterationRP's root/composite5 failed on 26.2 with
  ShaderCompileException "Unsupported texture dimensions '3D'
  for sampler irradianceCache3D", thrown by 26.2's own
  IntermediaryShaderModule.rebind() — a second seat of the same
  validation VOL-1 corrects inside GlslCompiler.addToBindGroup
  (26.3's module class has no such second check).
- **Attempted fix:** a companion mixin applying the identical
  dimensions correction (0→1, 2→1) at the rebind seat.
  composite5 then compiled — and the game died deterministically
  ~150 s into every run, SIGSEGV inside libvulkan_lvp.so (a
  lavapipe native thread, no Java frames), at the point
  composite5's pipeline compiles. Reproduced 3/3 with the mixin,
  0/1 without it in the same phase, and once more with shader
  debug info off (not a debug-info interaction).
- **Disposition:** REVERTED before delivery. On this rig the
  choice is between one composite pass falling back cleanly
  (IterationRP renders; its irradiance-cache pass degrades,
  the same graceful shape as the shadow_text family) and a hard
  native crash. The fallback wins. Whether a real driver (his
  RTX 5070) compiles the corrected module fine is untestable
  here; the rebind seat and the correction are recorded so the
  fix can be re-landed the day a non-lavapipe run can judge it.
  FLAWLOG keeps the attempt so it is not re-tried blind.

## 28. TRANSLATE-NOVER-1 (fixed in 0.1.8, shared code): a shader file with no #version line killed the whole pack chain with a NullPointerException

- **Found (2026-12-04, during the 0.1.8 symptom-1 bisection):**
  `TranslationCache.keyOf` feeds `unit.version()` into the cache-key
  digest unconditionally. `IncludeExpander` leaves the version null
  when a shader file has no `#version` line, so `feed()` threw
  `NullPointerException: Cannot invoke "String.getBytes" because
  "<parameter2>" is null` (TranslationCache.java:297, via
  keyOf:252), `PackProgram.translate` wrapped it as "world0/final
  could not be translated", and the pack's ENTIRE chain was
  rejected — the game fell back to its own renderer even though
  every program in the pack was otherwise valid. Real commercial
  packs virtually always carry `#version`, which is why this never
  fired on a shipped pack; it fired on hand-written diagnostic
  packs and would fire on any real pack with one version-less
  file. The translator itself never reads the version (the
  expander strips the line; the emitter writes its own), so the
  null only ever mattered to the key.
- **Fix (shared tree, both 26.2 and 26.3):** `feed()` in
  TranslationCache treats a null string as empty. One line plus a
  comment; no other behaviour changes (a version-less unit and a
  unit with an empty version string key identically, and their
  translations are identical too, since the translator ignores
  the version).
- **Verified:** the diagnostic pack whose version-less final
  reproduced the NPE on 0.1.7 (chain rejected, fallback frames)
  loads its chain and renders its own output on 0.1.8
  (evidence/0.1.8/s1fix1-f15.png; log shows the chain line, zero
  translation failures, zero NPEs).

## 29. ATLAS-MELON-1 (OPEN): under full packs, distant grass/dirt faces render with a melon-patterned texture when an HD resource pack is active

- **Reported:** Fixmo, 0.1.7 session (2026-12-04): "when i look
  far the grass texture is bugged and looks like melon" — seen
  in Derivative and in Solas in his video.
- **Reproduced in the rig** (Derivative 25.1.0 + his
  "Velorium Path Tracing" resource pack, colour-only copy,
  grass staircase stage): faces nearer than ~28 blocks render
  correctly; beyond that, a per-face mosaic of faces renders
  with a full-face vertical-stripe pattern that template-matches
  the pack's melon_side sprite (correlation 0.74–0.80; the
  fetched pattern is the melon pattern, not a blend — a
  solid-colour test pack (grass side = red, melon = blue,
  dirt = yellow) still produced the detailed GREEN melon
  pattern on the far faces, so the wrong data does not come
  from the mip levels of the correct sprite either).
- **What it is NOT (each excluded by a controlled rig run):**
  not the raw geometry/atlas path (a minimal pack sampling the
  atlas plainly renders every face correctly at all distances,
  chain verified running); not the terrain sampler (same
  mosaic with Velorium's unfiltered sampler and with the game's
  filtered sampler via velorium/legacy-terrain-filter); not
  Derivative's GI (GI_SSDO + GI_RSM off makes it MORE visible);
  not TAA history (Temporal history bypassed — still striped);
  not MotionBlur (bypassed — still striped); not mipmapping
  alone (mipmapLevels:0 is clean, but the game's own renderer
  with the same atlas and mips shows a DIFFERENT wrong result —
  dirt-bleed — on the same faces, so the atlas mip chain is
  bleed-prone with 128x sprites generally, while Velorium's
  melon pattern under full packs is a distinct, stronger
  corruption); not Distant Horizons LOD terrain (mod absent,
  DhLods unusable, no dh_terrain in the log); not the pack's
  anisotropic/parallax tile path (ANISOTROPIC_FILTER is a
  hard-coded 0 and PARALLAX is commented out in Derivative's
  settings; its terrain fragment's default albedo fetch is a
  plain texture(tex, texcoord), identical in form to the clean
  minimal pack).
- **Still open:** the carrier sits inside what a full pack adds
  around the terrain draw (shadow pass + deferred chain +
  extended vertex inputs + block.properties table) — the
  bisection narrowed it to that set but did not pin the single
  mechanism in this pass. The per-face determinism (identical
  mosaic across runs and packs), the hard distance gate, and
  the mip engagement are the three facts any proposed mechanism
  must explain. Carried open; evidence in evidence/0.1.8/
  (s1hill/s1h4/s1h5/s1h6 frames + zoom + template-match data).
  Note for the next audit: several early bisection runs in this
  investigation were silently invalid (their diagnostic final
  shaders hit item 28 and the runs rendered via the game
  fallback); the conclusions above rest only on runs whose
  logs show the pack chain actually running.

## 30. PTGI-E12-EXPO (not an engine defect): the E12 "sink into darkness" after switching to SEUS PTGI E12 is the pack's own auto-exposure settling

- **Reported:** Fixmo, 0.1.7 session: "seus ptgi still doesnt
  work" — his video's E12 segment (t≈81–90) starts blown-out
  and decays to a dark, flat steady state over ~9 seconds.
- **Reproduced and bisected in the rig** (stock 0.1.7, dir018
  stage): terrain luma decays 150 → ~48 over ~150–400 frames.
  The decay follows E12's own exposure mathematics exactly:
  composite6's AverageExposure() reads the colortex3 mip chain
  at LOD avglod and integrates an EMA stored in colortex3.a at
  pixel (0,0) (rate 0.025 rising / 0.1 falling), composite7
  copies it to colortex7, and final.fsh divides by
  avgLum × 23.9 + 0.0008. Diagnostic packs verified the EMA
  follows the pack formula (target ≈0.20–0.22), the mip chain
  tracks the current scene (not stale garbage), and the chain
  composite6 → composite7 → final is end-to-end consistent.
  Freezing the exposure (DiagFF/DiagTA/DiagCA) makes the image
  flat from frame 0 at the SAME plateau (terrain ≈46–53) the
  live-exposure runs converge to. Disabling flips, TAA, or the
  surface cache changes nothing.
- **Verdict:** the settling is E12's designed behaviour (the
  EMA starts at 0, so the first frames are blown white; at his
  60 fps it settles in ~3–5 s, at the rig's ~1 fps it takes
  minutes). The steady state is the same state 0.1.5 verified
  outdoors (bounce light at ~87% of the sunlit floor). His log
  shows E12's full chain drawing with ZERO exceptions on
  0.1.7. What IS a defect in his E12 footage is the per-block
  dark/light checkerboard on lit terrain — the item-15
  striped/2x2 GI family at block scale — which remains the
  open actionable item (item 15's audit thread: the GI
  cascade/colortex chain), now with block-scale evidence
  (evidence/0.1.8/view84.png from his video).
- **Also from his log (full mine):** all 30
  ShaderCompileExceptions in the 2026-12-04 04:08 session are
  the known Derivative maxOf pack-bug family (item 23,
  PACK-BUG-1) — no new engine-side shader failures. Pack
  sequence: SEUS Renewed, IterationRP v0.8.26, Derivative
  25.1.0, Eclipse (now clean), SEUS PTGI E12 (0 exceptions),
  Solas V3.9, SEUS PTGI HRR 3 — every pack drew.

## 31. HRR-SPOT-FLICKER and ITER-JUMP-FLICKER (not reproduced in the rig in this pass; both carried open)

- **Symptom 3 — "ptgi hrr is flickering at some spots only"**
  (HRR 3, his 0.1.7 session; his video's HRR segment t≈103–117
  is bright and coherent in stills, so the flicker is temporal
  and localised). Rig attempt (0.1.8, Fabric rig, static
  camera, 120 s recording, 101 unique frames): HRR 3's chain
  runs with zero exceptions; per-pixel temporal variance is
  concentrated in the drifting clouds, the animated hand, and
  high-frequency foliage/water edges (path-tracing noise
  shimmer) — no discrete oscillating spot on terrain. At the
  rig's ~1 fps on lavapipe, HRR's temporal accumulation never
  converges the way it does at 60 fps, so the rig cannot
  separate pack noise from an engine flicker here; item 16's
  earlier clean verdict covered HRR 2.1, NOT HRR 3, and does
  not settle this report. OPEN — his RTX at 60 fps is the real
  gate; if it persists there, the next audit needs the exact
  flicker location (block/face) from him.
- **Symptom 4 — "in iterationRP when i jump the floor
  flickers"**: his video's IterationRP segment is creative
  flight over plains (t≈26–33); no clean isolated jump could
  be extracted from it, and the scripted-jump rig reproduction
  (datapack-driven Y oscillation across a block boundary while
  looking at a floor) was not completed in this pass. OPEN,
  untested — suspects unchanged (voxel/shadow volume
  re-centring as camera Y crosses block boundaries, shadow
  update cadence, temporal history invalidation on fast
  Y-fraction change).

## 32. GI-CHECKER-1 — FIXED in 0.1.9 (root cause: stale `texture.deferred.colortex0` directive overriding the GBuffer; see Pass-9/Pass-10 addenda at the end of this item)

Fixmo's report (2026-12-04, twice, with video): on SEUS PTGI E12
(0.1.8, his RTX PC) a sunlit hillside renders as a stark PER-BLOCK
checkerboard — blocks alternate blown-white / near-black; foreground
crushed dark with colour-noise speckle. Parent verified from his
frames (evidence/0.1.8/view84.png): severe, real. This entry records
the 0.1.9 hunt. The bar (finals pairing metric in the
Complementary/Derivative band ~0.09–0.14 with smooth per-block
light) was NOT met; no 0.1.9 build is shipped.

What the rig campaign (Fabric + Sodium beta.1, lavapipe, static
hillside scene, diag packs in testpacks/PTGI_E12D19*) established:

- The corruption is already present in deferred1's raw sample of
  colortex6 (pack PTGI_E12D19C1 snapshots it to colortex1):
  terrain pairing (16px block means, 2x2) tol0 0.32–0.34 across
  three runs, vs 0.014 for Complementary finals and 0.014/0.050
  for HRR 3 finals in the same scene. It does not grow through
  the filter cascade (deferred2 0.31, deferred5 0.27, deferred9
  0.30) — it ENTERS at deferred's colortex6 output or at
  deferred1's read of it. deferred writes the identical V to
  colortex4 (slot 0) and colortex6 (slot 2) in the same pass.
- colortex4 as sampled by composite (PTGI_E12D19R4B) shows
  full-screen fine HORIZONTAL RGB STRIPING instead of coherent
  GI — a second, differently-shaped corruption of the same
  value through a different reader. (The 16px pairing metric is
  blind to the striping; means average out. Do not trust the
  metric alone on relay images.)
- Stock E12 finals on the rig are also wrong vs a true Iris run
  of the same scene (Iris finals mean luminance 145.5, bright and
  healthy; Velorium 78.5, terrain crushed dark, fog-heavy,
  red/green striping in dark areas). With the engine's
  full-pass-barrier arm file the finals brighten to 124.5 (fog/
  exposure largely recovered) but the terrain stays dark and
  striped, and the C1 colortex6 reading is unchanged (0.316) —
  so a plain write→read visibility hazard is NOT the cause of
  the deferred-segment corruption.

Eliminated with evidence (do not re-chase): the TargetSchedule
ping-pong model and every pass's sampler sides (engine debug log:
deferred1 reads colortex6=alt, exactly the side deferred wrote;
whole cascade alternates correctly); write/read texture AND view
identity for colortex6-alt (identical objects on both paths);
the GLSL translator (cached translation of deferred emits
ofFragData0=vec4(V,saturate(w)), ofFragData2=vec4(V,1.) — same V;
deferred1's sample translates to textureLod(colortex6,uv,0.0));
the delivery machinery itself (synthetic MINI19 pack: deferred
writes constant RGB to slots 4/5/6, deferred1 relays colortex6 —
blue arrives bit-clean); buffer allocations (RGBA16F 1280x720,
1 level, both sides); format-token semantics (Iris maps the
pack's "RGBA16" to UNORM exactly as Velorium does); geometry
writers (no gbuffers program writes colortex6); blend directives
(none for deferred); the colortex6 mip chain (not mipmapped);
shadow-colour sampler filtering (matches Iris defaults); the
temporal-fold arm file (off).

Prime remaining suspect: the shadow-volume sampling transform
family (CAMSUB-adjacent). PTGI's GI is a voxel trace through the
shadow colour volume; the volume is block-granular, so a
sub-voxel misalignment between the volume Velorium renders and
the transform the pack samples it with makes alternate blocks
hit/miss exactly like the reported checkerboard, is stable for a
static camera, and would read as flicker in HRR (same volume
architecture) when the camera moves and cells flip. The rig's
integer-camera test was inconclusive (ocean viewpoint). Next
pass: visualise the outdoor voxel volume (shadowcolor atlas)
under Velorium vs Iris in the hillside scene, and diff the
shadowModelView/shadowProjection/cameraPosition uniform supply
against the reference at the same camera position.

Derivative (scope addition, his 2026-12-04 12:01 video):
characterised from the video as dark-region RGB row striping
(night: pitch-black terrain, sky filled with thin horizontal
rainbow stripes; day: striping + white flecks in shadowed
terrain). NOT reproduced on the rig: Derivative renders clean,
healthy frames in the same scene by day and by true night (the
rig world's datapack pin `time set 6000` had to be rewritten to
reach night at all — see work019/setstate.py). The only
Derivative exceptions on the rig are the known maxOf pack-bug
family (graceful fallback, same as reference loaders).
Characterised-but-open; possibly the same buffer-delivery family
under real-driver parallelism at 60 fps, unproven.

Melon glitch (item 29): the new video is inconclusive at its
distances/codec (distant grass shows pale/green per-block
alternation but the melon_side mosaic is not separately
resolvable). Item 29 stands unchanged: reproduced, carrier
unpinned.

HRR flicker (item 31): from the new video (HRR segment
t≈95–117) the artefact presents as grass-TOP faces on terraced
hills alternating blown-white vs dark in a regular per-block
pattern, stable across a 12-frame contact sheet — i.e. in this
footage it looks like the same static per-block binary-light
defect as PTGI's, which reads as flicker in motion. On the rig,
HRR 3 finals are reference-grade smooth (pairing 0.014/0.050) in
the test scene. Localisation delivered; a shared-cause fix
(shadow-volume family) should be re-tested on HRR after the
checkerboard fix lands.

Passes 2–4 addenda (full reports: evidence/0.1.9/FINDINGS-PASS2.md,
-PASS3.md, -PASS4.md): pass 2 voided the "Iris reference" (Iris is
inert on this rig; the 145.5 baseline was vanilla) and eliminated
the fract-registration family, shadow GS delivery and the uniform
supply. Pass 3 cleared the shadow draw set (the "gaps" were the
rig's starved chunk queue), the shadow→deferred relay and the
trace origin. Pass 4 cleared the in-march sampling: shadowcolor
has no mip chain by the pack's own declaration and its LOD 3/4
reads clamp texel-exact to LOD 0 (D24 Panel C); forcing every
nonzero-LOD shadow read in the trace to LOD 0 leaves C1 pairing
unchanged (0.289 both, D24Z A/B); the deferred segment's
shadowcolor sampler is measured LINEAR in situ (D24B Panel F ramp
255→30 over ~0.5 texel); the per-frame seed refreshes while the
bias stays fixed, so the seed is not the source. NEXT SUSPECT
(pass 5): the volume's RGB surface-cache payload and its
cross-frame feedback loop (shadowcolor1 → deferred10 → shadow
pass → shadowcolor0.rgb) — the one trace input never diffed;
every pass so far audited only the alpha material codes.

Pass 5 addendum (full report: evidence/0.1.9/FINDINGS-PASS5.md):
the RGB payload and BOTH feedback loops are CLEARED. (i) The D25
dump of per-column top-cell RGB from shadowcolor0 and shadowcolor1
shows no parity pattern (checkerboard amplitude ≤0.011 on every
channel vs the ~0.3+ a binary light field would give; near-zero
fraction 0.002) — the stored field is terrain albedo, unpatterned.
(ii) Sever S (both traces' shadowcolor RGB forced to neutral 0.5,
codes untouched): C1 pairing 0.308 vs stock 0.289 — no effect.
(iii) Sever H (the trace's real cross-frame feedback — the
reprojected colortex5 GI-history read C() at march hits — forced
to zero): C1 pairing 0.289, identical to stock. (iv) Cold start
(10 s settle) pairing is 0.414 — the bias is at full strength on
the earliest frames and dilutes with accumulation, so it is born
inside a single frame's trace, not in any loop. CORRECTION to the
pass-4 topology: shadowcolor0.rgb is written by the shadow pass
directly from terrain albedo²; deferred10 is a screen-space
program (DRAWBUFFERS:3) that never touches the volume; the only
feedback into the trace is the colortex5 history read, now
cleared. NEXT SUSPECT (pass 6): the trace's own arithmetic under
Velorium's GLSL→SPIR-V translation — the DDA march stepping and
per-cell hit test have never been diffed against a reference
execution; a deterministic single-ray probe (D26) vs a CPU DDA is
the suggested instrument. Tree still clean 0.1.8; nothing shipped.

PASS 6 ADDENDUM (2026-12-04, FINDINGS-PASS6.md): the DDA march
arithmetic is INNOCENT on this rig. D26F probe (pack
testpacks/PTGI_E12D26F): the pack's own p()/i()/d() extracted
verbatim from deferred.fsh, executed in final.fsh over an analytic
synthetic volume; 4,800 fixed rays (60 directions incl. near-axis
specials, tie-engineered origin fractions 0.49999997/0.9999999,
20 origins). CPU reference = the same GLSL semantics transcribed
op-by-op in float32 (no FMA, no reassociation). Result: 949 CPU
hits; ZERO hit/miss verdict flips in 4,800 rays; ZERO code
confusions (30 vs 42 never cross); every field deviation is a
smooth function of the byte VALUE (0 at ≤11, +1 mid, +2 high) that
is IDENTICAL on the hit-code byte — a literal the shader only
copies — proving the residual lives in the screenshot
presentation path (spatially-varying transform; first D26 attempt
via the colortex relay was unusable for byte work), not in the
march. cellY never deviates by 2 across all 949 hits: no
one-cell over/undershoot population. With this, every stage of
the trace executable on this rig is verified — inputs (passes
1–5) and now the arithmetic itself. REMAINING SPACE: the driver's
execution on real hardware (NVIDIA Vulkan compiler's FMA
contraction latitude at exact cell-boundary ties is the named
mechanism; llvmpipe does not reproduce it). Decider: run the SAME
D26F probe pack on Fixmo's RTX under 0.1.8 and diff with
work019/d26fanalyze.py, with an Iris/OpenGL run of the same probe
as control; if the probe matches there too, the next instrument
is a volume-content dump captured on his PC at 60 fps. No 0.1.9
build staged; nothing shipped. Tree still clean 0.1.8.

**Pass-6 addendum (2026-12-04, Fixmo's RTX — the decider test,
FINDINGS-PASS6-ADDENDUM.md):** the D26F probe ran under 0.1.8 on
Fixmo's RTX 5070; two captures (2560×1440 mid-compile, 2340×1294
post-compile, mutually confirming) decode via a spatially-varying
gain calibration the stock analyser needed for his presentation
path. Verdict (B): the RTX's march matches the CPU DDA — 0 code
confusions, no stepped-axis ±1 population, no tie-fraction
concentration; the FMA-contraction hypothesis is excluded as the
checkerboard's cause. One genuine residual: 6 long rays (steps
53–59) the RTX misses where CPU + lavapipe hit, identical in both
captures — real, one-directional, ~0.13%, not tie-linked, ~200×
too rare to be the checkerboard. The trace arithmetic is now
exonerated on both drivers. Remaining untested space: the volume's
contents as consumed on the real driver at 60 fps — next
instrument D27 (on-PC volume dump, spec in the addendum). No
0.1.9 build staged; tree still clean 0.1.8.

**Pass-7 addendum (2026-12-04, D27 on Fixmo's RTX —
FINDINGS-PASS7.md):** the D27 volume dump ran under 0.1.8 on
Fixmo's PC in his hillside scene (single capture, 2560×1440; the
second, temporal-agreement capture was not sent). Decoded with
the spatial-gain method (T/S separated jointly on the ramp; S a
tensor poly anchored on fill blocks + ramp row): occupancy
3896/3896 measurable columns = 100% (200 columns masked by the
un-hidden Xaero minimap), top heights a smooth heightfield
(|Δtop| median 0/1, p95 2/4), rgb0 adjacency variation 0.281 vs
the rig baseline's 0.280, and the full alternating-parity battery
at rig-clean levels — code0 +0.0007, top +0.0004, rgb0 luminance
+0.0034, worst channel (rgb1 B) +0.0179, all ≥17× below the
~0.3 binary scale. Verdict (B): the volume is NOT checkerboarded
on the real driver at 60 fps; volume production is exonerated on
both drivers, joining the march arithmetic (pass 6 + addendum)
and every trace input (passes 1–5). The one unmeasured space
left is the deferred segment's consumption as executed on the
real driver at 60 fps (passes 1–5 cleared it only on lavapipe at
~1 fps). Next instrument: a D19C1-style raw colortex6 snapshot
pack for his PC to confirm pass 1's localisation there, then a
D26F-style deterministic probe over the deferred trace's sampling
path on his PC. No 0.1.9 build staged; tree still clean 0.1.8.

**Pass-8 addendum (2026-12-04, D28 on Fixmo's RTX —
FINDINGS-PASS8.md):** the D28 colortex6 snapshot ran under 0.1.8
on his PC (single capture, 2560×1440; his presentation was
effectively identity — ramp 0/128/255, fitted gain 0.982–1.002,
fill exactly 255, so the decode is certified). The decoded
buffer is empty except for water: mean luminance 0.00006 (rig
day 0.051–0.055), and the only nonzero blocks are 17/12,160
(0.14%), all byte-identical (0, 0, 0.599) — E12's water
constant (rig ocean: (0, 0, 0.603)), at the position of the
pond in his scene. Pairing is degenerate on an empty field
(tol0 0.98–0.99 pairs trivially; neither the defective nor the
clean band applies). BUT his context capture shows the scene
was **midnight + heavy rain**, and a rig control run this pass
(D28, tod 18000, rain, 200 s settle) proves the confound is
real: at midnight in rain the rig's colortex6 also contains
only the water constant above the encoding floor (byte 1 ↔
v ≈ 0.0109) — 99.9% of terrain texels at raw byte ≤1 vs 76.3%
≥ byte 2 by day; moonlight GI lives under the floor. Verdict
(B): the capture is consistent with a healthy night buffer;
pass 1's localisation is neither confirmed nor refuted on his
PC. Retest folded into ONE ask (he already has the pack): same
hillside, `/time set day` + `/weather clear` first, D28,
compiled + 10 s settle, F1, two F2 screenshots. Day terrain
sits 20–50× above the floor in this instrument, so the retest
is decisive either way. No other PC capture outstanding. No
0.1.9 build staged; tree still clean 0.1.8.

**Pass-9 addendum (2026-12-05, FINDINGS-PASS9.md):** pass 1's
localisation OVERTURNED. The GI trace path is healthy end-to-end;
deferred10 receives colortex0 ≈ 0 (black "albedo") for opaque
terrain through the whole deferred segment, collapsing both
lighting terms (GI × albedo, sun × albedo). Finals terrain
luminance E12 = 35 vs HRR = 111, sky ≈ 200 both. The C1 tol0
metric is NOT a checkerboard detector (dominated by by-design
sky/ocean darkness) — do not use it. Pass 9's proposed mechanism
(scene-seed / split-half) was superseded by pass 10; its
measurements stand.

**Pass-10 addendum (2026-12-05, FINDINGS-PASS10.md) — ROOT CAUSE
AND FIX:** PTGI E12's shaders.properties line 29 declares
`texture.deferred.colortex0=textures/Caustics.png` (stale: E12's
deferred caustics code samples colortex6.a / colortex4, never
colortex0). SamplerPlan.standing() retired a pack-supplied texture
once the chain writes that target, but only for writers in the SAME
stage — the colortex0 writer is the geometry (gbuffers) stage, so
the directive survived into every deferred program and PackPass
bound the Caustics.png sprite sheet in place of the real colortex0
GBuffer. deferred10's "albedo" was the caustics sheet at screen
coordinates — (0.013, 0.013, 0.058), dark blue; its animation grid
is the visible striping; both lighting terms collapsed. On Iris
the chain target binding wins for colortexN, so the directive is
inert there; HRR 3 ships it commented out and feeds caustics via
colortex10 (a target nothing writes), so HRR was never poisoned.
Evidence: composite tap (D30C0) read the full correct albedo from
the real colortex0; target-0 aliasing refuted at source; magenta
sentinels (D31–D32) appeared nowhere downstream because no
deferred reader was bound to the real target; the same sentinel
on HRR (D36) blazed magenta in finals. FIX (engine-side, one
site): SamplerPlan.standing() now also retires, for deferred and
composite programs, every colour target written by the chain's
geometry programs (shadow excluded). Unwritten-name feeds are
untouched — HRR's colortex10 caustics feed still binds. The
pass-10 diagnostic arms (deferred-rerun, deferred-move) were
removed. VERIFIED on the rig: stock E12 finals terrain luminance
89.7 / 93.2 / 92.4 (crushed baseline 27.8–30.2; Iris reference
80.0–80.9; target band 80–110) with smooth per-block lighting;
D29ALB tap shows deferred10 sampling the true terrain albedo.
Matrix vs 0.1.8: HRR 83.4–93.6 draws; Derivative 118.1 draws
(37 exceptions = known maxOf family, unchanged); Complementary
110.3, zero exceptions; IterationRP draws, zero exceptions;
Solas not extracted on the rig, unrun. Staged as 0.1.9 (26.3):
velorium-0.1.9_mc26.3.jar (0.1.9+31b2b60c4500be63, 778 classes) +
source zip. The earlier passes' shadow-volume / driver-FMA /
seed theories are all superseded by this mechanism. The HRR
flicker note above should be re-tested against 0.1.9 on his PC —
if it shared this cause (a supplied-texture override in HRR's
chain), it is fixed by the same change; the rig could never
reproduce it.

## 33. 0.2.1 ROUND (2026-12-05): iterationT cloud regression NOT REAL; E12-END-DAYLIGHT is pack behaviour on faithful delivery (not an engine defect); Derivative night signature still rig-unreproduced with the fold variable eliminated

Three items from Fixmo's 2026-12-05 reports were executed on the rig
(evidence: evidence/0.2.1/RESULTS.md). No engine code changed; no
0.2.1 artefacts staged.

(a) ITERATIONT-CLOUD-RETIREMENT (suspected, refuted): the fear was
that item 32's SamplerPlan.standing() retirement breaks iterationT
3.2.0's sampler3D cloud-noise feeds (texture.deferred.colortex4/6 →
VolumeAtlas). A/B (0.1.8 vs 0.2.0, same scene, 200 s settle): clouds
identical (sky-band cloud fraction 0.234–0.241 vs 0.238–0.242; cloud
mean colour identical; 0 compile exceptions both). Mechanism:
VolumeFlattening rewrites the sampler3D declarations to
ofPackTexture_-prefixed sampler2D at translation time, and
SamplerPlan.classify() returns PACK_TEXTURE for that prefix — the
retirement of the bare names is never consulted for the forged
bindings. The conditional SamplerPlan exemption fix was therefore
NOT implemented.

(b) E12-END-DAYLIGHT (not an engine defect): E12 renders an Overworld
day sky, clouds, directional sunlight and an ocean-toned void horizon
in the End (reproduced on the rig; iterationT renders the End
correctly on the same build). Localised three ways: the game's own
26.3 data gives the End NO sun angle (the day timeline does not apply
there; SUN_ANGLE default is 0.0°, sky_color #000000, fog #181318,
sky_light_factor 0.0); the decompiled Iris CelestialUniforms reads
the same attributeProbe with the same +90° convention and the same
celestial construction, and uses its End end-flash shadow light only
for packs that support end flash (E12 does not); a diagnostic E12
copy (final.fsh → uniform bands) measured the delivered values in
the End: sunAngle 0.251, skyColor (0,0,0), fogColor ≈ #181318,
shadowLightPosition == sunPosition. Delivery is faithful; E12's
atmosphere is a pure function of sunAngle/sun position and its math
reads the End's defined values as noon. It has no world1 folder and
no End branch. Any "fix" would mean falsifying uniforms per-pack —
rejected. If Fixmo wants E12's End dark, that is a pack-side property
of SEUS PTGI E12 on every loader, not a Velorium bug.

(c) DERIVATIVE-NIGHT-FOLD (attempt, negative): the Dec-4 night
signature (dark-region RGB row striping, rainbow sky, white flecks)
was attempted once with the only new variable since, the 0.2.0
temporal fold: Potato seed (fold verified OFF in log) vs Balanced
seed (fold verified ON). Neither arm shows striping (dark-region
row-alternation ≤0.08 DN both) or flecks; the landed framing had no
sky pixels, so the rainbow-sky component was not judgeable. The
signature stays in the item-31 class (reported on his PC, never
reproduced on the rig); the fold is eliminated as its variable.

## 34. TEMPORAL-DELIVERY-AUDIT (2026-12-05): previous-frame/history delivery for dimension chains PROVEN CORRECT against the Iris contract — the iterationT End shimmer is not a delivery defect; no fix shipped

Deep static audit of the temporal delivery contract (evidence:
evidence/0.2.1/AUDIT.md), targeting item 33's open suspect —
iterationT's world1/composite7 TAA self-feedback on colortex7.
Findings: (a) TargetSchedule's static flip walk reproduces Iris's
BufferFlipper semantics exactly (opposite-side writes, default flip
unless flip.<pass>.<buffer>=false, explicit-true flips, including
the double-flip quirk for a written buffer declared =true);
copyBack at frame end covers flippedAtEnd ∩ persistent, the same
set Iris builds swap passes for. Hand trace of colortex7 in world1
(deferred1 writes ALT → composite5's explicit flip → composite7
reads MAIN / writes ALT → swap copy) matches the rig-built plan
verbatim (log: "world1/deferred1 writes colortex7 alt",
"world1/composite7 writes colortex7 alt", persistent [2, 7]).
(b) CameraShift is a line-for-line port of Iris's
CameraPositionTracker; advance() runs once per frame before any
pass; first frame in a dimension seeds previous := current.
(c) frameCounter: identical +1/frame, identical 720720 wrap;
iterationT's taaJitter is a pack custom uniform over
frameCounter % 16, fed by that counter. (d) No dimension-specific
branch exists in temporal/history/uniform delivery; two benign
divergences from Iris act only on the dimension-entry frame
(history restarts clean on re-entry instead of blending one frame
against the previous visit's targets; frameCounter restarts per
entry instead of per first pipeline creation). The shimmer remains
item-31 class: pack-TAA-design-on-end-stone or real-driver-only.
No engine change, no 0.2.1 artefacts.

## 35. PASS-2 AUDIT + SYNC HARDENING (2026-12-05): the layers item 34 did not cover — formats, synchronisation, the temporal fold, sampling — audited for the iterationT End shimmer; three proven clean, the fold exonerated by A/B, one real barrier defect found and fixed in 0.2.1

Second pass (evidence: evidence/0.2.1/PASS2.md), commissioned after
item 34's no-defect verdict was rejected. (1) FORMATS CLEAN:
iterationT declares formats only via per-dimension composite.fsh
`colortexNFormat` lines; world1 colortex7 is declared RGBA16 and
allocated RGBA16_UNORM in both slots — Iris's own table maps RGBA16
to GL_RGBA16 (unsigned-normalised), so no float downgrade exists on
either engine; the fold's history surfaces are RGBA16_FLOAT as
designed. (2) SYNCHRONISATION: the end-of-frame copyBack of
persistent targets is safe (GENERAL layouts throughout the 26.3
backend; the copy is not redirected and trails Mojang's full
barrier). One provable gap elsewhere: the substituted
pass-close barrier in VulkanCommandEncoderMixin named no
shader-buffer access, although render passes bind storage buffers
and PackCompute's own barriers carry those bits. FIXED in 0.2.1:
srcAccessMask 17179870464 → 17179870528 (+SHADER_WRITE),
dstAccessMask 30064779136 → 30064779232 (+SHADER_READ |
SHADER_WRITE) — strictly strengthening, still far narrower than
the full barrier it replaces. Explicitly NOT claimed as the
iterationT fix: the pack declares no SSBO or storage image
anywhere, so this cannot be in its causal path; it hardens packs
that do use storage buffers across passes. (3) TEMPORAL FOLD
EXONERATED by rig A/B (iterationT End, 59% scale, mode OFF, only
the temporal-fold file differing; 200 s settle, rotating pin,
INVESTIGATION mask method): fold OFF median frame-to-frame DN
18.0 (recurring exposure-scale swings, p95 up to 98) vs fold ON
2.5 (no swings) — the fold's 0.9-history blend damps the base
chain's instability instead of causing it. The instability lives
in the pack chain at rig frame rates with the fold entirely out
of the path. Noted, not changed: fold history is not reset on
dimension entry (one-off transition blend only). (4) SAMPLING
CLEAN for the End: colortex7 binds LINEAR / clamp-to-edge /
no-mips, matching Iris's RenderTarget contract exactly. One
cross-chain divergence recorded for a future pass: Velorium binds
NEAREST for 32-float formats where Iris binds LINEAR — bites only
iterationT's Nether (world-1) colortex7 (RGBA32F); not changed
here because 32-float filterability is device-dependent and needs
the capability gate, and it cannot affect the End chain.
0.2.1 staged for both MC versions (barrier fix instruction-
identical in both compiled classes, modulo the port's package
mapping; source files differ only by the same mapping). Rig
sanity on the 26.3 jar: E12 Overworld terrain luminance
100.3/95.9 (healthy band, checkerboard absent, 0 compile
failures); iterationT Overworld clouds unchanged (fraction 0.731
vs 0.732 on 0.2.0, cloud mean within 0.15 DN); iterationT End
static scene unchanged (view luma 86.6 vs 83.9, 0 failures).
Rig-hygiene note: two earlier sanity attempts were invalidated by
rig state, not product — a leaked per-tick End pin in dir018's
tick.mcfunction (restored from tick.mcfunction.bak021) and an
Xvfb:98 death on a service restart. The iterationT End shimmer
itself remains item-31 class: with routing (34) and now formats,
sync, fold and sampling all cleared, the engine-side candidate
space is exhausted; what remains is the pack's own TAA design at
real-GPU frame rates, which lavapipe can magnify but not
reproduce at 60 fps.

## 36. PASS-3 (2026-12-05): presentation timing + taaJitter evaluation audited CLEAN; experimental End fold mitigation built as 0.2.2-EXP (not a release)

Third pass on the iterationT End shimmer (Fixmo confirmed it
persists on 0.2.1, as expected — item 35 states 0.2.1 was never
the End fix). Full evidence: evidence/0.2.1/PASS3.md.
(A) PRESENTATION + JITTER — CLEAN, no provable defect. The pack's
taaJitter custom-uniform chain was run through the shipped 0.2.1
classes' own evaluator in a harness: taaJitterIndex cycles 0–15
exactly and taaJitter reproduces the pack's 16-entry offset table
to all five printed decimals in both components across two full
cycles; the FrameState wrap at 720720 is phase-continuous
(720720 ≡ 0 mod 16). Operator parity with Iris is
bytecode-identical where it matters: remainder is irem/frem in
both engines, the multi-condition if carries the same
fallback-inside-the-loop quirk in both (unobservable for pure
arguments), and neither engine has an integer divide. Advance
ordering is same-frame (counter increments before customs update,
before any pass draws). Presentation: the 26.3 client's
renderFrame acquires once, renders once, presents exactly once
iff acquired; Velorium contains no present-mode/vsync/swapchain
code at all. Every decoupling path (pack unwanted, surface
invalid on resize, reload, dimension change, mid-render stop)
coincides with a history invalidation or chain rebuild — entry
frames only. Driver-level drops under a non-FIFO present mode
are outside engine control, identical for every loader, and
cannot corrupt this TAA, whose reprojection is indexed by
rendered frames on both sides. With items 34 (routing), 35
(formats/sync/fold/sampling) and now presentation + evaluation,
the engine-side candidate space is closed at every layer.
(B) MITIGATION — 0.2.2-EXP, staged separately, NOT a release
(velorium-0.2.2exp_mc26.3.jar identity 0.2.2exp+a9e4bb72649fda20;
velorium-0.2.2exp_mc26.2.jar identity 0.2.2exp+4d4c28852f5b8d3c;
MITIGATION.md alongside; gradle.properties restored to 0.2.1).
Two changes, both in the temporal fold, both trees, verified
instruction-identical in the compiled classes modulo the port's
package mapping: (1) fold history now resets on dimension entry
(fold() takes the dimension id; a change restarts the fold
unprimed) — the real if minor defect items 34/35 noted, fixed
unconditionally; (2) an End-only stronger damping profile,
active only with the fold enabled in minecraft:the_end:
new-frame weight 0.10 → 0.05 and the variance-clamp box pulled
halfway towards the current pixel (of_ClampTighten 0.5; block
stays 32 bytes). Rationale is item 35's measurement: the fold
damps this instability ~7x at rig rates. Rig verification on
the EXP 26.3 jar: E12 Overworld clean (terrain luminance
96.5/99.0/95.3, checkerboard absent, 0 compile failures);
iterationT Overworld clouds unchanged (fraction
0.731/0.731/0.732 = controls, 0 failures). The two End runs
(static ±3 DN; fold-on engagement) were NOT completed: three
attempts were destroyed by VM memory exhaustion while a
parallel investigation's clients ran back-to-back on the same
host (one heap OOM in the integrated server, two kernel
kills) — recorded as outstanding in PASS3.md, to be run when
the rig is free. Bound on the gap: the fold-off End
configuration executes no changed code (the fold is never
called with upscaling off), and the End profile + reset are
verified in the compiled classes. The build's 60 fps effect
remains unverifiable on lavapipe by construction; it goes to
Fixmo explicitly as an experiment, and the release line stays
at 0.2.1 unless he confirms the End is calm under it.

## 37. DERIV-BLACK-ENTITIES (FIXED in 0.2.3 — verified on rig, staged; resolution at the end of this item): animals render pure black under Derivative 25.1.0

Fixmo 2026-12-05: "in derivatives shaders, animals look black full
darkness". Full write-up: evidence/0.2.1/BLACK-ANIMALS.md.

REPRODUCED on the rig (shipped 0.2.1, Derivative 25.1.0, daylight, herd
area of the test world): an animal at close range renders as a
pure-black silhouette — measured avg RGB (2,3,1), 98% of pixels < 12 —
while terrain, water and the player's hand render normally in the same
frame (evidence/0.2.1/black-animals-deriv-full.png + crop). His two
2026-12-05 videos contain no Derivative segment and no black animal
(video B's pig/sheep are normally coloured), so the report rests on his
word + this reproduction.

LOCALISATION: the carrier is item 23's pack bug meeting the engine's
fallback split. Derivative's gbuffers_entities vertex cannot compile
under the pack's own defaults on ANY loader (voxelMapHelper calls
maxOf/rcp/saturate from Common.inc, never included — 33 warmup refusals
in this round's logs too). Iris absorbs that bug by synthesising a
vanilla-equivalent program INTO the chain's GBuffers, so the entity's
albedo lands in the pack's albedo target. Velorium instead hands the
refused draw back to the game's renderer and carries it in via the
scene seed (built for entities=off). Derivative's albedo lives in
colortex6 (DRAWBUFFERS:673) and its deferred programs never read the
seed's colortex0, so with the entity program refused, nothing writes
the animal into colortex6/7/3 while its depth reaches the chain — the
deferred pass shades cleared-black albedo: a black silhouette. Black
therefore enters at the GBuffer stage, not in lighting/tonemap.

FIX (designed, NOT shipped — unverified): (A) bounded — composite the
seeded game-drawn colour into the pack's declared albedo target at
covered pixels when a geometry program is refused; (B) complete —
Iris-style synthesised fallback programs (a new subsystem). Either
needs rig verification (DiagAlb colortex6 tap at an animal stage,
vanilla + Complementary controls, E12 luminance sanity, matrix spot
checks) before staging; the 0.2.2 number is PASS3's EXP build, so a
verified fix would stage as 0.2.3. Pack-side workaround for the record:
Derivative's bug vanishes with MULTICOLORED_BLOCKLIGHT off, which lets
its real entity program compile.

RIG BLOCKER: from ~18:55 IST every client (incl. a known-good config)
was killed ~1-2 min after launch during login — the same VM-memory
hostility item 36 records from the PASS3 side. The DiagAlb/control
confirmations are queued first for when the rig is free.

RESOLUTION (2026-12-06): the §3 localisation above is corrected in one
respect (BLACK-ANIMALS §6.1): for Derivative the seed target IS the
pack's albedo target (colortex6, DRAWBUFFERS:673) — the animal's
game-drawn colour reaches the chain; what it lacks is its lighting
companions (the seed's extras leave colortex7/colortex3 cleared at
seeded pixels, lightmap (0,0)), so deferred shades it to black. FIX
SHIPPED as option A's end-of-frame variant: new FallbackFrame class —
when any geometry program of a chain is refused, the game's drawn
colour is snapshotted at seed time through the seed's own gate and
composited over the finished picture; chains whose programs compile
are bit-identical. VERIFIED on the rig in a pinned pen scene
(Derivative, default settings): fixed build — cow-body interiors avg
(65,60,53)/(70,67,58), ~3% of pixels <25; shipped-0.2.1 paired
control, same scene — avg (13,17,16), 95.3% <25 (black silhouettes).
Matrix clean: E12 (terrain luminance 101–117, no checkerboard),
iterationT (clouds unchanged), Complementary — FallbackFrame inactive
for all three. Ported to port262 (mechanical-mapping proof +
compile clean) with an identical class delta. STAGED as 0.2.3 in
~/workspace/velorum-release/ (26.3 jar identity 0.2.3+f38e69541c3275b9;
26.2 0.2.3+d0d20c2e6757a46f; source zips for both). NOTE: the staged
0.2.3 also carries item 36's 0.2.2-EXP fold changes, because the build
tree was never reverted — flagged in BLACK-ANIMALS §6.5 for the
shipping decision. Item 37 CLOSED (pending Fixmo's confirmation on
his PC, per standing practice).

## 38. OSCILLATION LOCALISED (2026-12-06): the rig-side iterationT End instability (item 35's DN-18, fold OFF) is the pack's stochastic GI/AO noise read by its own auto-exposure, with the exposure smoothing saturated at rig frame rates — no engine delivery defect; no fix staged

Item 35 measured the chain unstable on the rig (median DN 18.0,
exposure-scale swings p95 98, fold OFF) but never localised which
quantity oscillates. This pass tapped the world1 chain per presented
frame with a diagnostic pack (composite8 writes its measurement,
its mip-average input, the applied exposure, frameTime, and grid
means of colortex7/colortex1 into the colortex2 strip; final draws
them as swatches). Four 120-frame runs on shipped 0.2.1 (fold OFF,
upscaling OFF, End pin scene): rotation + static at renderscale 59,
static at 100, static at 59 with the pack's MANUAL_EXPOSURE on.
Full evidence: evidence/0.2.1/OSCILLATION.md, series in
evidence/0.2.1/osc/.

FINDINGS: (1) The first oscillating quantity is the exposure
MEASUREMENT (tile/avg): in a static scene the deepest-mip average
of colortex1 swings ±40% frame-to-frame with lag-1 autocorrelation
≈ 0.1–0.4 — white noise, not a scene signal. Source: the pack's End
GI/AO is a 1-frame stochastic estimate (GlobalIllumination.glsl
samples with BlueNoiseTemproal(), blue noise rotated by
frameCounter % 64, meant to be TAA-converged over ~64 frames) and
colortex1 is the pre-TAA buffer the pack measures exposure on.
(2) The pack's exposure smoothing (EXPOSURE_TIME 1.0) saturates at
rig frame times (frameTime tap: 1.22–1.41 s), so the stored
exposure equals the raw noisy measurement to 4 significant digits
every frame; the final passes apply it (compressive AE_CURVE 0.7),
turning ±53% measurement swing into ±20% presented pumping
(static masked luma relstd 20.1%, mean step 29.2 DN, p95 74).
(3) Bisect: with MANUAL_EXPOSURE (constant gain; measurement still
running and still swinging ±42%), presented pumping falls to
relstd 6.7%, mean step 5.8 DN, p95 17.1 — ~90% of the variance is
exposure-mediated; the residue is the TAA output's own unconverged
noise at ~0.8 fps (post-TAA grid relstd 28%).

SUSPECT VERDICTS: (a) mip generation — CLEAN by measurement: tile
is a deterministic function of the deepest-mip average in the same
frame (ratio median 0.367, p10–p90 0.319–0.386; lag-0 corr
0.94–1.00); the noise is in LOD 0 itself, the mips reduce it
faithfully. (b) world1 persistence — CLEAN: colortex2's strip is
written only by deferred2/composite8 and read back exactly
(stored == blend(measurement) every frame of every run); no
per-frame clear/reseed. (c) blend/time-expression evaluation —
FAITHFUL: frameTime delivered is the true frame duration; the
saturation is the pack's own formula below ~1 s frames on any
loader. (FrameState's millisecond quantisation of frameTime
noted, immaterial at both rig and 60 fps scales.) Render scale /
screenSize also exonerated: the 100% run reproduces the
instability (luma relstd 17.1%, p95 step 75.7).

CONCLUSION: no delivery difference proven → no engine fix, no
0.2.4 from this pass. The rig instability is a frame-rate artefact
of the pack's design on faithful delivery. It does NOT explain
Fixmo's 60 fps PC shimmer (at 60 fps this mechanism is damped
~100×: blend factor 0.017–0.05/frame, TAA converges the noise
rotation in ~1 s); his defect remains the pack's TAA behaviour at
real frame rates per items 35/36. Engine-side candidate space for
the End shimmer is now closed at the measurement layer too.
HARNESS NOTE: the dir018 tick base for End runs must keep the
overworld return-tp line removed (tick.orig still has it; restoring
it reintroduces a per-tick cross-dimension fight and the End never
finishes loading — worker-thread restarts in the thousands vs 4);
the pin scene's live Ender Dragon adds slow scene variation on
top of the estimator noise (dark-fraction corr 0.43–0.49).

## 39. EXP2 (2026-12-06): 0.2.3's End damping measured on Fixmo's own footage (shimmer halved, residue = pure speckle); 0.2.4-EXP doubles the End damping again — rig-clean, awaiting real-GPU judgement

Fixmo's verdict on 0.2.3 (which carries the 0.2.2-EXP End profile,
item 36): "less flickery but not completely gone", with a new video
(2026-12-06 16:27, his PC, 1440p60, 5.07 s, iterationT End flight).
Measured with motion-tracked flat end-stone patches (fixed regions
are drift-dominated on this clip): mean frame-to-frame |Δ| 2.73–3.02
DN, p95 8–9 — vs 0.2.0's 5.9–6.5 / 21–25 (item 33/INVESTIGATION)
and E12's 1.5 / 4.8 floor. Mean down ~50–55%, p95 down ~60–65%;
~70% of the excess over the E12 floor removed. Residue character:
speckle-only |Δ| equals total |Δ| (3.03 vs 3.02) — local per-pixel
boiling; patch-mean (pumping) |Δ| only 0.11–0.17 DN; no frame
alternation (signed-delta lag-1 autocorr ≈ 0); no clean period.
Full analysis: evidence/0.2.1/EXP2.md.

RESPONSE: 0.2.4-EXP (experimental, not a release) strengthens the
same axis one notch: END_NEW_WEIGHT 0.05 → 0.025,
END_CLAMP_TIGHTEN 0.5 → 0.25 (TemporalAccumulation, End profile
only; dimension-entry reset kept). Class delta vs shipped 0.2.3 is
exactly TemporalAccumulation.class + build identity in both jars
(identities 0.2.4exp+7919756a35162246 / 0.2.4exp+5ff6d867aa5aa465);
build tree reverted to 0.2.3 sources after assembly.

RIG VERIFICATION (26.3): scripted End yaw steps with the fold on
(runexp2ghost.sh) — post-step residual decay, normalised by the
first post-step shot, is indistinguishable from 0.2.3 (per-shot
decay factor 0.746 vs 0.745; the clamp-drag boost, untouched,
dominates convergence after a scene change), so no clearly worse
smearing and no back-off; one step sequence per run was
dragon-contaminated and excluded (documented in EXP2.md). E12
Overworld: terrain luminance 92.8 / 94.2, no checkerboard.
iterationT clouds: paired runs match (fractions and cloud colour
equal on the settled views; view3 delta explained by a
mid-teleport capture + drift). 0 compile failures anywhere.
As with item 36, the 60 fps real-GPU verdict is Fixmo's to give;
this item stays OPEN until he reports on 0.2.4-EXP.

## 40. 0.2.4 (2026-12-06): FSR on/off toggle added (default OFF); 0.2.4-EXP End damping REJECTED on real GPU — release keeps the 0.2.3 End profile

Fixmo's verdict on 0.2.4-EXP (item 39): "still same issue, 0%
improvements" over 0.2.3 in the iterationT End. The doubled End
damping (END_NEW_WEIGHT 0.025 / END_CLAMP_TIGHTEN 0.25) is therefore
REJECTED and does not ship: the 0.2.4 release tree was confirmed at
the shipped 0.2.3 values before any edit (0.05 / 0.5, verified again
in both staged jars by javap: END_NEW_WEIGHT = 0.05f,
END_CLAMP_TIGHTEN = 0.5f). The End speckle item stays open exactly
where item 39 left it; the fold-damping axis has now been tested at
two strengths on real hardware and the second notch bought nothing.

The release itself carries one change, at Fixmo's request: an FSR
on/off toggle in the settings.

- Settings: new boolean option "FSR" (Sodium config page, with the
  other render/upscaling options, between Custom Scale and FSR
  Sharpening), persisted as the `fsr` key in velorium/upscaling.txt
  alongside mode/custom/sharpness. DEFAULT OFF — a config file with
  no fsr key (fresh install or pre-0.2.4) reads as off. The FSR
  Sharpening slider is greyed out while the toggle is off
  (enabled-provider on the fsr option).
- Behaviour: while OFF, RenderScale.endWorld never runs EASU or
  RCAS — the scaled world is blitted to full size with the existing
  bilinear blit pass, folded there if the temporal fold is wanted,
  and blitted to the window; the sharpness setting is inert. While
  ON, the path is exactly 0.2.3's. The toggle is read every frame,
  so flipping it applies at the next frame with no restart or pack
  reload, like the neighbouring options. The render scale itself is
  unchanged by the toggle: modes/presets still draw the world
  smaller, only the FSR finish is switched. A once-per-change log
  line ("Upscale path: FSR 1 (EASU + RCAS)" / "Upscale path: plain
  bilinear, FSR off") records which path a scaled world took.
- Class delta vs shipped 0.2.3, both versions: RenderScale,
  UpscaleSettings, ConfigEntry (+ their synthetic inners) — nothing
  else. Identities: 26.3 0.2.4+c3ec4425c0af7378 (782 classes),
  26.2 0.2.4+54af0ac0b2af4efd.

Rig verification (work022 harness, 0.2.4_mc26.3.jar):
- Config, unit level against the built classes: fresh directory →
  fsrEnabled()=false; setFsrEnabled(true) writes
  velorium/upscaling.txt containing fsr=on (with the other keys);
  a fresh JVM reads it back true; a pre-0.2.4 file without the key
  reads false.
- Config, in game: E12 at mode=quality (67%) seeded WITHOUT an fsr
  key logged "Upscale path: plain bilinear, FSR off"; the same seed
  plus fsr=on logged "Upscale path: FSR 1 (EASU + RCAS)". Same-scene
  frames differ between the arms by mean |Δ| 2.5–4.1 DN (p95 up to
  21 — the EASU/RCAS edge signature) at matched overall luminance
  (113–114 both arms): the toggle switches the render path, nothing
  else.
- E12 sanity in both arms: terrain-region luminance 112–114 (the
  crushed band is ~28–35; the 0.2.3 run in this scene read 101–117),
  no checkerboard.
- iterationT clouds unchanged: cloud share of the sky band 11.8%
  vs 11.9% on 0.2.3, cloud-bright colour (203,200,198) vs
  (208,203,201).
- Derivative animals still lit (the 0.2.3 FallbackFrame fix
  intact): pen-scene cow-body interiors (62,62,46) / (64,61,50),
  3.5–7.4% of pixels <25 — the danim022f family; the black control
  read (13,17,16) at 95.3%.

Source zips were built LAST, from the final tree, mirroring the
0.2.3 (fixed) zips' entry lists, and byte-verified against the tree:
501 files (26.3) + 976 files (26.2), zero differences (the 26.2
zip's PORT-262-README.md exists only inside the zips and was
carried verbatim, as before). Staged: velorium-0.2.4_mc26.3.jar,
velorium-0.2.4_mc26.2.jar, velorium-0.2.4-source.zip,
velorium-0.2.4_mc26.2-source.zip.

## 41. IRIS-OVERLAY-1 (FIXED in 0.2.5): with Iris 1.12 installed, the game
crashed on load — "Multiple overlays for option
'sodium:quality.filtering_mode'! Sources: iris and velorium"

User-reported 2026-12-06 on a real PC (0.2.4, Fabric 26.3, Sodium
0.9.3-beta.1, Iris 1.12.3, OneConfig 1.11.0 + Polydium 1.4.33 in the
mod set; his clean latest.log without Velorium in it ran fine, which
isolated the trigger to Velorium's presence — OneConfig/Polydium
themselves are not parties to the failure).

Cause: Sodium allows exactly ONE overlay per option and throws
IllegalArgumentException while building its config when two mods
overlay the same one. Iris 1.12 registers an overlay for
sodium:quality.filtering_mode with the same policy as Velorium's
(RGSS removed while a pack is active, every method otherwise).
Velorium's overlay registration was gated only on
HostReport.otherBackend() — "skip when Iris is the one drawing"
(the OpenGL backend). On the Vulkan-native game Velorium draws,
Iris is installed but inert, both overlays registered, and the
game died at config build, before any world. Pre-1.12 Iris did not
overlay this option, which is why 0.2.4 passed the rig (Iris
1.11.7-era behaviour) and his older stack.

Fix (ConfigEntry.registerConfigLate, both trees): the FILTERING
overlay is now registered only when Iris is NOT installed at all —
condition `!HostReport.otherBackend() && !IrisBeside.installed()`.
IrisBeside.installed() probes the classpath for
net/irisshaders/iris/Iris.class, so it is true whenever the Iris
jar is present, whichever backend draws. When Iris is present its
overlay stands for both (identical policy); against an Iris too
old to overlay, nothing restricts the filtering choice while a
pack draws — cosmetic, not a crash. Audit: FILTERING is the ONLY
option Velorium overlays (the single registerOptionOverlay call in
each tree); every other Velorium setting is a velorium:* option of
its own, which cannot collide this way.

Class delta vs shipped 0.2.4, both versions: ConfigEntry (+ its
synthetic inner) and the build identity — nothing else.
Identities: 26.3 0.2.5+10d852ad5fa8c889, 26.2 0.2.5+fd9b07112f2d045e.

Rig verification (work-oneconfig harness, run/fabric-oc game dir:
Sodium beta1 + Fabric API + OneConfig 1.11.0 + PolyCompose 3.1.3 +
Polydium 1.4.33 + Iris 1.12.3, PTGI_E12, quickplay):
- Repro, shipped 0.2.4 jar: crash-2026-12-06_14.56.31-client.txt —
  "Failed to build config options", the exact IllegalArgumentException
  above at Config.applyOptionChanges (run2-full.log).
- Fixed, 0.2.5 jar (run4-fixed025.log): zero "Multiple overlays",
  config builds, the PTGI_E12 chain goes live, the player joins the
  world. The run later died of a NullPointerException in
  MultiPlayerGameMode.ensureHasSentCarriedItem (player null during
  the join window) — a control run of the SAME mod set with an
  empty jar in Velorium's place (run5-control-novel.log, crash
  15.07.43) reproduces that NPE identically, so it is a property of
  this mod set under quickplay+lavapipe on the rig, independent of
  Velorium and of this fix; it is not shipped behaviour and is not
  chased here.
- Sanity on the staged 0.2.5 jar (work022 harness): E12 terrain-band
  luminance 98.7 / 97.2 / 96.6 across the three settled views
  (healthy 80–110; the crushed band is ~28–35), no checkerboard on
  visual inspection. FSR toggle present and default off: with
  upscaling.txt holding only mode=quality (no fsr key) the game
  logs "Upscale path: plain bilinear, FSR off". Derivative
  (Derivative2510) pen scene: animals lit — cow-body interior mean
  (70,65,59) with 5.4% of pixels <25, pig (138,96,84) at 1.0%
  (the danim022f fixed family; the black control read (13,17,16)
  at 95.3%) — the 0.2.3 FallbackFrame fix is intact.

Source zips were built LAST, from the final trees, mirroring the
0.2.4 zips' entry lists, and byte-verified against the trees:
501 files (26.3) + 977 files (26.2), zero differences (the 26.2
zip's PORT-262-README.md exists only inside the zips and was
carried verbatim, as before). Staged: velorium-0.2.5_mc26.3.jar,
velorium-0.2.5_mc26.2.jar, velorium-0.2.5-source.zip,
velorium-0.2.5_mc26.2-source.zip.

## 42. POLYDIUM-DEFERRED-SKY (FIXED in 0.2.6): Polydium's deferred sky replay crashes every frame once a pack is live — "The level's pass is used after the level closed it" (2026-12-06)

- Report: Fixmo on shipped 0.2.5, his full 227-mod set (crash
  2026-12-06_22.21.39-client.txt, "Description: Render Frame"): no
  shaders work, rendering dies. The 0.2.5 delta (item 41's
  ConfigEntry IrisBeside gate) is config-time only and CANNOT be
  involved; 0.2.5 merely fixed the startup crash that had been
  killing the game before this latent path was ever reached.
- Exception: IllegalStateException "The level's pass is used after
  the level closed it" at dev.velorium.render.LevelPass.real
  (LevelPass.java:91), via LevelPass.setUniform <-
  RenderSystem.bindDefaultUniforms <- LevelPass.real (re-open
  branch) <- LevelPass.setPipeline <- Velorium's SkyRenderer hook
  <- SkyRenderer.renderSkyDisc <- SkyRenderer.render <-
  org.polyfrost.polydium.client.perf.SkyFarPlane.drawDeferred
  (SkyFarPlane.java:550) <- Polydium drawSkyAfterTerrain wrap <-
  Velorium afterOpaqueFeatures wrap <- LevelRenderer.executeSolid.
  Nothing mesh/vertex in the trace; his "mesh problem" guess is
  wrong.
- Mechanism (proven by decompiling 26.3 SkyRenderer and Polydium
  1.4.33 SkyFarPlane): Polydium DEFERS the whole SkyRenderer.render
  call out of the sky pass and replays it later inside
  executeSolid, substituting the host main pass for the sky's own
  pass (SkyFarPlane.hostPass; deferral gated by canDefer: Overworld
  skybox, no Iris pack in use, no improved transparency,
  skyMainPass=true). By replay time Velorium's own stage work has
  suspended/closed the main LevelPass (every createRenderPass
  suspends the current LevelPass — CommandEncoderMixin flushHold),
  and LevelPass.real()'s re-open path hands the already-closed
  pass to bindDefaultUniforms, whose setUniform hits the hard
  throw. Needs BOTH Polydium's deferral AND a live/warming pack's
  stage work — Fixmo confirmed the bug only happens with Polydium.
- Fix (owner constraint: GATED on Polydium's presence): new
  dev.velorium.PolydiumBeside — a lazy classpath probe for
  org/polyfrost/polydium/client/perf/SkyFarPlane.class, the exact
  pattern of item 41's IrisBeside. In LevelPass.real() the throw
  now fires only when closed && !PolydiumBeside.installed(); with
  Polydium present, a closed pass on the re-open path is
  resurrected on the same attachments (closed=false before
  re-open) instead of throwing. Polydium ABSENT = byte-for-byte
  the old behaviour (verified in the compiled classes of both
  jars: `if (closed && !PolydiumBeside.installed()) throw`).
  Applied identically to both trees (26.3 src + port262/src).
- Release shape: Fixmo superseded the silent-replacement plan —
  this ships as the normal 0.2.6 release; 0.2.5 stays as-is
  everywhere. modVersion=0.2.6; the long-stale "0.2.0" version
  strings in fabric.mod.json (both trees) and neoforge.mods.toml
  were set to 0.2.6 so the mod reports its real version.
- Rig verification (lavapipe; Iris omitted from the heavy set —
  Iris 1.12.3's shadow mixin cannot inject into the rig's Sodium
  beta, a rig-only incompatibility; Iris is a pass-through in the
  crash stack and Polydium's canDefer reads "no Iris pack" either
  way; a rig-only joinfix jar suppresses the control-proven,
  Velorium-independent join NPE of item 41):
  (a) Polydium PRESENT (OneConfig+FLK+Polydium set) + PTGI_E12 +
      0.2.6 jar: player joins, E12 chain goes live, frames render
      for minutes with the deferred sky replaying every frame —
      zero "used after the level closed it", no new crash report
      (evidence/0.2.6/verify26-pack.log, arm-a-polydium-present.png).
      The same fixed code under a 0.2.5-stamped jar had already
      shown the identical result earlier the same day.
  (b) Polydium ABSENT (light harness, Sodium+FabricAPI) + PTGI_E12
      + 0.2.6 jar: chain live, three settled views mean luminance
      145.7/144.3/144.3 (bright, healthy; the crushed band is
      ~28-35), sky/terrain visually clean, zero exceptions —
      behaviour unchanged (evidence/0.2.6/riglog-arm-b-026.txt,
      arm-b-polydium-absent-view1.png).
  The buggy jar's own rig repro was attempted twice: without a
  pack the deferred path never closes the pass (survives, as the
  mechanism predicts); with E12 the run was killed by a VM service
  restart mid-chain-compile. The repro therefore rests on Fixmo's
  own crash trace + the decompiled mechanism, both conclusive.
- Source zips built LAST from the final trees, mirroring the
  0.2.5 zips' entry lists plus the new PolydiumBeside.java, and
  byte-verified against the trees: 502 files (26.3) + 979 files
  (26.2), zero differences (PORT-262-README.md carried verbatim).
  Staged: velorium-0.2.6_mc26.3.jar, velorium-0.2.6_mc26.2.jar,
  velorium-0.2.6-source.zip, velorium-0.2.6_mc26.2-source.zip.
  Awaiting Fixmo's on-PC confirmation with Polydium, as always.
