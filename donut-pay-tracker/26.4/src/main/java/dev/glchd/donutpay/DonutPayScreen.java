package dev.glchd.donutpay;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.donutpay.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Two-tab board: All-Time Payments (default) and Current Auction.
 * Opening F9, /payments, /paytop or /donutpay lands on the all-time leaderboard.
 */
public class DonutPayScreen extends Screen {
	private enum Tab {
		ALL_TIME,
		AUCTION
	}

	private static final class Hit {
		int x, y, w, h;
		@Nullable Runnable left;

		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private final @Nullable Screen parent;
	private Tab tab = Tab.ALL_TIME;
	private PaymentLog.Filter filter = PaymentLog.Filter.ALL;
	private int scroll;
	private int auctionScroll;
	private boolean confirmClear;
	private boolean pickingInventory;
	private boolean syncingFields;
	private int mouseX, mouseY;
	private int px, py, pw, ph;
	private final List<Hit> hits = new ArrayList<>();

	private @Nullable EditBox searchBox;
	private @Nullable EditBox durationBox;
	private @Nullable EditBox minutesBox;
	private @Nullable EditBox secondsBox;

	public DonutPayScreen(@Nullable Screen parent) {
		super(Component.literal("Donut Pay Tracker"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		pw = Math.min(width - 10, 700);
		ph = Math.min(height - 10, 420);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		scroll = 0;
		auctionScroll = 0;

		searchBox = new EditBox(font, 0, 0, 140, 10, Component.literal("Search"));
		searchBox.setBordered(false);
		searchBox.setMaxLength(32);
		searchBox.setHint(Component.literal("Search players").withStyle(ChatFormatting.DARK_GRAY));
		searchBox.setResponder(v -> scroll = 0);
		addRenderableWidget(searchBox);

		durationBox = new EditBox(font, 0, 0, 50, 10, Component.literal("Length"));
		durationBox.setBordered(false);
		durationBox.setMaxLength(10);
		durationBox.setHint(Component.literal("m:ss").withStyle(ChatFormatting.DARK_GRAY));
		durationBox.setResponder(v -> onDurationTyped(v, 'd'));
		addRenderableWidget(durationBox);

		minutesBox = new EditBox(font, 0, 0, 28, 10, Component.literal("Minutes"));
		minutesBox.setBordered(false);
		minutesBox.setMaxLength(3);
		minutesBox.setHint(Component.literal("min").withStyle(ChatFormatting.DARK_GRAY));
		minutesBox.setResponder(v -> onDurationTyped(v, 'm'));
		addRenderableWidget(minutesBox);

		secondsBox = new EditBox(font, 0, 0, 28, 10, Component.literal("Seconds"));
		secondsBox.setBordered(false);
		secondsBox.setMaxLength(2);
		secondsBox.setHint(Component.literal("sec").withStyle(ChatFormatting.DARK_GRAY));
		secondsBox.setResponder(v -> onDurationTyped(v, 's'));
		addRenderableWidget(secondsBox);

		fillDurationFields(DonutPayConfig.get().auctionDurationSec);
		updateFieldVisibility();
	}

	private void updateFieldVisibility() {
		if (searchBox != null) {
			searchBox.setVisible(tab == Tab.ALL_TIME);
		}
		boolean auction = tab == Tab.AUCTION && !pickingInventory;
		if (durationBox != null) {
			durationBox.setVisible(auction);
		}
		if (minutesBox != null) {
			minutesBox.setVisible(auction);
		}
		if (secondsBox != null) {
			secondsBox.setVisible(auction);
		}
	}

	private void fillDurationFields(int totalSec) {
		totalSec = Money.clampDuration(totalSec);
		syncingFields = true;
		if (durationBox != null) {
			durationBox.setValue(Money.formatTime(totalSec));
		}
		if (minutesBox != null) {
			minutesBox.setValue(Integer.toString(totalSec / 60));
		}
		if (secondsBox != null) {
			secondsBox.setValue(String.format("%02d", totalSec % 60));
		}
		syncingFields = false;
	}

	private void onDurationTyped(String value, char source) {
		if (syncingFields) {
			return;
		}
		Integer sec = null;
		if (source == 'd') {
			sec = Money.parseDuration(value);
		} else {
			try {
				int m = minutesBox == null || minutesBox.getValue().isBlank() ? 0 : Integer.parseInt(minutesBox.getValue().trim());
				int s = secondsBox == null || secondsBox.getValue().isBlank() ? 0 : Integer.parseInt(secondsBox.getValue().trim());
				if (m >= 0 && s >= 0 && s <= 59) {
					sec = m * 60 + s;
				}
			} catch (NumberFormatException ignored) {
			}
		}
		if (sec == null) {
			return;
		}
		sec = Money.clampDuration(sec);
		DonutPayConfig cfg = DonutPayConfig.get();
		if (cfg.auctionDurationSec != sec) {
			cfg.setDuration(sec);
			DonutPayConfig.save();
		}
		if (source != 'd' && durationBox != null) {
			syncingFields = true;
			durationBox.setValue(Money.formatTime(sec));
			syncingFields = false;
		}
		if (source == 'd') {
			syncingFields = true;
			if (minutesBox != null) {
				minutesBox.setValue(Integer.toString(sec / 60));
			}
			if (secondsBox != null) {
				secondsBox.setValue(String.format("%02d", sec % 60));
			}
			syncingFields = false;
		}
	}

	private void setDuration(int sec) {
		sec = Money.clampDuration(sec);
		DonutPayConfig cfg = DonutPayConfig.get();
		cfg.setDuration(sec);
		DonutPayConfig.save();
		fillDurationFields(sec);
	}

	private void setTab(Tab next) {
		if (tab == next) {
			return;
		}
		tab = next;
		pickingInventory = false;
		confirmClear = false;
		unfocusFields();
		updateFieldVisibility();
	}

	private void unfocusFields() {
		if (getFocused() instanceof EditBox box) {
			box.setFocused(false);
		}
		setFocused(null);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		DonutPayConfig.save();
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		AuctionState.get().tick();
		g.fill(0, 0, width, height, Ui.C_DIM);
		Ui.rrb(g, px - 1, py - 1, pw + 2, ph + 2, 6, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		drawHeader(g);
		if (tab == Tab.ALL_TIME) {
			drawAllTime(g);
		} else if (pickingInventory) {
			drawInventoryPicker(g);
		} else {
			drawAuction(g);
		}
		drawFooter(g);
		updateFieldVisibility();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		super.extractRenderState(g);
	}

	private void drawHeader(GuiGraphicsExtractor g) {
		Ui.rr(g, px + 8, py + 8, 3, 12, 1, Ui.C_ACCENT);
		g.text(font, Component.literal("Donut Pay Tracker").withStyle(ChatFormatting.BOLD), px + 16, py + 10, Ui.C_TEXT, false);

		int cx = px + pw - 22;
		iconButton(g, cx, py + 6, "×", this::onClose, "Close");
		iconButton(g, cx - 18, py + 6, "⚙", () -> Minecraft.getInstance().gui.setScreen(new DonutPaySettingsScreen(this)), "Settings");

		int tabY = py + 28;
		int tabX = px + 10;
		tabX += tabChip(g, tabX, tabY, "All-Time Payments", tab == Tab.ALL_TIME, () -> setTab(Tab.ALL_TIME));
		tabX += 6;
		tabChip(g, tabX, tabY, "Current Auction", tab == Tab.AUCTION, () -> setTab(Tab.AUCTION));
		g.fill(px + 8, py + 48, px + pw - 8, py + 49, 0xFF23232F);
	}

	private int tabChip(GuiGraphicsExtractor g, int x, int y, String label, boolean selected, Runnable onClick) {
		int w = font.width(label) + 16;
		boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 16;
		int fill = selected ? Ui.C_ACCENT : (hover ? 0xFF2B2B3B : 0xFF1E1E2A);
		int border = selected ? 0xFF7FAAFF : (hover ? 0xFF4A4A62 : Ui.C_CARD_BORDER);
		Ui.rrb(g, x, y, w, 16, 4, fill, border);
		g.text(font, label, x + 8, y + 4, selected ? 0xFFFFFFFF : Ui.C_TEXT, false);
		hit(x, y, w, 16, onClick);
		return w;
	}

	private void iconButton(GuiGraphicsExtractor g, int x, int y, String label, Runnable onClick, String tipIgnored) {
		boolean hover = mouseX >= x && mouseX < x + 14 && mouseY >= y && mouseY < y + 14;
		Ui.rr(g, x, y, 14, 14, 4, hover ? 0xFF5A2D35 : 0xFF23232F);
		int tw = font.width(label);
		g.text(font, label, x + (14 - tw) / 2, y + 3, hover ? 0xFFFF8080 : Ui.C_SUB, false);
		hit(x, y, 14, 14, onClick);
	}

	// ============================================================================================ All-Time Payments
	private void drawAllTime(GuiGraphicsExtractor g) {
		int y = py + 56;
		int x = px + 10;
		for (PaymentLog.Filter f : PaymentLog.Filter.values()) {
			x += chip(g, x, y, f.label, filter == f, () -> {
				filter = f;
				scroll = 0;
			}) + 5;
		}
		int searchX = px + pw - 10 - 150;
		placeField(g, searchBox, searchX, y, 150);
		y += 22;

		String query = searchBox == null ? "" : searchBox.getValue();
		List<PaymentLog.Rank> ranks = PaymentLog.leaderboard(filter, query);
		g.text(font, ranks.size() + " player" + (ranks.size() == 1 ? "" : "s") + "  ·  " + PaymentLog.size() + " payments saved", px + 12, y, Ui.C_SUB, false);
		y += 12;

		int listTop = y;
		int listBottom = py + ph - 28;
		int rowH = 22;
		int headerH = 14;
		g.text(font, "#", px + 14, listTop, Ui.C_SUB, false);
		g.text(font, "Player", px + 52, listTop, Ui.C_SUB, false);
		g.text(font, "Total", px + pw - 160, listTop, Ui.C_SUB, false);
		g.text(font, "Pays", px + pw - 70, listTop, Ui.C_SUB, false);
		int rowsTop = listTop + headerH;
		int viewH = listBottom - rowsTop;
		int maxScroll = Math.max(0, ranks.size() * rowH - viewH);
		scroll = Math.max(0, Math.min(maxScroll, scroll));

		g.enableScissor(px + 8, rowsTop, px + pw - 8, listBottom);
		if (ranks.isEmpty()) {
			g.text(font, "No payments yet. Incoming Donut SMP payments are logged automatically.", px + 14, rowsTop + 10, Ui.C_SUB, false);
			g.text(font, "Try /payments test  or  /donutpay test Steve 2M", px + 14, rowsTop + 22, Ui.C_SUB, false);
		} else {
			for (int i = 0; i < ranks.size(); i++) {
				int ry = rowsTop + i * rowH - scroll;
				if (ry + rowH < rowsTop || ry > listBottom) {
					continue;
				}
				drawRankRow(g, ranks.get(i), px + 10, ry, pw - 20, rowH);
			}
		}
		g.disableScissor();

		if (maxScroll > 0) {
			drawScrollbar(g, px + pw - 9, rowsTop, viewH, ranks.size() * rowH, scroll);
		}
	}

	private void drawRankRow(GuiGraphicsExtractor g, PaymentLog.Rank rank, int x, int y, int w, int h) {
		boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		if (hover) {
			Ui.rr(g, x, y, w, h, 3, Ui.C_HOVER);
		}
		int placeColor = switch (rank.place()) {
			case 1 -> 0xFFFFD24A;
			case 2 -> 0xFFC0C8D8;
			case 3 -> 0xFFE09A5A;
			default -> Ui.C_SUB;
		};
		String place = String.valueOf(rank.place());
		g.text(font, place, x + 6, y + 7, placeColor, false);
		HeadRenderer.draw(g, rank.player(), x + 28, y + 3, 16);
		String name = ellipsize(rank.player(), w - 200);
		g.text(font, name, x + 50, y + 7, Ui.C_TEXT, false);
		String total = Money.format(rank.total());
		g.text(font, total, x + w - 150, y + 7, Ui.C_GOOD, false);
		g.text(font, Integer.toString(rank.count()), x + w - 62, y + 7, Ui.C_SUB, false);
	}

	// ============================================================================================ Current Auction
	private void drawAuction(GuiGraphicsExtractor g) {
		AuctionState auction = AuctionState.get();
		DonutPayConfig cfg = DonutPayConfig.get();
		int y = py + 56;
		int x = px + 10;

		// Item + mode
		Ui.rrb(g, x, y, 40, 40, 5, Ui.C_CARD, Ui.C_CARD_BORDER);
		ItemStack item = auction.item();
		if (!item.isEmpty()) {
			drawScaledItem(g, item, x + 4, y + 4, 32);
		} else {
			g.text(font, "?", x + 16, y + 16, Ui.C_SUB, false);
		}
		String itemName = item.isEmpty() ? "No item — use held or pick from inventory" : item.getHoverName().getString();
		g.text(font, ellipsize(itemName, pw - 280), x + 48, y + 4, Ui.C_TEXT, false);
		int bx = x + 48;
		bx += chip(g, bx, y + 18, "Use held", false, this::useHeldItem) + 5;
		bx += chip(g, bx, y + 18, "Pick inventory", false, () -> pickingInventory = true) + 5;
		if (!item.isEmpty()) {
			chip(g, bx, y + 18, "Clear item", false, () -> auction.setItem(ItemStack.EMPTY));
		}

		int modeX = px + pw - 10;
		int lootW = font.width(AuctionState.Mode.LOOT_DROP.label) + 16;
		int blockW = font.width(AuctionState.Mode.BLOCK_AUCTION.label) + 16;
		modeX -= lootW;
		chip(g, modeX, y + 2, AuctionState.Mode.LOOT_DROP.label, auction.mode() == AuctionState.Mode.LOOT_DROP,
			() -> auction.setMode(AuctionState.Mode.LOOT_DROP));
		modeX -= blockW + 5;
		chip(g, modeX, y + 2, AuctionState.Mode.BLOCK_AUCTION.label, auction.mode() == AuctionState.Mode.BLOCK_AUCTION,
			() -> auction.setMode(AuctionState.Mode.BLOCK_AUCTION));
		y += 46;

		// Timer + duration controls
		AuctionState.Phase phase = auction.phase();
		int remain = auction.remainingSeconds();
		int timerColor = switch (phase) {
			case RUNNING -> remain <= 10 ? Ui.C_BAD : Ui.C_GOOD;
			case PAUSED -> Ui.C_WARN;
			case ENDED -> Ui.C_BAD;
			case IDLE -> Ui.C_TEXT;
		};
		String timerLabel = switch (phase) {
			case RUNNING -> Money.formatTime(remain);
			case PAUSED -> "Paused  " + Money.formatTime(remain);
			case ENDED -> "Ended";
			case IDLE -> "Ready  " + Money.formatTime(remain);
		};
		g.text(font, Component.literal(timerLabel).withStyle(ChatFormatting.BOLD), px + 12, y + 4, timerColor, false);

		int cx = px + 110;
		if (phase == AuctionState.Phase.RUNNING) {
			cx += chip(g, cx, y, "Pause", false, auction::pause) + 5;
		} else if (phase == AuctionState.Phase.ENDED) {
			cx += chip(g, cx, y, "Start new", false, auction::start) + 5;
		} else {
			cx += chip(g, cx, y, phase == AuctionState.Phase.PAUSED ? "Resume" : "Start", false, auction::start) + 5;
		}
		cx += chip(g, cx, y, "Reset", false, auction::reset) + 5;
		cx += chip(g, cx, y, "+30s", false, () -> auction.addSeconds(30)) + 10;

		g.text(font, "Length", cx, y + 4, Ui.C_SUB, false);
		cx += 38;
		placeField(g, minutesBox, cx, y, 30);
		g.text(font, "m", cx + 32, y + 4, Ui.C_SUB, false);
		cx += 42;
		placeField(g, secondsBox, cx, y, 30);
		g.text(font, "s", cx + 32, y + 4, Ui.C_SUB, false);
		cx += 46;
		placeField(g, durationBox, cx, y, 52);
		y += 20;
		int px0 = px + 110;
		for (int preset : new int[] {30, 60, 120, 300, 600}) {
			String lab = preset < 60 ? preset + "s" : (preset / 60) + "m";
			boolean sel = cfg.auctionDurationSec == preset && phase == AuctionState.Phase.IDLE;
			px0 += chip(g, px0, y, lab, sel, () -> setDuration(preset)) + 5;
		}
		y += 20;

		// Leaders for THIS auction only
		AuctionState.Bidder overall = auction.overallLeader();
		AuctionState.Bidder hot = auction.windowLeader();
		Ui.rrb(g, px + 10, y, pw - 20, 28, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
		if (phase == AuctionState.Phase.ENDED) {
			if (overall == null) {
				g.text(font, "Auction ended — no bids", px + 16, y + 10, Ui.C_SUB, false);
			} else {
				HeadRenderer.draw(g, overall.player(), px + 16, y + 6, 16);
				g.text(font, "Winner  " + overall.player() + "  " + Money.format(overall.total()), px + 38, y + 10, Ui.C_WARN, false);
			}
		} else {
			String overallText = overall == null ? "Highest this auction: none yet" : "Highest this auction: " + overall.player() + "  " + Money.format(overall.total());
			g.text(font, ellipsize(overallText, pw / 2 - 30), px + 16, y + 4, Ui.C_TEXT, false);
			String hotText = hot == null
				? "Top in last " + cfg.bidWindowSec + "s: none"
				: "Top in last " + cfg.bidWindowSec + "s: " + hot.player() + "  " + Money.format(hot.total());
			g.text(font, ellipsize(hotText, pw / 2 - 30), px + 16, y + 15, Ui.C_ACCENT, false);
			int wx = px + pw - 12;
			int[] windows = {30, 60, 120};
			for (int i = windows.length - 1; i >= 0; i--) {
				int wsec = windows[i];
				String lab = wsec < 60 ? wsec + "s" : (wsec / 60) + "m window";
				int ww = font.width(lab) + 12;
				wx -= ww;
				chip(g, wx, y + 6, lab, cfg.bidWindowSec == wsec, () -> {
					cfg.setWindow(wsec);
					DonutPayConfig.save();
				});
				wx -= 5;
			}
		}
		y += 34;

		g.text(font, "This auction only — starts at zero each time you press Start. All-time totals stay on the other tab.", px + 12, y, Ui.C_SUB, false);
		y += 12;

		List<AuctionState.Bidder> leaders = auction.bidLeaders();
		int listTop = y;
		int listBottom = py + ph - 28;
		int rowH = 22;
		g.text(font, "#", px + 14, listTop, Ui.C_SUB, false);
		g.text(font, "Bidder", px + 52, listTop, Ui.C_SUB, false);
		g.text(font, "This auction", px + pw - 160, listTop, Ui.C_SUB, false);
		g.text(font, "Bids", px + pw - 70, listTop, Ui.C_SUB, false);
		int rowsTop = listTop + 14;
		int viewH = listBottom - rowsTop;
		int maxScroll = Math.max(0, leaders.size() * rowH - viewH);
		auctionScroll = Math.max(0, Math.min(maxScroll, auctionScroll));
		g.enableScissor(px + 8, rowsTop, px + pw - 8, listBottom);
		if (leaders.isEmpty()) {
			String msg = phase == AuctionState.Phase.IDLE
				? "Press Start to begin an auction. Payments during it appear here."
				: "Waiting for bids…";
			g.text(font, msg, px + 14, rowsTop + 10, Ui.C_SUB, false);
		} else {
			for (int i = 0; i < leaders.size(); i++) {
				int ry = rowsTop + i * rowH - auctionScroll;
				if (ry + rowH < rowsTop || ry > listBottom) {
					continue;
				}
				AuctionState.Bidder b = leaders.get(i);
				boolean isHot = hot != null && hot.player().equalsIgnoreCase(b.player());
				boolean isTop = overall != null && overall.player().equalsIgnoreCase(b.player());
				if (isTop) {
					Ui.rr(g, px + 10, ry, pw - 20, rowH, 3, 0x22FFD24A);
				} else if (isHot) {
					Ui.rr(g, px + 10, ry, pw - 20, rowH, 3, 0x184F8CFF);
				}
				PaymentLog.Rank fake = new PaymentLog.Rank(i + 1, b.player(), b.total(), b.count());
				drawRankRow(g, fake, px + 10, ry, pw - 20, rowH);
			}
		}
		g.disableScissor();
		if (maxScroll > 0) {
			drawScrollbar(g, px + pw - 9, rowsTop, viewH, leaders.size() * rowH, auctionScroll);
		}
	}

	private void drawInventoryPicker(GuiGraphicsExtractor g) {
		g.text(font, "Click an item to showcase it on the auction board", px + 14, py + 56, Ui.C_SUB, false);
		chip(g, px + pw - 80, py + 54, "Cancel", false, () -> pickingInventory = false);

		Minecraft mc = Minecraft.getInstance();
		List<ItemStack> items = new ArrayList<>();
		if (mc.player != null) {
			Inventory inv = mc.player.getInventory();
			for (ItemStack stack : inv.getNonEquipmentItems()) {
				if (!stack.isEmpty()) {
					items.add(stack);
				}
			}
			ItemStack off = inv.getItem(Inventory.SLOT_OFFHAND);
			if (!off.isEmpty()) {
				items.add(off);
			}
		}
		int gridX = px + 14;
		int gridY = py + 76;
		int cell = 24;
		int cols = Math.max(1, (pw - 28) / cell);
		if (items.isEmpty()) {
			g.text(font, "Your inventory is empty.", px + 14, gridY, Ui.C_SUB, false);
			return;
		}
		for (int i = 0; i < items.size(); i++) {
			int cx = gridX + (i % cols) * cell;
			int cy = gridY + (i / cols) * cell;
			if (cy + cell > py + ph - 24) {
				break;
			}
			ItemStack stack = items.get(i);
			boolean hover = mouseX >= cx && mouseX < cx + cell - 2 && mouseY >= cy && mouseY < cy + cell - 2;
			Ui.rrb(g, cx, cy, 22, 22, 3, hover ? 0xFF2B2B3B : Ui.C_CARD, hover ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
			g.item(stack, cx + 3, cy + 3);
			g.itemDecorations(font, stack, cx + 3, cy + 3);
			ItemStack chosen = stack.copy();
			hit(cx, cy, 22, 22, () -> {
				AuctionState.get().setItem(chosen);
				pickingInventory = false;
			});
		}
	}

	private void useHeldItem() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		ItemStack held = mc.player.getInventory().getSelectedItem();
		if (!held.isEmpty()) {
			AuctionState.get().setItem(held);
		}
	}

	private void drawScaledItem(GuiGraphicsExtractor g, ItemStack stack, int x, int y, int size) {
		float scale = size / 16f;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		g.item(stack, 0, 0);
		g.pose().popMatrix();
	}

	private void drawFooter(GuiGraphicsExtractor g) {
		g.fill(px + 8, py + ph - 20, px + pw - 8, py + ph - 19, 0xFF23232F);
		String left = DonutPayMod.OPEN_MENU.getTranslatedKeyMessage().getString() + " close   ·   /payments   ·   Esc";
		g.text(font, left, px + 12, py + ph - 14, Ui.C_SUB, false);
		if (tab == Tab.ALL_TIME) {
			if (confirmClear) {
				int bx = px + pw - 12;
				int wYes = font.width("Yes, clear") + 14;
				int wNo = font.width("Cancel") + 14;
				bx -= wYes;
				chip(g, bx, py + ph - 17, "Yes, clear", false, () -> {
					PaymentLog.clear();
					confirmClear = false;
					scroll = 0;
				});
				bx -= wNo + 5;
				chip(g, bx, py + ph - 17, "Cancel", false, () -> confirmClear = false);
			} else {
				int w = font.width("Clear log…") + 14;
				chip(g, px + pw - 12 - w, py + ph - 17, "Clear log…", false, () -> confirmClear = true);
			}
		}
	}

	private void placeField(GuiGraphicsExtractor g, EditBox box, int x, int y, int w) {
		if (box == null) {
			return;
		}
		Ui.rrb(g, x, y, w, 16, 5, 0xFF14141C, box.isFocused() ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		box.setX(x + 4);
		box.setY(y + 4);
		box.setWidth(w - 8);
		box.setVisible(true);
	}


	private int chip(GuiGraphicsExtractor g, int x, int y, String label, boolean selected, Runnable onClick) {
		int w = font.width(label) + 14;
		boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 16;
		int fill = selected ? Ui.C_ACCENT : (hover ? 0xFF2B2B3B : 0xFF1E1E2A);
		int border = selected ? 0xFF7FAAFF : (hover ? 0xFF4A4A62 : Ui.C_CARD_BORDER);
		Ui.rrb(g, x, y, w, 16, 4, fill, border);
		g.text(font, label, x + 7, y + 4, selected ? 0xFFFFFFFF : Ui.C_TEXT, false);
		hit(x, y, w, 16, onClick);
		return w;
	}

	private void hit(int x, int y, int w, int h, Runnable left) {
		Hit hit = new Hit();
		hit.x = x;
		hit.y = y;
		hit.w = w;
		hit.h = h;
		hit.left = left;
		hits.add(hit);
	}

	private void drawScrollbar(GuiGraphicsExtractor g, int x, int y, int h, int total, int scr) {
		if (total <= h) {
			return;
		}
		Ui.rr(g, x, y, 3, h, 1, Ui.C_TRACK);
		int thumb = Math.max(16, (int) (h * (h / (float) total)));
		int ty = y + (int) ((h - thumb) * (scr / (float) Math.max(1, total - h)));
		Ui.rr(g, x, ty, 3, thumb, 1, Ui.C_ACCENT);
	}

	private String ellipsize(String s, int maxW) {
		if (maxW <= 8 || font.width(s) <= maxW) {
			return s;
		}
		String e = "…";
		int n = s.length();
		while (n > 0 && font.width(s.substring(0, n) + e) > maxW) {
			n--;
		}
		return n <= 0 ? e : s.substring(0, n) + e;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (Hit h : hits) {
				if (h.contains(mx, my) && h.left != null) {
					unfocusFields();
					h.left.run();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		int step = (int) Math.round(-scrollY * 20);
		if (tab == Tab.ALL_TIME) {
			scroll = Math.max(0, scroll + step);
		} else {
			auctionScroll = Math.max(0, auctionScroll + step);
		}
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		boolean typing = getFocused() instanceof EditBox box && box.isFocused();
		if (event.key() == InputConstants.KEY_ESCAPE) {
			if (pickingInventory) {
				pickingInventory = false;
				return true;
			}
			if (confirmClear) {
				confirmClear = false;
				return true;
			}
			if (typing) {
				unfocusFields();
				return true;
			}
			onClose();
			return true;
		}
		if (!typing && DonutPayMod.OPEN_MENU.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}
}
