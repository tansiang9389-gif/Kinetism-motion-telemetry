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
  hero:
    fontFamily: Barlow Semi Condensed
    fontWeight: 700
    fontSize: 62sp
    lineHeight: 58sp
    fontFeature: tnum
  metric-hero:
    fontFamily: Barlow Semi Condensed
    fontWeight: 700
    fontSize: 64sp
    lineHeight: 1
    fontFeature: tnum
  tile:
    fontFamily: Barlow Semi Condensed
    fontWeight: 700
    fontSize: 52sp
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
  count:
    fontFamily: Barlow Semi Condensed
    fontWeight: 700
    fontSize: 20sp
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
  plan-arc:
    shape: open horseshoe, never a closed ring
    sweep: 290deg
    segmentGap: 9deg
    diameter: 160dp
    stroke: 16dp
    doneColor: "{colors.plan}"
    todoColor: "{colors.track}"
  flow-step:
    backgroundColor: "{colors.surface}"
    rounded: "{rounded.tile}"
    iconTile: 40dp, the state colour on its tint
    rail: 3dp, "{colors.plan}" between done steps, else "{colors.track}"
    mark: 22dp, done filled "{colors.plan}" with a tick, next a "{colors.primary}" ring, to do a "{colors.text-faint}" ring
    next: 2dp "{colors.primary}" outline
  score-tile:
    number: "{typography.tile}", ink when confirmed, pencil when estimated
    change: "{colors.text-muted}" line with an arrow icon
  up-next:
    picture: 64dp well
    arc: 84dp plan arc, 10dp stroke
    action: Continue, the one teal action
  exercise-row:
    list: one "{colors.surface}" tile, "{rounded.tile}", hairlines between rows
    picture: 52dp well in "{colors.surface-raised}", the body in the body colour, the arm and its movement in "{colors.range}"
    counts: "{typography.count}", the reps after the again mark, the best score after a "{colors.star}" star
    chip: Done "{colors.plan}", Next "{colors.primary}" with play, Steps neutral with info, Waiting "{colors.attention}" with the clock
    next: 2dp "{colors.primary}" outline, rounded 14dp
  exercise-screen:
    picture: 208dp on "{colors.scene}" in every appearance, a dot per exercise of today's plan under it
    stills: three numbered wells, the hand's way dashed in "{colors.text-faint}"
    lastRounds: up to five "{colors.plan}" bars, the best with a "{colors.star}" star
    stop: "{colors.danger}" banner just above Start
  step-bar:
    step: 44dp circle with its icon and word under it
    done: "{colors.plan}" with a tick
    current: "{colors.primary}" icon on its tint, 2dp edge
    todo: "{colors.surface-raised}", "{colors.text-faint}" icon
    track: 3dp, "{colors.plan}" between done steps, else "{colors.track}"
  grade-fan:
    zero: arm (or forearm) down
    zones: one wedge per grade, alternately "{colors.track}" and a lighter step, numbered at the rim in "{typography.count}", never in degrees
    reached: "{colors.pencil}" tint with a dashed "{colors.pencil}" edge
    needle: "{colors.range}", 9dp
    peak: dashed "{colors.pencil}" line
  range-chart:
    lineColor: "{colors.range}"
    lineWidth: 3dp
    dots: hollow, the newest filled
    referenceLine: dashed "{colors.text-faint}", labelled in a 64dp right gutter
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
  glance-tile:
    backgroundColor: "{colors.surface}"
    rounded: 20dp
    number: 40sp
  search:
    backgroundColor: "{colors.surface-raised}"
    rounded: "{rounded.full}"
    height: 48dp
  hud-field:
    label: 15sp caps, 0.08em, "{colors.text-muted}"
    value: "{typography.metric}"
  hud-pause:
    size: 72dp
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
- Patient Today, Exercises, Progress and Me (bottom tabs): Operate, low density, one primary action per screen.
- Calibration (before every game and every test): Operate, one step at a time, large pose picture.
- Exercise (game) screens: Experience, played with the phone upright (portrait) on a stand at arm's length, so values must be readable from about a metre away.
- Physiotherapist dashboard and patient detail: Operate, denser, Garmin-style glance tiles and rows.
- PDF reports: Read, light tokens on white paper.

