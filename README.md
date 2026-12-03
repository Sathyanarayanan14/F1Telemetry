# F1 Pit Wall (F1Telemetry v0.80)

Android live telemetry dashboard and offline AI race engineer for **EA Sports F1 25** (including the **2026 Season Pack DLC** UDP telemetry format). Runs in landscape on your phone over Wi-Fi while you race on PC/console, renders live car/track telemetry, and speaks to you like a race engineer.

---

## Quick Setup (In-Game & App)

1. Connect your phone and gaming PC/console to the **same Wi-Fi network** (or use phone hotspot).
2. Open the **Setup** tab in F1 Pit Wall to see your phone's local IP address.
3. In **F1 25 → Settings → Telemetry Settings**:
   - **UDP Telemetry**: `On`
   - **UDP IP Address**: *(the IP shown in Setup)*
   - **UDP Port**: `20777`
   - **UDP Send Rate**: `60Hz`
   - **UDP Format**: `2025` or `2026`
4. *(Optional)* To trigger voice radio from a PC wheel/keyboard hotkey, run [`tools/pit_talk.py`](tools/pit_talk.py) on your PC (sends `TALK` over UDP port `20778`).

---

## Dashboard & Tabs

- **Dash**: Speed, gear, 15 shift/rev LEDs, spring-smoothed F1 butterfly steering wheel (configurable 180°–720° lock-to-lock, default 360°), throttle/brake pedals & trace, circular G-force meter, live delta vs best lap, predicted & optimal lap times, sector colours, gaps ahead/behind, 4-corner tyre cells (wear, surface/inner temp, pressure, brake temp, lock-up/wheelspin indicators), 4-stage component damage chips (`F.WING`, `R.WING`, `FLOOR`, `ENG`), fuel margin, ERS, brake bias, fuel mix, flags, DRS / 2026 overtake & aero, penalties/warnings, weather/rain warning, and latest radio call.
- **Damage**: F1 `VEHICLE DAMAGE` HUD with a top-down wireframe F1 car schematic, 5 right-side status icon tiles, `LF`/`RF`/`LR`/`RR` corner blocks, Body/Aero/Brakes breakdown, and regulation-aware Power Unit wear (`2025` vs `2026` components) on a unified **4-stage Green → Yellow → Orange → Red** scale (`<20%`, `<45%`, `<70%`, `≥70%`).
- **Race**: Timing tower with **full driver names**, tyre compound/age, pit stops, and intervals, paired with **preloaded circuit maps for all 32 F1 25 + 2026 tracks** (rendered immediately before Lap 1, including Madrid and reverse layouts). Team colours match official 2024–2026 liveries and automatically reflect **My Team / Custom Team** primary livery colours from UDP (`m_myTeam` + `m_liveryColours[0]`) or an optional manual colour picker in **Setup**.
- **Pace**: Lap-by-lap table with sector colours, speed trace vs best lap, corner-by-corner time loss & cause, and driving-skill profile.
- **Strategy**: Pit loss, rejoin prediction, session-learned tyre degradation regression, stint plan, weather forecast, and stewards/penalties log.
- **Radio**: Push-to-talk (`TALK` button, volume keys, Bluetooth headset button, wake word `"engineer"` / `"radio"`, or PC hotkey), typed Q&A, quick-question shortcuts, and live AI/rule status.
- **Setup**: UDP IP/port listener, Demo grid selector (`2025`/`2026`), My Team / Custom Team colour override, steering wheel rotation, voice speed, personality, and optional on-device LLM loader.

---

## Race Engineer & On-Device AI

