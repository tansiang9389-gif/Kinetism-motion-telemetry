# Changelog

All notable changes to this project are documented in this file.

## [0.6.0.0] - 2026-12-06

### Changed

- **Kinetism for Android: Exercises is a dense list with more pictures**, like the
  fitness apps it was modelled on:
  - On top, **Up next**: the next exercise with its picture, reps and best score,
    today's plan arc ("1/4") and **Continue**.
  - **Today's plan** has a row per exercise: its picture, the reps, the best score by
    a star, and a chip (Done, Next, or Steps for an exercise without a game). The next
    row is outlined in teal, and a tap opens the exercise.
  - **Warm up & check** shows the apple warm-up, Shoulder and Elbow as three small
    tiles, each check with its last grade.
  - Earlier plans fold into one row. Without a plan to play, one card says why:
    waiting for approval (with the exercises locked), the physiotherapist's decision
    and note, an ended plan, or no plan yet.
- **The exercise screen** before a round leads with pictures:
  - the exercise on the game's dark scene, with a dot for its place in today's plan;
  - the move in a few words, then reps, best score and rounds played;
  - **How to move** in three stills, and the last five rounds as bars with the best
    one starred;
  - once the sensor and the calibration are ready, two ticked chips;
  - the stop line just above Start.
  How it works and the helper's steps sit behind the info button.

- **The sensor firmware** is all under `firmware/`: the Wi-Fi `KIN1` board in
  `firmware/kin1-wifi` (it was at the repository root) and the `Physio_A` Bluetooth
  pair's sketches in `firmware/physio-a` (they were in `tests/`).

### Removed

- From the patient's screens:
  - the "Approved" chip and its end date, "Valid until" and "Plan valid until";
  - "Plan version", "Your physiotherapist approved this plan" and "From your approved
    plan";
  - the "Caregiver needed" and "Caregiver required" chips and the orange helper icon.

  The helper's steps stay, behind the info button.
- Legacy software: the Flutter prototype (`apps/medical_device_app`) with its design
  audit (`docs/refinement`), and the Python PC dashboard (`pc`) with its tests. They
  remain in the git history.

## [0.5.0.0] - 2026-12-06

### Changed

- **Kinetism for Android** uses more pictures and fewer words on Exercises and in the
  arm checks:
  - **Exercises** is a grid of picture tiles, one per exercise of the approved plan:
    a drawing of the movement, the reps, the best score by a star, and a helper icon
    when a caregiver is needed. A tick marks what is done today, the next exercise
    has the teal outline, and a tap plays it. Above the grid are the plan's
    "Approved" chip with its end date, today's count and an info button that opens
    the caregiver guide. A plan waiting for approval shows as locked tiles.
  - **Check my arm** is two tiles, Shoulder and Elbow, each with the last test's
    grade: ink once the physiotherapist confirmed it, pencil while it is an estimate.
  - **Arm checks** have an icon step bar: Sensors, Calibrate, Live MMT.
    - Set up shows where sensors A and B go, each ticked once it reports, and a
      Left/Right switch with the affected arm marked. The sensor and the arm's
      sizes take one line each.
    - Calibration shows both poses as cards: the one to hold is outlined, a captured
      one is ticked, then Capture.
  - **The live MMT** has a grade fan: a wedge round the shoulder (or the elbow) for
    each grade a peak earns, numbered, never in degrees.
    - The arm is the teal needle; the try's peak is a dashed pencil line, and the
      zone it reached is dashed pencil.
    - For the shoulder, a hand marks grades 4–5, which only the physiotherapist
      tests.
    - Record, Again and Stop sit under the fan. The grading reasons fold away behind
      the info button, the degrees under Angle details.
    - Each try shows as a grade badge with whether it was saved.

### Removed

- The front-view arm figure with its elevation arc; the grade fan replaces it.

## [0.4.0.0] - 2026-12-06

### Changed

- **Kinetism for Android** follows the desktop app's patient day:
  - **Today** opens with "Welcome", the **MMT score** of the newest shoulder test and
    how many grades it moved since the test before ("↑ +1 vs last test"), and the
    shoulder's MMT at each test. Below that is **Today's exercise flow**: the MMT
    test, then each exercise of the approved plan, each followed by **Massage the
    arm** with the caregiver, and a trophy that unlocks when every step is done. The
    next step is outlined in teal and opens with one tap.
  - The **MMT test** runs the shoulder test, then the elbow test, then the results,
    as the desktop's START YOUR DAY does. Without the forearm sensor the elbow test
    can be skipped.
  - The **live measurement** shows the MMT rather than the degree, as the desktop's
    "Step 5 · Live measurement" does: the grade a recorded attempt would get now,
    judged at the highest point of the attempt, in pencil until the
    physiotherapist confirms it. The angle, peak, load estimates and trace are
    folded away under **Angle details**.
