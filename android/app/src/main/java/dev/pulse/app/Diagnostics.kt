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
    val telemetry:String = "", val coverage:Map<String,DiagnosisCoverage> = emptyMap(),
    val provider:String?=null,
    @SerialName("incident_server") val incidentServer:String?=null
)

@Entity internal data class DiagnosisRow(@PrimaryKey val id:String,val body:String)
@Dao internal interface DiagnosisDao {
    @Query("SELECT * FROM DiagnosisRow WHERE id=:id") fun observe(id:String):Flow<DiagnosisRow?>
    @Query("SELECT * FROM DiagnosisRow") fun list():Flow<List<DiagnosisRow>>
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun save(row:DiagnosisRow)
}
@Database(entities=[DiagnosisRow::class],version=1,exportSchema=false)
internal abstract class DiagnosisDatabase:RoomDatabase() { abstract fun dao():DiagnosisDao }

internal class DiagnosisRepository(private val api:PulseApi,private val dao:DiagnosisDao,private val generationApi:PulseApi=api) {
    val saved=dao.list().map { entries -> entries.mapNotNull { row ->
        runCatching { row.id to json.decodeFromString<DiagnosisDto>(row.body) }.getOrNull()
    }.toMap() }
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
    val busy:Boolean=false,val error:Boolean=false,val issue:String="",val status:Int?=null)

internal class DiagnosisViewModel(private val repository:DiagnosisRepository,startImmediately:Boolean=true):ViewModel() {
    private val mutable=MutableStateFlow(DiagnosisState())
    val state=mutable.asStateFlow()
    private val savedResults=MutableStateFlow<Map<String,DiagnosisDto>>(emptyMap())
    val saved=savedResults.asStateFlow()
    private var sessionActive=false
    init { if(startImmediately) startSession() }
    fun startSession() {
        if(sessionActive) return
        sessionActive=true
        viewModelScope.launch {
            repository.saved.catch { emit(emptyMap()) }.collect { savedResults.value=it }
        }
    }
    suspend fun endSession() {
        sessionActive=false
        val jobs=viewModelScope.coroutineContext[Job]?.children?.toList().orEmpty()
        jobs.forEach { it.cancel() }
        jobs.joinAll()
        request=null
        read=null
        savedResults.value=emptyMap()
        mutable.value=DiagnosisState()
    }
    private var read:Job?=null
    private var request:Job?=null
    fun select(id:String) {
        if(!sessionActive || state.value.id==id) return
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
    fun previous()=run(false)
    private fun run(generate:Boolean) {
        if(!sessionActive) return
        val id=state.value.id ?: return
        if(request?.isActive==true) return
        request=viewModelScope.launch {
            mutable.update { it.copy(busy=true,error=false,issue="",status=null) }
            try {
                repository.request(id,generate)
                mutable.update { it.copy(busy=false) }
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) {
                val http=e as? HttpException
                val missing=!generate && http?.code()==404
                val info=listOfNotNull(http?.code()?.toString(),
                    http?.response()?.headers()?.get("X-Request-ID")).joinToString(" · ")
                mutable.update { it.copy(busy=false,error=!missing,issue=info,status=http?.code()) }
            }
        }
    }
}
