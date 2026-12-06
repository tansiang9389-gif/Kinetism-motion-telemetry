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

### Share Today's massages with the physiotherapist

**What:** Record each "Massage the arm" step of Today's exercise flow in the
backend, so the physiotherapist sees it with the day's rounds, and let the
physiotherapist write the massage instructions for a patient.

**Why:** The flow puts a massage after each exercise, but the tick is kept on the
phone only (`CareLog`) and the instructions are general safety text. The
physiotherapist cannot see whether massages happen, and a second phone of the same
patient starts the day without them.

**Context:** `apps/kinetism_android/app/src/main/java/com/kinetism/app/care/CareLog.kt`
keeps the ticks per patient and day (a week of days, cleared on sign-out);
`MassageScreen.kt` shows `MASSAGE_STEPS`. Needs a care-activity table with RLS
(patient writes their own, the assigned physiotherapist reads), pgTAP tests, the
outbox and Room cache, the desktop app reading it, and a plan field or patient note
for the physiotherapist's own massage instructions.

**Effort:** M
**Priority:** P2
**Depends on:** The user's answer on whether massages should be shared

### Use the pose cards in the game briefing's calibration

**What:** Show the game briefing's two-pose calibration as the arm check's pose
cards (both poses side by side, the one to hold outlined, a tick once captured,
Capture), with fewer words.

**Why:** Since 0.5.0.0 the arm checks calibrate with pose cards, but a game's
briefing still shows one large pose picture with step chips and longer text. The
same step looks different in two places.

**Context:** The cards are `PoseCard` in
`apps/kinetism_android/app/src/main/java/com/kinetism/app/ui/session/AssessScreen.kt`;
the briefing's card is `CalibrationCard` in `ui/games/PlayScreen.kt`. The supine
lift calibrates lying down, so its rest pose needs its own picture
(`CalibrationPose` in `core/ui/.../body/Figures.kt` draws a seated side view).
`PlayBriefingWalkthroughTest` looks for the briefing's calibration card.

**Effort:** S
**Priority:** P3
**Depends on:** None

### Animate the exercise pictures

**What:** Make the exercise pictures move: the arm goes through the exercise's
movement in a slow loop (start, end, back) on the exercise screen's picture, and
"How to move" plays its three stills as one animation.

**Why:** The user asked to "animate the animation" (6 December 2026), then to keep
it for later. A moving picture shows how to do the exercise better than three
stills, like the exercise videos in the fitness apps the user referred to.

**Context:** `ExercisePictogram` in
`apps/kinetism_android/core/ui/src/main/java/com/kinetism/ui/body/Pictograms.kt`
draws one still per `MoveFrame` from each exercise's `Move`: the arm's joints at
the start and at the end, and the hand's way between them (a line, or an arc round
the shoulder for a lift). An animation can interpolate the joints (or the angle on
the arc) over time, for example with `rememberInfiniteTransition`, on the picture
in `ExerciseHero` (`app/.../ui/games/ExerciseBriefing.kt`). Keep it calm (DESIGN.md
"Motion": slow, ease-in-out, never flashing), show the stills when Android's
"Remove animations" is on, and keep one sentence for screen readers.

**Effort:** S
**Priority:** P3
**Depends on:** None

## Completed

### Bottom tab bars and a new Today screen

Done with the final Calm Instrument screens: tab bars for both roles (patients:
Today, Exercises, Progress, Me; physiotherapists: Patients, Inbox, Settings),
the new Today, Progress and Patients screens, the three-field game HUD and the
round result with today's plan arc. Deep links open the Exercises tab, the
patient's Notifications or the physiotherapist's Inbox. See the decisions log in
`DESIGN.md`.
