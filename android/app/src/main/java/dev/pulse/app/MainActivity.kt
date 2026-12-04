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
    private val remote by lazy { api(BuildConfig.BACKEND_URL,credential=credentials::read) }
    private val model: PulseViewModel by viewModels {
        val prefs = getSharedPreferences("appearance", MODE_PRIVATE)
        viewModelFactory { initializer {
            val db = Room.databaseBuilder(applicationContext,PulseDatabase::class.java,
                "pulse-" + java.util.UUID.nameUUIDFromBytes(BuildConfig.BACKEND_URL.toByteArray()) + ".db").build()
            PulseViewModel(LiveRepository(remote,db.dao()),
                { getSystemService(ConnectivityManager::class.java).activeNetwork != null }, if (prefs.contains("dark")) prefs.getBoolean("dark", false) else null) {
                prefs.edit().putBoolean("dark", it).apply()
            }
        } }
    }
    private val incidents:IncidentViewModel by viewModels {
        viewModelFactory { initializer {
            val id=java.util.UUID.nameUUIDFromBytes(BuildConfig.BACKEND_URL.toByteArray())
            val database=Room.databaseBuilder(applicationContext,IncidentDatabase::class.java,"incidents-$id.db").addMigrations(incidentMigration).build()
            IncidentViewModel(LiveIncidents(remote,database.dao()))
        } }
    }

    private val diagnosis:DiagnosisViewModel by viewModels {
        viewModelFactory { initializer {
            val id=java.util.UUID.nameUUIDFromBytes(BuildConfig.BACKEND_URL.toByteArray())
            val database=Room.databaseBuilder(applicationContext,DiagnosisDatabase::class.java,"diagnosis-$id.db").build()
            val generationApi=api(BuildConfig.BACKEND_URL,DIAGNOSIS_TIMEOUT_MS,diagnosisCredentials::read)
            DiagnosisViewModel(DiagnosisRepository(remote,database.dao(),generationApi))
        } }
    }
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
        incidents.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val profile by ux.profile.collectAsStateWithLifecycle()
            val needsOther=profile.widgets.any { it.metric()!=null && it.period.hour(state.hour)!=state.hour }
            LaunchedEffect(needsOther) { model.secondaryWindow(needsOther) }
            val diagnosisState by diagnosis.state.collectAsStateWithLifecycle()
            val incidentState by incidents.state.collectAsStateWithLifecycle()
            var hasToken by remember { mutableStateOf(false) }
            var credentialsDialog by remember { mutableStateOf(false) }
            var diagnosisDialog by remember { mutableStateOf(false) }
            var hasDiagnosisToken by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                hasDiagnosisToken=withContext(Dispatchers.IO) { diagnosisCredentials.read()!=null }
                hasToken=withContext(Dispatchers.IO) { credentials.read()!=null }
            }
            val dark = when(profile.appearance) {
                Appearance.System -> isSystemInDarkTheme()
                Appearance.Light -> false
                Appearance.Dark -> true
            }
            PulseTheme(dark) {
                val bg = MaterialTheme.colorScheme.background.toArgb()
                SideEffect {
                    window.statusBarColor=bg; window.navigationBarColor=bg
                    WindowInsetsControllerCompat(window,window.decorView).apply {
                        isAppearanceLightStatusBars=!dark; isAppearanceLightNavigationBars=!dark
                    }
                }
                if(cloud && !hasToken) {
                    Surface(Modifier.fillMaxSize()) {
                        Box(contentAlignment=Alignment.Center) {
                            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                                Wave()
                                Text("Pulse",style=MaterialTheme.typography.titleLarge)
                                TextButton(onClick={credentialsDialog=true}) { Text(stringResource(R.string.api_signin)) }
                            }
                        }
                    }
                } else PulseApp(state,dark,{ darkTheme -> ux.save({it.copy(appearance=if(darkTheme) Appearance.Dark else Appearance.Light)}) },model::window,model::retry,model::search,model::filter,
                    model::register,model::dismissRegistration,incidentState,incidents::refresh,incidents::acknowledge,
                    {credentialsDialog=true},hasToken,diagnosisState,diagnosis::select,diagnosis::analyze,{diagnosisDialog=true},profile,ux::save)
                if(diagnosisDialog) CredentialDialog(hasDiagnosisToken,{diagnosisDialog=false},R.string.diagnosis_access) { value, completed ->
                    lifecycleScope.launch {
                        val saved=withContext(Dispatchers.IO) { runCatching { diagnosisCredentials.save(value) }.isSuccess }
                        if(saved) hasDiagnosisToken=value!=null
                        completed(saved)
                    }
                }
                if(credentialsDialog) CredentialDialog(hasToken,{credentialsDialog=false}) { value, completed ->
                    lifecycleScope.launch {
                        val saved=withContext(Dispatchers.IO) { runCatching { credentials.save(value) }.isSuccess }
                        if(saved) {
                            hasToken=value!=null
                            if(hasToken) { model.retry();incidents.retryAfterSignIn() }
                        }
                        completed(saved)
                    }
                }
            }
        }
    }
}

