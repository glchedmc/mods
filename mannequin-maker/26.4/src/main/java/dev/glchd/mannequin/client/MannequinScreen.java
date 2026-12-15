package dev.glchd.mannequin.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.mannequin.Gear;
import dev.glchd.mannequin.Loadout;
import dev.glchd.mannequin.MannequinMakerClient;
import dev.glchd.mannequin.Profiles;
import dev.glchd.mannequin.net.Packets;
import dev.glchd.mannequin.ui.ThemedScreen;
import dev.glchd.mannequin.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jspecify.annotations.Nullable;

public class MannequinScreen extends ThemedScreen {
	private static final EquipmentSlot[] SLOTS = {
		EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
	};
	private static final String[] SLOT_LABELS = {"Helm", "Chest", "Legs", "Boots", "Main", "Off"};

	final Loadout loadout = new Loadout();
	private String query = "";
	private boolean combat;
	private boolean nameVisible = true;
	private boolean invulnerable;
	private boolean facePlayer = true;
	private boolean lineMode = true;
	private int lineCount = 10;
	private String lineCountText = "10";
	private int rows = 2;
	private int cols = 5;
	private String rowsText = "2";
	private String colsText = "5";
	private boolean snapEight = true;
	private boolean randomSkins;
	private int tab;
	private int targetMode; // 0 all, 1 last, 2 looking, 3 name
	private String targetName = "";
	private int actionAmount = 10;
	private String actionAmountText = "10";
	private boolean loop;
	private boolean queueMode;
	private final List<Packets.ActionStep> sequence = new ArrayList<>();
	private @Nullable Mannequin preview;
	private String previewKey = "";

	public MannequinScreen(@Nullable Screen parent) {
		super("Mannequin Maker", parent);
	}

	@Override
	protected int preferredWidth() {
		return 680;
	}

	@Override
	protected int preferredHeight() {
		// Tall enough for Maker (player, formation, behavior, loadout) and Control
		// to show without scrolling at GUI scale 1 on 1280x720 / scale 2 on 1080p.
		return 560;
	}

	@Override
	protected int rightPaneWidth(int panelWidth) {
		return tab == 0 ? 200 : 0;
	}

	@Override
	protected String subtitle() {
		return tab == 0 ? "Search a name or UUID, then summon or give a head" : "Walk, run, turn and pose your mannequins";
	}

	@Override
	protected String footerRight() {
		return "F6 menu";
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return MannequinMakerClient.OPEN_MENU != null && MannequinMakerClient.OPEN_MENU.matches(event);
	}

	@Override
	protected void save() {
	}

	private void rebuild() {
		clearWidgets();
		init();
	}

	@Override
	protected void build() {
		var menu = section("");
		row(menu, 20, (g, x, y, w) -> {
			chip(g, x + 8, y + 2, 70, 16, "Maker", tab == 0, () -> {
				tab = 0;
				rebuild();
			}, "Summon, gear and formations");
			chip(g, x + 82, y + 2, 70, 16, "Control", tab == 1, () -> {
				tab = 1;
				rebuild();
			}, "Walk, run, turn and more");
		});
		if (tab == 0) {
			buildMaker();
		} else {
			buildControl();
		}
	}

