package dev.pulse.app

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import android.os.Bundle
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
    private val model: PulseViewModel by viewModels {
        val prefs = getSharedPreferences("appearance", MODE_PRIVATE)
        viewModelFactory { initializer {
            PulseViewModel(DemoRepository(), if (prefs.contains("dark")) prefs.getBoolean("dark", false) else null) {
                prefs.edit().putBoolean("dark", it).apply()
            }
        } }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val dark = state.dark ?: isSystemInDarkTheme()
            PulseTheme(dark) {
                val bg = MaterialTheme.colorScheme.background.toArgb()
                SideEffect {
                    window.statusBarColor=bg; window.navigationBarColor=bg
                    WindowInsetsControllerCompat(window,window.decorView).apply {
                        isAppearanceLightStatusBars=!dark; isAppearanceLightNavigationBars=!dark
                    }
                }
                PulseApp(state,dark,model::theme,model::window,model::scenario,model::search,model::filter,model::register)
            }
        }
    }
}

private val icons = listOf(Icons.Outlined.Dashboard, Icons.Outlined.Storage, Icons.Outlined.MonitorHeart, Icons.Outlined.AutoAwesome)

@Composable private fun PulseApp(state: PulseState,dark: Boolean,theme:(Boolean)->Unit,
                                 window:(Boolean)->Unit,scenario:(DemoState)->Unit, search:(String)->Unit, filter:(ServerStatus?)->Unit, register:(String)->Boolean) {
    val nav=rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route=entry?.destination?.route ?: Screen.initial.name
    fun open(screen: Screen) {
        nav.navigate(screen.name) { popUpTo(Screen.initial.name); launchSingleTop=true }
    }
    val background by animateColorAsState(MaterialTheme.colorScheme.background,label="appearance")
    Surface(color=background,contentColor=Ink) {
        Column(Modifier.fillMaxSize().widthIn(max=680.dp).padding(horizontal=14.dp),
            horizontalAlignment=Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
                Wave()
                Column(Modifier.weight(1f).padding(horizontal=7.dp)) {
                    Text("Pulse",style=MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.tagline),style=MaterialTheme.typography.labelSmall,color=Muted)
                }
                Row(Modifier.background(MaterialTheme.colorScheme.surface,CircleShape)) {
                    listOf(false,true).forEach { choice -> IconToggleButton(checked=dark==choice,onCheckedChange={theme(choice)},modifier=Modifier.size(48.dp)) {
                        Icon(if(choice) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,stringResource(if(choice) R.string.dark else R.string.light),
                            Modifier.background(if(choice==dark) Violet.copy(alpha=.22f) else Color.Transparent,CircleShape).padding(5.dp),tint=if(choice==dark) Accent else Muted)
                    } }
                }
            }
            HorizontalDivider(color=Edge)
            NavHost(nav,Screen.initial.name,Modifier.weight(1f)) {
                Screen.entries.forEach { screen -> composable(screen.name) {
                    Page {
                        when(screen) {
                            Screen.Dashboard,Screen.Servers -> {
                                val dash=screen==Screen.Dashboard
                                var menu by remember { mutableStateOf(false) }
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Text(stringResource(if(dash) R.string.overview else R.string.servers),Modifier.weight(1f),style=Title.copy(fontSize=21.sp))
                                    Box {
                                        TextButton(onClick={menu=true}) { Text("● "+stringResource(R.string.demo),color=Accent) }
                                        DropdownMenu(menu,{menu=false}) { DemoState.entries.forEach { option ->
                                            DropdownMenuItem(text={Text(stringResource(option.label))},onClick={scenario(option);menu=false})
                                        } }
                                    }
                                }
                                Text(stringResource(R.string.fresh),style=MaterialTheme.typography.bodySmall,color=Muted)
                                if(state.scenario!=DemoState.Ready) Panel {
                                    if(state.scenario==DemoState.Loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                                    Text(stringResource(state.scenario.label),style=Title)
                                    TextButton(onClick={scenario(DemoState.Ready)}) { Text(stringResource(R.string.retry)) }
                                } else if(dash) {
                                    Panel(Modifier.clickable { open(Screen.Servers) }) {
                                        Row {
                                            val nodes=state.nodes
                                            listOf(Triple(R.string.servers,nodes.size,Accent),Triple(R.string.available,nodes.count { it.status == ServerStatus.UP },Green),
                                                Triple(R.string.down,nodes.count { it.status == ServerStatus.DOWN },Red), Triple(R.string.unknown,nodes.count { it.status == ServerStatus.UNKNOWN },Muted)).forEach { (label,count,color) ->
                                                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                                                    Row(verticalAlignment=Alignment.CenterVertically) {
                                                        Box(Modifier.size(8.dp).background(color,CircleShape))
                                                        Spacer(Modifier.width(6.dp));Text(count.toString(),style=Title)
                                                    }
                                                    Text(stringResource(label),style=MaterialTheme.typography.labelSmall,color=Muted)
                                                }
                                            }
                                        }
                                    }
                                    val node=state.nodes.first()
                                    Text(stringResource(R.string.data_scope,node.name),style=MaterialTheme.typography.labelSmall,color=Muted)
                                    Gauges(node);Chart(state.histories[node.name].orEmpty(),state.hour,window)
                                    Feature(false) { open(Screen.Incidents) }
                                    Feature(true) { open(Screen.AI) }
                                } else { ServerControls(state,search,filter,register)
                                    if(state.visibleNodes.isEmpty()) Text(stringResource(R.string.no_matches),color=Muted)
                                    state.visibleNodes.forEach { node ->
                                    Panel(Modifier.clickable { nav.navigate("detail/"+node.name) }) {
                                        Row { Text(node.name,Modifier.weight(1f),style=Title);Text("›",color=Accent) }
                                        Text(stringResource(node.status.label),color=Muted)
                                    }
                                    }
                                }
                            }
                            else -> Feature(screen==Screen.AI,null)
                        }
                    }
                } }
                composable("detail/{id}") { back ->
                    val node=state.nodes.firstOrNull { it.name==back.arguments?.getString("id") }
                    Page {
                        TextButton(onClick={nav.popBackStack()}) { Text("‹ "+stringResource(R.string.servers)) }
                        Text(node?.name ?: stringResource(R.string.unknown),style=Title)
                        Text(stringResource(R.string.demo)+" · "+stringResource(R.string.fresh),color=Muted)
                        if(node!=null) { Gauges(node);Chart(state.histories[node.name].orEmpty(),state.hour,window) }
                    }
                }
            }
            Panel(Modifier.padding(bottom=5.dp)) {
                Row(Modifier.selectableGroup()) { Screen.entries.forEachIndexed { i,screen ->
                    val selected=route==screen.name || (route.startsWith("detail/") && screen==Screen.Servers)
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
                    else { if(ai) R.string.ai_off else R.string.incident_off }),style=MaterialTheme.typography.bodySmall,color=Muted)
            }
            if(open!=null) Text("›",color=Muted)
        }
    }
}

@Composable private fun Sample(dark:Boolean) {
    PulseTheme(dark) { PulseApp(PulseState(scenario=DemoState.Ready,nodes=listOf(Node("preview",ServerStatus.UNKNOWN))),dark,{},{},{},{},{},{false}) }
}
@Preview(showBackground=true) @Composable private fun LightPreview() = Sample(false)
@Preview(showBackground=true) @Composable private fun DarkPreview() = Sample(true)
