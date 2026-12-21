package com.lastwave.skin.api;

/** All a skin's code can ask of LastWave. */
public interface SkinHost {
    int width();

    int height();

    /**
     * Sets what <code>{code.name}</code> shows in the skin's texts; null clears it. Names are up to 24
     * of a-z, 0-9 and _, values up to 200 characters, 32 names in all. Anything else is ignored.
     */
    void setText(String name, String value);

    /** Runs "play", "next" and so on, once, and only right after the user tapped the surface. */
    void runAction(String action);

    /**
     * 2 for this API. Older LastWave has neither this nor {@link #setFrameRate}: code that must run
     * there too calls them inside a catch of LinkageError.
     */
    int version();

    /**
     * Frames a second wanted while music plays, 1 to 60; 30 until asked. LastWave may give fewer,
     * for example with battery saver on.
     */
    void setFrameRate(int fps);
}
