# AGENTS.md

Guidance for coding agents working in this repository.

## Testing

Run all four suites before shipping. Every suite must pass.

| Suite | Directory | Command |
| --- | --- | --- |
| Kinetism Desktop (Rust; unit tests live in `src/`) | `apps/kinetism_desktop` | `cargo test` |
| Kinetism Android (Kotlin; JVM + Robolectric unit tests) | `apps/kinetism_android` | `./gradlew :core:domain:test testDebugUnitTest lintDebug` |
| PC dashboard and telemetry protocol (Python) | repository root | `python -m pytest -q` |
| Clinician phone app (Flutter, legacy) | `apps/medical_device_app` | `flutter test` |

The desktop app must also stay clean under `cargo fmt --check` and
`cargo clippy --all-targets -- -D warnings`. GitHub Actions
(`.github/workflows/kinetism-desktop.yml`) runs those checks and `cargo test`
on Windows for every pull request that touches the app. The Android app must stay
clean under `./gradlew spotlessCheck`; `.github/workflows/kinetism-android.yml`
runs it with the unit tests, lint and a debug APK build.

Supabase changes: run `npx supabase@latest test db` against the local stack
(`supabase/README.md`); never push migrations to a remote project from a script.

Expectations:

- New logic gets a test next to it: a Rust `#[cfg(test)] mod tests` block,
  `src/test/...` for Kotlin, `tests/test_*.py` for Python, or `test/*_test.dart` for Flutter.
- Logic shared by the desktop and Android apps (`apps/kinetism_android/core/domain`
  ports the Rust modules) changes in both, with its test ported.
- Every bug fix gets a regression test.
- Never commit code that makes an existing suite fail.

## Design

Android screens follow [DESIGN.md](DESIGN.md) (Calm Instrument). Read it before
changing any UI: colours have fixed meanings, every screen must work in Black and
White (`Kin` tokens and `Kin.palette`; hard-coded colours only inside the 3D game),
the games stay black, and there are no labels above headings. `PaletteTest` checks the
colours, and the demo walkthroughs render every screen in both modes into
`app/build/screenshots`.
