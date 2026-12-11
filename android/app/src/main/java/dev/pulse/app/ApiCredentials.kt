package dev.pulse.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class ApiCredentials(context:Context, origin:String, slot:String="api") {
    private val prefs=context.getSharedPreferences("api-credentials",Context.MODE_PRIVATE)
    private val id=java.util.UUID.nameUUIDFromBytes((if(slot=="api") origin else "$slot:$origin").toByteArray()).toString()
    private val alias="pulse-api-$id"

    private fun key(create:Boolean):SecretKey? {
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias,null) as? SecretKey)?.let { return it }
        if(!create) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
            generateKey()
        }
    }

    @Synchronized fun read():String? = runCatching {
        val encoded=prefs.getString(id,null) ?: return null
        val secret=key(false) ?: return null
        val parts=encoded.split(".",limit=2)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,secret,GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)))
        cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)).toString(Charsets.UTF_8)
    }.getOrNull()

    @Synchronized fun save(value:String?) {
        if(value==null) {
            check(prefs.edit().remove(id).commit())
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
            return
        }
        require(value.length in 32..512 && value.all { it.code in 33..126 })
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,requireNotNull(key(true)))
        val encrypted=Base64.encodeToString(cipher.iv,Base64.NO_WRAP)+"."+
            Base64.encodeToString(cipher.doFinal(value.toByteArray()),Base64.NO_WRAP)
        check(prefs.edit().putString(id,encrypted).commit())
    }
}