**Reference sites:** Apple Human Interface Guidelines (Activity rings, Workouts); Apple Support "See your activity summary in Fitness on iPhone"; Garmin Connect app page (garmin.com/en-US/p/125677); Garmin Connect IQ UX guidelines; "UI/UX design requirements for young stroke survivors" (npj Digital Medicine, 2025); Stroke Association accessible information guidelines.

**Key characteristics:**
- True-black canvas with graphite tiles (or white tiles on a pale grey canvas); depth from surface steps, never shadows or glows.
- Big condensed numbers in the colour of what they measure.
- One teal action per patient screen, as a full-width pill.
- Things you can count: the day is a bar of segments over a rail of steps, a round's plan is an open horseshoe of segments (never a closed ring), reps and grades are segmented bars, and range is one teal line from where you started.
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
- `star` is used only for star glyphs: the running score in the game, the result, and an exercise tile's best score.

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
- **Atkinson Hyperlegible Mono** (Braille Institute), 500 and 700, for invitation and patient codes typed or read aloud. Its digits are tabular and its zero is slashed, so codes read aloud between physiotherapist and caregiver cannot mix up 0/O or 1/l.

Barlow and Atkinson Next have proportional digits by default. Every number that updates live sets `fontFeatureSettings = "tnum"` (the `KinType` styles do) or it jitters as digits change. Patient body text is 18sp, following the Stroke Association's 14–18 pt guidance. Titles are two steps larger. Layouts must survive 200% font scale. In the game, HUD text grows with the phone's font size up to 1.5×, with Android's non-linear font scaling (body text grows, big numbers barely do), so the HUD never covers the scene; a test checks the bands at 200%.

**Labels:** labels in caps exist only as data-field names in the game HUD ("REPS", "SCORE", "SHOULDER"), never as kickers above headings. A section's context line sits under its title in sentence case: "Edge line", then "For one-sided neglect".

**Readings:** a number and its unit are one reading on one baseline, as on a watch face: the unit or the "/4" half size and muted, the degree sign raised to the top of the digits ("96°").

## Layout

Phones only. Patient screens use a single centred column with 20dp side margins: hero, one primary action, then tiles. Key content stays in the centre column, never only at one screen edge, so people with one-sided visual loss or neglect can use it, and the layout works for left- and right-sided stroke survivors. Physiotherapist screens use 16dp margins, a glance row of counts, then grouped rows.

**Navigation:** a bottom tab bar, icon and word on every tab. Patients: **Today**, **Exercises**, **Progress**, **Me**. Physiotherapists: **Patients**, **Inbox** (with the unread count) and **Settings**. A tab's page opens with a 32sp title, its context line under it ("Saturday 5 December", "Right arm", "Good morning, Aina") and round actions on the right; screens opened from a tab have a top bar with Back and no tab bar. Changing tabs, also through a link or a notification, always opens that tab's page: screens opened from a tab close, and a tab's page keeps its scroll and choices.

**Today** is the patient's first screen, used with the caregiver, and follows the desktop app's patient day. "Welcome, Siti" over the date; the MMT score of the newest shoulder test (ink once confirmed, pencil while it is an estimate) with "↑ +1 vs last test" under it, beside the shoulder's MMT at each test; then "Today's exercise flow": "2 of 9 done" over a bar of segments, and the steps on a rail. 1. MMT test (the shoulder test, then the elbow test, then the results), then each exercise of the approved plan followed by "Massage the arm", and the day's trophy, locked until every step is done. The next step has the teal outline and opens with one tap; any step can be opened. A text link to the apple warm-up follows. Without an approved plan the flow is the MMT test, with a card that says why. The sensor, sync and settings live on **Me**; the plan's exercises and the single arm checks on **Exercises**; the trends on **Progress**.

