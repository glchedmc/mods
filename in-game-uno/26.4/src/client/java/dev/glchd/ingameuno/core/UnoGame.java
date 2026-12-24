package dev.glchd.ingameuno.core;

import dev.glchd.ingameuno.core.Card.Color;
import dev.glchd.ingameuno.core.Card.Kind;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/**
 * Pure-Java 4-player Uno engine (no Minecraft dependencies, so it can be self-tested quickly).
 * Players: 0 = You, 1 = Left, 2 = Top, 3 = Right. direction +1 = clockwise (You -> Left -> Top -> Right).
 */
public final class UnoGame {
	public static final int PLAYERS = 4;
	public static final int HUMAN = 0;
	public static final String[] NAMES = {"You", "Alex", "Steve", "Villager"};
	public static final int HAND_SIZE = 7;

	public enum Phase { PLAY, DRAWN, CHOOSE_COLOR, OVER }

	private final List<List<Card>> hands = new ArrayList<>();
	private final Deque<Card> drawPile = new ArrayDeque<>();
	private final List<Card> discard = new ArrayList<>();
	private final Random rng;
	private UnoRules rules;

	private int current;
	private int direction = 1;
	private Color activeColor = Color.RED;
	private Phase phase = Phase.PLAY;
	private int pendingDraw = 0;
	private Kind pendingKind = null;
	private int winner = -1;
	private Card drawnCard = null;
	private Card pendingWild = null;

	private final boolean[] unoCalled = new boolean[PLAYERS];
	private final boolean[] vulnerable = new boolean[PLAYERS];
	private int lastPlayer = -1;
	private int lastActor = -1;

	public long reshuffles = 0;
	public int cardsPlayedByHuman = 0;
	public int unosCalledByHuman = 0;
	public int turns = 0;

	private final List<String> log = new ArrayList<>();
	private String message = "";
	/** Increments on every state change (UI uses it to time AI turns). */
	public int revision = 0;

	public UnoGame(Random rng, UnoRules rules) {
		this.rng = rng;
		this.rules = rules.copy();
		for (int i = 0; i < PLAYERS; i++) {
			hands.add(new ArrayList<>());
		}
		deal();
	}

	public void setRules(UnoRules r) {
		this.rules = r.copy();
	}

	public UnoRules rules() {
		return rules;
	}

	// ------------------------------------------------------------------ setup
	private void deal() {
		for (List<Card> h : hands) h.clear();
		drawPile.clear();
		discard.clear();
		drawPile.addAll(Card.shuffledDeck(rng));
		for (int round = 0; round < HAND_SIZE; round++) {
			for (int p = 0; p < PLAYERS; p++) {
				hands.get(p).add(drawPile.pop());
			}
		}
		// Flip a starting card; a starting Wild +4 is put back and the deck reshuffled.
		Card first = drawPile.pop();
		int guard = 0;
		while (first.kind == Kind.WILD_DRAW_FOUR && guard++ < 20) {
			drawPile.addLast(first);
			List<Card> all = new ArrayList<>(drawPile);
			Collections.shuffle(all, rng);
			drawPile.clear();
			drawPile.addAll(all);
			first = drawPile.pop();
		}
		discard.add(first);
		direction = 1;
		current = HUMAN;
		pendingDraw = 0;
		pendingKind = null;
		winner = -1;
		phase = Phase.PLAY;
		drawnCard = null;
		pendingWild = null;
		lastPlayer = -1;
		java.util.Arrays.fill(unoCalled, false);
		java.util.Arrays.fill(vulnerable, false);
		log.clear();
		if (first.kind == Kind.WILD) {
			activeColor = Color.PLAY[rng.nextInt(4)];
			log("Starting card: Wild (" + activeColor.label + "). You start.");
		} else {
			activeColor = first.color;
			switch (first.kind) {
				case SKIP -> {
					current = next(HUMAN);
					log("Starting card: " + first.name() + " - you are skipped.");
				}
				case REVERSE -> {
					direction = -1;
					current = next(HUMAN);
					log("Starting card: " + first.name() + " - play goes counter-clockwise.");
				}
				case DRAW_TWO -> {
					drawCards(HUMAN, 2);
					current = next(HUMAN);
					log("Starting card: " + first.name() + " - you draw 2 and are skipped.");
				}
				default -> log("Starting card: " + first.name() + ". You start.");
			}
		}
		lastActor = current;
		message = log.isEmpty() ? "" : log.get(log.size() - 1);
		revision++;
	}

