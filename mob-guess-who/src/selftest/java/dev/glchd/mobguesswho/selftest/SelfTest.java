package dev.glchd.mobguesswho.selftest;

import dev.glchd.mobguesswho.core.GuessAi;
import dev.glchd.mobguesswho.core.GuessGame;
import dev.glchd.mobguesswho.core.GwConfig;
import dev.glchd.mobguesswho.core.GwProtocol;
import dev.glchd.mobguesswho.core.Mobs;
import dev.glchd.mobguesswho.core.Mobs.Mob;
import dev.glchd.mobguesswho.core.Mobs.Trait;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Plain-Java self-test (no Minecraft launch). */
public final class SelfTest {
	static int pass;
	static int fail;

	static void check(boolean ok, String what) {
		if (ok) {
			pass++;
		} else {
			fail++;
			System.out.println("FAIL: " + what);
		}
	}

	public static void main(String[] args) throws Exception {
		mobs();
		elimination();
		smartSplit();
		aiGames();
		manualFlip();
		protocol();
		onlineSimulation();
		queue();
		config();
		System.out.println("Mob Guess Who self-test: " + pass + " passed, " + fail + " failed");
		if (fail > 0) {
			System.exit(1);
		}
	}

	static void mobs() {
		check(Mobs.COUNT == 24, "24 mobs");
		String[] want = {"Creeper", "Zombie", "Skeleton", "Spider", "Enderman", "Blaze", "Ghast", "Piglin", "Slime", "Witch", "Villager", "Iron Golem", "Snow Golem", "Wolf", "Cat", "Fox", "Axolotl", "Bee", "Allay", "Warden", "Ravager", "Cow", "Sheep", "Pig"};
		Set<String> labels = new HashSet<>();
		for (Mob m : Mob.values()) {
			labels.add(m.label);
		}
		for (String w : want) {
			check(labels.contains(w), "mob present: " + w);
		}
		check(Trait.values().length == 18, "18 trait questions");
		for (Trait t : Trait.values()) {
			int y = Mobs.yesCount(Mobs.ALL, t);
			check(y > 0 && y < 24, "trait splits the board: " + t);
			check(!t.question.isEmpty() && t.question.endsWith("?"), "question text: " + t);
		}
		int pairs = 0;
		for (Mob a : Mob.values()) {
			for (Mob b : Mob.values()) {
				if (a.ordinal() < b.ordinal()) {
					pairs++;
					check(!Mobs.differences(a, b).isEmpty(), "distinguishable: " + a + " vs " + b);
				}
			}
		}
		check(pairs == 276, "276 mob pairs checked");
		check(Mob.byId("creeper") == Mob.CREEPER && Mob.byId("IRON_GOLEM") == Mob.IRON_GOLEM && Mob.byId("nope") == null, "mob id lookup");
		check(Trait.byId("3") == Trait.values()[3] && Trait.byId("99") == null && Trait.byId("x") == null, "trait id lookup");
		check(Mob.CREEPER.has(Trait.HOSTILE) && Mob.CREEPER.has(Trait.GREEN) && !Mob.CREEPER.has(Trait.PASSIVE), "creeper traits");
		check(Mob.ZOMBIE.has(Trait.UNDEAD) && Mob.ZOMBIE.has(Trait.BURNS) && Mob.SKELETON.has(Trait.RANGED), "undead traits");
		check(Mob.WARDEN.has(Trait.END_DARK) && Mob.WARDEN.has(Trait.BOSS) && Mob.AXOLOTL.has(Trait.AQUATIC), "warden/axolotl traits");
		check(Mob.WOLF.has(Trait.TAMEABLE) && Mob.CAT.has(Trait.TAMEABLE) && Mob.BEE.has(Trait.FLIES), "tameable/flies");
		for (Mob m : Mob.values()) {
			int n = (m.has(Trait.HOSTILE) ? 1 : 0) + (m.has(Trait.PASSIVE) ? 1 : 0) + (m.has(Trait.NEUTRAL) ? 1 : 0);
			check(n >= 1, "behaviour trait set: " + m);
		}
	}

