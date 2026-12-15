package dev.glchd.structureprinter.block;

/** Button ids sent from the printer menu to the server. */
public final class Actions {
	private Actions() {}

	public static final int START = 1;
	public static final int PAUSE = 2;
	public static final int RESUME = 3;
	public static final int CANCEL = 4;
	public static final int ROTATE = 5;
	public static final int MOVE_X = 6;
	public static final int MOVE_Y = 7;
	public static final int MOVE_Z = 8;
	public static final int RESET_POSITION = 9;
	public static final int SET_SPEED = 10;
	public static final int SET_FREE = 11;
	public static final int LOAD_FILE = 12;
	public static final int WRITE_CARD = 13;
	public static final int LOAD_CARD = 14;
	public static final int EJECT_CARD = 15;
	public static final int UNLOAD = 16;
	public static final int REFRESH_FILES = 17;
	public static final int LOAD_FILE_TO_CARD = 18;
}
