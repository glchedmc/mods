package dev.glchd.mobguesswho.core;

import dev.glchd.mobguesswho.core.GuessAi.Difficulty;
import dev.glchd.mobguesswho.core.Mobs.Mob;
import dev.glchd.mobguesswho.core.Mobs.Trait;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * One Mob Guess Who match. "my" = the local player, "their" = the AI or online opponent.
 * myCandidates = mobs that could still be the opponent's secret (narrowed by answers to my questions).
 * theirCandidates = mobs that could still be my secret (narrowed by answers I gave to their questions).
 */
public final class GuessGame {
	public enum Mode { AI, ONLINE }

	public enum Phase { PICK, PLAY, OVER }

	public static final class Entry {
		public final boolean mine;
		public final String text;
		/** 1 = yes, 0 = no, -1 = neutral info. */
		public final int answer;

		public Entry(boolean mine, String text, int answer) {
			this.mine = mine;
			this.text = text;
			this.answer = answer;
		}
	}

	public final Mode mode;
	public final String opponent;
	public final String gameId;
	public final Difficulty difficulty;
	private final Random rng;
	private GuessAi ai;
	public Phase phase = Phase.PICK;
	public Mob mySecret;
	public boolean myConfirmed;
	public boolean theirConfirmed;
	public boolean myTurn;
	/** Manual flip mode: which cards the player flipped down by hand. */
	public int manualFlipped;
	public final List<Entry> log = new ArrayList<>();
	private int myCandidates = Mobs.ALL;
	private int theirCandidates = Mobs.ALL;
	public final List<Trait> myAsked = new ArrayList<>();
	public final List<Trait> theirAsked = new ArrayList<>();
	/** Online: a question or guess is waiting for the opponent's reply. */
	public boolean waitingReply;
	public boolean over;
	public boolean won;
	public String reason = "";
	public Mob revealedTheirSecret;
	public boolean opponentLeft;
	public boolean rematchAskedByMe;
	public boolean rematchAskedByThem;
	public boolean resultRecorded;
	public int myQuestions;
	public int theirQuestions;
	/** Online: commit hashes of both secrets (the secret itself is never sent until the end). */
	public String theirCommit = "";
	public String myCommit = "";
	/** AI: when (ms) the AI takes its next turn, 0 = none scheduled. */
	public long aiAt;
	/** Online: pending action that must be sent by the client: "qa:<t>", "gs:<m>" or null. */
	public boolean dishonest;

	public GuessGame(Mode mode, String opponent, String gameId, Difficulty difficulty, boolean firstTurnMine, Random rng) {
		this.mode = mode;
		this.opponent = opponent;
		this.gameId = gameId;
		this.difficulty = difficulty;
		this.myTurn = firstTurnMine;
		this.rng = rng;
		if (mode == Mode.AI) {
			ai = new GuessAi(difficulty, rng);
		}
	}

	public GuessAi ai() {
		return ai;
	}

	public int myCandidates() {
		return myCandidates;
	}

	public int theirCandidates() {
		return theirCandidates;
	}

	public int myRemaining() {
		return Mobs.count(myCandidates);
	}

	public int theirRemaining() {
		return Mobs.count(theirCandidates);
	}

	public void log(boolean mine, String text, int answer) {
		log.add(new Entry(mine, text, answer));
		if (log.size() > 200) {
			log.remove(0);
		}
	}

	// ------------------------------------------------------------------ secret picking
	public void pickSecret(Mob m) {
		if (phase == Phase.PICK && m != null) {
			mySecret = m;
		}
	}

	public void randomSecret() {
		pickSecret(Mob.values()[rng.nextInt(Mobs.COUNT)]);
	}

	/** Confirms the local secret. Returns true if the match moved on to play (vs AI) . */
	public boolean confirmSecret() {
		if (phase != Phase.PICK || mySecret == null || myConfirmed) {
			return false;
		}
		myConfirmed = true;
		if (mode == Mode.AI) {
			theirConfirmed = true;
			startPlay();
			return true;
		}
		if (theirConfirmed) {
			startPlay();
		}
		return true;
	}

	public void remoteConfirmed() {
		theirConfirmed = true;
		if (myConfirmed && phase == Phase.PICK) {
			startPlay();
		}
	}

	private void startPlay() {
		phase = Phase.PLAY;
		log(true, "Both secret mobs are locked in.", -1);
		log(true, myTurn ? "You ask first." : opponent + " asks first.", -1);
	}

	// ------------------------------------------------------------------ questions
	public boolean canAsk() {
		return phase == Phase.PLAY && myTurn && !waitingReply && !over;
	}

	/** Asks a trait question. vs AI: answered immediately. Online: the caller sends qa and waits for an. */
	public Boolean ask(Trait t) {
		if (!canAsk() || t == null) {
			return null;
		}
		myQuestions++;
		if (mode == Mode.AI) {
			boolean yes = ai.answer(t);
			applyMyAnswer(t, yes);
			endMyTurn();
			return yes;
		}
		waitingReply = true;
		log(true, "You asked: " + t.question, -1);
		return null;
	}

	private void applyMyAnswer(Trait t, boolean yes) {
		if (!myAsked.contains(t)) {
			myAsked.add(t);
		}
		myCandidates = Mobs.eliminate(myCandidates, t, yes);
		String who = mode == Mode.AI ? "AI" : opponent;
		if (mode == Mode.AI) {
			log(true, "You asked: " + t.question, yes ? 1 : 0);
		} else {
			// replace the pending line
			for (int i = log.size() - 1; i >= 0; i--) {
				if (log.get(i).mine && log.get(i).answer == -1 && log.get(i).text.startsWith("You asked")) {
					log.remove(i);
					break;
				}
			}
			log(true, "You asked: " + t.question, yes ? 1 : 0);
		}
		if (myRemaining() == 1) {
			log(true, "Only " + Mobs.first(myCandidates).label + " is left - make your guess!", -1);
		}
		if (who.isEmpty()) {
			return;
		}
	}