	// ------------------------------------------------------------------ queries
	public List<Card> hand(int p) {
		return Collections.unmodifiableList(hands.get(p));
	}

	public int handSize(int p) {
		return hands.get(p).size();
	}

	public int current() {
		return current;
	}

	public int direction() {
		return direction;
	}

	public Color activeColor() {
		return activeColor;
	}

	public Phase phase() {
		return phase;
	}

	public Card top() {
		return discard.get(discard.size() - 1);
	}

	public int drawPileSize() {
		return drawPile.size();
	}

	public int discardSize() {
		return discard.size();
	}

	public int pendingDraw() {
		return pendingDraw;
	}

	public int winner() {
		return winner;
	}

	public boolean isOver() {
		return phase == Phase.OVER;
	}

	public Card drawnCard() {
		return drawnCard;
	}

	public boolean unoCalled(int p) {
		return unoCalled[p];
	}

	public List<String> log() {
		return log;
	}

	public String message() {
		return message;
	}

	public int lastActor() {
		return lastActor;
	}

	public int next(int p) {
		int n = p;
		for (int i = 0; i < PLAYERS; i++) {
			n = Math.floorMod(n + direction, PLAYERS);
			if (seated[n]) return n;
		}
		return Math.floorMod(p + direction, PLAYERS);
	}

	/** Online 1v1 / 3-player tables: seats not in use are skipped by turn order. */
	private final boolean[] seated = {true, true, true, true};

	public void setSeated(int p, boolean on) {
		seated[p] = on;
		if (!on) hands.get(p).clear();
	}

	public boolean seated(int p) {
		return seated[p];
	}

	/** Online clients: overwrite the visible state with the host's authoritative snapshot. */
	public void applySnapshot(Card top, Color active, int cur, int dir, Phase ph, int pending, int winnerSeat, Card drawn) {
		discard.clear();
		discard.add(top);
		activeColor = active;
		current = cur;
		direction = dir >= 0 ? 1 : -1;
		phase = ph;
		pendingDraw = pending;
		winner = winnerSeat;
		drawnCard = drawn;
		revision++;
	}

	public Kind pendingKind() {
		return pendingKind;
	}

	/** Online UNO! button for any seat (the solo version only checks seat 0). */
	public boolean unoButtonActive(int p) {
		if (phase == Phase.OVER || unoCalled[p]) return false;
		int n = hands.get(p).size();
		return n == 2 || (n == 1 && vulnerable[p]);
	}

	public void setPendingKind(Kind k) {
		pendingKind = k;
	}

	/** True if the card may legally be played by the current player right now. */
	public boolean canPlay(Card c) {
		if (phase == Phase.OVER || phase == Phase.CHOOSE_COLOR) return false;
		if (pendingDraw > 0) {
			if (!rules.stackDraw) return false;
			if (pendingKind == Kind.WILD_DRAW_FOUR) return c.kind == Kind.WILD_DRAW_FOUR;
			return c.isDrawCard();
		}
		if (phase == Phase.DRAWN && hands.get(current).indexOf(drawnCard) != hands.get(current).indexOf(c)) return false;
		return matches(c);
	}

	/** Basic color / symbol / wild matching against the top card and active color. */
	public boolean matches(Card c) {
		if (c.isWild()) return true;
		if (c.color == activeColor) return true;
		Card t = top();
		if (c.kind == Kind.NUMBER) return t.kind == Kind.NUMBER && t.number == c.number;
		return c.kind == t.kind;
	}

	public List<Integer> playableIndices(int p) {
		List<Integer> out = new ArrayList<>();
		List<Card> h = hands.get(p);
		for (int i = 0; i < h.size(); i++) {
			if (canPlay(h.get(i))) out.add(i);
		}
		return out;
	}

	public boolean hasPlayable(int p) {
		return !playableIndices(p).isEmpty();
	}

	/** Whether the UNO! button does something for the human right now. */
	public boolean unoButtonActive() {
		if (phase == Phase.OVER || unoCalled[HUMAN]) return false;
		int n = hands.get(HUMAN).size();
		return n == 2 || (n == 1 && vulnerable[HUMAN]);
	}

	public boolean humanVulnerable() {
		return vulnerable[HUMAN] && hands.get(HUMAN).size() == 1;
	}

