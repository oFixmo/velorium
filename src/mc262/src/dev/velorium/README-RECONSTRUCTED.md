# Velorium 0.1.0 — reconstructed source

Recovered from `velorum-0.1.0-dev_mc26.3.jar` (the original source was deleted).

- Decompiled with Vineflower 1.11.1 (`-dgs=1`, debug info kept: real class,
  method, field and local-variable names — this was a dev jar, not obfuscated).
- 772 `.class` files → 459 `.java` files (inner classes fold into their
  outer class file, as in the original layout).
- Layout mirrors a standard mod project:
  - `src/main/java/` — the decompiled Java source (`dev.velorium.*`)
  - `src/main/resources/` — everything else from the jar, byte-identical:
    `fabric.mod.json`, `META-INF/neoforge.mods.toml`, the four
    `*.mixins.json`, `assets/` (lang files, GUI textures), `velorium.png`,
    `velorium-build-identity`, LICENSE / NOTICE / GPL-3.0.txt.

## What decompilation cannot bring back

- **Comments** — they never enter bytecode. Gone for good.
- **Decompiler completeness — VERIFIED COMPLETE** (corrected 2026-12-02):
  a javap method inventory over all 772 jar classes found 0 methods missing
  from this source. An earlier note here claimed 4 files had failure
  placeholders — that was a false grep match on benign `// $VF` comments.
  The one genuine decompiler artifact found anywhere is a `walk::iterator`
  method reference in `source/KeptPack.java`, fixed during the 2026-12-02
  repair run (see ~/workspace/velorum-src/AUDIT-SHADERS.md, DECOMP-1).
- Generic type signatures, annotations and lambdas are reconstructed from
  debug metadata; a handful of spots may need small fixes (casts, synthetic
  names) before the tree compiles cleanly in a fresh Gradle project.

## To rebuild a project around it

Drop `src/` into a fresh Fabric + NeoForge (multiloader) Gradle template for
MC 26.3, point it at the same loader/dependency versions named in
`fabric.mod.json` / `neoforge.mods.toml`, and fix up the few spots above.

## Rename (2026-12-02)

The mod was renamed **Velorum → Velorium** before the 0.1.0 release, at the
author's instruction: mod id `velorium`, package `dev.velorium`, display name
"Velorium". The only `velorum` strings left in the tree are the pre-existing
`github.com/velorum-shaders/velorum` URLs in the loader metadata (kept —
renaming them would invent a repository address) and historical artifact
names in this README.
