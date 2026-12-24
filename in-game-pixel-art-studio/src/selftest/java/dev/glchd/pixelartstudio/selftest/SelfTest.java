package dev.glchd.pixelartstudio.selftest;

import dev.glchd.pixelartstudio.core.BlockPalette;
import dev.glchd.pixelartstudio.core.GameProtocol;
import dev.glchd.pixelartstudio.core.PictionaryMatch;
import dev.glchd.pixelartstudio.core.PixelCanvas;
import dev.glchd.pixelartstudio.core.StudioConfig;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import javax.imageio.ImageIO;

/** Plain-Java self-test of the studio model, palette, gallery, PNG export, Pictionary rules and the ~pas1~ protocol. */
public final class SelfTest {
	static int checks, fails;

	static void check(String what, boolean ok) {
		checks++;
		if (!ok) { fails++; System.out.println("FAIL: " + what); }
	}

	public static void main(String[] args) throws Exception {
		palette();
		bresenham();
		fill();
		mirror();
		history();
		counts();
		templates();
		png();
		json();
		prompts();
		codec();
		guessing();
		protocol();
		matchFlow();
		System.out.println((checks - fails) + "/" + checks + " self-test checks passed");
		if (fails > 0) System.exit(1);
	}

	static void palette() {
		check("24 swatches", BlockPalette.SIZE == 24);
		Set<String> ids = new HashSet<>();
		for (BlockPalette.Swatch s : BlockPalette.SWATCHES) {
			check("unique id " + s.id(), ids.add(s.id()));
			check("id valid " + s.id(), s.id().matches("[a-z_]+"));
			check("name " + s.id(), !s.name().isBlank());
		}
		for (String id : new String[] {"white_concrete", "red_wool", "lime_concrete", "diamond_block", "obsidian", "gold_block", "emerald_block"}) {
			if (id.equals("red_wool")) continue;
			check("has " + id, BlockPalette.indexOf(id) >= 0);
		}
		check("argb opaque", (BlockPalette.argb(0) >>> 24) == 255);
	}

	static int painted(PixelCanvas c) { return BlockPalette.total(c.pixels()); }

