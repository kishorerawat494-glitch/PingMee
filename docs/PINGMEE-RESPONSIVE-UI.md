# PingMee native sizing rules

Use the measured Android viewport, not a model name, pixel resolution or an API response, to size the UI. dp handles pixel density; sp additionally respects Android's selected text scale. Rotation, split screen and folding recalculate the available width.

The main screen title is 30 sp bold, with 36 sp line height, across Home, Tasks, Planner, Events, Speak, Profile/Settings, Family, Notifications, App Tour and the Utilities pages. Section titles, counters and card text are separate roles.

| Component | Layout | Relative sizing |
|---|---|---|
| Main content | One centered readable column | Up to 540 dp on phones/compact windows, 560 dp from 600 dp viewport width, and 640 dp from 840 dp. |
| Home Next Reminder | One full-width card inside the page gutters | Min height is 46% of inner width, bounded at 158–216 dp. Empty state min height is 33%, bounded at 112–154 dp. Artwork box is 22.8%, bounded at 66–104 dp. |
| Home KPIs | Fixed 2 columns × 2 rows | Equal card widths. Minimum height about 49% of individual card width, bounded at 74–112 dp. The count stays directly above the icon and label. |
| Home quick actions | Fixed 3 columns × 1 row | Equal card widths. Minimum height about 68% of individual card width, bounded at 74–112 dp. |
| Events action cards | Fixed 2 columns × 2 rows | Minimum height about 41% of card width, bounded at 65–107 dp. This document is about sizing; the proposed simpler Events form remains HTML-only pending approval. |
| Bottom navigation | Fixed 5 tabs | One surface, 61 dp tall; 12 dp side gutters; capped at 374 dp on phones and 440 dp on wider screens. Regular icons 25 dp; Speak icon 27 dp, raised inside its transparent notch. Underline only, no tap ripple. |

Card titles, labels and counts follow the card width relative to that card's reference width, bounded to 0.94–1.24×. Line height scales with text. Those ratios apply before Android accessibility text scaling. Card heights are minima, not clipping constraints; longer localized text or larger system fonts are allowed to grow the card. Do not apply this multiplier to a page heading or resize data in the API.

Validation targets: 320, 390, 600, 840 and larger dp widths, RTL, dark/light, and large Android font size. Physical preview remains required for visual sign-off.
