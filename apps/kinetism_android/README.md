# Kinetism for Android

Native Android app (Kotlin + Jetpack Compose) for home arm rehabilitation with the
Kinetism sensors. One APK serves both roles:

* **Patient (with a caregiver):** connect the sensors, calibrate, measure shoulder
  abduction and elbow flexion, get a provisional MMT estimate, play the exercises of
  the physiotherapist-approved plan as games, follow progress, get daily reminders.
* **Physiotherapist:** see assigned patients with flags (plan to review, grades to
  confirm, inactivity, grade drops), confirm or override grades, approve plans, invite
  patients, send reminders, export PDF progress reports.

> Development software, not a clinically validated medical device. Automatic grades
> are provisional estimates for physiotherapist review; force and torque are
> estimates, not measurements.

It shares the Supabase backend (`supabase/`) with Kinetism Desktop
(`apps/kinetism_desktop`), and its clinical, calibration and game logic is a
line-by-line Kotlin port of the desktop's Rust code (see [Parity with the desktop
app](#parity-with-the-desktop-app)).

## Screenshots

Rendered by the Robolectric walkthrough tests in demo mode (synthetic data), here in
Black; every screen also comes in White (see [Appearance](#appearance-black-white-or-match-phone)).

<table>
  <tr>
    <td><img src="../../docs/android/welcome.png" width="200" alt="Welcome screen with sign-in and the demo"></td>
    <td><img src="../../docs/android/patient-home.png" width="200" alt="Patient home: sensor status, today's plan bar and exercises"></td>
    <td><img src="../../docs/android/patient-assess.png" width="200" alt="Measurement, step 1 of set up, calibrate and measure"></td>
  </tr>
  <tr>
    <td><img src="../../docs/android/patient-progress.png" width="200" alt="Progress: confirmed grades in ink and a provisional estimate"></td>
    <td><img src="../../docs/android/physio-patients.png" width="200" alt="Physiotherapist dashboard with counts and patient flags"></td>
    <td><img src="../../docs/android/physio-confirm-grade.png" width="200" alt="Physiotherapist confirming a provisional grade drawn in pencil"></td>
  </tr>
</table>

<table>
  <tr>
    <td><img src="../../docs/android/game-pnf-d2.png" width="200" alt="PNF D2 fruit-slicing game in 3D, played upright, with reps, the angle dial and the instruction"></td>
    <td><img src="../../docs/android/game-warmup-apple.png" width="200" alt="Draw-the-apple warm-up"></td>
    <td><img src="../../docs/android/game-result.png" width="200" alt="Round result with stars and streak"></td>
  </tr>
</table>

## Appearance: Black, White or Match phone

Settings, Appearance offers **Match phone** (the default: it follows the phone's dark or
light setting), **Black** (light text on black) and **White** (dark text on white). The
choice is kept on the phone and applied before the first frame, so the other mode never
flashes in. Colours keep their meaning in both modes (teal is the action and the range
of motion, green is done, violet ink is a grade the physiotherapist confirmed, dashed grey
pencil is the app's estimate, orange needs attention, red means stop), and tests check
their contrast and colour-blind separation in both. The exercise games stay black in every
mode, so the 3D arm reads well from a metre away.

For one-sided neglect, Settings, Edge line draws a teal line along the left or right
edge of every patient screen as a place to start looking; ask the physiotherapist
which side helps.

<table>
  <tr>
    <td><img src="../../docs/android/patient-home-white.png" width="200" alt="Patient home in White"></td>
    <td><img src="../../docs/android/patient-home.png" width="200" alt="Patient home in Black"></td>
    <td><img src="../../docs/android/settings-appearance.png" width="200" alt="Settings: Appearance (Match phone, Black, White) and Edge line"></td>
  </tr>
</table>

The look is the Calm Instrument design: see [DESIGN.md](../../DESIGN.md) for its colours,
type and rules. Numbers use Barlow Semi Condensed, words Atkinson Hyperlegible Next, and
codes and the live angle Atkinson Hyperlegible Mono, bundled under the SIL Open Font
License (sources and checksums in [core/ui/FONTS.md](core/ui/FONTS.md)).

## Try it without hardware or a server

On the welcome screen choose **Try the demo** as a patient or as a physiotherapist.
The demo uses synthetic patients and the built-in sensor simulator, runs the same app
code against an in-memory server that applies the database rules, and sends nothing
anywhere; leaving the demo discards it. Every screen shows a DEMO banner.

## Requirements

| Tool | Version |
| --- | --- |
| JDK | 21 (Temurin) |
| Android SDK | platform `android-37.2`, build-tools 36.0.0 (AGP installs missing parts) |
| Gradle | wrapper (9.9.3) |
| Phone | Android 8.0 (API 26) or newer; Bluetooth LE for the `Physio_A` pair |

## Configure

Copy nothing secret into the repository. Settings go in
`apps/kinetism_android/local.properties` (git-ignored) or the matching environment
variables:

| `local.properties` key | Environment variable | Value |
| --- | --- | --- |
| `kinetism.supabase.url` | `KINETISM_SUPABASE_URL` | `https://<project-ref>.supabase.co` (or `http://<PC LAN IP>:54321` for a local stack, debug builds only) |
| `kinetism.supabase.publishableKey` | `KINETISM_SUPABASE_KEY` | the **publishable/anon** key. A `sb_secret_`/`service_role` key fails the build. |
| `kinetism.firebase.projectId`, `.appId`, `.apiKey`, `.senderId` | `KINETISM_FIREBASE_*` | optional, for push notifications |

Without a Supabase URL the app offers only the demo. Without Firebase values push is
off; local reminders and the in-app notification inbox still work.

## Build and install

```powershell
cd apps\kinetism_android
.\gradlew.bat assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Release (R8-minified, about 3.5 MB) APK: `.\gradlew.bat assembleRelease`. It is signed
with the key in `keystore.properties` (git-ignored: `storeFile`, `storePassword`,
`keyAlias`, `keyPassword`), or with the debug key when that file is absent, which is
fine for demos but not for distribution.

## Sensors

| Source | How |
| --- | --- |
| **Bluetooth · `Physio_A` pair** | Switch the sensors on and close any other app connected to them (a connected sensor stops advertising). The app finds the master by its name, asks for a 247-byte MTU (the 8-value CSV payload is ~55 bytes) and leaves the connection interval at the firmware's 30–50 ms preference so the master's ESP-NOW link to the forearm sensor is not starved. |
| **Wi-Fi · `KIN1` board** | Put the phone and the board on the same 2.4 GHz network and set `UDP_HOST` in `include/secrets.h` to the phone's IP address (shown on the Connect screen). Port 4210 (changeable in Settings). One IMU: shoulder abduction and the games work; elbow flexion needs the Bluetooth pair. |
| **Simulator** | A virtual arm whose quaternion frames go through the same parser. Practice only in a real account (never saved); saved in the demo. |

A foreground notification keeps the link alive while the app is briefly in the
background.

**Calibration comes first.** No game and no measurement runs on an uncalibrated arm:
the degrees only work after calibration. Before it, and between its two poses, no arm
angle is measured, so none is shown, scored or recorded.
The briefing of every game and step 2 of every measurement hold the desktop's
two-pose calibration (the arm relaxed by the side, then raised straight forward, each
held still for about a second); Start and the measuring step stay locked until it is
done. The calibration carries over between screens and can be redone at any time.
Switching source, Wi-Fi board or arm side always asks for a new one, as on the
desktop, and Play again after a lost calibration returns to the briefing to calibrate
first.

<table>
  <tr>
    <td><img src="../../docs/android/calibrate-game.png" width="200" alt="Before a game: the briefing's calibration card; Start waits for it"></td>
    <td><img src="../../docs/android/calibrate-measure.png" width="200" alt="Before a measurement: step 2 of 3 calibrates the sensors"></td>
  </tr>
</table>

## Games

Each exercise of the approved, unexpired plan opens a briefing (what to do, the
assistance level, the caregiver's instructions, the safety note, the sensor and a
calibration step), then the game: full screen and upright (portrait), the 3D arm in a
mirror view, voice encouragement through Android text-to-speech (switchable in
Settings), and a result card with the score, stars and streak.

While moving, the screen stays quiet: the reps done with a tally and one pause button at
the top; the shoulder angle on a dial with the round's best, and one instruction, at the
bottom. Points and stars wait for the result card. The pause button opens a sheet with
Resume, End round (or Skip apple), the camera view, Exit round and **It hurts, stop
now**, which ends the round at once without saving and tells the patient to rest and to
tell the physiotherapist if the pain stays. HUD text grows with the phone's font size up
to 1.5×, so the arm and the fruit stay in view even at the largest text.

<table>
  <tr>
    <td><img src="../../docs/android/game-paused.png" width="200" alt="The pause sheet with Resume, End round, View, Exit round and It hurts, stop now"></td>
  </tr>
</table>

| Level | Plan exercises |
| --- | --- |
| Draw the apple | Warm-up on the home screen; needs no plan, practice only, never saved |
| PNF D1 / D2 slice | Diagonal fruit slicing across the body |
| Tabletop sliding, supine lift, anti-gravity raise | Reach games: slide or lift the hand to each glowing target |
| Isometric hold | Move to the target and hold still |
| Functional reach | Everyday positions |

Exercises without a game show the physiotherapist's instructions instead. A round pauses
when sensor data stops and resumes when it returns. Only rounds of plan exercises
are saved, linked to their plan item; the simulator in a real account is practice
only. Rounds at the supervised-resistance level ask the caregiver to confirm that the
physiotherapist is present.

## Backend

* Schema, RLS and invitations: `supabase/migrations/` (shared with the desktop).
* Android additions: push tokens, the push trigger and the physiotherapist overview
  view (`20261205000001_android_push_and_overview.sql`) and the `push-notify` Edge
  Function. See [supabase/README.md](../../supabase/README.md) for the local stack,
  seed users and deployment steps.
* Offline first: reads come from a per-user Room cache; patient recordings and game
  rounds are written to the cache and an outbox in one transaction and uploaded by
  WorkManager when there is a connection. Uploads are idempotent (`client_id`), a
  refused upload is parked (Settings shows the reason and a retry) and never blocks
  later ones. Physiotherapist decisions need a connection.

## Architecture

| Module | Contents |
| --- | --- |
| `core:domain` | Pure Kotlin port of the desktop logic: math, BLE/`KIN1` parsing, sensor link rules, calibration and tracking, 3D arm, forearm rotation, MMT grading and force model, exercise suggestions, plan rules, games, simulator. |
| `core:sensor` | Bluetooth (Nordic BLE library), Wi-Fi UDP receiver, `SensorHub`, foreground service. |
| `core:data` | Supabase client (Auth, PostgREST, Realtime), Keystore-encrypted session, Room cache + outbox, sync worker, demo backend. |
| `core:ui` | Calm Instrument theme (Black and White palettes, bundled fonts), components, Canvas charts and the angle fan, body map and figures. |
| `app` | Navigation, screens, reminders, push, PDF reports. |

Manual dependency injection (`AppContainer`), no reflection-based frameworks.

## Parity with the desktop app

`core:domain` ports `math.rs`, `sensor/frame.rs`, `sensor/kin1.rs`, the link rules of
`sensor/mod.rs`/`udp.rs`, `kinematics.rs`, `forearm.rs`, `arm3d.rs`, `armpose.rs`,
`tracker.rs`, `clinical.rs`, `grading.rs`, `model.rs`, `voice.rs`, the plan rules of
`supabase/plans.rs`, `game/*`, `pnf3d.rs`, `scenarios.rs` and `sim.rs`, with every Rust
unit test ported. Rust numeric semantics that differ from Kotlin (`round`, `max`/`min`
with NaN, `rem_euclid`, saturating casts, `fastrand`) are reproduced in
`math/RustNum.kt`. When the desktop logic changes, port the change and its test.

## Test

```powershell
.\gradlew.bat :core:domain:test testDebugUnitTest lintDebug
.\gradlew.bat spotlessCheck
```

Against a local Supabase stack (`supabase start` from the repository root):

```powershell
$env:KINETISM_IT_KEY = "<anon key from: npx supabase status>"
.\gradlew.bat :core:data:testDebugUnitTest --tests "com.kinetism.data.SupabaseLocalIT"
```

## Privacy and security

* Publishable key only; the session is stored encrypted with an Android Keystore key
  in no-backup storage; app data is excluded from cloud backup and device transfer.
* One local database per login: queued uploads are never sent under another person's
  account, and synced data is cleared on sign-out.
* Release builds allow HTTPS only; invitation codes are shown once and never logged;
  push payloads carry no clinical details.

## Known limitations

* Not yet run on a phone or emulator: verified by JVM and Robolectric tests (including
  rendered screens and games), Android lint and the R8 release build. Bluetooth,
  Wi-Fi, push delivery, writing the PDF and text-to-speech need a check on a real
  phone. Bluetooth also needs the repaired master A IMU (see [TODOS.md](../../TODOS.md));
  the Wi-Fi `KIN1` board and the simulator cover demos.
* Voice encouragement needs a text-to-speech engine (Google's is preinstalled on most
  phones); without one the games run silently.
* Android 16 and later ignore the portrait request on large screens (tablets, unfolded
  foldables); held sideways there, the game keeps the reps, the angle dial and the
  controls at the sides.
* Password reset and resend-confirmation are not built (an administrator resets
  passwords in the Supabase dashboard).
* Billing and referral codes, messaging, AI coaching and iOS are out of scope.
