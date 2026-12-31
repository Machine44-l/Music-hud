# 🎵 Music HUD (Fabric, Minecraft 26.2)

A client-side Fabric mod that shows the song you are currently listening to
(Spotify, YouTube Music, browsers, any app that reports to Windows media controls)
on the Minecraft HUD – with album cover, progress bar, synced lyrics, themes,
Discord Rich Presence and in-game media keybinds.

- **License:** MIT (see [`LICENSE`](LICENSE))
- **Platform:** Windows (the media bridge uses the Windows Media Control / SMTC API)
- **Loader:** Fabric + Fabric API

---

## 📦 What is inside the jar?

| File in jar | What it is | Source |
|---|---|---|
| `com/ytmhud/**/*.class` | The mod (Java) | [`src/main/java`](src/main/java) |
| `assets/ytmusic-hud/ytm-bridge.exe` | Small Windows helper that reads the currently playing media via the Windows SMTC API and serves it to the mod on `http://127.0.0.1:25588` (localhost only) | [`bridge/bridge.cs`](bridge/bridge.cs) |
| `assets/**` (lang, icon) | Resources | [`src/main/resources`](src/main/resources) |

### About `ytm-bridge.exe` (native binary)

- The `.exe` is **never committed** to this repository (`*.exe` is in `.gitignore`).
- It is compiled **during every build** from the single source file
  [`bridge/bridge.cs`](bridge/bridge.cs) by the Gradle task `compileBridge`, using the
  C# compiler that ships with Windows (`.NET Framework 4.x csc.exe`):

  ```
  csc.exe /nologo /target:winexe /platform:anycpu /optimize+
          /reference:Microsoft.CSharp.dll /reference:System.Core.dll
          /out:build/generated/bridge/assets/ytmusic-hud/ytm-bridge.exe
          bridge/bridge.cs
  ```

- What the bridge does:
  - Reads title / artist / album / cover / playback position of the current Windows media session (SMTC).
  - If the app provides no cover, looks the cover up on the public iTunes Search API.
  - Listens **only on `127.0.0.1:25588`** (not reachable from the network).
  - Accepts media commands from the mod: play/pause, next, previous, volume up/down/mute,
    and "search & play" (opens `music.youtube.com/search?q=...` in the default browser).
  - Is started by the mod when Minecraft starts and is killed when Minecraft exits.

---

## 🤖 Automated builds (GitHub Actions)

Every push is built by GitHub Actions on a clean `windows-latest` machine:
[`.github/workflows/build.yml`](.github/workflows/build.yml)

1. Checks out the source.
2. Compiles `bridge/bridge.cs` → `ytm-bridge.exe`.
3. Compiles the mod and packages the final jar `build/libs/Music-HUD-26.2.jar`.
4. Prints SHA-256 checksums of `ytm-bridge.exe` and the jar in the log.
5. Uploads the jar as a build artifact.
6. For tags `v*` (e.g. `v1.0.0`) the CI-built jar is attached to a **GitHub Release**.

**The jar uploaded to Modrinth is the exact file from the GitHub Release / Actions run**
(the SHA-256 shown on Modrinth matches the one printed in the Actions log and in the `.sha256` file).

---

## 🛠️ Building from source

### Requirements
- Windows 10/11 (needed for `csc.exe` – already part of Windows, nothing to install)
- Java 21 (JDK)

### Steps
```bat
git clone https://github.com/Machine44-l/Music-hud.git
cd Music-hud
gradlew.bat clean build
```

Output:
- `build/libs/Music-HUD-26.2.jar` – the release jar
- `build/libs/Music-HUD-26.2.jar.sha256` – its checksum
- `build/generated/bridge/assets/ytmusic-hud/ytm-bridge.exe` – the compiled bridge

### How the 26.2 jar is built
Minecraft 26.x is distributed with official (unobfuscated) names, so Loom's
intermediary remapping is disabled (`remapJar { enabled = false }`).

1. The mod is compiled against Minecraft `1.21.4` with official Mojang mappings
   (`gradle.properties`). Compile-only API stubs for newer Fabric APIs live in
   [`dummy/`](dummy) and are **excluded** from the jar.
2. Minecraft 26.x renamed two classes the mod uses. The small build tool
   [`tools/remapper/.../RemapperTool.java`](tools/remapper/src/main/java/RemapperTool.java)
   (ASM, task `remapJar262`) rewrites exactly these references and nothing else:
   - `net.minecraft.resources.ResourceLocation` → `net.minecraft.resources.Identifier`
   - `net.minecraft.client.gui.GuiGraphics` → `net.minecraft.client.gui.GuiGraphicsExtractor`
3. Archives are built with fixed timestamps and a stable file order.

---

## ✨ Features
- Live song display: title, artist, album cover, progress bar and time
- Themes: Modern Dark, Glassmorphism, Cyberpunk Neon, Minecraft RPG, Vinyl Record
- Dynamic Island mode
- Synced lyrics (karaoke) via [LRCLIB](https://lrclib.net)
- RGB "ambilight" glow based on the cover colour, dimension-aware colours (Nether / End / night)
- Cinematic slide-in animation on song change
- Discord Rich Presence
- Listening statistics (total time, songs played, top artist)
- Keybinds: play/pause, next, previous, toggle HUD (Options → Controls → Key Binds)
- Settings screen via the ♫ button in the Options menu or Mod Menu

## ⚙️ Config
`.minecraft/config/ytmusic-hud.json` (created on first launch; editable in game).
