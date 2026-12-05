---
# gstack: design-md-format=spec
name: Kinetism
description: "Calm Instrument: a sports watch for your arm. Black canvas, instrument-grade numbers and colour that always means the same thing, turned down to a calm, non-flashing pace for stroke survivors. The app writes in pencil; only the physiotherapist writes in ink. Calibration comes first: no degrees without it."
colors:
  canvas: "#000000"
  surface: "#121716"
  surface-raised: "#1B2221"
  track: "#283130"
  hairline: "#2C3534"
  text: "#F3F6F5"
  text-muted: "#A7B3B0"
  text-faint: "#7F8B88"
  primary: "#57DBC4"
  on-primary: "#002B24"
  range: "#57DBC4"
  plan: "#BDF284"
  strength: "#B69CFF"
  attention: "#F78A10"
  danger: "#E35F6B"
  star: "#FFD166"
  pencil: "#8A9592"
  scene: "#0F181F"
  canvas-light: "#F3F5F4"
  surface-light: "#FFFFFF"
  surface-raised-light: "#EEF2F1"
  track-light: "#DCE3E1"
  hairline-light: "#DCE2E0"
  text-light: "#0F1514"
  text-muted-light: "#4D5A57"
  text-faint-light: "#5E6A67"
  primary-light: "#00796B"
  on-primary-light: "#FFFFFF"
  range-light: "#00796B"
  plan-light: "#26541C"
  strength-light: "#6A4FD1"
  attention-light: "#9F5C0C"
  danger-light: "#BA293B"
  star-light: "#B07A00"
  pencil-light: "#3B4643"
typography:
  metric-hero:
    fontFamily: Barlow Semi Condensed
    fontWeight: 700
    fontSize: 64sp
    lineHeight: 1
    fontFeature: tnum
  metric:
    fontFamily: Barlow Semi Condensed
    fontWeight: 700
    fontSize: 48sp
    lineHeight: 1
    fontFeature: tnum
  metric-small:
    fontFamily: Barlow Semi Condensed
    fontWeight: 700
    fontSize: 26sp
    fontFeature: tnum
  unit:
    fontFamily: Barlow Semi Condensed
    fontWeight: 600
    fontSize: 0.5em
  label:
    fontFamily: Barlow Semi Condensed
    fontWeight: 600
    fontSize: 14sp
    letterSpacing: 0.06em
    textTransform: uppercase
  title-large:
    fontFamily: Atkinson Hyperlegible Next
    fontWeight: 700
    fontSize: 32sp
    lineHeight: 38sp
  title:
    fontFamily: Atkinson Hyperlegible Next
    fontWeight: 700
    fontSize: 20sp
    lineHeight: 26sp
  body:
    fontFamily: Atkinson Hyperlegible Next
    fontWeight: 400
    fontSize: 18sp
    lineHeight: 26sp
  body-dense:
    fontFamily: Atkinson Hyperlegible Next
    fontWeight: 400
    fontSize: 16sp
    lineHeight: 24sp
  button:
    fontFamily: Atkinson Hyperlegible Next
    fontWeight: 700
    fontSize: 18sp
  mono:
    fontFamily: Atkinson Hyperlegible Mono
    fontWeight: 500
    fontSize: 16sp
    fontFeature: zero
  angle-live:
    fontFamily: Atkinson Hyperlegible Mono
    fontWeight: 700
    fontSize: 44sp
    lineHeight: 1
rounded:
  inner: 14dp
  tile: 24dp
  full: 9999dp
spacing:
  xs: 4dp
  sm: 8dp
  md: 12dp
  lg: 16dp
  xl: 20dp
  2xl: 24dp
  3xl: 32dp
  4xl: 48dp
