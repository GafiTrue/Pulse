package dev.pulse.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable private fun SettingsSection(title:Int, icon:ImageVector, content:@Composable ColumnScope.()->Unit) {
    Section {
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            Icon(icon,null,Modifier.size(20.dp),tint=Accent)
            Text(stringResource(title),style=Title)
        }
        content()
    }
}

internal fun refreshDelay(seconds:Int,failures:Int):Long =
    (seconds.toLong()*1000L*(1L shl failures.coerceIn(0,3))).coerceAtMost(120_000L)

@Composable internal fun SettingsScreen(profile:UxProfile,state:PulseState,
    save:((UxProfile)->UxProfile,(Boolean)->Unit)->Unit,customize:()->Unit,favorites:()->Unit,
    api:(()->Unit)?,diagnostics:()->Unit,language:(Language)->Unit,openRepository:()->Unit,
    recentReport:(()->Unit)?,signOut:()->Unit) {
    var groups by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }
    fun update(change:(UxProfile)->UxProfile) {save(change) {failed=!it}}
    Text(stringResource(R.string.ux_settings),style=DashboardHeading)
    if(failed) Text(stringResource(R.string.ux_error_save),color=Red)
    SettingsSection(R.string.ux_appearance,Icons.Outlined.Contrast) {
        val titles=mapOf(Appearance.System to stringResource(R.string.ux_system),Appearance.Light to stringResource(R.string.light),
            Appearance.Dark to stringResource(R.string.dark))
        Choice(stringResource(R.string.ux_appearance),profile.appearance,Appearance.entries,titles::getValue) {
            update { profile -> profile.copy(appearance=it) }
        }
    }
    SettingsSection(R.string.dashboard,Icons.Outlined.Dashboard) {
        TextButton(customize) {Text(stringResource(R.string.ux_customize))}
        val labels=Preset.entries.associateWith {stringResource(it.title)}
        Choice(stringResource(R.string.ux_presets),profile.preset,Preset.entries,labels::getValue) {preset->
            update { it.copy(preset=preset,widgets=if(preset==Preset.Custom) it.widgets else preset.widgets()) }
        }
        TextButton({reset=true}) {Text(stringResource(R.string.ux_reset))}
    }
    SettingsSection(R.string.ux_updates,Icons.Outlined.Refresh) {
        val off=stringResource(R.string.ux_off)
        val units=stringResource(R.string.ux_seconds_unit)
        Choice(stringResource(R.string.ux_refresh_interval),profile.refreshSeconds,listOf(0,15,30,60,120),
            { if(it==0) off else "$it $units" }) { value -> update { it.copy(refreshSeconds=value) } }
        val short=stringResource(R.string.window15);val hour=stringResource(R.string.window60)
        Choice(stringResource(R.string.ux_default_period),profile.hour,listOf(false,true),{if(it) hour else short}) { longer->
            update { it.copy(hour=longer) }
        }
        Text(state.snapshot.updated?.let { stringResource(R.string.updated,DateFormat.getDateTimeInstance().format(Date(it))) }
            ?: stringResource(R.string.ux_no_samples),color=Muted)
    }
    SettingsSection(R.string.servers,Icons.Outlined.Storage) {
        TextButton(favorites) {Text(stringResource(R.string.ux_favorites))}
        TextButton({groups=true}) {Text(stringResource(R.string.ux_groups))}
        val compact=stringResource(R.string.ux_compact);val detailed=stringResource(R.string.ux_detailed)
        Choice(stringResource(R.string.ux_display_mode),profile.detailedServers,listOf(false,true),{if(it) detailed else compact}) { value ->
            update { it.copy(detailedServers=value) }
        }
    }
    SettingsSection(R.string.ux_security,Icons.Outlined.Shield) {
        if(api!=null) TextButton(api) {Text(stringResource(R.string.api_signin))}
        TextButton(diagnostics) {Text(stringResource(R.string.diagnosis_access))}
        TextButton(signOut) {Text(stringResource(R.string.ux_signout),color=Red)}
    }
    SettingsSection(R.string.ux_language,Icons.Outlined.Language) {
        val names=mapOf(Language.System to stringResource(R.string.ux_system),Language.English to "English",Language.Russian to "Русский")
        Choice(stringResource(R.string.ux_language),profile.language,Language.entries,names::getValue) { selected ->
            save({it.copy(language=selected)}) {ok -> failed=!ok;if(ok) language(selected)}
        }
    }
    SettingsSection(R.string.ux_reports,Icons.Outlined.Description) {
        TextButton({recentReport?.invoke()},enabled=recentReport!=null) {Text(stringResource(R.string.ux_export))}
    }
    SettingsSection(R.string.identity_about,Icons.Outlined.Info) {
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(R.drawable.pulse_foreground),null,Modifier.size(46.dp),tint=androidx.compose.ui.graphics.Color.Unspecified)
            Column {
                Text("Pulse",style=Title)
                Text(stringResource(R.string.ux_build, BuildConfig.VERSION_NAME,BuildConfig.BUILD_TYPE),color=Muted)
            }
        }
        Text(stringResource(R.string.ux_about_architecture),color=Muted)
        Text(stringResource(R.string.ux_about_ai),color=Muted)
        TextButton(openRepository) {Text("GitHub")}
    }
    if(groups) GroupsDialog(profile,{groups=false},::update)
    if(reset) AlertDialog(onDismissRequest={reset=false},title={Text(stringResource(R.string.ux_reset))},
        confirmButton={TextButton({update { it.copy(preset=Preset.Default,widgets=Preset.Default.widgets()) };reset=false}) {
            Text(stringResource(R.string.ux_reset))
        }},dismissButton={TextButton({reset=false}) {Text(stringResource(R.string.cancel))}})
}
