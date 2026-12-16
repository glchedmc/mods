# Pearl Key

Throws an ender pearl with its own key, separate from right click.

- Default key: **Mouse Button 4** (the back thumb button). Rebind in Options > Controls > Key Binds > Pearl Key.
- Press: finds an ender pearl in the hotbar (the held slot first), selects it, throws it with the same use-item packet as a normal right click, then switches back to the slot you were holding on the next tick.
- If no pearl is in the hotbar, it can swap one in from the main inventory with a normal SWAP click and swap it back afterwards (toggle, default on).
- Respects the pearl cooldown and sends nothing while it is active. Shows a small action bar message when there is no pearl or it is on cooldown.
- One throw per press, or repeat while held (default: one per press).
- Optional pearl HUD: count + cooldown, with position, scale, colours, icon and background options, plus a drag-to-move screen (off by default).
- Settings: dark config menu in Mod Hub (F8) or Mod Menu. Config file: config/pearl-key.json.
- Client-only and server-safe: only normal slot, use-item and inventory-swap packets.

Folders: root = Minecraft 26.3, 26.4/ = Minecraft 26.4.
Authors: GLCHD, Grok
