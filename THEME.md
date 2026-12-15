# Caption Studio — theme

Light and dark only (chosen 2026-12-14). Source of truth for the Android build; the mockup in `mockup/project/Main.dc.html` uses the same tokens.

## Philosophy
"Editing bay": quiet, neutral chrome so the 9:16 caption preview is the loudest thing on screen. One accent — subtitle yellow — used for the primary action, selections, progress and slider beads.

## Tokens
| Token | Light | Dark |
|---|---|---|
| bg | #F1F2F4 | #0F1115 |
| ink (text) | #16181D | #ECEEF2 |
| mute (secondary text) | #565B66 | #A3A9B5 |
| tint (surfaces) | rgba(22,24,29,.045) | rgba(255,255,255,.055) |
| line (hairlines) | rgba(22,24,29,.12) | rgba(255,255,255,.12) |
| acc (subtitle yellow) | #F2B705 | #F7C325 |
| acc-ink (text on yellow) | #1A1400 | #1A1400 |
| screen (video stand-in behind caption samples) | #4A5160 | #1C2029 |
| link/focus | #3346D3 | #9AA6FF |

Caption colours (same in both themes): white #FFFFFF with dark text shadow, emphasis red script #FF5A4E (Kalam), emphasis yellow #FFD23F, lockup script red #F21B24 (Great Vibes; Kalam for Devanagari).

Type: Archivo (UI, Latin captions) · Hind (Devanagari) · Hind Madurai (Tamil) · Kalam (red script emphasis). Sizes 13 / 14 / 15 / 16–17 / 21.
Radius: chips 18, cards 18, buttons 16. Touch targets ≥ 44 px.

## Do / don't
- Surfaces are a 4–6% tint + hairline border that blends into the background — never solid gray/black boxes.
- Sliders: thin 3 px track, round bead with halo, value bubble (no Material 3 thick bar).
- Every sheet, dialog, menu and empty state uses these tokens in both themes.
- Don't add a second accent colour; don't highlight changed UI.
