# Snowball Fight Stats

A client-only Fabric mod for Minecraft **26.3** and **26.4** that keeps score in snowball fights.

- Mod id `snowball_fight_stats`, by GLCHD and Grok. MIT licence.
- **Client-only and server-safe:** no custom packets, nothing for the server to install. It only watches the snowball
  entities your client already sees.

## Builds

| Minecraft | Source | Jar |
|---|---|---|
| 26.3 | `snowball-fight-stats/` | `snowball_fight_stats-1.0.0+mc26.3.jar` |
| 26.4 | `snowball-fight-stats/26.4/` | `snowball_fight_stats-1.0.0+mc26.4.jar` |

Needs Java 25, Fabric Loader 0.20.1+ and Fabric API. Mod Menu is optional. `gradle-wrapper.jar` and `libs/modmenu-api-stub.jar`
are not stored in this repo; copy them from another mod folder to build.

## Features

- **Tracking:** counts the snowballs **you** throw, your hits (your snowball hits a player or, optionally, a mob),
  and misses (it hits a block or disappears without hitting anything).
- **Accuracy %** = hits / (hits + misses). Snowballs still in the air aren't counted yet.
- **Streaks:** current streak of hits in a row and your best streak.
- **Saved** in `config/snowball_fight_stats.json` together with the settings, across sessions.
- **Hit effects:** a frost-burst of snowflakes and sparkles on the target, plus a soft chime that rises slightly with
  your streak. Both can be turned off.
- **Scoreboard HUD:** compact dark-glass card showing Thrown, Hits, Misses, Accuracy, Streak and Best. Options: show/hide,
  corner (Top-Left, Top-Right, Bottom-Left, Bottom-Right), 6 accent colors (Ice Blue, Frost White, Mint, Candy Red, Gold,
  Violet), and "hide until first throw".
- **Settings screen:** dark clickable ui-kit screen with a Reset Stats button, also reachable from Mod Hub (F8) and Mod Menu.

## Controls

| Action | How |
|---|---|
| Open settings | `/snowballstats`, Mod Menu config button, Mod Hub, or the settings key (unbound by default; bind it in Options > Controls) |
| Show/hide the HUD | `/snowballstats toggle` or settings |
| Reset stats | `/snowballstats reset` or the Reset Stats button |
| Print stats to chat | `/snowballstats stats` |

## How detection works

Each client tick the mod looks for snowball entities whose owner is you. A new one counts as a throw. A small mixin
(not required, `require = 0`) watches `Projectile.onHit`, which snowballs call on the client too in both 26.3 and 26.4
(26.4 moved `Snowball.onHit` into `ThrowableBallProjectile`, so the shared parent method is used). If the hit thing is a
living entity it is a hit, otherwise a miss. A snowball that vanishes without a hit report counts as a miss a few ticks
later, unless it vanished because its chunk unloaded.

## Limitations

- Not yet launched in Minecraft (compile-checked and pure-Java tested only), so expect possible rough edges.
- Client-side detection is best effort: heavy lag, or a snowball that flies out of view, can occasionally miscount.
- Snowballs thrown by dispensers or other players are ignored. Snowballs that hit boats, minecarts or item frames count as misses.
- The HUD has fixed corners (no free dragging).

## Testing

`./selftest.sh` runs the pure-Java tests for throws, hits, misses, accuracy, streaks, reset and JSON persistence.
`./port264.sh` rebuilds the 26.4 port from the 26.3 source.
