package dev.pulse.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenTest {
    @Test fun newSessionStartsOnDashboard() {
        assertEquals(Screen.Dashboard, Screen.initial)
    }
}
