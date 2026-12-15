package dev.glchd.chaostools;

import com.mojang.serialization.Codec;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;

/** Per-item counters stored on the tool itself. */
public final class ModComponents {
	/** Debt: banked credits from worthless blocks. */
	public static final DataComponentType<Integer> DEBT = reg("debt");
	/** Interest: deposits since the last payout. */
	public static final DataComponentType<Integer> INTEREST = reg("interest");

	private ModComponents() {
	}

	private static DataComponentType<Integer> reg(String name) {
		return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Identifier.fromNamespaceAndPath(ChaosToolsMod.MOD_ID, name),
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
	}

	public static void init() {
		// referencing the class runs the static initialisers above
	}
}
