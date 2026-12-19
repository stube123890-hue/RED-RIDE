# RED RIDE

[**Download the Android APK**](https://github.com/stube123890-hue/RED-RIDE/releases/download/v1.0.0/RED-RIDE-1.0.0-arm64.apk) · [Release notes and checksums](https://github.com/stube123890-hue/RED-RIDE/releases/tag/v1.0.0) · [Source archive](https://github.com/stube123890-hue/RED-RIDE/releases/download/v1.0.0/RED-RIDE-1.0.0-source.zip)

An independent Android adaptation of [Joyride v0.1.24](https://github.com/fundotinc/joyride/tree/866734f6b32d6aefb258a7bd912795cda7bc5e1e). Choose a model on the phone, a local server or your own API provider. No ChatGPT sign-in, Skydive session or developer account is required by the app.

The signed build is for **64-bit ARM phones running Android 13 or newer**. The package is `dev.redride`. It can coexist with Joyride. The APK includes the inference runtime. The model weights download separately.

<p align="center">
  <img src="checks/screens/home.png" width="30%" alt="RED RIDE home screen">
  <img src="checks/screens/local.png" width="30%" alt="Local model setup">
  <img src="checks/screens/api.png" width="30%" alt="Provider settings">
</p>

## First run

1. Install `RED-RIDE-1.0.0-arm64.apk` and open **Models**. Pick one of the options below.
2. Tap **Test**. The app asks the model to pick Search from two invented buttons. No phone access is required. An API test makes one real request to the provider and can cost money.
3. Tap **Use model**. Enter a question and try **Ask only**. This sends the typed question and a short text-only instruction. **Speak** uses Android on-device dictation if available. It requires microphone permission and an installed speech service. You can always type.
4. For phone tasks, tap **Enable phone controls**. Review the disclosure, open Android Accessibility settings and enable **RED RIDE Controls** only if you trust this build. Some managed phones restrict sideloaded accessibility services. Text questions still work without it.

### Choose one model

| Option | What to enter or download |
| --- | --- |
| On device | Tap **Download Qwen · 1.60 GB**. Keep the page open, use Wi-Fi and allow about 4 GB of free storage for weights and cache. Once installed, inference works offline. |
| Import file | Choose a trusted instruction-tuned `.litertlm` file that supports CPU inference. A new import replaces the private model copy. Use **Test** to check compatibility. |
| Local server | Start a compatible server on the phone, for example llama.cpp serving GGUF. The default base is `http://127.0.0.1:8080/v1`. Set the actual port and replace `local-model` with the served model ID. This mode sends no key. |
| [DeepSeek](https://api-docs.deepseek.com/quick_start/pricing/) | Enter a DeepSeek API key. The editable preset is `deepseek-flash`. |
| [Gemini](https://ai.google.dev/gemini-api/docs/openai) | Enter a Gemini API key. The editable preset is `gemini-helium`. |
| [OpenRouter](https://openrouter.ai/openrouter/free) | Enter an OpenRouter key. The default is `openrouter/free`. Availability and model behavior vary. |
| Custom API | Enter a trusted HTTPS base URL, a model ID and a bearer key. The endpoint must support OpenAI-compatible `POST /chat/completions`, non-streaming text messages and a text response at `choices[0].message.content`. |

Model IDs and account access can change. If a preset is unavailable, enter a current model ID from the provider. A 401 or 403 usually requires checking key access. For 429 check the provider quota. A server that returns redirects requires the final URL. A local server can itself forward requests, so check its configuration.

The built-in download uses the [pinned Qwen2.5-1.5B-Instruct Q8 model](https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/tree/60257f9f1d00ca1f24cc5ce3b829b4139be1ca2b) and checks its length and SHA-256 before replacing an existing model. If the download fails, download `Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm` from that revision and use **Import file**. Manually imported files receive format and size checks only. To remove a local copy, use **Models → On device → Remove**.

## First phone task

Try **Open the timer tab** → **Start ride** → choose Clock → **Open app**. Tap **Read screen** in the floating panel. Review the proposed action and the red outline. **Apply** performs one step and reads the next screen. **Refresh** requests another proposal. **Move** shifts the panel between the top and bottom of the display. **Stop** ends the ride.

For a question such as “What time is the alarm?” select **Answer from labels only**. A trailing question mark selects that mode by default. The model receives the question and labels and returns a text reply. Use **More** for a home widget, a Quick Settings tile and license details.

### Capabilities and boundaries

- Actions use Android Accessibility for one chosen app. Supported steps are tap, enter text in an empty editable field, scroll forward or backward, and Android Back. Each needs a fresh approval. The app checks the current window and control list before acting. Changed screens can invalidate a suggestion.
- Sessions allow up to 12 actions or 10 minutes. After reading begins, leaving the chosen app ends the session when the focus change is detected. Screen-off and service disconnect also end it.
- The model sees visible accessibility labels and supported actions. The app does not stream video, record continuous audio, interpret image pixels or use arbitrary coordinate taps. Games, custom canvases, rapidly updating screens and unlabeled controls may be unreadable.
- In API mode the provider receives your task and, during a ride, available screen labels and up to four recent step summaries. Ask only has no screen context. Provider billing and retention policies apply. Review each step. Avoid passwords, one-time codes, personal messages, purchases, destructive tasks and other sensitive data. Password detection and app exclusions cannot identify every private screen.
- Android Keystore protects saved API keys with AES-GCM. Their scope includes the provider and endpoint. **Forget saved key** removes a stored key. Remote calls use HTTPS. The app permits cleartext only to `127.0.0.1` for the local server. The app does not persist a transcript.
- Local inference uses four CPU threads and a 4,096-token context. First load can be slow. Close other heavy apps if the OS reclaims memory. **Stop** cancels pending actions. Native initialization may finish in the background before the engine unloads.

## Build and test

Open the repository root or the extracted `RedRide` directory in Android Studio or use JDK 21, Android SDK platform 37, Build Tools 37.0.0 and platform-tools. Set `ANDROID_HOME` or create an untracked `local.properties` with `sdk.dir`. The wrapper pins Gradle 9.6.1. The project uses AGP 9.4.1 and LiteRT-LM Android 0.21.0.

```sh
chmod +x gradlew
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew -PcheckUi :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

For Windows use `gradlew.bat`. The debug APK is `app/build/outputs/apk/debug/app-debug.apk`. Debug builds use `dev.redride.debug`. For an x86-64 emulator, add `-PrideAbi=x86_64` to the debug build. The optional UI test uses Robolectric with Android 15 and downloads additional SDK artifacts. It renders four PNGs under `app/build`. With offline SDK jars available, add `-ProboSdk=/absolute/path/to/robolectric-jars`.

The release build produces `app/build/outputs/apk/release/app-release-unsigned.apk`. Sign your own builds with a private key you control, for example through Android Studio’s **Generate Signed Bundle / APK**. The supplied APK uses a fresh, personal build certificate. The signing key is excluded. Android requires a matching certificate for updates, so use the debug package or a new application ID for a parallel install of your rebuild. Uninstalling the original deletes its local model and settings.

To verify the delivered APK with Android SDK Build Tools available on your path, run these commands in the directory containing the APK.

```sh
sha256sum RED-RIDE-1.0.0-arm64.apk
apksigner verify --verbose --print-certs RED-RIDE-1.0.0-arm64.apk
zipalign -c -P 16 -v 4 RED-RIDE-1.0.0-arm64.apk
```

The release evidence is in [checks/verification.md](checks/verification.md). To rerun the small desktop model check in a compatible Python environment, download the pinned file and run the following commands.

```sh
python3 -m pip install litert-lm-api==0.21.0
python3 checks/model_check.py Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm
```

## Source map

| Location under `app/src/main/java/dev/redride` | Responsibility |
| --- | --- |
| `MainActivity.kt`, `ModelPage.kt`, `Skin.kt`, `Dictation.kt` | Launcher, provider selection, styling and speech input |
| `OnDevice.kt` | Model files, inference worker, native engine lifecycle and cancellation |
| `Provider.kt`, `Profiles.kt` | Endpoint validation, transport, response handling and protected settings |
| `Guide.kt`, `Screen.kt` | Prompt, validation, current screen, one-use approvals and action dispatch |
| `RideControls.kt`, `RidePanel.kt`, `ControlsWait.kt`, `Shortcuts.kt` | Accessibility service, review overlay, reconnect behavior, widget and tile |

The **RED-RIDE-1.0.0-source.zip** release asset includes a checksum manifest and a source listing. In that extracted project, use `sha256sum -c MANIFEST.sha256` to verify the project files.

## Credits

Joyride by Thomas Dimson and contributors is [MIT licensed](LICENSE). This adaptation retains the wrapper, connection wait logic and tests, and adapts the Android manifest, widget, tile, window selection and overlay. RED RIDE replaces the ChatGPT sign-in and Skydive/WebRTC path with direct text inference and supervised control. The original copyright notice and runtime notices appear in `app/src/main/assets/licenses`. Model weights are separate and subject to their published terms. This is an independent build without affiliation with fun.inc, OpenAI or the listed providers.

