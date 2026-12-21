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

    public static final int DOWN = 0;
    public static final int MOVE = 1;
    public static final int UP = 2;
    /** The finger went on to swipe the page. */
    public static final int CANCEL = 3;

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

    public String id = "";
    public String value = "";

    public SkinEvent(int type) {
        this.type = type;
    }
}
