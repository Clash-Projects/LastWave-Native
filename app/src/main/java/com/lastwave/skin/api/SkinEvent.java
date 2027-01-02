package com.lastwave.skin.api;

/** Only the fields named for its {@link #type} are set. */
public final class SkinEvent {
    /** {@link #title}, {@link #artist}, {@link #album}, {@link #durationMs}. */
    public static final int SONG = 1;
    public static final int PLAY = 2;
    public static final int PAUSE = 3;
    /** {@link #beat}. */
    public static final int BEAT = 4;
    /** {@link #touch}, {@link #x}, {@link #y}, {@link #tap}. */
    public static final int TOUCH = 5;
    /** {@link #id}, {@link #value}. */
    public static final int SETTING = 6;
    /** {@link #key}, {@link #pressed}. Since API 2; older LastWave never sends it. */
    public static final int KEY = 7;

    public static final int DOWN = 0;
    public static final int MOVE = 1;
    public static final int UP = 2;
    /** The finger went on to swipe the page. */
    public static final int CANCEL = 3;

    public static final int KEY_UP = 0;
    public static final int KEY_DOWN = 1;
    public static final int KEY_LEFT = 2;
    public static final int KEY_RIGHT = 3;
    public static final int KEY_A = 4;
    public static final int KEY_B = 5;
    public static final int KEY_C = 6;
    public static final int KEY_X = 7;
    public static final int KEY_Y = 8;
    public static final int KEY_Z = 9;
    public static final int KEY_L = 10;
    public static final int KEY_R = 11;
    public static final int KEY_START = 12;
    public static final int KEY_SELECT = 13;

    public final int type;

    public String title = "";
    public String artist = "";
    public String album = "";
    public long durationMs;

    public float beat;

    public int touch;
    /** 0 to 1 across and down the surface. */
    public float x;
    public float y;
    /** On UP: this was a tap, so {@link SkinHost#runAction} works now. */
    public boolean tap;

    /** One of the KEY_ numbers. */
    public int key;
    /** True when the key went down, false when it came back up. */
    public boolean pressed;

    public String id = "";
    public String value = "";

    public SkinEvent(int type) {
        this.type = type;
    }
}
