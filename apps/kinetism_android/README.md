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

It uses the Supabase backend in `supabase/` (Kinetism Desktop, `apps/kinetism_desktop`,
has a client for it that is not yet wired into its data store), and its clinical,
calibration and game logic is a line-by-line Kotlin port of the desktop's Rust code (see
[Parity with the desktop app](#parity-with-the-desktop-app)).

## Screenshots

Rendered by the Robolectric walkthrough tests in demo mode (synthetic data), here in
Black; every screen also comes in White (see [Appearance](#appearance-black-white-or-match-phone)).

Patients have four tabs: **Today**, **Exercises** (the plan's exercises as a list, the
warm-up and the arm checks), **Progress** and **Me** (sensor, sync, appearance, reminders).
Physiotherapists have **Patients**, **Inbox** and **Settings**.

**Today** follows the desktop app's patient day. At the top is the **MMT score** of the
newest shoulder test, with how many grades it moved since the test before ("↑ +1 vs last
test"), and the shoulder's MMT at each test. Below that is **Today's exercise flow**:

1. **MMT test**: the shoulder test, then the elbow test, then the results, as the
   desktop's START YOUR DAY.
2. Each exercise of the approved plan, each followed by **Massage the arm** with the
   caregiver.
3. A trophy that unlocks when every step is done.

The next step has a teal outline and opens with one tap. A massage is ticked off on this
phone only; nothing about it is sent to the physiotherapist.

**Exercises** is a dense list. On top is the next exercise with today's plan arc and
**Continue**. Then a row per exercise: a drawing of the movement, the reps, the best score
by a star and a chip (Done, Next, or Steps for an exercise without a game). The next row
is outlined in teal and a tap opens the exercise. **Warm up & check** has three small
tiles: the apple warm-up, and Shoulder and Elbow with the last test's grade (ink once
confirmed, pencil while it is an estimate). Earlier plans fold into one row. Without a plan
to play, one card says why: waiting for approval (with the plan's exercises locked), the
physiotherapist's decision and note, an ended plan, or no plan yet.

An arm check runs through three icon steps: **Sensors** (where A and B go, each ticked
once it reports, and which arm), **Calibrate** (two pose cards) and **Live MMT**.

The **live measurement** works like the desktop's "Step 5 · Live measurement" but shows
the MMT rather than the degree: the grade a recorded attempt would get now, judged at
the highest point of the attempt. It is drawn in pencil until the physiotherapist
confirms it. Under it, a **grade fan** shows the arm moving through a wedge for each
grade, numbered, never in degrees, with the zone the try reached in dashed pencil; then
Record, Again and Stop. The angle, peak, load estimates and the 15-second trace are
folded away under **Angle details**.

<table>
  <tr>
    <td><img src="../../docs/android/patient-home.png" width="200" alt="Today: Welcome, the MMT score 3 of 5 as an estimate with no change since the last test, the shoulder MMT at each test, and Today's exercise flow with the MMT test done and the next step outlined"></td>
    <td><img src="../../docs/android/live-measurement.png" width="200" alt="Live MMT of the shoulder test: the estimate 3 of 5, Fair, in pencil, and the grade fan with the arm in zone 2 and zone 3 reached in dashed pencil, then Record, Again and Stop"></td>
    <td><img src="../../docs/android/patient-exercises.png" width="200" alt="Exercises: the next exercise with today's plan arc and Continue, a row per exercise with reps, best score and Done or Next, then Warm up and check with the last grades"></td>
  </tr>
  <tr>
    <td><img src="../../docs/android/patient-progress.png" width="200" alt="Progress: shoulder lift and elbow bend as lines from where the patient started, then strength in ink with a provisional estimate in pencil"></td>
    <td><img src="../../docs/android/physio-patients.png" width="200" alt="Patients: three counts, search, and patients grouped into Needs attention and On track"></td>
    <td><img src="../../docs/android/physio-confirm-grade.png" width="200" alt="Physiotherapist confirming a provisional grade drawn in pencil"></td>
  </tr>
  <tr>
    <td><img src="../../docs/android/patient-assess.png" width="200" alt="An arm check, step 1 of Sensors, Calibrate and Live MMT: where sensors A and B go, the Left and Right switch, the sensor and the arm's sizes in one line each, and Start"></td>
  </tr>
</table>

<table>
  <tr>
    <td><img src="../../docs/android/game-pnf-d2.png" width="200" alt="PNF D2 fruit-slicing game in 3D, played upright, with reps, score and stars, the shoulder angle and the instruction"></td>
    <td><img src="../../docs/android/game-warmup-apple.png" width="200" alt="Draw-the-apple warm-up"></td>
    <td><img src="../../docs/android/game-result.png" width="200" alt="Round result: score, stars, saved for your physio, and today's plan arc at 3 of 4"></td>
  </tr>
</table>

## Appearance: Black, White or Match phone

Appearance, on **Me** (Settings for a physiotherapist), offers **Match phone** (the
default: it follows the phone's dark or light setting), **Black** (light text on black)
and **White** (dark text on white). The
choice is kept on the phone and applied before the first frame, so the other mode never
flashes in. Colours keep their meaning in both modes (teal is the action and the range
of motion, green is done, violet ink is a grade the physiotherapist confirmed, dashed grey
pencil is the app's estimate, orange needs attention, red means stop), and tests check
their contrast and colour-blind separation in both. The exercise games stay black in every
mode, so the 3D arm reads well from a metre away.

For one-sided neglect, Edge line on **Me** draws a teal line along the left or right
edge of every patient screen as a place to start looking; ask the physiotherapist
which side helps.

<table>
  <tr>
    <td><img src="../../docs/android/patient-home-white.png" width="200" alt="Today in White"></td>
    <td><img src="../../docs/android/patient-home.png" width="200" alt="Today in Black"></td>
    <td><img src="../../docs/android/settings-appearance.png" width="200" alt="Me: sensor, account, and Appearance (Match phone, Black, White)"></td>
  </tr>
</table>

The look is the Calm Instrument design: see [DESIGN.md](../../DESIGN.md) for its colours,
type and rules. Numbers use Barlow Semi Condensed, words Atkinson Hyperlegible Next, and
codes Atkinson Hyperlegible Mono, bundled under the SIL Open Font License (sources and
checksums in [core/ui/FONTS.md](core/ui/FONTS.md)).

## Try it without hardware or a server

On the welcome screen choose **Try the demo** as a patient or as a physiotherapist.
The demo uses synthetic patients and the built-in sensor simulator, runs the same app
code against an in-memory server that applies the database rules, and sends nothing
anywhere; leaving the demo discards it. **Me** (Settings for a physiotherapist) shows that
the demo is running and has **Exit demo**; every page of a demo PDF report says so.

<img src="../../docs/android/welcome.png" width="200" alt="Welcome screen: Try the demo as a patient and caregiver or as a physiotherapist">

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

To install without building, open the newest `android-v*` release on
[Releases](https://github.com/tansiang9389-gif/Kinetism-motion-telemetry/releases) on the
phone and tap its APK. Those builds run the demo only, unless the repository variables
`KINETISM_SUPABASE_URL` and `KINETISM_SUPABASE_KEY` are set when the tag is pushed. Each
release is signed with its own temporary debug key, so uninstall an older Kinetism before
installing a newer release.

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
| **Wi-Fi · `KIN1` board** | Put the phone and the board on the same 2.4 GHz network and set `UDP_HOST` in `firmware/kin1-wifi/include/secrets.h` to the phone's IP address (shown on the Connect screen). Port 4210 (changeable on Me). One IMU: shoulder abduction and the games work; elbow flexion needs the Bluetooth pair. |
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
    <td><img src="../../docs/android/calibrate-measure.png" width="200" alt="Before a measurement: step 2 of 3, the rest and forward poses as cards with the one to hold outlined, then Capture"></td>
  </tr>
</table>

## Games

Each exercise of the approved, unexpired plan opens its exercise screen: the picture of
the move with its place in today's plan, the reps, best score and rounds played, **How to
move** in three stills, the last rounds as bars, the sensor and a calibration step
(ticked chips once both are ready), the stop line and Start. How it works and the helper's
steps sit behind the info button. Then the game: full screen and upright (portrait), the 3D arm in a
mirror view, voice encouragement through Android text-to-speech (switchable on Me),
and a result card.

While playing, three watch-style fields are readable from the stand: **REPS** ("3/8") at
the top left; **SCORE** with three stars at the top right, the mean of what was tried so
far (reps, apples, or a reach game's targets, hit or missed), so it reads like the result
from the first try and meets it at the end; and the **SHOULDER** angle with the round's
best at the bottom left, over one instruction. Beside the score sit the pause button and
**End round** (or Skip apple). Pause opens a sheet with
Resume, End round, the camera view, Exit round and **It hurts, stop now**, which ends the
round at once without saving and tells the patient to rest and to tell the
physiotherapist if the pain stays. HUD text grows with the phone's font size up to 1.5×,
so the arm and the fruit stay in view even at the largest text.

The result card shows the score, stars, "8 reps · 7 clean · shoulder up to 96°", whether
the round was saved for the physiotherapist (or why it is practice), any level unlocked,
and today's plan arc with the finished exercise's segment filling in.

<table>
  <tr>
    <td><img src="../../docs/android/game-paused.png" width="200" alt="The pause sheet with Resume, End round, View, Exit round and It hurts, stop now"></td>
  </tr>
</table>

| Level | Plan exercises |
| --- | --- |
| Draw the apple | Warm-up from Today or Exercises; needs no plan, practice only, never saved |
| PNF D1 / D2 slice | Diagonal fruit slicing across the body |
| Tabletop sliding, supine lift, anti-gravity raise | Reach games: slide or lift the hand to each glowing target |
| Isometric hold | Move to the target and hold still |
| Functional reach | Everyday positions |

Exercises without a game show a row with a Steps chip that opens the
physiotherapist's instructions and the helper's safety steps. A round pauses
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

* Not yet run on a real phone: checked on the Android emulator (Android 16) and by JVM
  and Robolectric tests (including rendered screens and games), Android lint and the R8
  release build. Bluetooth,
  Wi-Fi, push delivery, writing the PDF and text-to-speech need a check on a real
  phone. Bluetooth also needs the repaired master A IMU (see [TODOS.md](../../TODOS.md));
  the Wi-Fi `KIN1` board and the simulator cover demos.
* Voice encouragement needs a text-to-speech engine (Google's is preinstalled on most
  phones); without one the games run silently.
* Android 16 and later ignore the portrait request on large screens (tablets, unfolded
  foldables); held sideways there, the game keeps its three fields and the controls in
  the corners.
* Password reset and resend-confirmation are not built (an administrator resets
  passwords in the Supabase dashboard).
* Billing and referral codes, messaging, AI coaching and iOS are out of scope.
