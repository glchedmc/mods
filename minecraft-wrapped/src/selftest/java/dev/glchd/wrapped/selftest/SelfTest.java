package dev.glchd.wrapped.selftest;

import dev.glchd.wrapped.core.DataAggregator;
import dev.glchd.wrapped.core.Instance;
import dev.glchd.wrapped.core.MinecraftScanner;
import dev.glchd.wrapped.core.WrappedData;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Plain-Java test of the scanner and aggregator on fake launcher folders (no Minecraft needed). */
public final class SelfTest {
	static final ZoneId Z = ZoneId.of("America/New_York");
	static int pass, fail;

	public static void main(String[] args) throws Exception {
		Path tmp = Files.createTempDirectory("wrapped-selftest");
		Path home = tmp.resolve("home");
		build(home);

		DataAggregator.LOG_CHAR_CAP = 1L << 20; // 1 MB cap so the giant-log test is quick
		MinecraftScanner.Options o = new MinecraftScanner.Options();
		o.home = home;
		o.env = Map.of();
		o.systemDirs = false;
		o.deepScan = true;
		MinecraftScanner.Progress p = new MinecraftScanner.Progress();
		long t0 = System.currentTimeMillis();
		List<Instance> found = new MinecraftScanner().scan(o, p);
		long t1 = System.currentTimeMillis();
		for (Instance i : found) {
			System.out.println("  found: " + i.launcher + " | " + i.name + " | " + home.relativize(i.dir));
		}
		Set<String> launchers = found.stream().map(i -> i.launcher).collect(Collectors.toCollection(TreeSet::new));
		check("6 instances found (symlink + cycle deduped, non-MC folder ignored)", found.size() == 6, found.size());
		check("launchers", launchers.equals(new TreeSet<>(List.of("Official", "Saturn", "CurseForge", "Modrinth", "Custom Folder", "Lunar"))), launchers);
		check("CurseForge name from minecraftinstance.json", found.stream().anyMatch(i -> i.name.equals("All The Mods 10")), "");
		check("Saturn instance under 'Saturn Client/instances'", found.stream().anyMatch(i -> i.launcher.equals("Saturn") && i.dir.toString().contains("Saturn Client")), "");
		check("progress counted folders", p.dirs.get() > 10, p.dirs.get());

		DataAggregator agg = new DataAggregator(Z, p);
		DataAggregator.RawData raw = agg.collect(found);
		long t2 = System.currentTimeMillis();
		System.out.println("  years: " + raw.years + "  skipped files: " + raw.skippedFiles + "  files parsed: " + p.files.get());
		check("years found", raw.years.containsAll(List.of(2024, 2025, 2026)), raw.years);

		WrappedData all = agg.summarize(raw, 0);
		WrappedData y26 = agg.summarize(raw, 2026);
		WrappedData y25 = agg.summarize(raw, 2025);
		dump("ALL TIME", all);
		dump("2026", y26);

		check("worlds deduped (copy in Saturn counted once) + broken + old", all.worldsPlayed == 3, all.worldsPlayed);
		check("level.dat days (Time/24000)", y26.topWorlds.size() == 1 && y26.topWorlds.get(0).days() == 50 && y26.topWorlds.get(0).version().equals("26.3"), y26.topWorlds);
		check("corrupted level.dat did not crash, world still counted", all.topWorlds.stream().anyMatch(w -> w.name().equals("Broken")), "");
		check("sessions all time", all.sessions == 8, all.sessions);
		check("sessions 2026", y26.sessions == 6, y26.sessions);
		check("log minutes 2026 = 345", Math.abs(y26.hoursLogs * 60 - 345) < 0.01, y26.hoursLogs * 60);
		check("midnight-crossing log = 90 min (2025)", Math.abs(y25.hoursLogs * 60 - 90) < 0.01, y25.hoursLogs * 60);
		check("giant log capped (all-time log minutes = 345 + 90 + 0)", Math.abs(all.hoursLogs * 60 - 435) < 0.01, all.hoursLogs * 60);
		check("stats hours 2026 = 10 (deduped)", Math.abs(y26.hoursStats - 10) < 0.001, y26.hoursStats);
		check("hours = max(stats, logs)", Math.abs(y26.hours - 10) < 0.001, y26.hours);
		check("streak 2026 = 3", y26.longestStreak == 3, y26.longestStreak);
		check("active days 2026 = 6", y26.activeDays == 6, y26.activeDays);
		check("deaths 2026 = 5, all = 6 (old-format stats)", y26.deaths == 5 && all.deaths == 6, y26.deaths + "/" + all.deaths);
		check("blocks mined", y26.blocksMined == 812 && all.blocksMined == 912, y26.blocksMined + "/" + all.blocksMined);
		check("top block", y26.topMined.get(0).name().equals("Stone") && all.topMined.get(0).value() == 600, all.topMined);
		check("top mob", y26.topKilled.get(0).name().equals("Zombie") && all.topKilled.get(0).value() == 23, all.topKilled);
		check("mob kills", y26.mobKills == 40, y26.mobKills);
		check("distance 2026 = 18 km", Math.abs(y26.totalKm - 18) < 0.001, y26.totalKm);
		check("elytra biggest", y26.distanceKm.keySet().iterator().next().equals("Elytra"), y26.distanceKm);
		check("server joined from log", y26.serversJoined.size() == 1 && y26.serversJoined.get(0).name().equals("play.donutsmp.net"), y26.serversJoined);
		check("version from log", y26.versions.contains("26.3"), y26.versions);
		check("saved servers (servers.dat)", all.savedServers.size() == 1 && all.savedServers.get(0).contains("donutsmp.net"), all.savedServers);
		check("advancements (recipes + unfinished excluded, copy deduped)", y26.advancements == 2, y26.advancements);
		check("rarest advancement", y26.rarestAdvancement.equals("Adventuring Time"), y26.rarestAdvancement);
		check("first advancement", y26.firstAdvancement.equals("Mine Stone"), y26.firstAdvancement);
		check("screenshots deduped (same name+size)", all.screenshots == 3, all.screenshots);
		check("screenshots 2026", y26.screenshots == 2, y26.screenshots);
		check("unique mods (fabric.mod.json + mods.toml + filename)", all.uniqueMods == 5, all.uniqueMods);
		check("top mod Sodium in 2 instances", all.topMods.get(0).name().equals("Sodium") && all.topMods.get(0).value() == 2, all.topMods);
		check("mods.toml display name", all.topMods.stream().anyMatch(e -> e.name().equals("Create")), all.topMods);
		check("filename fallback mod", all.topMods.stream().anyMatch(e -> e.name().equals("journeymap")), all.topMods);
		check("peak hour 2026 = 10 AM", y26.peakHour == 10, y26.peakHour);
		check("month chart has April", y26.monthMinutes[3] > 0 && y26.monthMinutes[0] == 0, java.util.Arrays.toString(y26.monthMinutes));
		check("archetype set", !y26.archetype.isEmpty() && !y26.archetypeReason.isEmpty(), y26.archetype);
		check("launcher breakdown has Saturn", y26.launcherInfo.stream().anyMatch(l -> l.name().equals("Saturn") && l.sessions() == 1), y26.launcherInfo);
		check("2025 filter: 1 session, old world", y25.sessions == 1 && y25.worldsPlayed == 1 && y25.deaths == 1, y25.sessions + "/" + y25.worldsPlayed + "/" + y25.deaths);
		WrappedData empty = agg.summarize(new DataAggregator.RawData(), 2026);
		check("empty data does not crash", empty.empty(), "");

		// rescan with deep scan off: known roots + Lunar only (custom folder needs the deep scan)
		o.deepScan = false;
		List<Instance> quick = new MinecraftScanner().scan(o, new MinecraftScanner.Progress());
		check("quick scan (no deep) skips custom folder", quick.size() == 5, quick.size());
		o.extraFolders = List.of(home.resolve("Games"));
		List<Instance> extra = new MinecraftScanner().scan(o, new MinecraftScanner.Progress());
		check("extra folder finds custom", extra.size() == 6, extra.size());

		System.out.println("  timings: scan " + (t1 - t0) + " ms, collect " + (t2 - t1) + " ms");
		System.out.println("RESULT: " + pass + " passed, " + fail + " failed");
		deleteTree(tmp);
		System.exit(fail == 0 ? 0 : 1);
	}

