package dev.glchd.breedtimer;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.frog.Tadpole;
import net.minecraft.world.entity.animal.sniffer.Sniffer;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Client-side estimates of breeding cooldowns and baby growth.
 *
 * The client only syncs whether an animal is a baby ({@code getAge()} is -1 or 1) and whether
 * growth is age-locked. Love time and the exact remaining age are server-only. Timers are started
 * from love-heart entity events (id 18) and from a baby appearing next to recently-in-love adults.
 *
 * Vanilla values from 26.3 source: adult cooldown 6000 ticks (5 minutes), baby start age -24000
 * (20 minutes), sniffer baby start age -48000 (40 minutes), love duration 600 ticks, feeding a
 * baby reduces remaining growth by 10%.
 */
public final class BreedTracker {
	public static final int ADULT_COOLDOWN_TICKS = 6000;
	public static final int BABY_GROWTH_TICKS = 24000;
	public static final int SNIFFER_GROWTH_TICKS = 48000;
	public static final int TADPOLE_GROWTH_TICKS = 24000;
	public static final int LOVE_TICKS = 600;
	public static final int FEED_DEBOUNCE_TICKS = 20;
	public static final double BREED_RANGE = 12.0;

	public enum Kind {
		ADULT,
		BABY,
		TADPOLE
	}

	public enum Status {
		UNKNOWN,
		IN_LOVE,
		COOLDOWN,
		READY,
		GROWING,
		GROWTH_LOCKED
	}

	public static final class Entry {
		public final UUID uuid;
		public final String worldKey;
		public Kind kind = Kind.ADULT;
		public Status status = Status.UNKNOWN;
		public int remainingTicks;
		public boolean estimated;
		public long lastSeenTick;
		public long lastLoveTick = Long.MIN_VALUE;
		public long lastFedTick = Long.MIN_VALUE;
		public long firstSeenTick;

		Entry(UUID uuid, String worldKey) {
			this.uuid = uuid;
			this.worldKey = worldKey;
		}
	}

	private static final Map<String, Entry> ENTRIES = new ConcurrentHashMap<>();
	private static long clientTick;
	private static @Nullable String currentWorld = null;

	private BreedTracker() {
	}

	public static void tick(Minecraft mc) {
		clientTick++;
		if (mc.level == null || mc.player == null) {
			currentWorld = null;
			return;
		}
		String world = worldKey(mc);
		currentWorld = world;
		boolean worldTicking = !mc.isPaused() && mc.level.tickRateManager().runsNormally();
		try {
			for (Entity entity : mc.level.entitiesForRendering()) {
				if (entity instanceof Animal animal) {
					syncAnimal(animal, world, worldTicking);
				} else if (entity instanceof Tadpole tadpole) {
					syncTadpole(tadpole, world, worldTicking);
				}
			}
		} catch (Exception e) {
			BreedMod.LOGGER.debug("Tracker scan failed: {}", e.toString());
		}
		prune(world);
	}

	public static void onLoveHearts(Animal animal) {
		try {
			if (animal == null || !animal.level().isClientSide() || animal.isBaby()) {
				return;
			}
			Minecraft mc = Minecraft.getInstance();
			if (mc.level == null) {
				return;
			}
			String world = worldKey(mc);
			Entry entry = getOrCreate(animal.getUUID(), world, Kind.ADULT);
			entry.lastSeenTick = clientTick;
			boolean recentLove = entry.lastLoveTick != Long.MIN_VALUE && clientTick - entry.lastLoveTick <= LOVE_TICKS + 40;
			entry.lastLoveTick = clientTick;
			if (recentLove || entry.status == Status.IN_LOVE) {
				startCooldown(entry, false);
				markNearbyPartners(mc.level, animal, world);
				adoptNearbyNewBabies(mc.level, animal, world);
			} else {
				entry.status = Status.IN_LOVE;
				entry.remainingTicks = LOVE_TICKS;
				entry.estimated = false;
			}
		} catch (Exception e) {
			BreedMod.LOGGER.debug("Love-heart hook failed: {}", e.toString());
		}
	}

