package dev.glchd.ingameuno.core;

/** Rule options for a match. */
public final class UnoRules {
	/** Stacking: a player facing a pending +2/+4 may play a draw card to pass it on. */
	public boolean stackDraw = false;
	/** When you can't play: draw until you draw a playable card (else draw 1 and pass). */
	public boolean drawUntilPlayable = false;
	/** Forgetting to call UNO! costs 2 cards. */
	public boolean unoPenalty = true;

	public UnoRules() {
	}

	public UnoRules(boolean stackDraw, boolean drawUntilPlayable, boolean unoPenalty) {
		this.stackDraw = stackDraw;
		this.drawUntilPlayable = drawUntilPlayable;
		this.unoPenalty = unoPenalty;
	}

	public UnoRules copy() {
		return new UnoRules(stackDraw, drawUntilPlayable, unoPenalty);
	}
}
