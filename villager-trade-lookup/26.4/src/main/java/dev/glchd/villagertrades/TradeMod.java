package dev.glchd.villagertrades;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class TradeMod implements ClientModInitializer {
	public static final String MOD_ID = "villager_trades";
	public static final Logger LOGGER = LoggerFactory.getLogger("VillagerTrades");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;

	private static UUID lastInteracted;
	private static UUID lastCachedWhileOpen;
	private static String lastWorldKey;

	@Override
	public void onInitializeClient() {
		TradeConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.villager_trades.toggle", InputConstants.KEY_BACKSLASH, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "card"), TradeHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(TradeMod::onTick);
		LOGGER.info("Villager Trade Lookup ready. Toggle with backslash; settings in Mod Hub (F8).");
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (TOGGLE.consumeClick()) {
				TradeConfig cfg = TradeConfig.get();
				cfg.enabled = !cfg.enabled;
				TradeConfig.save();
				say(mc, "Villager Trade Lookup: " + (cfg.enabled ? "ON" : "OFF"), cfg.enabled);
			}
		} else {
			while (TOGGLE.consumeClick()) {
			}
		}

		if (mc.level == null || mc.player == null) {
			if (lastWorldKey != null) {
				TradeCache.save();
				lastWorldKey = null;
			}
			lastInteracted = null;
			lastCachedWhileOpen = null;
			return;
		}

		TradeCache.ensureLoaded(mc);
		lastWorldKey = TradeCache.worldKey(mc);

		if (TradeConfig.get().enabled) {
			rememberUseTarget(mc);
			learnFromOpenMenu(mc);
		}
	}

	private static void rememberUseTarget(Minecraft mc) {
		if (mc.options.keyUse.isDown()) {
			AbstractVillager villager = targetedVillager(mc, 8);
			if (villager != null) {
				lastInteracted = villager.getUUID();
			}
		}
	}

	private static void learnFromOpenMenu(Minecraft mc) {
		if (!(mc.gui.screen() instanceof MerchantScreen screen)) {
			lastCachedWhileOpen = null;
			return;
		}
		if (!(screen.getMenu() instanceof MerchantMenu menu)) {
			return;
		}
		MerchantOffers offers = menu.getOffers();
		if (offers == null || offers.isEmpty()) {
			return;
		}
		AbstractVillager partner = resolveOpenPartner(mc);
		if (partner == null) {
			return;
		}
		String kind = kindOf(partner);
		String name = partner.hasCustomName() ? partner.getName().getString() : "";
		String profession = professionName(partner);
		int level = menu.getTraderLevel() > 0 ? menu.getTraderLevel() : levelOf(partner);
		String levelName = levelName(level);
		TradeCache.remember(partner.getUUID(), kind, name, profession, level, levelName, offers);
		lastCachedWhileOpen = partner.getUUID();
	}

	private static AbstractVillager resolveOpenPartner(Minecraft mc) {
		if (lastInteracted != null) {
			Entity e = mc.level.getEntity(lastInteracted);
			if (e instanceof AbstractVillager villager && villager.isAlive() && mc.player.distanceTo(villager) <= 16) {
				return villager;
			}
		}
		AbstractVillager targeted = targetedVillager(mc, 8);
		if (targeted != null) {
			return targeted;
		}
		return nearestVillager(mc, 8);
	}

	public static AbstractVillager targetedVillager(Minecraft mc, double maxDistance) {
		if (mc.player == null || mc.level == null) {
			return null;
		}
		HitResult hit = mc.hitResult;
		Entity e = null;
		if (hit instanceof EntityHitResult er && er.getEntity() instanceof AbstractVillager) {
			e = er.getEntity();
		} else if (mc.crosshairPickEntity instanceof AbstractVillager) {
			e = mc.crosshairPickEntity;
		}
		if (e instanceof AbstractVillager villager && villager.isAlive() && mc.player.distanceTo(villager) <= maxDistance) {
			return villager;
		}
		return null;
	}

	public static AbstractVillager nearestVillager(Minecraft mc, double maxDistance) {
		if (mc.player == null || mc.level == null) {
			return null;
		}
		AABB box = mc.player.getBoundingBox().inflate(maxDistance);
		AbstractVillager best = null;
		double bestD = maxDistance;
		for (AbstractVillager villager : mc.level.getEntitiesOfClass(AbstractVillager.class, box, v -> v.isAlive())) {
			double d = mc.player.distanceTo(villager);
			if (d < bestD) {
				bestD = d;
				best = villager;
			}
		}
		return best;
	}

	public static String kindOf(AbstractVillager entity) {
		if (entity instanceof WanderingTrader) {
			return "wandering_trader";
		}
		return "villager";
	}

	public static String professionName(AbstractVillager entity) {
		if (entity instanceof WanderingTrader) {
			return "Wandering Trader";
		}
		if (entity instanceof Villager villager) {
			return villager.getVillagerData().profession().value().name().getString();
		}
		return entity.getType().getDescription().getString();
	}

	public static int levelOf(AbstractVillager entity) {
		if (entity instanceof Villager villager) {
			return villager.getVillagerData().level();
		}
		return 0;
	}

	public static String levelName(int level) {
		if (level <= 0) {
			return "";
		}
		return Component.translatable("merchant.level." + Math.min(VillagerData.MAX_VILLAGER_LEVEL, level)).getString();
	}

	public static boolean isUnemployed(AbstractVillager entity) {
		if (!(entity instanceof Villager villager)) {
			return false;
		}
		return villager.getVillagerData().profession().is(VillagerProfession.NONE);
	}

	public static boolean isNitwit(AbstractVillager entity) {
		if (!(entity instanceof Villager villager)) {
			return false;
		}
		return villager.getVillagerData().profession().is(VillagerProfession.NITWIT);
	}

	private static void say(Minecraft mc, String msg, boolean on) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}

	public static UUID lastOpenPartner() {
		return lastCachedWhileOpen;
	}
}