	private void buildMaker() {
		var player = section("Player");
		textField(player, "Name or UUID", () -> query, v -> query = v, "e.g. Dream", 36,
			"A Minecraft username, or a dashed or undashed UUID");
		buttons(player, new String[] {"Summon Mannequin", "Give Head", "Clear mine"}, new Runnable[] {
			this::sendSummon, this::sendHead, this::sendClear
		}, new String[] {
			"Spawn one mannequin in front of you with the current loadout",
			"Give yourself that player's head",
			"Remove the mannequins you made (loaded ones, including lines and grids)"
		});

		var form = section("Formation");
		row(form, 20, (g, x, y, w) -> {
			chip(g, x + 8, y + 2, 56, 16, "Line", lineMode, () -> {
				lineMode = true;
				rebuild();
			}, "Spawn in a straight line, one per block");
			chip(g, x + 68, y + 2, 56, 16, "Grid", !lineMode, () -> {
				lineMode = false;
				rebuild();
			}, "Spawn in a rows × columns block, 1 block apart");
		});
		if (lineMode) {
			slider(form, "Count", 1, 500, 1, () -> lineCount, v -> {
				lineCount = (int) Math.round(v);
				lineCountText = Integer.toString(lineCount);
			}, "", "How many mannequins, 1 to 500");
			textField(form, "Count", () -> lineCountText, this::setLineCountText, "1–500", 4, "Exact count");
		} else {
			textField(form, "Rows (forward)", () -> rowsText, this::setRowsText, "rows", 3, "Rows going forward, away from you");
			textField(form, "Columns (side)", () -> colsText, this::setColsText, "cols", 3, "Columns to the side");
			info(form, "Total", () -> {
				int t = rows * cols;
				return t + (t > 500 ? "  (cap is 500)" : "");
			});
		}
		segmented(form, "Path", new String[] {"8-dir snap", "Exact look"}, () -> snapEight ? 0 : 1, v -> snapEight = v == 0,
			lineMode ? "Snap to N/NE/E/… or follow your look exactly, including pitch" : "Snap the grid to 8 directions, or use your exact yaw");
		toggle(form, "Random skins", () -> randomSkins, v -> randomSkins = v,
			"Use different player skins (online players, plus random defaults) along the formation");
		buttons(form, new String[] {lineMode ? "Summon Line" : "Summon Grid"}, new Runnable[] {
			lineMode ? this::sendLine : this::sendGrid
		}, new String[] {lineMode
			? "Spawn a line starting in front of you, sitting on the ground"
			: "Spawn a grid: rows go forward, columns go to the side"});

		var behavior = section("Behavior");
		segmented(behavior, "Mode", new String[] {"Dummy", "Combat"}, () -> combat ? 1 : 0, v -> combat = v == 1,
			"Dummy stands still with no AI. Combat raises a shield and pops totems.");
		toggle(behavior, "Name tag", () -> nameVisible, v -> nameVisible = v, "Show the player's name above the mannequin");
		toggle(behavior, "Invulnerable", () -> invulnerable, v -> invulnerable = v, "Can't be damaged");
		toggle(behavior, "Face me", () -> facePlayer, v -> facePlayer = v, "Rotate toward you when idle");

		var gear = section("Loadout");
		buttons(gear, new String[] {"Max Netherite", "Shield", "Totem"}, new Runnable[] {
			() -> {
				if (minecraft != null && minecraft.level != null) {
					loadout.fillNetherite(minecraft.level.registryAccess());
				}
			},
			() -> {
				if (minecraft != null && minecraft.level != null) {
					loadout.fillShield(minecraft.level.registryAccess());
				}
			},
			() -> loadout.fillTotem()
		}, new String[] {
			"Full netherite with Protection IV, Unbreaking III, Mending, plus Thorns / Feather Falling / Depth Strider",
			"Put a max-enchanted shield in the offhand (or main hand if the offhand is in use)",
			"Put a totem in the offhand. Extra totems restock automatically."
		});
		row(gear, 44, this::drawSlots);
		slider(gear, "Totem stock", 0, 64, 1, () -> loadout.totemStock, v -> loadout.totemStock = (int) Math.round(v), "",
			"Extra totems to re-equip after one pops");
		note(gear, "Click a slot to pick any item. Right-click clears it. Use held item is in the picker.");
	}

