package dev.glchd.ingameuno.core;

import dev.glchd.ingameuno.core.Card.Color;
import dev.glchd.ingameuno.core.Card.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** AI opponents: Casual (mostly random) and Smart (action cards, threat matching, strongest color). */
public final class UnoAi {
	public enum Difficulty { CASUAL, SMART }

	public enum Speed {
		SLOW(1700), NORMAL(1000), FAST(450);
		public final int delayMs;
		Speed(int d) {
			this.delayMs = d;
		}
	}

	private UnoAi() {
	}

	/** Take the current AI player's whole turn (including wild color choice and play-or-pass after drawing). */
	public static void takeTurn(UnoGame g, Difficulty diff, Random rng) {
		takeTurn(g, diff, rng, false);
	}

	/** Online host: plays the current seat even if it is seat 0 (a player who left and was replaced by AI). */
	public static void takeTurn(UnoGame g, Difficulty diff, Random rng, boolean anySeat) {
		if (g.isOver()) return;
		int p = g.current();
		if (p == UnoGame.HUMAN && !anySeat) return;
		if (g.phase() == UnoGame.Phase.CHOOSE_COLOR) {
			g.chooseColor(chooseColor(g, p, diff, rng));
			return;
		}
		// Say UNO ahead of time if about to go down to one card (casual bots sometimes forget).
		if (g.handSize(p) == 2 && (diff == Difficulty.SMART || rng.nextFloat() < 0.75f)) {
			g.callUno(p);
		}
		List<Integer> playable = g.playableIndices(p);
		if (playable.isEmpty()) {
			if (g.phase() == UnoGame.Phase.DRAWN) {
				g.pass();
				return;
			}
			g.draw();
			if (g.phase() != UnoGame.Phase.DRAWN || g.current() != p) return;
			playable = g.playableIndices(p);
			if (playable.isEmpty()) {
				g.pass();
				return;
			}
			// after drawing, casual bots sometimes keep a playable card
			if (diff == Difficulty.CASUAL && rng.nextFloat() < 0.1f) {
				g.pass();
				return;
			}
		}
		int idx = diff == Difficulty.SMART ? smartPick(g, p, playable, rng) : playable.get(rng.nextInt(playable.size()));
		Card c = g.hand(p).get(idx);
		Color chosen = c.isWild() ? chooseColor(g, p, diff, rng) : null;
		g.play(idx, chosen);
		if (g.phase() == UnoGame.Phase.CHOOSE_COLOR) {
			g.chooseColor(chooseColor(g, p, diff, rng));
		}
		// A bot that reached one card without calling UNO may still call it before the next turn.
		if (!g.isOver() && g.handSize(p) == 1 && g.vulnerable(p) && (diff == Difficulty.SMART || rng.nextFloat() < 0.6f)) {
			g.callUno(p);
		}
	}

	static int smartPick(UnoGame g, int p, List<Integer> playable, Random rng) {
		List<Card> hand = g.hand(p);
		int nextP = g.next(p);
		int nextCount = g.handSize(nextP);
		int[] colorCount = countColors(hand);
		int best = playable.get(0);
		double bestScore = Double.NEGATIVE_INFINITY;
		for (int i : playable) {
			Card c = hand.get(i);
			double s = rng.nextDouble() * 0.5;
			boolean threat = nextCount <= 2;
			switch (c.kind) {
				case WILD_DRAW_FOUR -> s += threat ? 9 : 1.0;        // save +4 for later unless needed
				case WILD -> s += threat ? 5 : 0.5;                  // save wilds
				case DRAW_TWO -> s += threat ? 8 : 4;
				case SKIP -> s += threat ? 8 : 4;
				case REVERSE -> s += threat ? 6 : 3.5;
				case NUMBER -> s += 3 + c.number * 0.05;
			}
			if (g.pendingDraw() > 0) {
				s += 5; // always stack if we can
			}
			if (!c.isWild()) {
				// prefer playing from our strongest color, keep flexibility
				s += colorCount[c.color.ordinal()] * 0.6;
			}
			// if we would be left with one card, prefer a card that is hard to counter? ignore
			if (s > bestScore) {
				bestScore = s;
				best = i;
			}
		}
		return best;
	}

	public static Color chooseColor(UnoGame g, int p, Difficulty diff, Random rng) {
		if (diff == Difficulty.CASUAL) {
			return Color.PLAY[rng.nextInt(4)];
		}
		int[] cnt = countColors(g.hand(p));
		int best = 0;
		for (int i = 1; i < 4; i++) {
			if (cnt[i] > cnt[best]) best = i;
		}
		if (cnt[best] == 0) {
			return Color.PLAY[rng.nextInt(4)];
		}
		return Color.PLAY[best];
	}

	private static int[] countColors(List<Card> hand) {
		int[] cnt = new int[4];
		for (Card c : hand) {
			if (!c.isWild()) cnt[c.color.ordinal()]++;
		}
		return cnt;
	}

	static List<Card> unused() {
		return new ArrayList<>();
	}

	static boolean unusedKind(Kind k) {
		return k == Kind.NUMBER;
	}
}