	/** Online: the opponent answered my question. */
	public void remoteAnswer(Trait t, boolean yes) {
		if (mode != Mode.ONLINE || !waitingReply || phase != Phase.PLAY) {
			return;
		}
		waitingReply = false;
		applyMyAnswer(t, yes);
		endMyTurn();
	}

	private void endMyTurn() {
		myTurn = false;
		if (mode == Mode.AI && !over) {
			aiAt = System.currentTimeMillis() + 900;
		}
	}

	/** Online: the opponent asked me a question; answered automatically and honestly from my secret. */
	public boolean remoteAsk(Trait t) {
		theirQuestions++;
		boolean yes = mySecret != null && mySecret.has(t);
		if (!theirAsked.contains(t)) {
			theirAsked.add(t);
		}
		theirCandidates = Mobs.eliminate(theirCandidates, t, yes);
		log(false, opponent + " asked: " + t.question, yes ? 1 : 0);
		myTurn = true;
		return yes;
	}

	// ------------------------------------------------------------------ guesses
	/** Final guess. vs AI: resolved immediately. Online: caller sends gs. Returns null while waiting. */
	public Boolean guess(Mob m) {
		if (!canAsk() || m == null) {
			return null;
		}
		if (mode == Mode.AI) {
			boolean correct = m == ai.secret;
			revealedTheirSecret = ai.secret;
			log(true, "You guessed " + m.label + "!", correct ? 1 : 0);
			finish(correct, correct ? "You guessed the AI's mob!" : "Wrong guess - the AI's mob was " + ai.secret.label + ".");
			return correct;
		}
		waitingReply = true;
		log(true, "You guessed " + m.label + "...", -1);
		return null;
	}

	/** Online: result of my guess. */
	public void remoteGuessResult(boolean correct, Mob revealed, String nonce) {
		if (mode != Mode.ONLINE || !waitingReply) {
			return;
		}
		waitingReply = false;
		revealedTheirSecret = revealed;
		if (revealed != null && !theirCommit.isEmpty() && !GwProtocol.commit(revealed, nonce).equals(theirCommit)) {
			dishonest = true;
		}
		finish(correct, correct ? "You guessed " + opponent + "'s mob!" : "Wrong guess - " + opponent + "'s mob was " + (revealed == null ? "?" : revealed.label) + ".");
	}

	/** Online: the opponent guessed. Returns true if they were right (they win). */
	/** Online: the opponent guessed and also revealed their own secret (+ nonce) so both sides can show and verify it. */
	public boolean remoteGuess(Mob m, Mob revealed, String nonce) {
		if (revealed != null) {
			revealedTheirSecret = revealed;
			if (!theirCommit.isEmpty() && !GwProtocol.commit(revealed, nonce).equals(theirCommit)) {
				dishonest = true;
			}
		}
		return remoteGuess(m);
	}

	public boolean remoteGuess(Mob m) {
		boolean correct = m == mySecret;
		log(false, opponent + " guessed " + (m == null ? "?" : m.label) + "!", correct ? 0 : 1);
		finish(!correct, correct ? opponent + " guessed your mob (" + mySecret.label + ")." : opponent + " guessed wrong (" + (m == null ? "?" : m.label) + ")!");
		return correct;
	}

	// ------------------------------------------------------------------ AI turn
	public void aiTurn() {
		aiAt = 0;
		if (mode != Mode.AI || phase != Phase.PLAY || over || myTurn) {
			return;
		}
		GuessAi.Action a = ai.choose();
		if (a instanceof GuessAi.Guess gs) {
			boolean correct = gs.mob() == mySecret;
			theirCandidates &= ~0;
			log(false, "AI guessed " + gs.mob().label + "!", correct ? 0 : 1);
			if (correct) {
				revealedTheirSecret = ai.secret;
				finish(false, "The AI guessed your mob (" + mySecret.label + ")!");
				return;
			}
			ai.wrongGuess(gs.mob());
		} else if (a instanceof GuessAi.Ask ask) {
			Trait t = ask.trait();
			theirQuestions++;
			boolean yes = mySecret.has(t);
			ai.learn(t, yes);
			if (!theirAsked.contains(t)) {
				theirAsked.add(t);
			}
			theirCandidates = Mobs.eliminate(theirCandidates, t, yes);
			log(false, "AI asked: " + t.question, yes ? 1 : 0);
		}
		myTurn = true;
	}

	// ------------------------------------------------------------------ end
	public void finish(boolean playerWon, String why) {
		if (over) {
			return;
		}
		over = true;
		won = playerWon;
		reason = why;
		phase = Phase.OVER;
		aiAt = 0;
		if (mode == Mode.AI && revealedTheirSecret == null) {
			revealedTheirSecret = ai.secret;
		}
	}

	public void opponentLeft() {
		if (!over) {
			opponentLeft = true;
			finish(true, opponent + " left the match.");
		}
	}

	/** Cards shown flipped down on my board. */
	public boolean flipped(Mob m, boolean manual) {
		if (manual) {
			return (manualFlipped & Mobs.bit(m)) != 0;
		}
		return (myCandidates & Mobs.bit(m)) == 0;
	}

	public void toggleManual(Mob m) {
		manualFlipped ^= Mobs.bit(m);
	}
}
