package dev.pulse.app

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import android.net.ConnectivityManager
import androidx.room.Room
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.pullrefresh.*
import java.text.DateFormat
import java.util.Date
import android.os.Bundle
import android.os.Build
import android.os.LocaleList
import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.*

class MainActivity : ComponentActivity() {
    private val credentials by lazy { ApiCredentials(applicationContext,BuildConfig.BACKEND_URL) }
    private val diagnosisCredentials by lazy { ApiCredentials(applicationContext,BuildConfig.BACKEND_URL,slot="diagnosis") }
    private val cloud get()=BuildConfig.BACKEND_URL.startsWith("https://")
    override fun attachBaseContext(base:Context) {
        val tag=base.getSharedPreferences("app-locale",MODE_PRIVATE).getString(BuildConfig.BACKEND_URL,"").orEmpty()
        if(Build.VERSION.SDK_INT<33 && tag.isNotEmpty()) {
            val config=Configuration(base.resources.configuration)
            config.setLocale(java.util.Locale.forLanguageTag(tag))
            super.attachBaseContext(base.createConfigurationContext(config))
        } else super.attachBaseContext(base)
    }

    private fun applyLanguage(language:Language) {
        val tag=when(language) { Language.System->"";Language.English->"en";Language.Russian->"ru" }
        getSharedPreferences("app-locale",MODE_PRIVATE).edit().putString(BuildConfig.BACKEND_URL,tag).apply()
        if(Build.VERSION.SDK_INT>=33) getSystemService(LocaleManager::class.java).applicationLocales=LocaleList.forLanguageTags(tag)
        else recreate()
    }

    private val remote by lazy { api(BuildConfig.BACKEND_URL,credential=credentials::read) }
    private val endpointId=java.util.UUID.nameUUIDFromBytes(BuildConfig.BACKEND_URL.toByteArray())
    private val metricsDb by lazy {
        Room.databaseBuilder(applicationContext,PulseDatabase::class.java,"pulse-$endpointId.db").build()
    }
    private val incidentsDb by lazy {
        Room.databaseBuilder(applicationContext,IncidentDatabase::class.java,"incidents-$endpointId.db")
            .addMigrations(incidentMigration).build()
    }
    private val diagnosesDb by lazy {
        Room.databaseBuilder(applicationContext,DiagnosisDatabase::class.java,"diagnosis-$endpointId.db").build()
    }
    private val session by lazy {
        CredentialSession(applicationContext,endpointId.toString(),credentials,diagnosisCredentials) {
            metricsDb.clearAllTables()
            incidentsDb.clearAllTables()
            diagnosesDb.clearAllTables()
            ReportFiles.clear(applicationContext)
        }
    }
    private val model: PulseViewModel by viewModels {
        viewModelFactory { initializer {
            PulseViewModel(LiveRepository(remote,metricsDb.dao()),
                { getSystemService(ConnectivityManager::class.java).activeNetwork != null },startImmediately=false)
        } }
    }
    private val incidents:IncidentViewModel by viewModels {
        viewModelFactory { initializer { IncidentViewModel(LiveIncidents(remote,incidentsDb.dao()),false) } }
    }
    private val diagnosis:DiagnosisViewModel by viewModels {
        viewModelFactory { initializer {
            val generationApi=api(BuildConfig.BACKEND_URL,DIAGNOSIS_TIMEOUT_MS,diagnosisCredentials::read)
            DiagnosisViewModel(DiagnosisRepository(remote,diagnosesDb.dao(),generationApi),false)
        } }
    }
    private var syncAllowed=false

    private val ux:PersonalizationViewModel by viewModels {
        val prefs=getSharedPreferences("appearance",MODE_PRIVATE)
        val legacy=if(!prefs.contains("dark")) Appearance.System
            else if(prefs.getBoolean("dark",false)) Appearance.Dark else Appearance.Light
        viewModelFactory { initializer {
            val origin=java.util.UUID.nameUUIDFromBytes(BuildConfig.BACKEND_URL.toByteArray())
            val db=Room.databaseBuilder(applicationContext,ProfileDatabase::class.java,"preferences-$origin.db").build()
            PersonalizationViewModel(db.dao(),UxProfile(appearance=legacy))
        } }
    }

