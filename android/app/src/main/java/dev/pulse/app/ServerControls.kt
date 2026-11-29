package dev.pulse.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource

@Composable internal fun ServerControls(state: PulseState, search:(String)->Unit,
                                         filter:(ServerStatus?)->Unit, register:(String)->Boolean) {
    var dialog by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    OutlinedTextField(state.query, search, modifier=Modifier.fillMaxWidth(), singleLine=true,
        label={ Text(stringResource(R.string.search)) })
    Row(horizontalArrangement=Arrangement.SpaceBetween, modifier=Modifier.fillMaxWidth()) {
        Box {
            TextButton({menu=true}) { Text(stringResource(state.filter?.label ?: R.string.all_status)+" ▾") }
            DropdownMenu(menu,{menu=false}) {
                (listOf(null)+ServerStatus.entries).forEach { status ->
                    DropdownMenuItem(text={Text(stringResource(status?.label ?: R.string.all_status))},
                        onClick={filter(status);menu=false})
                }
            }
        }
        TextButton({dialog=true}) { Text(stringResource(R.string.add_demo)) }
    }
    if(dialog) {
        var input by rememberSaveable { mutableStateOf("") }
        var invalid by rememberSaveable { mutableStateOf(false) }
        AlertDialog(onDismissRequest={dialog=false},title={Text(stringResource(R.string.add_demo))},
            text={Column {
                Text(stringResource(R.string.allowed_targets))
                OutlinedTextField(input,{input=it;invalid=false},singleLine=true,label={Text("target_id")},
                    isError=invalid,supportingText={if(invalid) Text(stringResource(R.string.invalid_target))})
            }}, confirmButton={TextButton({if(register(input)) dialog=false else invalid=true}) {Text(stringResource(R.string.add))}},
            dismissButton={TextButton({dialog=false}) { Text(stringResource(R.string.cancel)) }})
    }
}
