package dev.pulse.app

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class PersonalizationTest {
    @Test fun draftReordersDuplicateMetricsWithoutMutatingSavedLayout() {
        val one=Widget.create(WidgetType.RAM).copy(server="demo-node")
        val two=Widget.create(WidgetType.RAM).copy(server="demo-node-2",period=WidgetPeriod.Hour)
        val saved=UxProfile(widgets=listOf(one,two))
        val draft=saved.widgets.moveWidget(two.id,0).map {
            if(it.id==one.id) it.copy(large=false,style=WidgetStyle.Series) else it
        }
        assertNotEquals(one.id,two.id)
        assertEquals(listOf(one.id,two.id),saved.widgets.map(Widget::id))
        assertEquals(listOf(two.id,one.id),draft.map(Widget::id))
        assertEquals(one,saved.widgets.first())
        assertEquals(listOf(two),draft.filterNot {it.id==one.id})
        assertEquals(saved.widgets,saved.widgets.moveWidget(one.id,-1))
        assertTrue(Preset.Default.widgets().isNotEmpty())
    }

    @Test fun profileRetainsGroupsAndCanSaveEmptyDashboard() {
        val profile=UxProfile(widgets=emptyList(),preset=Preset.Custom,
            servers=mapOf("demo-node" to ServerMetadata(true,"Database","db")),
            groups=listOf(ServerGroup("db","Database")),appearance=Appearance.Dark,refreshSeconds=15)
        assertEquals(profile,json.decodeFromString<UxProfile>(json.encodeToString(UxProfile.serializer(),profile)))
    }

    @Test fun zeroSortsAheadOfMissingAndAliasMatches() {
        val nodes=listOf(Node("missing",ServerStatus.UP),Node("reading",ServerStatus.UP,
            history=listOf(Reading(1,0.0,null,null,null,null,null))))
        val profile=UxProfile(servers=mapOf("reading" to ServerMetadata(true,"Production","prod")),
            groups=listOf(ServerGroup("prod","Production")))
        val actual=filterServers(nodes,profile,IncidentState(),"",null,null,false,ServerOrder.CPU,false)
        assertEquals(listOf("reading","missing"),actual.map(Node::name))
        assertEquals(listOf("reading"),filterServers(nodes,profile,IncidentState(),"prod",null,"prod",
            true,ServerOrder.Name,false).map(Node::name))
    }

    @Test fun chartZoomRetainsAnchorAndPanningClampsToRealWindow() {
        val zoomed=ChartViewport().transform(.65f,0f,2f)
        assertEquals(.65,zoomed.at(.65f),.00001)
        assertEquals(.5,zoomed.span,.00001)
        assertEquals(0.0,zoomed.transform(.65f,2f,1f).start,.00001)
        assertEquals(.5,zoomed.transform(.65f,-2f,1f).start,.00001)
        assertEquals(.5,zoomed.show(1.0).start,.00001)
        assertEquals(15_000L,refreshDelay(15,0))
        assertEquals(120_000L,refreshDelay(60,3))
    }

    @Test fun archivedReportUsesAnalysisEvidenceAndDoesNotInventACurrentStatus() {
        val result=DiagnosisDto("live","2026-12-04T09:00:00Z","Saved",
            emptyList(),mapOf("incident" to JsonObject(mapOf("status" to JsonPrimitive("active"),
                "alert" to JsonPrimitive("TargetDown"),"start" to JsonPrimitive("2026-12-04T08:55:00Z")))),
            emptyList(),emptyList(),incidentServer="demo-node")
        val report=diagnosisReport(ReportSource(null,result,"old-id"),Instant.EPOCH,Int::toString)
        assertTrue(report.contains("old-id"))
        assertTrue(report.contains("demo-node"))
        assertTrue(report.contains("TargetDown"))
        assertTrue(report.contains(R.string.ux_report_active.toString()))
        assertTrue(report.contains(R.string.ux_incident_unavailable.toString()))
        assertFalse(report.contains(R.string.ux_report_resolved.toString()))
    }

    @Test fun reportAndTimelineOnlyUseActualOptionalEventsAndAllowlistedEvidence() {
        val row=IncidentRow("id","TargetDown","demo-node","critical","active","Untrusted annotation",
            "Authorization: Bearer should-not-appear",2000,null,null)
        val result=DiagnosisDto("fixture","2026-12-04T09:00:00Z","Summary",
            listOf(HypothesisDto("Check the exporter",listOf("availability_after"),"high")),
            mapOf("availability_after" to JsonObject(mapOf("metric" to JsonPrimitive("availability"),
                "min" to JsonPrimitive(0),"unauthorized_field" to JsonPrimitive("should-not-appear")))),
            emptyList(),emptyList(),telemetry="partial",coverage=mapOf("availability" to DiagnosisCoverage(31,1)))
        val events=incidentEvents(row,result)
        assertEquals(listOf(R.string.ux_alert_started,R.string.ux_last_analysis),events.map(TimelineEvent::title))
        assertEquals(0.0,result.evidence().single().value("min")!!.toDouble(),0.0)
        assertNull(result.copy(provider="gigachat-3-ultra").providerName())
        assertEquals("GigaChat 3 Ultra",result.copy(provider="gigachat-3-ultra",mode="live").providerName())
        assertNull(result.copy(mode="live").providerName())
        val body=diagnosisReport(ReportSource(row,result),Instant.EPOCH,Int::toString)
        assertTrue(body.contains("demo-node"))
        assertTrue(body.contains("1 / 31"))
        assertTrue(body.contains("min: 0"))
        assertFalse(body.contains("Bearer"))
        assertFalse(body.contains("should-not-appear"))
    }
}
