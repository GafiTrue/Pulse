package dev.pulse.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.HttpException
import java.text.DateFormat
import java.time.Instant
import java.util.Date

@Serializable internal data class HypothesisDto(
    val summary:String, val evidence:List<String>, val uncertainty:String
)
@Serializable internal data class DiagnosisCoverage(val expected:Int,val received:Int)
@Serializable internal data class DiagnosisDto(
    val mode:String, @SerialName("generated_at") val generated:String,
    val summary:String, val hypotheses:List<HypothesisDto>, val observations:Map<String,JsonObject>,
    val checks:List<String>, val limitations:List<String>, @SerialName("manual_commands") val commands:List<String> = emptyList(),
    val telemetry:String = "", val coverage:Map<String,DiagnosisCoverage> = emptyMap()
)

@Entity internal data class DiagnosisRow(@PrimaryKey val id:String,val body:String)
@Dao internal interface DiagnosisDao {
    @Query("SELECT * FROM DiagnosisRow WHERE id=:id") fun observe(id:String):Flow<DiagnosisRow?>
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun save(row:DiagnosisRow)
}
@Database(entities=[DiagnosisRow::class],version=1,exportSchema=false)
internal abstract class DiagnosisDatabase:RoomDatabase() { abstract fun dao():DiagnosisDao }

internal class DiagnosisRepository(private val api:PulseApi,private val dao:DiagnosisDao,private val generationApi:PulseApi=api) {
    fun observe(id:String)=dao.observe(id).map { it?.let { row -> json.decodeFromString<DiagnosisDto>(row.body) } }
    suspend fun request(id:String, generate:Boolean) {
        val result=if(generate) generationApi.analyze(id) else api.previousDiagnosis(id)
        require(result.mode=="live" || result.mode=="fixture")
        Instant.parse(result.generated)
        require(result.hypotheses.all { it.evidence.all(result.observations::containsKey) })
        dao.save(DiagnosisRow(id,json.encodeToString(DiagnosisDto.serializer(),result)))
    }
}

internal data class DiagnosisState(val id:String?=null,val result:DiagnosisDto?=null,
    val busy:Boolean=false,val error:Boolean=false,val issue:String="")

internal class DiagnosisViewModel(private val repository:DiagnosisRepository):ViewModel() {
    private val mutable=MutableStateFlow(DiagnosisState())
    val state=mutable.asStateFlow()
    private var read:Job?=null
    private var request:Job?=null
    fun select(id:String) {
        if(state.value.id==id) return
        request?.cancel()
        request=null
        read?.cancel()
        mutable.value=DiagnosisState(id=id)
        read=viewModelScope.launch {
            repository.observe(id).catch { mutable.update { it.copy(error=true) } }
                .collect { result -> mutable.update { it.copy(result=result) } }
        }
        run(false)
    }
    fun analyze()=run(true)
    private fun run(generate:Boolean) {
        val id=state.value.id ?: return
        if(request?.isActive==true) return
        request=viewModelScope.launch {
            mutable.update { it.copy(busy=true,error=false,issue="") }
            try {
                repository.request(id,generate)
                mutable.update { it.copy(busy=false) }
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) {
                val http=e as? HttpException
                val missing=!generate && http?.code()==404
                val info=listOfNotNull(http?.code()?.toString(),
                    http?.response()?.headers()?.get("X-Request-ID")).joinToString(" · ")
                mutable.update { it.copy(busy=false,error=!missing,issue=info) }
            }
        }
    }
}

@Composable internal fun DiagnosisScreen(state:DiagnosisState,incidents:List<IncidentRow>,select:(String)->Unit,
                                         analyze:()->Unit,settings:()->Unit) {
    var menu by remember { mutableStateOf(false) }
    val current=incidents.firstOrNull { it.id==state.id }
    Text(stringResource(R.string.diagnosis_title),style=Title)
    TextButton(settings) { Text(stringResource(R.string.diagnosis_access)) }
    Box {
        TextButton({menu=true},enabled=incidents.isNotEmpty()) {
            Text(current?.let { it.alert+" · "+it.server } ?: stringResource(R.string.diagnosis_select))
        }
        DropdownMenu(menu,{menu=false}) {
            incidents.take(100).forEach { item ->
                DropdownMenuItem({Text(item.alert+" · "+item.server)},{menu=false;select(item.id)})
            }
        }
    }
    if(state.id==null) {
        Text(stringResource(R.string.diagnosis_pick),color=Muted)
        return
    }
    TextButton(analyze,enabled=!state.busy) { Text(stringResource(if(state.result==null) R.string.diagnosis_run else R.string.diagnosis_retry)) }
    if(state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if(state.error) Text(stringResource(if(state.result!=null) R.string.diagnosis_cached else R.string.diagnosis_error)+
        (if(state.issue.isEmpty()) "" else " · "+state.issue),color=Muted)
    val result=state.result ?: return
    Panel(tint=Lilac) {
        Text(stringResource(if(result.mode=="fixture") R.string.diagnosis_fixture else R.string.diagnosis_live),style=Title)
        Text(result.summary)
        Text(DateFormat.getDateTimeInstance().format(Date(Instant.parse(result.generated).toEpochMilli())),color=Muted)
    }
    Panel {
        Text(stringResource(when(result.telemetry) {
            "complete" -> R.string.diagnosis_complete
            "partial" -> R.string.diagnosis_partial
            "no_history" -> R.string.diagnosis_no_history
            "unavailable" -> R.string.diagnosis_unavailable
            else -> R.string.diagnosis_unknown_coverage
        }),style=Title)
        Metric.entries.forEach { metric ->
            result.coverage[metric.name.lowercase(java.util.Locale.ROOT)]?.let {
                Text(stringResource(metric.title)+" · "+stringResource(R.string.coverage,it.received,it.expected))
            }
        }
    }
    Text(stringResource(R.string.diagnosis_hypotheses),style=Title)
    result.hypotheses.forEach { hypothesis ->
        Panel {
            Text(hypothesis.summary,style=Title)
            val uncertainty=when(hypothesis.uncertainty) {
                "low" -> R.string.diagnosis_low
                "medium" -> R.string.diagnosis_medium
                else -> R.string.diagnosis_high
            }
            Text(stringResource(R.string.diagnosis_uncertainty,stringResource(uncertainty)),color=Muted)
            hypothesis.evidence.forEach { ref ->
                val observation=result.observations.getValue(ref)
                Text(ref,style=MaterialTheme.typography.labelLarge,color=Accent)
                Text(observation.entries.joinToString(" · ") { (key,value) ->
                    key+" "+((value as? JsonPrimitive)?.content ?: value.toString())
                },style=MaterialTheme.typography.bodySmall,color=Muted)
            }
        }
    }
    Panel {
        Text(stringResource(R.string.diagnosis_checks),style=Title)
        result.checks.forEach { Text(it) }
        if(result.commands.isNotEmpty()) {
            Text(stringResource(R.string.diagnosis_commands),style=Title)
            result.commands.forEach { Text(it) }
        }
        Text(stringResource(R.string.diagnosis_limits),style=Title)
        result.limitations.forEach { Text(it,color=Muted) }
    }
}
