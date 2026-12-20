package dev.glchd.seedmap.gui;

import dev.glchd.seedmap.map.MapWorld;
import dev.glchd.seedmap.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;
import org.jspecify.annotations.Nullable;

/** Create or edit a waypoint: name, coordinates, colour, visibility; delete; teleport if op. */
public class WaypointEditScreen extends Screen {
	private final @Nullable Screen parent;
	private final @Nullable Waypoint existing;
	private final int initX, initY, initZ;
	private String suggestedName;
	private EditBox name, xBox, yBox, zBox;
	private int color;
	private boolean visible = true;
	private Button[] swatches;
	private String error = "";

	public WaypointEditScreen(@Nullable Screen parent, @Nullable Waypoint existing, int x, int y, int z, String suggestedName) {
		this(parent, existing, x, y, z);
		this.suggestedName = suggestedName;
	}

	public WaypointEditScreen(@Nullable Screen parent, @Nullable Waypoint existing, int x, int y, int z) {
		super(Component.literal(existing == null ? "New waypoint" : "Edit waypoint"));
		this.parent = parent;
		this.existing = existing;
		this.initX = x;
		this.initY = y;
		this.initZ = z;
		this.color = existing != null ? existing.color : Waypoint.PALETTE[(int) (System.nanoTime() % Waypoint.PALETTE.length + Waypoint.PALETTE.length) % Waypoint.PALETTE.length];
		if (existing != null) {
			this.visible = existing.visible;
		}
	}

	@Override
	protected void init() {
		Minecraft mc = Minecraft.getInstance();
		MapWorld world = MapWorld.current();
		int cx = width / 2;
		int y0 = Math.max(20, height / 2 - 92);
		String defName = existing != null ? existing.name : suggestedName != null ? suggestedName : "Waypoint " + (world.waypoints.list.size() + 1);
		name = new EditBox(font, cx - 100, y0 + 14, 200, 20, Component.literal("Name"));
		name.setMaxLength(32);
		name.setValue(defName);
		addRenderableWidget(name);
		setInitialFocus(name);
		xBox = coordBox(cx - 100, y0 + 52, "X", initX);
		yBox = coordBox(cx - 32, y0 + 52, "Y", initY);
		zBox = coordBox(cx + 36, y0 + 52, "Z", initZ);
		swatches = new Button[Waypoint.PALETTE.length];
		for (int i = 0; i < swatches.length; i++) {
			final int c = Waypoint.PALETTE[i];
			swatches[i] = addRenderableWidget(Button.builder(Component.empty(), b -> color = c).bounds(cx - 100 + i * 17, y0 + 92, 16, 16).build());
		}
		addRenderableWidget(Checkbox.builder(Component.literal("Visible on maps and in the world"), font).pos(cx - 100, y0 + 116).selected(visible)
			.onValueChange((cb, v) -> visible = v).build());
		int by = y0 + 144;
		boolean op = mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
		addRenderableWidget(Button.builder(Component.literal("Save"), b -> save()).bounds(cx - 100, by, 98, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose()).bounds(cx + 2, by, 98, 20).build());
		if (existing != null) {
			addRenderableWidget(Button.builder(Component.literal("Delete"), b -> {
				MapWorld.current().waypoints.remove(existing);
				onClose();
			}).bounds(cx - 100, by + 24, 98, 20).build());
		}
		if (op) {
			Button tp = addRenderableWidget(Button.builder(Component.literal("Teleport"), b -> {
				int[] c = parse();
				if (c != null) {
					mc.player.connection.sendCommand("tp @s " + c[0] + " " + c[1] + " " + c[2]);
					mc.gui.setScreen(null);
				}
			}).bounds(cx + 2, by + 24, 98, 20).build());
		}
	}

	private EditBox coordBox(int x, int y, String label, int value) {
		EditBox b = new EditBox(font, x, y, 64, 20, Component.literal(label));
		b.setValue(Integer.toString(value));
		b.setMaxLength(9);
		addRenderableWidget(b);
		return b;
	}

	private int[] parse() {
		try {
			return new int[]{Integer.parseInt(xBox.getValue().trim()), Integer.parseInt(yBox.getValue().trim()), Integer.parseInt(zBox.getValue().trim())};
		} catch (NumberFormatException e) {
			error = "Coordinates must be whole numbers";
			return null;
		}
	}

	private void save() {
		int[] c = parse();
		if (c == null) {
			return;
		}
		String n = name.getValue().trim();
		if (n.isEmpty()) {
			error = "Give the waypoint a name";
			return;
		}
		MapWorld world = MapWorld.current();
		String dim = Minecraft.getInstance().level.dimension().identifier().toString();
		if (existing != null) {
			existing.name = n;
			existing.x = c[0];
			existing.y = c[1];
			existing.z = c[2];
			existing.color = color;
			existing.visible = visible;
			world.waypoints.save();
		} else {
			Waypoint w = new Waypoint(n, c[0], c[1], c[2], color, dim);
			w.visible = visible;
			world.waypoints.add(w);
		}
		onClose();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		super.extractRenderState(g);
		int cx = width / 2;
		int y0 = Math.max(20, height / 2 - 92);
		g.centeredText(font, title, cx, y0 - 8, 0xFFFFFFFF);
		g.text(font, "Name", cx - 100, y0 + 3, 0xFFAAAAAA, false);
		g.text(font, "X", cx - 100, y0 + 41, 0xFFAAAAAA, false);
		g.text(font, "Y", cx - 32, y0 + 41, 0xFFAAAAAA, false);
		g.text(font, "Z", cx + 36, y0 + 41, 0xFFAAAAAA, false);
		g.text(font, "Colour", cx - 100, y0 + 81, 0xFFAAAAAA, false);
		for (int i = 0; i < swatches.length; i++) {
			Button b = swatches[i];
			int c = 0xFF000000 | Waypoint.PALETTE[i];
			g.fill(b.getX() + 2, b.getY() + 2, b.getX() + b.getWidth() - 2, b.getY() + b.getHeight() - 2, c);
			if (Waypoint.PALETTE[i] == color) {
				g.outline(b.getX() - 1, b.getY() - 1, b.getWidth() + 2, b.getHeight() + 2, 0xFFFFFFFF);
			}
		}
		if (!error.isEmpty()) {
			g.centeredText(font, error, cx, y0 + 192, 0xFFFF6666);
		}
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