**Exercises** is a dense list with pictures. Under the title and the arm ("Right arm"): the next exercise ("Up next") with its picture, reps and best score, today's plan arc ("1/4") and Continue, the one teal action; then "Today's plan", one row per exercise; then "Warm up & check" with the warm-up, Shoulder and Elbow as three small tiles (stacked rows at large text), each check with the last test's grade badge; earlier plans fold into one row. Without a plan to play, one card says why: waiting for approval (with the plan's rows locked), the physiotherapist's decision and note, an ended plan or none, with "Check my arm" or the plan suggestion to ask for. No approval chip, end date or caregiver marker: the helper's steps sit behind each exercise's info button.

**Patients** (physiotherapist): three glance tiles (need attention and plans to review in `attention`, grades to confirm in ink), a search pill, then two groups, "Needs attention" (most urgent first) and "On track". Each row has the initial, the name, the code and arm, the latest confirmed shoulder (S) and elbow (E) grades in ink, and chips that say why; an on-track patient shows on how many of the last seven days they were active.

Exercise screens are played upright (portrait), full screen with the system bars hidden. The HUD keeps a top band (reps, score, pause and End round) and a bottom band (the shoulder angle, simulator badge, instruction); the middle belongs to the 3D scene, framed so every level's targets fit between the bands on both sides. On large screens, where Android ignores the orientation request, the fields move to the corners.

## Elevation & Depth

No shadows, no glows. Depth is the step from canvas to surface to raised surface. Dialogs and sheets are surfaces, like tiles, so the wells, secondary buttons and pickers inside them are raised and stay visible. Hairlines separate rows inside a grouped list only. Grid and guide lines on a chart's raised well are `text-faint` at 35%: visible, but quieter than any data line. A tile that needs attention gets a 2dp `primary` outline instead of a shadow.

## Shapes

Tiles 24dp; glance tiles 20dp; inner wells, rows and inputs 14dp; buttons, chips, the search field and bar segments are full pills. Bars, arc and grade segments keep visible gaps so segments can be counted. Curves are for the plan arc, which stays open at the bottom, and for angles; trends are straight lines between dots.

## Components

