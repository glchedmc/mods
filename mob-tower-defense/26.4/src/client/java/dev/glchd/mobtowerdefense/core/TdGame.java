package dev.glchd.mobtowerdefense.core;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Mob Tower Defense simulation (plain Java, no Minecraft classes, so it runs in the self-test).
 * Positions are in tile units on the {@link TdMap} grid; time is in seconds.
 */
public final class TdGame {
	public static final int START_LIVES = 20;
	public static final int START_EMERALDS = 170;
	public static final float SELL_RATIO = 0.7f;
	public static final float PREP_SECONDS = 12f;
	public static final float BURN_SECONDS = 3f;

	public enum Phase { PREP, WAVE, WON, LOST }

	public static final class Enemy {
		public final int id;
		public final EnemyKind kind;
		public final boolean rush;
		public float hp, maxHp;
		/** Distance travelled along the path, in tiles. */
		public float dist;
		public float slowTimer, slowFactor = 1f;
		public float burnTimer, burnDps;
		public float hurtFlash;
		public boolean dead, leaked;

		Enemy(int id, EnemyKind kind, float hp, boolean rush) {
			this.id = id;
			this.kind = kind;
			this.hp = hp;
			this.maxHp = hp;
			this.rush = rush;
		}

		public boolean slowed() {
			return slowTimer > 0;
		}

		public boolean burning() {
			return burnTimer > 0;
		}
	}

	public static final class Tower {
		public final TowerKind kind;
		public final int tx, ty;
		public int level = 1;
		public int invested;
		public float cooldown;
		public float fireAnim;
		public int kills;
		public Enemy lastTarget;

		Tower(TowerKind kind, int tx, int ty) {
			this.kind = kind;
			this.tx = tx;
			this.ty = ty;
		}

		public float cx() {
			return tx + 0.5f;
		}

		public float cy() {
			return ty + 0.5f;
		}

		public float range() {
			return kind.rangeAt(level);
		}

		public float damage() {
			return kind.damageAt(level);
		}
	}

	/** Visual-only shot from a tower to a point; damage is applied instantly when fired. */
	public static final class Shot {
		public final TowerKind kind;
		public final float x0, y0, x1, y1, aoe;
		public float age;
		public final float life;

		Shot(TowerKind kind, float x0, float y0, float x1, float y1, float aoe, float life) {
			this.kind = kind;
			this.x0 = x0;
			this.y0 = y0;
			this.x1 = x1;
			this.y1 = y1;
			this.aoe = aoe;
			this.life = life;
		}
	}

	/** Floating text (damage, +emeralds, leak). */
	public static final class Popup {
		public final String text;
		public final int color;
		public final float x, y;
		public float age;

		Popup(String text, int color, float x, float y) {
			this.text = text;
			this.color = color;
			this.x = x;
			this.y = y;
		}
	}

	public final TdMap map;
	public final boolean endless;
	public final boolean versus;
	public final long seed;
	public final List<Enemy> enemies = new ArrayList<>();
	public final List<Tower> towers = new ArrayList<>();
	public final List<Shot> shots = new ArrayList<>();
	public final List<Popup> popups = new ArrayList<>();

	public int lives = START_LIVES;
	public int emeralds = START_EMERALDS;
	/** Last wave that was started (0 before wave 1). */
	public int wave = 0;
	/** Waves fully cleared. */
	public int wavesCleared = 0;
	public int score = 0;
	public int kills = 0;
	public int leaks = 0;
	public int emeraldsEarned = 0;
	public Phase phase = Phase.PREP;
	public float prepTimer = PREP_SECONDS;
	public float time = 0;
	public boolean paused = false;
	public int speed = 1;
	public boolean autoWave = false;
	/** Set when something worth a sound happened (read and cleared by the screen). */
	public int soundEvents = 0;
	public static final int SND_LEAK = 1, SND_WAVE_CLEAR = 2, SND_BOSS = 4, SND_RUSH = 8;

	private final List<Waves.Spawn> pending = new ArrayList<>();
	private float waveTime = 0;
	private int nextId = 1;
	private final List<EnemyKind> incomingRush = new ArrayList<>();

	public TdGame(TdMap map, boolean endless, boolean versus, long seed) {
		this.map = map;
		this.endless = endless || versus;
		this.versus = versus;
		this.seed = seed;
	}

	// ------------------------------------------------------------------ queries
	public Tower towerAt(int tx, int ty) {
		for (Tower t : towers) {
			if (t.tx == tx && t.ty == ty) {
				return t;
			}
		}
		return null;
	}

	public boolean canBuild(int tx, int ty) {
		return map.canBuild(tx, ty) && towerAt(tx, ty) == null;
	}

	public boolean over() {
		return phase == Phase.WON || phase == Phase.LOST;
	}

	public int nextWaveNumber() {
		return wave + 1;
	}

	public int enemiesLeftInWave() {
		return pending.size() + enemies.size();
	}

	public int incomingRushCount() {
		return incomingRush.size();
	}