components:
  button-primary:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.on-primary}"
    rounded: "{rounded.full}"
    height: 64dp
  button-primary-dense:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.on-primary}"
    rounded: "{rounded.full}"
    height: 52dp
  button-secondary:
    backgroundColor: "{colors.surface-raised}"
    textColor: "{colors.text}"
    rounded: "{rounded.full}"
    height: 52dp
  tile:
    backgroundColor: "{colors.surface}"
    rounded: "{rounded.tile}"
    padding: 16dp
  row:
    backgroundColor: "{colors.surface}"
    dividerColor: "{colors.hairline}"
    minHeight: 64dp
  input:
    backgroundColor: "{colors.surface-raised}"
    textColor: "{colors.text}"
    rounded: "{rounded.full}"
    height: 48dp
  chip:
    height: 32dp
    rounded: "{rounded.full}"
    tintDark: 12%
    tintLight: 10%
  plan-bar:
    segmentGap: 6dp
    height: 12dp
    doneColor: "{colors.plan}"
    todoColor: "{colors.track}"
  angle-fan:
    zero: arm down
    sessionLine: "{colors.text-faint}"
    newestLine: "{colors.range}"
    targetWedge: "{colors.range}"
  grade-bar:
    segments: 5
    confirmed: "{colors.strength}"
    provisional: dashed outline in "{colors.pencil}"
  calibration-hold-bar:
    height: 10dp
    fillColor: "{colors.primary}"
    trackColor: "{colors.surface-raised}"
  hud-pause:
    size: 76dp
    backgroundColor: "{colors.surface-raised}"
    iconColor: "{colors.text}"
  tab-bar:
    activeColor: "{colors.primary}"
    inactiveColor: "{colors.text-muted}"
    indicatorTint: 12%
---

# Kinetism

## Overview

**Creative North Star:** Calm Instrument. Kinetism should feel like a sports watch for your arm: a black canvas, numbers you can read from across the room, and colour that always means the same thing. It borrows its structure from Garmin Connect and Apple Fitness and turns their energy down, because the people using it are stroke survivors on hard days, not athletes chasing a personal best.

**Product context:** Kinetism is a home arm-rehabilitation kit: IMU sensors, a native Android app (Kotlin, Jetpack Compose) and a shared Supabase backend. One app serves two roles. Patients, usually with a caregiver beside them, measure the arm and play the physiotherapist-approved exercises as 3D games. Physiotherapists confirm grades, approve plans and watch who needs help.