- In the demo, the patient's newest shoulder test is from earlier today, so the
  day starts with the MMT test done.

### Removed

- Today's plan arc, the shoulder lift in degrees and the week's day bars; the plan
  arc stays on the round result.

### Known limits

- Massage ticks are kept on the phone only. The physiotherapist does not see them
  yet (TODOS.md).

## [0.3.0.0] - 2026-12-05

### Changed

- **Kinetism for Android** has its final Calm Instrument screens:
  - Bottom tabs: Today, Exercises, Progress and Me for patients; Patients, Inbox
    and Settings for physiotherapists.
  - **Today** shows the day's plan as an open arc ("2/4 exercises done"), the next
    exercise with one Start button, the apple warm-up, and the arm at a glance: the
    best shoulder lift this week and the confirmed strength grade.
  - **Progress** draws each measured movement as a line from where the patient
    started (Week · Month · All), and strength per muscle: grades the
    physiotherapist confirmed in ink, new estimates in pencil.
  - The physiotherapist's **Patients** screen opens with three counts and a search
    field, then groups patients into "Needs attention" and "On track", each with the
    latest shoulder and elbow grades and chips that say why.
  - In the games, three fields read from the stand: reps, a running score with
    stars (the average of what was tried so far: reps, apples or targets) and the
    shoulder angle, with End
    round under the pause button. The result card shows the score, stars, whether
    the round was saved for the physiotherapist, and today's plan arc with the
    finished exercise filling in.
- The demo no longer shows a warning banner on every screen. **Me** (Settings for a
  physiotherapist) still says the demo is running and has Exit demo, and demo PDF
  reports still say so on every page.
- A dropped grade is shown in the attention colour instead of red, and a patient
  whose only flag is grades to confirm counts as on track.
- The front-page README leads with the native Android app and its screenshots, and
  maps every part of the repository; the legacy Flutter prototype is a short note
  that links to its own README.

### Removed

- `Unzip and put with the readme.zip`, whose files are all in the repository, the
  unused `Kinetism prototype.png`, and 15 refinement screenshots no document uses.

## [0.2.0.0] - 2026-12-05

### Added

- **Kinetism for Android** (`apps/kinetism_android`), a native app (Kotlin,
  Jetpack Compose) for patients with their caregivers and for physiotherapists,
  on the shared Supabase backend:
  - Patients connect the `Physio_A` Bluetooth pair, a Wi-Fi `KIN1` board or the
    simulator, calibrate with the desktop's two-pose method (required before every
    game and every measurement), measure shoulder abduction and elbow flexion, and
    get a provisional MMT estimate graded at the peak of the attempt. Their
    physiotherapist confirms the final grade.
  - The exercises of the approved plan are played as 3D games (PNF D1/D2 fruit
    slicing and the reach games), full screen with the phone held upright, with
    voice encouragement, prescribed reps and the caregiver's instructions, after an
    optional draw-the-apple warm-up. Only rounds against a currently approved plan
    item are saved; warm-ups and simulator rounds are practice.
  - While playing, the screen stays quiet: reps with a tally, the shoulder angle
    on a dial and one instruction; points and stars wait for the result. The pause
    sheet's **It hurts, stop now** ends the round at once without saving and tells
    the patient to rest. The arm and the fruit stay in view at the largest text size.
  - The Calm Instrument look ([DESIGN.md](DESIGN.md)), modelled on Garmin Connect
    and Apple Fitness and calmed down for stroke survivors: **Black or White**,
    following the phone's setting by default (Settings, Appearance), with the games
    always on black. Each colour keeps one meaning and passes contrast and
    colour-blindness checks in both modes; grades the physiotherapist confirmed are
    drawn in ink, the app's estimates in dashed pencil, and red never marks a low
    grade. Bundled open-licence fonts (Barlow Semi Condensed, Atkinson Hyperlegible
    Next and Mono) keep numbers steady and words easy to read. Today shows a plan
    bar, and shoulder progress an angle fan. An optional edge line helps patients
    with one-sided neglect find where to start looking.
  - Physiotherapists see their patients with flags (plan to review, grades to
    confirm, inactivity, grade drops, not linked), confirm or override grades,
    approve plans with a validity period, register patients, create single-use
    invitation codes and send reminders.
  - Progress per muscle (body map, daily MMT grid, trends, streaks, draft
    recovery guidelines) and PDF progress reports to share.
  - Works offline first: recordings are saved on the phone and uploaded when
    there is a connection, never twice and never under another person's login.
  - Daily reminders on the phone, and push notifications for plan decisions and
    physiotherapist reminders when Firebase is configured.
  - A demo with synthetic patients and a simulated sensor, without an account,
    a server or hardware.
  - The clinical, calibration and game logic is ported from the desktop app with
    every Rust test, and was cross-checked against the desktop code on thousands
    of randomized scenarios.