	private void buildControl() {
		var target = section("Target");
		segmented(target, "Who", new String[] {"All", "Last line/grid", "Looking", "Name / ID"},
			() -> targetMode, v -> targetMode = v, "Which of your mannequins should act");
		textField(target, "Name or ID", () -> targetName, v -> targetName = v, "Player name or UUID", 36,
			"Used when Name / ID is selected");
		slider(target, "N (blocks / degrees)", 1, 180, 1, () -> actionAmount, v -> {
			actionAmount = (int) Math.round(v);
			actionAmountText = Integer.toString(actionAmount);
		}, "", "Walk/run distance in blocks, or turn degrees");
		textField(target, "N", () -> actionAmountText, this::setAmountText, "amount", 4, "Exact amount");
		toggle(target, "Loop / infinite", () -> loop, v -> loop = v, "Repeat the action or sequence until you press Stop");
		toggle(target, "Queue mode", () -> queueMode, v -> queueMode = v,
			"On: action buttons add to a sequence. Off: they play immediately.");

		var seq = section("Sequence");
		row(seq, Math.max(22, 16 + 16 * ((Math.max(1, sequence.size()) + 2) / 3)), (g, x, y, w) -> {
			if (sequence.isEmpty()) {
				g.text(font, "No steps yet. Turn on Queue and click actions, then Play.", x + 8, y + 6, Ui.C_SUB, false);
				return;
			}
			int cx = x + 8, cy = y + 2;
			for (int i = 0; i < sequence.size(); i++) {
				Packets.ActionStep step = sequence.get(i);
				String label = (i + 1) + " " + step.type() + fmtAmt(step);
				int tw = Math.min(font.width(label) + 12, 90);
				int idx = i;
				chip(g, cx, cy, tw, 14, label, false, () -> sequence.remove(idx), "Click to remove this step");
				cx += tw + 4;
				if (cx + 80 > x + w - 8) {
					cx = x + 8;
					cy += 16;
				}
			}
		});
		buttons(seq, new String[] {"Play once", "Loop sequence", "Stop", "Clear queue"}, new Runnable[] {
			() -> sendSequence(false),
			() -> sendSequence(true),
			() -> sendNow("stop", 0, false),
			() -> sequence.clear()
		}, new String[] {
			"Play the queued steps once",
			"Repeat the queued steps until Stop",
			"Stop all targeted mannequins",
			"Empty the sequence list"
		});

		var acts = section("Actions");
		buttons(acts, new String[] {"Walk N", "Run N", "Walk back", "Turn left 90"}, new Runnable[] {
			() -> act("walk", actionAmount),
			() -> act("run", actionAmount),
			() -> act("back", actionAmount),
			() -> act("turn", -90)
		}, new String[] {
			"Walk forward N blocks with real walking animation",
			"Sprint N blocks, with sprint particles and animation",
			"Walk backward N blocks",
			"Turn 90° left"
		});
		buttons(acts, new String[] {"Turn right 90", "Turn around 180", "Face me", "Swing sword"}, new Runnable[] {
			() -> act("turn", 90),
			() -> act("turn", 180),
			() -> act("face", 0),
			() -> act("swing", 1)
		}, new String[] {
			"Turn 90° right",
			"Turn 180°",
			"Turn to face you",
			"Play a sword arm-swing"
		});
		buttons(acts, new String[] {"Block (toggle)", "Jump", "Sneak (toggle)", "Stop"}, new Runnable[] {
			() -> act("block", 0),
			() -> act("jump", 1),
			() -> act("sneak", 0),
			() -> sendNow("stop", 0, false)
		}, new String[] {
			"Raise or lower the shield and hold it",
			"Jump once",
			"Crouch or stand up",
			"Halt movement, lower the shield, and clear the queue"
		});
		note(acts, "Movement paths over flat ground and can step up 1 block. Stop cancels a loop.");
	}

