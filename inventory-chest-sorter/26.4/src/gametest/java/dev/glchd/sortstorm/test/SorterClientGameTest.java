package dev.glchd.sortstorm.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.sortstorm.HubControl;
import dev.glchd.sortstorm.SortButton;
import dev.glchd.sortstorm.SortEngine;
import dev.glchd.sortstorm.SortStormConfig;
import dev.glchd.sortstorm.SortStormScreen;
import dev.glchd.sortstorm.SortButtons;
import dev.glchd.sortstorm.SortStormMod;
import dev.glchd.sortstorm.search.ItemMatcher;
import dev.glchd.sortstorm.search.LegacyGuard;
import dev.glchd.sortstorm.search.SearchConfig;
import dev.glchd.sortstorm.search.SearchHooks;
import dev.glchd.sortstorm.editor.EnchantPickerScreen;
import dev.glchd.sortstorm.editor.ItemPickerScreen;
import dev.glchd.sortstorm.editor.LayoutEditorScreen;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.gamerules.GameRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SorterClientGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("SorterTest");
	private static final Path OUT = Path.of("/workspace/port-26.4/test-out/sorter-1.3.2-test");
	private static final int SCALE = 2;
	private static final BlockPos CHEST = new BlockPos(0, 65, 3);
	private final List<String> results = new ArrayList<>();
	private int pass, fail;

	private void ok(boolean cond, String what) {
		if (cond) {
			pass++;
		} else {
			fail++;
		}
		results.add((cond ? "PASS  " : "FAIL  ") + what);
		LOG.info("[test] {} {}", cond ? "PASS" : "FAIL", what);
	}

	private void info(String s) {
		results.add("INFO  " + s);
		LOG.info("[test] INFO {}", s);
	}

	private void shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> mc.gui.toastManager().clear());
		ctx.waitTicks(2);
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}

	/** Real mouse click at GUI coordinates (cursor move + left button press through the input system). */
	private void click(ClientGameTestContext ctx, int[] gui, String what) {
		if (gui == null) {
			ok(false, "control found: " + what);
			return;
		}
		ctx.getInput().setCursorPos(gui[0] * SCALE + 1, gui[1] * SCALE + 1);
		ctx.waitTicks(1);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(3);
	}

	private int[] ctl(ClientGameTestContext ctx, String name) {
		ctx.waitTicks(1);
		return ctx.computeOnClient(mc -> mc.gui.screen() instanceof LayoutEditorScreen ed ? ed.control(name) : null);
	}

	private void edClick(ClientGameTestContext ctx, String name) {
		click(ctx, ctl(ctx, name), name);
	}

	private int[] floating(ClientGameTestContext ctx, String id) {
		return ctx.computeOnClient(mc -> {
			if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> s)) {
				return null;
			}
			for (GuiEventListener l : s.children()) {
				if (l instanceof SortButton b && b.id.equals(id)) {
					return new int[] {b.getX() + b.getWidth() / 2, b.getY() + b.getHeight() / 2};
				}
			}
			return null;
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	private static String id(ItemStack s) {
		return s.isEmpty() ? "empty" : BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
	}

	private String inv(TestSingleplayerContext sp, int slot) {
		return sp.getServer().computeOnServer(s -> id(player(s).getInventory().getItem(slot)));
	}

	private String invSnapshot(TestSingleplayerContext sp) {
		return sp.getServer().computeOnServer(s -> {
			StringBuilder b = new StringBuilder();
			for (int i = 0; i <= 40; i++) {
				ItemStack st = player(s).getInventory().getItem(i);
				b.append(i).append('=').append(id(st)).append(st.isEmpty() ? "" : "x" + st.getCount()).append(' ');
			}
			return b.toString().trim();
		});
	}

	private static ItemStack ench(MinecraftServer s, Item item, ResourceKey<Enchantment> key, int level) {
		ItemStack st = new ItemStack(item);
		st.enchant(s.overworld().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key), level);
		return st;
	}

	private void setInv(TestSingleplayerContext sp, java.util.function.Function<MinecraftServer, Map<Integer, ItemStack>> items) {
		sp.getServer().runOnServer(s -> {
			ServerPlayer p = player(s);
			p.getInventory().clearContent();
			for (Map.Entry<Integer, ItemStack> e : items.apply(s).entrySet()) {
				p.getInventory().setItem(e.getKey(), e.getValue());
			}
			p.inventoryMenu.broadcastChanges();
		});
	}

	private void waitIdle(ClientGameTestContext ctx) {
		for (int i = 0; i < 600; i++) {
			ctx.waitTicks(1);
			if (!ctx.computeOnClient(mc -> SortEngine.isBusy())) {
				break;
			}
		}
		ctx.waitTicks(10);
	}

	private void openInventory(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> mc.gui.setScreen(new InventoryScreen(mc.player)));
		ctx.waitTicks(5);
	}

	private void closeScreen(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			if (mc.gui.screen() instanceof AbstractContainerScreen<?>) {
				mc.player.closeContainer();
			} else {
				mc.gui.setScreen(null);
			}
		});
		ctx.waitTicks(4);
	}

	private void typeIntoPicker(ClientGameTestContext ctx, String text) {
		ctx.getInput().typeChars(text);
		ctx.waitTicks(3);
	}

	private void pickItem(ClientGameTestContext ctx, String query, Item want, String shotName) {
		edClick(ctx, "tab:ITEM");
		edClick(ctx, "search");
		boolean open = ctx.computeOnClient(mc -> mc.gui.screen() instanceof ItemPickerScreen);
		ok(open, "item picker opens for '" + query + "'");
		if (!open) {
			return;
		}
		int all = ctx.computeOnClient(mc -> ((ItemPickerScreen) mc.gui.screen()).shownCount());
		typeIntoPicker(ctx, query);
		int[] res = ctx.computeOnClient(mc -> {
			ItemPickerScreen p = (ItemPickerScreen) mc.gui.screen();
			int idx = -1;
			for (int i = 0; i < p.shownCount(); i++) {
				if (p.shownItem(i) == want) {
					idx = i;
					break;
				}
			}
			return new int[] {p.shownCount(), idx};
		});
		ok(res[0] >= 1 && res[0] < all && res[1] >= 0, "search '" + query + "' filters the grid (" + all + " -> " + res[0] + " items, wanted at #" + res[1] + ")");
		if (shotName != null) {
			ctx.getInput().setCursorPos(0, 0);
			int[] c0 = ctx.computeOnClient(mc -> ((ItemPickerScreen) mc.gui.screen()).cellCenter(res[1]));
			ctx.getInput().setCursorPos(c0[0] * SCALE + 1, c0[1] * SCALE + 1);
			shot(ctx, shotName);
		}
		if (res[1] >= 0) {
			int[] c = ctx.computeOnClient(mc -> ((ItemPickerScreen) mc.gui.screen()).cellCenter(res[1]));
			click(ctx, c, "picker cell");
		}
	}

	private String stext(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> SearchHooks.text());
	}

	private int smatches(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> SearchHooks.matchCount());
	}

	private SortStormConfig.SlotRule rule(ClientGameTestContext ctx, int slot) {
		return ctx.computeOnClient(mc -> SortStormConfig.get().layout().rule(slot));
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(OUT);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
		Path cfgFile = FabricLoader.getInstance().getConfigDir().resolve("sort-storm.json");
		Path oldSearchCfg = FabricLoader.getInstance().getConfigDir().resolve("inventory-and-chest-search.json");
		try {
			// an old standalone Inventory and Chest Search config that should be imported on the first run of 1.3.0
			Files.writeString(oldSearchCfg, "{\"enabled\":true,\"typeToSearch\":true,\"keepSearch\":true,\"matchItemId\":true,\"dimStrength\":40,\"highlightColor\":3407667,\"barPosition\":\"BOTTOM\"}");
			Files.deleteIfExists(cfgFile);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
		try (TestSingleplayerContext sp = ctx.worldBuilder()
			.setUseConsistentSettings(true)
			.adjustSettings(s -> {
				s.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL);
				s.setAllowCommands(true);
			})
			.create()) {
			sp.getConnection().waitForChunksRender();
			ctx.getInput().resizeWindow(1280, 720);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(SCALE);
				mc.resizeGui();
			});
			sp.getServer().runOnServer(s -> {
				s.getGameRules().set(GameRules.ADVANCE_TIME, false, s);
				s.getGameRules().set(GameRules.SPAWN_MOBS, false, s);
				s.getGameRules().set(GameRules.SHOW_ADVANCEMENT_MESSAGES, false, s);
				for (int x = -6; x <= 6; x++) {
					for (int z = -6; z <= 6; z++) {
						s.overworld().setBlock(new BlockPos(x, 64, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
					}
				}
				ServerPlayer p = player(s);
				p.setGameMode(GameType.SURVIVAL);
				p.teleportTo(0.5, 65, 0.5);
			});
			ctx.waitTicks(20);

			// ---------------------------------------------------------------- 1) an old 1.1.2 config still loads
			try {
				Files.writeString(cfgFile, """
					{"configVersion":2,"enabled":true,"sortMode":"CATEGORY","includePlayerInventory":true,"sortHotbar":false,
					 "clickDelay":1,"showSortButton":true,"showOrganizeButton":true,"buttonPosition":"RIGHT","accentColor":7124735,
					 "preset":"CUSTOM","includeArmorOffhand":false,"disabledCategories":[],
					 "custom":{"name":"Custom","hotbar":["SWORD","PICKAXE","NONE","NONE","NONE","NONE","NONE","NONE","FOOD"],
					   "zones":["TOOLS","WEAPONS","ARMOR","FOOD","LOGS","STONE","BLOCKS","ORES","POTIONS","UTILITY","MISC"],"fillFromBottom":false}}
					""");
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
			String migrated = ctx.computeOnClient(mc -> {
				SortStormConfig.load();
				SortStormConfig c = SortStormConfig.get();
				var r0 = c.custom.rule(0);
				var r8 = c.custom.rule(8);
				return c.preset + "," + (r0 == null ? "null" : r0.category) + "," + (c.custom.rule(1) == null ? "null" : c.custom.rule(1).category)
					+ "," + (r8 == null ? "null" : r8.category) + ",delay=" + c.clickDelay + ",cpt=" + c.clicksPerTick + ",v=" + c.configVersion
					+ ",pvpOff=" + (c.pvp.rule(40) == null ? "null" : c.pvp.rule(40).category);
			});
			ok(migrated.equals("CUSTOM,SWORD,PICKAXE,FOOD,delay=0,cpt=6,v=5,pvpOff=TOTEM"), "1.1.2 config loads; hotbar groups become slot rules (" + migrated + ")");

			String imported = ctx.computeOnClient(mc -> {
				SearchConfig sc = SearchConfig.get();
				return sc.enabled + "," + sc.keepSearch + "," + sc.matchItemId + "," + sc.dimStrength + "," + sc.highlightColor + "," + sc.barPosition;
			});
			ok(imported.equals("true,true,true,40,3407667,BOTTOM"), "old Inventory and Chest Search config is imported on first run (" + imported + ")");
			ok(ctx.computeOnClient(mc -> SortStormConfig.get().searchImported), "import is remembered so it only happens once");
			// put sane defaults back for the rest of the run
			ctx.runOnClient(mc -> {
				SearchConfig sc = SearchConfig.get();
				sc.keepSearch = false;
				sc.matchItemId = false;
				sc.dimStrength = 65;
				sc.highlightColor = 0xFFD24A;
				sc.barPosition = SearchConfig.BarPosition.TOP;
				sc.sounds = false;
			});

			// ---------------------------------------------------------------- 2) Mod Hub switch + Settings
			ctx.runOnClient(mc -> HubControl.setEnabled(false));
			openInventory(ctx);
			int buttonsOff = ctx.computeOnClient(mc -> (int) mc.gui.screen().children().stream().filter(l -> l instanceof SortButton).count());
			String fileOff = "";
			try {
				fileOff = Files.readString(cfgFile);
			} catch (Exception ignored) {
			}
			ok(buttonsOff == 0 && fileOff.contains("\"enabled\": false") && !ctx.computeOnClient(mc -> HubControl.isEnabled()),
				"Mod Hub OFF hides the buttons and saves (" + buttonsOff + " buttons)");
			closeScreen(ctx);
			ctx.runOnClient(mc -> HubControl.setEnabled(true));
			ctx.runOnClient(mc -> mc.gui.setScreen(new SortStormScreen(null)));
			ctx.waitTicks(3);
			boolean settings = ctx.computeOnClient(mc -> mc.gui.screen() instanceof SortStormScreen);
			closeScreen(ctx);
			ok(settings && ctx.computeOnClient(mc -> HubControl.isEnabled()), "Mod Hub ON again; the Settings screen (what the Mod Hub / Mod Menu entry returns) opens");
			ctx.runOnClient(mc -> mc.gui.setScreen(new SortStormScreen(null)));
			ctx.waitTicks(5);
			shot(ctx, "00-settings-screen");
			closeScreen(ctx);

			// ---------------------------------------------------------------- 3) layout editor
			ctx.runOnClient(mc -> {
				SortStormConfig.get().clicksPerTick = 6;
				SortStormConfig.get().clickDelay = 0;
				SortStormConfig.save();
				mc.gui.setScreen(new LayoutEditorScreen(null));
			});
			ctx.waitTicks(5);
			edClick(ctx, "preset:CUSTOM");
			edClick(ctx, "clear-all");
			ok(ctx.computeOnClient(mc -> SortStormConfig.get().preset == SortStormConfig.PresetId.CUSTOM && SortStormConfig.get().custom.rule(0) == null),
				"editor: Custom preset selected and cleared");
			shot(ctx, "01-layout-editor-empty");

			edClick(ctx, "slot:0");
			ok(ctx.computeOnClient(mc -> ((LayoutEditorScreen) mc.gui.screen()).selectedSlot()) == 0, "clicking hotbar slot 1 selects it");
			pickItem(ctx, "diamond sword", Items.DIAMOND_SWORD, "02-item-picker-search-diamond-sword");
			var r0 = rule(ctx, 0);
			ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof LayoutEditorScreen) && r0 != null && "minecraft:diamond_sword".equals(r0.item),
				"clicking the diamond sword assigns it to hotbar 1 (" + (r0 == null ? "null" : r0.item) + ")");

			edClick(ctx, "slot:40");
			pickItem(ctx, "shield", Items.SHIELD, "02b-item-picker-offhand-shield");
			var r40 = rule(ctx, 40);
			ok(r40 != null && "minecraft:shield".equals(r40.item), "offhand: clicking Shield assigns it to the offhand (" + (r40 == null ? "null" : r40.item) + ")");

			edClick(ctx, "slot:9");
			pickItem(ctx, "cobblestone", Items.COBBLESTONE, null);
			var r9 = rule(ctx, 9);
			ok(r9 != null && "minecraft:cobblestone".equals(r9.item), "main inventory slot (row 1, slot 1) gets Cobblestone");

			edClick(ctx, "slot:1");
			edClick(ctx, "tab:GROUP");
			edClick(ctx, "group:FOOD");
			var r1 = rule(ctx, 1);
			ok(r1 != null && r1.category == dev.glchd.sortstorm.ItemCategory.FOOD, "hotbar 2 set to the Food group");

			edClick(ctx, "slot:39");
			edClick(ctx, "type:HELMET");
			edClick(ctx, "mat:IRON");
			edClick(ctx, "slot:38");
			edClick(ctx, "type:CHESTPLATE");
			edClick(ctx, "mat:BEST");
			edClick(ctx, "slot:36");
			edClick(ctx, "type:BOOTS");
			edClick(ctx, "mat:IRON");
			var r39 = rule(ctx, 39);
			var r38 = rule(ctx, 38);
			var r36 = rule(ctx, 36);
			ok(r39 != null && r39.type == SortStormConfig.GearType.HELMET && r39.material == SortStormConfig.Material.IRON
				&& r38 != null && r38.type == SortStormConfig.GearType.CHESTPLATE && r38.material == SortStormConfig.Material.BEST
				&& r36 != null && r36.type == SortStormConfig.GearType.BOOTS && r36.material == SortStormConfig.Material.IRON,
				"armor rules: Iron helmet, Best chestplate, Iron boots");
			edClick(ctx, "slot:39");
			ctx.getInput().setCursorPos(10, 10);
			shot(ctx, "03a-layout-editor-helmet-type-material");

			edClick(ctx, "slot:37");
			edClick(ctx, "type:LEGGINGS");
			edClick(ctx, "tab:ENCHANTS");
			edClick(ctx, "add-ench");
			boolean ep = ctx.computeOnClient(mc -> mc.gui.screen() instanceof EnchantPickerScreen);
			ok(ep, "enchantment picker opens");
			if (ep) {
				int allE = ctx.computeOnClient(mc -> ((EnchantPickerScreen) mc.gui.screen()).shownCount());
				typeIntoPicker(ctx, "prot");
				int[] er = ctx.computeOnClient(mc -> {
					EnchantPickerScreen p = (EnchantPickerScreen) mc.gui.screen();
					int idx = -1;
					for (int i = 0; i < p.shownCount(); i++) {
						if ("minecraft:protection".equals(p.shownId(i))) {
							idx = i;
						}
					}
					return new int[] {p.shownCount(), idx};
				});
				ok(er[0] >= 1 && er[0] < allE && er[1] >= 0, "enchant search 'prot' filters (" + allE + " -> " + er[0] + ")");
				int[] rc = ctx.computeOnClient(mc -> ((EnchantPickerScreen) mc.gui.screen()).rowCenter(er[1]));
				ctx.getInput().setCursorPos(rc[0] * SCALE + 1, rc[1] * SCALE + 1);
				shot(ctx, "04-enchant-picker-open-over-full-editor");
				click(ctx, rc, "protection row");
			}
			edClick(ctx, "ench-minus:minecraft:protection");
			var r37 = rule(ctx, 37);
			int lvl = r37 == null || r37.enchants.isEmpty() ? -1 : r37.enchants.get(0).level;
			ok(r37 != null && r37.type == SortStormConfig.GearType.LEGGINGS && r37.enchants.size() == 1
				&& "minecraft:protection".equals(r37.enchants.get(0).id) && lvl == 3, "leggings want Protection, minimum lowered to III (level " + lvl + ")");
			ctx.getInput().setCursorPos(10, 10);
			shot(ctx, "03-layout-editor-full-inventory-enchants");
			String saved = "";
			try {
				saved = Files.readString(cfgFile);
			} catch (Exception ignored) {
			}
			ok(saved.contains("minecraft:diamond_sword") && saved.contains("minecraft:protection"), "editor changes are saved to the config file");
			closeScreen(ctx);

			// ---------------------------------------------------------------- 4) organize with the custom layout
			setInv(sp, s -> {
				Map<Integer, ItemStack> m = new LinkedHashMap<>();
				m.put(0, new ItemStack(Items.DIRT, 10));
				m.put(1, new ItemStack(Items.STICK, 5));
				m.put(5, new ItemStack(Items.COBBLESTONE, 32));
				m.put(7, new ItemStack(Items.IRON_SWORD));
				m.put(9, new ItemStack(Items.DIRT, 20));
				m.put(12, new ItemStack(Items.GOLDEN_HELMET));
				m.put(14, new ItemStack(Items.LEATHER_CHESTPLATE));
				m.put(16, new ItemStack(Items.DIAMOND_CHESTPLATE));
				m.put(18, new ItemStack(Items.DIAMOND_SWORD));
				m.put(20, new ItemStack(Items.DIAMOND_LEGGINGS));
				m.put(21, ench(s, Items.IRON_LEGGINGS, Enchantments.PROTECTION, 4));
				m.put(22, new ItemStack(Items.BREAD, 6));
				m.put(25, new ItemStack(Items.IRON_HELMET));
				m.put(27, new ItemStack(Items.IRON_BOOTS));
				m.put(30, new ItemStack(Items.SHIELD));
				m.put(31, new ItemStack(Items.TOTEM_OF_UNDYING));
				m.put(36, new ItemStack(Items.NETHERITE_BOOTS));
				return m;
			});
			ctx.waitTicks(10);
			openInventory(ctx);
			String layoutCheck = ctx.computeOnClient(mc -> {
				InventoryScreen s = (InventoryScreen) mc.gui.screen();
				int right = dev.glchd.sortstorm.SortTargets.screenAccessLeft(s) + dev.glchd.sortstorm.SortTargets.screenAccessWidth(s);
				int n = 0, okN = 0;
				for (GuiEventListener l : s.children()) {
					if (l instanceof SortButton b) {
						n++;
						if (b.getX() >= right && b.getX() + b.getWidth() <= s.width) {
							okN++;
						}
					}
				}
				return n + "/" + okN;
			});
			ok(layoutCheck.equals("6/6"), "inventory: 6 floating buttons (Organize, 4 presets, Layout), all right of the panel (" + layoutCheck + ")");
			int[] orgBtn = floating(ctx, "organize");
			ctx.getInput().setCursorPos(10, 10);
			shot(ctx, "05-inventory-floating-buttons-before-organize");
			int before = ctx.computeOnClient(mc -> SortEngine.clicksSent);
			click(ctx, orgBtn, "organize");
			waitIdle(ctx);
			int used = ctx.computeOnClient(mc -> SortEngine.clicksSent) - before;
			info("organize with the custom layout: " + used + " clicks, " + ctx.computeOnClient(mc -> SortEngine.lastRunTicks) + " ticks");
			info("after: " + invSnapshot(sp));
			ok(inv(sp, 0).equals("diamond_sword"), "Organize button: hotbar 1 = diamond sword (" + inv(sp, 0) + ")");
			ok(inv(sp, 1).equals("bread"), "hotbar 2 (Food group) = bread (" + inv(sp, 1) + ")");
			ok(inv(sp, 40).equals("shield"), "offhand = shield (" + inv(sp, 40) + ")");
			ok(inv(sp, 9).equals("cobblestone"), "main inventory rule: row 1 slot 1 = cobblestone (" + inv(sp, 9) + ")");
			ok(inv(sp, 39).equals("iron_helmet"), "armor: Iron helmet rule equips the iron helmet, not gold (" + inv(sp, 39) + ")");
			ok(inv(sp, 38).equals("diamond_chestplate"), "armor: Best chestplate equips diamond over leather (" + inv(sp, 38) + ")");
			ok(inv(sp, 37).equals("iron_leggings"), "enchant rule: Protection III+ picks the enchanted iron leggings over plain diamond (" + inv(sp, 37) + ")");
			ok(inv(sp, 36).equals("netherite_boots"), "worn netherite boots are NOT swapped for the worse iron boots (" + inv(sp, 36) + ")");
			int dirtStacks = sp.getServer().computeOnServer(s -> {
				int n = 0;
				for (int i = 0; i < 36; i++) {
					if (player(s).getInventory().getItem(i).is(Items.DIRT)) {
						n++;
					}
				}
				return n;
			});
			ok(dirtStacks == 1, "partial dirt stacks merged into one (" + dirtStacks + " stacks)");
			shot(ctx, "06-inventory-after-organize");

			// ---------------------------------------------------------------- 5) preset buttons switch the layout
			click(ctx, floating(ctx, "preset:PVP"), "preset:PVP");
			boolean pvp = ctx.computeOnClient(mc -> SortStormConfig.get().preset == SortStormConfig.PresetId.PVP);
			var pvpOff = ctx.computeOnClient(mc -> SortStormConfig.get().layout().rule(40));
			ok(pvp && pvpOff != null && pvpOff.category == dev.glchd.sortstorm.ItemCategory.TOTEM, "floating PvP button switches preset (offhand rule now Totem)");
			click(ctx, floating(ctx, "organize"), "organize");
			waitIdle(ctx);
			ok(inv(sp, 40).equals("totem_of_undying"), "PvP organize puts the totem in the offhand (" + inv(sp, 40) + ")");
			ok(inv(sp, 0).equals("diamond_sword"), "PvP organize keeps the best sword in hotbar 1 (" + inv(sp, 0) + ")");
			shot(ctx, "07-inventory-pvp-preset-organized");
			click(ctx, floating(ctx, "preset:CUSTOM"), "preset:CUSTOM");
			click(ctx, floating(ctx, "organize"), "organize");
			waitIdle(ctx);
			ok(ctx.computeOnClient(mc -> SortStormConfig.get().preset == SortStormConfig.PresetId.CUSTOM) && inv(sp, 40).equals("shield"),
				"back to Custom: the shield returns to the offhand (" + inv(sp, 40) + ")");

			// Layout button opens the editor from the inventory
			click(ctx, floating(ctx, "layout"), "layout");
			ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof LayoutEditorScreen), "floating Layout… button opens the layout editor");
			ctx.runOnClient(mc -> mc.gui.screen().onClose());
			ctx.waitTicks(3);
			ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof InventoryScreen), "closing the editor returns to the inventory");

			// recipe book open: buttons move with the panel and stay right of it
			int[] rb = ctx.computeOnClient(mc -> {
				for (GuiEventListener l : mc.gui.screen().children()) {
					if (l instanceof ImageButton b) {
						return new int[] {b.getX() + b.getWidth() / 2, b.getY() + b.getHeight() / 2};
					}
				}
				return null;
			});
			click(ctx, rb, "recipe book button");
			ctx.waitTicks(3);
			String rbCheck = ctx.computeOnClient(mc -> {
				InventoryScreen s = (InventoryScreen) mc.gui.screen();
				int left = dev.glchd.sortstorm.SortTargets.screenAccessLeft(s);
				int right = left + dev.glchd.sortstorm.SortTargets.screenAccessWidth(s);
				int okN = 0, n = 0;
				for (GuiEventListener l : s.children()) {
					if (l instanceof SortButton b) {
						n++;
						if (b.getX() >= right && b.getX() + b.getWidth() <= s.width) {
							okN++;
						}
					}
				}
				return "left=" + left + " " + n + "/" + okN;
			});
			ok(rbCheck.endsWith("6/6") && !rbCheck.startsWith("left=" + ((1280 / SCALE - 176) / 2) + " "),
				"recipe book open: panel moved and buttons follow, still right of it (" + rbCheck + ")");
			ctx.getInput().setCursorPos(10, 10);
			shot(ctx, "08-inventory-recipe-book-open");
			click(ctx, rb, "recipe book button (close)");
			closeScreen(ctx);

			// ---------------------------------------------------------------- 6) keys still work
			ctx.getInput().pressKey(InputConstants.KEY_NUMPAD8);
			ctx.waitTicks(3);
			ok(ctx.computeOnClient(mc -> SortStormConfig.get().preset == SortStormConfig.PresetId.PVP), "Numpad 8 cycles Custom -> PvP");
			ctx.runOnClient(mc -> {
				SortStormConfig.get().preset = SortStormConfig.PresetId.CUSTOM;
				SortStormConfig.save();
			});
			sp.getServer().runOnServer(s -> {
				var inv = player(s).getInventory();
				ItemStack a = inv.getItem(0);
				inv.setItem(0, inv.getItem(23));
				inv.setItem(23, a);
				player(s).inventoryMenu.broadcastChanges();
			});
			ctx.waitTicks(5);
			ctx.getInput().pressKey(InputConstants.KEY_NUMPAD7);
			ctx.waitTicks(2);
			waitIdle(ctx);
			ok(inv(sp, 0).equals("diamond_sword"), "Numpad 7 in the world organizes (hotbar 1 = " + inv(sp, 0) + ")");

			// ---------------------------------------------------------------- 7) click count: old vs new planner on the same messy inventory
			java.util.function.Function<MinecraftServer, Map<Integer, ItemStack>> messy = s -> {
				Map<Integer, ItemStack> m = new LinkedHashMap<>();
				Item[] junk = {Items.DIRT, Items.COBBLESTONE, Items.OAK_LOG, Items.SAND, Items.GRAVEL, Items.TORCH, Items.ARROW, Items.BONE};
				int k = 0;
				for (int i = 0; i < 36; i++) {
					if (i % 5 == 3) {
						continue;
					}
					m.put(i, new ItemStack(junk[k % junk.length], 3 + (k * 7) % 40));
					k++;
				}
				m.put(3, new ItemStack(Items.BREAD, 9));
				m.put(13, new ItemStack(Items.DIAMOND_SWORD));
				m.put(23, new ItemStack(Items.IRON_PICKAXE));
				m.put(28, new ItemStack(Items.SHIELD));
				m.put(33, new ItemStack(Items.IRON_HELMET));
				m.put(8, new ItemStack(Items.DIAMOND_LEGGINGS));
				m.put(18, ench(s, Items.IRON_LEGGINGS, Enchantments.PROTECTION, 4));
				m.put(38, new ItemStack(Items.LEATHER_CHESTPLATE));
				m.put(16, new ItemStack(Items.DIAMOND_CHESTPLATE));
				return m;
			};
			setInv(sp, messy);
			ctx.waitTicks(10);
			String messyStart = invSnapshot(sp);
			openInventory(ctx);
			ctx.runOnClient(mc -> {
				SortEngine.legacyPlanner = true;
				SortStormConfig.get().clickDelay = 1; // the 1.1.2 default
			});
			ctx.runOnClient(mc -> SortEngine.startOrganize(mc));
			waitIdle(ctx);
			int oldClicks = ctx.computeOnClient(mc -> SortEngine.lastRunClicks);
			int oldTicks = ctx.computeOnClient(mc -> SortEngine.lastRunTicks);
			String oldResult = invSnapshot(sp);
			closeScreen(ctx);
			setInv(sp, messy);
			ctx.waitTicks(10);
			ok(invSnapshot(sp).equals(messyStart), "same messy inventory restored for the second run");
			openInventory(ctx);
			ctx.runOnClient(mc -> {
				SortEngine.legacyPlanner = false;
				SortStormConfig.get().clickDelay = 0;
				SortStormConfig.get().clicksPerTick = 6;
			});
			ctx.getInput().setCursorPos(10, 10);
			shot(ctx, "09-messy-inventory-before");
			ctx.runOnClient(mc -> SortEngine.startOrganize(mc));
			waitIdle(ctx);
			int newClicks = ctx.computeOnClient(mc -> SortEngine.lastRunClicks);
			int newTicks = ctx.computeOnClient(mc -> SortEngine.lastRunTicks);
			String newResult = invSnapshot(sp);
			shot(ctx, "10-messy-inventory-after");
			info("messy inventory start: " + messyStart);
			info("1.1.2 planner: " + oldClicks + " clicks over " + oldTicks + " ticks (1 click every 2 ticks, the old default)");
			info("1.2.0 planner: " + newClicks + " clicks over " + newTicks + " ticks (6 clicks per tick)");
			info("old result: " + oldResult);
			info("new result: " + newResult);
			ok(newClicks > 0 && newClicks < oldClicks, "planned organize uses fewer clicks: " + oldClicks + " -> " + newClicks);
			ok(newTicks <= 20, "planned organize finishes in about a second or less (" + newTicks + " ticks)");
			ok(inv(sp, 38).equals("diamond_chestplate") && inv(sp, 37).equals("iron_leggings") && inv(sp, 0).equals("diamond_sword"),
				"new planner result follows the layout (chest " + inv(sp, 38) + ", legs " + inv(sp, 37) + ", hotbar1 " + inv(sp, 0) + ")");
			int c0 = ctx.computeOnClient(mc -> SortEngine.clicksSent);
			ctx.runOnClient(mc -> SortEngine.startOrganize(mc));
			waitIdle(ctx);
			int again = ctx.computeOnClient(mc -> SortEngine.clicksSent) - c0;
			ok(again == 0, "organizing again right away sends no clicks (" + again + ")");
			closeScreen(ctx);

			// ---------------------------------------------------------------- 8) chest: floating Sort buttons
			sp.getServer().runOnServer(s -> {
				s.overworld().setBlock(CHEST, Blocks.CHEST.defaultBlockState(), 2);
				ChestBlockEntity chest = (ChestBlockEntity) s.overworld().getBlockEntity(CHEST);
				Item[] items = {Items.STONE, Items.DIRT, Items.OAK_PLANKS, Items.DIRT, Items.APPLE, Items.STONE, Items.IRON_INGOT, Items.APPLE};
				for (int i = 0; i < items.length; i++) {
					chest.setItem(3 + i * 3, new ItemStack(items[i], 5 + i));
				}
				ServerPlayer p = player(s);
				p.openMenu(s.overworld().getBlockState(CHEST).getMenuProvider(s.overworld(), CHEST));
			});
			ctx.waitTicks(8);
			String chestBtns = ctx.computeOnClient(mc -> {
				if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> s)) {
					return "no screen";
				}
				int right = dev.glchd.sortstorm.SortTargets.screenAccessLeft(s) + dev.glchd.sortstorm.SortTargets.screenAccessWidth(s);
				int n = 0, okN = 0;
				for (GuiEventListener l : s.children()) {
					if (l instanceof SortButton b) {
						n++;
						if (b.getX() >= right) {
							okN++;
						}
					}
				}
				return n + "/" + okN;
			});
			ok(chestBtns.equals("2/2"), "chest: Sort chest + Sort inv float right of the chest panel (" + chestBtns + ")");
			int[] sc = floating(ctx, "sort-chest");
			ctx.getInput().setCursorPos(10, 10);
			shot(ctx, "11-chest-floating-buttons");
			click(ctx, sc, "sort-chest");
			waitIdle(ctx);
			String chestState = ctx.computeOnClient(mc -> {
				AbstractContainerScreen<?> s = (AbstractContainerScreen<?>) mc.gui.screen();
				StringBuilder b = new StringBuilder();
				boolean gap = false, bad = false;
				for (Slot sl : s.getMenu().slots) {
					if (sl.container == mc.player.getInventory()) {
						continue;
					}
					if (sl.getItem().isEmpty()) {
						gap = true;
					} else {
						if (gap) {
							bad = true;
						}
						b.append(id(sl.getItem())).append('x').append(sl.getItem().getCount()).append(' ');
					}
				}
				return (bad ? "GAPS " : "") + b.toString().trim();
			});
			info("chest sort: " + SortEngine.lastRunClicks + " clicks; chest now: " + chestState);
			ok(!chestState.startsWith("GAPS") && chestState.split(" ").length == 5, "chest Sort button packs and merges the chest (" + chestState + ")");
			shot(ctx, "12-chest-after-sort");
			closeScreen(ctx);

			// ---------------------------------------------------------------- 9) built-in search
			info("---- search (merged from Inventory and Chest Search) ----");
			sp.getServer().runOnServer(s -> {
				var level = s.overworld();
				level.setBlock(CHEST, Blocks.CHEST.defaultBlockState(), 2);
				ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(CHEST);
				chest.clearContent();
				var enchReg = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
				ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
				sword.enchant(enchReg.getOrThrow(Enchantments.SHARPNESS), 5);
				ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
				shulker.set(net.minecraft.core.component.DataComponents.CONTAINER,
					net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 5), new ItemStack(Items.EMERALD, 2))));
				ItemStack[] items = {sword, new ItemStack(Items.STONE, 64), shulker, new ItemStack(Items.APPLE, 12), new ItemStack(Items.OAK_LOG, 32),
					new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.GOLDEN_APPLE, 3), new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.BREAD, 8)};
				for (int i = 0; i < items.length; i++) {
					chest.setItem(i + 2, items[i]);
				}
				ServerPlayer p = player(s);
				p.getInventory().clearContent();
				p.getInventory().setItem(0, new ItemStack(Items.NETHERITE_SWORD));
				p.getInventory().setItem(1, new ItemStack(Items.COOKED_BEEF, 20));
				p.getInventory().setItem(10, new ItemStack(Items.DIAMOND_PICKAXE));
				p.getInventory().setItem(12, new ItemStack(Items.DIAMOND_BLOCK, 4));
				p.getInventory().setItem(20, new ItemStack(Items.SPRUCE_LOG, 16));
				p.inventoryMenu.broadcastChanges();
				p.openMenu(level.getBlockState(CHEST).getMenuProvider(level, CHEST));
			});
			ctx.waitTicks(10);
			ctx.getInput().setCursorPos(10, 10);
			ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof AbstractContainerScreen<?>), "search: chest screen opened");
			ok(ctx.computeOnClient(mc -> SearchConfig.get().enabled && !LegacyGuard.oldModInstalled()), "search is on by default and the old standalone mod is not installed here");
			ctx.waitTicks(2);
			shot(ctx, "20-chest-bar-and-buttons-before-typing");
			ctx.getInput().typeChars("sword");
			ctx.waitTicks(3);
			ok("sword".equals(stext(ctx)), "typing 'sword' with nothing focused starts a search (text='" + stext(ctx) + "')");
			ok(smatches(ctx) == 2, "'sword' matches the diamond sword and the netherite sword (" + smatches(ctx) + ")");
			ok(!ctx.computeOnClient(mc -> SearchHooks.hideSlot(((AbstractContainerScreen<?>) mc.gui.screen()).getMenu().slots.get(5))), "non-matching slots are dimmed, not hidden, by default");
			// the search bar and the floating buttons never overlap
			String geo = ctx.computeOnClient(mc -> {
				var scr = (AbstractContainerScreen<?>) mc.gui.screen();
				int[] bar = SearchHooks.barRect();
				int[] btn = SortButtons.floatingBounds(scr);
				if (bar == null || btn == null) {
					return "missing bar=" + (bar != null) + " buttons=" + (btn != null);
				}
				boolean overlap = bar[0] < btn[2] && bar[0] + bar[2] > btn[0] && bar[1] < btn[3] && bar[1] + bar[3] > btn[1];
				return (overlap ? "OVERLAP " : "clear ") + java.util.Arrays.toString(bar) + " " + java.util.Arrays.toString(btn);
			});
			ok(geo.startsWith("clear"), "chest: search bar does not overlap the floating buttons (" + geo + ")");
			ctx.getInput().setCursorPos(10, 10);
			shot(ctx, "21-chest-search-sword-with-floating-buttons");

			ctx.runOnClient(mc -> {
				SearchHooks.setText("");
				SearchHooks.setFocused(false);
			});
			ctx.waitTicks(2);
			ctx.getInput().typeChars("emerald");
			ctx.waitTicks(3);
			ok(smatches(ctx) == 1, "'emerald' finds the shulker box that holds it (" + smatches(ctx) + ")");
			int inside = ctx.computeOnClient(mc -> {
				int n = 0;
				for (Slot sl : ((AbstractContainerScreen<?>) mc.gui.screen()).getMenu().slots) {
					if (SearchHooks.resultFor(sl) == ItemMatcher.Result.INSIDE) {
						n++;
					}
				}
				return n;
			});
			ok(inside == 1, "the shulker box is marked as an inside match (" + inside + ")");
			ctx.getInput().setCursorPos(10, 10);
			shot(ctx, "22-chest-search-emerald-inside-shulker");
			ctx.runOnClient(mc -> {
				SearchHooks.setText("");
				SearchHooks.setFocused(false);
			});
			ctx.waitTicks(2);

			// Ctrl+F focuses the bar, then typing goes into it (E would normally close the container)
			ok(!ctx.computeOnClient(mc -> SearchHooks.focused()), "search bar is not focused before Ctrl+F");
			// The test input always sends modifiers=0, so deliver the real key event (F with SDL Ctrl held) to the open screen.
			ctx.runOnClient(mc -> mc.gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(InputConstants.KEY_F, 'f', 64, false)));
			ctx.waitTicks(3);
			ok(ctx.computeOnClient(mc -> SearchHooks.focused()), "Ctrl+F focuses the search bar");
			ctx.getInput().typeChars("e");
			ctx.waitTicks(2);
			ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof AbstractContainerScreen<?>) && "e".equals(stext(ctx)), "while focused, 'e' types instead of closing the chest");
			ctx.runOnClient(mc -> {
				SearchHooks.setText("");
				SearchHooks.setFocused(false);
			});
			ctx.waitTicks(2);
			// the focus key (Numpad /) too
			ctx.getInput().pressKey(SortStormMod.SEARCH_FOCUS);
			ctx.waitTicks(3);
			ok(ctx.computeOnClient(mc -> SearchHooks.focused()), "Numpad / focuses the search bar");
			ctx.getInput().typeChars("diamond");
			ctx.waitTicks(3);
			// diamond sword, diamond pickaxe, diamond block, diamond item (direct), shulker (inside)
			ok(smatches(ctx) == 5, "'diamond' finds sword, pickaxe, block, diamonds and the shulker (" + smatches(ctx) + ")");
			ctx.runOnClient(mc -> {
				SearchHooks.setText("");
				SearchHooks.setFocused(false);
			});
			ctx.waitTicks(2);

			// the bar steps aside when something sits where it would be drawn (forces the overlap path)
			ctx.getInput().typeChars("apple");
			ctx.waitTicks(3);
			String moved = ctx.computeOnClient(mc -> {
				var scr = (AbstractContainerScreen<?>) mc.gui.screen();
				int[] barBefore = SearchHooks.barRect();
				SortButton victim = null;
				for (GuiEventListener l : scr.children()) {
					if (l instanceof SortButton b && b.id.equals("sort-chest")) {
						victim = b;
					}
				}
				if (victim == null || barBefore == null) {
					return "no victim";
				}
				final int bx = barBefore[0] + 30;
				final int by = barBefore[1];
				victim.placer = b -> {
					b.setX(bx);
					b.setY(by);
				};
				return "set";
			});
			ctx.waitTicks(3);
			String after = ctx.computeOnClient(mc -> {
				var scr = (AbstractContainerScreen<?>) mc.gui.screen();
				int[] bar = SearchHooks.barRect();
				int[] btn = SortButtons.floatingBounds(scr);
				boolean overlap = bar[0] < btn[2] && bar[0] + bar[2] > btn[0] && bar[1] < btn[3] && bar[1] + bar[3] > btn[1];
				return (overlap ? "OVERLAP " : "clear ") + java.util.Arrays.toString(bar) + " " + java.util.Arrays.toString(btn);
			});
			ok(moved.equals("set") && after.startsWith("clear"), "a button moved onto the bar's spot: the bar steps aside (" + after + ")");
			ctx.runOnClient(mc -> {
				SearchHooks.setText("");
				SearchHooks.setFocused(false);
			});
			closeScreen(ctx);

			// player inventory screen: search + organize/preset buttons float right, no overlap
			openInventory(ctx);
			ctx.getInput().typeChars("sword");
			ctx.waitTicks(3);
			ok(smatches(ctx) == 1, "player inventory: 'sword' finds the netherite sword (" + smatches(ctx) + ")");
			String invGeo = ctx.computeOnClient(mc -> {
				var scr = (AbstractContainerScreen<?>) mc.gui.screen();
				int[] bar = SearchHooks.barRect();
				int[] btn = SortButtons.floatingBounds(scr);
				if (bar == null || btn == null) {
					return "missing";
				}
				boolean overlap = bar[0] < btn[2] && bar[0] + bar[2] > btn[0] && bar[1] < btn[3] && bar[1] + bar[3] > btn[1];
				return (overlap ? "OVERLAP " : "clear ") + java.util.Arrays.toString(bar) + " " + java.util.Arrays.toString(btn);
			});
			ok(invGeo.startsWith("clear"), "inventory: search bar does not overlap Organize/preset buttons (" + invGeo + ")");
			ctx.getInput().setCursorPos(10, 10);
			shot(ctx, "23-inventory-search-with-organize-buttons");
			ctx.runOnClient(mc -> {
				SearchHooks.setText("");
				SearchHooks.setFocused(false);
			});
			closeScreen(ctx);

			// search toggle off: no highlight, typing does nothing
			ctx.runOnClient(mc -> {
				SearchConfig.get().enabled = false;
				SortStormConfig.save();
			});
			sp.getServer().runOnServer(s -> {
				var level = s.overworld();
				player(s).openMenu(level.getBlockState(CHEST).getMenuProvider(level, CHEST));
			});
			ctx.waitTicks(10);
			ctx.getInput().typeChars("sword");
			ctx.waitTicks(3);
			ok(stext(ctx).isEmpty() && smatches(ctx) == 0 && ctx.computeOnClient(mc -> SearchHooks.barRect()) == null, "search toggle OFF: typing does not search, nothing is highlighted, no bar (text='" + stext(ctx) + "')");
			ok(ctx.computeOnClient(mc -> mc.gui.screen().children().stream().anyMatch(l -> l instanceof SortButton)), "search toggle OFF: the sorter buttons are still there");
			ctx.getInput().setCursorPos(10, 10);
			shot(ctx, "24-chest-search-toggle-off");
			closeScreen(ctx);

			// the mod's main (Mod Hub) switch turns search off too
			ctx.runOnClient(mc -> {
				SearchConfig.get().enabled = true;
				HubControl.setEnabled(false);
			});
			sp.getServer().runOnServer(s -> {
				var level = s.overworld();
				player(s).openMenu(level.getBlockState(CHEST).getMenuProvider(level, CHEST));
			});
			ctx.waitTicks(10);
			ctx.getInput().typeChars("sword");
			ctx.waitTicks(3);
			ok(stext(ctx).isEmpty() && smatches(ctx) == 0, "Mod Hub master switch OFF turns search off as well (text='" + stext(ctx) + "')");
			closeScreen(ctx);
			ctx.runOnClient(mc -> HubControl.setEnabled(true));
			sp.getServer().runOnServer(s -> {
				var level = s.overworld();
				player(s).openMenu(level.getBlockState(CHEST).getMenuProvider(level, CHEST));
			});
			ctx.waitTicks(10);
			ctx.getInput().typeChars("sword");
			ctx.waitTicks(3);
			ok("sword".equals(stext(ctx)) && smatches(ctx) == 2, "master switch back ON: search works again (" + smatches(ctx) + ")");
			ctx.runOnClient(mc -> {
				SearchHooks.setText("");
				SearchHooks.setFocused(false);
			});
			closeScreen(ctx);

			// settings: Search tab opens (Numpad * from the world), tabs switch, toggle is there
			ctx.getInput().pressKey(SortStormMod.SEARCH_SETTINGS);
			ctx.waitTicks(5);
			boolean onSearchTab = ctx.computeOnClient(mc -> mc.gui.screen() instanceof SortStormScreen ss && ss.tab() == SortStormScreen.TAB_SEARCH);
			ok(onSearchTab, "Numpad * opens the sorter settings on the Search tab");
			ctx.getInput().setCursorPos(900, 5);
			shot(ctx, "25-settings-search-tab");
			int[] tab0 = ctx.computeOnClient(mc -> ((SortStormScreen) mc.gui.screen()).tabCenter(0));
			click(ctx, tab0, "Sorting tab");
			ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof SortStormScreen ss && ss.tab() == SortStormScreen.TAB_GENERAL), "clicking the Sorting tab switches back to the sorter settings");
			int[] tab1 = ctx.computeOnClient(mc -> ((SortStormScreen) mc.gui.screen()).tabCenter(1));
			ctx.getInput().setCursorPos(900, 5);
			shot(ctx, "26-settings-sorting-tab");
			click(ctx, tab1, "Search tab");
			ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof SortStormScreen ss && ss.tab() == SortStormScreen.TAB_SEARCH), "clicking the Search tab shows the search settings again");
			ctx.getInput().pressKey(SortStormMod.SEARCH_SETTINGS);
			ctx.waitTicks(4);
			ok(ctx.computeOnClient(mc -> mc.gui.screen() == null), "Numpad * again closes the settings");
			// settings persist in the sorter's own config file
			ctx.runOnClient(mc -> {
				SearchConfig.get().dimStrength = 35;
				SortStormConfig.save();
			});
			String savedCfg = "";
			try {
				savedCfg = Files.readString(cfgFile);
			} catch (Exception ignored) {
			}
			ok(savedCfg.contains("\"search\"") && savedCfg.contains("\"dimStrength\": 35"), "search settings are saved inside sort-storm.json");
			ctx.runOnClient(mc -> {
				SearchConfig.get().dimStrength = 65;
				SortStormConfig.save();
			});

			// anvil stays untouched
			sp.getServer().runOnServer(s -> {
				var level = s.overworld();
				BlockPos a = new BlockPos(2, 65, 3);
				level.setBlock(a, Blocks.ANVIL.defaultBlockState(), 2);
				player(s).openMenu(level.getBlockState(a).getMenuProvider(level, a));
			});
			ctx.waitTicks(10);
			ctx.getInput().typeChars("zz");
			ctx.waitTicks(2);
			ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AnvilScreen) && stext(ctx).isEmpty(), "anvil: typing is not taken by the search");
			closeScreen(ctx);

			// a duplicate old standalone install: the merged mod's guard switches the old search off
			ctx.runOnClient(mc -> LegacyGuard.forceInstalled = true);
			ctx.runOnClient(mc -> mc.gui.setScreen(new SortStormScreen(null, SortStormScreen.TAB_SEARCH)));
			ctx.waitTicks(4);
			ctx.getInput().setCursorPos(900, 5);
			shot(ctx, "27-settings-search-tab-with-old-mod-notice");
			ctx.runOnClient(mc -> {
				LegacyGuard.forceInstalled = false;
				mc.gui.setScreen(null);
			});
			ctx.waitTicks(3);
		} catch (Throwable t) {
			ok(false, "test crashed: " + t);
			LOG.error("test crashed", t);
		} finally {
			results.add("");
			results.add(pass + " passed, " + fail + " failed");
			try {
				Files.write(OUT.resolve("RESULTS.txt"), results);
			} catch (Exception ignored) {
			}
		}
	}
}