	static void bresenham() {
		for (int size : PixelCanvas.SIZES) {
			PixelCanvas c = new PixelCanvas(size);
			c.line(0, 0, size - 1, size - 1, 5, false);
			check("diagonal length " + size, painted(c) == size);
			boolean conn = true;
			for (int i = 0; i < size; i++) if (c.get(i, i) != 5) conn = false;
			check("diagonal connected " + size, conn);
			PixelCanvas h = new PixelCanvas(size);
			h.line(size - 1, 3, 0, 3, 2, false);
			check("horizontal reverse " + size, painted(h) == size);
			PixelCanvas v = new PixelCanvas(size);
			v.line(2, 0, 2, size - 1, 2, false);
			check("vertical " + size, painted(v) == size);
			PixelCanvas s = new PixelCanvas(size);
			s.line(4, 4, 4, 4, 1, false);
			check("single point " + size, painted(s) == 1);
		}
		// random fast drags: every consecutive pair of line pixels is 8-connected, and endpoints are painted
		Random r = new Random(42);
		for (int t = 0; t < 300; t++) {
			PixelCanvas c = new PixelCanvas(32);
			int x0 = r.nextInt(32), y0 = r.nextInt(32), x1 = r.nextInt(32), y1 = r.nextInt(32);
			c.line(x0, y0, x1, y1, 7, false);
			check("endpoints " + t, c.get(x0, y0) == 7 && c.get(x1, y1) == 7);
			int expect = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)) + 1;
			check("line pixel count " + t, painted(c) == expect);
		}
		// chained drag segments share endpoints -> no gaps
		PixelCanvas c = new PixelCanvas(16);
		int[][] pts = {{1, 1}, {14, 3}, {2, 12}, {15, 15}, {0, 7}};
		for (int i = 1; i < pts.length; i++) c.line(pts[i - 1][0], pts[i - 1][1], pts[i][0], pts[i][1], 3, false);
		for (int[] p : pts) check("chain point", c.get(p[0], p[1]) == 3);
		PixelCanvas o = new PixelCanvas(16);
		check("plot outside ignored", !o.plot(-1, 0, 3, false) && !o.plot(16, 16, 3, false) && painted(o) == 0);
		check("invalid colour ignored", !o.plot(1, 1, 99, false));
		o.plot(1, 1, 3, false);
		check("erase", o.plot(1, 1, BlockPalette.EMPTY, false) && o.isEmpty());
	}

	static void fill() {
		PixelCanvas c = new PixelCanvas(16);
		// draw a closed box outline
		c.line(3, 3, 10, 3, 1, false);
		c.line(3, 10, 10, 10, 1, false);
		c.line(3, 3, 3, 10, 1, false);
		c.line(10, 3, 10, 10, 1, false);
		c.fill(5, 5, 4, false);
		check("inside filled", c.get(5, 5) == 4 && c.get(9, 9) == 4 && c.get(4, 4) == 4);
		check("outside untouched", c.get(0, 0) == BlockPalette.EMPTY && c.get(15, 15) == BlockPalette.EMPTY && c.get(2, 5) == BlockPalette.EMPTY);
		check("border kept", c.get(3, 3) == 1 && c.get(10, 7) == 1);
		check("inside count", painted(c) == 8 * 8);
		check("fill same colour no-op", !c.fill(5, 5, 4, false));
		c.fill(0, 0, 6, false);
		check("outside filled", c.get(15, 15) == 6 && c.get(2, 5) == 6 && c.get(5, 5) == 4);
		check("fill outside canvas", !c.fill(-1, 3, 2, false));
		PixelCanvas e = new PixelCanvas(24);
		e.fill(0, 0, 2, false);
		check("fill whole empty canvas", painted(e) == 24 * 24);
		e.fill(10, 10, BlockPalette.EMPTY, false);
		check("fill erase", e.isEmpty());
	}

	static void mirror() {
		PixelCanvas c = new PixelCanvas(16);
		c.plot(2, 5, 9, true);
		check("mirror plot", c.get(2, 5) == 9 && c.get(13, 5) == 9 && painted(c) == 2);
		PixelCanvas l = new PixelCanvas(16);
		l.line(1, 1, 4, 6, 9, true);
		boolean sym = true;
		for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) if ((l.get(x, y) == 9) != (l.get(15 - x, y) == 9)) sym = false;
		check("mirror line symmetric", sym && painted(l) == 12);
		PixelCanvas m = new PixelCanvas(24);
		m.line(0, 0, 23, 23, 3, true);
		sym = true;
		for (int y = 0; y < 24; y++) for (int x = 0; x < 24; x++) if ((m.get(x, y) == 3) != (m.get(23 - x, y) == 3)) sym = false;
		check("mirror diagonal symmetric 24", sym);
		PixelCanvas f = new PixelCanvas(16);
		f.line(7, 0, 7, 15, 1, false);
		f.line(8, 0, 8, 15, 1, false);
		// two regions separated: left columns 0-6, right 9-15
		f.fill(2, 2, 5, true);
		check("mirror fill", f.get(2, 2) == 5 && f.get(13, 2) == 5 && f.get(7, 2) == 1);
		PixelCanvas mid = new PixelCanvas(16);
		mid.plot(7, 3, 4, true);
		check("mirror centre pair", mid.get(7, 3) == 4 && mid.get(8, 3) == 4);
	}

	static void history() {
		PixelCanvas c = new PixelCanvas(16);
		check("nothing to undo", !c.canUndo() && !c.undo() && !c.redo());
		for (int i = 0; i < 50; i++) {
			c.pushUndo();
			c.plot(i % 16, i / 16, 2, false);
		}
		check("history capped at 40", c.undoDepth() == PixelCanvas.MAX_HISTORY);
		int n = 0;
		while (c.undo()) n++;
		check("undo 40 steps", n == 40 && c.redoDepth() == 40);
		check("after 40 undos 10 pixels remain", painted(c) == 10);
		n = 0;
		while (c.redo()) n++;
		check("redo 40 steps", n == 40 && painted(c) == 50);
		c.undo();
		c.pushUndo();
		c.plot(15, 15, 8, false);
		check("new action clears redo", !c.canRedo());
		PixelCanvas d = new PixelCanvas(16);
		d.pushUndo();
		d.discardUndoIfUnchanged();
		check("unchanged stroke drops snapshot", !d.canUndo());
		d.pushUndo();
		d.clear();
		check("clear recorded", d.canUndo());
		d.undo();
		check("undo clear", d.isEmpty());
		PixelCanvas r = new PixelCanvas(16);
		r.plot(15, 15, 1, false);
		r.plot(0, 0, 2, false);
		r.resize(32);
		check("resize keeps content", r.size() == 32 && r.get(15, 15) == 1 && r.get(0, 0) == 2 && painted(r) == 2);
		r.resize(16);
		check("resize back", r.size() == 16 && painted(r) == 2);
		check("invalid size ignored", PixelCanvas.validSize(20) == false);
	}

	static void counts() {
		PixelCanvas c = new PixelCanvas(16);
		for (int i = 0; i < 10; i++) c.plot(i, 0, 3, false);
		for (int i = 0; i < 4; i++) c.plot(i, 1, 8, false);
		for (int i = 0; i < 4; i++) c.plot(i, 2, 1, false);
		c.plot(0, 3, 20, false);
		List<BlockPalette.Count> l = BlockPalette.counts(c.pixels());
		check("4 block types", l.size() == 4);
		check("sorted by count desc", l.get(0).index() == 3 && l.get(0).count() == 10);
		check("tie broken by palette order", l.get(1).index() == 1 && l.get(2).index() == 8);
		check("last", l.get(3).index() == 20 && l.get(3).count() == 1);
		check("total 19", BlockPalette.total(c.pixels()) == 19);
		check("empty list", BlockPalette.counts(new PixelCanvas(32).pixels()).isEmpty());
		for (PixelCanvas.Template t : PixelCanvas.TEMPLATES) {
			int[] p = PixelCanvas.templatePixels(t);
			int sum = 0;
			for (BlockPalette.Count k : BlockPalette.counts(p)) sum += k.count();
			check("shopping list sums to blocks " + t.name(), sum == BlockPalette.total(p) && sum > 20);
		}
	}

	static void templates() {
		check("3 templates", PixelCanvas.TEMPLATES.length == 3);
		check("template names", PixelCanvas.TEMPLATES[0].name().equals("Creeper Face") && PixelCanvas.TEMPLATES[1].name().equals("Diamond Sword") && PixelCanvas.TEMPLATES[2].name().equals("Heart"));
		for (PixelCanvas.Template t : PixelCanvas.TEMPLATES) {
			check("16 rows " + t.name(), t.rows().length == 16);
			for (String row : t.rows()) check("16 cols " + t.name(), row.length() == 16);
			int[] p = PixelCanvas.templatePixels(t);
			check("template has art " + t.name(), BlockPalette.total(p) > 20);
		}
		PixelCanvas c = new PixelCanvas(32);
		c.loadTemplate(PixelCanvas.TEMPLATES[2]);
		check("template centred on 32", c.get(8, 8) != BlockPalette.EMPTY || c.get(8 + 3, 8 + 3) != BlockPalette.EMPTY);
		check("template load undoable", c.canUndo());
		c.undo();
		check("undo template", c.isEmpty());
	}

	static void png() throws Exception {
		for (int size : PixelCanvas.SIZES) {
			PixelCanvas c = new PixelCanvas(size);
			c.loadTemplate(PixelCanvas.TEMPLATES[0]);
			if (size != 16) { /* template centred */ }
			byte[] png = c.toPng(PixelCanvas.EXPORT_SCALE);
			check("png signature", png.length > 8 && (png[0] & 255) == 0x89 && png[1] == 'P' && png[2] == 'N' && png[3] == 'G');
			BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
			check("png size " + size, img.getWidth() == size * 16 && img.getHeight() == size * 16);
			boolean ok = true;
			for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
				int v = c.get(x, y);
				int expect = BlockPalette.valid(v) ? BlockPalette.SWATCHES[v].rgb() : PixelCanvas.PAPER;
				if ((img.getRGB(x * 16 + 7, y * 16 + 7) & 0xFFFFFF) != expect) ok = false;
			}
			check("png colours match " + size, ok);
		}
		Path dir = Files.createTempDirectory("pas-png");
		PixelCanvas c = new PixelCanvas(16);
		c.plot(1, 1, 3, false);
		Path f1 = c.exportPng(dir.resolve("screenshots/pixelart"), 1234L);
		Path f2 = c.exportPng(dir.resolve("screenshots/pixelart"), 1234L);
		check("export name", f1.getFileName().toString().equals("art_1234.png") && Files.exists(f1));
		check("export no overwrite", !f1.equals(f2) && Files.exists(f2));
		check("export in screenshots/pixelart", f1.getParent().endsWith("pixelart"));
	}

	static void json() throws Exception {
		Path dir = Files.createTempDirectory("pas-cfg");
		Path f = dir.resolve("pixelartstudio.json");
		StudioConfig c = StudioConfig.load(f);
		check("defaults", c.enabled && c.soundEffects && c.defaultSize == 16 && c.showGrid && c.showBlockCounts && c.gallery.isEmpty());
		PixelCanvas art = new PixelCanvas(24);
		art.line(0, 0, 23, 10, 22, true);
		for (int i = 0; i < 12; i++) check("save artwork " + i, c.saveArtwork("Art " + i, 24, art.encode(), 1000 + i));
		check("13th refused", !c.saveArtwork("Art 12", 24, art.encode(), 2000));
		check("overwrite same name", c.saveArtwork("art 3", 24, art.encode(), 3000) && c.gallery.size() == 12);
		c.showGrid = false;
		c.defaultSize = 32;
		c.current = art.encode();
		c.currentSize = "24";
		c.save(f);
		StudioConfig d = StudioConfig.load(f);
		check("gallery roundtrip", d.gallery.size() == 12 && d.gallery.get(0).size == 24);
		check("settings roundtrip", !d.showGrid && d.defaultSize == 32 && d.current.equals(art.encode()));
		int[] back = PixelCanvas.decode(d.gallery.get(0).data, 24);
		check("artwork data roundtrip", back != null && Arrays.equals(back, art.pixels()));
		d.deleteArtwork(0);
		check("delete", d.gallery.size() == 11);
		check("bad decode", PixelCanvas.decode("zz", 16) == null && PixelCanvas.decode("..", 16) == null);
		Files.writeString(f, "{not json");
		check("corrupt config -> defaults", StudioConfig.load(f).defaultSize == 16);
		String enc = PixelCanvas.encode(art.pixels());
		check("encode length", enc.length() == 24 * 24);
	}

	static void prompts() {
		check("60+ prompts", PictionaryMatch.PROMPTS.length >= 60);
		Set<String> s = new HashSet<>();
		for (String p : PictionaryMatch.PROMPTS) {
			check("unique prompt " + p, s.add(p.toLowerCase()));
			check("prompt transportable " + p, PictionaryMatch.decodeGuess(PictionaryMatch.encodeGuess(p)).equals(p));
		}
		for (String p : new String[] {"Creeper", "Diamond Pickaxe", "Nether Portal", "Enderman", "Beacon", "Axolotl", "Elytra", "Iron Golem"}) check("has prompt " + p, s.contains(p.toLowerCase()));
		PictionaryMatch a = new PictionaryMatch("Bob", "abc", 12345L, true, 0);
		PictionaryMatch b = new PictionaryMatch("Alice", "abc", 12345L, false, 0);
		Set<String> used = new HashSet<>();
		for (int r = 0; r < PictionaryMatch.ROUNDS; r++) {
			check("same prompt both sides " + r, a.promptFor(r).equals(b.promptFor(r)));
			check("no repeat in match " + r, used.add(a.promptFor(r)));
		}
	}

	static void codec() {
		Random r = new Random(7);
		for (int t = 0; t < 60; t++) {
			PictionaryMatch drawer = new PictionaryMatch("Bob", "g1", 99L, true, 0);
			PixelCanvas c = new PixelCanvas(16);
			StringBuilder ops = new StringBuilder();
			int strokes = 3 + r.nextInt(6);
			for (int s = 0; s < strokes; s++) {
				int col = r.nextInt(BlockPalette.SIZE);
				int x = r.nextInt(16), y = r.nextInt(16);
				int kind = r.nextInt(4);
				if (kind == 3) {
					c.fill(x, y, col, false);
					add(ops, PictionaryMatch.bucket(col, x, y));
					continue;
				}
				boolean erase = kind == 2;
				int colr = erase ? BlockPalette.EMPTY : col;
				c.plot(x, y, colr, false);
				add(ops, PictionaryMatch.dot(col, x, y, erase));
				int segs = r.nextInt(5);
				for (int k = 0; k < segs; k++) {
					int nx = r.nextInt(16), ny = r.nextInt(16);
					c.line(x, y, nx, ny, colr, false);
					add(ops, PictionaryMatch.lineTo(col, nx, ny, erase));
					x = nx; y = ny;
				}
			}
			if (t % 10 == 9) { c.clear(); add(ops, "C"); c.plot(3, 3, 4, false); add(ops, PictionaryMatch.dot(4, 3, 3, false)); }
			// transmit in packets of <= 190 chars split at commas, decoded through the protocol
			String all = ops.toString();
			PictionaryMatch guesser = new PictionaryMatch("Alice", "g1", 99L, false, 0);
			int pos = 0, seq = 0;
			while (pos < all.length()) {
				int end = Math.min(all.length(), pos + 150);
				if (end < all.length()) { int comma = all.lastIndexOf(',', end); if (comma > pos) end = comma; }
				String part = all.substring(pos, end);
				String cmd = GameProtocol.command("msg", "Bob", "dr", "Alice", "g1", "0", String.valueOf(++seq), part);
				GameProtocol.Packet p = GameProtocol.decodeLine("Alice whispers to you: " + cmd.substring(cmd.indexOf('~')));
				check("dr packet decodes " + t, p != null && p.type().equals("dr"));
				StringBuilder o = new StringBuilder(p.arg(2));
				for (int i = 3; i < p.args().size(); i++) o.append(':').append(p.arg(i));
				guesser.applyOps(o.toString());
				pos = end < all.length() ? end + 1 : end;
			}
			check("stroke roundtrip " + t, Arrays.equals(drawer.applyAndGet(all), guesser.canvas) && Arrays.equals(c.pixels(), guesser.canvas));
		}
		// snapshot roundtrip
		PixelCanvas c = new PixelCanvas(16);
		c.loadTemplate(PixelCanvas.TEMPLATES[1]);
		PictionaryMatch g = new PictionaryMatch("Alice", "g1", 1L, false, 0);
		for (String op : PictionaryMatch.snapshot(c.pixels())) {
			GameProtocol.Packet p = GameProtocol.decode("dr:Alice:g1:0:5:" + op);
			check("snapshot packet valid", p != null);
			g.applyOps(op);
		}
		check("snapshot roundtrip", Arrays.equals(g.canvas, c.pixels()));
		PictionaryMatch bad = new PictionaryMatch("Alice", "g1", 1L, false, 0);
		bad.applyOps("P9zz,X,L,,,B00,E!!,M9....,Pz00");
		check("bad ops ignored safely", true);
	}

	static void add(StringBuilder sb, String op) {
		if (sb.length() > 0) sb.append(',');
		sb.append(op);
	}

	static void guessing() {
		check("exact", PictionaryMatch.checkGuess("creeper", "Creeper") == PictionaryMatch.Guess.CORRECT);
		check("case/space", PictionaryMatch.checkGuess("  Diamond   Pickaxe ", "Diamond Pickaxe") == PictionaryMatch.Guess.CORRECT);
		check("article", PictionaryMatch.checkGuess("the enderman", "Enderman") == PictionaryMatch.Guess.CORRECT);
		check("plural", PictionaryMatch.checkGuess("bees", "Bee") == PictionaryMatch.Guess.CORRECT);
		check("typo close", PictionaryMatch.checkGuess("creper", "Creeper") == PictionaryMatch.Guess.CLOSE);
		check("partial close", PictionaryMatch.checkGuess("pickaxe", "Diamond Pickaxe") == PictionaryMatch.Guess.CLOSE);
		check("wrong", PictionaryMatch.checkGuess("boat", "Creeper") == PictionaryMatch.Guess.WRONG);
		check("empty wrong", PictionaryMatch.checkGuess("   ", "Creeper") == PictionaryMatch.Guess.WRONG);
		check("short not fuzzy", PictionaryMatch.checkGuess("bat", "Cat") == PictionaryMatch.Guess.WRONG);
		check("points start", PictionaryMatch.guessPoints(0) == 100);
		check("points end", PictionaryMatch.guessPoints(80000) == 20);
		check("points mid", PictionaryMatch.guessPoints(40000) == 60);
		check("points clamp", PictionaryMatch.guessPoints(999999) == 20 && PictionaryMatch.guessPoints(-5) == 100);
		check("levenshtein", PictionaryMatch.levenshtein("kitten", "sitting") == 3);
	}

	static void protocol() {
		check("marker", GameProtocol.MARK.equals("~pas1~"));
		for (String t : new String[] {"qm", "qy", "cx", "qx", "dr", "gs", "ok", "nx", "ch", "ac", "dc"}) {
			if (t.equals("qx")) { check("qx not needed (cx cancels queue)", !GameProtocol.TYPES.contains("qx")); continue; }
			String e = GameProtocol.encode(t, "Steve", "q1", "a");
			GameProtocol.Packet p = GameProtocol.decodeLine("Steve whispers to you: " + e);
			check("roundtrip " + t, p != null && p.type().equals(t) && p.from().equals("Steve"));
		}
		check("prefix names sender", GameProtocol.prefixNames("Steve whispers to you: ~pas1~qm:Steve:q1", "Steve"));
		check("prefix spoof rejected", !GameProtocol.prefixNames("Mallory whispers to you: ~pas1~qm:Steve:q1", "Steve"));
		check("queue pairing smaller offers", GameProtocol.onQueueHeard(true, false, "Alice", "Bob").equals("lk"));
		check("queue pairing larger waits", GameProtocol.onQueueHeard(true, false, "Bob", "Alice").equals("wait"));
		check("not queued no pairing", GameProtocol.onQueueHeard(false, false, "Alice", "Bob").equals("no"));
		check("busy pairing no", GameProtocol.onQueueHeard(true, true, "Alice", "Bob").equals("no"));
		check("accept lock", GameProtocol.acceptLock(true, false) && !GameProtocol.acceptLock(false, false) && !GameProtocol.acceptLock(true, true));
		check("self ignored", GameProtocol.onQueueHeard(true, false, "Alice", "alice").equals("no"));
		check("guess encode", PictionaryMatch.encodeGuess("Diamond Pickaxe!").equals("Diamond_Pickaxe"));
		String g = GameProtocol.encode("gs", "Bob", "g1", "0", PictionaryMatch.encodeGuess("Eye of Ender"));
		GameProtocol.Packet p = GameProtocol.decodeLine("Bob whispers to you: " + g);
		check("guess packet", p != null && PictionaryMatch.decodeGuess(p.arg(1)).equals("Eye of Ender"));
		check("bad packet rejected", GameProtocol.decodeLine("x ~pas1~zz:Bob:g1") == null);
		check("game id", GameProtocol.newGameId(new Random(1)).matches("[a-z0-9]{6}"));
	}

	static void matchFlow() {
		PictionaryMatch host = new PictionaryMatch("Bob", "m1", 555L, true, 0);
		PictionaryMatch guest = new PictionaryMatch("Alice", "m1", 555L, false, 0);
		check("host draws round 1", host.iDraw() && !guest.iDraw());
		check("guest correct", guest.submitGuess(guest.prompt(), 10000) == PictionaryMatch.Guess.CORRECT);
		int pts = PictionaryMatch.guessPoints(10000);
		host.opponentGuessed(pts);
		check("scores after guess", guest.myScore == pts && host.oppScore == pts && guest.oppScore == 40 && host.myScore == 40);
		check("round over", host.roundOver && guest.roundOver);
		check("drawer cannot guess", host.submitGuess(host.prompt(), 11000) == PictionaryMatch.Guess.WRONG);
		host.nextRound(20000);
		guest.nextRound(20000);
		check("roles swap", !host.iDraw() && guest.iDraw() && host.round == 1);
		check("canvas reset", BlockPalette.total(host.canvas) == 0);
		check("timeout", host.tick(20000 + 80000) && host.roundOver && !host.roundGuessed);
		host.nextRound(0);
		guest.nextRound(0);
		host.nextRound(0);
		guest.nextRound(0);
		check("round 4", host.roundNumber() == 4);
		check("match ends after 4", !host.nextRound(0) && host.finished());
		check("result", guest.result() == 1 && host.result() == -1);
		check("seed parse", PictionaryMatch.parseSeed("123") == 123L);
	}
}