	private void drawSlots(GuiGraphicsExtractor g, int x, int y, int w) {
		int slotW = 28;
		int gap = 6;
		int total = SLOTS.length * slotW + (SLOTS.length - 1) * gap;
		int sx = x + Math.max(8, (w - total) / 2);
		for (int i = 0; i < SLOTS.length; i++) {
			int slx = sx + i * (slotW + gap);
			int sly = y + 2;
			ItemStack stack = loadout.get(SLOTS[i]);
			Hit h = hit(slx, sly, slotW, 36);
			boolean hov = h != null && h.contains(mouseX, mouseY);
			Ui.rrb(g, slx, sly, slotW, 28, 4, hov ? 0xFF2B2B3B : Ui.C_CARD, hov ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
			if (!stack.isEmpty()) {
				g.item(stack, slx + 6, sly + 6);
				g.itemDecorations(font, stack, slx + 6, sly + 6);
			}
			String lab = SLOT_LABELS[i];
			g.text(font, lab, slx + (slotW - font.width(lab)) / 2, sly + 29, Ui.C_SUB, false);
			if (h != null) {
				int idx = i;
				h.left = () -> Minecraft.getInstance().gui.setScreen(new ItemPickerScreen(this, SLOTS[idx], loadout));
				h.right = () -> loadout.set(SLOTS[idx], ItemStack.EMPTY);
				h.tip("Click to change " + SLOT_LABELS[i], "Right-click to clear");
			}
		}
	}

	@Override
	protected void drawRightPane(GuiGraphicsExtractor g) {
		if (tab != 0) {
			return;
		}
		Ui.rrb(g, rx, ry, rw, rh, 6, Ui.C_CARD, Ui.C_CARD_BORDER);
		String label = Profiles.suggestPreviewLabel(query);
		g.text(font, clip(label, rw - 16), rx + 8, ry + 8, Ui.C_TEXT, false);
		int head = 24;
		int hx = rx + (rw - head) / 2;
		int hy = ry + 22;
		try {
			if (!query.isBlank()) {
				if (Profiles.looksLikeUuid(query)) {
					var id = Profiles.parseUuid(query);
					if (id.isPresent()) {
						PlayerFaceExtractor.extractRenderState(g, ResolvableProfile.createUnresolved(id.get()), hx, hy, head);
					} else {
						PlayerFaceExtractor.extractRenderState(g, DefaultPlayerSkin.getDefaultSkin(), hx, hy, head);
					}
				} else {
					PlayerFaceExtractor.extractRenderState(g, ResolvableProfile.createUnresolved(query.trim()), hx, hy, head);
				}
			} else {
				PlayerFaceExtractor.extractRenderState(g, DefaultPlayerSkin.getDefaultSkin(), hx, hy, head);
			}
		} catch (Exception e) {
			PlayerFaceExtractor.extractRenderState(g, DefaultPlayerSkin.getDefaultSkin(), hx, hy, head);
		}
		updatePreview();
		if (preview != null) {
			int x0 = rx + 10;
			int y0 = hy + head + 8;
			int x1 = rx + rw - 10;
			int y1 = ry + rh - 10;
			try {
				net.minecraft.client.gui.screens.social.EntityPortraitWidget.extractEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, 55f, 0.05F, preview);
			} catch (Exception e) {
				g.text(font, "Preview unavailable", rx + 10, ry + rh - 18, Ui.C_SUB, false);
			}
		} else {
			g.text(font, "Join a world to see a preview", rx + 10, ry + rh - 18, Ui.C_SUB, false);
		}
	}

	private void updatePreview() {
		Minecraft mc = minecraft;
		if (mc == null || mc.level == null) {
			preview = null;
			return;
		}
		String key = query.trim();
		if (preview == null || preview.level() != mc.level) {
			preview = EntityTypes.MANNEQUIN.create(mc.level, EntitySpawnReason.COMMAND);
			// ClientLevel does not assign entity IDs (Level.getNextEntityId() returns 0).
			// Item/armor rendering calls entity.getId() and crashes if the id is still 0.
			if (preview != null) {
				preview.setId(0x40000000);
			}
			previewKey = "";
		}
		if (preview == null) {
			return;
		}
		if (!key.equals(previewKey)) {
			previewKey = key;
			if (Profiles.looksLikeUuid(key)) {
				Profiles.parseUuid(key).ifPresentOrElse(
					id -> preview.setComponent(DataComponents.PROFILE, ResolvableProfile.createUnresolved(id)),
					() -> {});
			} else if (!key.isEmpty()) {
				preview.setComponent(DataComponents.PROFILE, ResolvableProfile.createUnresolved(key));
			}
			preview.setCustomName(Component.literal(labelOr(key, "Mannequin")));
			preview.setCustomNameVisible(nameVisible);
		}
		preview.setItemSlot(EquipmentSlot.HEAD, loadout.head.copy());
		preview.setItemSlot(EquipmentSlot.CHEST, loadout.chest.copy());
		preview.setItemSlot(EquipmentSlot.LEGS, loadout.legs.copy());
		preview.setItemSlot(EquipmentSlot.FEET, loadout.feet.copy());
		preview.setItemSlot(EquipmentSlot.MAINHAND, loadout.mainhand.copy());
		preview.setItemSlot(EquipmentSlot.OFFHAND, loadout.offhand.copy());
	}

	@Override
	public void removed() {
		preview = null;
		super.removed();
	}

	private String controlTarget() {
		return switch (targetMode) {
			case 1 -> "line";
			case 2 -> "looking";
			case 3 -> targetName.isBlank() ? "all" : targetName.trim();
			default -> "all";
		};
	}

	private void act(String type, double amount) {
		if (queueMode) {
			sequence.add(new Packets.ActionStep(type, amount));
		} else {
			sendNow(type, amount, loop);
		}
	}

