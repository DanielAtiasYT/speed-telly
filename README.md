# Speed Telly Mod

hey its DanielAtias. i made this telly bridge mod for fabric 1.21.11 so u can do speed tellies and 4b flats by holding one key.

by default u hold **B** to start with a 4b flat and go into speeds. if u wanna do more flats just hold **N** while bridging. **Right Shift** opens the settings so u can set it up how u like.

before u play, read the [warning](WARNING.md). if u wanna share the mod or make a fork, here's [how the credits and terms work](TERMS.md).

grab the [signed 1.6.28 release](https://github.com/DanielAtiasYT/speed-telly/releases/tag/v1.6.28) or the [original 1.5.4 archive](https://github.com/DanielAtiasYT/speed-telly/releases/tag/v1.5.4). new public versions start at 1.6.28.

| Credits | |
| --- | --- |
| Original developer | DanielAtias |
| Playtester | GriGlow |
| Security guardian | aliaggah |

## Install 1.6.28

Use Java 21, Minecraft 1.21.11, Fabric Loader 0.18.6 and Fabric API 0.141.3+1.21.11 (the tested versions). Put the release JAR in the instance’s `mods` folder. If you already have Speed Telly installed, replace its existing JAR so the instance contains one copy of the mod.

## Controls

The default main key is **B**. **Right Shift** opens Speed Telly settings. Use Minecraft’s Controls screen to rebind the gameplay keys.

During gameplay, press **Up Arrow** to read the full-screen English and Brazilian Portuguese credits. Press **Shift + Esc** to resume playing. The only button, **Return to title**, starts a one-minute countdown and then leaves the world. Once started, the countdown runs to completion. Up Arrow works normally in other screens, including chat.

## Build from source

Install a JDK 21 and run the Gradle wrapper in the directory containing `build.gradle`. The first build needs internet access to obtain the build tools and game dependencies.

- Windows PowerShell: `.\gradlew.bat build`
- Linux or macOS: `./gradlew build`

The mod is written to `build/libs/speed-telly-mod-1.6.28.jar`. The repository includes the credit artwork and its public signature, so building from source requires no release credentials. To regenerate the artwork from the notice text and font, install Python and Pillow and run `python art/generate.py`. Changing the artwork changes its signed digest.

## Verify DanielAtias’s release

Compare the SHA-256 fingerprint of the release certificate with the one published by DanielAtias. The official certificate for this series is:

```text
521A87AF6FAB8E4671747789CDC7A1A377B71534092C50FE4D00231A148040B4
```

On Windows, verify the downloaded JAR against the signed release record:

```powershell
.\verification\Verify-SpeedTelly.ps1 .\speed-telly-mod-1.6.28+mc1.21.11.jar
```

On a system with OpenSSL and a JDK, verify the certificate fingerprint, the signed record and the JAR:

```sh
openssl x509 -inform DER -in verification/DanielAtias.cer -noout -fingerprint -sha256
openssl x509 -inform DER -in verification/DanielAtias.cer -pubkey -noout > release-public.pem
openssl dgst -sha256 -verify release-public.pem -signature verification/1.6.28.sig verification/1.6.28.json
openssl dgst -sha256 speed-telly-mod-1.6.28+mc1.21.11.jar
jarsigner -verify speed-telly-mod-1.6.28+mc1.21.11.jar
```

Compare the JAR digest with the `sha256` field in the verified JSON. The `baseSha256` field identifies the earlier 1.6.28 build this release was made from. You can also verify the downloaded source ZIP and JAR against the release’s detached signature on `SHA256SUMS.txt` with `openssl dgst -sha256 -verify release-public.pem -signature SHA256SUMS.sig SHA256SUMS.txt`, then compare their digests with the listed values.

## License and attribution

The original Speed Telly code is licensed under **GPL-3.0-only**. Keep the copyright and original developer notices when redistributing it, and identify changes in modified releases. The accompanying NOTICE records the original authorship and the third-party licenses. See [LICENSE](LICENSE) and [NOTICE](NOTICE).