- **100% Offline Rule Engine (Default & Fallback)**: Session-aware (`FP1/FP2/FP3`, `Qualifying`, `Sprint`, `Race`), distinguishes track-limit warnings from time penalties, paces calls (`MIN_GAP_MS = 18s`) so it doesn't spam during corners, and always reads out **full driver names**.
- **On-Device LLM via Google LiteRT-LM (`0.20.0`)**: Completely offline on-device inference (no API keys or cloud calls). Replies are tagged `AI` or `RULES` and filtered by [`Advisor.grounded`](core/src/main/kotlin/com/f1pit/core/Advisor.kt) so hallucinated numbers, non-ASCII glitches, repetition loops, or abbreviated driver codes are discarded safely.

---

## Supported On-Device LLMs (Direct Downloads)

Load any `.litertlm` file onto your phone, open **Setup → Language model → Choose model file**, and select it.

> **Recommendation:** Start with **Gemma 4 E2B** (`gemma-4-E2B-it.litertlm`). It is ungated (Apache-2.0) and downloads directly without a Hugging Face login.  
> **Note:** Qwen 3 `.litertlm` builds are not compatible with this runtime and are unsupported.

| Model | Best For | Size | License / Gate | Direct Download Link |
| :--- | :--- | :---: | :--- | :--- |
| **Gemma 4 E2B** *(Recommended)* | Best balance of speed & quality on mobile (CPU/GPU) | ~2.59 GB | Apache-2.0 (Open) | [Download `gemma-4-E2B-it.litertlm`](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm?download=true) |
| **Gemma 4 E2B (GPU)** | Smaller GPU-targeted build | ~2.34 GB | Apache-2.0 (Open) | [Download `gemma-4-E2B-it-gpu.litertlm`](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it-gpu.litertlm?download=true) |
| **Gemma 4 E4B** | Higher accuracy on 12 GB+ RAM phones | ~3.66 GB | Apache-2.0 (Open) | [Download `gemma-4-E4B-it.litertlm`](https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm?download=true) |
| **Qwen 2.5 1.5B Instruct (Q8)** | Fast open alternative | ~1.60 GB | Apache-2.0 (Open) | [Download `Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm`](https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm?download=true) |
| **Gemma 3 1B IT (Int4)** | Ultra-fast, low memory | ~584 MB | Gemma *(HF login + license accept)* | [Download `gemma3-1b-it-int4.litertlm`](https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/gemma3-1b-it-int4.litertlm?download=true) |
| **FunctionGemma 270M (Q8)** | Smallest / tool-calling focused | ~289 MB | Gemma *(HF login + license accept)* | [Download `mobile_actions_q8_ekv1024.litertlm`](https://huggingface.co/litert-community/functiongemma-270m-ft-mobile-actions/resolve/main/mobile_actions_q8_ekv1024.litertlm?download=true) |
| **Gemma 3n E2B (Int4)** | Gemma 3n mobile build | ~3.66 GB | Gemma *(HF login + license accept)* | [Download `gemma-3n-E2B-it-int4.litertlm`](https://huggingface.co/google/gemma-3n-E2B-it-litert-lm/resolve/main/gemma-3n-E2B-it-int4.litertlm?download=true) |
| **Gemma 3n E4B (Int4)** | Larger Gemma 3n build | ~4.92 GB | Gemma *(HF login + license accept)* | [Download `gemma-3n-E4B-it-int4.litertlm`](https://huggingface.co/google/gemma-3n-E4B-it-litert-lm/resolve/main/gemma-3n-E4B-it-int4.litertlm?download=true) |

*For the Gemma 3 / 3n / FunctionGemma links above, Hugging Face requires signing in and clicking **Acknowledge license** once on the repository page if you haven't already; Gemma 4 and Qwen 2.5 links start downloading immediately.*

---

## Building & Testing

- **Requirements**: Android Studio / AGP `8.7.3`, Kotlin `2.0.21`, Gradle **JDK 17**, `minSdk 26`.
- Run JVM unit tests (`core` module — 28 tests):
  ```bash
  ./gradlew :core:test
  ```
- Build Android debug APK:
  ```bash
  ./gradlew :app:assembleDebug
  ```
