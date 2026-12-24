# Workspace Rules (`C:\Users\D1ss3r993\Documents\minecraft\Workuta.2`)

## Build & Deployment Workflow
1. **JDK**: Always use JDK 25 (`C:\Program Files\Java\jdk-25.0.5.1`) for Gradle tasks in this workspace.
2. **Build After Every Update**: After any code, resource, or configuration update, always run a full build & verification pass (`.\gradlew test build --no-daemon` or `cmd /c "set WORKUTADLC_NO_PAUSE=1 && build.bat --no-daemon"`).
3. **Deploy After Every Build (Prism & Lunar)**: After every successful build, copy `C:\Users\D1ss3r993\Documents\minecraft\Workuta.2\build\libs\WorkutaDLC.jar` into **both** launcher mod directories (atomically via `WorkutaDLC.jar.tmp` -> `WorkutaDLC.jar`, removing legacy `pulse-1.0.0.jar` if present, and skipping with a warning only if that launcher's Minecraft Java process is currently running):
   - **Prism Launcher**: `C:\Users\D1ss3r993\AppData\Roaming\PrismLauncher\instances\Fabulously.Optimized-v15.0.0-beta.5\minecraft\mods\WorkutaDLC.jar` (`%APPDATA%\PrismLauncher\instances\Fabulously.Optimized-v15.0.0-beta.5\minecraft\mods\WorkutaDLC.jar`)
   - **Lunar Client**: `C:\Users\D1ss3r993\.lunarclient\profiles\26\mods\fabric-26.3\WorkutaDLC.jar` (`%USERPROFILE%\.lunarclient\profiles\26\mods\fabric-26.3\WorkutaDLC.jar`)
4. **Post-Deploy Verification**: Always verify both destination `WorkutaDLC.jar` files exist and match `C:\Users\D1ss3r993\Documents\minecraft\Workuta.2\build\libs\WorkutaDLC.jar` (exact byte size / SHA-256) before finishing.
5. **Always Commit & Summarize**: After every completed task/change, always stage and commit the changes to Git (`git add` + `git commit` with a clear message describing what was done), push to `origin main`, and write a concise summary of what was done.
