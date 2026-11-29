package dev.pulse.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.*

internal enum class Screen(val message: String) {
    Dashboard("Monitoring data is unavailable."),
    Servers("No servers connected."),
    Incidents("Incident data is unavailable.");

    companion object { val initial = Dashboard }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { PulseApp() } }
    }
}

@Composable
private fun PulseApp() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    Scaffold(bottomBar = {
        NavigationBar {
            Screen.entries.forEach { screen ->
                NavigationBarItem(
                    selected = (entry?.destination?.route ?: Screen.initial.name) == screen.name,
                    onClick = {
                        nav.navigate(screen.name) {
                            popUpTo(Screen.initial.name)
                            launchSingleTop = true
                        }
                    },
                    icon = { Text(screen.name) }
                )
            }
        }
    }) { padding ->
        NavHost(nav, Screen.initial.name, Modifier.padding(padding)) {
            Screen.entries.forEach { screen ->
                composable(screen.name) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(screen.name, style = MaterialTheme.typography.headlineLarge)
                        Text(screen.message)
                    }
                }
            }
        }
    }
}