    override fun onResume() {
        super.onResume()
        if(syncAllowed) incidents.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val profile by ux.profile.collectAsStateWithLifecycle()
            val profileError by ux.error.collectAsStateWithLifecycle()
            var chartWindow by remember { mutableStateOf<Boolean?>(null) }
            val needsOther=profile.widgets.any { it.metric()!=null && it.period.hour(state.hour)!=state.hour } ||
                chartWindow?.let { it!=state.hour }==true
            LaunchedEffect(profile.hour) { model.defaultWindow(profile.hour) }
            val diagnosisState by diagnosis.state.collectAsStateWithLifecycle()
            val savedDiagnoses by diagnosis.saved.collectAsStateWithLifecycle()
            val incidentState by incidents.state.collectAsStateWithLifecycle()
            var hasToken by remember { mutableStateOf(false) }
            var credentialsDialog by remember { mutableStateOf(false) }
            var diagnosisDialog by remember { mutableStateOf(false) }
            var hasDiagnosisToken by remember { mutableStateOf(false) }
            var ready by remember { mutableStateOf(false) }
            var locked by remember { mutableStateOf(false) }
            var working by remember { mutableStateOf(false) }
            var sessionError by remember { mutableStateOf(false) }
            var signOutDialog by remember { mutableStateOf(false) }
            val allowed=ready && !working && !locked && (!cloud || hasToken)
            LaunchedEffect(Unit) {
                try {
                    val initial=withContext(Dispatchers.IO) { session.restore() }
                    hasToken=initial.api
                    hasDiagnosisToken=initial.diagnosis
                    locked=initial.locked
                } catch(cancel:CancellationException) { throw cancel }
                  catch(error:Exception) { locked=true;sessionError=true }
                ready=true
            }
            fun changeSession(slot:CredentialSlot, value:String?,completed:(Boolean)->Unit) {
                if(working) return
                working=true
                syncAllowed=false
                lifecycleScope.launch {
                    try {
                        coroutineScope {
                            launch { model.endSession() }
                            launch { incidents.endSession() }
                            launch { diagnosis.endSession() }
                        }
                        val next=withContext(Dispatchers.IO) { session.change(slot,value) }
                        hasToken=next.api
                        hasDiagnosisToken=next.diagnosis
                        locked=next.locked
                        sessionError=false
                        completed(true)
                    } catch(cancel:CancellationException) { throw cancel }
                      catch(error:Exception) {
                        hasToken=false
                        hasDiagnosisToken=false
                        locked=true
                        sessionError=true
                        completed(false)
                    } finally { working=false }
                }
            }
            LaunchedEffect(allowed,needsOther) {
                syncAllowed=allowed
                if(allowed) {
                    model.startSession()
                    incidents.startSession()
                    diagnosis.startSession()
                    model.secondaryWindow(needsOther)
                }
            }
            LaunchedEffect(profile.refreshSeconds,allowed) {
                val seconds=profile.refreshSeconds
                if(seconds==0 || !allowed) return@LaunchedEffect
                lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    var failures=0
                    try {
                        while(true) {
                            delay(refreshDelay(seconds,failures))
                            if(getSystemService(ConnectivityManager::class.java).activeNetwork!=null) {
                                failures=when(model.state.value.link) {
                                    Link.Online -> 0
                                    Link.Loading -> failures
                                    else -> (failures+1).coerceAtMost(3)
                                }
                                model.autoRefresh()
                                incidents.autoRefresh()
                            }
                        }
                    } finally {
                        model.stopAutomaticRefresh()
                        incidents.stopAutomaticRefresh()
                    }
                }
            }
            val dark = when(profile.appearance) {
                Appearance.System -> isSystemInDarkTheme()
                Appearance.Light -> false
                Appearance.Dark -> true
            }
            PulseTheme(dark) {
                val bg = (if (dark) PrecisionDarkBackground else PrecisionLightBackground).toArgb()
                SideEffect {
                    window.statusBarColor=bg; window.navigationBarColor=bg
                    WindowInsetsControllerCompat(window,window.decorView).apply {
                        isAppearanceLightStatusBars=!dark; isAppearanceLightNavigationBars=!dark
                    }
                }
                if(!allowed) {
                    Surface(Modifier.fillMaxSize()) {
                        Box(contentAlignment=Alignment.Center) {
                            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                                PulseMark()
                                Text("Pulse",style=MaterialTheme.typography.titleLarge)
                                if(sessionError) Text(stringResource(R.string.ux_session_error),color=Red)
                                if(ready && !working) TextButton(onClick={credentialsDialog=true}) { Text(stringResource(R.string.api_signin)) }
                                else CircularProgressIndicator()
                            }
                        }
                    }
                } else PulseApp(state,dark,model::window,model::retry,model::search,model::filter,
                    model::register,model::dismissRegistration,incidentState,incidents::refresh,incidents::acknowledge,
                    {credentialsDialog=true},hasToken,diagnosisState,diagnosis::select,diagnosis::analyze,{diagnosisDialog=true},profile,ux::save,savedDiagnoses,diagnosis::previous,::applyLanguage,{
                        startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/GafiTrue/Pulse")))
                    },profileError,{chartWindow=it},{signOutDialog=true},model::refreshPeriod)
                if(signOutDialog) AlertDialog(onDismissRequest={signOutDialog=false},
                    title={Text(stringResource(R.string.ux_signout))},
                    text={Text(stringResource(R.string.ux_signout_confirm))},
                    confirmButton={TextButton({
                        signOutDialog=false
                        changeSession(CredentialSlot.SignOut,null){}
                    }) {Text(stringResource(R.string.ux_signout))}},
                    dismissButton={TextButton({signOutDialog=false}) {Text(stringResource(R.string.cancel))}})
                if(diagnosisDialog) CredentialDialog(hasDiagnosisToken,{diagnosisDialog=false},R.string.diagnosis_access) { value, completed ->
                    changeSession(CredentialSlot.Diagnosis,value,completed)
                }
                if(credentialsDialog) CredentialDialog(hasToken,{credentialsDialog=false},showSignOut=false) { value, completed ->
                    changeSession(CredentialSlot.Api,value,completed)
                }
            }
        }
    }
}