- **Backend** (`supabase/`): a local development stack (`config.jsonc`,
  synthetic `seed.sql`), push tokens, a push trigger and the `push-notify` Edge
  Function (FCM), notifications on Realtime, and a physiotherapist overview view,
  with pgTAP tests. The two existing migrations now apply and pass their tests on
  a local stack, unchanged.
- GitHub Actions (`kinetism-android.yml`) checks formatting, runs the unit tests
  and lint, builds a debug APK on pull requests, and publishes an APK for
  `android-v*` tags.

### Changed

- The Flutter prototype (`apps/medical_device_app`) is now marked as legacy; the
  native Android app supersedes it.

## [0.1.0.0] - 2026-11-11

### Added

- **Kinetism Desktop for Windows** (`apps/kinetism_desktop`), a new app for
  rehab sessions with the Kinetism sensors:
  - Measure **shoulder abduction** live. A two-pose calibration works with any
    sensor mounting. The app warns about compensation, suggests an MMT grade
    (0-3) that the physiotherapist confirms or overrides (up to 5), and saves
    every attempt. Elbow flexion uses the phone app's force and MMT model.
  - Play the **Fruit PNF game**. Level 0 traces an apple in the air, Level 1
    slices fruit along the PNF D1 diagonal, and Level 2 along D2. It has bombs
    off the diagonal, combos, stars, a daily streak and voice encouragement.
    Scoring 80% unlocks the next level, and a physio override unlocks all
    levels. Stars, the saved score and unlocking always agree.
  - Follow **progress per muscle**: a body map coloured by the latest MMT
    grade, a daily MMT grid, MMT and game-score trends, and draft recovery
    guidelines for each grade.
  - Connect sensors from one menu: the Physio_A Bluetooth pair, a Wi-Fi KIN1
    sensor (UDP port 4210) or a built-in simulator. The status bar shows the
    streaming rate, battery and IMU accuracy, and says when the upper-arm or
    forearm sensor is missing.
  - Records, patients and game sessions sync with the phone app's Firestore
    project. Everything is saved on the PC first and queued until Firestore
    accepts it, so sessions work offline. Firestore is read at start-up,
    every 5 minutes and from the sync chip, staying well inside the free
    plan's daily read quota.
  - Patient data stays trustworthy:
    - Measurements and the game pause when upper-arm data stops, so a frozen
      angle or a sensor dropout is never saved as a result.
    - After a pause or a sensor gap of a quarter of a second or more, the game
      picks up from where the hand really is, so no fruit is sliced and no
      bomb is hit across the gap.
    - Opening another patient, or another Wi-Fi sensor taking over, always
      starts a new calibration.
    - Grades and posture notes are judged at the peak of the attempt.
    - A baseline on the healthy arm leaves the patient's affected side and
      arm sizes unchanged.
    - Simulator attempts and rounds are practice only: never saved or synced.
    - Offline (`KINETISM_OFFLINE`) and test-project data keep their own
      local files and never reach the shared project.
    - A newer correction is never lost behind an older queued save, a save
      only counts once Firestore confirms the document (a proxy or Wi-Fi
      sign-in page cannot swallow it), and an unreadable local cache is kept
      as a backup instead of being replaced.
- Download the app without installing Rust: every `v*` tag publishes
  `kinetism-desktop-<tag>-windows-x64.zip` on GitHub Releases. Pull requests
  that touch the app run its 116 unit tests, formatting and lint checks on
  Windows, with a pinned Rust toolchain and pinned actions.
- `firmware/physio-slave`: a buildable PlatformIO version of the Physio_A
  forearm (slave) sensor firmware. It starts streaming even when its IMU only
  answers on a retry, and resets an IMU that goes silent. It compiles but has
  not been tested on a board yet.
- `AGENTS.md` lists the Rust, Python and Flutter test suites and how to run
  them.

### Fixed

- The clinician phone app's Flutter test suite passes again: an outdated
  counter template test was replaced with smoke tests for the app shell.
