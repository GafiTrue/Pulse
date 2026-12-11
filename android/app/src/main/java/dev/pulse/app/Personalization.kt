package dev.pulse.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable internal enum class WidgetType(val title:Int) {
    Overview(R.string.overview), Servers(R.string.availability), CPU(R.string.metric_cpu),
    RAM(R.string.metric_ram), Disk(R.string.disk), Network(R.string.network), Uptime(R.string.uptime),
    History(R.string.ux_availability_history), Active(R.string.ux_active_incidents),
    Critical(R.string.ux_critical_incidents), Recent(R.string.incidents),
    Favorites(R.string.ux_favorites), Diagnosis(R.string.diagnosis_title), Chart(R.string.ux_metric_chart);
    fun metric(chart:Metric):Metric? = when(this) {
        CPU -> Metric.CPU; RAM -> Metric.RAM; Disk -> Metric.DISK; Network -> Metric.NETWORK
        Uptime -> Metric.UPTIME; History -> Metric.AVAILABILITY; Chart -> chart
        else -> null
    }
}
@Serializable internal enum class WidgetStyle(val title:Int) {
    Gauge(R.string.ux_gauge), Stat(R.string.ux_stat), Sparkline(R.string.ux_sparkline),
    Series(R.string.ux_time_series), Timeline(R.string.ux_timeline), Uptime(R.string.uptime),
    Network(R.string.network);
    companion object {
        fun options(metric:Metric?)=when(metric) {
            Metric.CPU,Metric.RAM,Metric.DISK -> listOf(Gauge,Stat,Sparkline,Series)
            Metric.UPTIME -> listOf(Uptime,Stat,Sparkline,Series)
            Metric.NETWORK -> listOf(Network,Stat,Sparkline,Series)
            Metric.AVAILABILITY -> listOf(Timeline,Stat,Sparkline,Series)
            null -> listOf(Stat)
        }
    }
}
@Serializable internal enum class WidgetPeriod(val title:Int) {
    Dashboard(R.string.dashboard), Short(R.string.ux_period_short), Hour(R.string.ux_period_hour);
    fun hour(dashboard:Boolean)=when(this) { Dashboard->dashboard; Short->false; Hour->true }
}
@Serializable internal data class Widget(
    val id:String, val type:WidgetType, val style:WidgetStyle=WidgetStyle.Stat, val large:Boolean=true,
    val server:String?=null, val period:WidgetPeriod=WidgetPeriod.Dashboard, val chart:Metric=Metric.CPU
) {
    fun metric()=type.metric(chart)
    companion object {
        fun create(type:WidgetType)=Widget(UUID.randomUUID().toString(),type,
            WidgetStyle.options(type.metric(Metric.CPU)).first())
    }
}
@Serializable internal enum class Preset(val title:Int) {
    Default(R.string.ux_default), Minimal(R.string.ux_minimal), Performance(R.string.ux_performance),
    Availability(R.string.availability), IncidentResponse(R.string.ux_incident_response), Custom(R.string.ux_custom);