	private void sendSequence(boolean looped) {
		if (sequence.isEmpty()) {
			status("Queue some actions first, or turn Queue off and click an action.");
			return;
		}
		if (!canSend()) {
			return;
		}
		ClientPlayNetworking.send(new Packets.DoRequest(controlTarget(), looped, List.copyOf(sequence)));
	}

	private void sendNow(String type, double amount, boolean looped) {
		if (!canSend()) {
			return;
		}
		ClientPlayNetworking.send(new Packets.DoRequest(controlTarget(), looped, List.of(new Packets.ActionStep(type, amount))));
	}

	private void sendSummon() {
		if (!requireQuery() || !canSend()) {
			return;
		}
		ClientPlayNetworking.send(new Packets.SummonRequest(
			query.trim(), combat, nameVisible, invulnerable, facePlayer, loadout.totemStock,
			loadout.head, loadout.chest, loadout.legs, loadout.feet, loadout.mainhand, loadout.offhand));
	}

	private void sendHead() {
		if (!requireQuery() || !canSend()) {
			return;
		}
		ClientPlayNetworking.send(new Packets.GiveHeadRequest(query.trim()));
	}

	private void sendClear() {
		if (!canSend()) {
			return;
		}
		ClientPlayNetworking.send(new Packets.ClearRequest());
	}

	private void sendLine() {
		if (!requireQuery() || !canSend()) {
			return;
		}
		int count = Math.max(1, Math.min(500, lineCount));
		ClientPlayNetworking.send(new Packets.LineRequest(
			query.trim(), count, snapEight, randomSkins, combat, nameVisible, invulnerable, facePlayer, loadout.totemStock,
			loadout.head, loadout.chest, loadout.legs, loadout.feet, loadout.mainhand, loadout.offhand));
	}

	private void sendGrid() {
		if (!requireQuery() || !canSend()) {
			return;
		}
		if ((long) rows * (long) cols > 500) {
			status("A grid can have at most 500 mannequins (rows × columns).");
			return;
		}
		ClientPlayNetworking.send(new Packets.GridRequest(
			query.trim(), Math.max(1, rows), Math.max(1, cols), snapEight, randomSkins,
			combat, nameVisible, invulnerable, facePlayer, loadout.totemStock,
			loadout.head, loadout.chest, loadout.legs, loadout.feet, loadout.mainhand, loadout.offhand));
	}

	private boolean requireQuery() {
		if (Profiles.normalize(query).isEmpty()) {
			status("Enter a player name or UUID first.");
			return false;
		}
		return true;
	}

	private boolean canSend() {
		if (minecraft == null || minecraft.getConnection() == null) {
			status("Join a world first.");
			return false;
		}
		if (!ClientPlayNetworking.canSend(Packets.SummonRequest.TYPE)) {
			status("This world doesn't have Mannequin Maker. It works in singleplayer, LAN, or a server with the mod.");
			return false;
		}
		return true;
	}

	private void status(String msg) {
		if (minecraft != null && minecraft.player != null) {
			minecraft.player.sendSystemMessage(Component.literal(msg));
		}
	}

	private void setLineCountText(String v) {
		lineCountText = v;
		try {
			lineCount = Math.max(1, Math.min(500, Integer.parseInt(v.trim())));
		} catch (NumberFormatException ignored) {
		}
	}

	private void setRowsText(String v) {
		rowsText = v;
		try {
			rows = Math.max(1, Math.min(500, Integer.parseInt(v.trim())));
		} catch (NumberFormatException ignored) {
		}
	}

	private void setColsText(String v) {
		colsText = v;
		try {
			cols = Math.max(1, Math.min(500, Integer.parseInt(v.trim())));
		} catch (NumberFormatException ignored) {
		}
	}

	private void setAmountText(String v) {
		actionAmountText = v;
		try {
			actionAmount = Integer.parseInt(v.trim());
		} catch (NumberFormatException ignored) {
		}
	}

	private static String fmtAmt(Packets.ActionStep step) {
		if (step.amount() == 0 && (step.type().equals("face") || step.type().equals("stop") || step.type().equals("block") || step.type().equals("sneak"))) {
			return "";
		}
		if (Math.abs(step.amount() - Math.rint(step.amount())) < 1.0e-6) {
			return " " + (int) Math.rint(step.amount());
		}
		return " " + step.amount();
	}

	private static String labelOr(String key, String fallback) {
		return key == null || key.isBlank() ? fallback : key;
	}
}
