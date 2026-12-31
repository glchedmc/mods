# GLCHD Minecraft mods

Fabric mods for Minecraft Java Edition 26.3 and 26.4 by GLCHD and Grok. Each mod is its own folder with its own README. The 26.3 project is at the folder root and the 26.4 port is in that folder's `26.4/` subfolder.

Requirements: Java 25, Fabric Loader 0.20.1 or newer, Fabric API, and optionally Mod Menu. Build a mod with `./gradlew build` inside its folder (or inside `<mod>/26.4/`). Binary files such as `gradle-wrapper.jar`, mod icons and jars in `libs/` are not stored in this repo; see each mod's README.

| Mod | What it does | Versions |
|---|---|---|
| [Attack Cooldown Indicator](attack-cooldown-indicator/) | A clear attack-cooldown indicator by the crosshair, with optional crit and shield-disable hints and the held weapon's full-charge damage. | 26.3, 26.4 |
| [Auto Eat](auto-eat/) | Eats for you when your hunger gets low. | 26.3, 26.4 |
| [Auto Ominous Bottle](auto-ominous-bottle/) | AFK raid farm helper. | 26.3, 26.4 |
| [Auto Tool Switch](auto-tool-switch/) | When you start mining, switches to the best tool in your hotbar, or swaps one in from your inventory into the slot you were using. | 26.3, 26.4 |
| [Base Light Checker](base-light-checker/) | Marks every block surface around you where hostile mobs could spawn: block light 0, a valid solid top face, and two blocks of empty clearance. | 26.4 |
| [Block Support Viewer](block-support-viewer/) | Look at a block to see what is under it and holding it up: gravity status for sand, gravel, concrete powder, anvils and more, the whole support column, gaps, tags and blockstate. | 26.3, 26.4 |
| [Breed Cooldown Timer](breed-cooldown-timer/) | Shows growth and breeding-cooldown countdowns over nearby animals. | 26.3, 26.4 |
| [Chest ESP](chest-esp/) | Draws colored box outlines around chests, trapped chests, ender chests, barrels, and shulker boxes through walls, using only storage the client already has loaded. | 26.3, 26.4 |
| [Chunk Loader](chunk-loader/) | Keep chunks loaded and ticking while you are far away or in another dimension, so iron farms, redstone and pearl stasis keep working. | 26.3, 26.4 |
| [Coordinate Hider](coordinate-hider/) | Hides or disguises XYZ, chunk and targeted-block coordinates on the F3 screen (and other HUDs where possible) so you can stream without leaking your base. | 26.3, 26.4 |
| [Donut Pay Tracker](donut-pay-tracker/) | Client-side payment log and auction board for Donut SMP: who paid you, how much, and a stream-friendly bid timer with an item showcase. | 26.3, 26.4 |
| [Elytra Flight HUD](elytra-flight-hud/) | While gliding, shows speed, altitude, pitch, elytra durability, firework count, and a predicted crash warning. | 26.3, 26.4 |
| [Enemy Info Card](enemy-info-card/) | Look at a player to see a dark card with their name, health if visible, armor, held items and distance. | 26.3, 26.4 |
| [Fall Damage Predictor](fall-damage-predictor/) | HUD and crosshair readout of the hearts you would lose if you fell from here, accounting for enchantments, effects and landing blocks. | 26.3, 26.4 |
| [Fast Place](fast-place/) | Removes the vanilla right-click delay so holding use places blocks much faster. | 26.3, 26.4 |
| [FPS Boost](fps-boost/) | One-click FPS presets, a live FPS and frame-time overlay, auto render distance, and client-side culling of far particles, entities and block entities. | 26.3, 26.4 |
| [Full Chunk Render](full-chunk-render/) | Builds every chunk section in your render distance, all the way down to the bottom of the deepslate, so caves and dug-out spaces never pop in or show holes. | 26.3, 26.4 |
| [GLCHD Schematic Builder](glchd-schematic-builder/) | GLCHD's simple schematic mod (like Litematica, made easy). | 26.3, 26.4 |
| [Holiday Snow and Lights](holiday-snow-and-lights/) | Festive client-side fun for any server: gentle snowfall anywhere, twinkling holiday lights on spruce trees, lanterns and fences, Santa hats on players and mobs, a Christmas / New Year countdown HUD and a Jingle Bells chime. Commands: /holiday or /festive. | 26.3, 26.4 |
| [Horse Stats](horse-stats/) | Shows the speed, jump, health and taming of a horse, donkey, mule, llama or camel you look at or ride. | 26.3, 26.4 |
| [Hotbar Refill](hotbar-refill/) | Refills a hotbar or offhand slot from your inventory when a stack runs out or a tool breaks, using normal clicks so it works on servers. | 26.3, 26.4 |
| [Hotbar Tool Switcher](hotbar-tool-switcher/) | Switches to the fastest hotbar tool when you start mining, and can swap to the best sword or axe when you attack. | 26.3, 26.4 |
| [Inventory & Chest Sorter](inventory-chest-sorter/) | Smart inventory organizer with a per-slot layout editor (items, armor type and material, enchantments, offhand) and PvP, Building, Normal and Custom presets, fast planned chest sorting with normal clicks so it works on servers, and a built-in search that highlights matching items in any inventory or chest, even inside shulker boxes. | 26.3, 26.4 |
| [Item Despawn Timer](item-despawn-timer/) | Countdown above dropped items showing how long until they despawn, using the client-tracked age. | 26.3, 26.4 |
| [Mannequin Maker](mannequin-maker/) | Search a player name or UUID, then summon a mannequin of that skin or give yourself their head. | 26.3, 26.4 |
| [Minecraft Chess](minecraft-chess/) | Minecraft-themed chess in game: full rules, an Easy/Medium/Hard AI, Local 2-Player, and online challenges and quick matches on any server through hidden /msg whispers. Features a 3D perspective chessboard (with 3D/2D toggle) and standing 3D Minecraft mob models textured with real vanilla mob faces that face each other across the board: Albino Dragon and Ender Dragon queens, Technoblade crowned-pig kings with royal capes, plus a Settings Mob Selector with 18 selectable Minecraft mobs (or classic pieces), block board themes, chess clocks, Elo, head-to-head records and match history, and Pigstep or any music disc while you play. Client-only. | 26.3, 26.4 |
| [Weather Forecast](weather-forecast/) | Tells you when it is going to rain or snow: exact countdown in singleplayer, estimate plus early onset/clearing alerts on servers, rain vs snow vs dry biome. Dark HUD card with settings. Client-only. | 26.3, 26.4 |
| [Minecraft Wrapped](minecraft-wrapped/) | Your Minecraft year as a Spotify Wrapped-style slideshow, built from every launcher on your computer (Official, CurseForge, Modrinth, Prism, Lunar, Saturn and more): hours, sessions, streaks, top blocks and mobs, distance, worlds, servers, mods and your play-style archetype. | 26.3, 26.4 |
| [Mob Spawn Timer](mob-spawn-timer/) | Shows the mob type and countdown to the next spawn on spawners in loaded chunks, plus an optional activation-range sphere. | 26.3, 26.4 |
| [Mod Hub](mod-hub/) | Press F8 for a list of only your own mods: an ON/OFF switch and a Settings button for each one. | 26.3, 26.4 |
| [No Weather](no-weather/) | Removes all weather. | 26.3, 26.4 |
| [Phone](phone/) | An iPhone-style phone for Minecraft. | 26.3, 26.4 |
| [Player and Item ESP](player-and-item-esp/) | Simple client-side Player ESP for Minecraft 26.3. | 26.3, 26.4 |
| [Portal Coordinates](portal-coordinates/) | Shows the matching Nether or Overworld coordinates for a portal, remembers portals you have seen, and points to the linked location. | 26.3, 26.4 |
| [Projectile Landing Marker](projectile-landing-marker/) | Predicts where aimed and in-flight projectiles will land, and marks the spot with a naturally occluded gizmo. | 26.3, 26.4 |
| [Redstone Signal Viewer](redstone-signal-viewer/) | Look at redstone dust, comparators, repeaters and other components to see signal strength, mode, delay and the power a block is receiving. | 26.3, 26.4 |
| [Replay and Clip Studio](replay-studio/) | Retrospective Save Clip (F6 saves the previous seconds) and a built-in Clip Editor for saved clips (trim, speed, 9:16 Shorts, captions, export). One-click Pause/Title menu & `/replay` recording, built-in Replay Viewer (speed presets, Free-Cam, Follow, POV, Path), and full Flashback-style keyframe timeline editor with 3D camera path preview, Undo/Redo, 9:16 Shorts editor, character animation, green screen, and 720p/1080p/9:16/4K MP4/PNG renders. Also includes an OBS-style rolling clip buffer with auto-clips. Client-only. | 26.3, 26.4 |
| [Sapling Growth Preview](sapling-growth-preview/) | A client preview of whether a sapling or similar plant can grow at the targeted placement spot, with a typical tree-envelope wireframe. | 26.3, 26.4 |
| [Seed Map and Minimap](seed-map-and-minimap/) | A Xaero-style minimap and full-screen world map with waypoints and structure and mob icons. Type in the world seed and the map fills in terrain, biomes and structures you have not explored yet, using vanilla's own world generation. Client-only. | 26.3, 26.4 |
| [Skin Changer](skin-changer/) | Change your Minecraft skin in game: a skin library (import PNGs, fetch any player's skin by name), a simple 3D editor where you paint right on the model, and Apply to change your real skin through Mojang. | 26.3, 26.4 |
| [Structure 3D Printer](structure-3d-printer/) | A giant 3D printer for schematics. | 26.3, 26.4 |
| [Target Block Info](target-block-info/) | A client HUD that shows the exact distance, name, and coordinates of the block under your crosshair, far beyond vanilla reach. | 26.3, 26.4 |
| [Villager Trade Lookup](villager-trade-lookup/) | Look at a villager to see its profession, level and trades without opening the trade menu. | 26.3, 26.4 |
| [Voice Changer](voice-changer/) | Change your own voice in Simple Voice Chat with sliders: pitch, formant, distortion, robot, echo, reverb, EQ, bitcrush, plus presets (Deep Voice, Chipmunk, Robot, Radio, Demon, Girl-ish, Cave Echo) and your own. | 26.3, 26.4 |
| [Spotify Voice Chat](spotify-voice-chat/) | Play Spotify music through Simple Voice Chat on any server running it: captures Spotify audio from a loopback device (BlackHole on Mac, VB-Cable / Stereo Mix on Windows) and mixes it into your voice chat, with Mix with Mic / Music Only, mic ducking and a test chime. Controls Spotify (macOS app or Web API) from a Spotify-styled screen. Commands: /spotifyvc or /svc. Client-only. | 26.3, 26.4 |
| [Holiday Cosmetics](holiday-cosmetics/) | Client-side 3D holiday wardrobe: Santa Hat, Reindeer Antlers with Rudolph nose, Frost Halo, Candy Cane Wings, Festive Scarf and a Snowflake Trail, with presets, colors and fit sliders. Commands: /cosmetics or /holidaycosmetics. Client-only. | 26.3, 26.4 |
| [Holiday Music Player](holiday-music-player/) | Cozy client-side holiday music box: Jingle Bells, We Wish You a Merry Christmas, Silent Night, Deck the Halls and Carol of the Bells played with Minecraft note-block bells, chimes, harp and bass. Play/pause, next/prev, loop/shuffle, volume, tempo, instrument styles, Now Playing HUD. Commands: /holidaymusic or /hmusic. Client-only. | 26.3, 26.4 |
| [Wall Builder](wall-builder/) | Build walls, bridges, floors, pillars, rooms and stairs with two right-clicks. | 26.3, 26.4 |
| [Winter Sky and Aurora](winter-sky-and-aurora/) | Animated Northern Lights across the night sky with color palettes, intensity and speed sliders, an always-on option, and gentle frosty breath puffs. Commands: /aurora. Client-only. | 26.3, 26.4 |
| [XP Rate Tracker](xp-rate-tracker/) | Tracks XP per minute and per hour, session total, level progress, and time until your next or target level. | 26.3, 26.4 |
| [Snowball Fight Stats](snowball-fight-stats/) | Snowball fight tracker: thrown snowballs, hits, misses, accuracy %, current and best streak, with frost-burst particles and a chime on hits, and a compact dark-glass scoreboard HUD with corner and color options. Client-only. | 26.3, 26.4 |
| [Following Shadow Challenge](following-shadow-challenge/) | A visible shadow retraces your recent path and hurts you if it catches you. Killing mobs pushes the shadow farther back. Commands: /shadowchallenge. | 26.3, 26.4 |
| [Mobs Copy Your Actions](mobs-copy-your-actions/) | Nearby hostile mobs copy your jumping, sprinting, eating, and mining, gaining matching strengths. Sneaking keeps them from copying you. Commands: /copyingmobs. | 26.3, 26.4 |
| [Crumbling Footsteps Challenge](crumbling-footsteps-challenge/) | Blocks beneath your feet crack after you walk over them, disappear, and later grow back. Sneaking keeps the ground stable. Commands: /crumblingfootsteps. | 26.3, 26.4 |
| [Repeated Blocks Awaken Mobs](repeated-blocks-awaken-mobs/) | Breaking the same kind of block over and over builds up energy until a hostile mob bursts out. Switch block types to calm it down. Commands: /repeatedblocks. | 26.3, 26.4 |
| [Mobs Grow From Dropped Items](mobs-grow-from-dropped-items/) | Hostile mobs absorb nearby dropped items and grow bigger and stronger. Defeat them to get every absorbed item back. Commands: /growingmobs. | 26.3, 26.4 |
| [Biome Rules Challenge](biome-rules-challenge/) | Every kind of biome enforces its own survival rule, from freezing when standing still in snow to extra hunger in deserts. Commands: /biomerules. | 26.3, 26.4 |
| [Linked Mobs Challenge](linked-mobs-challenge/) | Nearby hostile mobs are chained together: damage spreads along the chain, and surviving mobs become enraged when a linked mob dies. Commands: /linkedmobs. | 26.3, 26.4 |
| [Stored Damage Shockwave](stored-damage-shockwave/) | Part of the damage you take is stored as a charge. Jump to release it as a shockwave before it overloads and hurts you. Commands: /damageshockwave. | 26.3, 26.4 |
| [Mobs Leave Changing Ground](mob-death-ground-effects/) | Defeated mobs leave temporary patches of changed terrain that affect you and nearby mobs, depending on which mob you killed. Commands: /mobdeathground. | 26.3, 26.4 |
| [Food Changes Your Size](food-changes-your-size/) | Foods change your body size and movement: meat makes you giant, fruit makes you tiny, and eating the same food twice causes a backlash. Commands: /foodsize. | 26.3, 26.4 |
| [Inventory Magnet Challenge](inventory-magnet-challenge/) | Dropped items are pulled toward you, but a full inventory creates a magnetic pulse that pulls hostile mobs toward you too. Commands: /inventorymagnet. | 26.3, 26.4 |
| [Mining Noise Challenge](mining-noise-challenge/) | Mining, sprinting, and fighting create noise that draws nearby hostile mobs toward your location. Sneaking reduces noise. Commands: /miningnoise. | 26.3, 26.4 |
| [Unused Hotbar Items Fade](hotbar-memory-challenge/) | Hotbar items that go unused for too long become locked temporarily; rotate through different tools and supplies to keep them available. Commands: /fadinghotbar. | 26.3, 26.4 |
| [Landing Shockwave Challenge](landing-shockwave-challenge/) | Every landing sends out a shockwave that pushes nearby mobs and items, with stronger waves after bigger falls. Commands: /landingshockwaves. | 26.3, 26.4 |
| [Ground Color Protection](block-color-protection/) | Stand on different colored blocks to gain resistance to a matching group of mobs; the protective color changes as you mine. Commands: /groundprotection. | 26.3, 26.4 |
| [Sleeping Mobs Challenge](sleeping-mobs-challenge/) | Most hostile mobs sleep until you come close or make noise, but sleeping groups wake together. Commands: /sleepingmobs. | 26.3, 26.4 |
| [Gravity Tide Challenge](gravity-tide-challenge/) | A repeating gravity tide changes how high you jump and how fast you fall, with visible countdown warnings. Commands: /gravitytides. | 26.3, 26.4 |
| [Mobs Steal Your Experience](mobs-steal-your-experience/) | Hostile mobs absorb nearby experience orbs and level up; killing them returns the experience. Commands: /mobstealingxp. | 26.3, 26.4 |
| [Torch Lifespan Challenge](torch-lifespan-challenge/) | Placed torches burn out over time, and darkness around expired torches speeds up hostile mobs. Commands: /torchlifespan. | 26.3, 26.4 |
| [Returning Chunk Challenge](chunk-lock-challenge/) | Every few minutes you must return to a marked area or face increasing penalties; the safe area moves as you progress. Commands: /returningchunks. | 26.3, 26.4 |
| [Jumping Leaves Platforms](stacking-jump-challenge/) | Jumping creates a temporary platform beneath you, but each platform consumes a building block or some hunger. Commands: /jumpplatforms. | 26.3, 26.4 |
| [Mobs Evolve After Kills](mob-evolution-challenge/) | Each mob species evolves after you defeat enough of that species, gaining a visible new ability. Commands: /mobevolution. | 26.3, 26.4 |
| [Shared Health With Animals](shared-health-with-animals/) | Hurting passive animals hurts you, while feeding them restores some of your health. Commands: /animalhealth. | 26.3, 26.4 |
| [Weather Transforms Mobs](weather-transforms-mobs/) | Rain, snow, and thunderstorms give hostile mobs different visible abilities. Commands: /weathermobs. | 26.3, 26.4 |
| [Block Debt Challenge](block-debt-challenge/) | Every broken block adds to a block debt that you must repay by placing blocks before the ground starts shaking. Commands: /blockdebt. | 26.3, 26.4 |
| [Moving Safe Light](moving-safe-light/) | A moving circle of light wanders through the world; staying outside it draws hostile mobs toward you. Commands: /movinglight. | 26.3, 26.4 |
| [Selected Item Controls Weight](selected-item-weight/) | The item in your hand changes your body weight: heavy items slow you but make landing shockwaves, while light items make you faster and let you jump higher. Commands: /itemweight. | 26.3, 26.4 |
| [Echoing Attacks Challenge](echoing-attacks-challenge/) | Your attacks repeat a few seconds later in the same place, striking anything that is still there. Commands: /echoingattacks. | 26.3, 26.4 |
| [Throwing Items Distracts Mobs](throwing-items-distracts-mobs/) | Hostile mobs investigate dropped items and fight over them; chosen items can be used as a temporary distraction. Commands: /mobdistractions. | 26.3, 26.4 |
| [Rising and Falling Floors](vertical-world-shift/) | Marked patches of terrain briefly lift and lower players and mobs in a wave pattern, with warnings before each wave. Commands: /movingfloors. | 26.3, 26.4 |
| [Pressure Changes With Depth](breathing-changes-with-depth/) | Going deeper builds pressure that slows you down; returning upward or defeating mobs releases the pressure. Commands: /depthpressure. | 26.3, 26.4 |
| [Healing Grows Plants](healing-grows-plants/) | Healing spreads flowers and plants around you, but overgrown areas hide and speed up hostile mobs. Commands: /healingplants. | 26.3, 26.4 |
| [Hitting Mobs Switches Your Position](mob-switching-with-blocks/) | Hitting a mob charges a switch that exchanges your position with that mob after a visible countdown. Commands: /mobblockswitch. | 26.3, 26.4 |
| [Changing Travel Direction](directional-travel-challenge/) | A compass direction changes periodically; moving with it gives speed, while moving against it drains stamina. Commands: /traveldirection. | 26.3, 26.4 |
| [Blocks Store Light](blocks-store-light/) | Breaking blocks in bright light stores energy that can power a burst of speed; breaking blocks in darkness releases hostile energy. Commands: /lightstorage. | 26.3, 26.4 |
| [Mobs Swap Places in Pairs](mob-swapping-elements/) | Paired hostile mobs periodically swap positions, making their approach unpredictable but visibly telegraphed. Commands: /pairswappingmobs. | 26.3, 26.4 |
| [Crafting Creates Energy Waves](crafting-creates-waves/) | Crafting items releases energy based on the ingredients, attracting mobs or granting a short bonus for useful creations. Commands: /craftingwaves. | 26.3, 26.4 |
| [Mobs Freeze When Not Watched](mob-freeze-when-watched/) | Hostile mobs move normally only while you face them; mobs behind you creep slowly and then rush when you turn. Commands: /unwatchedmobs. | 26.3, 26.4 |
| [Terrain Remembers Jumps](terrain-remembers-jumps/) | Jumping leaves a temporary bounce spot that launches the next creature stepping on it. Commands: /jumptraces. | 26.3, 26.4 |
| [Alternating Armor Challenge](alternating-armor-slots/) | Armor slots take turns being active, and only the active pieces protect you; the cycle is shown on a countdown. Commands: /alternatingarmor. | 26.3, 26.4 |
| [Kills Pull Nearby Mobs](mob-magnet-kills/) | Defeating a mob pulls nearby hostile mobs toward the spot, creating a chain reaction if several die close together. Commands: /killmagnet. | 26.3, 26.4 |
| [Time Bank Challenge](time-bank-challenge/) | Actions spend from a visible time bank; defeating mobs and discovering new places refill it, while emptying it slows you down. Commands: /timebank. | 26.3, 26.4 |
| [Standing Blocks Reflect Health](blocks-change-with-health/) | The temporary appearance of the ground around you changes with your health and grants different movement effects. Commands: /healthground. | 26.3, 26.4 |
| [Mobs Gather Around Resources](mob-herding-challenge/) | Hostile mobs gather around placed crafting tables, furnaces, and other workstations, forcing you to defend your workspace. Commands: /mobgathering. | 26.3, 26.4 |
| [Bouncing Off Walls Challenge](wall-bounce-challenge/) | Running into walls bounces you away; chain bounces together to build speed and damage hostile mobs you hit. Commands: /wallbounce. | 26.3, 26.4 |
| [Inventory Items Redistribute](inventory-gravity-challenge/) | Your inventory gradually shifts items between hotbar and storage, while locked favorite slots remain stable. Commands: /inventorygravity. | 26.3, 26.4 |
| [Mobs Build Paths Toward You](mobs-build-bridges/) | Hostile mobs build temporary bridges over small gaps and remove them afterward to keep chasing you. Commands: /pathbuildingmobs. | 26.3, 26.4 |
| [Color Cycle Challenge](color-cycle-world/) | A cycle highlights one block color; breaking or standing on that color gives a benefit, while breaking its opposite color causes trouble. Commands: /colorcycle. | 26.3, 26.4 |
| [Damage Transfer Challenge](damage-transfer-choice/) | Taking damage marks nearby mobs; attacking before the mark expires transfers stored damage, while waiting makes you absorb it. Commands: /damagetransfer. | 26.3, 26.4 |
| [Footprint Echo Challenge](world-echo-footprints/) | Your footsteps leave glowing footprints that lead hostile mobs along your trail until the footprints fade. Commands: /footprintecho. | 26.3, 26.4 |
| [Walking Draws a Capture Area](capture-trail-challenge/) | Walking leaves a glowing trail; cross your own trail to close a loop and trap every hostile mob inside, but mobs that cross an open trail erase it. Commands: /capturetrail. | 26.3, 26.4 |
| [Hot Potato Spark Challenge](hot-potato-spark/) | A lit spark sticks to you; hit a mob to pass it on before its fuse runs out, or take the blast yourself. Commands: /hotspark. | 26.3, 26.4 |
| [Alternating Actions Charge Fireworks](actions-charge-fireworks/) | Alternate between mining, building, jumping, and fighting to charge a firework; releasing a full charge launches a burst, while hoarding it makes the firework blow back on you. Commands: /actionfireworks. | 26.3, 26.4 |
| [Mobs Stack Into Towers](mobs-stack-into-towers/) | Nearby hostile mobs climb onto each other to form tall towers; hit the bottom mob to topple the whole tower. Commands: /mobtowers. | 26.3, 26.4 |
| [Rope Tether Challenge With Mobs](rope-tether-challenge/) | A hostile mob periodically ties a rope to you; break the rope by running in circles around it, or it drags you closer. Commands: /mobtether. | 26.3, 26.4 |
| [Mobs Build Forts](mobs-build-forts/) | Groups of hostile mobs build temporary forts that make them stronger; break the marked center block to collapse a fort and stun its defenders. Commands: /mobforts. | 26.3, 26.4 |
| [Bouncy Combat Combo](bouncy-combat-combo/) | Hitting a mob bounces you upward and forward; stay airborne and hit another mob to keep a growing combo alive. Commands: /bouncycombat. | 26.3, 26.4 |
| [Mobs Copy Your Buildings](mobs-copy-your-buildings/) | Hostile mobs near blocks you place copy them into temporary structures that trap you; destroy the copied structure to stun its builder. Commands: /mobbuildingcopies. | 26.3, 26.4 |
| [Mobs Plant Monster Seeds](mobs-plant-seeds/) | Hostile mobs plant seeds that hatch into new monsters; destroy the seeds before they hatch to get supplies instead. Commands: /mobseeds. | 26.3, 26.4 |
| [Healing Leaves Decoys](healing-leaves-decoys/) | Healing creates a decoy where you stand that draws hostile mobs toward it, but overhealing turns the decoy into a monster. Commands: /healingdecoys. | 26.3, 26.4 |
| [Turn-Based Movement Challenge](alternating-player-mob-turns/) | You and hostile mobs take turns: mobs slow down while you act during your turn, and you must defend yourself during theirs. Commands: /turnbasedmoves. | 26.3, 26.4 |
| [Walking Shapes Challenge](walking-shapes-challenge/) | Follow a changing movement pattern shown on screen, such as walking forward, circling, or jumping, to earn bonuses and avoid penalties. Commands: /walkingshapes. | 26.3, 26.4 |
| [Broken Blocks Become Bubbles](broken-blocks-become-puddles/) | Breaking some blocks releases rising bubbles; touch a bubble to float upward, but hostile mobs can ride bubbles too. Commands: /blockbubbles. | 26.3, 26.4 |
| [Mob Football Challenge](mob-football-challenge/) | Attacks knock a glowing ball around; hit the ball into hostile mobs to damage them, and keep it away from goals where mobs score against you. Commands: /mobfootball. | 26.3, 26.4 |
| [Collected Colors Power Attacks](color-mixing-weapons/) | Breaking differently colored blocks collects color charges; combine colors, then release them to trigger a different attack. Commands: /collectedcolors. | 26.3, 26.4 |
| [Mobs Steal Your Movement](mobs-steal-your-jump/) | Hostile mobs that hit you steal some of your speed and jump strength; defeat those mobs or land a charged hit to take it back. Commands: /mobstealmovement. | 26.3, 26.4 |
| [Mobs Lay Puzzle Tiles](mobs-lay-puzzle-tiles/) | Hostile mobs lay marked tiles around you; step on every tile of a pattern before time runs out to clear it, or the pattern erupts. Commands: /mobpuzzle. | 26.3, 26.4 |
| [Animals Follow You in a Train](walking-builds-a-train/) | Walking near animals adds them to a growing train behind you; the train powers you up, but sharp turns and hostile attacks break it apart. Commands: /animaltrain. | 26.3, 26.4 |
| [Momentum Mining Challenge](momentum-mining-challenge/) | Running builds momentum that makes mining and attacks faster; stopping suddenly releases the leftover momentum as a gust. Commands: /momentummining. | 26.3, 26.4 |
| [Mobs Claim Territory](mobs-hold-territory/) | Hostile mobs plant flags and claim areas; stand inside a claimed area to recapture it and gain a temporary power boost. Commands: /mobterritory. | 26.3, 26.4 |
| [Catch and Return Projectiles](projectile-recycling-challenge/) | Sneaking just as a hostile projectile reaches you catches it; your next attack fires all caught projectiles back at mobs. Commands: /catchprojectiles. | 26.3, 26.4 |
| [Mobs Follow a Leader](mob-conga-line/) | Hostile mobs gather behind a marked leader and split its speed; defeat the leader to scatter the group before a new leader takes over. Commands: /mobleaders. | 26.3, 26.4 |
| [Breath Gust Challenge](breath-gust-challenge/) | Your breath builds while you stand still; press sneak to blow a gust that pushes hostile mobs away, but sneaking for too long leaves you out of breath. Commands: /breathgust. | 26.3, 26.4 |
| [Mobs Show Their Weakness](mobs-show-their-weakness/) | Each hostile mob displays a required counter move, such as attacking from behind or jumping nearby; perform it to stagger the mob. Commands: /mobweakness. | 26.3, 26.4 |
| [Every Third Action Changes](every-third-action-explodes/) | Every third action of the same kind triggers a special effect: the third mined block breaks nearby blocks, the third hit launches a wave, and repeated jumps launch you higher. Commands: /thirdaction. | 26.3, 26.4 |
| [Ground Painting Battle](ground-painting-battle/) | Walking paints natural ground in your color while hostile mobs paint it in theirs; your paint speeds you up, and mob paint empowers nearby mobs. Commands: /groundpainting. | 26.3, 26.4 |
| [Ring Race Survival](ring-race-challenge/) | Fly or run through a chain of floating rings before each one expires; completed chains reward you, and missed rings make nearby hostile mobs faster. Commands: /ringrace. | 26.3, 26.4 |
| [Mobs Race to Collect Blocks](mobs-race-for-blocks/) | Mobs and you race to collect glowing supply points; collect one to gain supplies and speed, or let a mob take it and become stronger. Commands: /mobblockrace. | 26.3, 26.4 |
| [World Tilt Challenge](world-tilts-challenge/) | The world periodically tilts in a warned direction, sliding you, mobs, and items along; anchor yourself by sneaking or standing against a wall. Commands: /worldtilt. | 26.3, 26.4 |
| [Eating Food Creates Weather Clouds](food-weather-clouds/) | Each kind of food creates a small weather cloud where you eat it: fish bring icy clouds, fruit brings healing rain, and meat brings lightning. Commands: /foodweather. | 26.3, 26.4 |

## Older mods and experiments

| Folder | What it is |
|---|---|
| [chaos-tools](chaos-tools/) | Chaos Tools: custom enchantments (Debt, Diet, Permit, Consequence) for Minecraft 26.2, server-authoritative |
| [mob-hp-tags](mob-hp-tags/) | Mob Health Tags: shows a health name tag on every mob (README only, source not included) |
| [modder-mods](modder-mods/) | Placeholder README from the old modder-mods repo (the econ pack zip is not included) |
| [OBS Studio Control](obs-control/) | Control OBS Studio from the game: record, stream, switch scenes and clip the last 2 minutes with one key. Auto-clips deaths, totem pops, advancements, kills and close calls. Includes a 9:16 Shorts frame. | 26.3, 26.4 |
| [Holiday Gift Boxes](holiday-gift-boxes/) | Festive client-side gift wrap for any server: loaded chests, trapped chests, ender chests, barrels and shulker boxes get 3D ribbons and top bows in Classic Red/Gold, Pine Green/Silver, Icy Blue/White or Rainbow colors, with optional sparkles when a container opens. Commands: /holidaygifts. Client-only. | 26.3, 26.4 |

Binary files (jars, zips, gradle-wrapper.jar) from these old repos could not be copied through the GitHub connector and are not here.

## License

MIT, see [LICENSE](LICENSE).
