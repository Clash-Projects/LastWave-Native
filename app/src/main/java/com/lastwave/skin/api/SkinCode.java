package com.lastwave.skin.api;

import android.graphics.Canvas;

/**
 * What a skin's code implements, with a public constructor that takes nothing. All calls come
 * one after another on a single thread; one that throws, or takes seconds, ends the code.
 */
public interface SkinCode {
    default void onStart(SkinHost host) {}

    default void onEvent(SkinEvent event) {}

    /** The canvas starts out transparent every time and is {@link SkinHost#width()} pixels wide. */
    void onDraw(Canvas canvas, SkinFrame frame);
}