private val icons = listOf(Icons.Outlined.Dashboard, Icons.Outlined.Storage, Icons.Outlined.MonitorHeart, Icons.Outlined.AutoAwesome)

@OptIn(ExperimentalMaterialApi::class)
@Composable private fun PulseApp(state: PulseState,dark: Boolean,theme:(Boolean)->Unit,
                                 window:(Boolean)->Unit,retry:()->Unit, search:(String)->Unit, filter:(ServerStatus?)->Unit, register:(String)->Unit, dismiss:()->Unit, incidentState:IncidentState=IncidentState(), refreshIncidents:()->Unit={}, acknowledge:(String,String?)->Unit={_,_->}, authSettings:(()->Unit)?=null, savedCredential:Boolean=false, diagnosisState:DiagnosisState=DiagnosisState(), selectDiagnosis:(String)->Unit={}, runDiagnosis:()->Unit={}, diagnosisSettings:()->Unit={},profile:UxProfile=UxProfile(),
                                 saveProfile:((UxProfile)->UxProfile,(Boolean)->Unit)->Unit={_,_->}) {
    val nav=rememberNavController()
    var customize by remember { mutableStateOf(false) }
    if(customize) DashboardEditor(profile,state.nodes,{customize=false}) { widgets,preset,done ->
        saveProfile({it.copy(widgets=widgets,preset=preset)},done)
    }
    val entry by nav.currentBackStackEntryAsState()
    val route=entry?.destination?.route ?: Screen.initial.name
    fun open(screen: Screen) {
        nav.navigate(screen.name) { popUpTo(Screen.initial.name); launchSingleTop=true }
    }
    val incidentRoute=route==Screen.Incidents.name || route.startsWith("incident/")
    LaunchedEffect(route) { if(route==Screen.Incidents.name) refreshIncidents() }
    val refreshing=if(incidentRoute) incidentState.loading else state.link==Link.Loading
    val background by animateColorAsState(MaterialTheme.colorScheme.background,label="appearance")
    Surface(color=background,contentColor=Ink) {
        Column(Modifier.fillMaxSize().widthIn(max=680.dp).padding(horizontal=14.dp),
            horizontalAlignment=Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
                Wave()
                Column(Modifier.weight(1f).padding(horizontal=7.dp)) {
                    Text("Pulse",style=MaterialTheme.typography.titleLarge)
                }
                if(authSettings!=null) IconButton(onClick=authSettings) {
                    Icon(Icons.Outlined.Key,stringResource(R.string.api_signin),tint=Accent)
                }
                Row(Modifier.background(MaterialTheme.colorScheme.surface,CircleShape)) {
                    listOf(false,true).forEach { choice -> IconToggleButton(checked=dark==choice,onCheckedChange={theme(choice)},modifier=Modifier.size(48.dp)) {
                        Icon(if(choice) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,stringResource(if(choice) R.string.dark else R.string.light),
                            Modifier.background(if(choice==dark) Violet.copy(alpha=.22f) else Color.Transparent,CircleShape).padding(5.dp),tint=if(choice==dark) Accent else Muted)
                    } }
                }
            }
            HorizontalDivider(color=Edge)
            val pull = rememberPullRefreshState(
                refreshing=refreshing,
                onRefresh={
                    if(!incidentRoute) retry()
                    if(incidentRoute || route==Screen.Dashboard.name) refreshIncidents()
                }
            )
            Box(Modifier.weight(1f).pullRefresh(pull)) {
            NavHost(nav,Screen.initial.name) {
                Screen.entries.forEach { screen -> composable(screen.name) {
                    Page {
                        when(screen) {
                            Screen.Dashboard,Screen.Servers -> {
                                val dash=screen==Screen.Dashboard

                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Text(stringResource(if(dash) R.string.overview else R.string.servers),Modifier.weight(1f),style=Title.copy(fontSize=21.sp))
                                    TextButton(onClick={retry();if(dash) refreshIncidents()}) { Text(stringResource(R.string.refresh),color=Accent) }
                                }
                                SyncStatus(state)
                                if(dash) {
                                    TextButton({customize=true}) { Text(stringResource(R.string.ux_customize)) }
                                    if(state.nodes.isEmpty()) Panel {
                                        if(state.link==Link.Loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                                        Text(stringResource(if(state.link==Link.Online) R.string.empty else state.link.label),color=Muted)
                                    }
                                    PersonalizedDashboard(profile,state,incidentState,diagnosisState.result,
                                        { open(Screen.Servers) },{ open(Screen.Incidents) },{ open(Screen.AI) },
                                        { name,_,_ -> nav.navigate("detail/"+name) },window)
                                } else { ServerControls(state,search,filter,register,dismiss)
                                    if(state.visibleNodes.isEmpty()) Text(stringResource(R.string.no_matches),color=Muted)
                                    state.visibleNodes.forEach { node ->
                                    Panel(Modifier.clickable { nav.navigate("detail/"+node.name) }) {
                                        Row { Text(node.name,Modifier.weight(1f),style=Title);Text("›",color=Accent) }
                                        Text(stringResource(node.status.label),color=Muted)
                                    }
                                    }
                                }
                            }
                            Screen.Incidents -> IncidentFeed(incidentState,refreshIncidents) { nav.navigate("incident/$it") }
                            Screen.AI -> DiagnosisScreen(diagnosisState,incidentState.rows,selectDiagnosis,runDiagnosis,diagnosisSettings)
                        }
                    }
                } }
                composable("incident/{id}") { entry ->
                    val row=incidentState.rows.firstOrNull { it.id==entry.arguments?.getString("id") }
                    Page {
                        TextButton(onClick={nav.popBackStack()}) { Text(stringResource(R.string.back)) }
                        if(row!=null) IncidentDetails(row,incidentState,
                            {nav.navigate("detail/"+row.server)},savedCredential, {selectDiagnosis(row.id);open(Screen.AI)}) {acknowledge(row.id,it)}
                        else IncidentStatus(incidentState)
                    }
                }
                composable("detail/{id}") { back ->
                    var metric by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(Metric.CPU) }
                    val node=state.nodes.firstOrNull { it.name==back.arguments?.getString("id") }
                    Page {
                        TextButton(onClick={nav.popBackStack()}) { Text("‹ "+stringResource(R.string.servers)) }
                        Text(node?.name ?: stringResource(R.string.unknown),style=Title)
                        SyncStatus(state)
                        TextButton(onClick=retry) { Text(stringResource(R.string.refresh)) }
                        if(node!=null) { MetricDetails(node,state.hour,window,metric) { metric=it } }
                    }
                }
            }
            PullRefreshIndicator(refreshing,pull,Modifier.align(Alignment.TopCenter))
            }
            Panel(Modifier.padding(bottom=5.dp)) {
                Row(Modifier.selectableGroup()) { Screen.entries.forEachIndexed { i,screen ->
                    val selected=route==screen.name || (incidentRoute && screen==Screen.Incidents) || (route.startsWith("detail/") && screen==Screen.Servers)
                    val tint by animateColorAsState(if(selected) Accent else Muted,label="tab")
                    Column(Modifier.weight(1f).selectable(selected=selected,role=Role.Tab,onClick={open(screen)}).heightIn(min=48.dp),
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                        Icon(icons[i],null,Modifier.size(21.dp),tint=tint)
                        Text(stringResource(screen.label),style=MaterialTheme.typography.labelSmall,color=tint)
                    }
                } }
            }
        }
    }
}

@Composable private fun CredentialDialog(hasToken:Boolean,dismiss:()->Unit,title:Int=R.string.api_signin,save:(String?,(Boolean)->Unit)->Unit) {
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
            if(hasToken) TextButton({apply(null)},enabled=!busy) { Text(stringResource(R.string.api_signout)) }
            else TextButton(dismiss,enabled=!busy) { Text(stringResource(R.string.cancel)) }
        })
}
@Composable private fun SyncStatus(state:PulseState) {
    Column {
        val status=stringResource(state.link.label)
        val stale=if(state.stale && state.snapshot.updated!=null) " · "+stringResource(R.string.stale) else ""
        Text(status+stale,color=if(state.link==Link.Online) Accent else Muted)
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
    PulseTheme(dark) { PulseApp(PulseState(snapshot=Snapshot(listOf(Node("preview",ServerStatus.UNKNOWN)))),dark,{},{},{},{},{},{},{}) }
}
@Preview(showBackground=true) @Composable private fun LightPreview() = Sample(false)
@Preview(showBackground=true) @Composable private fun DarkPreview() = Sample(true)
