# Phone progress
- 2026-12-15: research done (see below). Project /workspace/phone-mod (mod id phone, pkg dev.glchd.phone). NO tests by request (credits): compile/build only.
- Research: Jude Lowe = JudeLow (@judelosasso, YouTube). Trari says an in-game smartphone ties his Money SMP livestreams together. His Dec 12 video "Find the PHONE MOD!" (youtube fUnm83HXlC4): top comments say it is a Lunar Client exclusive and a copycat "Strength Phone" exists on CurseForge. Exact mod NOT public/identified. Design = modern iPhone UI + apps like HandyPhone/CrazyPhone/Modern Phone (messages, calls, contacts, camera, gallery).
- Transport: private messages (/msg) with hidden prefix ~ph1~, hidden from chat, friends only, rate limited. FaceTime: face + timer, optional Simple Voice Chat invite command.
- Key: G (no clash with other mods; checked KeyMapping defaults in /workspace).
- 26.3 build OK. TODO: 26.4 port via /workspace/port-26.4/port.sh, upload, docs.
- 2026-12-15 3:50 PM ET: DONE (untested by request). 26.3 + 26.4 build clean (--no-daemon, flock). 26.4 via ./port264.sh (swaps in thumbs-26.4/Thumbs.java; DynamicTexture is gone in 26.4 so Photos shows file tiles there).
- Jars: /workspace/deliver/phone-1.0.0+mc26.3.jar, /workspace/deliver/26.4/phone-1.0.0+mc26.4.jar
- Drive: 26.3 shared 1H8RsznExS3kt-ub7-oe19wkEC2uJHQ4C, 26.3 archive 1MIrxiazXiiwGd0AT-5REBqdvR2dhx5Jl, 26.4 shared 19oBOA1ggswsrZ9ModU0SBeo-yViSk1SX, 26.4 archive 1-f3j3CMAwOgRcytdzmYPj3zsEgvvzC20. Shared guide, archive guide and index doc appended.
- 2026-12-15 4:00 PM ET: 1.1.0 built (26.3 + 26.4, build-only, untested). Live selfie = live 3D player render from the front (paperdoll style), NOT a second world render. New: Backdrop (sky/fog/grass colours), Selfie, Photos (phone_photos folder + screenshots copy, thumbnails via Ver on both versions), Camera settings page, FaceTime live friend view + selfie PiP. Version-specific file: Ver.java (26.4 copy in thumbs-26.4/, port264.sh swaps it in).
- Izak said: NO Google Drive. Jars only in /workspace/deliver and /workspace/deliver/26.4; delivery via GitHub. 1.0.0 jars on Drive untouched.

## 1.2.0 (Dec 15, 2026)
- True second world camera: Mixins (GameRenderer.extract head, Camera.alignWithEntity/calculateFov, Gui.extractRenderState) + SelfieCam render the world, including your own model, from ~1.6 blocks in front of you into an offscreen MainTarget before each frame. Camera app (Selfie), FaceTime friend view and FaceTime selfie PiP use it. Resolution, FPS, distance, height, FOV, mirror, filters apply. Paperdoll render only if the world render fails 3 times (or Sodium is loaded).
- Held mode (default): G raises the phone in the offhand corner (HUD-drawn, with walking bob, flip-up from the back, tilt). No pausing menu. Hold Left Alt = free cursor (WASD keeps working), Enter = typing focus, arrows navigate, Esc back to walking, G lowers. Calls and their camera keep running while lowered (call bubble). Full-screen mode is a setting.
- Polish: zoom open/close and push/pop page transitions, home-bar drag, banners, unread badges, phone colours (iPhone 18 Pro: Black/Silver/Glacier/Burgundy), smaller Dynamic Island, thinner bezel, glass icons/dock, lock-screen camera shortcut, 6 wallpapers.
- Tests: run-gametest.sh (client gametest, real keybind/mouse/keyboard input). Screenshots in shots/. Port to 26.4: ./port264.sh then run port-26.4/phone-mod/run-gametest.sh.
- Not done: third-person phone for other players (needs a network packet / server mod; chat transport cannot carry it).