	static void elimination() {
		int c = Mobs.eliminate(Mobs.ALL, Trait.HOSTILE, true);
		check(Mobs.count(c) == Mobs.yesCount(Mobs.ALL, Trait.HOSTILE), "yes keeps hostile mobs");
		for (Mob m : Mobs.list(c)) {
			check(m.has(Trait.HOSTILE), "kept mob is hostile: " + m);
		}
		int d = Mobs.eliminate(Mobs.ALL, Trait.HOSTILE, false);
		check(Mobs.count(c) + Mobs.count(d) == 24, "yes + no partitions the board");
		int e = Mobs.eliminate(c, Trait.UNDEAD, true);
		check(Mobs.count(e) == 2, "hostile + undead = zombie, skeleton");
		check((e & Mobs.bit(Mob.ZOMBIE)) != 0 && (e & Mobs.bit(Mob.SKELETON)) != 0, "zombie and skeleton remain");
		// answering consistently with a secret never eliminates it
		Random r = new Random(7);
		for (Mob secret : Mob.values()) {
			int cand = Mobs.ALL;
			for (Trait t : Trait.values()) {
				cand = Mobs.eliminate(cand, t, secret.has(t));
			}
			check((cand & Mobs.bit(secret)) != 0, "secret survives all truthful answers: " + secret);
			check(Mobs.count(cand) == 1, "all questions identify " + secret + " uniquely (left " + Mobs.count(cand) + ")");
		}
		check(Mobs.useful(Mobs.ALL, Trait.AQUATIC) && !Mobs.useful(Mobs.bit(Mob.COW), Trait.HOSTILE), "useful()");
		check(r.nextInt(1) == 0, "rng ok");
	}

	static void smartSplit() {
		Random r = new Random(3);
		Trait best = GuessAi.bestSplit(Mobs.ALL, List.of(), r);
		check(best != null, "smart picks a question");
		double bestScore = Math.abs(24 - 2.0 * Mobs.yesCount(Mobs.ALL, best));
		for (Trait t : Trait.values()) {
			int y = Mobs.yesCount(Mobs.ALL, t);
			if (y > 0 && y < 24) {
				check(Math.abs(24 - 2.0 * y) >= bestScore - 1e-9, "no better split than smart's choice: " + t);
			}
		}
		// random subsets
		for (int i = 0; i < 300; i++) {
			int mask = 0;
			while (Mobs.count(mask) < 2 + r.nextInt(20)) {
				mask |= 1 << r.nextInt(24);
			}
			Trait b = GuessAi.bestSplit(mask, List.of(), r);
			int n = Mobs.count(mask);
			double bs = b == null ? -1 : Math.abs(n - 2.0 * Mobs.yesCount(mask, b));
			boolean anyUseful = false;
			for (Trait t : Trait.values()) {
				if (Mobs.useful(mask, t)) {
					anyUseful = true;
					check(b != null && Math.abs(n - 2.0 * Mobs.yesCount(mask, t)) >= bs - 1e-9, "smart optimal on subset");
				}
			}
			check(anyUseful == (b != null) || !anyUseful, "smart returns null only if nothing splits");
			if (b != null) {
				check(Mobs.useful(mask, b), "smart choice splits");
			}
		}
		// asked questions are skipped
		List<Trait> asked = new ArrayList<>();
		asked.add(best);
		Trait second = GuessAi.bestSplit(Mobs.ALL, asked, r);
		check(second != best, "smart skips already asked questions");
	}

	/** Plays one full AI game: the simulated player uses the smart strategy on its own candidates. */
	static boolean[] playAiGame(GuessAi.Difficulty d, Mob playerSecret, Random r, boolean smartPlayer) {
		GuessGame g = new GuessGame(GuessGame.Mode.AI, "AI", "local", d, true, r);
		g.pickSecret(playerSecret);
		check(g.confirmSecret() && g.phase == GuessGame.Phase.PLAY, "vs AI starts after confirming secret");
		int guard = 0;
		while (!g.over && guard++ < 60) {
			if (g.myTurn) {
				if (g.myRemaining() <= 2 || !smartPlayer && r.nextInt(6) == 0 && g.myRemaining() <= 4) {
					Mob guess = Mobs.list(g.myCandidates()).get(r.nextInt(g.myRemaining()));
					g.guess(guess);
				} else {
					Trait t = GuessAi.bestSplit(g.myCandidates(), g.myAsked, r);
					if (t == null) {
						g.guess(Mobs.first(g.myCandidates()));
					} else {
						Boolean yes = g.ask(t);
						check(yes != null && yes == g.ai().secret.has(t), "AI answers honestly");
						check(!g.myTurn, "turn passes to AI after asking");
					}
				}
			} else {
				g.aiTurn();
				check(g.myTurn || g.over, "turn returns to player after AI turn");
			}
		}
		check(g.over, "AI game finished (" + d + ")");
		check((g.theirCandidates() & Mobs.bit(playerSecret)) != 0, "AI never eliminated the player's real secret");
		check((g.myCandidates() & Mobs.bit(g.ai().secret)) != 0, "player never eliminated the AI's real secret");
		return new boolean[]{g.won};
	}

