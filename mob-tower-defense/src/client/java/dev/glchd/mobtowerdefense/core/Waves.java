package dev.glchd.mobtowerdefense.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static dev.glchd.mobtowerdefense.core.EnemyKind.*;

/** The 15 handcrafted waves plus procedurally scaled Endless waves. Wave numbers are 1-based. */
public final class Waves {
	public static final int HANDCRAFTED = 15;

	/** One group of identical enemies released {@code gap} seconds apart, starting {@code delay} seconds after the previous group. */
	public record Group(EnemyKind kind, int count, float gap, float delay) {
	}

	public record Spawn(EnemyKind kind, float time) {
	}

	private static final Group[][] WAVES = {
		{g(ZOMBIE, 6, 0.9f, 0)},
		{g(ZOMBIE, 8, 0.8f, 0), g(HUSK, 2, 1.0f, 2)},
		{g(ZOMBIE, 6, 0.7f, 0), g(SPIDER, 4, 0.5f, 2)},
		{g(HUSK, 6, 0.8f, 0), g(SKELETON, 5, 0.7f, 2)},
		{g(SPIDER, 8, 0.45f, 0), g(CREEPER, 3, 0.9f, 3)},
		{g(ZOMBIE, 10, 0.6f, 0), g(PILLAGER, 3, 1.0f, 2)},
		{g(SKELETON, 8, 0.6f, 0), g(WITCH, 2, 1.5f, 3)},
		{g(HUSK, 10, 0.65f, 0), g(CREEPER, 6, 0.65f, 2), g(SPIDER, 8, 0.38f, 2)},
		{g(PILLAGER, 8, 0.7f, 0), g(WITCH, 4, 1.1f, 2), g(SKELETON, 6, 0.55f, 2)},
		{g(ZOMBIE, 14, 0.45f, 0), g(HUSK, 6, 0.6f, 2), g(RAVAGER, 1, 1f, 2.5f)},
		{g(SPIDER, 14, 0.32f, 0), g(SKELETON, 10, 0.45f, 2), g(CREEPER, 5, 0.55f, 2)},
		{g(CREEPER, 10, 0.55f, 0), g(WITCH, 4, 0.95f, 2), g(PILLAGER, 7, 0.7f, 2), g(RAVAGER, 1, 1f, 2.5f)},
		{g(HUSK, 12, 0.55f, 0), g(RAVAGER, 2, 3.5f, 2.5f), g(WITCH, 3, 1.0f, 2)},
		{g(PILLAGER, 10, 0.55f, 0), g(WITCH, 5, 0.85f, 2), g(CREEPER, 8, 0.48f, 2), g(SPIDER, 12, 0.28f, 2)},
		{g(ZOMBIE, 12, 0.45f, 0), g(RAVAGER, 2, 2.8f, 2), g(WITCH, 5, 0.9f, 2), g(WARDEN, 1, 1f, 3.5f)},
	};

	private Waves() {
	}

	private static Group g(EnemyKind k, int count, float gap, float delay) {
		return new Group(k, count, gap, delay);
	}

	/** Groups for wave {@code wave} (1-based). Endless waves (> 15) scale up. */
	public static List<Group> groups(int wave) {
		List<Group> out = new ArrayList<>();
		if (wave <= HANDCRAFTED) {
			for (Group gr : WAVES[Math.max(1, wave) - 1]) {
				out.add(gr);
			}
			return out;
		}
		int k = wave - HANDCRAFTED;
		out.add(g(ZOMBIE, 8 + k, Math.max(0.3f, 0.5f - k * 0.01f), 0));
		out.add(g(k % 2 == 0 ? HUSK : SKELETON, 6 + k, 0.5f, 2));
		out.add(g(SPIDER, 6 + k, 0.3f, 2));
		out.add(g(CREEPER, 4 + k / 2, 0.5f, 2));
		out.add(g(PILLAGER, 4 + k / 2, 0.6f, 2));
		out.add(g(WITCH, 2 + k / 3, 0.9f, 2));
		if (k % 2 == 0) {
			out.add(g(RAVAGER, 1 + k / 4, 3f, 2));
		}
		if (k % 5 == 0) {
			out.add(g(WARDEN, k / 5, 5f, 3));
		}
		return out;
	}

	/** Timed spawn list for a wave. Versus mode passes a seed so both players get identical ordering jitter-free. */
	public static List<Spawn> spawns(int wave, long seed) {
		List<Spawn> out = new ArrayList<>();
		Random r = new Random(seed * 31 + wave);
		float t = 0;
		for (Group gr : groups(wave)) {
			t += gr.delay();
			for (int i = 0; i < gr.count(); i++) {
				out.add(new Spawn(gr.kind(), t));
				t += gr.gap();
			}
		}
		// keep deterministic: consume the RNG so future variations stay reproducible
		r.nextInt();
		return out;
	}

	public static int count(int wave) {
		int c = 0;
		for (Group g : groups(wave)) {
			c += g.count();
		}
		return c;
	}

	/** Enemy health multiplier: gentle ramp for waves 1..7, sharper challenge for waves 8..15, steeper in Endless. */
	public static float hpScale(int wave) {
		if (wave <= 7) {
			return 1f + (wave - 1) * 0.07f;
		}
		if (wave <= HANDCRAFTED) {
			return 1.42f + (wave - 7) * 0.14f;
		}
		return hpScale(HANDCRAFTED) * (1f + 0.18f * (wave - HANDCRAFTED));
	}

	/** Distinct enemy kinds in a wave, in order of first appearance (for the next-wave preview). */
	public static List<EnemyKind> preview(int wave) {
		List<EnemyKind> out = new ArrayList<>();
		for (Group g : groups(wave)) {
			if (!out.contains(g.kind())) {
				out.add(g.kind());
			}
		}
		return out;
	}
}