	// ------------------------------------------------------------------ actions
	/** Play hand index of the current player. chosen = color for wild cards (may be null -> CHOOSE_COLOR phase). */
	public boolean play(int index, Color chosen) {
		if (phase == Phase.OVER || phase == Phase.CHOOSE_COLOR) return false;
		List<Card> h = hands.get(current);
		if (index < 0 || index >= h.size()) return false;
		Card c = h.get(index);
		if (!canPlay(c)) return false;
		int p = current;
		h.remove(index);
		discard.add(c);
		drawnCard = null;
		lastActor = p;
		if (p == HUMAN) cardsPlayedByHuman++;
		if (h.size() != 1) {
			vulnerable[p] = false;
			unoCalled[p] = false;
		} else if (!unoCalled[p]) {
			vulnerable[p] = true;
		}
		if (h.isEmpty()) {
			if (c.isWild() && chosen != null && !chosen.isWild()) activeColor = chosen;
			else if (!c.isWild()) activeColor = c.color;
			winner = p;
			phase = Phase.OVER;
			setMsg(NAMES[p] + (p == HUMAN ? " win" : " wins") + " with " + c.name() + "!");
			revision++;
			return true;
		}
		if (c.isWild()) {
			pendingWild = c;
			if (chosen == null || chosen.isWild()) {
				phase = Phase.CHOOSE_COLOR;
				setMsg(NAMES[p] + " played " + c.name() + ". Choose a color.");
				revision++;
				return true;
			}
			activeColor = chosen;
			pendingWild = null;
		} else {
			activeColor = c.color;
		}
		finishPlay(p, c);
		return true;
	}

	/** Finish a wild play once the color is picked. */
	public boolean chooseColor(Color chosen) {
		if (phase != Phase.CHOOSE_COLOR || chosen == null || chosen.isWild()) return false;
		activeColor = chosen;
		Card c = pendingWild;
		pendingWild = null;
		finishPlay(current, c);
		return true;
	}

	private void finishPlay(int p, Card c) {
		closeWindow(p);
		lastPlayer = p;
		turns++;
		String who = NAMES[p];
		switch (c.kind) {
			case SKIP -> {
				int skipped = next(p);
				current = next(skipped);
				setMsg(who + " played " + c.name() + ". " + NAMES[skipped] + " is skipped.");
			}
			case REVERSE -> {
				direction = -direction;
				current = next(p);
				setMsg(who + " played Reverse. Direction reversed.");
			}
			case DRAW_TWO, WILD_DRAW_FOUR -> {
				int amt = c.drawAmount();
				int victim = next(p);
				String col = c.isWild() ? " (color: " + activeColor.label + ")" : "";
				if (rules.stackDraw) {
					pendingDraw += amt;
					pendingKind = c.kind;
					current = victim;
					phase = Phase.PLAY;
					setMsg(who + " played " + c.name() + col + ". " + NAMES[victim] + " must stack or draw " + pendingDraw + ".");
				} else {
					drawCards(victim, amt);
					current = next(victim);
					phase = Phase.PLAY;
					setMsg(who + " played " + c.name() + col + ". " + NAMES[victim] + " draws " + amt + " and is skipped.");
				}
			}
			default -> {
				current = next(p);
				phase = Phase.PLAY;
				setMsg(who + " played " + c.name() + (c.isWild() ? " (color: " + activeColor.label + ")" : "") + ".");
			}
		}
		if (h(p) == 1 && unoCalled[p]) {
			message = message + " " + (p == HUMAN ? "UNO!" : who + ": UNO!");
		}
		revision++;
	}

	private int h(int p) {
		return hands.get(p).size();
	}

	/** Current player draws from the draw pile (or takes a pending stack). Returns cards drawn. */
	public int draw() {
		if (phase != Phase.PLAY) return 0;
		int p = current;
		lastActor = p;
		closeWindow(p);
		turns++;
		if (pendingDraw > 0) {
			int n = pendingDraw;
			pendingDraw = 0;
			pendingKind = null;
			drawCards(p, n);
			setMsg(NAMES[p] + (p == HUMAN ? " draw " : " draws ") + n + " cards.");
			current = next(p);
			phase = Phase.PLAY;
			revision++;
			return n;
		}
		if (!rules.drawUntilPlayable) {
			Card c = drawOne(p);
			if (c == null) {
				setMsg("No cards left to draw. " + NAMES[p] + (p == HUMAN ? " pass." : " passes."));
				current = next(p);
				revision++;
				return 0;
			}
			if (matches(c)) {
				drawnCard = c;
				phase = Phase.DRAWN;
				setMsg(NAMES[p] + (p == HUMAN ? " drew " : " draws ") + (p == HUMAN ? c.name() : "a card") + " - play it or pass.");
			} else {
				setMsg(NAMES[p] + (p == HUMAN ? " drew " + c.name() + " and can't play. Turn passes." : " draws a card."));
				current = next(p);
			}
			revision++;
			return 1;
		}
		int n = 0;
		Card c;
		do {
			c = drawOne(p);
			if (c != null) n++;
		} while (c != null && !matches(c) && n < 200);
		if (c != null && matches(c)) {
			drawnCard = c;
			phase = Phase.DRAWN;
			setMsg(NAMES[p] + (p == HUMAN ? " drew " + n + " card" + (n == 1 ? "" : "s") + " until " + c.name() + " - play it or pass." : " draws " + n + " card" + (n == 1 ? "" : "s") + "."));
		} else {
			setMsg("No playable card could be drawn. " + NAMES[p] + (p == HUMAN ? " pass." : " passes."));
			current = next(p);
		}
		revision++;
		return n;
	}

