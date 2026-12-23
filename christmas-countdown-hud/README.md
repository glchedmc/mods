# Christmas Countdown HUD

A client-only Fabric mod for Minecraft **26.3** and **26.4** that shows a live countdown to Christmas on screen.

- Mod id `christmascountdown`, by GLCHD and Grok. MIT licence.
- **Client-only and server-safe:** no packets, nothing for the server to install. The countdown uses your computer's local clock.

## Builds

| Minecraft | Source | Jar |
|---|---|---|
| 26.3 | `christmas-countdown-hud/` | `christmascountdown-1.0.0+mc26.3.jar` |
| 26.4 | `christmas-countdown-hud/26.4/` | `christmascountdown-1.0.0+mc26.4.jar` |

Needs Java 25, Fabric Loader 0.20.1+ and Fabric API. Mod Menu is optional.

## Features

- **Countdown card:** dark-glass HUD showing `Xd Xh Xm Xs` (or `Xd Xh Xm` with seconds off) until midnight at the start of the target day.
- **Target = Auto (default):** countdown to Christmas; on Dec 25 the card says **Merry Christmas!**; from Dec 26 to Dec 31 it counts down to New Year; on Jan 1 it says **Happy New Year!**; from Jan 2 it counts to the next Christmas. Manual overrides: **Christmas** (always counts to Dec 25) and **New Year** (always counts to Jan 1).
- **Daily Login Burst:** once per calendar day, shortly after you join a world or server, confetti and snowflakes burst around the card, a holiday greeting appears in chat and as a toast, and an optional soft bell chime plays. The last celebrated date is saved in the config so relogging doesn't repeat it.
- **Settings screen** (dark clickable ui-kit style): master toggle, target selector, corner preset (Top-Left, Top-Right, Bottom-Left, Bottom-Right), X/Y offset sliders, scale, background opacity, show seconds, compact mode, daily burst toggle, chime toggle, color pickers for accent, text and background tint, a **Test Celebration** button, and the last celebrated date.

## Controls

| Action | How |
|---|---|
| Open settings | `/xmascountdown`, Mod Menu config button, Mod Hub (F8), or the settings key (unbound by default; bind it in Options > Controls) |
| Play the celebration | `/xmascountdown burst` or the Test Celebration button |
| Show/hide the HUD | `/xmascountdown toggle` or settings |

Settings are stored in `config/christmascountdown.json`.

## Limitations

- Not yet launched in Minecraft (compile-checked and pure-Java tested only), so expect possible rough edges.
- The countdown follows your computer's local time zone and clock.

## Testing

`./selftest.sh` runs the pure-Java tests: countdown math on Dec 23, Dec 25, Dec 26 and Jan 1, leap years, Auto mode transitions, daily-burst date tracking and config persistence.
