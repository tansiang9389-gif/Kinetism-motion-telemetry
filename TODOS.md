# TODOS

## Hardware

### Fix master A's upper-arm IMU

**What:** Get the BNO080 IMU on Physio_A master A detected again (its serial
log shows `bno1_ok=0`).

**Why:** Without it the Bluetooth pair sends no upper-arm orientation, so
calibration, shoulder abduction and the game cannot use the original
two-sensor setup.

**Context:** An I2C scan on master A (MAC ending B1:70) found no device on any
of 10 SDA/SCL pin pairs, although GPIO6/7 have pull-ups. That points to the
IMU module, its power or its solder joints. The spare master (MAC ending
02:50) runs the same firmware but has no IMU attached. Only the Wi-Fi KIN1
board (MAC ending F8:C8) has a working IMU today.

**Effort:** M
**Priority:** P1
**Depends on:** None

### Restore master A's original firmware

**What:** Flash master A's full-flash backup back onto the board. It still runs
the I2C scanner used for the diagnosis.

**Why:** Master A cannot work as the Physio_A Bluetooth master until its
firmware is restored.

**Context:** The 4 MB backup, its SHA-256 and the exact esptool commands are in
`RESTORE.md` in the firmware backup folder (kept outside this repo). The
ESP32-C3 USB-JTAG link sometimes reports "Corrupt data" on large reads, so
read and verify in chunks.

**Effort:** S
**Priority:** P1
**Depends on:** None

### Test the physio-slave firmware on a board

**What:** Flash `firmware/physio-slave` to a board with a working IMU and
confirm SYNC with the master, ESP-NOW forearm chunks, and a forearm reading in
Kinetism Desktop.

**Why:** The port compiles but has never run on hardware, and elbow flexion
needs the forearm sensor.

**Context:** See `firmware/physio-slave/README.md`. Flashing it onto the Wi-Fi
board (MAC ending F8:C8) replaces its KIN1 Wi-Fi firmware, so that board stops
working as a Wi-Fi sensor.

**Effort:** M
**Priority:** P2
**Depends on:** Fix master A's upper-arm IMU; Restore master A's original
firmware

## Android

### Tell the physiotherapist when a patient stops for pain

**What:** When a patient taps "It hurts, stop now" in a game, record a pain
event and show it to their physiotherapist.

**Why:** Today the stop only happens on the phone. The physiotherapist does not
learn that an exercise hurt, which matters for adjusting the plan.

**Context:** The pause sheet calls `PlaySession.stopForPain()`
(`apps/kinetism_android/app/src/main/java/com/kinetism/app/ui/games/PlaySession.kt`):
the round ends unsaved, the voice says `PAIN_LINE`, and the briefing shows a rest
banner. Nothing reaches the backend. Needs a pain-event table (patient inserts
their own, the assigned physiotherapist reads) with RLS and pgTAP tests, an
outbox upload in `core:data` (offline first, idempotent `client_id`), a patient
flag on the physiotherapist dashboard, and optionally a push through the
existing push trigger and `push-notify` Edge Function. Deferred in the V2 review
(D6) to keep that change UI-only.

**Effort:** M
**Priority:** P1
**Depends on:** None

### Let the physiotherapist set the edge line

**What:** Let the physiotherapist switch on the neglect edge line (left or right)
for a patient, synced to the patient's phone.

**Why:** The design has the physiotherapist choose the scanning cue for a patient
with one-sided neglect. Today the patient or caregiver must find and set it in
Settings.

**Context:** The line is a phone setting in `AppearanceStore`
(`apps/kinetism_android/app/src/main/java/com/kinetism/app/settings/AppearanceStore.kt`,
key `edge_line`) and is drawn by `KScaffold`. Needs a patient column for the side,
RLS so only the assigned physiotherapist changes it, pgTAP tests, a control on
the patient detail screen, sync into the Room cache, and a rule for which wins
when the phone setting differs. Deferred in the V2 review (D5).

**Effort:** M
**Priority:** P2
**Depends on:** None

### Bottom tab bars and a new Today screen

**What:** Add the bottom tab bars from `DESIGN.md` (patients: Today, Exercises,
Progress, Me; physiotherapists: Patients, Inbox, Settings) and restructure Today
around them.

**Why:** Plans, progress and settings now sit behind cards and top-bar icons;
tabs make them one tap away, as in Garmin Connect and Apple Fitness.

**Context:** Navigation is two typed NavHosts in
`apps/kinetism_android/app/src/main/java/com/kinetism/app/ui/KinetismRoot.kt`
(`PatientNavHost` and the physiotherapist host). Tabs change deep links (the
notifications route becomes Inbox), the back stack and the demo walkthrough tests
and screenshots (`DemoWalkthroughTest`, `DemoWalkthroughBlackTest`). Deferred in
the V2 review (D4) so it gets its own change and tests.

**Effort:** M
**Priority:** P2
**Depends on:** None

## Completed