	/** After drawing a playable card, keep it and end the turn. */
	public boolean pass() {
		if (phase != Phase.DRAWN) return false;
		int p = current;
		drawnCard = null;
		phase = Phase.PLAY;
		current = next(p);
		setMsg(NAMES[p] + (p == HUMAN ? " keep the drawn card." : " keeps the drawn card."));
		revision++;
		return true;
	}

	/** Human presses UNO!. Returns true if it counted. */
	public boolean callUno(int p) {
		if (phase == Phase.OVER) return false;
		int n = hands.get(p).size();
		if (unoCalled[p]) return false;
		if (n == 2 || (n == 1 && vulnerable[p])) {
			unoCalled[p] = true;
			vulnerable[p] = false;
			if (p == HUMAN) unosCalledByHuman++;
			setMsg(NAMES[p] + (p == HUMAN ? "" : "") + ": UNO!");
			revision++;
			return true;
		}
		return false;
	}

	/**
	 * Called when player {@code actor} finishes an action. The previous player's UNO window then closes:
	 * if they are down to one card without having called UNO!, they draw the 2-card penalty.
	 */
	private void closeWindow(int actor) {
		if (lastPlayer >= 0 && lastPlayer != actor && vulnerable[lastPlayer]) {
			int q = lastPlayer;
			vulnerable[q] = false;
			if (!unoCalled[q] && hands.get(q).size() == 1 && rules.unoPenalty) {
				drawCards(q, 2);
				log(NAMES[q] + " forgot to call UNO! and " + (q == HUMAN ? "draw" : "draws") + " 2 cards.");
			}
		}
		lastPlayer = -1;
	}

	private Card drawOne(int p) {
		if (drawPile.isEmpty()) reshuffle();
		if (drawPile.isEmpty()) return null;
		Card c = drawPile.pop();
		hands.get(p).add(c);
		if (hands.get(p).size() > 1) {
			unoCalled[p] = false;
			vulnerable[p] = false;
		}
		return c;
	}

	private void drawCards(int p, int n) {
		for (int i = 0; i < n; i++) {
			if (drawOne(p) == null) break;
		}
	}

	/** Move all discard cards except the top one into the draw pile and shuffle. */
	public void reshuffle() {
		if (discard.size() <= 1) return;
		Card top = discard.remove(discard.size() - 1);
		List<Card> rest = new ArrayList<>(discard);
		discard.clear();
		discard.add(top);
		Collections.shuffle(rest, rng);
		drawPile.addAll(rest);
		reshuffles++;
	}

	// ------------------------------------------------------------------ test helpers
	public List<Card> mutableHand(int p) {
		return hands.get(p);
	}

	public Deque<Card> mutableDrawPile() {
		return drawPile;
	}

	public List<Card> mutableDiscard() {
		return discard;
	}

	public void setCurrent(int p) {
		current = p;
		phase = Phase.PLAY;
		drawnCard = null;
		lastPlayer = -1;
	}

	public void setDirection(int d) {
		direction = d >= 0 ? 1 : -1;
	}

	public void setActiveColor(Color c) {
		activeColor = c;
	}

	public void setLastPlayer(int p) {
		lastPlayer = p;
	}

	public void setVulnerable(int p, boolean v) {
		vulnerable[p] = v;
	}

	public boolean vulnerable(int p) {
		return vulnerable[p];
	}

	public int totalCards() {
		int n = drawPile.size() + discard.size();
		for (List<Card> h : hands) n += h.size();
		return n;
	}

	private void log(String s) {
		log.add(s);
		if (log.size() > 60) log.remove(0);
	}

	private void setMsg(String s) {
		log(s);
		message = s;
	}
}
