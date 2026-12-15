package dev.glchd.elytrahud;

import dev.glchd.elytrahud.ui.HudPanel;
import dev.glchd.elytrahud.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class ElytraHud {
	private ElytraHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		ElytraConfig cfg = ElytraConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			return;
		}
		LocalPlayer player = mc.player;
		boolean gliding = player.isFallFlying();
		if (cfg.onlyWhenGliding && !gliding) {
			return;
		}
		if (!gliding && glider(player).isEmpty()) {
			return;
		}
		Font font = mc.font;
		List<HudPanel.Line> lines = new ArrayList<>();
		lines.add(HudPanel.Line.title(gliding ? "Elytra" : "Elytra  (grounded)"));
		if (cfg.showSpeed) {
			double bps = player.getDeltaMovement().length() * 20.0;
			lines.add(HudPanel.Line.of(String.format(Locale.ROOT, "Speed  %.1f b/s", bps), Ui.C_TEXT));
		}
		if (cfg.showAltitude) {
			int y = Mth.floor(player.getY());
			int ground = groundY(player);
			String alt = ground == Integer.MIN_VALUE
				? String.format(Locale.ROOT, "Altitude  Y %d", y)
				: String.format(Locale.ROOT, "Altitude  Y %d  (%d m up)", y, Math.max(0, y - ground));
			lines.add(HudPanel.Line.of(alt, Ui.C_TEXT));
		}
		if (cfg.showPitch) {
			lines.add(HudPanel.Line.of(String.format(Locale.ROOT, "Pitch  %.1f°", player.getXRot()), Ui.C_TEXT));
		}
		if (cfg.showDurability) {
			ItemStack glider = glider(player);
			if (glider.isEmpty()) {
				lines.add(HudPanel.Line.of("Elytra  none", Ui.C_SUB));
			} else if (glider.isDamageableItem()) {
				int max = glider.getMaxDamage();
				int left = max - glider.getDamageValue();
				float pct = max <= 0 ? 1 : left / (float) max;
				int color = pct < 0.15F ? (0xFF000000 | cfg.warnColor) : pct < 0.35F ? Ui.C_WARN : (0xFF000000 | cfg.okColor);
				lines.add(HudPanel.Line.of(String.format(Locale.ROOT, "Durability  %d / %d  (%.0f%%)", left, max, pct * 100), color));
			} else {
				lines.add(HudPanel.Line.of("Durability  unbreakable", 0xFF000000 | cfg.okColor));
			}
		}
		if (cfg.showFireworks) {
			int n = fireworks(player);
			int color = n <= 0 ? (0xFF000000 | cfg.warnColor) : n <= 3 ? Ui.C_WARN : Ui.C_TEXT;
			lines.add(HudPanel.Line.of("Fireworks  " + n, color));
		}
		ElytraPredictor.Forecast forecast = ForecastSafe(cfg, player, gliding);
		if (forecast != null && forecast.kind() != ElytraPredictor.Kind.NONE) {
			String kind = forecast.kind() == ElytraPredictor.Kind.WALL ? "WALL" : "GROUND";
			double sec = forecast.ticks() / 20.0;
			lines.add(HudPanel.Line.of(
				String.format(Locale.ROOT, "CRASH  %s in %.2fs  (%.0f m)", kind, sec, forecast.distance()),
				0xFF000000 | cfg.warnColor
			));
		} else if (cfg.showCrashWarning && gliding) {
			lines.add(HudPanel.Line.of("Path clear", 0xFF000000 | cfg.okColor));
		}
		HudPanel.draw(g, font, cfg.hudX, cfg.hudY, lines, 0xFF000000 | cfg.accentColor, cfg.hudOpacity);
	}

	private static ElytraPredictor.Forecast ForecastSafe(ElytraConfig cfg, LocalPlayer player, boolean gliding) {
		if (!cfg.showCrashWarning || !gliding) {
			return null;
		}
		try {
			return ElytraPredictor.predict(player, cfg.predictTicks);
		} catch (RuntimeException e) {
			return ElytraPredictor.Forecast.CLEAR;
		}
	}

	private static ItemStack glider(LocalPlayer player) {
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			ItemStack stack = player.getItemBySlot(slot);
			if (LivingEntity.canGlideUsing(stack, slot)) {
				return stack;
			}
		}
		ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
		return chest.is(Items.ELYTRA) ? chest : ItemStack.EMPTY;
	}

	private static int fireworks(LocalPlayer player) {
		int n = 0;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (s.is(Items.FIREWORK_ROCKET)) {
				n += s.getCount();
			}
		}
		return n;
	}

	private static int groundY(LocalPlayer player) {
		var level = player.level();
		int x = Mth.floor(player.getX());
		int z = Mth.floor(player.getZ());
		int y = Mth.floor(player.getY()) - 1;
		int min = level.getMinY();
		for (int yy = y; yy >= min && y - yy < 320; yy--) {
			var pos = new net.minecraft.core.BlockPos(x, yy, z);
			if (!level.isLoaded(pos)) {
				return Integer.MIN_VALUE;
			}
			if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
				return yy + 1;
			}
		}
		return Integer.MIN_VALUE;
	}
}
