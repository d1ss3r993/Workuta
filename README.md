<div align="center">

# WorkutaDLC

**Material You Expressive client mod for Fabric 26.3**

[![Minecraft](https://img.shields.io/badge/Minecraft-26.3-62B47A?style=for-the-badge)](https://www.minecraft.net/)
[![Fabric](https://img.shields.io/badge/Fabric_Loader-0.20.1-DBD0B4?style=for-the-badge)](https://fabricmc.net/)
[![Java](https://img.shields.io/badge/Java-25-ED8B00?style=for-the-badge)](https://adoptium.net/)
[![License](https://img.shields.io/badge/License-MIT-blue?style=for-the-badge)](LICENSE)

</div>

---

## ✨ Features

- **Material You Expressive UI** — tonal palettes, seasonal themes, custom main menu & loading screen, anime mascots, and smooth spring animations.
- **Custom SDF Rendering** — RenderPearl SDF rendering, glass/blur effects, symbol atlas, target meshes, and custom core shaders.
- **DPI Scaling & HUD Editor** — drag-and-drop HUD layout (`HudDragManager`), chat HUD editor, and ESP preview renderer.
- **Bind & Config System** — flexible keybind modes (`BindManager`, `BindMode`) and config management (`ConfigManager`, `PulseConfig`).
- **Cosmetics & Media** — Bedrock/Geo model parser & renderer, menu music player, and emote audio player.
- **Modules & Neuro** — combat, movement, render/visual, misc, Discord RPC, and neuro-assisted modules.

---

## 🗂️ Project Structure

```text
src/main/java/dev/workutadlc/
├── WorkutaDLCClient.java   # Client entrypoint
├── bind/                   # Keybind system
├── config/                 # Config management
├── cosmetic/               # Geo models & cosmetic rendering
├── event/                  # Client events
├── friend/                 # Friend list
├── gui/                    # ClickGUI, HUD editors, Main Menu
├── media/                  # Music & emote audio players
├── mixin/                  # Minecraft client mixins
├── module/                 # Client modules
├── neuro/                  # Neuro module logic & models
├── render/                 # SDF rendering, shaders, animations
├── theme/                  # Material You palettes & mascots
└── util/                   # Shared utilities
```

---

## 🚀 Build, Run & Update

### Prerequisites
- **JDK 25**
- **Git**

### Clone
```bash
git clone https://github.com/d1ss3r993/Workuta.git
cd Workuta
```

### Build & Test
```bash
# Windows
build.bat

# Or via Gradle
./gradlew test build --no-daemon
```
The compiled mod JAR will be at `build/libs/WorkutaDLC.jar`.

### Run Client
```bash
# Windows
run.bat
```

### Update from GitHub
```bash
# Windows
update.bat
```

---

## 📄 License
Licensed under the **MIT** License.
