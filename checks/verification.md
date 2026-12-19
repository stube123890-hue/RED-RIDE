# RED RIDE 1.0.0 verification

The tested package is `dev.redride`, version code 1. The signed APK contains arm64-v8a libraries and requires API 33 or newer. It targets API 37.

| File or signer | SHA-256 |
| --- | --- |
| RED-RIDE-1.0.0-arm64.apk, 34,429,676 bytes | `f1933e3b444a43850c168fcf3d74bf15b8efd757b9e2a533357a85d2a4b96813` |
| Release certificate, RED RIDE Personal Build | `df6572e7b900a4d028cc75329246e7a214acaa834159694a3d2526a44864e261` |
| Optional Qwen2.5 1.5B Q8 download, 1,597,922,856 bytes | `c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e` |

## Checks run

| Check | Outcome |
| --- | --- |
| Kotlin compilation and release packaging | Passed |
| Android lint | No errors. Two warnings for an ARM-only package on ChromeOS and a newer test-only org.json version. |
| apksigner, zipalign and ZIP integrity | APK signature scheme v3 verified. 16 KB ZIP alignment verified. All load segments in the four ARM64 libraries had 16 KB alignment. |
| ControlsWaitTest | 4 passed. Connection, reconnect, disable and timeout handling. |
| GuideTest | 11 passed. Prompt data, step validation, changed windows, authorization lifetime, privacy filters and malformed responses. |
| ProviderTest | 7 passed. Local HTTP mock, request payloads, endpoint constraints, redirect refusal, HTTP 429, cancellation, downloads and partial-file handling. |
| ScreenSmoke | 1 passed. Android 15 Robolectric simulation, model selection, validation errors, local profile save and rendering. |
| Optional CPU model check | 9 of 9 synthetic cases matched the expected step or answer on the desktop host. |

The model check used the pinned weights and a desktop LiteRT-LM 0.21.0 CPU runtime. The test host lacked the Linux CPU topology file, so its desktop runtime used a temporary substitute for that CPU list. This host-only adjustment is absent from the Android libraries. The examples are small developer checks. They do not measure phone speed or real-world task reliability.

## Coverage gaps

The full Android emulator timed out during system startup. No physical OnePlus 10R, real provider key, handset Keystore, live Accessibility session or microphone was available for end-to-end testing. No provider was charged for the test suite. Hardware support, model latency, individual app labels and provider access still need device confirmation.

### Optional phone check

1. Verify **Models → Test** with Qwen. Enable airplane mode after the download and use **Ask only** to check offline inference.
2. In Clock, try a read-only question and check the answer against the screen.
3. Try **Open the timer tab**. Confirm the red outline, tap **Apply** once and then stop the session.
4. Request another step, switch away before accepting, and verify that the active session closes.
5. If using a provider, test with synthetic labels before allowing any real screen context. Remove a saved key and confirm the app requests it again.

## Android 15 test renders

The images below are the app’s own views rendered by Robolectric with synthetic inputs.

| First launch | Model download |
| --- | --- |
| ![Home](screens/home.png) | ![On-device configuration](screens/local.png) |

| API setup | Local server selected |
| --- | --- |
| ![API configuration](screens/api.png) | ![Local server](screens/configured.png) |
