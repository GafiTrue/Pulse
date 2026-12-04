package dev.pulse.app

import android.content.Context

internal enum class CredentialSlot { Api, Diagnosis, SignOut }
internal data class CredentialStatus(val api:Boolean,val diagnosis:Boolean,val locked:Boolean)

internal class CredentialSession(
    context:Context, private val namespace:String, private val api:ApiCredentials,
    private val diagnosis:ApiCredentials,private val purge:()->Unit
) {
    private val state=context.getSharedPreferences("pulse-sessions",Context.MODE_PRIVATE)
    private val pending="$namespace.pending"
    private val locked="$namespace.locked"

    @Synchronized fun restore():CredentialStatus {
        if(state.getBoolean(pending,false)) change(CredentialSlot.SignOut,null)
        return status()
    }

    @Synchronized fun change(slot:CredentialSlot,value:String?):CredentialStatus {
        if(slot==CredentialSlot.Api) requireNotNull(value)
        if(state.getBoolean(pending,false) && slot!=CredentialSlot.SignOut) change(CredentialSlot.SignOut,null)
        // An interrupted transition must fail closed before any cached data is read.
        check(state.edit().putBoolean(pending,true).commit())
        purge()
        when(slot) {
            CredentialSlot.Api -> {
                if(api.read()!=value) diagnosis.save(null)
                api.save(value)
            }
            CredentialSlot.Diagnosis -> diagnosis.save(value)
            CredentialSlot.SignOut -> {
                val first=runCatching { api.save(null) }
                val second=runCatching { diagnosis.save(null) }
                first.getOrThrow()
                second.getOrThrow()
            }
        }
        check(state.edit().remove(pending).putBoolean(locked,
            slot==CredentialSlot.SignOut || slot==CredentialSlot.Diagnosis && state.getBoolean(locked,false)).commit())
        return status()
    }

    private fun status()=CredentialStatus(api.read()!=null,diagnosis.read()!=null,state.getBoolean(locked,false))
}
