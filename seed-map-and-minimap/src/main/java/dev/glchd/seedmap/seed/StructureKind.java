package dev.glchd.seedmap.seed;

/** Map categories for structures (several vanilla structure ids share one icon). */
public enum StructureKind {
	VILLAGE("Village", 0xE0A040),
	OUTPOST("Pillager Outpost", 0x7A4A4A),
	MANSION("Woodland Mansion", 0x6B4A2B),
	MONUMENT("Ocean Monument", 0x3CC7C0),
	OCEAN_RUIN("Ocean Ruins", 0x6FA8B0),
	SHIPWRECK("Shipwreck", 0x9A6B3A),
	TREASURE("Buried Treasure", 0xE8C03A),
	DESERT_TEMPLE("Desert Pyramid", 0xE0C070),
	JUNGLE_TEMPLE("Jungle Temple", 0x5FA050),
	SWAMP_HUT("Witch Hut", 0x4A6B3A),
	IGLOO("Igloo", 0xE8F4F8),
	PORTAL("Ruined Portal", 0x9A50D0),
	ANCIENT_CITY("Ancient City", 0x2E7F8F),
	TRAIL_RUINS("Trail Ruins", 0xC0603A),
	TRIAL("Trial Chambers", 0xD07A3A),
	STRONGHOLD("Stronghold", 0x5FBF7F),
	MINESHAFT("Mineshaft", 0x9A9A9A),
	FORTRESS("Nether Fortress", 0xB03030),
	BASTION("Bastion Remnant", 0xD0A030),
	END_CITY("End City", 0xD070C0),
	FOSSIL("Nether Fossil", 0xE8E0C8),
	OTHER("Structure", 0xB0B0B0);

	public final String label;
	public final int color;

	StructureKind(String label, int color) {
		this.label = label;
		this.color = color;
	}

	public static StructureKind of(String path) {
		if (path.startsWith("village")) {
			return VILLAGE;
		}
		if (path.startsWith("pillager_outpost")) {
			return OUTPOST;
		}
		if (path.startsWith("mansion")) {
			return MANSION;
		}
		if (path.startsWith("monument")) {
			return MONUMENT;
		}
		if (path.startsWith("ocean_ruin")) {
			return OCEAN_RUIN;
		}
		if (path.startsWith("shipwreck")) {
			return SHIPWRECK;
		}
		if (path.startsWith("buried_treasure")) {
			return TREASURE;
		}
		if (path.startsWith("desert_pyramid")) {
			return DESERT_TEMPLE;
		}
		if (path.startsWith("jungle_pyramid")) {
			return JUNGLE_TEMPLE;
		}
		if (path.startsWith("swamp_hut")) {
			return SWAMP_HUT;
		}
		if (path.startsWith("igloo")) {
			return IGLOO;
		}
		if (path.startsWith("ruined_portal")) {
			return PORTAL;
		}
		if (path.startsWith("ancient_city")) {
			return ANCIENT_CITY;
		}
		if (path.startsWith("trail_ruins")) {
			return TRAIL_RUINS;
		}
		if (path.startsWith("trial_chambers")) {
			return TRIAL;
		}
		if (path.startsWith("stronghold")) {
			return STRONGHOLD;
		}
		if (path.startsWith("mineshaft")) {
			return MINESHAFT;
		}
		if (path.startsWith("fortress")) {
			return FORTRESS;
		}
		if (path.startsWith("bastion")) {
			return BASTION;
		}
		if (path.startsWith("end_city")) {
			return END_CITY;
		}
		if (path.startsWith("nether_fossil")) {
			return FOSSIL;
		}
		return OTHER;
	}
}
