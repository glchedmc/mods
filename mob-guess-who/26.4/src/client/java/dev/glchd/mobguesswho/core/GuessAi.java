package dev.glchd.mobguesswho.core;

import dev.glchd.mobguesswho.core.Mobs.Mob;
import dev.glchd.mobguesswho.core.Mobs.Trait;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The computer opponent: keeps its own secret mob and narrows down the player's secret from the answers. */
public final class GuessAi {
	public enum Difficulty {
		EASY("Easy"), NORMAL("Normal"), SMART("Smart");

		public final String label;

		Difficulty(String label) {
			this.label = label;
		}

		public static Difficulty fromString(String s) {
			try {
				return valueOf(s);
			} catch (Exception e) {
				return NORMAL;
			}
		}

		public Difficulty next() {
			return values()[(ordinal() + 1) % values().length];
		}
	}

	public sealed interface Action permits Ask, Guess {
	}

	public record Ask(Trait trait) implements Action {
	}

	public record Guess(Mob mob) implements Action {
	}

	public final Difficulty difficulty;
	public final Mob secret;
	private int candidates = Mobs.ALL;
	private final List<Trait> asked = new ArrayList<>();
	private final Random rng;

	public GuessAi(Difficulty difficulty, Random rng) {
		this.difficulty = difficulty;
		this.rng = rng;
		this.secret = Mob.values()[rng.nextInt(Mobs.COUNT)];
	}

	public int candidates() {
		return candidates;
	}

	public int remaining() {
		return Mobs.count(candidates);
	}

	/** Honest answer about the AI's secret mob. */
	public boolean answer(Trait t) {
		return secret.has(t);
	}

	/** Learns from the player's answer to a question the AI asked. */
	public void learn(Trait t, boolean yes) {
		candidates = Mobs.eliminate(candidates, t, yes);
		if (!asked.contains(t)) {
			asked.add(t);
		}
	}

	/** The AI guessed wrong: that mob is not the player's secret. */
	public void wrongGuess(Mob m) {
		candidates &= ~Mobs.bit(m);
	}

	private List<Trait> open() {
		List<Trait> l = new ArrayList<>();
		for (Trait t : Trait.values()) {
			if (!asked.contains(t) && Mobs.useful(candidates, t)) {
				l.add(t);
			}
		}
		if (l.isEmpty()) {
			for (Trait t : Trait.values()) {
				if (!asked.contains(t)) {
					l.add(t);
				}
			}
		}
		return l;
	}

	/** Question whose yes/no split of the remaining candidates is closest to 50/50 (ties broken at random). */
	public Trait bestSplit() {
		return bestSplit(candidates, asked, rng);
	}

	public static Trait bestSplit(int candidates, List<Trait> asked, Random rng) {
		int n = Mobs.count(candidates);
		Trait best = null;
		double bestScore = Double.MAX_VALUE;
		int ties = 0;
		for (Trait t : Trait.values()) {
			if (asked != null && asked.contains(t)) {
				continue;
			}
			int y = Mobs.yesCount(candidates, t);
			if (y == 0 || y == n) {
				continue;
			}
			double score = Math.abs(n - 2.0 * y);
			if (score < bestScore - 1e-9) {
				bestScore = score;
				best = t;
				ties = 1;
			} else if (Math.abs(score - bestScore) < 1e-9 && rng.nextInt(++ties) == 0) {
				best = t;
			}
		}
		return best;
	}

	private Mob randomCandidate() {
		List<Mob> l = Mobs.list(candidates);
		return l.isEmpty() ? Mob.values()[rng.nextInt(Mobs.COUNT)] : l.get(rng.nextInt(l.size()));
	}

	/** Picks the AI's next action. */
	public Action choose() {
		int rem = remaining();
		List<Trait> open = open();
		if (rem <= 1 || open.isEmpty()) {
			return new Guess(randomCandidate());
		}
		switch (difficulty) {
			case EASY -> {
				if (rem <= 2 && rng.nextInt(3) == 0) {
					return new Guess(randomCandidate());
				}
				return new Ask(open.get(rng.nextInt(open.size())));
			}
			case NORMAL -> {
				if (rem <= 2 && rng.nextBoolean()) {
					return new Guess(randomCandidate());
				}
				if (rng.nextInt(4) == 0) {
					return new Ask(open.get(rng.nextInt(open.size())));
				}
				Trait b = bestSplit();
				return new Ask(b != null ? b : open.get(rng.nextInt(open.size())));
			}
			default -> {
				if (rem <= 2) {
					return new Guess(randomCandidate());
				}
				Trait b = bestSplit();
				return new Ask(b != null ? b : open.get(rng.nextInt(open.size())));
			}
		}
	}
}