	// ------------------------------------------------------------------ actions
	public boolean build(TowerKind kind, int tx, int ty) {
		if (over() || !canBuild(tx, ty) || emeralds < kind.cost) {
			return false;
		}
		Tower t = new Tower(kind, tx, ty);
		t.invested = kind.cost;
		emeralds -= kind.cost;
		towers.add(t);
		return true;
	}

	public boolean upgrade(Tower t) {
		if (over() || t == null || t.level >= 3) {
			return false;
		}
		int c = t.kind.upgradeCost(t.level);
		if (emeralds < c) {
			return false;
		}
		emeralds -= c;
		t.invested += c;
		t.level++;
		return true;
	}

	public int sellValue(Tower t) {
		return (int) Math.floor(t.invested * SELL_RATIO);
	}

	public boolean sell(Tower t) {
		if (over() || t == null || !towers.remove(t)) {
			return false;
		}
		emeralds += sellValue(t);
		return true;
	}

	/** Starts the next wave (only between waves). */
	public boolean startWave() {
		if (over() || phase != Phase.PREP) {
			return false;
		}
		wave++;
		phase = Phase.WAVE;
		waveTime = 0;
		pending.clear();
		pending.addAll(Waves.spawns(wave, seed));
		prepTimer = PREP_SECONDS;
		return true;
	}

	public void togglePause() {
		if (!over()) {
			paused = !paused;
		}
	}

	public void toggleSpeed() {
		speed = speed == 1 ? 2 : 1;
	}

	/** Versus: queue rush mobs sent by the opponent; they enter at the start of the path. */
	public void receiveRush(RushKind r) {
		for (int i = 0; i < r.count; i++) {
			incomingRush.add(r.enemy);
		}
		soundEvents |= SND_RUSH;
	}

	/** Versus: cost check and payment for sending a rush. */
	public boolean payRush(RushKind r) {
		if (!versus || over() || emeralds < r.cost) {
			return false;
		}
		emeralds -= r.cost;
		return true;
	}

	public void resign() {
		if (!over()) {
			phase = Phase.LOST;
			lives = 0;
		}
	}

	// ------------------------------------------------------------------ simulation
	/** Advances the game by {@code dt} real seconds (applies speed and pause). */
	public void update(float dt) {
		if (paused || over() || dt <= 0) {
			return;
		}
		dt = Math.min(dt, 0.25f) * speed;
		// fixed small steps keep movement/targeting stable at 2x speed
		float left = dt;
		while (left > 1e-6f && !over()) {
			float step = Math.min(left, 1f / 30f);
			step(step);
			left -= step;
		}
	}

	private void step(float dt) {
		time += dt;
		if (phase == Phase.PREP) {
			prepTimer -= dt;
			if (autoWave || prepTimer <= 0) {
				startWave();
			}
		}
		if (phase == Phase.WAVE) {
			waveTime += dt;
			Iterator<Waves.Spawn> it = pending.iterator();
			while (it.hasNext()) {
				Waves.Spawn s = it.next();
				if (s.time() <= waveTime) {
					spawn(s.kind(), Waves.hpScale(wave), false);
					it.remove();
				} else {
					break;
				}
			}
		}
		// rush mobs trickle in one every 0.35s
		if (!incomingRush.isEmpty()) {
			rushTimer -= dt;
			if (rushTimer <= 0) {
				EnemyKind k = incomingRush.remove(0);
				Enemy e = spawn(k, Waves.hpScale(Math.max(1, wave)) * 1.0f, true);
				e.dist = 0;
				rushTimer = 0.35f;
			}
		}

		moveEnemies(dt);
		fireTowers(dt);
		cleanup();

		for (Iterator<Shot> it = shots.iterator(); it.hasNext();) {
			Shot s = it.next();
			s.age += dt;
			if (s.age >= s.life) {
				it.remove();
			}
		}
		for (Iterator<Popup> it = popups.iterator(); it.hasNext();) {
			Popup p = it.next();
			p.age += dt;
			if (p.age > 1.1f) {
				it.remove();
			}
		}

		if (phase == Phase.WAVE && pending.isEmpty() && enemies.isEmpty() && incomingRush.isEmpty()) {
			wavesCleared = wave;
			int bonus = 20 + wave * 3;
			emeralds += bonus;
			emeraldsEarned += bonus;
			score += 100 * wave;
			soundEvents |= SND_WAVE_CLEAR;
			if (!endless && wave >= Waves.HANDCRAFTED) {
				phase = Phase.WON;
				score += lives * 25;
			} else {
				phase = Phase.PREP;
				prepTimer = PREP_SECONDS;
			}
		}
	}

	private float rushTimer = 0;

	private Enemy spawn(EnemyKind k, float hpMult, boolean rush) {
		Enemy e = new Enemy(nextId++, k, k.hp * hpMult, rush);
		enemies.add(e);
		if (k.boss()) {
			soundEvents |= SND_BOSS;
		}
		return e;
	}