	static void aiGames() {
		Random r = new Random(42);
		for (GuessAi.Difficulty d : GuessAi.Difficulty.values()) {
			int wins = 0;
			int games = 240;
			for (int i = 0; i < games; i++) {
				boolean[] res = playAiGame(d, Mob.values()[r.nextInt(24)], r, true);
				if (res[0]) {
					wins++;
				}
			}
			System.out.println("  smart player vs " + d.label + " AI: won " + wins + "/" + games);
			check(wins > 0, "smart player wins games vs " + d);
			if (d == GuessAi.Difficulty.EASY) {
				check(wins >= games * 0.45, "smart player wins a fair share vs Easy AI");
			}
		}
		// AI difficulties behave differently: count questions the AI needs
		for (GuessAi.Difficulty d : GuessAi.Difficulty.values()) {
			int total = 0;
			for (int i = 0; i < 100; i++) {
				GuessGame g = new GuessGame(GuessGame.Mode.AI, "AI", "local", d, false, r);
				g.pickSecret(Mob.values()[r.nextInt(24)]);
				g.confirmSecret();
				int guard = 0;
				while (!g.over && guard++ < 60) {
					if (!g.myTurn) {
						g.aiTurn();
					} else {
						// player asks useless-ish random question or guesses when one left
						if (g.myRemaining() == 1) {
							g.guess(Mobs.first(g.myCandidates()));
						} else {
							List<Trait> open = new ArrayList<>();
							for (Trait t : Trait.values()) {
								if (!g.myAsked.contains(t)) {
									open.add(t);
								}
							}
							g.ask(open.get(r.nextInt(open.size())));
						}
					}
				}
				check(g.over, "random-question game finished");
				total += g.theirQuestions;
			}
			System.out.println("  " + d.label + " AI asked " + (total / 100.0) + " questions per game on average");
		}
	}

	static void manualFlip() {
		GuessGame g = new GuessGame(GuessGame.Mode.AI, "AI", "local", GuessAi.Difficulty.NORMAL, true, new Random(1));
		g.toggleManual(Mob.COW);
		check(g.flipped(Mob.COW, true) && !g.flipped(Mob.PIG, true), "manual flip toggles a card");
		g.toggleManual(Mob.COW);
		check(!g.flipped(Mob.COW, true), "manual flip toggles back");
		g.pickSecret(Mob.BEE);
		g.confirmSecret();
		g.ask(Trait.FLIES);
		for (Mob m : Mob.values()) {
			check(g.flipped(m, false) == (m.has(Trait.FLIES) != g.ai().secret.has(Trait.FLIES)), "auto flip matches elimination: " + m);
		}
	}

