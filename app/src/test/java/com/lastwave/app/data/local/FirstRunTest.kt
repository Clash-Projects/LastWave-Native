package com.lastwave.app.data.local

import org.junit.Assert.*
import org.junit.Test

class FirstRunTest {
    @Test fun installAndUpdate() {
        assertTrue(needsSetup(null, 10, 10))
        assertFalse(needsSetup(null, 10, 11))
        assertFalse(needsSetup(null, 0, 0))
        assertFalse(needsSetup("done", 10, 10))
        assertFalse(needsSetup("legacy", 10, 10))
        assertTrue(needsSetup("ACCOUNT", 10, 11))
    }

    @Test fun accountRequiresAnExplicitChoice() {
        assertFalse(canContinue(SetupStep.ACCOUNT, false, false))
        assertTrue(canContinue(SetupStep.ACCOUNT, false, true))
        assertTrue(canContinue(SetupStep.ACCOUNT, true, false))
        assertTrue(canContinue(SetupStep.ACCESS, false, false))
    }

    @Test fun importKeepsAccountsTasteAndDeviceAccess() {
        assertEquals(11, setupSteps(false).size)
        assertEquals(listOf(SetupStep.WELCOME, SetupStep.NAME, SetupStep.ACCOUNT, SetupStep.SERVICES,
            SetupStep.TASTE, SetupStep.ARTISTS, SetupStep.ACCESS, SetupStep.READY), setupSteps(true))
    }
}