private val icons = listOf(Icons.Outlined.Dashboard, Icons.Outlined.Storage, Icons.Outlined.MonitorHeart, Icons.Outlined.AutoAwesome)

@OptIn(ExperimentalMaterialApi::class)
@Composable private fun PulseApp(state: PulseState,dark: Boolean,
                                 window:(Boolean)->Unit,retry:()->Unit, search:(String)->Unit, filter:(ServerStatus?)->Unit, register:(String)->Unit, dismiss:()->Unit, incidentState:IncidentState=IncidentState(), refreshIncidents:()->Unit={}, acknowledge:(String,String?)->Unit={_,_->}, authSettings:(()->Unit)?=null, savedCredential:Boolean=false, diagnosisState:DiagnosisState=DiagnosisState(), selectDiagnosis:(String)->Unit={}, runDiagnosis:()->Unit={}, diagnosisSettings:()->Unit={},profile:UxProfile=UxProfile(),
                                 saveProfile:((UxProfile)->UxProfile,(Boolean)->Unit)->Unit={_,_->},
                                 savedDiagnoses:Map<String,DiagnosisDto> = emptyMap(),previousDiagnosis:()->Unit={},
                                 language:(Language)->Unit={},repositoryLink:()->Unit={},profileError:Boolean=false,
                                 demandChartWindow:(Boolean?)->Unit={},signOut:()->Unit={},refreshPeriod:(Boolean)->Unit={}) {
    val nav=rememberNavController()
    var customize by remember { mutableStateOf(false) }
    var favoriteOnly by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<ReportSource?>(null) }
    report?.let { ReportDialog(it) {report=null} }
    if (customize) {
        PrecisionTheme(dark) {
            DashboardEditor(profile,state,incidentState,{customize=false}) { widgets,preset,done ->
                saveProfile({it.copy(widgets=widgets,preset=preset)},done)
            }
        }
        return
    }
    val entry by nav.currentBackStackEntryAsState()
    val route=entry?.destination?.route ?: Screen.initial.name
    fun open(screen: Screen, favorites:Boolean=false) {
        favoriteOnly=favorites
        nav.navigate(screen.name) { popUpTo(Screen.initial.name); launchSingleTop=true }
    }
    var visibleChartPeriod by remember { mutableStateOf<Boolean?>(null) }
    val incidentRoute=route==Screen.Incidents.name || route.startsWith("incident/")
    LaunchedEffect(route) { if(route==Screen.Incidents.name) refreshIncidents() }
    val refreshing=if(incidentRoute) incidentState.loading else state.link==Link.Loading
    val dashboardRoute = route == Screen.Dashboard.name
    val background by animateColorAsState(
        if (dashboardRoute) {
            if (dark) PrecisionDarkBackground else PrecisionLightBackground
        } else MaterialTheme.colorScheme.background,
        label = "appearance",
    )
    Surface(color=background,contentColor=Ink) {
        Column(Modifier.fillMaxSize().widthIn(max=680.dp).padding(horizontal=14.dp),
            horizontalAlignment=Alignment.CenterHorizontally) {
            if (!route.startsWith("chart/")) PrecisionTheme(dark) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PulseMark()
                    Text("Pulse", Modifier.weight(1f).padding(start = 7.dp), style = MaterialTheme.typography.titleLarge, color = Ink)
                    if (dashboardRoute) DashboardActions({ retry(); refreshIncidents() }, { customize = true })
                    IconButton(onClick = { nav.navigate("settings") { launchSingleTop = true } }) {
                        Icon(Icons.Outlined.Settings, stringResource(R.string.ux_settings), Modifier.size(21.dp), tint = Ink)
                    }
                }
                HorizontalDivider(color = Edge)
            }
            if(profileError) Text(stringResource(R.string.ux_error_save),color=Red)
            val pull = rememberPullRefreshState(
                refreshing=refreshing,
                onRefresh={
                    if(route.startsWith("chart/")) visibleChartPeriod?.let(refreshPeriod)
                    else if(!incidentRoute) retry()
                    if(incidentRoute || route==Screen.Dashboard.name) refreshIncidents()
                }
            )
            Box(Modifier.weight(1f).pullRefresh(pull)) {
            NavHost(nav,Screen.initial.name) {
                Screen.entries.forEach { screen -> composable(screen.name) {
                    Page {
                        when(screen) {
                            Screen.Dashboard -> PrecisionTheme(dark) {
                                CompositionLocalProvider(LocalContentColor provides Ink) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        DashboardCritical(incidentState) { open(Screen.Incidents) }
                                        if (profile.widgets.none { it.type == WidgetType.Overview || it.type == WidgetType.Servers })
                                            SyncStatus(state, compact = true)
                                        if (state.nodes.isEmpty()) {
                                            if (state.link == Link.Loading) LoadingPanel()
                                            else if (state.link == Link.Online) Text(stringResource(R.string.empty), color = Muted)
                                        }
                                        PersonalizedDashboard(profile,state,incidentState,savedDiagnoses.maxByOrNull { java.time.Instant.parse(it.value.generated) },
                                            { open(Screen.Servers) },{ open(Screen.Incidents) },{ id -> id?.let(selectDiagnosis);open(Screen.AI) },
                                            { name,metric,hour -> nav.navigate("chart/$name/${metric.name}/$hour") },window)
                                    }
                                }
                            }
                            Screen.Servers -> {
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Text(stringResource(R.string.servers),Modifier.weight(1f),style=Title.copy(fontSize=21.sp))
                                    TextButton(onClick=retry) { Text(stringResource(R.string.refresh),color=Accent) }
                                }
                                SyncStatus(state)
                                ServerControls(state,search,register,dismiss)
                                ServerList(state,profile,incidentState,saveProfile,filter,favoriteOnly) { nav.navigate("detail/"+it) }
                            }
                            Screen.Incidents -> IncidentFeed(incidentState,refreshIncidents) { nav.navigate("incident/$it") }
                            Screen.AI -> DiagnosisScreen(diagnosisState,incidentState.rows,selectDiagnosis,runDiagnosis,
                                previousDiagnosis,savedDiagnoses) {report=it}
                        }
                    }
                } }
                composable("incident/{id}") { entry ->
                    val row=incidentState.rows.firstOrNull { it.id==entry.arguments?.getString("id") }
                    Page {
                        TextButton(onClick={nav.popBackStack()}) { Text(stringResource(R.string.back)) }
                        if(row!=null) {
                            LaunchedEffect(row.id) { selectDiagnosis(row.id) }
                            IncidentDetails(row,incidentState,
                                {nav.navigate("detail/"+row.server)},savedCredential, {selectDiagnosis(row.id);open(Screen.AI)},
                                {nav.navigate("chart/${row.server}/CPU/${state.hour}")}) {acknowledge(row.id,it)}
                            val saved=savedDiagnoses[row.id]
                            IncidentTimeline(row,saved) { if(saved!=null) report=ReportSource(row,saved,row.id) }
                        } else IncidentStatus(incidentState)
                    }
                }
                composable("settings") {
                    val recent=savedDiagnoses.maxByOrNull { java.time.Instant.parse(it.value.generated) }
                    Page {
                        TextButton({nav.popBackStack()}) {Text(stringResource(R.string.back))}
                        SettingsScreen(profile,state,saveProfile,{customize=true},{open(Screen.Servers,true)},
                            authSettings,diagnosisSettings,language,repositoryLink,recent?.let { saved ->
                                {report=ReportSource(incidentState.rows.firstOrNull { it.id==saved.key },saved.value,saved.key)}
                            },signOut)
                    }
                }
                composable("chart/{id}/{metric}/{hour}") { args ->
                    val active=Metric.valueOf(requireNotNull(args.arguments?.getString("metric")))
                    var chartHour by androidx.compose.runtime.saveable.rememberSaveable {
                        mutableStateOf(args.arguments?.getString("hour").toBoolean())
                    }
                    SideEffect { visibleChartPeriod=chartHour;demandChartWindow(chartHour) }
                    DisposableEffect(Unit) { onDispose { visibleChartPeriod=null;demandChartWindow(null) } }
                    val snapshot=state.snapshotFor(chartHour)
                    val stale=state.staleFor(chartHour)
                    val node=snapshot.nodes.firstOrNull { it.name==args.arguments?.getString("id") }
                    Page {
                        Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth()) {
                            TextButton({nav.popBackStack()}) { Text(stringResource(R.string.back)) }
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(active.title),style=Title)
                                Text(node?.name ?: args.arguments?.getString("id").orEmpty(),color=Muted)
                            }
                            if(androidx.compose.ui.platform.LocalConfiguration.current.orientation==Configuration.ORIENTATION_LANDSCAPE)
                                Column(Modifier.weight(1f)) { SnapshotFreshness(snapshot.updated,stale,chartHour) }
                        }
                        if(androidx.compose.ui.platform.LocalConfiguration.current.orientation!=Configuration.ORIENTATION_LANDSCAPE)
                            SnapshotFreshness(snapshot.updated,stale,chartHour)
                        val analysis=remember(node?.history,active,chartHour) { MetricAnalysis(active,node?.history.orEmpty(),chartHour) }
                        MetricPlot(analysis,chartHour,{chartHour=it},true,expanded=true)
                        MetricSummary(analysis,stale || (active!=Metric.AVAILABILITY && node?.status!=ServerStatus.UP))
                    }
                }
                composable("detail/{id}") { back ->
                    var metric by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(Metric.CPU) }
                    val node=state.nodes.firstOrNull { it.name==back.arguments?.getString("id") }
                    Page {
                        TextButton(onClick={nav.popBackStack()}) { Text("‹ "+stringResource(R.string.servers)) }
                        val metadata=node?.let { profile.servers[it.name] }
                        Text(metadata?.alias?.takeIf { it.isNotBlank() } ?: node?.name ?: stringResource(R.string.unknown),style=DashboardHeading)
                        profile.groups.firstOrNull { it.id==metadata?.group }?.let { Text(it.title,color=Muted) }
                        SyncStatus(state)
                        TextButton(onClick=retry) { Text(stringResource(R.string.refresh)) }
                        if(node!=null) {
                            if (incidentState.synced) {
                                val active=incidentState.rows.count { it.server==node.name && it.status=="active" }
                                TextButton({open(Screen.Incidents)}) {
                                    Text(stringResource(R.string.ux_server_incident_count,active))
                                }
                            }
                            MetricDetails(node,state.hour,window,metric,{nav.navigate("chart/${node.name}/${metric.name}/${state.hour}")}) { metric=it }
                        }
                    }
                }
            }
            PullRefreshIndicator(refreshing,pull,Modifier.align(Alignment.TopCenter))
            }
            if (!route.startsWith("chart/")) PrecisionTheme(dark) {
                HorizontalDivider(color = Edge)
                Row(Modifier.fillMaxWidth().selectableGroup()) {
                    Screen.entries.forEachIndexed { i, screen ->
                        val selected = route == screen.name || (incidentRoute && screen == Screen.Incidents) ||
                            (route.startsWith("detail/") && screen == Screen.Servers)
                        val tint by animateColorAsState(if (selected) Accent else Muted, label = "tab")
                        Column(
                            Modifier.weight(1f).selectable(selected, role = Role.Tab, onClick = { open(screen) })
                                .heightIn(min = 50.dp).padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(Modifier.width(22.dp).height(2.dp).background(if (selected) tint else Color.Transparent))
                            Spacer(Modifier.height(4.dp))
                            Icon(icons[i], null, Modifier.size(19.dp), tint = tint)
                            Text(stringResource(screen.label), style = MaterialTheme.typography.labelSmall, color = tint)
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun CredentialDialog(hasToken:Boolean,dismiss:()->Unit,title:Int=R.string.api_signin,showSignOut:Boolean=true,save:(String?,(Boolean)->Unit)->Unit) {
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun apply(value:String?) {
        busy=true
        save(value) { success -> busy=false;failed=!success;if(success) dismiss() }
    }
    AlertDialog(onDismissRequest={if(!busy) dismiss()},title={Text(stringResource(title))},
        text={Column {
            OutlinedTextField(input,{input=it;failed=false},label={Text(stringResource(R.string.api_token))},
                enabled=!busy,singleLine=true,visualTransformation=PasswordVisualTransformation())
            if(failed) Text(stringResource(R.string.api_save_error),color=MaterialTheme.colorScheme.error)
        }},
        confirmButton={TextButton({apply(input.trim())},enabled=!busy && input.trim().length in 32..512) {
            Text(stringResource(R.string.api_save))
        }},
        dismissButton={
            if(hasToken && showSignOut) TextButton({apply(null)},enabled=!busy) { Text(stringResource(R.string.api_signout)) }
            else TextButton(dismiss,enabled=!busy) { Text(stringResource(R.string.cancel)) }
        })
}
@Composable internal fun SyncStatus(state:PulseState, compact:Boolean=false) {
    Column {
        val status=stringResource(state.link.label)
        val stale=if(state.stale && state.snapshot.updated!=null) " · "+stringResource(R.string.stale) else ""
        if (compact) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                val statusColor = when {
                    state.link == Link.Online && !state.stale -> Green
                    state.stale -> Warning
                    else -> Muted
                }
                Box(Modifier.size(7.dp).background(statusColor, CircleShape))
                Text(status + stale, style = MaterialTheme.typography.labelMedium, color = statusColor)
            }
        } else Text(status+stale,color=if(state.link==Link.Online) Accent else Muted)
        state.snapshot.updated?.let {
            Text(stringResource(R.string.updated, DateFormat.getDateTimeInstance().format(Date(it))),style=MaterialTheme.typography.bodySmall,color=Muted)
        }
        if(state.issue.isNotEmpty()) Text(state.issue,style=MaterialTheme.typography.labelSmall,color=Muted)
    }
}

@Composable private fun NodeMetrics(node:Node,hour:Boolean,window:(Boolean)->Unit) {
    Gauges(node)
    Text(stringResource(R.string.network_uptime,node.network?.let { "%.1f".format(it) } ?: "—",
        node.uptime?.toLong()?.toString() ?: "—"),style=MaterialTheme.typography.bodySmall,color=Muted)
    MetricPlot(remember(node.history,hour) { MetricAnalysis(Metric.CPU,node.history,hour) },hour,window,false)
}
@Composable private fun Page(content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical=8.dp),
        verticalArrangement=Arrangement.spacedBy(Gap),content=content)
}

@Composable private fun Feature(ai:Boolean,open:(()->Unit)?) {
    val tint=if(ai) Lilac else Red
    Panel(if(open==null) Modifier else Modifier.clickable { open() },tint) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Icon(if(ai) Icons.Outlined.AutoAwesome else Icons.Outlined.ReportProblem,null,Modifier.size(25.dp),tint=if(ai) Accent else Red)
            Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
                Text(stringResource(if(ai) R.string.ai_title else R.string.latest),style=Title)
                Text(stringResource(if(open==null) { if(ai) R.string.ai_info else R.string.incident_info }
                    else { if(ai) R.string.diagnosis_pick else R.string.incident_off }),style=MaterialTheme.typography.bodySmall,color=Muted)
            }
            if(open!=null) Text("›",color=Muted)
        }
    }
}

@Composable private fun Sample(dark:Boolean) {
    PulseTheme(dark) { PulseApp(PulseState(snapshot=Snapshot(listOf(Node("preview",ServerStatus.UNKNOWN)))),dark,{},{},{},{},{},{}) }
}
@Preview(showBackground=true) @Composable private fun LightPreview() = Sample(false)
@Preview(showBackground=true) @Composable private fun DarkPreview() = Sample(true)
