# Smart Auto Miner

Fabric client mod project for Minecraft 1.21.11. Open **this folder** in IntelliJ IDEA.

## Open in IntelliJ
1. Extract the ZIP.
2. Open the folder named `SmartAutoMiner` (the folder that directly contains `build.gradle` and `settings.gradle`).
3. If IntelliJ asks, choose **Load Gradle Project** / **Trust Project**.
4. Set Gradle JVM to **Java 21** in Settings → Build Tools → Gradle.
5. In the Gradle tool window, run `Tasks → build → build`.

The output JAR will be in `build/libs/`. Use the JAR without `-sources` in your Minecraft `mods` folder.

## Project versions
- Minecraft: 1.21.11
- Fabric Loader: 0.18.4
- Fabric API: 0.141.1+1.21.11
- Java: 21
- Gradle wrapper: 9.2.1

## Controls
- Right Shift: open menu
- J: start/stop mining (rebindable in the menu)

If Gradle reports that the directory is not a Gradle build, make sure you opened this `SmartAutoMiner` folder and not the outer Downloads folder. `build.gradle` must be visible directly inside the folder you open.

Only use automation where it is allowed by the server or world rules.
