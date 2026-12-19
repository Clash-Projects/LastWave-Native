package com.lastwave.app.ui.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellNavGuardTest {
    @Test
    fun navigatesWhileShellEntryIsCurrent() {
        assertTrue(shouldNavigateFromShell("shell-1", "shell-1"))
    }

    @Test
    fun dropsNavigationAfterUserLeftTheShell() {
        assertFalse(shouldNavigateFromShell("feed_playlist-2", "shell-1"))
    }

    @Test
    fun dropsNavigationWhenThereIsNoCurrentEntry() {
        assertFalse(shouldNavigateFromShell(null, "shell-1"))
    }
}
