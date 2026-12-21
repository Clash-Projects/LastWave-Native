package com.lastwave.app.skincode;

import android.os.SharedMemory;

/**
 * App to sandbox only. The sandbox is never handed a binder of the app's: it answers
 * through the shared memory in `start`, so it has nothing to call or flood.
 */
oneway interface ISkinCode {
    void start(in SharedMemory dex, int dexSize, in SharedMemory output, String className, int width, int height);
    void song(String title, String artist, String album, long durationMs);
    void playing(boolean playing);
    void touch(int touch, float x, float y, int tap);
    void setting(String id, String value);
    void draw(int request, long positionMs, float beat);
    void stop();
    void key(int key);
}
