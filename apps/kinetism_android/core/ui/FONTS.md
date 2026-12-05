# Fonts

The app bundles its fonts so text looks the same offline and on every phone. All
three families are under the [SIL Open Font License 1.1](https://openfontlicense.org);
their licence texts ship in the APK under `src/main/assets/licenses/`.

| Family | Used for | Files (`src/main/res/font/`) |
| --- | --- | --- |
| [Barlow Semi Condensed](https://github.com/jpt/barlow) (Jeremy Tribby) | Numbers and data labels (`KinType.metric*`, `label`) | `barlow_semi_condensed_semibold.ttf` (600), `barlow_semi_condensed_bold.ttf` (700) |
| [Atkinson Hyperlegible Next](https://github.com/googlefonts/atkinson-hyperlegible-next) (Braille Institute) | Every word: titles, body, buttons | `atkinson_next_regular.ttf` (400), `atkinson_next_bold.ttf` (700) |
| [Atkinson Hyperlegible Mono](https://github.com/googlefonts/atkinson-hyperlegible-next-mono) (Braille Institute) | Invitation and patient codes, initials and the live angle in the game (`KinType.mono`, `angleLive`) | `atkinson_mono_medium.ttf` (500), `atkinson_mono_bold.ttf` (700) |

Static instances, not variable fonts: Android picks weights reliably from static files,
and only the weights above are used. Barlow Semi Condensed comes from
[google/fonts](https://github.com/google/fonts/tree/main/ofl/barlowsemicondensed); the
two Atkinson families are the static instances served by Google Fonts.

Barlow and Atkinson Next have proportional digits: every number that changes while
you watch sets `fontFeatureSettings = "tnum"` (the `KinType` styles do), or it would
jitter.

## Checksums (SHA-256)

| File | KB | SHA-256 |
| --- | ---: | --- |
| `atkinson_mono_bold.ttf` | 32 | `b641521e8e29c9bd8a2d7ff4e5d2fa64e6034edeb8dd62b45f16f04ae779f3d1` |
| `atkinson_mono_medium.ttf` | 32 | `c8e41d5781406b61a19ddc6b2749d5f4165d786d0817e5b5ac1483b87387dd9d` |
| `atkinson_next_bold.ttf` | 45 | `708c1182ee6d789bc9674e5eea52e9cfe814ad29bdfb55f3670a12e83dd0fb19` |
| `atkinson_next_regular.ttf` | 46 | `833b4e79c549e3f407fecf03b5c9e6dbfb94a80c86f35fe4f12d32b5936eccba` |
| `barlow_semi_condensed_bold.ttf` | 109 | `5bd6757e459a110da81b44532f0f43058e2dab2401688abca84f2fdbde193cbb` |
| `barlow_semi_condensed_semibold.ttf` | 107 | `bd299f4bc5b44d30be8d42e9bad3a5df7d66af1cd55d0ed72a8b8916360a1424` |

To check them on Windows: `Get-FileHash src\main\res\font\*.ttf -Algorithm SHA256`.
When you replace a font, update its row here and keep its licence file.