	public static void onBabyFed(Animal animal) {
		try {
			if (animal == null || !animal.level().isClientSide() || !animal.isBaby()) {
				return;
			}
			Minecraft mc = Minecraft.getInstance();
			if (mc.level == null) {
				return;
			}
			String world = worldKey(mc);
			Entry entry = getOrCreate(animal.getUUID(), world, Kind.BABY);
			entry.lastSeenTick = clientTick;
			if (entry.lastFedTick != Long.MIN_VALUE && clientTick - entry.lastFedTick < FEED_DEBOUNCE_TICKS) {
				return;
			}
			entry.lastFedTick = clientTick;
			if (entry.status == Status.GROWING || entry.status == Status.GROWTH_LOCKED) {
				// AgeableMob.getSpeedUpSecondsWhenFeeding: 10% of remaining time.
				int reduce = Math.max(1, (int) (entry.remainingTicks * 0.1f));
				entry.remainingTicks = Math.max(0, entry.remainingTicks - reduce * 20);
				if (entry.remainingTicks <= 0 && !isAgeLocked(animal)) {
					entry.status = Status.READY;
					entry.kind = Kind.ADULT;
					entry.remainingTicks = 0;
					entry.estimated = false;
				}
			}
		} catch (Exception e) {
			BreedMod.LOGGER.debug("Feed hook failed: {}", e.toString());
		}
	}

