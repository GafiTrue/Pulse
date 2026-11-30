package dev.pulse.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource

@Composable internal fun ServerControls(state: PulseState, search:(String)->Unit,
                                         filter:(ServerStatus?)->Unit, register:(String)->Unit, dismiss:()->Unit) {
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
        val result=state.registration
        fun close() { dismiss();dialog=false }
        AlertDialog(onDismissRequest={close()},title={Text(stringResource(R.string.add_demo))},
            text={Column {
                Text(stringResource(R.string.allowed_targets))
                OutlinedTextField(input,{input=it},enabled=result !is Registration.Pending && result !is Registration.Success,singleLine=true,label={Text("target_id")},
                    isError=result is Registration.Error)
                when(result) {
                    is Registration.Pending -> LinearProgressIndicator()
                    is Registration.Error -> Text(stringResource(result.reason)+" "+result.detail,color=MaterialTheme.colorScheme.error)
                    is Registration.Success -> Text(stringResource(R.string.registered,result.target))
                    Registration.Idle -> Unit
                }
            }}, confirmButton={TextButton({if(result is Registration.Success) close() else register(input)},enabled=result !is Registration.Pending) {Text(stringResource(if(result is Registration.Success) android.R.string.ok else R.string.add))}},
            dismissButton={TextButton({close()}) { Text(stringResource(R.string.cancel)) }})
    }
}