	static void protocol() {
		String e = GwProtocol.encode("qa", "Steve", "g7k2a", "3");
		check(e.equals("~mgw1~qa:Steve:g7k2a:3"), "encode");
		check(GwProtocol.command("msg", "Alex", "qa", "Steve", "g7k2a", "3").equals("msg Alex ~mgw1~qa:Steve:g7k2a:3"), "command");
		for (String t : GwProtocol.TYPES) {
			GwProtocol.Packet p = GwProtocol.decodeLine("[Steve -> me] " + GwProtocol.encode(t, "Steve", "abc123", "x"));
			check(p != null && p.type().equals(t) && p.from().equals("Steve") && p.game().equals("abc123") && p.arg(0).equals("x"), "roundtrip " + t);
		}
		check(GwProtocol.decodeLine("hello world") == null, "plain chat ignored");
		check(GwProtocol.decodeLine("~mgw1~zz:Steve:abc") == null, "unknown type rejected");
		check(GwProtocol.decodeLine("~mgw1~qa:St eve:abc") == null, "bad name rejected");
		check(GwProtocol.decodeLine("~mgw1~qa:Steve:ABC") == null, "bad game id rejected");
		check(GwProtocol.decodeLine("~mgw1~qa:Steve") == null, "missing field rejected");
		check(GwProtocol.decodeLine("~mgw1~qa:Steve:abc:a!b") == null, "bad arg rejected");
		check(GwProtocol.prefixNames("[Steve -> me] ~mgw1~qa:Steve:abc:1", "Steve"), "prefix names sender");
		check(GwProtocol.prefixNames("Steve whispers to you: ~mgw1~qm:Steve:q123", "steve"), "prefix case-insensitive");
		check(!GwProtocol.prefixNames("[Alex -> me] ~mgw1~qa:Steve:abc:1", "Steve"), "spoofed sender rejected");
		check(!GwProtocol.prefixNames("[SteveX -> me] ~mgw1~qa:Steve:abc:1", "Steve"), "partial name rejected");
		boolean threw = false;
		try {
			GwProtocol.encode("nope", "Steve", "abc");
		} catch (IllegalArgumentException ex) {
			threw = true;
		}
		check(threw, "encode rejects unknown type");
		Random r = new Random(5);
		Set<String> ids = new HashSet<>();
		for (int i = 0; i < 200; i++) {
			String id = GwProtocol.newId(r);
			check(id.matches("[a-z0-9]{6}"), "game id format");
			ids.add(id);
		}
		check(ids.size() > 190, "game ids vary");
		// commitments hide the secret and verify reveals
		String n1 = GwProtocol.newNonce(r);
		String c1 = GwProtocol.commit(Mob.CREEPER, n1);
		check(c1.matches("[0-9a-f]{16}"), "commit format");
		check(!c1.contains("creeper"), "commit does not contain the mob");
		check(c1.equals(GwProtocol.commit(Mob.CREEPER, n1)), "commit deterministic");
		check(!c1.equals(GwProtocol.commit(Mob.ZOMBIE, n1)), "different mob different commit");
		check(!c1.equals(GwProtocol.commit(Mob.CREEPER, GwProtocol.newNonce(r))), "different nonce different commit");
		check(GwProtocol.decodeLine("~mgw1~cm:Steve:abc:" + c1) != null, "commit fits packet args");
	}

	/** Two simulated online clients exchange packets through encode/decode. */
	static final class Peer {
		final String name;
		GuessGame g;
		String nonce;
		final List<String> out = new ArrayList<>();

		Peer(String name) {
			this.name = name;
		}

		void send(String type, String... a) {
			out.add(GwProtocol.encode(type, name, g.gameId, a));
		}
	}

	static void deliver(Peer to, String wire, Peer from) {
		GwProtocol.Packet p = GwProtocol.decodeLine("[" + from.name + " -> " + to.name + "] " + wire);
		check(p != null && GwProtocol.prefixNames("[" + from.name + " -> " + to.name + "] " + wire, p.from()), "wire decodes");
		GuessGame g = to.g;
		switch (p.type()) {
			case "cm" -> {
				g.theirCommit = p.arg(0);
				g.remoteConfirmed();
			}
			case "qa" -> {
				Trait t = Trait.byId(p.arg(0));
				boolean yes = g.remoteAsk(t);
				to.send("an", String.valueOf(t.ordinal()), yes ? "y" : "n");
			}
			case "an" -> g.remoteAnswer(Trait.byId(p.arg(0)), p.arg(1).equals("y"));
			case "gs" -> {
				boolean correct = g.remoteGuess(Mob.byId(p.arg(0)), Mob.byId(p.arg(1)), p.arg(2));
				to.send("gr", correct ? "y" : "n", g.mySecret.id(), to.nonce);
			}
			case "gr" -> g.remoteGuessResult(p.arg(0).equals("y"), Mob.byId(p.arg(1)), p.arg(2));
			case "lv" -> g.opponentLeft();
			default -> {
			}
		}
	}

	/** Before the final guess, no packet may name any mob. */
	static boolean noLeak(String w) {
		if (w.contains("~mgw1~gs:") || w.contains("~mgw1~gr:")) {
			return true;
		}
		for (Mob m : Mob.values()) {
			if (w.toLowerCase(java.util.Locale.ROOT).matches("(^|.*:)" + m.id() + "(:.*)?")) {
				return false;
			}
		}
		return true;
	}

	static void pump(Peer a, Peer b) {
		int guard = 0;
		while ((!a.out.isEmpty() || !b.out.isEmpty()) && guard++ < 50) {
			List<String> ao = new ArrayList<>(a.out);
			a.out.clear();
			for (String w : ao) {
				check(noLeak(w), "secret not sent in plaintext by " + a.name + ": " + w);
				deliver(b, w, a);
			}
			List<String> bo = new ArrayList<>(b.out);
			b.out.clear();
			for (String w : bo) {
				check(noLeak(w), "secret not sent in plaintext by " + b.name + ": " + w);
				deliver(a, w, b);
			}
		}
	}