	static void dump(String label, WrappedData d) {
		System.out.printf("  [%s] hours=%.2f (stats %.2f, logs %.2f) sessions=%d days=%d streak=%d peak=%s %s worlds=%d mined=%d kills=%d km=%.1f adv=%d shots=%d mods=%d archetype=%s - %s%n",
			label, d.hours, d.hoursStats, d.hoursLogs, d.sessions, d.activeDays, d.longestStreak, DataAggregator.hourLabel(d.peakHour), d.peakDay,
			d.worldsPlayed, d.blocksMined, d.mobKills, d.totalKm, d.advancements, d.screenshots, d.uniqueMods, d.archetype, d.archetypeReason);
	}

	static void check(String name, boolean ok, Object got) {
		if (ok) {
			pass++;
			System.out.println("PASS " + name);
		} else {
			fail++;
			System.out.println("FAIL " + name + "  (got " + got + ")");
		}
	}

	// ------------------------------------------------------------------------------------------ fixture
	static long ms(int y, int mo, int d, int h) {
		return LocalDateTime.of(y, mo, d, h, 0).atZone(Z).toInstant().toEpochMilli();
	}

	static void build(Path home) throws IOException {
		Path as = home.resolve("Library/Application Support");
		// Official
		Path off = as.resolve("minecraft");
		write(off.resolve("launcher_profiles.json"), "{}");
		write(off.resolve("options.txt"), "version:1");
		Path w = off.resolve("saves/Survival World");
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("LevelName", "Survival World");
		data.put("LastPlayed", ms(2026, 5, 10, 12));
		data.put("GameType", 0);
		data.put("hardcore", (byte) 0);
		data.put("Time", 24000L * 50 + 100);
		data.put("Version", Map.of("Name", "26.3", "Id", 5000));
		data.put("DataPacks", Map.of("Enabled", List.of("vanilla")));
		writeNbt(w.resolve("level.dat"), Map.of("Data", data), true);
		write(w.resolve("stats/1234.json"), """
			{"stats":{"minecraft:custom":{"minecraft:play_time":720000,"minecraft:deaths":5,"minecraft:mob_kills":40,"minecraft:jump":1000,
			"minecraft:walk_one_cm":500000,"minecraft:sprint_one_cm":300000,"minecraft:aviate_one_cm":1000000,"minecraft:fall_one_cm":99999999},
			"minecraft:mined":{"minecraft:stone":500,"minecraft:deepslate":300,"minecraft:diamond_ore":12},
			"minecraft:killed":{"minecraft:zombie":20,"minecraft:skeleton":15,"minecraft:creeper":5},
			"minecraft:crafted":{"minecraft:torch":64}},"DataVersion":5000}""");
		write(w.resolve("advancements/1234.json"), """
			{"minecraft:story/mine_stone":{"criteria":{"get_stone":"2026-05-01 10:00:00 -0400"},"done":true},
			"minecraft:recipes/misc/torch":{"criteria":{"x":"2026-05-01 10:00:00 -0400"},"done":true},
			"minecraft:adventure/adventuring_time":{"criteria":{"a":"2026-06-01 10:00:00 -0400","b":"2026-06-02 11:00:00 -0400"},"done":true},
			"minecraft:story/smelt_iron":{"criteria":{},"done":false},"DataVersion":5000}""");
		Path broken = off.resolve("saves/Broken/level.dat");
		write(broken, "this is not nbt at all \u0000\u0001\u0002");
		Files.setLastModifiedTime(broken, FileTime.fromMillis(ms(2024, 6, 1, 12)));
		writeGz(off.resolve("logs/2026-04-12-1.log.gz"), log("10:00:00", "12:30:00",
			"[10:00:01] [main/INFO]: Loading Minecraft 26.3 with Fabric Loader 0.20.1",
			"[10:05:00] [Render thread/INFO]: Connecting to play.donutsmp.net, 25565"));
		write(off.resolve("logs/2025-07-01-1.log"), log("23:30:00", "01:00:00", "[23:59:00] [Render thread/INFO]: midnight", "[00:30:00] [Render thread/INFO]: after"));
		Path latest = off.resolve("logs/latest.log");
		write(latest, log("14:00:00", "15:00:00"));
		Files.setLastModifiedTime(latest, FileTime.fromMillis(ms(2026, 4, 13, 15)));
		write(off.resolve("logs/debug.log"), log("14:00:00", "15:00:00"));
		// giant log: 2 MB, capped at 1 MB in this test
		StringBuilder big = new StringBuilder("[08:00:00] [main/INFO]: start\n");
		String filler = "[08:00:30] [Render thread/INFO]: " + "x".repeat(200) + "\n";
		while (big.length() < 2_000_000) {
			big.append(filler);
		}
		big.append("[20:00:00] [main/INFO]: never reached\n");
		write(off.resolve("logs/2024-01-01-1.log"), big.toString());
		writeBytes(off.resolve("screenshots/2026-04-12_10.15.30.png"), new byte[] {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3});
		writeBytes(off.resolve("screenshots/2025-07-01_23.40.00.png"), new byte[] {(byte) 0x89, 'P', 'N', 'G', 9});
		fabricJar(off.resolve("mods/sodium-fabric-0.8.jar"), "sodium", "Sodium");
		fabricJar(off.resolve("mods/fabric-api-0.166.jar"), "fabric-api", "Fabric API");
		writeBytes(off.resolve("mods/journeymap-26.3-6.0.jar"), new byte[] {1, 2, 3}); // not a real zip: filename fallback
		Map<String, Object> srv = new LinkedHashMap<>();
		srv.put("servers", List.of(Map.of("name", "Donut", "ip", "donutsmp.net")));
		writeNbt(off.resolve("servers.dat"), srv, false);

		// Saturn (GLCHD's launcher): ~/Library/Application Support/Saturn Client/instances/<id>
		Path sat = as.resolve("Saturn Client");
		write(sat.resolve("settings.json"), "{}");
		Path si = sat.resolve("instances/abc123");
		write(si.resolve("options.txt"), "version:1");
		fabricJar(si.resolve("mods/sodium-0.8.jar"), "sodium", "Sodium");
		fabricJar(si.resolve("mods/entity-esp-1.0.jar"), "entity_esp", "Entity ESP");
		copyTree(w, si.resolve("saves/Copy World"));
		write(si.resolve("logs/2026-04-14-1.log"), log("16:00:00", "16:30:00"));

		// CurseForge
		Path cf = home.resolve("Documents/curseforge/minecraft/Instances/All The Mods");
		write(cf.resolve("minecraftinstance.json"), "{\"name\":\"All The Mods 10\",\"gameVersion\":\"1.21.1\"}");
		write(cf.resolve("options.txt"), "x");
		tomlJar(cf.resolve("mods/create-1.21.1-6.0.jar"), "create", "Create");
		writeGz(cf.resolve("logs/2026-03-01-1.log.gz"), log("10:00:00", "10:45:00"));
		writeBytes(cf.resolve("screenshots/2026-04-12_10.15.30.png"), new byte[] {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3});

		// Modrinth App
		Path mr = as.resolve("ModrinthApp/profiles/Fabulously Optimized");
		write(mr.resolve("logs/2026-08-20-1.log"), log("18:00:00", "18:20:00"));
		writeBytes(mr.resolve("screenshots/2026-08-20_18.00.00.png"), new byte[] {(byte) 0x89, 'P', 'N', 'G', 7, 7});

		// custom folder found by the deep scan, with pre-1.13 stats
		Path cu = home.resolve("Games/My Old MC");
		write(cu.resolve("options.txt"), "x");
		Map<String, Object> od = new LinkedHashMap<>();
		od.put("LevelName", "Old");
		od.put("LastPlayed", ms(2025, 3, 3, 12));
		od.put("GameType", 1);
		writeNbt(cu.resolve("saves/Old/level.dat"), Map.of("Data", od), true);
		write(cu.resolve("saves/Old/stats/old.json"), "{\"stat.playOneMinute\":36000,\"stat.mineBlock.minecraft.stone\":100,\"stat.killEntity.Zombie\":3,\"stat.deaths\":1}");

		// another game with saves/ and screenshots/ but nothing Minecraft: must be ignored
		write(home.resolve("Games/OtherGame/saves/slot1.sav"), "x");
		write(home.resolve("Games/OtherGame/screenshots/foo.png"), "x");

		// Lunar keeps game logs in ~/.lunarclient/logs/game
		Path lunar = home.resolve(".lunarclient/logs/game/2026-02-02_game.log");
		write(lunar, log("09:00:00", "09:40:00"));
		Files.setLastModifiedTime(lunar, FileTime.fromMillis(ms(2026, 2, 2, 10)));

		// symlink to the official folder, and a symlink cycle
		Files.createDirectories(home.resolve("Desktop"));
		Files.createSymbolicLink(home.resolve("Desktop/mc-link"), off);
		Files.createSymbolicLink(home.resolve("Documents/loop"), home.resolve("Documents"));
	}