- **Plan arc (round result):** an open horseshoe, 290° with the opening at the bottom, one segment per prescribed exercise with 9° gaps. Done segments use `plan`; the rest use `track`. In the middle the count in `hero` type ("2", with "/4" half size and muted) over "exercises done". Open, so it never reads as Apple's closed Activity rings. Screen readers hear "2 of 4 exercises done today". 132dp on the round result, where the segment the round completed fills in.
- **Today's exercise flow:** the count ("2 of 9 done") over a segment bar in `plan`, then one row per step on a rail: a 22dp mark (done: filled `plan` with a tick; next: a `primary` ring; to do: a `text-faint` ring), joined by a 3dp line that turns `plan` between two done steps. Each row is a tile with a 40dp icon tile in its state colour (the clipboard for the MMT test, play for an exercise, the hand for a massage), "3. Massage the arm" over its context line ("1st exercise of the day · 8 reps", "With your caregiver"), a chip (Done, Next, To do) and a chevron. The next row has the 2dp `primary` outline. The rail ends at the trophy tile, locked with "Finish all 9 steps to complete your day" until every step is done.
- **Exercise row (Exercises):** one row per plan exercise inside a grouped list, like the reference fitness apps: the picture in a 52dp raised well (the body in the body colour, the exercised arm and its movement, an arrow or a curved arrow for an angle, in `range`), the name over the reps after the again mark and the best score after a `star` star ("88%", a dash before the first round), and at the end a chip: Done (`plan`), Next (`primary`, with play) or Steps (for an exercise with no game, which unfolds the physiotherapist's steps under the row), else a chevron. The next row has the 2dp `primary` outline; a plan waiting for approval shows its rows with a lock on the picture, the movement in `text-faint` and the Waiting chip (`attention`, clock). At large text the chip moves under the counts. Screen readers hear one sentence per row ("PNF D2 Slice, 8 reps, best score 81%, next"), never a caregiver marker. The warm-up and the arm checks are small picture tiles, the checks with the last test's grade badge in the corner.
- **Exercise screen (before a round):** the exercise's picture on the `scene` colour, dark in every appearance like the game, with a dot per exercise of today's plan; the move in a few words ("Opposite hip, up and out"); three small tiles: reps, best score and rounds played; "How to move" as three numbered stills (start, end, the way back, the hand's way dashed); "Last rounds" as up to five `plan` bars with the best starred. The info button in the top bar unfolds how it works and the helper's steps. Then the sensor (a card with Connect until it is live) and the calibration step; once both are ready they shrink to two ticked chips, Sensor and Calibrated, with Change sensor and Calibrate again. The stop line ("Stop if it hurts, or if you feel dizzy or very tired. Tell your physio.", `danger`, stop icon) sits just above Start, so it is read last.
- **MMT score tile:** "MMT score" with the strength icon, the newest shoulder test in `tile` type ("3", with "/5" half size and muted): ink when confirmed, pencil with "Estimate · your physio checks it" while it is the app's estimate. Under it a muted change line with its arrow icon ("↑ +1 vs last test", "= Same as last test"), in whole grades against the test before, and the test's day.
- **Improvement chart:** the shoulder's MMT at each test (the confirmed grade that day, else the best estimate), up to six tests, on a 0–5 scale: a straight `strength` line, confirmed tests as filled dots and estimates as hollow `pencil` rings, captioned "open dots are estimates".
- **Live MMT (live measurement):** the grade a recorded attempt would get now, judged at the attempt's peak like the desktop's "Step 5 · Live measurement", so lowering the arm never lowers it: "Live MMT" with the dashed Estimate chip, the number in `hero` pencil type ("3", with "/5"), its title and meaning ("Fair", "Against gravity") and the dashed grade bar. Screen readers hear it each time the grade changes. An info button unfolds why: the grading rationale and, where the physiotherapist must decide, what they decide. Under it the grade fan, the test's cue in one line, Record (the one teal action), and Again and Stop side by side; Stop is `danger` on its tint with the stop icon. The angle, peak, typical range, load estimates and the 15 s trace fold away under "Angle details", closed by default. Each try then shows as a pencil grade badge with a tick once uploaded, an arrow while it waits on the phone and the attention mark if it was not saved.
- **Grade fan:** the live MMT as a picture: a wedge round the moving joint for each grade a peak there earns, from the arm hanging (0°) to straight up (180°), numbered at the rim and never in degrees. The shoulder is seen from the front, as in a mirror; the elbow from the side, with the upper arm hanging. The arm (or forearm) is the `range` needle at the live angle, the try's peak a dashed `pencil` line, and the zone it reached `pencil` with a dashed edge, because the grade is an estimate. For the shoulder the hand marks "4–5" above the fan: grades only the physiotherapist tests. The zones come from the grader itself, so the fan never disagrees with what Record saves. Like the HUD, its numerals grow with the font size only up to 1.5×, and a numeral too close to its neighbour slides along the rim.
- **Range chart:** a teal line with hollow dots, one per day measured, the newest filled; dashed `text-faint` reference lines for where the patient started and, for the shoulder, 90° (level with the shoulder), labelled in a right gutter, with a caption saying so. Week · Month · All above it, Month first because range is checked about weekly. Next to the number, "↑ 34° since you started".
- **Angle fan:** a goniometer half fan from the shoulder: 0° is the arm down, 90° level with the shoulder, 180° overhead. One line per day of measuring (earlier ones in `text-faint`, the newest bold in `range`), the first one dashed. It stays in the physiotherapist's movement range card.
- **Metric tile:** an icon and a name in the colour of what it measures, the value in Barlow (`tile`, 52sp) in that colour, a context line in `text-muted`. Tap opens detail.
- **Grade, ink and pencil:** a confirmed grade is ink: the number in `strength` and a five-segment grade bar filled in `strength`. An estimate is pencil: the number in `pencil` and the bar outlined in dashed `pencil`, worded "Provisional · your physio checks it". +/− modifiers appear in the label only, with a true minus sign (3−). In the physiotherapist's grade picker the chosen grade is solid ink and the others are raised boxes edged with the grade ramp. The ramp (`strength` from light to full, by grade) is a fill and edge colour only, never a text colour: low grades sit too close to the surface to carry a digit.
- **Section header:** the title first, its context line under it in sentence case and `text-muted`, an optional action at the end.
- **Step bar:** where the user is in a short flow, as icons with a word under each on a straight track: Sensors (the sensor), Calibrate (the pose) and Live MMT (the dial). Done steps are `plan` with a tick, the current one `primary` on its tint, the rest raised and faint. Screen readers hear "Step 2 of 3: Calibrate".
- **Arm check set-up (step 1):** the arm from the front with sensor A on the upper arm and B on the back of the forearm (dashed: it sits on the far side), each ticked in `plan` once it reports and in `attention` when it does not; a Left · Right switch with a dot on the affected arm; the sensor in one line (a dot in its state's colour, its name and rate, A and B with a tick, Connect or a chevron); the arm's sizes in one line with the ruler icon and Edit; Start.
- **Calibration step:** comes before every game (in its briefing, "Before you play") and every test (step 2 of the "Sensors · Calibrate · Live MMT" step bar), because the degrees only work after it.
  - Two poses, one at a time, each held still for about a second: the arm relaxed by the side, then raised straight forward (at least 25°, about 60° ideal). A side-view pose picture; the forward pose shows its 60° angle as a dashed arc. In a test both poses are small cards side by side, numbered: the one to hold is outlined in `primary`, a captured one gets a `plan` tick; at large text the name goes under its number. One line under them says the pose in words, then Capture.
  - Progress of the held pose is a straight `calibration-hold-bar`, with "Hold still…" in words; movement restarts it and says so.
  - Until both poses are captured no angle exists: no live degree, peak, trace, angle field or chart, and the game's Start and the test's measuring step stay disabled with the reason in words ("Calibrate first so your hand can drive the game").
  - Captured once, the calibration carries over to the next game or test until the sensor, the Wi-Fi board or the arm side changes; "Calibrate again" is always offered. A round never starts uncalibrated: Play again after a lost calibration returns to this step.
- **Chips:** 32dp pill with an icon and a word on an opaque tint: Done (`plan`), Needs attention (`attention`), Grades to confirm (ink), Stopped (`danger`), Estimate or Practice (`pencil`, dashed), Neutral (`text-muted` on raised).
- **Buttons:**
  - Primary: a teal pill, 64dp high, one per patient screen.
  - Secondary: a raised pill, 52dp.
  - Tertiary: a text button in the text colour with an icon ("Warm up first: draw the apple").
  - Round: a 44dp raised circle for header actions (the bell with its count, Add patient) and the initial avatar.
  - Disabled: a raised pill in `text-faint`, with the reason next to it, for example "Connect the sensor first" or "Start after calibrating".
- **Exercise HUD (upright):** three watch-style fields readable from arm's length on the stand, a name in caps over a big tabular number.
  - Top left: REPS, "3/8" (or rounds, or apples).
  - Top right: SCORE, "74%" with three stars: the mean of what was tried so far (reps, apples, or a reach game's targets, hit or missed), so it reads like the result from the first try and meets it at the end; a dash before the first. Beside it, one 72dp pause button with End round (or Skip apple) under it.
  - Bottom left: SHOULDER, the live angle in `range` teal and "best 78°".
  - Bottom right, with the simulator only: a "Simulator" badge and the Auto-play switch.
  - Bottom: one instruction pill across the width; with the simulator under the finger it adds "Drag on the scene to move the hand".
  - Each slice may burst with its +100 next to the fruit. While sensor data is missing, the HUD says so in words.
- **3D scene:** the arm, the fruit on the PNF diagonal (the fruit-slicing "ninja cutter" game), the reach targets and the apple outline stay fully 3D and black in every appearance, on the dark `scene` colour.
- **Pause sheet:** a bottom sheet within thumb reach: the reps so far, whether simulator rounds are saved, Resume (primary), End round (or Skip apple) and the camera View, Exit round, and "It hurts, stop now" (`danger` tint, warning icon). That one tap ends the round at once without saving, and the briefing then tells the patient to rest and to tell the physiotherapist if the pain stays. Planned: telling the physiotherapist automatically (TODOS.md).
- **Round result:** the exercise, the score (84sp) with its stars, "8 reps · 7 clean · shoulder up to 96°", a chip that says whether it was kept ("Saved for your physio", or why not in pencil), any newly unlocked level, then today's plan arc with this exercise's segment filling in and "One exercise left today". Play again (secondary) and Done (primary).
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
- Don't draw closed concentric rings; the plan arc stays open at the bottom.
- Don't use red for low grades, a dropped grade or missed days.
- Don't flash, pulse, auto-scroll, show confetti or warn about a lost streak; rest days are part of the plan.
- Don't put a label above a heading, a card inside a card, or a shadow or glow on the canvas.
- Don't show more than three live readings during an exercise.
- Don't turn the game white: exercise screens stay black.
- Don't put a demo banner on the screens: the demo looks like the real app. Me (or Settings) says it is the demo and has Exit demo; every page of a demo PDF says so.

## Motion

- **Approach:** minimal-functional.
- **Easing:** enter ease-out, exit ease-in, move ease-in-out.
- **Duration:** micro 100ms (press), short 200ms (state), medium 300ms (screen), long 600ms (plan arc fill).
- **The one authored moment:** when a round is kept, the result card's plan arc fills that exercise's segment in 600ms. No confetti, no flashing, no sound burst. Planned: one confirm haptic, and the final state at once with "Remove animations" on.

## Implementation

| Piece | Where |
| --- | --- |
| Palettes (`Palettes.Dark` for Black, `Palettes.Light` for White), `Kin` tokens, `KinType`, typography, `KinetismTheme(dark)` | `apps/kinetism_android/core/ui/src/main/java/com/kinetism/ui/theme/KinetismTheme.kt` |
| Tile and tile header, buttons, chips, banners, grade badge, step bars | `apps/kinetism_android/core/ui/src/main/java/com/kinetism/ui/components/Components.kt` |
| Readings (number, unit and raised degree on one baseline) | `apps/kinetism_android/core/ui/src/main/java/com/kinetism/ui/components/Reading.kt` |
| Tab bar, round buttons, avatar, Week · Month · All | `apps/kinetism_android/core/ui/src/main/java/com/kinetism/ui/components/Navigation.kt` |
| Icons (2dp strokes, round caps) | `apps/kinetism_android/core/ui/src/main/java/com/kinetism/ui/icons/KinIcons.kt` |
| Plan arc; grade bar and range chart | `apps/kinetism_android/core/ui/src/main/java/com/kinetism/ui/charts/` (`PlanArc.kt`, `TileCharts.kt`) |
| Line chart (estimates as hollow pencil dots) | `apps/kinetism_android/core/ui/src/main/java/com/kinetism/ui/charts/Charts.kt` |
| Today: the score, the chart and the exercise flow; the massage step | `apps/kinetism_android/app/src/main/java/com/kinetism/app/ui/patient/` (`PatientHomeScreen.kt`, `TodayFlow.kt`, `MassageScreen.kt`) |
| Exercises: Up next, exercise rows, Warm up & check tiles, the card when nothing can be played | `apps/kinetism_android/app/src/main/java/com/kinetism/app/ui/patient/` (`PlansScreen.kt`, `ExerciseTiles.kt`) |
| The exercise screen before a round: picture, facts, How to move, Last rounds, how it works, sensor and calibration | `apps/kinetism_android/app/src/main/java/com/kinetism/app/ui/games/` (`PlayScreen.kt`, `ExerciseBriefing.kt`) |
| Exercise pictures and their stills; calibration poses | `apps/kinetism_android/core/ui/src/main/java/com/kinetism/ui/body/` (`Pictograms.kt`, `Figures.kt`) |
| The MMT test, the live MMT and the set-up's sensor map | `apps/kinetism_android/app/src/main/java/com/kinetism/app/ui/session/` (`AssessScreen.kt`, `SensorViews.kt`) |
| Grade fan; its zones (from the grader) | `apps/kinetism_android/core/ui/src/main/java/com/kinetism/ui/charts/GradeFan.kt`; `gradeZones` in `core/domain/.../clinical/Grading.kt`, `liveGradeZones` in `app/.../ui/session/SessionLogic.kt` |
| Angle fan | `apps/kinetism_android/core/ui/src/main/java/com/kinetism/ui/charts/AngleFan.kt` |
| Tab shell and both roles' tabs | `apps/kinetism_android/app/src/main/java/com/kinetism/app/ui/KinetismRoot.kt` |
| Appearance and edge line choice | `apps/kinetism_android/app/src/main/java/com/kinetism/app/settings/AppearanceStore.kt`, the Settings screen |
| Always-black game, HUD, pause sheet and result | `apps/kinetism_android/app/src/main/java/com/kinetism/app/ui/games/` (`Scene3d.kt`, `GameScreen.kt`) |

Tests keep the rules: `PaletteTest` (contrast, chips, chart and guide lines, the ink ramp, colour-blind ΔE), `AppearanceTest` (the saved choice is applied before the first frame and switches live), `GameRenderTest` (the game and its HUD stay black in White, the HUD bands stay clear at 200% text, the three HUD fields, the result's plan arc, the pain stop), `GradePickerTest` (every grade digit reads on its box in both modes), `EdgeLineTest` (the line keeps its side, also right to left), `LiveMeasurementRenderTest` (the live MMT leads, graded at the peak; the grade fan names the arm's zone and the zone the try reached, for the shoulder and the elbow; the reasons and the degrees stay folded until asked for), `SessionLogicTest` (the fan's zones are what Record saves, at every angle), `AssessWalkthroughTest` (an arm check opens on its set-up and calibrates before anything is measured), `TodayFlowWalkthroughTest` (a ticked massage moves the day on; the MMT test opens on its set-up), `PatientLogicTest` (each row's state; a row never marks the caregiver; no end date on the patient's screens), `PlayBriefingWalkthroughTest` (the exercise screen shows no approval, end date or caregiver marker, opens how it works behind the info button, and calibrates before Start), and the demo walkthroughs, which go through the tabs and render every screen in both modes.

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
| 2026-12-05 | Tab bars and a restructured Today deferred | They change navigation for both roles and need their own change and tests (TODOS.md); since built, see below |
| 2026-12-05 | HUD at large text: the count in `metric` (48sp), text capped at 1.5× with non-linear scaling, the dial and the simulator in one row, no in-rep progress line | Keeps the scene clear at 200% font and the HUD at three live numbers |
| 2026-12-05 | The first proposal's screens are the final UI: tab bars for both roles, Today, Progress, the physiotherapist's Patients, the three-field HUD and the round result | The user chose them ("I want this screen. Use this as the final UI"). This supersedes v2's straight plan bar, "only angles curve", the angle fan on Today and in the HUD, and "no running score": the plan arc stays open, and the HUD score is the mean of what was tried so far so it never contradicts the result |
| 2026-12-05 | Kept from v2 inside the final screens: estimates in pencil (not v1's lavender dashes), the pause sheet with "It hurts, stop now", calibration first, the edge line, Black, White and Match phone | Only the physiotherapist writes in ink; the safety and accessibility rules were asked for separately |
| 2026-12-05 | The shoulder chart's lines are where the patient started and 90°, not a goal; Progress opens on Month; the HUD numbers are 48sp, not 64 | The app stores no physiotherapist goal; range is checked about weekly, so a week often holds one dot; 64sp does not fit the upright HUD bands at large text |
| 2026-12-05 | A patient with only grades to confirm is "On track"; a dropped grade is orange, not red | Grades to confirm have their own ink count, as in the proposal; red means stop, never a low grade |
| 2026-12-05 | No demo banner on the screens | The user asked to remove it. The demo still says so on Me (or Settings), where Exit demo is, and on every page of a demo PDF |
| 2026-12-06 | Today follows the desktop app's patient day: the MMT score with its change since the last test, the shoulder's MMT at each test, and Today's exercise flow (the MMT test, each plan exercise followed by a massage, the trophy) | The user's picture of the flow and "something similar to the windows app but in android form", in the existing type and colours. It replaces Today's plan arc, the shoulder lift in degrees and the day bars; the plan arc stays on the round result |
| 2026-12-06 | The live measurement leads with the MMT estimate, graded at the attempt's peak as on the desktop's Step 5; the degrees, load and trace fold away under "Angle details" | "Measure and display the MMT rather than the degree". The live grade is what Record saves, so the two never disagree; it stays pencil until the physiotherapist confirms |
| 2026-12-06 | The MMT test runs the shoulder test, then the elbow test, then the results, as the desktop's START YOUR DAY; without the forearm sensor the elbow test can be skipped | One flow from Today; the Wi-Fi sensor measures the upper arm only |
| 2026-12-06 | The score is the shoulder's newest test, and its change is in whole grades against the test before, confirmed or estimated | "Use MMT the points to improve"; estimates stay pencil, and the chart's hollow dots mark them |
| 2026-12-06 | Massage ticks are kept on the phone only | There is no backend table for them yet (TODOS.md); nothing clinical is recorded |
| 2026-12-06 | Exercises and the arm checks in pictures with fewer words: picture tiles, the arm checks as tiles with their last grade, the caregiver guide behind an info button, an icon step bar, a sensor map, pose cards and a grade fan with Record, Again and Stop | The user asked for "less word, more UI" and chose the proposal ("build"). Words stay where safety or the record needs them: warnings, the stop, the physiotherapist's notes, the save state |
| 2026-12-06 | The grade fan's zones are neutral steps and the zone reached is pencil, not the ink ramp of the proposal | Ink means confirmed by the physiotherapist; the zone a try reached is the app's estimate |
| 2026-12-06 | The fan's zones come from the grader: sampled every 0.5°, each change pinned to its exact angle by bisection, so the elbow's can step back down near full flexion | The fan never disagrees with what Record saves, at any angle; the elbow's force model peaks before full flexion |
| 2026-12-06 | In the strap guide and the set-up's sensor map, sensor B is teal (dashed) until it is known to be silent | Orange means somebody needs to act; it now marks only a sensor that does not report |
| 2026-12-06 | Exercises is a dense list: Up next with today's plan arc and Continue, a row per exercise with a Done, Next or Steps chip, Warm up & check as three small tiles, earlier plans in one row | The user asked for a "congested" list with more visual cues like the two fitness apps they showed, in the same colours and fonts, and approved the proposal ("Looks good"). It replaces the two-column picture tiles and the Today bar |
| 2026-12-06 | No "Approved" chip, end date, "Valid until", approved-plan sentence or caregiver marker (chip or helper icon) on the patient's screens; the helper's steps stay, behind the info button | The user asked to remove them. The steps carry safety instructions, so they stay one tap away; the physiotherapist's screens and the PDF reports keep the dates |
| 2026-12-06 | The exercise screen leads with the picture on the `scene` colour, the move in a few words, three stills of the move and the last rounds; a ready sensor and calibration shrink to two ticked chips; the stop line sits just above Start, in `danger` | More pictures, fewer words. The stop is the last thing read before starting; calibration still comes first, and Start waits for it |
| 2026-12-06 | Animating the exercise pictures is planned (TODOS.md) | The user asked to "animate the animation", then to keep it for later |
