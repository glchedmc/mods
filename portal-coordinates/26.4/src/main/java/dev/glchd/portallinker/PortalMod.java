package dev.glchd.portallinker;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PortalMod implements ClientModInitializer {
	public static final String MOD_ID = "portal_linker";
	public static final Logger LOGGER = LoggerFactory.getLogger("PortalLinker");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;

	private static Identifier lastDimension;
	private static int saveCooldown;

	@Override
	public void onInitializeClient() {
		PortalConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.portal_linker.toggle", InputConstants.KEY_V, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), PortalHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(PortalMod::onTick);
		LOGGER.info("Portal Coordinates ready. Toggle with V; settings in Mod Hub (F8).");
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (TOGGLE.consumeClick()) {
				PortalConfig cfg = PortalConfig.get();
				cfg.enabled = !cfg.enabled;
				PortalConfig.save();
				say(mc, "Portal Coordinates: " + (cfg.enabled ? "ON" : "OFF"), cfg.enabled);
			}
		} else {
			while (TOGGLE.consumeClick()) {
			}
		}
		if (mc.level == null || mc.player == null || !PortalConfig.get().enabled) {
			lastDimension = null;
			return;
		}
		Identifier dim = mc.level.dimension().identifier();
		if (lastDimension != null && !lastDimension.equals(dim)) {
			// Just arrived: remember the portal we walked out of, if we are standing in or next to one.
			rememberNearby(mc, 4);
			PortalConfig.save();
		}
		lastDimension = dim;

		if (saveCooldown > 0) {
			saveCooldown--;
		}
		if (isInOrNextToPortal(mc, mc.player.blockPosition()) || lookingAtPortal(mc)) {
			rememberNearby(mc, 8);
			if (saveCooldown <= 0) {
				PortalConfig.save();
				saveCooldown = 40;
			}
		}
	}

	private static void rememberNearby(Minecraft mc, int range) {
		BlockPos origin = mc.player.blockPosition();
		BlockPos found = findPortal(mc.level, origin, range);
		if (found == null) {
			return;
		}
		PortalConfig.get().remember(mc.level.dimension().identifier().toString(), found.getX(), found.getY(), found.getZ());
	}

	public static BlockPos findPortal(Level level, BlockPos origin, int range) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		BlockPos best = null;
		int bestD = Integer.MAX_VALUE;
		for (int dx = -range; dx <= range; dx++) {
			for (int dy = -range; dy <= range; dy++) {
				for (int dz = -range; dz <= range; dz++) {
					cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
					if (!level.isLoaded(cursor)) {
						continue;
					}
					if (level.getBlockState(cursor).getBlock() instanceof NetherPortalBlock || level.getBlockState(cursor).is(Blocks.NETHER_PORTAL)) {
						int d = dx * dx + dy * dy + dz * dz;
						if (d < bestD) {
							bestD = d;
							best = cursor.immutable();
						}
					}
				}
			}
		}
		return best;
	}

	private static boolean isInOrNextToPortal(Minecraft mc, BlockPos pos) {
		for (BlockPos p : new BlockPos[] {pos, pos.below(), pos.above(), pos.north(), pos.south(), pos.east(), pos.west()}) {
			if (mc.level.isLoaded(p) && (mc.level.getBlockState(p).getBlock() instanceof NetherPortalBlock || mc.level.getBlockState(p).is(Blocks.NETHER_PORTAL))) {
				return true;
			}
		}
		return false;
	}

	private static boolean lookingAtPortal(Minecraft mc) {
		if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit) {
			return mc.level.isLoaded(hit.getBlockPos())
				&& (mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof NetherPortalBlock
					|| mc.level.getBlockState(hit.getBlockPos()).is(Blocks.NETHER_PORTAL));
		}
		return false;
	}

	/** Linked XZ in the other dimension (Y is unchanged). Null if this is not Overworld/Nether. */
	public static Linked linkFor(Level level, BlockPos here) {
		ResourceKey<Level> dim = level.dimension();
		if (dim == Level.OVERWORLD) {
			int x = Math.floorDiv(here.getX(), 8);
			int z = Math.floorDiv(here.getZ(), 8);
			return new Linked(Level.NETHER.identifier().toString(), "the Nether", x, here.getY(), z, 8.0);
		}
		if (dim == Level.NETHER) {
			return new Linked(Level.OVERWORLD.identifier().toString(), "the Overworld", here.getX() * 8, here.getY(), here.getZ() * 8, 1.0 / 8.0);
		}
		return null;
	}

	public record Linked(String dimension, String dimensionLabel, int x, int y, int z, double scaleFromHere) {
	}

	private static void say(Minecraft mc, String msg, boolean on) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}
}
