package dev.glchd.donutpay;

import dev.glchd.donutpay.ui.ThemedScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Settings in the Entity ESP style. Opened from Mod Hub / Mod Menu and from the tracker. */
public class DonutPaySettingsScreen extends ThemedScreen {
	private boolean confirmClear;

	public DonutPaySettingsScreen(@Nullable Screen parent) {
		super("Donut Pay Tracker", parent);
	}

	@Override
	protected String subtitle() {
		return "payments, auction and HUD";
	}

	@Override
	protected void build() {
		DonutPayConfig c = DonutPayConfig.get();
		master(() -> c.trackingEnabled, v -> c.trackingEnabled = v, "Log incoming Donut SMP payments");

		Section track = section("PAYMENTS");
		toggle(track, "Log payments", () -> c.trackingEnabled, v -> c.trackingEnabled = v,
			"Reads incoming chat and system messages matching the pattern below");
		textField(track, "Payment message pattern", () -> c.paymentPattern, v -> c.paymentPattern = v,
			"regex, group 1 = player, group 2 = amount", 256,
			"Default matches \"Steve paid you $ 1.5K\". Edit this if Donut SMP changes the wording.");
		buttons(track, new String[] {"Reset pattern", "Test: Steve $1.5K", "Open tracker"},
			new Runnable[] {
				() -> {
					c.paymentPattern = PaymentParser.DEFAULT_PATTERN;
					rebuild();
				},
				() -> DonutPayMod.injectTest("Steve", "1.5K"),
				() -> Minecraft.getInstance().gui.setScreen(new DonutPayScreen(this))
			},
			new String[] {
				"Restore the Donut SMP default regex",
				"Inject a fake payment so you can preview the board",
				"Open the leaderboard and auction board"
			});
		info(track, "Payments logged", () -> Integer.toString(PaymentLog.size()));
		if (confirmClear) {
			buttons(track, new String[] {"Cancel", "Yes, clear the log"},
				new Runnable[] {
					() -> {
						confirmClear = false;
						rebuild();
					},
					() -> {
						PaymentLog.clear();
						confirmClear = false;
						rebuild();
					}
				},
				new String[] {null, "This cannot be undone"});
		} else {
			buttons(track, new String[] {"Clear payment log…"},
				new Runnable[] {
					() -> {
						confirmClear = true;
						rebuild();
					}
				},
				new String[] {"Asks for confirmation first"});
		}

		Section auction = section("AUCTION DEFAULTS");
		info(auction, "Last length used", () -> Money.formatTime(c.auctionDurationSec));
		textField(auction, "Auction length", () -> Money.formatTime(c.auctionDurationSec), v -> {
				Integer sec = Money.parseDuration(v);
				if (sec != null) {
					c.setDuration(sec);
				}
			}, "2:30 or 150 or 2m30s", 16,
			"Minutes and seconds. Used the next time you press Start. Remembered between restarts.");
		buttons(auction, new String[] {"30s", "1m", "2m", "5m", "10m"},
			new Runnable[] {
				() -> setDuration(30),
				() -> setDuration(60),
				() -> setDuration(120),
				() -> setDuration(300),
				() -> setDuration(600)
			},
			new String[] {"30 seconds", "1 minute", "2 minutes", "5 minutes", "10 minutes"});
		slider(auction, "Top-bidder window", 5, 300, 5, () -> c.bidWindowSec, v -> c.setWindow((int) v), " s",
			"Highlights who paid the most in the last this many seconds during an auction");
		toggle(auction, "Show auction section", () -> c.auctionSectionVisible, v -> {
			c.auctionSectionVisible = v;
			AuctionState.get().setSectionVisible(v);
		}, "The item, timer and live bids at the top of the tracker");
		segmented(auction, "Mode", AuctionState.Mode.values(), c::mode, m -> {
			c.setMode(m);
			AuctionState.get().setMode(m);
		}, "Label shown on the board and the stream HUD");

		Section hud = section("STREAM HUD");
		toggle(hud, "Show HUD overlay", () -> c.hudEnabled, v -> c.hudEnabled = v,
			"Item, timer and top bidder, visible on stream. Key: " + DonutPayMod.TOGGLE_HUD.getTranslatedKeyMessage().getString());
		slider(hud, "Opacity", 20, 100, 5, () -> Math.round(c.hudOpacity * 100), v -> c.hudOpacity = (float) (v / 100.0), " %", null);
		slider(hud, "Position X", 0, 800, 2, () -> c.hudX, v -> c.hudX = (int) v, " px", "From the left of the screen");
		slider(hud, "Position Y", 0, 450, 2, () -> c.hudY, v -> c.hudY = (int) v, " px", "From the top of the screen");
		color(hud, "Accent color", () -> c.accentColor, v -> c.accentColor = v & 0xFFFFFF, 0x4F8CFF, null);

		Section keys = section("KEYS");
		keyInfo(keys, "Open the tracker", DonutPayMod.OPEN_MENU);
		keyInfo(keys, "Toggle stream HUD", DonutPayMod.TOGGLE_HUD);
	}

	private void setDuration(int sec) {
		DonutPayConfig c = DonutPayConfig.get();
		c.setDuration(sec);
		rebuild();
	}

	private void rebuild() {
		Minecraft.getInstance().gui.setScreen(new DonutPaySettingsScreen(parent));
	}

	@Override
	protected void save() {
		DonutPayConfig.save();
		AuctionState.get().hydrate(DonutPayConfig.get());
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return DonutPayMod.OPEN_MENU.matches(event);
	}

	@Override
	protected String footerLeft() {
		return DonutPayMod.OPEN_MENU.getTranslatedKeyMessage().getString() + " close   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return PaymentLog.size() + " logged";
	}
}
