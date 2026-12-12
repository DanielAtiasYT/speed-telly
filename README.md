# Speed Telly Mod

hey its DanielAtias. i made this telly bridge mod for Fabric 1.21.11 and Forge 1.8.9 so u can do speed tellies and 4b flats by holding one key.

by default u hold **B** to start with a 4b flat and go into speeds. if u wanna do more flats just hold **N** while bridging. **Right Shift** opens the settings so u can set it up how u like.

before u play, read the [warning](WARNING.md). if u wanna share the mod or make a fork, here's [how the credits and terms work](TERMS.md).

grab the [signed 1.7.13 release](https://github.com/DanielAtiasYT/speed-telly/releases/tag/v1.7.13) or the [original 1.5.4 archive](https://github.com/DanielAtiasYT/speed-telly/releases/tag/v1.5.4). new public versions start at 1.6.28.

| Credits | |
| --- | --- |
| Original developer | DanielAtias |
| Playtester | GriGlow |
| Security guardian | aliaggah |

## Install 1.7.13

Use the release JAR for your loader. Replace the previous Speed Telly JAR in that instance’s `mods` folder and restart Minecraft.

| Game | Loader and runtime | Download |
| --- | --- | --- |
| Minecraft 1.21.11 | Fabric Loader 0.18.6, Fabric API 0.141.3+1.21.11, Java 21 | [Fabric JAR](https://github.com/DanielAtiasYT/speed-telly/releases/download/v1.7.13/speed-telly-mod-1.7.13%2Bmc1.21.11.jar) |
| Minecraft 1.8.9 | Forge 11.15.1.2318, Java 8 | [Forge JAR](https://github.com/DanielAtiasYT/speed-telly/releases/download/v1.7.13/speed-telly-mod-1.7.13%2Bforge1.8.9.jar) |

Open **Offsets** in the mod menu to load Side or Center, adjust speeds and flats, or export a `.telly` preset for a friend on either loader. The landing target defaults to **570**. Use the **1.6.28** setting at the far left for the original landing behavior, or choose a numeric target from **270 to 570**. Center is the default for new profiles. Saved Side presets keep their selection. Both tabs edit the same target. The number measures thousandths of a block in the direction of travel relative to the end of the support block. A sprinting run-up can bring the first 4BF closer to the target. The exact landing depends on your takeoff.

## Controls

The default main key is **B**. **Right Shift** opens Speed Telly settings. Tap **V** after a landing of **.500** or farther to queue a six-block speed. Hold **V** to repeat when another landing qualifies. Space taps on takeoff. The camera dips for the sixth block and keeps its placement stroke level or downward through recovery. Use Minecraft’s Controls screen to rebind the gameplay keys.

During gameplay, press **Up Arrow** to read the full-screen English and Brazilian Portuguese credits. On Forge, **Esc** or **Back** returns to the game. On Fabric, **Shift + Esc** resumes play. On Fabric, **Return to title** starts a one-minute countdown and then leaves the world. Once started, the countdown runs to completion. Up Arrow works normally in other screens, including chat.

In **Offsets → Speeds**, **Final turn spread** controls how far the camera can finish to either side of straight ahead when u release the main key. It defaults to **±3.0°**. Drag the slider or type a value from **0.0 to 9.9**. Set it to **0** for a straight finish. Saved presets include this setting.

## Five-block flat opener

Hold **Gain** (default **V**) before starting with **B**. If the predicted 4BF landing reaches **.450** and the five blocks are reachable, the opener uses a **1.10s 5BF**. Otherwise it starts with the usual **1.05s 4BF**. Chained flats stay at four blocks.

Open **Offsets → 5BF** to adjust this opener separately or turn off **Gain key opens with 5BF**. The setting travels with your preset.

## Clutch - HH

Set **Speed Telly Mod: Clutch - HH** in Minecraft Controls first. It starts unbound. Keep holding **W** yourself as you approach the finish.

- **Tap** for a floor clutch. If the top route needs three blocks, the mod checks for a reachable two-block route one level lower.
- **Hold** for a clutch and a head hitter. You can hold the key during a speed and let the current segment finish. If the landing is already reachable, the mod can go straight to the head hitter.
- Release the key to stop automatic jump taps. You can still press Space yourself.
- The mod prefers a center anchor and checks both sides when needed. It can use full blocks, slabs, stairs and some other wide faces. It extends a ceiling by at most three blocks.
- Open **Offsets** and choose **Clutch** or **HH** for separate aim, height, spread and easing settings. Both sets save with your preset.

## Build from source

For Forge, follow the [Java 8 build instructions](forge-1.8.9/README.md). For Fabric, install a JDK 21 and run the Gradle wrapper in the directory containing `build.gradle`. The first build needs internet access to obtain the build tools and game dependencies.

- Windows PowerShell: `.\gradlew.bat build`
- Linux or macOS: `./gradlew build`

The mod is written to `build/libs/speed-telly-mod-1.7.13.jar`. The repository includes the credit artwork and its public signature, so building from source requires no release credentials. To regenerate the artwork from the notice text and font, install Python and Pillow and run `python art/generate.py`. Changing the artwork changes its signed digest.

## Verify DanielAtias’s release

Compare the SHA-256 fingerprint of the release certificate with the one published by DanielAtias. The official certificate for this series is:

```text
521A87AF6FAB8E4671747789CDC7A1A377B71534092C50FE4D00231A148040B4
```

On Windows, verify the downloaded JAR against the signed release record:

```powershell
.\verification\Verify-SpeedTelly.ps1 .\speed-telly-mod-1.7.13+mc1.21.11.jar
```

On a system with OpenSSL and a JDK, verify the certificate fingerprint, the signed record and the JAR:

```sh
openssl x509 -inform DER -in verification/DanielAtias.cer -noout -fingerprint -sha256
openssl x509 -inform DER -in verification/DanielAtias.cer -pubkey -noout > release-public.pem
openssl dgst -sha256 -verify release-public.pem -signature verification/1.7.13-fabric.sig verification/1.7.13-fabric.json
openssl dgst -sha256 speed-telly-mod-1.7.13+mc1.21.11.jar
jarsigner -verify speed-telly-mod-1.7.13+mc1.21.11.jar
```

Compare the JAR digest with the `sha256` field in the verified JSON. For the Forge JAR use the `1.7.13-forge` record and signature instead. You can also verify the downloaded source ZIP and JAR against the release’s detached signature on `SHA256SUMS.txt` with `openssl dgst -sha256 -verify release-public.pem -signature SHA256SUMS.sig SHA256SUMS.txt`, then compare their digests with the listed values.

## License and attribution

The original Speed Telly code is licensed under **GPL-3.0-only**. Keep the copyright and original developer notices when redistributing it, and identify changes in modified releases. The accompanying NOTICE records the original authorship and the third-party licenses. See [LICENSE](LICENSE) and [NOTICE](NOTICE).