	static void onlineSimulation() {
		Random r = new Random(11);
		int aWins = 0;
		for (int game = 0; game < 200; game++) {
			Peer a = new Peer("Alex");
			Peer b = new Peer("Steve");
			String id = GwProtocol.newId(r);
			boolean aFirst = r.nextBoolean();
			a.g = new GuessGame(GuessGame.Mode.ONLINE, b.name, id, GuessAi.Difficulty.NORMAL, aFirst, r);
			b.g = new GuessGame(GuessGame.Mode.ONLINE, a.name, id, GuessAi.Difficulty.NORMAL, !aFirst, r);
			a.nonce = GwProtocol.newNonce(r);
			b.nonce = GwProtocol.newNonce(r);
			Mob sa = Mob.values()[r.nextInt(24)];
			Mob sb = Mob.values()[r.nextInt(24)];
			a.g.pickSecret(sa);
			// B confirms first sometimes
			if (game % 2 == 0) {
				b.g.pickSecret(sb);
				b.g.confirmSecret();
				b.send("cm", GwProtocol.commit(sb, b.nonce));
				pump(a, b);
				check(a.g.phase == GuessGame.Phase.PICK, "waiting for the other secret");
				a.g.confirmSecret();
				a.send("cm", GwProtocol.commit(sa, a.nonce));
			} else {
				a.g.confirmSecret();
				a.send("cm", GwProtocol.commit(sa, a.nonce));
				b.g.pickSecret(sb);
				b.g.confirmSecret();
				b.send("cm", GwProtocol.commit(sb, b.nonce));
			}
			pump(a, b);
			check(a.g.phase == GuessGame.Phase.PLAY && b.g.phase == GuessGame.Phase.PLAY, "both start play after commitments");
			check(a.g.myTurn != b.g.myTurn, "exactly one player has the turn");
			check(a.g.theirCommit.equals(GwProtocol.commit(sb, b.nonce)), "commit received");
			int guard = 0;
			while (!a.g.over && guard++ < 60) {
				Peer cur = a.g.myTurn ? a : b;
				Peer oth = cur == a ? b : a;
				check(cur.g.myTurn && !oth.g.myTurn, "turn alternates");
				if (cur.g.myRemaining() <= 2 && (cur.g.myRemaining() == 1 || r.nextBoolean())) {
					Mob guess = Mobs.list(cur.g.myCandidates()).get(r.nextInt(cur.g.myRemaining()));
					check(cur.g.guess(guess) == null, "online guess waits for reply");
					check(!cur.g.canAsk(), "cannot act while waiting");
					cur.send("gs", guess.id(), cur.g.mySecret.id(), cur.nonce);
				} else {
					Trait t = GuessAi.bestSplit(cur.g.myCandidates(), cur.g.myAsked, r);
					if (t == null) {
						Mob guess = Mobs.first(cur.g.myCandidates());
						cur.g.guess(guess);
						cur.send("gs", guess.id(), cur.g.mySecret.id(), cur.nonce);
					} else {
						cur.g.ask(t);
						cur.send("qa", String.valueOf(t.ordinal()));
					}
				}
				pump(a, b);
			}
			check(a.g.over && b.g.over, "online game finished on both sides");
			check(a.g.won != b.g.won, "exactly one winner");
			check(!a.g.dishonest && !b.g.dishonest, "reveals match commitments");
			check(a.g.revealedTheirSecret == sb && b.g.revealedTheirSecret == sa, "secrets revealed correctly at the end");
			check(a.g.myRemaining() == b.g.theirRemaining() && b.g.myRemaining() == a.g.theirRemaining(), "candidate counters agree");
			if (a.g.won) {
				aWins++;
			}
		}
		System.out.println("  online simulations: 200 games, Alex won " + aWins);
		// dishonest reveal detection
		GuessGame g = new GuessGame(GuessGame.Mode.ONLINE, "Steve", "abc", GuessAi.Difficulty.NORMAL, true, r);
		g.pickSecret(Mob.PIG);
		g.confirmSecret();
		g.theirCommit = GwProtocol.commit(Mob.COW, "abcd");
		g.remoteConfirmed();
		g.guess(Mob.SHEEP);
		g.remoteGuessResult(false, Mob.SHEEP, "abcd");
		check(g.dishonest, "mismatched reveal flagged");
		// leave
		GuessGame l = new GuessGame(GuessGame.Mode.ONLINE, "Steve", "abc", GuessAi.Difficulty.NORMAL, true, r);
		l.opponentLeft();
		check(l.over && l.won && l.opponentLeft, "opponent leaving ends the match");
	}

