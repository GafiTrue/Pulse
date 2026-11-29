package dev.pulse.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import retrofit2.HttpException
import java.io.IOException

internal enum class Screen(val label:Int) {
    Dashboard(R.string.dashboard), Servers(R.string.servers), Incidents(R.string.incidents), AI(R.string.ai);
    companion object { val initial=Dashboard }
}
internal enum class Link(val label:Int) { Loading(R.string.loading),Online(R.string.online),Offline(R.string.no_network),
    Backend(R.string.backend_offline),Invalid(R.string.invalid_response),Rejected(R.string.rejected) }

internal data class PulseState(val dark:Boolean?=null,val hour:Boolean=false,val link:Link=Link.Loading,
    val snapshot:Snapshot=Snapshot(),val issue:String="",val query:String="",val filter:ServerStatus?=null,
    val stale:Boolean=true) {
    val nodes get()=snapshot.nodes
    val visibleNodes get()=nodes.filter { it.name.contains(query.trim(),ignoreCase=true) && (filter==null || it.status==filter) }
}
internal class PulseViewModel(private val repository:ServerRepository,private val connected:()->Boolean,
    initialDark:Boolean?=null,private val saveTheme:(Boolean)->Unit={}):ViewModel() {
    private val mutable=MutableStateFlow(PulseState(dark=initialDark))
    val state=mutable.asStateFlow()
    private var observer:Job?=null
    private var request:Job?=null
    private val interval get()=if(state.value.hour) "1h" else "15m"
    init { observe();retry() }

    private fun observe() {
        observer?.cancel()
        val key=interval
        observer=viewModelScope.launch {
            repository.observe(key).collect { snapshot ->
                mutable.update { it.copy(snapshot=snapshot, stale=it.link!=Link.Online || expired(snapshot)) }
            }
        }
    }
    private fun expired(snapshot:Snapshot)= System.currentTimeMillis()-(snapshot.updated ?: 0L)>60000
    fun retry() = refresh(null)
    fun window(hour:Boolean) {
        if(hour==state.value.hour) return
        request?.cancel()
        mutable.update { it.copy(hour=hour,snapshot=Snapshot(),stale=true) }
        observe();retry()
    }
    private fun refresh(target:String?) {
        request?.cancel()
        val key=interval
        request=viewModelScope.launch {
            mutable.update { it.copy(link=Link.Loading,issue="",stale=true) }
            try {
                if(target!=null) repository.register(target)
                repository.refresh(key)
                mutable.update { it.copy(link=Link.Online, stale=expired(it.snapshot)) }
                delay(61000)
                mutable.update { it.copy(stale=expired(it.snapshot)) }
            } catch(cancel:CancellationException) { throw cancel }
            catch(e:Exception) {
                val http=e as? HttpException
                val error=http?.response()?.errorBody()?.let { body ->
                    runCatching { json.decodeFromString<ErrorDto>(body.string()) }.getOrNull()
                }
                val link=when {
                    http!=null && http.code() in 400..499 -> Link.Rejected
                    http!=null -> Link.Backend
                    e is IOException && !connected() -> Link.Offline
                    e is IOException -> Link.Backend
                    else -> Link.Invalid
                }
                val id=error?.requestId ?: http?.response()?.headers()?.get("X-Request-ID")
                mutable.update { it.copy(link=link,stale=true,issue=listOfNotNull(http?.code()?.toString(),error?.code,id).joinToString(" · ")) }
            }
        }
    }
    fun theme(dark:Boolean) {saveTheme(dark);mutable.update { it.copy(dark=dark) }}
    fun search(query:String)=mutable.update { it.copy(query=query) }
    fun filter(status:ServerStatus?)=mutable.update { it.copy(filter=status) }
    fun register(id:String):Boolean {
        val target=id.trim()
        if(!targetPattern.matches(target)) return false
        refresh(target)
        return true
    }
}