    fun widgets(legacyDefault:Boolean=false):List<Widget> {
        val overview=Widget("overview",WidgetType.Overview)
        val cpu=Widget("cpu",WidgetType.CPU,WidgetStyle.Gauge,false)
        val ram=Widget("ram",WidgetType.RAM,WidgetStyle.Gauge,false)
        val disk=Widget("disk",WidgetType.Disk,WidgetStyle.Gauge,false)
        val history=Widget("history",WidgetType.History,WidgetStyle.Timeline)
        val chart=Widget("chart",WidgetType.Chart,WidgetStyle.Series)
        val recent=Widget("recent",WidgetType.Recent)
        val ai=Widget("ai",WidgetType.Diagnosis)
        val active=Widget("active",WidgetType.Active)
        val favorites=Widget("favorites",WidgetType.Favorites)
        return when(this) {
            Default -> if (legacyDefault) {
                listOf(overview,cpu,ram,disk,Widget("up",WidgetType.Uptime,WidgetStyle.Uptime,false),chart,recent,ai)
            } else {
                listOf(overview,chart,ram,disk,Widget("network",WidgetType.Network,WidgetStyle.Sparkline,false),
                    Widget("up",WidgetType.Uptime,WidgetStyle.Uptime,false),history,ai,recent)
            }
            Minimal -> listOf(overview,recent)
            Performance -> listOf(overview,cpu,ram,disk,Widget("network",WidgetType.Network,WidgetStyle.Network,false),chart)
            Availability -> listOf(overview,history,favorites)
            IncidentResponse -> listOf(active,Widget("critical",WidgetType.Critical),recent,ai)
            Custom -> emptyList()
        }
    }
}
@Serializable internal enum class Appearance { System, Light, Dark }
@Serializable internal enum class Language { System, English, Russian }
@Serializable internal data class ServerGroup(val id:String, val title:String, val colorIndex:Int=0)
@Serializable internal data class ServerMetadata(val favorite:Boolean=false,val alias:String="",val group:String?=null)
@Serializable internal data class UxProfile(
    val version:Int=1, val widgets:List<Widget> = Preset.Default.widgets(), val preset:Preset=Preset.Default,
    val servers:Map<String,ServerMetadata> = emptyMap(), val groups:List<ServerGroup> = emptyList(),
    val appearance:Appearance=Appearance.System,val language:Language=Language.System,
    val refreshSeconds:Int=30,val hour:Boolean=false,val detailedServers:Boolean=true
)

internal fun List<Widget>.moveWidget(id:String, target:Int):List<Widget> {
    val from=indexOfFirst { it.id==id }
    if(from<0 || target !in indices || from==target) return this
    return toMutableList().apply { add(target,removeAt(from)) }
}

private val profileJson = kotlinx.serialization.json.Json(json) { encodeDefaults = true }

internal fun readProfile(body: String): UxProfile {
    val stored = profileJson.parseToJsonElement(body) as kotlinx.serialization.json.JsonObject
    val profile = profileJson.decodeFromJsonElement(UxProfile.serializer(), stored)
    // Old profiles omitted the layout when it matched the original default.
    return if ("widgets" in stored) profile else profile.copy(widgets = Preset.Default.widgets(legacyDefault = true))
}

@Entity internal data class ProfileRow(@PrimaryKey val id:Int=1,val body:String)
@Dao internal interface ProfileDao {
    @Query("SELECT * FROM ProfileRow WHERE id=1") fun observe():Flow<ProfileRow?>
    @Query("SELECT * FROM ProfileRow WHERE id=1") suspend fun read():ProfileRow?
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun write(row:ProfileRow)
    @Transaction suspend fun update(defaults:UxProfile, change:(UxProfile)->UxProfile) {
        val profile=read()?.body?.let { readProfile(it) } ?: defaults
        require(profile.version==1)
        write(ProfileRow(body=profileJson.encodeToString(UxProfile.serializer(),change(profile))))
    }
}
@Database(entities=[ProfileRow::class],version=1,exportSchema=false)
internal abstract class ProfileDatabase:RoomDatabase() { abstract fun dao():ProfileDao }

internal class PersonalizationViewModel(private val dao:ProfileDao,private val defaults:UxProfile):ViewModel() {
    private val failed=MutableStateFlow(false)
    val error=failed.asStateFlow()
    val profile=dao.observe().map { row -> row?.body?.let { data ->
        readProfile(data).also { require(it.version==1) }
    } ?: defaults }
        .catch { failed.value=true }.stateIn(viewModelScope,SharingStarted.Eagerly,defaults)
    fun save(change:(UxProfile)->UxProfile,complete:(Boolean)->Unit={}) {
        viewModelScope.launch {
            try {
                dao.update(defaults,change)
                failed.value=false
                complete(true)
            } catch(cancel:kotlinx.coroutines.CancellationException) { throw cancel }
            catch(error:Exception) { failed.value=true;complete(false) }
        }
    }
}
