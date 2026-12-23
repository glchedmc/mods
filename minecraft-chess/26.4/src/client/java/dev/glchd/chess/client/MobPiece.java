package dev.glchd.chess.client;

import dev.glchd.chess.core.ChessEngine;

/** Selectable Minecraft mobs for each chess piece slot (all textured with real vanilla Minecraft textures). */
public enum MobPiece {
	TECHNOBLADE("Technoblade"),
	ALBINO_DRAGON("Albino Dragon"),
	ENDER_DRAGON("Ender Dragon"),
	VILLAGER("Villager"),
	ZOMBIE("Zombie"),
	IRON_GOLEM("Iron Golem"),
	PIGLIN("Piglin"),
	HORSE("Horse"),
	SKELETON_HORSE("Skeleton Horse"),
	EVOKER("Evoker"),
	WITCH("Witch"),
	CREEPER("Creeper"),
	SKELETON("Skeleton"),
	WITHER_SKELETON("Wither Skeleton"),
	ENDERMAN("Enderman"),
	PILLAGER("Pillager"),
	STEVE("Steve"),
	ALEX("Alex");

	public final String label;

	MobPiece(String label) {
		this.label = label;
	}

	public static MobPiece defaultFor(boolean white, int type) {
		return switch (type) {
			case ChessEngine.PAWN -> white ? VILLAGER : ZOMBIE;
			case ChessEngine.KNIGHT -> white ? HORSE : SKELETON_HORSE;
			case ChessEngine.BISHOP -> white ? EVOKER : WITCH;
			case ChessEngine.ROOK -> white ? IRON_GOLEM : PIGLIN;
			case ChessEngine.QUEEN -> white ? ALBINO_DRAGON : ENDER_DRAGON;
			case ChessEngine.KING -> TECHNOBLADE;
			default -> VILLAGER;
		};
	}

	public static MobPiece byName(String name, MobPiece fallback) {
		if (name == null || name.isEmpty()) {
			return fallback;
		}
		try {
			return valueOf(name);
		} catch (Exception e) {
			return fallback;
		}
	}

	public MobPiece step(int delta) {
		MobPiece[] vals = values();
		return vals[Math.floorMod(ordinal() + delta, vals.length)];
	}
}
