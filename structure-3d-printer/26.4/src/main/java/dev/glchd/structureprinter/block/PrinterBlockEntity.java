package dev.glchd.structureprinter.block;

import dev.glchd.structureprinter.CardData;
import dev.glchd.structureprinter.InputStorage;
import dev.glchd.structureprinter.ModRegistry;
import dev.glchd.structureprinter.Plan;
import dev.glchd.structureprinter.PrintRules;
import dev.glchd.structureprinter.PrinterConfig;
import dev.glchd.structureprinter.PrinterFrame;
import dev.glchd.structureprinter.SchematicStore;
import dev.glchd.structureprinter.StructurePrinterMod;
import dev.glchd.structureprinter.schem.Schematic;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * The printer's brain. Holds the loaded schematic (by id, the data is in the world folder), the placement
 * (rotation + offset), the inserted SD card and the print progress, and prints a configurable number of blocks
 * per second, bottom layer first, taking every block from the connected input containers.
 */
public class PrinterBlockEntity extends BlockEntity {
	public enum Status { EMPTY, LOADING, READY, PRINTING, PAUSED, WAITING, DONE, ERROR }

	/** Printers whose block entity is currently loaded (both sides); the client renderer filters by level. */
	public static final Set<PrinterBlockEntity> LOADED = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

	/** How far (blocks) from the printer the near edge of the build area starts. */
	public static final int GAP = 3; // smallest possible gap; the real gap grows with the machine, see PrinterFrame.gap
	public static final int MAX_OFFSET = 512;

	// ---- saved + synced
	private String schematicId = "";
	private String schematicName = "";
	private String sourceFile = "";
	private int sx, sy, sz, totalBlocks;
	private ItemStack card = ItemStack.EMPTY;
	private int rotation;
	private int offX, offY, offZ;
	private Status status = Status.EMPTY;
	private int cursor, placed, alreadyThere, obstructed, unprintable;
	private int speed = PrinterConfig.get().defaultBlocksPerSecond;
	private boolean freeMode;
	private String message = "Load a schematic: pick a file in the menu or insert a Schematic SD Card";
	private boolean messageBad;
	private BlockPos head;
	private int layer;
	private int orderLength;
	/** False while something blocks the space the machine needs (see PrinterFrame.check). */
	private boolean spaceClear = true;

	// ---- transient (server)
	private Schematic schematic;
	private Plan plan;
	private int[] order;
	private float budget;
	private int waitTimer;
	private long lastSync;
	private boolean dirtySync;
	private CompletableFuture<SchematicStore.Imported> pendingImport;
	private boolean writeCardAfterImport;
	private Map<Item, int[]> needCache;
	private int needCacheCursor = -1;
	private String needCacheId = "";
	private int unprintableAhead;
	private Item waitingFor;

	// ---- client smoothing for the gantry
	public double clientHeadX = Double.NaN, clientHeadY, clientHeadZ;

	public PrinterBlockEntity(BlockPos pos, BlockState state) {
		super(ModRegistry.PRINTER_BE, pos, state);
	}

	// ============================================================================================ lifecycle
	@Override
	public void clearRemoved() {
		super.clearRemoved();
		LOADED.add(this);
	}