	static String log(String start, String end, String... middle) {
		StringBuilder sb = new StringBuilder("[" + start + "] [main/INFO]: Setting user: Player\n");
		for (String m : middle) {
			sb.append(m).append('\n');
		}
		sb.append("[" + end + "] [Render thread/INFO]: Stopping!\n");
		return sb.toString();
	}

	static void write(Path p, String s) throws IOException {
		writeBytes(p, s.getBytes(StandardCharsets.UTF_8));
	}

	static void writeBytes(Path p, byte[] b) throws IOException {
		Files.createDirectories(p.getParent());
		Files.write(p, b);
	}

	static void writeGz(Path p, String s) throws IOException {
		Files.createDirectories(p.getParent());
		try (OutputStream os = new GZIPOutputStream(Files.newOutputStream(p))) {
			os.write(s.getBytes(StandardCharsets.UTF_8));
		}
	}

	static void fabricJar(Path p, String id, String name) throws IOException {
		zip(p, "fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"version\":\"1\"}");
	}

	static void tomlJar(Path p, String id, String name) throws IOException {
		zip(p, "META-INF/mods.toml", "modLoader=\"javafml\"\n[[mods]]\nmodId=\"" + id + "\"\ndisplayName=\"" + name + "\"\n");
	}

	static void zip(Path p, String entry, String content) throws IOException {
		Files.createDirectories(p.getParent());
		try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(p))) {
			z.putNextEntry(new ZipEntry(entry));
			z.write(content.getBytes(StandardCharsets.UTF_8));
			z.closeEntry();
		}
	}

	static void copyTree(Path from, Path to) throws IOException {
		List<Path> all = new ArrayList<>();
		try (var s = Files.walk(from)) {
			s.forEach(all::add);
		}
		for (Path src : all) {
			Path dst = to.resolve(from.relativize(src).toString());
			if (Files.isDirectory(src)) {
				Files.createDirectories(dst);
			} else {
				Files.createDirectories(dst.getParent());
				Files.copy(src, dst);
				Files.setLastModifiedTime(dst, Files.getLastModifiedTime(src));
			}
		}
	}

	static void deleteTree(Path p) throws IOException {
		List<Path> all = new ArrayList<>();
		try (var s = Files.walk(p)) {
			s.forEach(all::add);
		}
		all.sort(Comparator.reverseOrder());
		for (Path x : all) {
			Files.deleteIfExists(x);
		}
	}

	// ------------------------------------------------------------------------------------------ tiny NBT writer
	static void writeNbt(Path p, Map<String, Object> root, boolean gzip) throws IOException {
		ByteArrayOutputStream bos = new ByteArrayOutputStream();
		DataOutputStream out = new DataOutputStream(bos);
		out.writeByte(10);
		out.writeUTF("");
		compound(out, root);
		byte[] b = bos.toByteArray();
		Files.createDirectories(p.getParent());
		if (gzip) {
			try (OutputStream os = new GZIPOutputStream(Files.newOutputStream(p))) {
				os.write(b);
			}
		} else {
			Files.write(p, b);
		}
	}

	static void compound(DataOutputStream out, Map<String, Object> m) throws IOException {
		for (Map.Entry<String, Object> e : new HashMap<>(m).entrySet()) {
			out.writeByte(type(e.getValue()));
			out.writeUTF(e.getKey());
			payload(out, e.getValue());
		}
		out.writeByte(0);
	}

	static int type(Object v) {
		if (v instanceof Byte) return 1;
		if (v instanceof Integer) return 3;
		if (v instanceof Long) return 4;
		if (v instanceof String) return 8;
		if (v instanceof List) return 9;
		if (v instanceof Map) return 10;
		throw new IllegalArgumentException(String.valueOf(v));
	}

	@SuppressWarnings("unchecked")
	static void payload(DataOutputStream out, Object v) throws IOException {
		if (v instanceof Byte b) out.writeByte(b);
		else if (v instanceof Integer i) out.writeInt(i);
		else if (v instanceof Long l) out.writeLong(l);
		else if (v instanceof String s) out.writeUTF(s);
		else if (v instanceof List<?> l) {
			out.writeByte(l.isEmpty() ? 0 : type(l.get(0)));
			out.writeInt(l.size());
			for (Object o : l) payload(out, o);
		} else if (v instanceof Map<?, ?> m) compound(out, (Map<String, Object>) m);
	}
}
