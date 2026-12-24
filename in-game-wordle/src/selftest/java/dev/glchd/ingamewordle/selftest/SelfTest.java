package dev.glchd.ingamewordle.selftest;

import dev.glchd.ingamewordle.core.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;

public final class SelfTest {
	private static int passed = 0;
	private static int failed = 0;

	private static void check(String name, boolean cond) {
		if (cond) {
			passed++;
		} else {
			failed++;
			System.err.println("FAIL: " + name);
		}
	}

	private static void checkEval(String target, String guess, String expectedPattern) {
		TileState[] s = WordleEngine.evaluate(target, guess);
		StringBuilder got = new StringBuilder();
		for (TileState t : s) {
			got.append(switch (t) {
				case CORRECT -> 'G';
				case PRESENT -> 'Y';
				case ABSENT -> '.';
				default -> '?';
			});
		}
		check("eval(" + target + ", " + guess + ") == " + expectedPattern + " (got " + got + ")", expectedPattern.contentEquals(got));
	}

	public static void main(String[] args) throws Exception {

		// Exact hand-verified Wordle duplicate-letter cases:
		// 1. All green
		checkEval("APPLE", "APPLE", "GGGGG");
		// 2. All gray
		checkEval("APPLE", "SWING", ".....");
		// 3. Target APPLE (A:1,P:2,L:1,E:1), guess POPPY (P,O,P,P,Y):
		//    Pass 1: pos 2 P==P -> G (remaining P:1)
		//    Pass 2: pos 0 P -> Y (remaining P:0); pos 1 O -> .; pos 3 P -> .; pos 4 Y -> .
		checkEval("APPLE", "POPPY", "Y.G..");
		// 4. Target ABBEY (A:1,B:2,E:1,Y:1), guess BABES (B,A,B,E,S):
		//    Pass 1: pos 2 B==B -> G, pos 3 E==E -> G (remaining A:1,B:1,Y:1)
		//    Pass 2: pos 0 B -> Y (rem B:0), pos 1 A -> Y (rem A:0), pos 4 S -> .
		checkEval("ABBEY", "BABES", "YYGG.");
		// 5. Target ABBEY, guess KEBAB (K,E,B,A,B):
		//    Pass 1: pos 2 B==B -> G (rem A:1,B:1,E:1,Y:1)
		//    Pass 2: pos 0 K->., pos 1 E->Y, pos 3 A->Y, pos 4 B->Y
		checkEval("ABBEY", "KEBAB", ".YGYY");
		// 6. Target ROBOT (R:1,O:2,B:1,T:1), guess FLOOR (F,L,O,O,R):
		//    Pass 1: pos 3 O==O -> G (rem R:1,O:1,B:1,T:1)
		//    Pass 2: pos 0 F->., pos 1 L->., pos 2 O->Y, pos 4 R->Y
		checkEval("ROBOT", "FLOOR", "..YGY");
		// 7. Target SPEED (S:1,P:1,E:2,D:1), guess EERIE (E,E,R,I,E):
		//    Pass 1: none green (rem S:1,P:1,E:2,D:1)
		//    Pass 2: pos 0 E->Y (rem E:1), pos 1 E->Y (rem E:0), pos 2 R->., pos 3 I->., pos 4 E->.
		checkEval("SPEED", "EERIE", "YY...");
		// 8. Target SPEED (S:1,P:1,E:2,D:1), guess ERASE (E,R,A,S,E):
		//    Pass 1: none green
		//    Pass 2: pos 0 E->Y (rem E:1), pos 1 R->., pos 2 A->., pos 3 S->Y, pos 4 E->Y (rem E:0)
		checkEval("SPEED", "ERASE", "Y..YY");
		// 9. Target SPEED, guess CREEP (C,R,E,E,P):
		//    Pass 1: pos 2 E==E -> G, pos 3 E==E -> G (rem S:1,P:1,D:1)
		//    Pass 2: pos 0 C->., pos 1 R->., pos 4 P->Y
		checkEval("SPEED", "CREEP", "..GGY");
		// 10. Target CRAFT, guess STONE: T at 1 -> Y
		checkEval("CRAFT", "STONE", ".Y...");
		// 11. Target BLAZE, guess ZEBRA: Z@0->Y, E@1->Y, B@2->Y, R@3->., A@4->Y
		checkEval("BLAZE", "ZEBRA", "YYY.Y");
		// 12. Target MUMMY (M:3,U:1,Y:1), guess MAMMA (M,A,M,M,A):
		//     Pass 1: pos 0 M==G, pos 2 M==G, pos 3 M==G -> G.GG.
		checkEval("MUMMY", "MAMMA", "G.GG.");
		// 13. Target CIVIC (C:2,I:2,V:1), guess CACTI (C,A,C,T,I):
		//     Pass 1: pos 0 C==G (rem C:1,I:2,V:1)
		//     Pass 2: pos 1 A->., pos 2 C->Y, pos 3 T->., pos 4 I->Y
		checkEval("CIVIC", "CACTI", "G.Y.Y");

		// 2. Hard Mode validation
		List<String> prevG = List.of("CRANE");
		List<TileState[]> prevS = Collections.singletonList(WordleEngine.evaluate("CRAFT", "CRANE")); // G G G . . (C@0, R@1, A@2)
		check("Hard Mode rejects missing green pos 0", WordleEngine.validateHardMode(prevG, prevS, "BRAVE") != null);
		check("Hard Mode rejects missing green pos 2", WordleEngine.validateHardMode(prevG, prevS, "CRISP") != null);
		check("Hard Mode accepts matching greens", WordleEngine.validateHardMode(prevG, prevS, "CRAMP") == null);

		// Hard Mode yellow & duplicate letter requirement
		List<String> prevG2 = List.of("EERIE");
		List<TileState[]> prevS2 = Collections.singletonList(WordleEngine.evaluate("SPEED", "EERIE")); // Y Y . . . (must contain 2 E's!)
		check("Hard Mode rejects 0 E's", WordleEngine.validateHardMode(prevG2, prevS2, "STORM") != null);
		check("Hard Mode rejects only 1 E when 2 revealed", WordleEngine.validateHardMode(prevG2, prevS2, "STERN") != null);
		check("Hard Mode accepts 2 E's", WordleEngine.validateHardMode(prevG2, prevS2, "SHEEP") == null);

		// 3. Word list integrity
		WordLists lists = WordLists.loadFromClasspath();
		check("solutions >= 500 (" + lists.solutions().size() + ")", lists.solutions().size() >= 500);
		check("validGuesses >= 3000 (" + lists.validGuesses().size() + ")", lists.validGuesses().size() >= 3000);
		check("minecraftWords >= 80 (" + lists.minecraftWords().size() + ")", lists.minecraftWords().size() >= 80);

		boolean allSolValid = true;
		for (String w : lists.solutions()) {
			if (!WordLists.isStrictFiveLetters(w) || !lists.validGuesses().contains(w)) {
				allSolValid = false;
				break;
			}
		}
		check("all solutions strictly 5 uppercase A-Z and subset of validGuesses", allSolValid);

		boolean allMcValid = true;
		for (String w : lists.minecraftWords()) {
			if (!WordLists.isStrictFiveLetters(w) || !lists.validGuesses().contains(w)) {
				allMcValid = false;
				break;
			}
		}
		check("all minecraftWords strictly 5 uppercase A-Z and subset of validGuesses", allMcValid);

		boolean allGuessesStrict = true;
		for (String w : lists.validGuesses()) {
			if (!WordLists.isStrictFiveLetters(w)) {
				allGuessesStrict = false;
				break;
			}
		}
		check("all validGuesses strictly 5 uppercase A-Z", allGuessesStrict);

		// Key Minecraft words present
		for (String mcw : new String[]{"BLOCK", "CRAFT", "STONE", "BLAZE", "GHAST", "SLIME", "SWORD", "ARMOR", "CHEST", "TORCH", "FLINT", "PEARL", "ANVIL", "SCULK", "TOTEM", "ALLAY"}) {
			check("minecraft list contains " + mcw, lists.minecraftWords().contains(mcw));
		}

		// 4. Daily date determinism & uniqueness across consecutive days
		LocalDate d1 = LocalDate.of(2026, 12, 23);
		LocalDate d2 = LocalDate.of(2026, 12, 24);
		String w1a = lists.dailyWord(d1);
		String w1b = lists.dailyWord(d1);
		String w2 = lists.dailyWord(d2);
		check("dailyWord deterministic for same date", w1a.equals(w1b));
		check("dailyWord differs for consecutive days", !w1a.equals(w2));
		Set<String> yearWords = new HashSet<>();
		for (int i = 0; i < 365; i++) {
			yearWords.add(lists.dailyWord(LocalDate.of(2026, 1, 1).plusDays(i)));
		}
		check("365 consecutive daily words are all distinct (" + yearWords.size() + ")", yearWords.size() == 365);

		// 5. WordleGame lifecycle & keyboard states & share text
		WordleGame game = new WordleGame(WordleMode.DAILY, "CRAFT", d1, lists.dailyNumber(d1));
		check("submit too short", game.submit(lists, false).status() == WordleGame.SubmitStatus.TOO_SHORT);
		for (char c : "ZZZZZ".toCharArray()) game.typeLetter(c);
		check("submit invalid word", game.submit(lists, false).status() == WordleGame.SubmitStatus.NOT_IN_LIST);
		for (int i = 0; i < 5; i++) game.backspace();
		check("backspace clears input", game.currentInput().isEmpty());
		for (char c : "CRANE".toCharArray()) game.typeLetter(c);
		check("submit CRANE accepted", game.submit(lists, true).status() == WordleGame.SubmitStatus.ACCEPTED);
		for (char c : "STONE".toCharArray()) game.typeLetter(c);
		check("Hard Mode blocks STONE after CRANE", game.submit(lists, true).status() == WordleGame.SubmitStatus.HARD_MODE_VIOLATION);
		for (int i = 0; i < 5; i++) game.backspace();
		for (char c : "CRAFT".toCharArray()) game.typeLetter(c);
		check("submit CRAFT wins", game.submit(lists, true).status() == WordleGame.SubmitStatus.WON);
		check("game finished & won", game.isFinished() && game.isWon());
		check("submit after win returns ALREADY_OVER", game.submit(lists, true).status() == WordleGame.SubmitStatus.ALREADY_OVER);

		Map<Character, TileState> kb = game.keyboardStates();
		check("kb C is CORRECT", kb.get('C') == TileState.CORRECT);
		check("kb N is ABSENT", kb.get('N') == TileState.ABSENT);
		check("kb F is CORRECT", kb.get('F') == TileState.CORRECT);

		String share = game.shareText(true, false);
		check("share text has 2/6*", share.contains("2/6*"));
		check("share text has green emoji", share.contains("🟩"));
		check("share text has black emoji", share.contains("⬛"));
		String shareHc = game.shareText(false, true);
		check("high-contrast share has orange emoji", shareHc.contains("🟧"));

		// 6. Stats, streaks, Daily resume & Config JSON persistence
		Path tmpFile = Files.createTempFile("ingamewordle-test-", ".json");
		try {
			WordleConfig cfg = new WordleConfig();
			cfg.hardMode = true;
			cfg.highContrast = true;
			cfg.correctColor = 0x112233;
			cfg.saveDailyProgress(game);
			cfg.recordResult(WordleMode.DAILY, d1, true, 2);
			// Duplicate daily record on same day must be ignored
			cfg.recordResult(WordleMode.DAILY, d1, true, 2);
			check("daily double-record prevented", cfg.played == 1 && cfg.wins == 1 && cfg.currentStreak == 1 && cfg.maxStreak == 1);
			check("guessDistribution[1] == 1", cfg.guessDistribution[1] == 1);

			cfg.recordResult(WordleMode.UNLIMITED, d1, true, 4);
			check("streak increments to 2", cfg.played == 2 && cfg.wins == 2 && cfg.currentStreak == 2 && cfg.maxStreak == 2);

			cfg.recordResult(WordleMode.MINECRAFT, d1, false, 6);
			check("loss resets currentStreak, preserves maxStreak", cfg.played == 3 && cfg.wins == 2 && cfg.currentStreak == 0 && cfg.maxStreak == 2);
			check("winPercent == 67", cfg.winPercent() == 67);

			cfg.save(tmpFile);
			WordleConfig loaded = WordleConfig.load(tmpFile);
			check("config round-trip hardMode", loaded.hardMode);
			check("config round-trip highContrast", loaded.highContrast);
			check("config round-trip correctColor", loaded.correctColor == 0x112233);
			check("config round-trip stats", loaded.played == 3 && loaded.wins == 2 && loaded.maxStreak == 2 && loaded.guessDistribution[1] == 1 && loaded.guessDistribution[3] == 1);
			check("config round-trip daily resume", loaded.hasDailyFor(d1, "CRAFT") && loaded.daily.guesses.size() == 2 && loaded.daily.finished && loaded.daily.won);

			// Restore daily game from loaded config
			WordleGame resumed = new WordleGame(WordleMode.DAILY, "CRAFT", d1, lists.dailyNumber(d1));
			resumed.restoreGuesses(loaded.daily.guesses);
			check("resumed daily game has 2 guesses & won", resumed.guesses().size() == 2 && resumed.isFinished() && resumed.isWon());
		} finally {
			Files.deleteIfExists(tmpFile);
		}

		// ---- online protocol (~marker~ hidden /msg transport)
		check("protocol marker ~mwd1~", GameProtocol.MARK.equals("~mwd1~"));
		String enc = GameProtocol.encode("ch", "Alex", "ab12cd", "n");
		check("encode challenge packet", enc.equals(GameProtocol.MARK + "ch:Alex:ab12cd:n"));
		check("whisper command format", GameProtocol.command("msg", "Steve", "qm", "Alex", "ab12cd").equals("msg Steve " + GameProtocol.MARK + "qm:Alex:ab12cd"));
		check("marker found inside whisper line", GameProtocol.find("Steve whispers to you: " + enc) > 0);
		check("plain chat has no marker", GameProtocol.find("hello there") < 0);
		GameProtocol.Packet pc = GameProtocol.decodeLine("Alex whispers to you: " + enc);
		check("decode challenge from whisper line", pc != null && pc.type().equals("ch") && pc.from().equals("Alex") && pc.game().equals("ab12cd") && pc.arg(0).equals("n"));
		check("unknown packet type rejected", GameProtocol.decodeLine("Alex whispers to you: " + GameProtocol.MARK + "zz:Alex:ab12cd") == null);
		check("invalid sender name rejected", GameProtocol.decodeLine(GameProtocol.MARK + "ch:bad name!:ab12cd") == null);
		check("invalid argument rejected", GameProtocol.decodeLine(GameProtocol.MARK + "go:Alex:ab12cd:bad!arg") == null);
		check("truncated packet rejected", GameProtocol.decodeLine(GameProtocol.MARK + "ch:Alex") == null);
		check("server whisper prefix names sender", GameProtocol.prefixNames("Alex whispers to you: " + enc, "Alex"));
		check("spoofed sender prefix rejected", !GameProtocol.prefixNames("Steve whispers to you: " + enc, "Alex"));
		check("partial name prefix rejected", !GameProtocol.prefixNames("Alexandria whispers to you: " + enc, "Alex"));
		check("game packet type pr allowed", GameProtocol.TYPES.contains("pr"));
		check("game packet type fn allowed", GameProtocol.TYPES.contains("fn"));
		check("game id format", GameProtocol.newGameId(new java.util.Random(1)).matches("[a-z0-9]{6}"));
		check("game id deterministic per seed", GameProtocol.newGameId(new java.util.Random(7)).equals(GameProtocol.newGameId(new java.util.Random(7))));
		// ---- matchmaking queue pairing rules
		check("queue: smaller name offers lock", GameProtocol.onQueueHeard(true, false, "Alex", "Steve").equals("lk"));
		check("queue: larger name waits for lock", GameProtocol.onQueueHeard(true, false, "Steve", "Alex").equals("wait"));
		check("queue: ignore own announce", GameProtocol.onQueueHeard(true, false, "steve", "Steve").equals("no"));
		check("queue: not queued means no pairing", GameProtocol.onQueueHeard(false, false, "Alex", "Steve").equals("no"));
		check("queue: already pairing means no second lock", GameProtocol.onQueueHeard(true, true, "Alex", "Steve").equals("no"));
		check("queue: name order is case-insensitive", GameProtocol.smaller("alex", "Steve") && !GameProtocol.smaller("Steve", "Alex"));
		check("queue: queued idle player accepts lock", GameProtocol.acceptLock(true, false));
		check("queue: unqueued player declines lock", !GameProtocol.acceptLock(false, false));
		check("queue: busy pairing player declines lock", !GameProtocol.acceptLock(true, true));
		System.out.println("In-Game Wordle SelfTest: " + passed + "/" + (passed + failed) + " passed.");
		if (failed > 0) {
			System.exit(1);
		}
	}
}
