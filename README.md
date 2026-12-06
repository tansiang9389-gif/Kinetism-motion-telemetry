# Kinetism

Home arm rehabilitation for stroke survivors: wearable IMU sensors, a native Android
app for patients (with their caregivers) and physiotherapists, a Windows desktop app
and a shared Supabase backend.

> Development software, not a clinically validated medical device. Automatic grades
> are provisional estimates for a physiotherapist to review; force and torque are
> estimates, not measurements.

<p align="center">
  <img src="docs/android/patient-home.png" width="140" alt="Today: Welcome, the MMT score with its change since the last test, the shoulder MMT at each test, and Today's exercise flow from the MMT test to the next step">
  <img src="docs/android/patient-exercises.png" width="140" alt="Exercises: the next exercise with today's plan arc and Continue, a row per exercise with reps, best score and Done or Next, then Warm up and check">
  <img src="docs/android/live-measurement.png" width="140" alt="Live MMT: the estimate 3 of 5 in pencil and the grade fan with the arm moving through the grade zones, the zone reached in dashed pencil">
  <img src="docs/android/patient-progress.png" width="140" alt="Progress: shoulder lift and elbow bend as lines from where the patient started, and strength per muscle">
  <img src="docs/android/physio-patients.png" width="140" alt="The physiotherapist's patients: three counts, search, Needs attention and On track">
  <img src="docs/android/game-pnf-d2.png" width="140" alt="The 3D fruit-slicing PNF game, played upright, with reps, score and stars, and the shoulder angle">
</p>

<p align="center"><em>Kinetism for Android in its demo (synthetic data): Today's exercise flow, the
exercises in pictures, the live MMT with its grade fan, Progress, the physiotherapist's patients
and an exercise game.</em></p>

<p align="center"><strong><a href="https://github.com/tansiang9389-gif/Kinetism-motion-telemetry/releases/download/android-v0.6.0.0/kinetism-android-v0.6.0.0.apk">Download the Android app (APK)</a></strong><br>
v0.6.0.0 · Android 8.0 or newer · opens the demo, no server needed ·
<a href="https://github.com/tansiang9389-gif/Kinetism-motion-telemetry/releases/tag/android-v0.6.0.0">install steps</a></p>

## What is in this repository

