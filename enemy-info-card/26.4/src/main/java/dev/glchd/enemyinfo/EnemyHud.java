package dev.glchd.enemyinfo;

import dev.glchd.enemyinfo.ui.HudPanel;
import dev.glchd.enemyinfo.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

public final class EnemyHud {
	private EnemyHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		EnemyConfig cfg = EnemyConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			return;
		}
		Player target = targetedPlayer(mc, cfg);
		if (target == null) {
			return;
		}
		Font font = mc.font;
		List<HudPanel.Line> lines = new ArrayList<>();
		lines.add(HudPanel.Line.title(target.getGameProfile().name()));
		if (cfg.showHealth) {
			float health = target.getHealth();
			float max = Math.max(1.0F, target.getMaxHealth());
			float abs = target.getAbsorptionAmount();
			boolean known = health > 0.0F || !target.isAlive();
			if (!known) {
				lines.add(HudPanel.Line.of("Health  hidden", Ui.C_SUB));
			} else {
				float hearts = health / 2.0F;
				float maxHearts = max / 2.0F;
				String text = String.format(Locale.ROOT, "Health  %.1f / %.1f hearts", hearts, maxHearts);
				if (abs > 0) {
					text += String.format(Locale.ROOT, "  +%.1f gold", abs / 2.0F);
				}
				float pct = Math.clamp(health / max, 0, 1);
				int color = pct > 0.5F ? (0xFF000000 | cfg.okColor) : pct > 0.25F ? (0xFF000000 | cfg.warnColor) : Ui.C_BAD;
				lines.add(HudPanel.Line.of(text, color));
			}
		}
		if (cfg.showArmor) {
			addSlot(lines, cfg, "Helmet", target.getItemBySlot(EquipmentSlot.HEAD));
			addSlot(lines, cfg, "Chest", target.getItemBySlot(EquipmentSlot.CHEST));
			addSlot(lines, cfg, "Legs", target.getItemBySlot(EquipmentSlot.LEGS));
			addSlot(lines, cfg, "Boots", target.getItemBySlot(EquipmentSlot.FEET));
		}
		if (cfg.showHands) {
			addSlot(lines, cfg, "Main hand", target.getMainHandItem());
			addSlot(lines, cfg, "Offhand", target.getOffhandItem());
		}
		if (cfg.showDistance) {
			double d = mc.player.distanceTo(target);
			lines.add(HudPanel.Line.of(String.format(Locale.ROOT, "Distance  %.1f m", d), Ui.C_SUB));
		}
		int sw = g.guiWidth();
		int sh = g.guiHeight();
		int w = HudPanel.width(font, lines);
		int h = HudPanel.height(font, lines);
		int x = Math.clamp(sw / 2 + cfg.panelOffsetX, 2, Math.max(2, sw - w - 2));
		int y = Math.clamp(sh / 2 + cfg.panelOffsetY, 2, Math.max(2, sh - h - 2));
		HudPanel.draw(g, font, x, y, lines, 0xFF000000 | cfg.accentColor, cfg.panelOpacity);
	}

	private static void addSlot(List<HudPanel.Line> lines, EnemyConfig cfg, String label, ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			lines.add(HudPanel.Line.of(label + "  —", Ui.C_SUB));
			return;
		}
		String name = stack.getHoverName().getString();
		if (stack.getCount() > 1) {
			name = stack.getCount() + "× " + name;
		}
		boolean glint = stack.hasFoil() || !stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty();
		if (glint) {
			name += "  ✦";
		}
		String dur = "";
		int color = Ui.C_TEXT;
		if (cfg.showDurability && stack.isDamageableItem() && stack.getMaxDamage() > 0) {
			int max = stack.getMaxDamage();
			int left = max - stack.getDamageValue();
			// Some servers send undamaged stacks; still show the number we have.
			float pct = left / (float) max;
			dur = String.format(Locale.ROOT, "  %d/%d", left, max);
			if (pct < 0.15F) {
				color = Ui.C_BAD;
			} else if (pct < 0.35F) {
				color = 0xFF000000 | cfg.warnColor;
			}
		}
		lines.add(HudPanel.Line.of(label + "  " + name + dur, color));
	}

	private static Player targetedPlayer(Minecraft mc, EnemyConfig cfg) {
		HitResult hit = mc.hitResult;
		Entity e = null;
		if (hit instanceof EntityHitResult er && er.getEntity() instanceof Player p) {
			e = p;
		} else if (mc.crosshairPickEntity instanceof Player p) {
			e = p;
		}
		if (!(e instanceof Player player)) {
			return null;
		}
		if (!cfg.includeSelf && player == mc.player) {
			return null;
		}
		if (mc.player.distanceTo(player) > cfg.maxDistance) {
			return null;
		}
		return player;
	}
}