	static void queue() {
		check(GwProtocol.queuePartner("Steve", List.of())== null, "alone in queue: no partner");
		check(GwProtocol.queuePartner("Steve", List.of("Alex")).equals("Alex"), "two players pair");
		check(GwProtocol.queuePartner("Alex", List.of("Steve")).equals("Steve"), "pairing symmetric");
		check(GwProtocol.isQueueHost("Alex", "Steve") && !GwProtocol.isQueueHost("Steve", "Alex"), "alphabetical host");
		check("Bob".equals(GwProtocol.queuePartner("Alex", List.of("Steve", "Bob", "Zed"))), "first two pair: Alex-Bob");
		check("Alex".equals(GwProtocol.queuePartner("Bob", List.of("Steve", "Alex", "Zed"))), "first two pair: Bob sees Alex");
		check(GwProtocol.queuePartner("Steve", List.of("Alex", "Bob", "Zed")) == null, "third waits");
		check(GwProtocol.queuePartner("Zed", List.of("Alex", "Bob", "Steve")) == null, "fourth waits");
		check("alex".equals(GwProtocol.queuePartner("Bob", List.of("alex"))), "case-insensitive ordering");
		// simulated queue: N players join at random times, everyone sees qm broadcasts; count pairs
		Random r = new Random(9);
		String[] names = {"Alex", "Steve", "Bob", "Zed", "Kai", "Max", "Leo"};
		for (int trial = 0; trial < 100; trial++) {
			List<String> queued = new ArrayList<>();
			for (String n : names) {
				if (r.nextBoolean()) {
					queued.add(n);
				}
			}
			Set<String> paired = new HashSet<>();
			for (String me : queued) {
				List<String> others = new ArrayList<>(queued);
				others.remove(me);
				String p = GwProtocol.queuePartner(me, others);
				if (p != null) {
					List<String> po = new ArrayList<>(queued);
					po.remove(p);
					check(me.equals(GwProtocol.queuePartner(p, po)), "partner agrees");
					check(GwProtocol.isQueueHost(me, p) != GwProtocol.isQueueHost(p, me), "exactly one host");
					paired.add(me);
				}
			}
			check(paired.size() == (queued.size() >= 2 ? 2 : 0), "exactly the first two queued players pair");
		}
		GwProtocol.Packet qm = GwProtocol.decodeLine("[Bob -> me] ~mgw1~qm:Bob:q1a2b");
		check(qm != null && qm.type().equals("qm"), "queue broadcast decodes");
	}

	static void config() throws Exception {
		Path dir = Files.createTempDirectory("mgw");
		Path f = dir.resolve("mobguesswho.json");
		GwConfig c = GwConfig.load(f);
		check(c.enabled && c.difficultyEnum() == GuessAi.Difficulty.NORMAL && !c.manualFlip, "defaults");
		c.difficulty = "SMART";
		c.manualFlip = true;
		c.recordResult(true, false, 5);
		c.recordResult(true, true, 3);
		c.recordResult(false, true, 4);
		c.markKnown("Steve");
		c.save(f);
		GwConfig d = GwConfig.load(f);
		check(d.difficultyEnum() == GuessAi.Difficulty.SMART && d.manualFlip, "settings persist");
		check(d.gamesPlayed == 3 && d.wins == 2 && d.losses == 1 && d.aiWins == 1 && d.onlineWins == 1 && d.onlineLosses == 1, "stats persist");
		check(d.currentStreak == 0 && d.bestStreak == 2 && d.fewestQuestionsToWin == 3, "streaks persist");
		check(d.knows("steve") && !d.knows("Alex"), "known mod players persist");
		Files.writeString(f, "{ broken");
		check(GwConfig.load(f).gamesPlayed == 0, "corrupt config falls back to defaults");
		d.resetStats();
		check(d.gamesPlayed == 0 && d.bestStreak == 0, "reset stats");
		Files.writeString(f, "{\"difficulty\":\"weird\",\"whisper\":\"bad cmd\",\"wins\":-4}");
		GwConfig e = GwConfig.load(f);
		check(e.difficultyEnum() == GuessAi.Difficulty.NORMAL && e.whisper.equals("msg") && e.wins == 0, "sanitize bad values");
	}
}
