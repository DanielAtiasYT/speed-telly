# Speed Telly Mod 1.6.31 for Forge 1.8.9

Hold **B** to start with a four-block flat and chain Classic speed tellies. Open the mod menu with **Right Shift**. You can rebind the controls in Minecraft under **Options → Controls**.

Use Minecraft **1.8.9**, Forge **11.15.1.2318**, and **Java 8**. Put the Forge JAR in the instance's `mods` directory. The mod runs on the client. Check the rules before using it on a server.

DanielAtias developed Speed Telly, GriGlow playtested it, and aliaggah is credited as security guardian. Please credit **Speed Telly Mod by DanielAtias** in your video description or pinned comment.

## Building the Forge JAR

With a JDK 8 installed, run `gradlew.bat build` from the extracted source directory on Windows. On macOS or Linux, use `java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain build`. The wrapper uses Gradle 2.7 and ForgeGradle 2.1. A first build needs access to their legacy dependencies. The JAR is written to `build/libs/`.

The source includes the signed credit artwork and the public certificate needed to verify it. The game builds with the existing Java pixel tables. To regenerate those tables, install Python and Pillow and run `python art/generate.py`. The signature verifies the original artwork.

## License

The mod is released under **GPL-3.0-only**. The [license](LICENSE) and [attribution notice](NOTICE) cover redistribution. The [official releases](https://github.com/DanielAtiasYT/speed-telly/releases) are maintained by DanielAtias.