	private void moveEnemies(float dt) {
		for (Enemy e : enemies) {
			if (e.dead || e.leaked) {
				continue;
			}
			if (e.slowTimer > 0) {
				e.slowTimer -= dt;
				if (e.slowTimer <= 0) {
					e.slowFactor = 1f;
				}
			}
			if (e.burnTimer > 0) {
				e.burnTimer -= dt;
				damage(e, e.burnDps * dt, false);
				if (e.dead) {
					continue;
				}
			}
			if (e.kind.regen > 0 && e.hp < e.maxHp) {
				e.hp = Math.min(e.maxHp, e.hp + e.kind.regen * dt * (e.maxHp / e.kind.hp));
			}
			if (e.hurtFlash > 0) {
				e.hurtFlash -= dt;
			}
			e.dist += e.kind.speed * e.slowFactor * dt;
			if (e.dist >= map.length) {
				e.leaked = true;
				lives -= e.kind.leak;
				leaks++;
				soundEvents |= SND_LEAK;
				float[] p = map.posAt(map.length);
				popups.add(new Popup("-" + e.kind.leak, 0xFFFF5555, p[0], p[1]));
				if (lives <= 0) {
					lives = 0;
					phase = Phase.LOST;
				}
			}
		}
	}

	private void fireTowers(float dt) {
		for (Tower t : towers) {
			t.cooldown -= dt;
			if (t.fireAnim > 0) {
				t.fireAnim -= dt;
			}
			if (t.cooldown > 0) {
				continue;
			}
			Enemy target = pickTarget(t);
			if (target == null) {
				continue;
			}
			t.cooldown = t.kind.cooldown;
			t.fireAnim = 0.25f;
			t.lastTarget = target;
			float[] tp = map.posAt(target.dist);
			shots.add(new Shot(t.kind, t.cx(), t.cy(), tp[0], tp[1], t.kind.aoe, t.kind == TowerKind.EVOKER ? 0.45f : 0.22f));
			float dmg = t.damage();
			if (t.kind.aoe > 0) {
				for (Enemy e : enemies) {
					if (e.dead || e.leaked) {
						continue;
					}
					float[] ep = map.posAt(e.dist);
					float dx = ep[0] - tp[0], dy = ep[1] - tp[1];
					if (dx * dx + dy * dy <= t.kind.aoe * t.kind.aoe + 1e-4f) {
						hit(t, e, dmg);
					}
				}
			} else {
				hit(t, target, dmg);
			}
		}
	}

	private void hit(Tower t, Enemy e, float dmg) {
		if (t.kind.slowFactor < 1f) {
			e.slowTimer = Math.max(e.slowTimer, t.kind.slowSeconds);
			e.slowFactor = Math.min(e.slowFactor, t.kind.slowFactor);
		}
		if (t.kind.burnDps > 0) {
			e.burnTimer = BURN_SECONDS;
			e.burnDps = Math.max(e.burnDps, t.kind.burnDps * TowerKind.damageMult(t.level));
		}
		if (t.kind.knockback > 0) {
			e.dist = Math.max(0, e.dist - t.kind.knockback * (e.kind.boss() ? 0.3f : 1f));
		}
		boolean wasAlive = !e.dead;
		damage(e, dmg, true);
		if (wasAlive && e.dead) {
			t.kills++;
		}
	}

	/** Deals damage; {@code credit} false for burn ticks (still rewards the kill). */
	public void damage(Enemy e, float dmg, boolean flash) {
		if (e.dead || e.leaked) {
			return;
		}
		e.hp -= dmg;
		if (flash) {
			e.hurtFlash = 0.15f;
		}
		if (e.hp <= 0) {
			e.dead = true;
			kills++;
			int reward = e.rush ? Math.max(1, e.kind.reward / 2) : e.kind.reward;
			emeralds += reward;
			emeraldsEarned += reward;
			score += Math.round(e.maxHp / 2f) + 5;
		}
	}

	/** Target = enemy in range furthest along the path. */
	public Enemy pickTarget(Tower t) {
		Enemy best = null;
		float r2 = t.range() * t.range();
		for (Enemy e : enemies) {
			if (e.dead || e.leaked) {
				continue;
			}
			float[] p = map.posAt(e.dist);
			float dx = p[0] - t.cx(), dy = p[1] - t.cy();
			if (dx * dx + dy * dy <= r2 && (best == null || e.dist > best.dist)) {
				best = e;
			}
		}
		return best;
	}

	private void cleanup() {
		enemies.removeIf(e -> e.dead || e.leaked);
	}

	/** Spawn a specific enemy directly (tests and debugging). */
	public Enemy spawnForTest(EnemyKind k, float dist, float hpMult) {
		Enemy e = spawn(k, hpMult, false);
		e.dist = dist;
		if (phase == Phase.PREP) {
			phase = Phase.WAVE;
			wave = Math.max(1, wave);
		}
		return e;
	}

	public int pathProgressPercent(Enemy e) {
		return Math.round(100f * e.dist / map.length);
	}
}
