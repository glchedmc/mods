# Laptop

A client-side laptop for Minecraft **26.3** and **26.4** (Fabric). Set it down on any counter, flip the lid open, and use a little desktop with real apps, while sitting or standing. It is not an item. The laptop is something you see in the world and use. Nothing is needed on the server.

By GLCHD and Grok. MIT licence.

## Controls

| Key | What it does |
| --- | --- |
| **B** (look at a counter) | Set the laptop down there and open it. Press B again later to reopen it. |
| **Sneak + B** | Pack the laptop up. |
| **Esc** | Close the laptop (the lid folds down; walk away and it shuts). |
| **Ctrl + Space** | Spotlight search. |
| **Ctrl + W** | Close the front window. |

You can rebind B under Options > Controls > Laptop.

## Counters and sitting

- A **counter** is the top of a solid block or slab at about waist height in front of you (lower when you sit). The laptop sits on its top surface, about one block wide, with a lit screen, keyboard, trackpad and a lid that opens and closes.
- When you open it, the camera glides down to the screen. It glides back when you close it.
- **Sitting:** if you stand on a **cushion** (a carpet, moss carpet, stairs, a bottom slab or a bed, or you are riding something) in front of the counter when you press B, you sit down. The camera drops to seated height, and in third person your legs fold. Your player is never moved, so nothing changes on the server.

## Apps

- **Finder**: your game folders (screenshots, recordings).
- **Clips**: screenshots and video clips (OBS and replay folders). It shows thumbnails, has an image viewer, and opens videos in your system player. It finds OBS recordings when the OBS Control mod is installed.
- **Messages**: chat with friends over the Phone mod's hidden whisper channel. It has friend requests, typing dots and delivered receipts.
- **FaceTime**: a live front-camera self view. On a call, you see your friend's camera when they are near you.
- **Social**: a friends-only photo feed. Share a screenshot with a caption. Like and comment on posts from you and your friends. Posts move between laptops and phones (see the format below).
- **Find My**: ask a friend where they are. They choose to share or not. Shared locations show X, Y and Z, the dimension, the distance and direction from you, and how long ago they were shared. The map shows terrain around you with friends in your dimension on top. Explored ground comes from the chunks your client has loaded, so it always works. When the world seed is known, the rest is filled in from terrain predicted by vanilla's own Overworld generator, on a background thread. In singleplayer the seed comes from the world. On a server you can type it in the seed box, or the laptop reads a seed that the Seed Map mod saved for that server (read only; Seed Map is not required). With no seed you see the explored area on a plain background. Select a friend to get a **tracker arrow** that points toward them relative to where you are looking, updates live and shows the distance. Press **Track** to keep a small arrow at the top of your screen while you play. A friend in another dimension shows no arrow; the card names their dimension instead. Stop sharing at any time with **Stop** or by turning automatic sharing off. Your location is only sent when you accept a request, unless you turn on "Share my location automatically" (it is off by default).
- **Notes**, **Calculator**, **2048** and **Settings**. Settings has a light or dark look, accent colours, wallpapers, the laptop colour (Silver, Space Black, Midnight, Starlight), a 24-hour clock, sounds, banners, desktop widgets, the whisper command and strict sender checks.

## Servers

The laptop is client-only. Everything uses ordinary private messages (/msg, or /w, /tell or /m in Settings). These lines are hidden from your chat, accepted only from friends, and throttled:

- Outgoing: at least 1.5 s between lines and at most 24 a minute.
- Incoming: at most 12 lines per sender and 40 in total every 10 s. Photo pieces have their own allowance of 30 per sender every 10 s.
- Public (signed) chat lines that carry the marker are dropped, and a strict sender check stops anyone from spoofing a friend.

## Phone mod

With the Phone mod installed, the laptop uses the Phone's friends, chats and FaceTime, so both devices show the same conversations. The Phone owns the chat hook. The laptop only reads Social packets just before the Phone does and never hides or changes them. Without the Phone mod, the laptop runs its own inbox using the same wire format, so it can still talk to friends who have the Phone.

### Social wire format

Every packet is a whisper: `/msg <friend> ~ph1~<type>:<you>:<body>`.

| Type | Body | Meaning |
| --- | --- | --- |
| `sp` | `postId|time|caption` | A new post. time is Unix milliseconds and the caption is up to 120 characters. Sent first. |
| `sp` | `postId.index.total.data` | One piece of the post's photo, the same as the Phone's PhotoShare. The photo is a JPEG (at most 240 px on the long side and 48 KB), encoded as base64url without padding, 170 characters per piece, with at most 90 pieces. |
| `sl` | `postId|1` or `postId|0` | Like or unlike. |
| `sc` | `postId|commentId|text` | A comment, up to 120 characters. |

- postId and commentId are 1–12 characters of a–z and 0–9.
- A header always contains |. A photo piece never does.
- Posts go to every friend who is online. Likes and comments go to the post's author and to every online friend.
- Packets from people who are not your friends are ignored.

### Find My wire format (the same as the Phone's)

| Type | Body | Meaning |
| --- | --- | --- |
| `fq` | `reqId` | "Where are you?" |
| `fa` | `reqId|1` or `reqId|0` | Accept or decline. An accept is followed by `fl`. |
| `fl` | `x|y|z|dimension|time` | A shared location: block coordinates, a dimension id such as minecraft:overworld, and the time in Unix milliseconds. While you share, a new one goes out when you have moved 8 or more blocks, at most every 20 s. |
| `fs` | (empty) | Stop sharing. The friend removes your location. |

Find My packets are accepted from friends only.

## Building

Run `./gradlew build` (Java 25). The 26.4 copy is made with `./port264.sh`.