	public static void onEntityLoad(Entity entity) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || entity == null) {
			return;
		}
		String world = worldKey(mc);
		if (entity instanceof Animal animal && animal.isBaby()) {
			Entry existing = ENTRIES.get(key(world, animal.getUUID()));
			if (existing != null && (existing.status == Status.GROWING || existing.status == Status.GROWTH_LOCKED)) {
				existing.lastSeenTick = clientTick;
				return;
			}
			if (tryAdoptNewborn(mc.level, animal, world)) {
				return;
			}
			Entry entry = getOrCreate(animal.getUUID(), world, Kind.BABY);
			entry.lastSeenTick = clientTick;
			if (entry.status != Status.GROWING && entry.status != Status.GROWTH_LOCKED) {
				entry.status = Status.UNKNOWN;
				entry.remainingTicks = 0;
				entry.estimated = true;
			}
		} else if (entity instanceof Tadpole tadpole) {
			Entry existing = ENTRIES.get(key(world, tadpole.getUUID()));
			if (existing == null) {
				Entry entry = getOrCreate(tadpole.getUUID(), world, Kind.TADPOLE);
				entry.status = tadpole.isAgeLocked() ? Status.GROWTH_LOCKED : Status.UNKNOWN;
				entry.estimated = true;
				entry.lastSeenTick = clientTick;
			}
		}
	}

	public static @Nullable Entry get(UUID uuid, String worldKey) {
		return ENTRIES.get(key(worldKey, uuid));
	}

	public static String currentWorldKey() {
		return currentWorld == null ? "" : currentWorld;
	}

	public static String worldKey(Minecraft mc) {
		try {
			if (mc.level == null) {
				return "";
			}
			String dim = mc.level.dimension().identifier().toString();
			ServerData server = mc.getCurrentServer();
			if (server != null && server.ip != null && !server.ip.isBlank()) {
				return "mp:" + server.ip + "|" + dim;
			}
			return "sp:" + dim;
		} catch (Exception e) {
			return "unknown";
		}
	}

	public static int growthTicksFor(Entity entity) {
		if (entity instanceof Sniffer) {
			return SNIFFER_GROWTH_TICKS;
		}
		if (entity instanceof Tadpole) {
			return TADPOLE_GROWTH_TICKS;
		}
		return BABY_GROWTH_TICKS;
	}

	private static void syncAnimal(Animal animal, String world, boolean worldTicking) {
		if (!animal.isAlive()) {
			return;
		}
		Entry entry = ENTRIES.get(key(world, animal.getUUID()));
		boolean baby = animal.isBaby();
		boolean locked = isAgeLocked(animal);
		if (entry == null) {
			if (baby) {
				entry = getOrCreate(animal.getUUID(), world, Kind.BABY);
				entry.status = locked ? Status.GROWTH_LOCKED : Status.UNKNOWN;
				entry.estimated = true;
				entry.firstSeenTick = clientTick;
			} else {
				return;
			}
		}
		entry.lastSeenTick = clientTick;
		if (entry.firstSeenTick == 0) {
			entry.firstSeenTick = clientTick;
		}

		if (baby) {
			entry.kind = Kind.BABY;
			if (locked) {
				entry.status = Status.GROWTH_LOCKED;
			} else if (entry.status == Status.GROWTH_LOCKED) {
				if (entry.remainingTicks > 0) {
					entry.status = Status.GROWING;
				} else {
					entry.status = Status.UNKNOWN;
					entry.estimated = true;
				}
			}
			if (worldTicking && entry.status == Status.GROWING && entry.remainingTicks > 0) {
				entry.remainingTicks--;
				if (entry.remainingTicks <= 0) {
					entry.remainingTicks = 0;
				}
			}
			return;
		}

		// Adult now (or just grew up).
		if (entry.kind == Kind.BABY || entry.kind == Kind.TADPOLE || entry.status == Status.GROWING || entry.status == Status.GROWTH_LOCKED) {
			entry.kind = Kind.ADULT;
			entry.status = Status.READY;
			entry.remainingTicks = 0;
			entry.estimated = false;
			return;
		}
		entry.kind = Kind.ADULT;
		if (worldTicking) {
			if (entry.status == Status.IN_LOVE) {
				if (entry.remainingTicks > 0) {
					entry.remainingTicks--;
				}
				if (entry.remainingTicks <= 0) {
					// Love window ended without a confirmed breed.
					entry.status = Status.UNKNOWN;
					entry.remainingTicks = 0;
					entry.estimated = true;
				}
			} else if (entry.status == Status.COOLDOWN) {
				if (entry.remainingTicks > 0) {
					entry.remainingTicks--;
				}
				if (entry.remainingTicks <= 0) {
					entry.status = Status.READY;
					entry.remainingTicks = 0;
					entry.estimated = false;
				}
			}
		}
	}

	private static void syncTadpole(Tadpole tadpole, String world, boolean worldTicking) {
		if (!tadpole.isAlive()) {
			return;
		}
		Entry entry = getOrCreate(tadpole.getUUID(), world, Kind.TADPOLE);
		entry.lastSeenTick = clientTick;
		entry.kind = Kind.TADPOLE;
		boolean locked = tadpole.isAgeLocked();
		if (locked) {
			entry.status = Status.GROWTH_LOCKED;
		} else if (entry.status == Status.GROWTH_LOCKED) {
			if (entry.remainingTicks > 0) {
				entry.status = Status.GROWING;
			} else {
				entry.status = Status.UNKNOWN;
				entry.estimated = true;
			}
		}
		if (worldTicking && entry.status == Status.GROWING && entry.remainingTicks > 0) {
			entry.remainingTicks--;
		}
	}

	private static boolean tryAdoptNewborn(ClientLevel level, Animal baby, String world) {
		AABB box = baby.getBoundingBox().inflate(BREED_RANGE);
		boolean foundParent = false;
		for (Animal other : level.getEntitiesOfClass(Animal.class, box, a -> a.isAlive() && !a.isBaby() && a != baby)) {
			if (!compatible(baby, other)) {
				continue;
			}
			Entry parent = ENTRIES.get(key(world, other.getUUID()));
			if (parent == null) {
				continue;
			}
			boolean inLove = parent.status == Status.IN_LOVE
				|| (parent.lastLoveTick != Long.MIN_VALUE && clientTick - parent.lastLoveTick <= LOVE_TICKS + 40);
			boolean justBred = parent.status == Status.COOLDOWN
				&& parent.remainingTicks >= ADULT_COOLDOWN_TICKS - 40;
			if (inLove || justBred) {
				startCooldown(parent, false);
				foundParent = true;
			}
		}
		if (!foundParent) {
			return false;
		}
		startGrowth(getOrCreate(baby.getUUID(), world, Kind.BABY), growthTicksFor(baby), false);
		return true;
	}

	private static void markNearbyPartners(ClientLevel level, Animal source, String world) {
		AABB box = source.getBoundingBox().inflate(BREED_RANGE);
		for (Animal other : level.getEntitiesOfClass(Animal.class, box, a -> a.isAlive() && !a.isBaby() && a != source)) {
			if (!compatible(source, other)) {
				continue;
			}
			Entry partner = ENTRIES.get(key(world, other.getUUID()));
			if (partner == null) {
				continue;
			}
			boolean inLove = partner.status == Status.IN_LOVE
				|| (partner.lastLoveTick != Long.MIN_VALUE && clientTick - partner.lastLoveTick <= LOVE_TICKS + 40);
			if (inLove) {
				startCooldown(partner, false);
			}
		}
	}

	private static void adoptNearbyNewBabies(ClientLevel level, Animal parent, String world) {
		AABB box = parent.getBoundingBox().inflate(BREED_RANGE);
		for (Animal other : level.getEntitiesOfClass(Animal.class, box, a -> a.isAlive() && a.isBaby())) {
			if (!compatible(parent, other)) {
				continue;
			}
			Entry baby = ENTRIES.get(key(world, other.getUUID()));
			boolean brandNew = baby == null
				|| baby.firstSeenTick == 0
				|| clientTick - baby.firstSeenTick <= 40
				|| baby.status == Status.UNKNOWN;
			if (brandNew) {
				startGrowth(getOrCreate(other.getUUID(), world, Kind.BABY), growthTicksFor(other), false);
			}
		}
	}

	private static void startCooldown(Entry entry, boolean estimated) {
		entry.kind = Kind.ADULT;
		entry.status = Status.COOLDOWN;
		entry.remainingTicks = ADULT_COOLDOWN_TICKS;
		entry.estimated = estimated;
	}

	private static void startGrowth(Entry entry, int ticks, boolean estimated) {
		entry.kind = entry.kind == Kind.TADPOLE ? Kind.TADPOLE : Kind.BABY;
		entry.status = Status.GROWING;
		entry.remainingTicks = ticks;
		entry.estimated = estimated;
		if (entry.firstSeenTick == 0) {
			entry.firstSeenTick = clientTick;
		}
		entry.lastSeenTick = clientTick;
	}

	private static boolean compatible(Animal a, Animal b) {
		if (a.getType() == b.getType()) {
			return true;
		}
		// Horse + donkey can produce a mule; treat equine parents as related.
		String aId = entityId(a);
		String bId = entityId(b);
		return isEquine(aId) && isEquine(bId);
	}

	private static boolean isEquine(String id) {
		return id.contains("horse") || id.contains("donkey") || id.contains("mule");
	}

	private static String entityId(Entity entity) {
		try {
			return entity.getType().toShortString();
		} catch (Exception e) {
			return entity.getClass().getSimpleName().toLowerCase();
		}
	}

	private static boolean isAgeLocked(Animal animal) {
		try {
			return animal.isAgeLocked();
		} catch (Exception e) {
			return false;
		}
	}

	private static Entry getOrCreate(UUID uuid, String world, Kind kind) {
		return ENTRIES.computeIfAbsent(key(world, uuid), k -> {
			Entry e = new Entry(uuid, world);
			e.kind = kind;
			e.firstSeenTick = clientTick;
			e.lastSeenTick = clientTick;
			return e;
		});
	}

	private static String key(String world, UUID uuid) {
		return world + "#" + uuid;
	}

	private static void prune(String world) {
		// Drop entries that have not been seen in this world for 30 minutes of client ticks.
		long stale = 20L * 60L * 30L;
		Iterator<Map.Entry<String, Entry>> it = ENTRIES.entrySet().iterator();
		while (it.hasNext()) {
			Entry e = it.next().getValue();
			if (e.worldKey.equals(world) && clientTick - e.lastSeenTick > stale) {
				it.remove();
			}
		}
	}
}
