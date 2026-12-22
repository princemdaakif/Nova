# Nova — Offline Multilingual Voice & Screen Assistant

**App by: Mohammed Aakif**  
Package: `com.nova.aakif`

Nova is a privacy-first, offline native Android assistant built with Kotlin and Jetpack Compose. It combines offline wake-word detection (Vosk English), offline speech recognition across **English + 22 Indian Eighth Schedule languages** (AI4Bharat IndicConformer int8 via `sherpa-onnx`), and an Android Accessibility Service that controls apps and labels on-screen buttons with tap numbers—while automatically blocking password, OTP, banking, and payment screens.

---

## Features

- **100% On-Device Voice & Screen Execution**:
  - Offline English wake word (`"Hey Nova"` by default, editable in Settings with live Vosk vocabulary validation).
  - English commands use Android's on-device `SpeechRecognizer` with automatic offline Vosk fallback (or Sherpa English if downloaded).
  - 22 Indian languages powered offline by `sherpa-onnx` and AI4Bharat IndicConformer int8 models.
  - Filler word filtering (`uh`, `um`, `मतलब`, `अच्छा`, etc.) and self-correction handling (`"open whatsapp no wait telegram"` -> `open telegram`).
  - Native + English cross-script matching for apps and contacts (e.g., `"व्हाट्सएप खोलो"` -> opens WhatsApp; `"राहुल को कॉल करो"` -> finds `Rahul`).
  - Offline Text-to-Speech using installed system offline voices, with inline text + **Install Voice** shortcut when a language voice isn't installed yet.
  - Selectable UI language (including RTL support for Urdu and Kashmiri) plus System, Light, and Dark Material 3 themes.
- **Works Across All Apps (Accessibility Service)**:
  - Open any installed app, or say `"open it again"` / `"open that contact"` to recall the last app or contact.
  - Tap or long-press buttons by label or description, type into fields, and search inside apps.
  - `"Show numbers"` places numbered badges over every clickable/editable element so you can say `"tap 5"` or `"long press 3"`.
  - Global navigation: Scroll up/down, Swipe left/right, Back, Home, Recents.
  - Device actions: Call, WhatsApp, SMS, Set Alarm, Torch on/off, Volume up/down/mute, Media play/pause/next/previous.
  - Smart disambiguation when multiple apps or contacts match, and mandatory explicit confirmation before calling, sending messages, deleting, or buying/paying.
- **My Voice Only (Offline Speaker Verification)**:
  - Verifies your voice on the wake word, every command, and every confirmation (including `"yes"`) using `sherpa-onnx` speaker embedding models (WeSpeaker ResNet34 or NVIDIA NeMo TitaNet-Small).
  - Enroll your trigger word and sentences in quiet and noisy places across your chosen languages.
  - Silently ignores other speakers; if unsure, asks you to repeat and takes no action.
  - Stores only the encrypted voice profile on-device (Android Keystore AES-256-GCM) — never uploaded.
  - Voice Lock settings (enable, strictness slider, test, re-record, delete) require fingerprint or screen lock; changing the trigger word prompts re-enrollment.
  - Risky actions (calls, messages, deleting, disabling Location, and security settings) also require the phone to be unlocked.
- **System Settings by Voice**:
  - Direct API control for brightness, volume %, ringer/vibrate/silent/DND, screen timeout, and auto-rotate.
  - Panel + Accessibility toggle with result verification for Wi-Fi, Bluetooth, mobile data, hotspot, location, and airplane mode (with confirmation before actions that could disconnect or lock you out).
  - Say `"open <setting> settings"` to jump directly to any settings page.
- **Speech, VAD & Speed**:
  - Offline Silero VAD (with adaptive RMS fallback) skips silence and background noise.
  - Configurable sensitivity and pause-wait slider (default ~1.5s) so short pauses or `"umm, ahh"` don't cut you off.
  - Live partial text previews, preloaded active models, fast execution of simple commands after voice verification, and one-tap/automatic unloading of unused language packs to save RAM.
- **Reliable After Reboot**:
  - Restarts listening immediately after the first unlock when Android allows (or via `VoiceInteractionService` when Nova is the default assistant).
  - If Android blocks background microphone launch, displays a high-priority `"Tap to start Nova"` notification. Never types or stores your lock PIN or password.

---

## Supported Languages (23)

Each language pack is downloaded, verified on disk, and deleted independently inside the **Languages** tab (showing exact sizes).

