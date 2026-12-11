package dev.pulse.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardRefinementTest {
    @Test fun keepsOriginalDefaultWhenAnOldStoredProfileOmittedWidgets() {
        val saved = readProfile("""{"refreshSeconds":60}""")
        assertEquals(Preset.Default.widgets(legacyDefault = true), saved.widgets)
        assertEquals(60, saved.refreshSeconds)
        assertEquals(WidgetStyle.Series, UxProfile().widgets[1].style)
    }

    @Test fun keepsExplicitLayoutsIncludingEmptyAndCustom() {
        assertTrue(readProfile("""{"widgets":[]}""").widgets.isEmpty())
        val custom = readProfile("""{"widgets":[{"id":"x","type":"Disk","period":"Hour","large":false}],"preset":"Custom"}""")
        assertEquals(listOf(Widget("x",WidgetType.Disk,large=false,period=WidgetPeriod.Hour)), custom.widgets)
    }

    @Test fun healthRequiresCurrentCompleteIncidentTelemetry() {
        assertEquals(InfrastructureHealth.Healthy,infrastructureHealth(1,0,0,0,true,false))
        assertEquals(InfrastructureHealth.Unknown,infrastructureHealth(1,0,0,0,false,false))
        assertEquals(InfrastructureHealth.Unknown,infrastructureHealth(1,0,0,null,false,false))
        assertEquals(InfrastructureHealth.Unknown,infrastructureHealth(1,0,1,0,true,false))
        assertEquals(InfrastructureHealth.Degraded,infrastructureHealth(1,0,0,1,true,false))
        assertEquals(InfrastructureHealth.Degraded,infrastructureHealth(1,1,0,0,true,false))
        assertEquals(InfrastructureHealth.Unavailable,infrastructureHealth(0,1,0,0,true,false))
        assertEquals(InfrastructureHealth.Stale,infrastructureHealth(1,0,0,0,true,true))
    }
}
