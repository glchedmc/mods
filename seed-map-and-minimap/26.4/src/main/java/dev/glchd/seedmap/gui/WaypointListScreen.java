package dev.glchd.seedmap.gui;

import dev.glchd.seedmap.map.MapWorld;
import dev.glchd.seedmap.waypoint.Waypoint;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;
import org.jspecify.annotations.Nullable;

/** Lists the world's waypoints: show/hide, edit, delete, teleport. */
public class WaypointListScreen extends Screen {
	private final @Nullable Screen parent;
	private int page;
	private boolean thisDimension = true;
	private List<Waypoint> rows = new ArrayList<>();
	private static final int PER_PAGE = 8;

	public WaypointListScreen(@Nullable Screen parent) {
		super(Component.literal("Waypoints"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		Minecraft mc = Minecraft.getInstance();
		MapWorld world = MapWorld.current();
		String dim = mc.level.dimension().identifier().toString();
		rows = new ArrayList<>();
		for (Waypoint w : world.waypoints.list) {
			if (!thisDimension || dim.equals(w.dimension)) {
				rows.add(w);
			}
		}
		int pages = Math.max(1, (rows.size() + PER_PAGE - 1) / PER_PAGE);
		page = Math.max(0, Math.min(page, pages - 1));
		int cx = width / 2;
		int left = cx - 160;
		int top = 40;
		boolean op = mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
		for (int i = 0; i < PER_PAGE; i++) {
			int idx = page * PER_PAGE + i;
			if (idx >= rows.size()) {
				break;
			}
			Waypoint w = rows.get(idx);
			int y = top + i * 22;
			addRenderableWidget(Button.builder(Component.literal(w.visible ? "Hide" : "Show"), b -> {
				w.visible = !w.visible;
				world.waypoints.save();
				rebuildWidgets();
			}).bounds(left + 190, y, 34, 20).build());
			addRenderableWidget(Button.builder(Component.literal("Edit"), b -> mc.gui.setScreen(new WaypointEditScreen(this, w, w.x, w.y, w.z)))
				.bounds(left + 226, y, 30, 20).build());
			Button go = addRenderableWidget(Button.builder(Component.literal("Go"), b -> {
				mc.player.connection.sendCommand("tp @s " + w.x + " " + w.y + " " + w.z);
				mc.gui.setScreen(null);
			}).bounds(left + 258, y, 24, 20).build());
			go.active = op && dim.equals(w.dimension);
			addRenderableWidget(Button.builder(Component.literal("X"), b -> {
				world.waypoints.remove(w);
				rebuildWidgets();
			}).bounds(left + 284, y, 20, 20).build());
		}
		int by = top + PER_PAGE * 22 + 6;
		addRenderableWidget(Button.builder(Component.literal("<"), b -> {
			page--;
			rebuildWidgets();
		}).bounds(left, by, 20, 20).build()).active = page > 0;
		addRenderableWidget(Button.builder(Component.literal(">"), b -> {
			page++;
			rebuildWidgets();
		}).bounds(left + 24, by, 20, 20).build()).active = page < pages - 1;
		addRenderableWidget(Button.builder(Component.literal(thisDimension ? "This dimension" : "All dimensions"), b -> {
			thisDimension = !thisDimension;
			page = 0;
			rebuildWidgets();
		}).bounds(left + 48, by, 100, 20).build());
		addRenderableWidget(Button.builder(Component.literal("New"), b -> mc.gui.setScreen(new WaypointEditScreen(this, null, mc.player.getBlockX(),
			mc.player.getBlockY(), mc.player.getBlockZ()))).bounds(left + 152, by, 70, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(left + 226, by, 78, 20).build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		super.extractRenderState(g);
		Minecraft mc = Minecraft.getInstance();
		int cx = width / 2;
		int left = cx - 160;
		g.centeredText(font, title, cx, 22, 0xFFFFFFFF);
		if (rows.isEmpty()) {
			g.centeredText(font, "No waypoints yet - press B to add one", cx, 80, 0xFFAAAAAA);
		}
		for (int i = 0; i < PER_PAGE; i++) {
			int idx = page * PER_PAGE + i;
			if (idx >= rows.size()) {
				break;
			}
			Waypoint w = rows.get(idx);
			int y = 40 + i * 22;
			g.fill(left, y + 2, left + 14, y + 16, 0xFF000000);
			g.fill(left + 1, y + 3, left + 13, y + 15, 0xFF000000 | w.color);
			g.text(font, w.name, left + 18, y, w.visible ? 0xFFFFFFFF : 0xFF777777, false);
			double dist = Math.hypot(w.x - mc.player.getX(), w.z - mc.player.getZ());
			String sub = w.x + ", " + w.y + ", " + w.z + (w.dimension.equals(mc.level.dimension().identifier().toString()) ? "  " + (int) dist + "m" : "  " + w.dimension.replace("minecraft:", ""));
			g.text(font, sub, left + 18, y + 10, 0xFFC0C0C0, false);
		}
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