| Code | Language | Native Name | Script | Offline STT Engine | Pack Size |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `en` | English | English | Latin | Android On-Device / Vosk / Sherpa NeMo CTC | ~166.5 MB (Sherpa) / ~37 MB (Vosk) |
| `as` | Assamese | অসমীয়া | Bengali-Assamese | Sherpa IndicConformer int8 | ~188.5 MB |
| `bn` | Bengali | বাংলা | Bengali | Sherpa IndicConformer int8 | ~188.5 MB |
| `brx` | Bodo | बड़ो | Devanagari | Sherpa IndicConformer int8 | ~188.5 MB |
| `doi` | Dogri | डोगरी | Devanagari | Sherpa IndicConformer int8 | ~188.5 MB |
| `gu` | Gujarati | ગુજરાતી | Gujarati | Sherpa IndicConformer int8 | ~188.5 MB |
| `hi` | Hindi | हिन्दी | Devanagari | Sherpa IndicConformer int8 | ~188.5 MB |
| `kn` | Kannada | ಕನ್ನಡ | Kannada | Sherpa IndicConformer int8 | ~188.5 MB |
| `ks` | Kashmiri | کٲشُر | Perso-Arabic (RTL) | Sherpa IndicConformer int8 | ~188.5 MB |
| `kok` | Konkani | कोंकणी | Devanagari | Sherpa IndicConformer int8 | ~188.5 MB |
| `mai` | Maithili | मैथिली | Devanagari | Sherpa IndicConformer int8 | ~188.5 MB |
| `ml` | Malayalam | മലയാളം | Malayalam | Sherpa IndicConformer int8 | ~188.5 MB |
| `mni` | Manipuri | ꯃꯩꯇꯩꯂꯣꯟ | Meetei Mayek | Sherpa IndicConformer int8 | ~188.5 MB |
| `mr` | Marathi | मराठी | Devanagari | Sherpa IndicConformer int8 | ~188.5 MB |
| `ne` | Nepali | नेपाली | Devanagari | Sherpa IndicConformer int8 | ~188.5 MB |
| `or` | Odia | ଓଡ଼ିଆ | Odia | Sherpa IndicConformer int8 | ~188.5 MB |
| `pa` | Punjabi | ਪੰਜਾਬੀ | Gurmukhi | Sherpa IndicConformer int8 | ~188.5 MB |
| `sa` | Sanskrit | संस्कृतम् | Devanagari | Sherpa IndicConformer int8 | ~188.5 MB |
| `sat` | Santali | ᱥᱟᱱᱛᱟᱲᱤ | Ol Chiki / Devanagari | Sherpa IndicConformer int8 | ~188.5 MB |
| `sd` | Sindhi | सिन्धी / سنڌي | Devanagari | Sherpa IndicConformer int8 | ~188.5 MB |
| `ta` | Tamil | தமிழ் | Tamil | Sherpa IndicConformer int8 | ~188.5 MB |
| `te` | Telugu | తెలుగు | Telugu | Sherpa IndicConformer int8 | ~188.5 MB |
| `ur` | Urdu | اردو | Perso-Arabic (RTL) | Sherpa IndicConformer int8 | ~188.5 MB |

> Note: All 22 Indic languages share a single `66 KB` `tokens.txt` vocabulary file.

---

## Example Voice Commands & Editable JSON

All command trigger words, filler words, and self-correction phrases are stored in per-language JSON files (`app/src/main/assets/commands/<lang>.json`) and seeded to editable app storage. You can customize or reset any language's commands directly inside **Settings -> Commands JSON** or **Languages -> Commands JSON**.

- **Apps & Context**: `"open WhatsApp"`, `"व्हाट्सएप खोलो"`, `"open it again"`, `"open that contact"`
- **Screen Numbers & Tapping**: `"show numbers"`, `"tap 5"`, `"long press 2"`, `"tap Submit"`, `"hide numbers"`
- **Typing & Search**: `"type hello world"`, `"type hello into 3"`, `"search wireless headphones"`
- **Navigation**: `"scroll down"`, `"scroll up"`, `"swipe left"`, `"swipe right"`, `"back"`, `"home"`, `"recents"`
- **Communication (with confirmation)**: `"call Rahul"`, `"WhatsApp Amma saying reached home"`, `"SMS Priya saying on my way"`
- **Device & Media**: `"set alarm for 7 am"`, `"torch on"`, `"torch off"`, `"volume up"`, `"volume 40%"`, `"brightness 70%"`, `"silent mode"`, `"do not disturb on"`, `"screen timeout 2 minutes"`, `"auto rotate off"`, `"turn off wifi"`, `"open bluetooth settings"`, `"play"`, `"pause"`, `"next song"`