	@Override
	public void setRemoved() {
		super.setRemoved();
		LOADED.remove(this);
	}

	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		super.preRemoveSideEffects(pos, state);
		if (level != null && !card.isEmpty()) {
			Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, card);
			card = ItemStack.EMPTY;
		}
	}

	// ============================================================================================ getters
	public Status status() { return status; }
	public String message() { return message; }
	public boolean messageBad() { return messageBad; }
	public String schematicId() { return schematicId; }
	public String schematicName() { return schematicName; }
	public String sourceFile() { return sourceFile; }
	public int sizeXRaw() { return sx; }
	public int sizeY() { return sy; }
	public int sizeZRaw() { return sz; }
	public int totalBlocks() { return totalBlocks; }
	public int rotationIndex() { return rotation; }
	public int offX() { return offX; }
	public int offY() { return offY; }
	public int offZ() { return offZ; }
	public int cursor() { return cursor; }
	public int orderLength() { return orderLength; }
	public int placed() { return placed; }
	public int alreadyThere() { return alreadyThere; }
	public int obstructed() { return obstructed; }
	public int unprintable() { return unprintable; }
	public int speed() { return speed; }
	public boolean freeMode() { return freeMode; }
	public BlockPos head() { return head; }
	public int layer() { return layer; }
	public ItemStack card() { return card; }
	public boolean hasSchematic() { return !schematicId.isEmpty() && sx > 0; }
	public int unprintableAhead() { return unprintableAhead; }
	public boolean spaceClear() { return spaceClear; }
	/** Machine (frame) size for the loaded schematic, including the free margin and headroom. */
	public int frameW() { return PrinterFrame.frameW(sizeX(), sizeZ()); }
	public int frameD() { return PrinterFrame.frameD(sizeX(), sizeZ()); }
	public int frameH() { return PrinterFrame.frameH(sizeX(), sizeY(), sizeZ()); }

	public Rotation rotationEnum() {
		return Rotation.values()[rotation & 3];
	}

	public int sizeX() {
		return Plan.swapped(rotationEnum()) ? sz : sx;
	}

	public int sizeZ() {
		return Plan.swapped(rotationEnum()) ? sx : sz;
	}

	public boolean busy() {
		return status == Status.PRINTING || status == Status.PAUSED || status == Status.WAITING || status == Status.LOADING;
	}

	/** Minimum corner of the build area: behind the printer (away from its front), centred, plus the offset. */
	public BlockPos origin() {
		Direction front = getBlockState().hasProperty(PrinterBlock.FACING) ? getBlockState().getValue(PrinterBlock.FACING) : Direction.NORTH;
		Direction away = front.getOpposite();
		int w = sizeX(), d = sizeZ();
		int GAP = PrinterFrame.gap(w, d);
		BlockPos p = worldPosition;
		int minX, minZ;
		switch (away) {
			case NORTH -> { minZ = p.getZ() - GAP - (d - 1); minX = p.getX() - w / 2; }
			case SOUTH -> { minZ = p.getZ() + GAP; minX = p.getX() - w / 2; }
			case WEST -> { minX = p.getX() - GAP - (w - 1); minZ = p.getZ() - d / 2; }
			default -> { minX = p.getX() + GAP; minZ = p.getZ() - d / 2; }
		}
		return new BlockPos(minX + offX, p.getY() + offY, minZ + offZ);
	}

	public BlockPos maxCorner() {
		return origin().offset(sizeX() - 1, sizeY() - 1, sizeZ() - 1);
	}

	// ============================================================================================ messages
	private void say(String msg, boolean bad) {
		this.message = msg;
		this.messageBad = bad;
		dirty();
	}

	private void dirty() {
		dirtySync = true;
		setChanged();
	}

	private static String n(long v) {
		return String.format(Locale.ROOT, "%,d", v);
	}

	public static String itemName(Item item) {
		return new ItemStack(item).getHoverName().getString();
	}

	// ============================================================================================ schematic
	private MinecraftServer server() {
		return level instanceof ServerLevel sl ? sl.getServer() : null;
	}

	private void attach(Schematic s) {
		schematic = s;
		sx = s.sx;
		sy = s.sy;
		sz = s.sz;
		totalBlocks = s.solid.length;
		rebuildPlan();
		if (cursor > order.length) {
			cursor = order.length;
		}
		if (status == Status.EMPTY || status == Status.LOADING || status == Status.ERROR) {
			status = Status.READY;
			checkSpace("Loaded " + schematicName + " (" + n(totalBlocks) + " blocks). ");
		}
		dirty();
	}

	/** Looks at the space the (resized) machine needs. Never changes the world; just sets the flag and the message. */
	private void checkSpace(String lead) {
		if (!(level instanceof ServerLevel sl) || !hasSchematic()) {
			spaceClear = true;
			return;
		}
		boolean was = spaceClear;
		PrinterFrame.Space sp = PrinterConfig.get().requireClearSpace ? PrinterFrame.check(sl, origin(), sizeX(), sizeY(), sizeZ()) : PrinterFrame.Space.CLEAR;
		spaceClear = sp.clear();
		String size = frameW() + " × " + frameH() + " × " + frameD();
		if (sp.clear()) {
			if (lead != null) {
				say(lead + "Printer resized to " + size + " around the " + sizeX() + " × " + sizeY() + " × " + sizeZ() + " build." + (status == Status.READY ? " Check the outline, then press Start." : ""), false);
			} else if (!was) {
				say("The space is clear now (printer " + size + "). Press Start.", false);
			}
			return;
		}
		if (sp.outsideWorld()) {
			say("The printer (" + size + ") would go outside the world height. Move it with the Y buttons. Nothing was changed.", true);
		} else if (sp.notLoaded()) {
			say("Part of the space the printer needs (" + size + ") is not loaded yet. Walk closer and it will check again. Nothing was changed.", true);
		} else {
			say("Not enough clear space for the printer (" + size + "): " + sp.firstName() + " at " + sp.firstPos().toShortString() + " is in the way"
					+ (sp.blockers() > 1 ? ", plus " + n(sp.blockers() - 1) + " more block" + (sp.blockers() > 2 ? "s" : "") : "")
					+ ". Clear that space or move or turn the build area. Nothing was removed.", true);
		}
	}

	/** The schematic's size is outside what a printer can grow to (server setting). Returns null when fine. */
	public static String tooBig(int w, int h, int d) {
		PrinterConfig c = PrinterConfig.get();
		if (w > c.maxSizeXZ || d > c.maxSizeXZ || h > c.maxSizeY) {
			return "That schematic is " + w + " × " + h + " × " + d + ". The biggest printer is " + c.maxSizeXZ + " × " + c.maxSizeY + " × " + c.maxSizeXZ + " (width × height × depth).";
		}
		return null;
	}

	private void rebuildPlan() {
		if (schematic == null) {
			plan = null;
			order = null;
			orderLength = 0;
			return;
		}
		plan = new Plan(schematic, origin(), rotationEnum());
		order = plan.buildOrder();
		orderLength = order.length;
		needCacheCursor = -1;
	}

	private void setSchematic(String id, String name, String file, Schematic s) {
		schematicId = id;
		schematicName = name;
		sourceFile = file;
		schematic = null;
		cursor = placed = alreadyThere = obstructed = unprintable = 0;
		head = null;
		layer = 0;
		status = Status.LOADING;
		if (s != null) {
			attach(s);
		}
		dirty();
	}

	/** Called every server tick. */
	public void serverTick() {
		MinecraftServer server = server();
		if (server == null) {
			return;
		}
		if (pendingImport != null && pendingImport.isDone()) {
			CompletableFuture<SchematicStore.Imported> f = pendingImport;
			pendingImport = null;
			try {
				SchematicStore.Imported imp = f.join();
				String big = tooBig(imp.schematic().sx, imp.schematic().sy, imp.schematic().sz);
				if (big != null) {
					status = schematicId.isEmpty() ? Status.EMPTY : (schematic != null ? Status.READY : Status.ERROR);
					say(big, true);
					writeCardAfterImport = false;
					return;
				}
				setSchematic(imp.id(), displayName(imp.schematic(), imp.file()), imp.file(), imp.schematic());
				if (writeCardAfterImport) {
					writeCard(null);
				}
			} catch (Exception e) {
				Throwable c = e.getCause() != null ? e.getCause() : e;
				status = schematicId.isEmpty() ? Status.EMPTY : (schematic != null ? Status.READY : Status.ERROR);
				say("Could not load that file: " + (c.getMessage() == null ? c.toString() : c.getMessage()), true);
			}
			writeCardAfterImport = false;
		}
		if (!schematicId.isEmpty() && schematic == null && pendingImport == null) {
			Schematic s = SchematicStore.poll(server, schematicId);
			if (s != null) {
				attach(s);
			} else if (SchematicStore.failure(schematicId) != null && status != Status.ERROR) {
				status = Status.ERROR;
				say("Schematic data not found: " + SchematicStore.failure(schematicId) + ". Load the file again.", true);
			}
		}
		if (schematic != null && (status == Status.PRINTING || status == Status.WAITING)) {
			printStep((ServerLevel) level);
		}
		if (!spaceClear && status == Status.READY && hasSchematic() && level.getGameTime() % 20 == 0) {
			checkSpace(null);
			dirty();
		}
		boolean active = status == Status.PRINTING;
		BlockState bs = getBlockState();
		if (bs.hasProperty(PrinterBlock.ACTIVE) && bs.getValue(PrinterBlock.ACTIVE) != active) {
			level.setBlock(worldPosition, bs.setValue(PrinterBlock.ACTIVE, active), Block.UPDATE_ALL);
		}
		long now = level.getGameTime();
		if (dirtySync && now - lastSync >= 4) {
			dirtySync = false;
			lastSync = now;
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	public void clientTick() {
		// smoothing happens in the renderer
	}

	private static String displayName(Schematic s, String file) {
		String n = s.name == null ? "" : s.name.trim();
		if (n.isEmpty() || n.equalsIgnoreCase("unnamed") || n.matches("[0-9a-f]{20}")) {
			String f = file.contains("/") ? file.substring(file.lastIndexOf('/') + 1) : file;
			int d = f.lastIndexOf('.');
			n = d > 0 ? f.substring(0, d) : f;
		}
		return n.length() > 64 ? n.substring(0, 64) : n;
	}

	// ============================================================================================ printing
	private void printStep(ServerLevel level) {
		if (status == Status.WAITING) {
			if (--waitTimer > 0) {
				return;
			}
			waitTimer = 20;
			budget = Math.max(budget, 1f);
		} else {
			budget = Math.min(budget + speed / 20f, Math.max(1f, speed / 20f) + 1f);
		}
		InputStorage storage = null;
		int placedNow = 0;
		int checks = 0;
		BlockPos lastPlaced = null;
		while (cursor < order.length && budget >= 1f && checks < 2048) {
			checks++;
			int idx = order[cursor];
			BlockPos pos = plan.worldPos(idx);
			BlockState want = plan.expected(idx);
			head = pos;
			layer = schematic.yOf(idx);
			if (!level.isInWorldBounds(pos)) {
				unprintable++;
				cursor++;
				continue;
			}
			if (!level.isLoaded(pos)) {
				waitOn(null, "Waiting: the build area near " + pos.toShortString() + " is not loaded. Stay close to the build.");
				return;
			}
			BlockState cur = level.getBlockState(pos);
			if (cur == want) {
				alreadyThere++;
				cursor++;
				continue;
			}
			if (!PrintRules.replaceable(cur)) {
				obstructed++;
				cursor++;
				continue;
			}
			if (PrintRules.isFreeHalf(want)) {
				BlockPos pp = PrintRules.partnerOf(want, pos);
				BlockState pw = pp == null ? null : plan.expectedAt(pp);
				if (freeMode || (pw != null && level.getBlockState(pp) == pw)) {
					place(level, pos, want);
					placed++;
					placedNow++;
					lastPlaced = pos;
					budget -= 1f;
				} else {
					unprintable++;
				}
				cursor++;
				continue;
			}
			Item item = PrintRules.itemFor(want);
			int count = PrintRules.countFor(want);
			boolean noItem = item == Items.AIR || count <= 0 || PrintRules.isFluidBlock(want);
			if (noItem && !freeMode) {
				unprintable++;
				cursor++;
				continue;
			}
			if (!freeMode) {
				if (storage == null) {
					storage = InputStorage.scan(level, worldPosition, PrinterConfig.get().maxInputContainers);
				}
				int have = storage.count(item);
				if (have < count) {
					String where = storage.containers.isEmpty() ? " No input chest found: put chests, barrels or hoppers right next to the printer." : "";
					waitOn(item, "Paused: out of " + itemName(item) + " (needs " + count + ", has " + have + "). Add more to the input chests and it carries on." + where);
					return;
				}
				int got = storage.extract(item, count);
				if (got < count) {
					ItemStack back = storage.insert(new ItemStack(item, got));
					if (!back.isEmpty()) {
						Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.2, worldPosition.getZ() + 0.5, back);
					}
					waitOn(item, "Paused: out of " + itemName(item) + ".");
					return;
				}
			}
			place(level, pos, want);
			BlockPos pp = PrintRules.partnerOf(want, pos);
			if (pp != null) {
				BlockState pw = plan.expectedAt(pp);
				if (pw != null && PrintRules.isFreeHalf(pw) && pw.getBlock() == want.getBlock() && level.isLoaded(pp) && PrintRules.replaceable(level.getBlockState(pp))) {
					place(level, pp, pw);
				}
			}
			placed++;
			placedNow++;
			lastPlaced = pos;
			budget -= 1f;
			cursor++;
		}
		if (status == Status.WAITING && (placedNow > 0 || checks > 0)) {
			status = Status.PRINTING;
			waitingFor = null;
			say("Printing again: materials found.", false);
		}
		if (cursor >= order.length) {
			status = Status.DONE;
			head = null;
			budget = 0;
			say("Done! Printed " + n(placed) + " blocks" + (alreadyThere > 0 ? ", " + n(alreadyThere) + (alreadyThere == 1 ? " was" : " were") + " already there" : "")
					+ (obstructed > 0 ? ", " + n(obstructed) + " spots were blocked" : "")
					+ (unprintable > 0 ? ", " + n(unprintable) + " can't be printed in survival (water, lava, fire...)" : "") + ".", false);
			level.playSound(null, worldPosition, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.8f, 1.2f);
		}
		if (placedNow > 0 && lastPlaced != null) {
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, lastPlaced.getX() + 0.5, lastPlaced.getY() + 1.05, lastPlaced.getZ() + 0.5, 6, 0.3, 0.05, 0.3, 0.05);
			if (level.getGameTime() % 4 == 0) {
				BlockState st = level.getBlockState(lastPlaced);
				final BlockPos sp = lastPlaced;
				st.getSounds(level).placeSound().ifPresent(snd -> level.playSound(null, sp.getX() + 0.5, sp.getY() + 0.5, sp.getZ() + 0.5, snd, SoundSource.BLOCKS, 0.6f, 0.9f));
			}
		}
		dirty();
	}

	private void waitOn(Item item, String msg) {
		boolean changed = status != Status.WAITING || item != waitingFor;
		status = Status.WAITING;
		waitingFor = item;
		waitTimer = 20;
		budget = 0;
		if (changed || !msg.equals(message)) {
			say(msg, true);
		}
	}

	private static void place(ServerLevel level, BlockPos pos, BlockState st) {
		level.setBlock(pos, st, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}

	// ============================================================================================ materials
	/** item -> {total, still to print}; computed from the print cursor. */
	public Map<Item, int[]> needs() {
		if (schematic == null || order == null) {
			return Map.of();
		}
		if (needCache != null && needCacheCursor == cursor && needCacheId.equals(schematicId)) {
			return needCache;
		}
		Map<Item, int[]> m = new LinkedHashMap<>();
		int ahead = 0;
		for (int i = 0; i < order.length; i++) {
			BlockState st = plan.expected(order[i]);
			Item item = PrintRules.itemFor(st);
			int c = PrintRules.countFor(st);
			if (item == Items.AIR || PrintRules.isFluidBlock(st)) {
				if (i >= cursor && !PrintRules.isFreeHalf(st)) {
					ahead++;
				}
				continue;
			}
			if (c <= 0) {
				continue;
			}
			int[] r = m.computeIfAbsent(item, k -> new int[2]);
			r[0] += c;
			if (i >= cursor) {
				r[1] += c;
			}
		}
		needCache = m;
		needCacheCursor = cursor;
		needCacheId = schematicId;
		unprintableAhead = ahead;
		return m;
	}

	public InputStorage storage() {
		return InputStorage.scan(level, worldPosition, PrinterConfig.get().maxInputContainers);
	}

	// ============================================================================================ actions
	public static boolean canUseFreeMode(ServerPlayer p) {
		if (!PrinterConfig.get().allowFreeMode) {
			return false;
		}
		MinecraftServer s = p.level().getServer();
		return (s != null && s.isSingleplayerOwner(p.nameAndId())) || p.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	public void action(ServerPlayer player, int action, int arg, String text) {
		switch (action) {
			case Actions.START -> start(player);
			case Actions.PAUSE -> {
				if (status == Status.PRINTING || status == Status.WAITING) {
					status = Status.PAUSED;
					say("Paused at block " + n(cursor) + " of " + n(orderLength) + ". Press Resume to carry on.", false);
				}
			}
			case Actions.RESUME -> {
				if (status == Status.PAUSED) {
					if (freeMode && !canUseFreeMode(player)) {
						say("Free mode is on: only an operator (or the singleplayer owner) can run it.", true);
						return;
					}
					status = Status.PRINTING;
					say("Printing layer " + (layer + 1) + " of " + sy + ".", false);
				}
			}
			case Actions.CANCEL -> {
				if (status == Status.PRINTING || status == Status.PAUSED || status == Status.WAITING || status == Status.DONE) {
					status = Status.READY;
					cursor = placed = alreadyThere = obstructed = unprintable = 0;
					head = null;
					say("Cancelled. Blocks already printed stay where they are; used materials are not refunded.", false);
				}
			}
			case Actions.ROTATE -> {
				if (editable(player)) {
					rotation = (rotation + (arg < 0 ? 3 : 1)) & 3;
					rebuildPlan();
					checkSpace("Turned to " + (rotation * 90) + "°. ");
				}
			}
			case Actions.MOVE_X, Actions.MOVE_Y, Actions.MOVE_Z -> {
				if (editable(player)) {
					int a = Math.max(-64, Math.min(64, arg));
					if (action == Actions.MOVE_X) offX = clampOff(offX + a);
					if (action == Actions.MOVE_Y) offY = clampOff(offY + a);
					if (action == Actions.MOVE_Z) offZ = clampOff(offZ + a);
					rebuildPlan();
					dirty();
					checkSpace(null);
				}
			}
			case Actions.RESET_POSITION -> {
				if (editable(player)) {
					offX = offY = offZ = 0;
					rebuildPlan();
					checkSpace("Build area back behind the printer. ");
				}
			}
			case Actions.SET_SPEED -> {
				speed = Math.max(1, Math.min(PrinterConfig.get().maxBlocksPerSecond, arg));
				dirty();
			}
			case Actions.SET_FREE -> {
				if (arg != 0 && !canUseFreeMode(player)) {
					say(PrinterConfig.get().allowFreeMode ? "Free mode needs operator rights (or singleplayer)." : "Free mode is turned off in the server config.", true);
					return;
				}
				freeMode = arg != 0;
				say(freeMode ? "Free mode ON: prints without using materials (creative)." : "Free mode off: every block comes from the input chests.", false);
			}
			case Actions.LOAD_FILE -> loadFile(player, text, false);
			case Actions.LOAD_FILE_TO_CARD -> loadFile(player, text, true);
			case Actions.WRITE_CARD -> writeCard(player);
			case Actions.LOAD_CARD -> loadCard(player);
			case Actions.EJECT_CARD -> ejectCard(player);
			case Actions.UNLOAD -> {
				if (editable(player)) {
					schematicId = schematicName = sourceFile = "";
					schematic = null;
					plan = null;
					order = null;
					orderLength = 0;
					sx = sy = sz = totalBlocks = 0;
					cursor = placed = alreadyThere = obstructed = unprintable = 0;
					head = null;
					status = Status.EMPTY;
					spaceClear = true;
					say("Unloaded. Pick a file or insert a card.", false);
				}
			}
			default -> {
			}
		}
	}

	private static int clampOff(int v) {
		return Math.max(-MAX_OFFSET, Math.min(MAX_OFFSET, v));
	}

	private boolean editable(ServerPlayer player) {
		if (busy()) {
			say(status == Status.LOADING ? "Still loading, one moment." : "Cancel the print first to change that.", true);
			return false;
		}
		return true;
	}

	private void start(ServerPlayer player) {
		if (schematic == null || order == null) {
			say(schematicId.isEmpty() ? "Load a schematic first." : "Still loading the schematic, one moment.", true);
			return;
		}
		if (freeMode && !canUseFreeMode(player)) {
			say("Free mode is on: only an operator (or the singleplayer owner) can run it.", true);
			return;
		}
		if (status == Status.PRINTING || status == Status.WAITING) {
			return;
		}
		if (status == Status.PAUSED) {
			status = Status.PRINTING;
			say("Printing layer " + (layer + 1) + " of " + sy + ".", false);
			return;
		}
		rebuildPlan();
		BlockPos o = plan.origin;
		if (!level.isInWorldBounds(o) || !level.isInWorldBounds(o.above(sy - 1))) {
			say("The build area goes outside the world height. Move it with the Y buttons.", true);
			return;
		}
		BlockPos max = maxCorner();
		if (worldPosition.getX() >= o.getX() && worldPosition.getX() <= max.getX() && worldPosition.getY() >= o.getY() && worldPosition.getY() <= max.getY()
				&& worldPosition.getZ() >= o.getZ() && worldPosition.getZ() <= max.getZ()) {
			say("The printer is inside its own build area. Move the area first.", true);
			return;
		}
		if (!spaceClear) {
			checkSpace(null);
			if (!spaceClear) {
				return;
			}
		}
		cursor = placed = alreadyThere = obstructed = unprintable = 0;
		budget = 0;
		status = Status.PRINTING;
		say("Printing " + schematicName + ": layer 1 of " + sy + ".", false);
		StructurePrinterMod.LOGGER.info("Printer at {} started {} ({} blocks) at {} by {}", worldPosition.toShortString(), schematicName, orderLength, o.toShortString(), player.getName().getString());
	}

	private void loadFile(ServerPlayer player, String name, boolean toCard) {
		if (!editable(player)) {
			return;
		}
		MinecraftServer server = server();
		if (server == null || name == null || name.isBlank()) {
			return;
		}
		status = Status.LOADING;
		writeCardAfterImport = toCard;
		say("Loading " + name + "...", false);
		pendingImport = SchematicStore.importFile(server, name);
	}

	private void writeCard(ServerPlayer player) {
		if (card.isEmpty()) {
			say("Insert a Schematic SD Card first (right-click the printer with it).", true);
			return;
		}
		if (!hasSchematic()) {
			say("Load a schematic first, then write it to the card.", true);
			return;
		}
		card.set(ModRegistry.CARD_DATA, new CardData(schematicId, schematicName, sourceFile, sx, sy, sz, totalBlocks));
		say("Wrote " + schematicName + " to the SD card.", false);
	}

	private void loadCard(ServerPlayer player) {
		CardData d = card.get(ModRegistry.CARD_DATA);
		if (d == null) {
			say(card.isEmpty() ? "No card in the printer." : "This card is blank. Load a file and press Write to card.", true);
			return;
		}
		if (!editable(player)) {
			return;
		}
		String big = tooBig(d.sx(), d.sy(), d.sz());
		if (big != null) {
			say(big, true);
			return;
		}
		MinecraftServer server = server();
		if (server == null) {
			return;
		}
		if (SchematicStore.exists(server, d.id())) {
			setSchematic(d.id(), d.name(), d.file(), null);
			say("Reading " + d.name() + " from the card...", false);
		} else if (!d.file().isEmpty()) {
			say("Card data is not in this world; reading " + d.file() + " from the schematics folder...", false);
			loadFile(player, d.file(), false);
		} else {
			say("This card's schematic is not in this world. Load the file again.", true);
		}
	}

	private void ejectCard(ServerPlayer player) {
		if (card.isEmpty()) {
			return;
		}
		ItemStack c = card;
		card = ItemStack.EMPTY;
		if (player == null || !player.getInventory().add(c)) {
			Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.1, worldPosition.getZ() + 0.5, c);
		}
		say("Card ejected.", false);
	}

	/** Right-click with a card: puts one card in (swapping out the old one) and reads it if it has a schematic. */
	public void insertCard(ServerPlayer player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		if (!held.is(ModRegistry.CARD)) {
			return;
		}
		ItemStack one = held.copyWithCount(1);
		if (!player.getAbilities().instabuild) {
			held.shrink(1);
		}
		ItemStack old = card;
		card = one;
		if (!old.isEmpty() && !player.getInventory().add(old)) {
			Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.1, worldPosition.getZ() + 0.5, old);
		}
		level.playSound(null, worldPosition, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.8f, 1.4f);
		CardData d = card.get(ModRegistry.CARD_DATA);
		if (d != null && !busy()) {
			loadCard(player);
		} else if (d == null) {
			say("Blank card inserted. Load a file and press Write to card.", false);
		} else {
			say("Card inserted. It is read when the current print is cancelled or done.", false);
		}
	}

	// ============================================================================================ save / sync
	@Override
	protected void saveAdditional(ValueOutput out) {
		super.saveAdditional(out);
		out.putString("schematic_id", schematicId);
		out.putString("schematic_name", schematicName);
		out.putString("source_file", sourceFile);
		out.putInt("sx", sx);
		out.putInt("sy", sy);
		out.putInt("sz", sz);
		out.putInt("total", totalBlocks);
		if (!card.isEmpty()) {
			out.store("card", ItemStack.CODEC, card);
		}
		out.putInt("rotation", rotation);
		out.putInt("off_x", offX);
		out.putInt("off_y", offY);
		out.putInt("off_z", offZ);
		out.putString("status", status.name());
		out.putInt("cursor", cursor);
		out.putInt("placed", placed);
		out.putInt("already", alreadyThere);
		out.putInt("obstructed", obstructed);
		out.putInt("unprintable", unprintable);
		out.putInt("speed", speed);
		out.putBoolean("free", freeMode);
		out.putString("message", message);
		out.putBoolean("message_bad", messageBad);
		out.putInt("layer", layer);
		out.putInt("order_length", orderLength);
		out.putBoolean("space_clear", spaceClear);
		if (head != null) {
			out.putInt("head_x", head.getX());
			out.putInt("head_y", head.getY());
			out.putInt("head_z", head.getZ());
		}
	}

	@Override
	protected void loadAdditional(ValueInput in) {
		super.loadAdditional(in);
		String oldId = schematicId;
		schematicId = in.getStringOr("schematic_id", "");
		schematicName = in.getStringOr("schematic_name", "");
		sourceFile = in.getStringOr("source_file", "");
		sx = in.getIntOr("sx", 0);
		sy = in.getIntOr("sy", 0);
		sz = in.getIntOr("sz", 0);
		totalBlocks = in.getIntOr("total", 0);
		card = in.read("card", ItemStack.CODEC).orElse(ItemStack.EMPTY);
		rotation = in.getIntOr("rotation", 0) & 3;
		offX = in.getIntOr("off_x", 0);
		offY = in.getIntOr("off_y", 0);
		offZ = in.getIntOr("off_z", 0);
		try {
			status = Status.valueOf(in.getStringOr("status", "EMPTY"));
		} catch (IllegalArgumentException e) {
			status = Status.EMPTY;
		}
		cursor = Math.max(0, in.getIntOr("cursor", 0));
		placed = in.getIntOr("placed", 0);
		alreadyThere = in.getIntOr("already", 0);
		obstructed = in.getIntOr("obstructed", 0);
		unprintable = in.getIntOr("unprintable", 0);
		speed = Math.max(1, in.getIntOr("speed", PrinterConfig.get().defaultBlocksPerSecond));
		freeMode = in.getBooleanOr("free", false);
		message = in.getStringOr("message", "");
		messageBad = in.getBooleanOr("message_bad", false);
		layer = in.getIntOr("layer", 0);
		orderLength = in.getIntOr("order_length", 0);
		spaceClear = in.getBooleanOr("space_clear", true);
		int hx = in.getIntOr("head_x", Integer.MIN_VALUE);
		head = hx == Integer.MIN_VALUE ? null : new BlockPos(hx, in.getIntOr("head_y", 0), in.getIntOr("head_z", 0));
		if (!oldId.equals(schematicId)) {
			schematic = null;
			plan = null;
			order = null;
		}
		if (status == Status.LOADING && schematicId.isEmpty()) {
			status = Status.EMPTY;
		}
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries) {
		return saveCustomOnly(registries);
	}
}
