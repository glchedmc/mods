# Weather Forecast

Tells you when it is going to rain or snow. Client-side Fabric mod for Minecraft Java 26.3 and 26.4 by GLCHD and Grok.

## What it shows

A small dark card in a corner of the screen:

- **Singleplayer (exact):** reads your world's weather timers and shows an exact countdown, e.g. `Snow in 4m 12s`, `Rain in 11m 05s`, `Rain stops in 2m 03s`, plus a thunderstorm line (`Thunderstorm in ...` / `Thunderstorm ends in ...`). Handles `/weather clear <time>` overrides. If the timer is not chosen yet (e.g. right after sleeping through rain) or the `advance_weather` gamerule is off, it says so or shows the vanilla estimate.
- **Multiplayer servers (estimate):** servers never send the future weather times, so the card shows the current weather, how long it has lasted (since you joined or since it changed), and the vanilla window marked `Est.` (clear 10-150 min, rain/snow 10-20 min, thunder 3-13 min). It alerts you the moment the rain level starts rising (about 4 seconds before it counts as rain) or starts falling (clearing), and when thunder starts or ends.
- **Rain vs snow:** checks the biome and height where you stand and labels it Rain, Snow, or `Dry biome (storm in ...)` in deserts and other biomes with no precipitation.
- **Nether / End:** shows "No weather in this dimension" (can be hidden).

Times are shown as `45s`, `4m 12s` or `1h 05m`, plus Minecraft days for anything over one MC day.

## Alerts

- Singleplayer: warns at a configurable lead time (default 1 minute) before rain/snow starts or stops.
- Servers: early onset / clearing alerts.
- Alerts can use a chat message, a pling sound and a flashing highlight on the HUD card.

## Settings

Open with `/weatherforecast` or `/wf`, from Mod Hub or Mod Menu, or bind "Open Weather Forecast Settings" in Options > Controls (unbound by default).

Corner (Top-Left / Top-Right / Bottom-Left / Bottom-Right), X/Y offsets, scale, Detailed/Compact mode, show when clear, show in other dimensions, thunderstorm line, accent/rain/snow/thunder colors, alerts and warning lead time. Saved to `config/weather_forecast.json`.

## Building

`./gradlew build` (26.3 at the root, 26.4 in `26.4/`). `./selftest.sh` runs the plain-Java self-test.