---

## Permissions Explained

During onboarding (**Setup** tab), Nova shows a reason and live status tick for each optional/required permission:

1. **Microphone (`RECORD_AUDIO`)**: Captures wake word and voice commands locally.
2. **Contacts (`READ_CONTACTS`)**: Resolves spoken contact names across English and Indian scripts.
3. **Phone (`CALL_PHONE`)**: Starts phone calls only after explicit confirmation.
4. **SMS (`SEND_SMS`)**: Sends text messages only after explicit confirmation.
5. **Notifications (`POST_NOTIFICATIONS`)**: Displays the ongoing listening notification with Stop button, plus a tap-to-start notification after reboot when Android 14+ restricts background mic service launch.
6. **Accessibility Service**: Powers cross-app button discovery, tapping, scrolling, typing, and `"Show numbers"` overlays.
7. **Display Over Other Apps (`SYSTEM_ALERT_WINDOW`)**: Fallback overlay permission for status banners.
8. **Ignore Battery Optimization**: Keeps offline wake-word listening reliable in the background.
9. **Default Digital Assistant**: Allows launching Nova from system assistant gestures and restoring listening after reboot.
10. **Modify System Settings (`WRITE_SETTINGS`)**: Adjusts brightness, screen timeout, and auto-rotate by voice.
11. **Do Not Disturb Access (`ACCESS_NOTIFICATION_POLICY`)**: Enables ringer/silent/DND control by voice.
12. **Biometrics / Screen Lock (`USE_BIOMETRIC`)**: Protects Voice Lock settings from unauthorized changes.

---

## Privacy & Safety Guarantees

- **Zero Telemetry**: No analytics SDKs, no crash trackers, no ads, no accounts, and no cloud voice/LLM calls.
- **Network Scope**: Internet access is used exclusively when you tap **Download** for Sherpa/IndicConformer or Vosk model files.
- **Sensitive Screen Guard (`SensitiveScreenGuard`)**: Accessibility reading and tap actions automatically refuse to inspect or act on password fields, OTP screens, banking apps, UPI/payment apps, checkout/card screens, and security confirmation screens, and hide any active number badges immediately.
- **Confirmation Gate**: Sending SMS/WhatsApp messages, placing phone calls, deleting items, or payment/purchase actions always require explicit confirmation.

---

## Build & Installation

### Local Build

```bash
# Run unit & Robolectric tests
./gradlew :app:testDebugUnitTest

# Build debug APK
./gradlew assembleDebug
```

### Signing & GitHub Automated Release

`.github/workflows/release.yml` automatically builds a signed release APK and attaches it to a GitHub Release whenever a tag matching `v*` is pushed.

1. Generate an upload keystore (do **not** commit `.jks` or `.keystore` files — `.gitignore` excludes them):
   ```bash
   keytool -genkey -v -keystore release-keystore.jks \
     -keyalg RSA -keysize 2048 -validity 10000 -alias upload
   ```
2. Base64-encode the keystore:
   ```bash
   base64 -w 0 release-keystore.jks
   ```
3. Add these four Repository Secrets in **GitHub Settings -> Secrets and variables -> Actions**:
   - `KEYSTORE_BASE64`: Base64 output from step 2
   - `KEYSTORE_PASSWORD`: Keystore password
   - `KEY_ALIAS`: Your key alias (e.g. `upload`)
   - `KEY_PASSWORD`: Key password
4. Tag and push a release:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```

---

## Model & Library Credits

- **IndicConformer Speech Recognition Models**: [AI4Bharat IndicConformer](https://huggingface.co/ai4bharat) quantized & packaged for `sherpa-onnx` by [NiranjanYadavIN/indicconformer-sherpa-onnx](https://huggingface.co/NiranjanYadavIN/indicconformer-sherpa-onnx)
- **Offline ONNX Speech Runtime**: [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)
- **Speaker Verification Models**: WeSpeaker ResNet34 (`wespeaker_en_voxceleb_resnet34.onnx`) and NVIDIA NeMo TitaNet-Small (`nemo_en_titanet_small.onnx`) via [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx/releases/tag/speaker-recongition-models)
- **Voice Activity Detection**: Silero VAD (`silero_vad.onnx`) via [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models)
- **Offline Wake Word & English Fallback**: [Alpha Cephei Vosk](https://alphacephei.com/vosk/) (`vosk-android`)

---

**App by: Mohammed Aakif**
