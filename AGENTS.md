# Workspace Rules & Architecture (`WorkutaDLC`)

## Project Overview
**WorkutaDLC** (`id: workutadlc`) is a client-side **Fabric** mod for **Minecraft ~26.3** targeting **Java 25+**.
It implements a Material You Expressive client interface with custom SDF rendering, DPI scaling, a bind/keybind system, configs, cosmetics, neuro/combat/movement/visual modules, and custom shaders/themes.

- **Entrypoint**: `dev.workutadlc.WorkutaDLCClient` (`src/main/resources/fabric.mod.json`)
- **Mixins**: `workutadlc.mixins.json`, `killeffect.mixins.json`
- **Dependencies**: `fabricloader >= 0.20.1`, `minecraft ~26.3`, `java >= 25`, `fabric-api`

## Source Structure (`src/main/java/dev/workutadlc/`)
- `WorkutaDLCClient.java` — Main client entrypoint and initialization.
- `bind/` — Keybind system (`Bind`, `BindManager`, `BindMode`).
- `config/` — Configuration management (`ConfigManager`, `PulseConfig`).
- `cosmetic/` — Cosmetic system and Bedrock/Geo model parsing & rendering (`geo/`).
- `event/` — Client events (`FireworkBoostEvent`, `MovementInput`, `PlayerSync`, etc.).
- `friend/` — Friend list management (`FriendManager`).
- `gui/` — ClickGUI, HUD editors, main menu, loading screen, localization (`PulseClickGuiScreen`, `WorkutaDLCMainMenuScreen`, `HudDragManager`, `ChatHudEditor`, `EspPreviewRenderer`, `PulseLocalization`, etc.).
- `media/` — Audio/music/emote players (`MediaPlayerService`, `MenuMusicPlayer`, `EmoteAudioPlayer`).
- `mixin/` — Mixins hooking into Minecraft client rendering, entities, camera, chat, packets, and input.
- `module/` — Client modules (combat, movement, render/visuals, misc, Discord RPC, etc.).
- `neuro/` — Neuro/AI-assisted module logic and models.
- `render/` — Custom SDF rendering, glass/blur, symbol atlas, target meshes, and spring animations (`anim/`).
- `theme/` — Material You tonal palettes, interface styles, seasonal themes, menu backdrops, and anime mascots.
- `util/` — Shared client utilities.

## Resources, Tests & Tools
- `src/main/resources/assets/workutadlc/` — Shaders (`shaders/core/`), textures (effects, GUI, mascots, menu backdrops, symbols), and `sounds.json`.
- `src/test/java/dev/workutadlc/` — JUnit tests covering modules, binds, GUI, rendering, cosmetics, neuro, and themes.
- `tools/icons/` — Icon atlas generator (`atlas.py`, `mapping.txt`).
- `build.bat` / `build.sh` — Build scripts.
- `run.bat` / `run.sh` — Run client scripts.
- `update.bat` — Pulls latest client updates from `origin main`.

## Workflow Rules
1. **JDK**: Always use **JDK 25** (`C:\Program Files\Java\jdk-25.0.5.1`) for Gradle tasks in this workspace.
2. **Build & Test After Every Update**: After any code, resource, or configuration update, always run a full build & verification pass:
   - `.\gradlew test build --no-daemon`
   - or `cmd /c "set WORKUTADLC_NO_PAUSE=1 && build.bat --no-daemon"`
3. **No Auto-Deploy to Launchers**: Do **not** automatically copy `WorkutaDLC.jar` to Prism Launcher or Lunar Client mod folders. Only build and verify `build\libs\WorkutaDLC.jar`.
4. **Always Commit & Summarize**: After every completed task/change, always stage and commit the changes to Git (`git add -A` + `git commit` with a clear message describing what was done), push to `origin main`, and write a concise summary of what was done.
