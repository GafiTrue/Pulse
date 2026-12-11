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
    Backend(R.string.backend_offline),Invalid(R.string.invalid_response),Rejected(R.string.rejected), Database(R.string.db_error) }

internal sealed interface Registration {
    data object Idle:Registration
    data class Pending(val target:String):Registration
    data class Success(val target:String):Registration
    data class Error(val reason:Int,val detail:String=""):Registration
}

internal data class PulseState(val registration:Registration=Registration.Idle,val dark:Boolean?=null,val hour:Boolean=false,val link:Link=Link.Loading,
    val snapshot:Snapshot=Snapshot(),val issue:String="",val query:String="",val filter:ServerStatus?=null,
    val stale:Boolean=true,val secondary:Snapshot=Snapshot(),val secondaryStale:Boolean=true) {
    fun snapshotFor(hour:Boolean)=if(hour==this.hour) snapshot else secondary
    fun staleFor(hour:Boolean)=if(hour==this.hour) stale else secondaryStale
    val nodes get()=snapshot.nodes
    val visibleNodes get()=nodes.filter { it.name.contains(query.trim(),ignoreCase=true) && (filter==null || it.status==filter) }
}
internal class PulseViewModel(private val repository:ServerRepository,private val connected:()->Boolean,
    initialDark:Boolean?=null,startImmediately:Boolean=true,private val errorDispatcher:CoroutineDispatcher=Dispatchers.IO,private val saveTheme:(Boolean)->Unit={}):ViewModel() {
    private val mutable=MutableStateFlow(PulseState(dark=initialDark))
    val state=mutable.asStateFlow()
    private var observer:Job?=null
    private var request:Job?=null
    private var otherObserver:Job?=null
    private var otherRequest:Job?=null
    private var automaticOther:Job?=null
    private var sessionActive=startImmediately
    private var otherFreshness:Job?=null
    private var includeOtherWindow=false
    private var refreshing:Long?=null
    private var automatic:Pair<Long,PulseState>?=null
    private var otherConfirmed:Long?=null
    private val interval get()=if(state.value.hour) "1h" else "15m"
    private var generation=0L
    private var confirmed:Long?=null
    private var registrationJob:Job?=null
    private var appliedDefaultWindow:Boolean?=null
    init { if(startImmediately) retry() }

    private fun reconcile(snapshot:Snapshot) {
        val fresh=confirmed!=null && snapshot.updated==confirmed
        mutable.update { it.copy(snapshot=snapshot,link=if(fresh) Link.Online else if(it.link==Link.Online) Link.Loading else it.link,
            stale=!fresh || System.currentTimeMillis()-(snapshot.updated ?: 0L)>60000) }
    }

    fun secondaryWindow(enabled:Boolean) {
        if(includeOtherWindow==enabled) return
        includeOtherWindow=enabled
        if(enabled && sessionActive) {
            if(state.value.secondaryStale) refreshOtherWindow()
        } else otherRequest?.cancel()
    }

    private fun refreshOtherWindow(automaticRefresh:Boolean=false) {
        if(!includeOtherWindow || !sessionActive || otherRequest?.isActive==true) return
        val primary=interval
        val other=if(primary=="1h") "15m" else "1h"
        if(otherObserver?.isActive!=true) otherObserver=viewModelScope.launch {
            repository.observe(other).catch { mutable.update { it.copy(secondaryStale=true) } }
                .collect { if(interval==primary) reconcileOther(it) }
        }
        val job=viewModelScope.launch(start=CoroutineStart.LAZY) {
            try {
                val version=repository.refresh(other)
                ensureActive()
                if(!sessionActive || interval!=primary) return@launch
                otherConfirmed=version
                reconcileOther(state.value.secondary)
                otherFreshness?.cancel()
                otherFreshness=viewModelScope.launch {
                    delay((version+60_001-System.currentTimeMillis()).coerceAtLeast(0))
                    reconcileOther(state.value.secondary)
                }
            } catch(cancel:CancellationException) { throw cancel }
              catch(error:Exception) {
                otherConfirmed=null
                reconcileOther(state.value.secondary)
            }
        }
        otherRequest=job
        if(automaticRefresh) automaticOther=job
        job.start()
    }

    suspend fun endSession() {
        sessionActive=false
        generation++
        refreshing=null
        automatic=null
        automaticOther=null
        confirmed=null
        otherConfirmed=null
        includeOtherWindow=false
        mutable.value=PulseState(hour=state.value.hour)
        val jobs=viewModelScope.coroutineContext[Job]?.children?.toList().orEmpty()
        jobs.forEach { it.cancel() }
        jobs.joinAll()
    }

    fun startSession() {
        if(sessionActive) return
        sessionActive=true
        retry()
    }

    private fun reconcileOther(snapshot:Snapshot) {
        mutable.update { it.copy(secondary=snapshot,
            secondaryStale=otherConfirmed==null || otherConfirmed!=snapshot.updated ||
                System.currentTimeMillis()-(snapshot.updated ?: 0L)>60000) }
    }

    fun autoRefresh() {
        if(!sessionActive || refreshing!=null || !connected()) return
        val before=state.value
        refreshOtherWindow(automaticRefresh=true)
        retry(refreshSecondary=false)
        automatic=generation to before
    }

    fun stopAutomaticRefresh() {
        automaticOther?.cancel()
        automaticOther=null
        val (ticket,before)=automatic ?: return
        automatic=null
        if(refreshing!=ticket || generation!=ticket) return
        generation++
        refreshing=null
        request?.cancel()
        observer?.cancel()
        mutable.update { it.copy(link=before.link,stale=true,issue=before.issue) }
    }

    fun refreshPeriod(hour:Boolean) {
        if(hour!=state.value.hour) refreshOtherWindow()
        else if(refreshing==null) retry(refreshSecondary=false)
    }

    fun retry()=retry(refreshSecondary=true)

    private fun retry(refreshSecondary:Boolean) {
        if(!sessionActive) return
        if(refreshSecondary) refreshOtherWindow()
        val ticket=++generation
        refreshing=ticket
        val key=interval
        request?.cancel()
        observer?.cancel()
        confirmed=null
        mutable.update { it.copy(link=Link.Loading,issue="",stale=true) }
        observer=viewModelScope.launch {
            try {
                repository.observe(key).collect { if(ticket==generation) reconcile(it) }
            } catch(cancel:CancellationException) { throw cancel }
            catch(e:Exception) {
                if(ticket==generation) {
                    generation++
                    request?.cancel()
                    confirmed=null
                    mutable.update { it.copy(link=Link.Database,stale=true) }
                }
            }
        }
        request=viewModelScope.launch {
            if(ticket!=generation) return@launch
            try {
                val version=repository.refresh(key)
                ensureActive()
                if(!sessionActive || ticket!=generation) return@launch
                confirmed=version
                reconcile(state.value.snapshot)
                if(refreshing==ticket) refreshing=null
                delay(61000)
                if(ticket==generation) {
                    reconcile(state.value.snapshot)
                }
            } catch(cancel:CancellationException) { throw cancel }
            catch(e:Exception) {
                val (link,detail)=failure(e)
                if(ticket==generation) mutable.update { it.copy(link=link,stale=true,issue=detail) }
            } finally {
                if(refreshing==ticket) refreshing=null
            }
        }
    }

    private suspend fun failure(e:Exception):Pair<Link,String> {
        val http=e as? HttpException
        val error=http?.response()?.errorBody()?.let { body ->
            withContext(errorDispatcher) { body.use { runCatching { json.decodeFromString<ErrorDto>(it.string()) }.getOrNull() } }
        }
        val link=when {
            http!=null && http.code() in 400..499 -> Link.Rejected
            http!=null -> Link.Backend
            e is IOException && !connected() -> Link.Offline
            e is IOException -> Link.Backend
            else -> Link.Invalid
        }
        val id=error?.requestId ?: http?.response()?.headers()?.get("X-Request-ID")
        return link to listOfNotNull(http?.code()?.toString(),error?.code,id).joinToString(" · ")
    }

    fun defaultWindow(hour:Boolean) {
        if(appliedDefaultWindow==hour) return
        appliedDefaultWindow=hour
        window(hour)
    }

    fun window(hour:Boolean) {
        if(hour==state.value.hour) return
        otherObserver?.cancel()
        otherObserver=null
        otherRequest?.cancel()
        otherRequest=null
        otherConfirmed=null
        mutable.update { it.copy(hour=hour,snapshot=Snapshot(),secondary=Snapshot(),link=Link.Loading,stale=true,secondaryStale=true) }
        retry()
    }
    fun theme(dark:Boolean) {saveTheme(dark);mutable.update { it.copy(dark=dark) }}
    fun search(query:String)=mutable.update { it.copy(query=query) }
    fun filter(status:ServerStatus?)=mutable.update { it.copy(filter=status) }
    fun dismissRegistration() {
        registrationJob?.cancel()
        mutable.update { it.copy(registration=Registration.Idle) }
    }

    fun register(id:String) {
        if(state.value.registration is Registration.Pending) return
        val target=id.trim()
        if(!targetPattern.matches(target)) {
            mutable.update { it.copy(registration=Registration.Error(R.string.invalid_target)) }
            return
        }
        mutable.update { it.copy(registration=Registration.Pending(target)) }
        registrationJob=viewModelScope.launch {
            try {
                repository.register(target)
                ensureActive()
                mutable.update { it.copy(registration=Registration.Success(target)) }
                retry()
            } catch(cancel:CancellationException) { throw cancel }
            catch(e:Exception) {
                val (link,detail)=failure(e)
                mutable.update { it.copy(registration=Registration.Error(link.label,detail)) }
            }
        }
    }
}
