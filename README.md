<img width="1449" height="223" alt="logo" src="https://github.com/user-attachments/assets/9f91b0a8-b030-4d9a-821a-beb7de0b1606" />

# Ad Astranautics

**Ad Astranautics** (`ad_astranautics`) is a NeoForge `1.21.1` add-on that unifies **Ad Astra**, **Create**, **Create Aeronautics**, and **Sable** into a continuous 3D solar system with double-precision ship physics, zero-copy interplanetary shipyard transit, orbital 6-face planet geometry, procedural sky shaders, Steel Engine propulsion, and cross-mod life-support compatibility.

## Module Structure

- `core/` (`sourceSets.main`) — Continuous space dimensions, orbital planet geometry & shaders, shipyard management, gravity/oxygen/temperature field bridges, and double-precision (`f64`) Rapier native integration.
- `content/` (`sourceSets.content`) — Mod blocks, items, Steel Engine propulsion, config screen, and client render/audio/light effects.
- `fixes/` (`sourceSets.fixes`) — Cross-mod compatibility mixins and helpers for Ad Astra, Create, Create Aeronautics/Simulated, Sodium, EntityCulling, ImmediatelyFast, and related mods.
- `natives/sable_rapier/` — Double-precision (`rapier3d-f64`) fork of Sable's Rust physics natives (built via `.github/workflows/build-natives.yml` or locally with Cargo).

## Requirements (NeoForge 1.21.1)

- Minecraft `1.21.1` & NeoForge `21.1.247+` (built/tested with `21.1.268`)
- Cloth Config `15.0.0+` (client)
- Sable `2.0.6+` (compatible with `2.0.7`)
- Create `6.0.10+`
- Create Aeronautics `1.3.2+`
- Ad Astra `1.16.26+`
- Resourceful Lib `3.0.12+`
- Resourceful Config `3.0.11+`
- Common Storage Lib `0.0.10+`

## Building & Testing

Dependency JARs required at compile/runtime are placed in `libs/` (git-ignored).

```powershell
# Compile all source sets and run the GameTest suite (skipping local Rust cargo rebuild if prebuilt natives exist)
.\gradlew.bat compileJava compileContentJava compileFixesJava runGameTestServer "-Pad_astranautics.skipCargo=true"

# Build the mod JAR
.\gradlew.bat build "-Pad_astranautics.skipCargo=true"
```

## Licensing

See [`LICENSE`](LICENSE) and [`NOTICE.md`](NOTICE.md):
- Mod Java/shader source code in `core/`, `content/`, and `fixes/` is licensed under the MIT License (unless noted otherwise).
- Visual/audio assets under `assets/ad_astranautics/` are All Rights Reserved.
- `natives/sable_rapier/` preserves Sable's PolyForm Shield License 1.0.0 and Rapier's Apache License 2.0.
