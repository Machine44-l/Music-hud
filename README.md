# 🎵 Music HUD (Fabric — Minecraft 1.21.x & 26.2 – 26.4)

A client-side Fabric mod that shows the song you are currently listening to
(Spotify, YouTube Music, browsers, any app that reports to Windows media controls)
on the Minecraft HUD – with album cover, beat-reactive equalizer & RGB glow,
progress bar, 2-line synced lyrics, 8 themes (including themed Dynamic Island),
Discord Rich Presence, listening statistics, and in-game media controls.

- **License:** MIT (see [`LICENSE`](LICENSE))
- **Supported Versions:**
  - **`Music-HUD-26.2-26.4.jar`** → Minecraft `26.2`, `26.3`, `26.4` (root Gradle project)
  - **`Music-HUD-1.21.x.jar`** → Minecraft `1.21.0` – `1.21.11` ([`versions/1.21.x`](versions/1.21.x))
- **Platform:** Windows (the media bridge uses Windows SMTC & CoreAudio APIs)
- **Loader:** Fabric + Fabric API

---

## 📦 What is inside each jar?

| File in jar | What it is | Source |
|---|---|---|
| `com/ytmhud/**/*.class` | The mod (Java) | [`src/main/java`](src/main/java) (26.2–26.4) / [`versions/1.21.x/src/main/java`](versions/1.21.x/src/main/java) (1.21.x) |
| `assets/ytmusic-hud/ytm-bridge.exe` | Small Windows helper that reads the currently playing media via Windows SMTC + CoreAudio and serves it to the mod on `http://127.0.0.1:25588` (localhost only) | [`bridge/bridge.cs`](bridge/bridge.cs) (single shared source for both builds) |
| `assets/**` (lang, icon) | Resources | [`src/main/resources`](src/main/resources) |

### About `ytm-bridge.exe` (native binary)

- The `.exe` is **never committed** to this repository (`*.exe` is in `.gitignore`).
- It is compiled **during every build** from the single shared source file
  [`bridge/bridge.cs`](bridge/bridge.cs) by the Gradle task `compileBridge`, using the
  C# compiler that ships with Windows (`.NET Framework 4.x csc.exe`):

  ```
  csc.exe /nologo /target:winexe /platform:anycpu /optimize+
          /reference:Microsoft.CSharp.dll /reference:System.Core.dll
          /out:build/generated/bridge/assets/ytmusic-hud/ytm-bridge.exe
          bridge/bridge.cs
  ```

- What the bridge does:
  - Reads title / artist / album / cover / playback position across active Windows SMTC media sessions (`/state`).
  - Reads per-session stereo audio peak levels via Windows CoreAudio (`IAudioSessionManager2` + `IAudioMeterInformation`) for the beat-reactive equalizer and glow (`/beat`), ignoring Minecraft and voice-chat audio.
  - Reads and adjusts Windows system volume via CoreAudio (`IAudioEndpointVolume`).
  - If the media app provides no cover thumbnail, looks the cover up on the public iTunes Search API.
  - Listens **only on `127.0.0.1:25588`** (loopback only; not reachable from the network).
  - Accepts media commands from the mod (`/command`): play/pause, next, previous, volume up/down/mute,
    and quick search (opens the active music app — Spotify or YouTube Music — with the query).
  - Is started by the mod when Minecraft starts and is terminated when Minecraft exits.

---

## 🤖 Automated builds (GitHub Actions)

Every push is built by GitHub Actions on a clean `windows-latest` machine:
[`.github/workflows/build.yml`](.github/workflows/build.yml)

1. Checks out the source.
2. Compiles `bridge/bridge.cs` → `ytm-bridge.exe` and packages **`build/libs/Music-HUD-26.2-26.4.jar`** (`26.2 – 26.4`).
3. Compiles `bridge/bridge.cs` → `ytm-bridge.exe` and packages **`versions/1.21.x/build/libs/Music-HUD-1.21.x.jar`** (`1.21.0 – 1.21.11`).
4. Prints SHA-256 checksums of `ytm-bridge.exe` and both release jars in the log.
5. Uploads both jars and checksums as build artifacts.
6. For tags `v*` (e.g. `v1.1.0`) both CI-built jars and their `.sha256` files are attached to the **GitHub Release**.

**The jars uploaded to Modrinth are the exact files from the GitHub Release / Actions run**
(the SHA-256 shown on Modrinth matches the one printed in the Actions log and in the `.sha256` files).

---

## 🛠️ Building from source

### Requirements
- Windows 10/11 (needed for `csc.exe` – already part of Windows, nothing to install)
- Java 21 (JDK)

### Steps
```bat
git clone https://github.com/Machine44-l/Music-hud.git
cd Music-hud

:: Build Minecraft 26.2 - 26.4 jar
gradlew.bat clean build

:: Build Minecraft 1.21.0 - 1.21.11 jar
gradlew.bat -p versions/1.21.x clean build
```

Outputs:
- `build/libs/Music-HUD-26.2-26.4.jar` (+ `.sha256`) – universal jar for Minecraft `26.2`, `26.3`, `26.4`
- `versions/1.21.x/build/libs/Music-HUD-1.21.x.jar` (+ `.sha256`) – universal jar for Minecraft `1.21.0` – `1.21.11`

### How both jars are built
- **Minecraft `26.2 – 26.4` (root):** Compiled against `1.21.4` official Mojang mappings (`remapJar { enabled = false }`), then post-processed by [`tools/remapper/src/main/java/RemapperTool.java`](tools/remapper/src/main/java/RemapperTool.java) (`ResourceLocation` → `Identifier`, `GuiGraphics` → `GuiGraphicsExtractor`, `render(GuiGraphics,int,int,float)` → `extractRenderState`). Runtime bridges handle `26.3` (SDL3 keybinds) and `26.4` (`Base64TextureProvider2d` + 1-arg `extractRenderState`).
- **Minecraft `1.21.0 – 1.21.11` (`versions/1.21.x`):** Compiled against `1.21.1` Yarn mappings and remapped to Intermediary by Fabric Loom. Multi-version `MethodHandle` / reflection adapters in `DrawHelper` and `CoverArtManager` cover `1.21.0` through `1.21.11` in one jar.
- Archives are built with fixed timestamps and a stable file order.

---

## ✨ Features
- Live song display: title, artist, cropped album cover, live progress bar and time
- 8 Themes: Modern Dark, Glassmorphism, Cyberpunk Neon, Minecraft RPG, Vinyl Record, Spotify Dark, Retro Cassette, Ultra Minimal
- Themed Dynamic Island mode (supports all 8 themes, RGB glow, and mini progress bar)
- Real-time beat-reactive stereo equalizer & RGB Ambilight glow (with Nether / End / Night dimension adaptation)
- 2-line synced karaoke lyrics via [LRCLIB](https://lrclib.net)
- HUD scale presets (`0.5x` – `1.5x`), smooth marquee scrolling text, and on-screen volume bar toast
- Smart Minecraft background music muter while external music is playing
- Discord Rich Presence (`Listening` status with live timeline, album name, and Discord Server button)
- Detailed listening statistics & Top 5 artists / Recently Played history screen
- In-game quick song search + customizable keybinds (Options → Controls → Key Binds)
- Settings screen via the ♫ button in Options or Mod Menu

## ⚙️ Config
`.minecraft/config/ytmusic-hud.json` (created on first launch; editable in game).