**Appearance:** three choices in Settings, kept on the phone: **Match phone** (the default, following the phone's dark or light setting), **Black** (light text on black) and **White** (dark text on white). Every colour keeps its meaning in both. Exercise games stay black in all three.

**Mode per surface:**
- Patient Today, Plans, Progress: Operate, low density, one primary action per screen.
- Calibration (before every game and every test): Operate, one step at a time, large pose picture.
- Exercise (game) screens: Experience, played with the phone upright (portrait) on a stand at arm's length, so values must be readable from about a metre away.
- Physiotherapist dashboard and patient detail: Operate, denser, Garmin-style glance tiles and rows.
- PDF reports: Read, light tokens on white paper.

**Reference sites:** Apple Human Interface Guidelines (Activity rings, Workouts); Apple Support "See your activity summary in Fitness on iPhone"; Garmin Connect app page (garmin.com/en-US/p/125677); Garmin Connect IQ UX guidelines; "UI/UX design requirements for young stroke survivors" (npj Digital Medicine, 2025); Stroke Association accessible information guidelines.

**Key characteristics:**
- True-black canvas with graphite tiles (or white tiles on a pale grey canvas); depth from surface steps, never shadows or glows.
- Big condensed numbers in the colour of what they measure.
- One teal action per patient screen, as a full-width pill.
- Curves only mean angles: plans and reps are straight segmented bars you can count; range of motion is a goniometer fan.
- Pencil and ink: the app's estimates are pencil (grey, dashed, the word "Estimate"); only the physiotherapist's confirmed grades are ink.
- Calibration comes first: every game and every test starts with the two-pose calibration, and no degree exists before it.
- Calm: softened hues, nothing flashes, one celebration a day.

## Colors

**Strategy:** Full palette with fixed meanings. Neutrals carry the layout; every other colour is a meaning and keeps it on every screen:
- `primary` teal is the one action colour (buttons, links, selected items, focus) and also the range-of-motion data colour, because Kinetism's brand is motion. Apple Fitness and Garmin Connect both reuse their tint for one data series in the same way.
- `plan` means done: exercises done today, reps done, streak days, saved rounds.
- `strength` is ink: confirmed MMT grades only.
- `pencil` marks what the app only estimates: provisional grades and practice rounds, always dashed or worded "Estimate" or "Practice".
- `attention` means somebody needs to act: plan to review, caregiver needed, sensor problem, simulator.
- `danger` means stop: pain, stop, errors. It is never used for a low grade or a missed day.
- `star` is used only for star glyphs on results.

**Black, White or Match phone:** Black is the signature look. Patients exercise at home, often in the evening, with the phone on a stand; black makes the coloured metrics and the 3D scene readable at a distance and matches both references. White serves people who read better with dark text on a light screen, and its tokens are the ones used for the PDF reports. Match phone, the default, follows the phone's dark or light setting, as Garmin Connect does. The choice is saved on the phone and read before the first frame, so the other mode never flashes in. Exercise (game) screens stay black in every mode: the 3D scene is drawn for black and must read at about a metre.

**Verified, and enforced by `PaletteTest`:**
- **Contrast:** every text token is at least 4.5:1 on canvas, surface and raised surfaces in both modes. Button labels on teal are 9.0:1 (Black) and 5.3:1 (White). Chart lines and series are at least 3:1 on their tile.
- **Status chips:** coloured text on an opaque tint of the same colour, over the surface, also passes 4.5:1.
- **Colour blindness:** the data and status colours, including `pencil`, stay distinct in simulated deuteranopia, protanopia and tritanopia (Machado 2009). Every status pair stays at ΔE 12 or more in both modes; `pencil` was re-chosen (`#8A9592` Black, `#3B4643` White) after an independent review found teal and a lighter pencil grey too close for protanopes.
- **Grades:** grade colours are a ramp of ink, never red to green.

Status never relies on colour alone: every chip and banner carries an icon and a word.

## Typography

Two families, two jobs, plus one mono, all under the SIL Open Font License and bundled as static files because the app works offline. Sources, licences and SHA-256 checksums are in [FONTS.md](apps/kinetism_android/core/ui/FONTS.md).
- **Barlow Semi Condensed** (Jeremy Tribby), 600 and 700, for numbers and data labels. It is drawn from California highway signs, plates and buses, so values read at a distance, and its condensed width fits big numbers in half-width tiles.
- **Atkinson Hyperlegible Next** (Braille Institute), 400 and 700, for every word. It was "developed specifically to increase legibility for readers with low vision", which fits stroke survivors with visual problems.
- **Atkinson Hyperlegible Mono** (Braille Institute), 500 and 700, for invitation and patient codes, initials and the live angle in the exercise HUD. Its digits are tabular and its zero is slashed, so codes read aloud between physiotherapist and caregiver cannot mix up 0/O or 1/l.

Barlow and Atkinson Next have proportional digits by default. Every number that updates live sets `fontFeatureSettings = "tnum"` (the `KinType` styles do) or it jitters as digits change. Patient body text is 18sp, following the Stroke Association's 14–18 pt guidance. Titles are two steps larger. Layouts must survive 200% font scale. In the game, HUD text grows with the phone's font size up to 1.5×, with Android's non-linear font scaling (body text grows, big numbers barely do), so the HUD never covers the scene; a test checks the bands at 200%.

**Labels:** labels in caps exist only as data-field names inside tiles and the game HUD ("PATIENTS 3", "SHOULDER 53°"), never as kickers above headings. A section's context line sits under its title in sentence case: "Edge line", then "For one-sided neglect".

## Layout

Phones only. Patient screens use a single centred column with 20dp side margins: hero, one primary action, then tiles. Key content stays in the centre column, never only at one screen edge, so people with one-sided visual loss or neglect can use it, and the layout works for left- and right-sided stroke survivors. Physiotherapist screens use 16dp margins, a glance grid of counts, then grouped rows.

**Planned, not built yet:** a bottom tab bar (Today, Exercises, Progress and Me for patients; Patients, Inbox and Settings for physiotherapists) with a restructured Today. Until then the home screens keep their cards and top-bar actions (see [TODOS.md](TODOS.md)).

Exercise screens are played upright (portrait), full screen with the system bars hidden. The HUD keeps a top band (the exercise, reps, pause) and a bottom band (angle dial, simulator badge, instruction); the middle belongs to the 3D scene, framed so every level's targets fit between the bands on both sides. On large screens, where Android ignores the orientation request, the HUD moves to the sides.

## Elevation & Depth

No shadows, no glows. Depth is the step from canvas to surface to raised surface. Dialogs and sheets are surfaces, like tiles, so the wells, secondary buttons and pickers inside them are raised and stay visible. Hairlines separate rows inside a grouped list only. Grid and guide lines on a chart's raised well are `text-faint` at 35%: visible, but quieter than any data line. A tile that needs attention gets a 2dp `primary` outline instead of a shadow.

## Shapes

Tiles 24dp; inner wells, rows and inputs 14dp; buttons, chips, and bar segments are full pills. Bars and grade segments keep visible gaps so segments can be counted. Only angles curve.

## Components

- **Plan bar (Today hero):** a straight bar with one segment per prescribed exercise and 6dp gaps. Done segments use `plan`; the rest use `track`. Above it, "1 of 4 exercises done today" with the count in metric type. A bar, not an arc: curves are kept for angles, and nothing may look like Apple's Activity rings.
- **Angle fan:** a goniometer half fan from the shoulder: 0° is the arm down, 90° level with the shoulder, 180° overhead. One line per day of measuring (earlier ones in `text-faint`, the newest bold in `range`), the first one dashed, and a target as a translucent `range` wedge. "Higher line, higher arm" needs no reading. It is the hero of shoulder progress, the Shoulder tile on Today, and the game's angle dial.
- **Metric tile:** a caps label, the value in Barlow in the colour of its meaning, a context line in `text-muted`. Tap opens detail.
- **Grade, ink and pencil:** a confirmed grade is a solid `strength` (ink) badge with the grade. An estimate is a dashed `pencil` badge or chip, "Estimate 3", with "your physio checks it". +/− modifiers appear in the label only. In the physiotherapist's grade picker the chosen grade is solid ink and the others are raised boxes edged with the grade ramp. The ramp (`strength` from light to full, by grade) is a fill and edge colour only, never a text colour: low grades sit too close to the surface to carry a digit. Planned: the five-segment grade bar with the physiotherapist's initials and the date in mono.
- **Section header:** the title first, its context line under it in sentence case and `text-muted`, an optional action at the end.
- **Calibration step:** comes before every game (in its briefing, "Before you play") and every test (step 2 of a "Set up · Calibrate · Measure" step bar), because the degrees only work after it.
  - Two poses, one at a time, each held still for about a second: the arm relaxed by the side, then raised straight forward (at least 25°, about 60° ideal). A large side-view pose picture; the forward pose shows its 60° angle as an arc.
  - Progress of the held pose is a straight `calibration-hold-bar`, with "Hold still…" in words; movement restarts it and says so.
  - Until both poses are captured no angle exists: no live degree, peak, trace, angle dial or fan, and the game's Start and the test's measuring step stay disabled with the reason in words ("Calibrate first so your hand can drive the game").
  - Captured once, the calibration carries over to the next game or test until the sensor, the Wi-Fi board or the arm side changes; "Calibrate again" is always offered. A round never starts uncalibrated: Play again after a lost calibration returns to this step.
- **Range chart:** a teal line with dashed reference lines for the start value and the physiotherapist's goal.
- **Chips:** 32dp pill with an icon and a word on an opaque tint: Done (`plan`), Needs attention (`attention`), Stopped (`danger`), Estimate or Practice (`pencil`, dashed), Neutral (`text-muted` on raised).
- **Buttons:**
  - Primary: a teal pill, 64dp high, one per patient screen.
  - Secondary: a raised pill, 52dp.
  - Tertiary: a text button.
  - Disabled: a raised pill in `text-faint`, with the reason next to it, for example "Connect the sensor first" or "Start after calibrating".
- **Exercise HUD (upright):** quiet while moving, as Apple's workout guidance asks, with at most three live numbers.
  - Top left: the exercise, then the reps done in `metric` type with "/8 reps" (or rounds, or apples) and the tally bar, one segment per rep.
  - Top right: one 76dp pause button. Pause, skip, the camera view and exit live in the pause sheet, not on the scene.
  - Bottom left: the angle dial (live line, best tick) with "SHOULDER", the live angle in `angle-live` mono and "best 78°".
  - Bottom right, with the simulator only: a "Simulator" badge and the Auto-play switch.
  - Bottom: one instruction pill across the width; with the simulator under the finger it adds "Drag on the scene to move the hand".
  - No running score or stars while playing; each slice may still burst with its +100 next to the fruit. While sensor data is missing, the HUD says so in words.
- **3D scene:** the arm, the fruit on the PNF diagonal (the fruit-slicing "ninja cutter" game), the reach targets and the apple outline stay fully 3D and black in every appearance, on the dark `scene` colour.
- **Pause sheet:** a bottom sheet within thumb reach: the reps so far, whether simulator rounds are saved, Resume (primary), End round (or Skip apple) and the camera View, Exit round, and "It hurts, stop now" (`danger` tint, warning icon). That one tap ends the round at once without saving, and the briefing then tells the patient to rest and to tell the physiotherapist if the pain stays. Planned: telling the physiotherapist automatically (TODOS.md).
- **Round result:** the score, stars, reps, accuracy and range, the best before, the streak and whether the round was saved; Play again and Done. Planned: a "Saved for your physio" chip and the plan bar filling its next segment.
- **Edge line (neglect anchor, opt-in):** Settings, Edge line: Off, Left edge or Right edge. A 6dp `primary` line along that edge of every patient screen, as a scanning cue for one-sided neglect, chosen with the physiotherapist. It is a setting on the phone; planned: the physiotherapist sets it and it syncs (TODOS.md).

## Do's and Don'ts

- Do keep one teal action per patient screen.
- Do calibrate before every game and every test, and show no degree, peak or angle chart until calibration is done.
- Do give every status colour, an icon and a word.
- Do use tabular figures for every live number.
- Do keep patient text at 18sp or larger and test at 200% font scale.
- Do keep key content in the centre column.
- Do mark every estimate in pencil and every confirmed grade in ink.
- Do check new screens in Black and in White.
- Do use the physical left and right for the edge line, also in right-to-left languages.
- Don't draw closed concentric rings, and don't curve anything that is not an angle.
- Don't use red for low grades or missed days.
- Don't flash, pulse, auto-scroll, show confetti or warn about a lost streak; rest days are part of the plan.
- Don't put a label above a heading, a card inside a card, or a shadow or glow on the canvas.
- Don't show more than three live numbers during an exercise, or a running score before the round is done.
- Don't turn the game white: exercise screens stay black.

## Motion

- **Approach:** minimal-functional.
- **Easing:** enter ease-out, exit ease-in, move ease-in-out.
- **Duration:** micro 100ms (press), short 200ms (state), medium 300ms (screen), long 600ms (plan bar fill).
- **The one authored moment (planned):** when a round is saved, the next plan segment fills in 600ms and the count steps up, with one confirm haptic. No confetti, no flashing, no sound burst. With "Remove animations" on, the final state appears at once.

## Implementation

| Piece | Where |
| --- | --- |
| Palettes (`Palettes.Dark` for Black, `Palettes.Light` for White), `Kin` tokens, `KinType`, typography, `KinetismTheme(dark)` | `apps/kinetism_android/core/ui/src/main/java/com/kinetism/ui/theme/KinetismTheme.kt` |
| Tile, buttons, chips, banners, grade badge, plan, tally and step bars | `apps/kinetism_android/core/ui/src/main/java/com/kinetism/ui/components/Components.kt` |
| Angle fan and dial | `apps/kinetism_android/core/ui/src/main/java/com/kinetism/ui/charts/AngleFan.kt` |
| Appearance and edge line choice | `apps/kinetism_android/app/src/main/java/com/kinetism/app/settings/AppearanceStore.kt`, the Settings screen |
| Always-black game, HUD and pause sheet | `apps/kinetism_android/app/src/main/java/com/kinetism/app/ui/games/` (`Scene3d.kt`, `GameScreen.kt`) |

Tests keep the rules: `PaletteTest` (contrast, chips, chart and guide lines, the ink ramp, colour-blind ΔE), `AppearanceTest` (the saved choice is applied before the first frame and switches live), `GameRenderTest` (the game and its HUD stay black in White, the HUD bands stay clear at 200% text, the pain stop), `GradePickerTest` (every grade digit reads on its box in both modes), `EdgeLineTest` (the line keeps its side, also right to left), and the demo walkthroughs, which render every screen in both modes.

## Decisions Log
| Date | Decision | Rationale |
|------|----------|-----------|
| 2026-12-05 | "Calm Instrument" system proposed | Created by /design-consultation from the user's references (Garmin Connect, Apple Fitness), the stroke-survivor UI literature and contrast and colour-blindness checks |
| 2026-12-05 | v2 after an independent second opinion ("Arc & Ink"): adopted pencil vs ink, curves only for angles (plan bar and angle fan), the quieter HUD with a pause sheet, Atkinson Hyperlegible Mono, an opt-in neglect anchor line | Each makes provisional vs confirmed, progress or safety clearer without new colours; pencil re-chosen for ΔE ≥ 12 |
| 2026-12-05 | Not adopted from the second opinion: warm dusk canvas, Big Shoulders numerals, ink blue and its light palette, a stop strip on every screen, tap anywhere to pause | The Garmin/Apple black was asked for; Big Shoulders digits are 41% narrower with no tabular figures; the blue palette collides for colour-blind users; tap-to-pause clashes with dragging the virtual hand |
| 2026-12-05 | Games are played upright (portrait); the fruit-slicing PNF game stays fully 3D | The user asked for a vertical game and to keep the 3D ninja-cutter game; every level's targets are checked to fit between the HUD bands |
| 2026-12-05 | Calibration stays first before every game and every test; no degrees before it | The user's requirement: the degrees only work after calibration. Start and the measuring step stay locked until both poses are captured, Play again after a lost calibration returns to it, and tests check that no angle exists before or between the poses |
| 2026-12-05 | v2 shipped in the Android app with Black, White and Match phone | The user asked to ship V2 with a black and white mode, read as dark and light themes (not greyscale). Reviewed by /plan-ceo-review in hold-scope mode |
| 2026-12-05 | Match phone is the default | It follows the phone like Garmin Connect, so nobody gets a surprise; Black and White are one tap away in Settings |
| 2026-12-05 | Games stay black in White | The 3D scene is drawn for black and must read at about a metre |
| 2026-12-05 | Context lines under titles, in sentence case | No kicker labels above headings |
| 2026-12-05 | The appearance choice is kept in SharedPreferences | It is read before the first frame, so the other mode never flashes in |
| 2026-12-05 | The edge line ships as a phone setting; "It hurts, stop now" ships as a local stop | Letting the physiotherapist set the line, and telling the physiotherapist about a stop, need backend work (TODOS.md) |
| 2026-12-05 | Tab bars and a restructured Today deferred | They change navigation for both roles and need their own change and tests (TODOS.md) |
| 2026-12-05 | HUD at large text: the count in `metric` (48sp), text capped at 1.5× with non-linear scaling, the dial and the simulator in one row, no in-rep progress line | Keeps the scene clear at 200% font and the HUD at three live numbers |