| Part | What it is |
| --- | --- |
| [Kinetism for Android](apps/kinetism_android/README.md) | Native app (Kotlin, Jetpack Compose) for patients and physiotherapists: sensors, calibration, measurement, 3D exercise games, plans, progress, reminders, PDF reports and a demo |
| [Kinetism Desktop](apps/kinetism_desktop/README.md) | Windows app (Rust, egui) for the same sensors: shoulder abduction, the Fruit PNF game, muscle progress |
| [Backend](supabase/README.md) | Supabase schema, row-level security, invitations, push notifications and a local test stack |
| [Wi-Fi sensor firmware](#wi-fi-sensor-firmware) ([firmware/kin1-wifi](firmware/kin1-wifi)) | ESP32-C3 + BNO080 firmware that streams `KIN1` packets over UDP |
| [Bluetooth sensor firmware](firmware/physio-a/README.md) | The `Physio_A` pair's sketches (upper-arm master and forearm sensor) and a [buildable port](firmware/physio-slave/README.md) of the forearm sensor |
| [Design](DESIGN.md) | Calm Instrument, the Android app's design system |

[CHANGELOG.md](CHANGELOG.md) lists what changed in each release, and
[TODOS.md](TODOS.md) tracks open hardware and app work.

## Kinetism for Android

[apps/kinetism_android](apps/kinetism_android/README.md) serves both roles from one APK:

* **Patient with a caregiver:** connect the `Physio_A` Bluetooth pair, a Wi-Fi `KIN1`
  board or the built-in simulator; calibrate (required before every game and every
  measurement); follow Today's exercise flow, as in the desktop app: the MMT test
  (shoulder, then elbow, with the MMT shown live as a provisional estimate), then each
  exercise of the physiotherapist-approved plan as a 3D game, held upright on a stand,
  followed by a massage of the arm; follow progress; get daily reminders.
* **Physiotherapist:** patients grouped by who needs attention, grade confirmation,
  plan approval, invitations, reminders and PDF progress reports.

Patients have four tabs (Today, Exercises, Progress, Me) and physiotherapists three
(Patients, Inbox, Settings). The look is [Calm Instrument](DESIGN.md), modelled on Garmin
Connect and Apple Fitness and calmed down for stroke survivors: Black, White or Match
phone, with the games always on black. The app works offline first and uses the
Supabase backend in [supabase](supabase/README.md).

**Try it without hardware or a server:** on the welcome screen choose **Try the demo**,
as a patient or as a physiotherapist. To build, configure and install it, see the
[app README](apps/kinetism_android/README.md). Releases are tagged `android-v*`, and
GitHub Actions publishes their APK on the
[Releases](https://github.com/tansiang9389-gif/Kinetism-motion-telemetry/releases) page.

## Kinetism Desktop

[apps/kinetism_desktop](apps/kinetism_desktop/README.md) is a Windows app, written in
Rust with egui. It connects from the PC to the `Physio_A` pair over Bluetooth LE, or to
a Wi-Fi sensor running this repository's firmware (`KIN1` over UDP), and stores its
records in the Firestore project of the earlier Flutter prototype. A client for the shared Supabase
backend is built but not yet wired into its data store.

* **Shoulder abduction:** two-pose calibration, live elevation angle with plane and
  elbow checks, estimated arm load and torque, an automatic MMT suggestion (grades 0-3)
  and physiotherapist confirmation of grades 4-5.
* **Fruit PNF game:** Level 0 *Draw the Apple*, Level 1 *PNF D1* and Level 2 *PNF D2*,
  with combos, bombs off the diagonal, stars, a daily streak, voice encouragement and
  an 80% score to unlock the next level.
* **Progress on muscle:** a body map coloured by MMT grade, a daily MMT grid, MMT and
  game trends, and draft next-goal guidance per grade, in patient and physiotherapist
  views.

```powershell
cd apps\kinetism_desktop
cargo run --release
```

A built-in simulator (a mouse-driven virtual arm) allows demos without hardware.

| Level 1 - PNF D1 | Shoulder abduction | Progress on muscle |
| --- | --- | --- |
| [<img src="docs/desktop/game-d1.png" alt="Fruit PNF game Level 1: slicing fruit along the D1 diagonal with combo, bomb and basket" width="260">](docs/desktop/game-d1.png) | [<img src="docs/desktop/measure.png" alt="Live shoulder abduction measurement with angle, peak, load, torque and MMT suggestion" width="260">](docs/desktop/measure.png) | [<img src="docs/desktop/progress.png" alt="Physio progress view with body map, daily MMT level grid and trends" width="260">](docs/desktop/progress.png) |

Screenshots use synthetic demo data (`KINETISM_DEMO`), never real patients.

## Sensors

Two kinds of sensor hardware are supported:

* **`Physio_A` Bluetooth pair:** a master on the upper arm and a forearm sensor that
  reaches it over ESP-NOW. The master advertises `Physio_A` and sends eight quaternion
  values as CSV over Bluetooth LE. Its sketches are in
  [firmware/physio-a](firmware/physio-a/README.md) (kept as supplied; the forearm
  sketch lacks its BNO080 library header), and
  [firmware/physio-slave](firmware/physio-slave/README.md) is a buildable PlatformIO
  port of the forearm sensor with the same protocol.
* **Wi-Fi `KIN1` board:** one ESP32-C3 + BNO080 running
  [firmware/kin1-wifi](firmware/kin1-wifi), which sends binary `KIN1` packets over UDP.

The Android app and Kinetism Desktop read both. The `KIN1` firmware does not speak
the Bluetooth protocol, so a board flashed with it does not work as a `Physio_A` master.

## Wi-Fi sensor firmware

### Hardware configuration

| Signal | ESP32-C3 pin |
| --- | --- |
| BNO080 SDA | GPIO 6 |
| BNO080 SCL | GPIO 7 |
| Switch | GPIO 3 |
| LED | GPIO 20 |
| Battery ADC | GPIO 4 |

The BNO080 address is `0x4B`.

### Configure

In `firmware/kin1-wifi`:

1. Copy `include/secrets.example.h` to `include/secrets.h`.
2. Set the 2.4 GHz Wi-Fi SSID and password.
3. Set `UDP_HOST` to the IPv4 address of the device that receives the packets: the PC
   running Kinetism Desktop (check `ipconfig`), or the phone running the Android app
   (shown on its Connect screen).
4. Keep UDP port `4210` the same in the firmware and the receiver.

`include/secrets.h` is ignored and must not be committed.

If Windows prompts, allow Kinetism Desktop on private networks; otherwise create an
inbound rule for UDP port `4210`.

### Build and flash

```powershell
cd firmware\kin1-wifi
pio run
pio run --target upload --upload-port COM3
pio device monitor --port COM3 --baud 115200
```

Confirm COM3 is still the ESP32-C3 before uploading. Uploading replaces the firmware on
the board.

### Protocol

The firmware sends one packed 64-byte little-endian UDP datagram per sample.

| Field | Type |
| --- | --- |
| Magic (`KIN1`) | `uint32` |
| Version, flags, packet size | `uint8`, `uint8`, `uint16` |
| Sequence, device timestamp ms | `uint32`, `uint32` |
| Quaternion `(w,x,y,z)` | 4 x `float32` |
| Linear acceleration `(x,y,z)` m/s² | 3 x `float32` |
| Gyro `(x,y,z)` rad/s | 3 x `float32` |
| Battery, quaternion accuracy, reserved | `uint8`, `uint8`, `uint16` |
| Measured sample rate Hz | `float32` |

The sequence number lets a receiver detect lost packets.

## Test

Every suite must pass before shipping (see [AGENTS.md](AGENTS.md)).

| Suite | Directory | Command |
| --- | --- | --- |
| Kinetism Android | `apps/kinetism_android` | `./gradlew :core:domain:test testDebugUnitTest lintDebug` |
| Kinetism Desktop | `apps/kinetism_desktop` | `cargo test` |
| Wi-Fi firmware build | `firmware/kin1-wifi` | `pio run` |
| Forearm firmware build | `firmware/physio-slave` | `pio run` |

## Security notes

Git history is not rewritten, so files removed from the tree stay in it. An earlier
upload of this project contained Wi-Fi credentials and an embedded AI API key: rotate
any real Wi-Fi credentials that were in it and revoke that key.

The Flutter prototype and the Python PC dashboard were removed in 0.6.0.0. Like
everything else, they remain in the git history.
