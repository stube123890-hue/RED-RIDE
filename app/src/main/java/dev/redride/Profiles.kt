package dev.redride

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class Profiles(ctx:Context) {
    private val prefs=ctx.getSharedPreferences("ride",0)
    private val alias="ride.provider.v1"
    val selected get()=Provider.entries.firstOrNull { it.name==prefs.getString("active","") } ?: Provider.DEVICE
    fun url(p:Provider)=prefs.getString("url.$p",p.base) ?: p.base
    fun model(p:Provider)=prefs.getString("id.$p",p.example) ?: p.example
    fun saved(p:Provider)=prefs.contains("secret.$p")
    fun clear(p:Provider){ prefs.edit().remove("secret.$p").apply() }
    private fun secret():SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias,null) as? SecretKey)?.let { return it }
        val spec=KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply { init(spec) }.generateKey()
    }
    private fun cipher()=Cipher.getInstance("AES/GCM/NoPadding")
    private fun lock(value:String,scope:String):String=try {
        val c=cipher()
        c.init(Cipher.ENCRYPT_MODE,secret())
        c.updateAAD(scope.toByteArray())
        Base64.encodeToString(c.iv+c.doFinal(value.toByteArray()),Base64.NO_WRAP)
    } catch(_:Exception){ fail("Android Keystore couldn't save your key.") }
    private fun unlock(p:Provider,endpoint:String):String {
        val encoded=prefs.getString("secret.$p",null) ?: return ""
        if(Endpoints.url(p,url(p))!=endpoint) fail("The endpoint changed. Enter a key for this address.")
        return try {
            val bytes=Base64.decode(encoded,Base64.NO_WRAP)
            val c=cipher()
            c.init(Cipher.DECRYPT_MODE,secret(),GCMParameterSpec(128,bytes,0,12))
            c.updateAAD("$p|$endpoint".toByteArray())
            String(c.doFinal(bytes,12,bytes.size-12),Charsets.UTF_8)
        } catch(_:Exception){ fail("Re-enter your API key in Models.") }
    }
    fun profile(p:Provider=selected,base:String=url(p),id:String=model(p),key:String=""):Profile {
        val ep=Endpoints.url(p,base)
        return Profile(p,ep,id.trim(),if(p.keyed) key.trim().ifEmpty { unlock(p,ep) } else "")
    }
    fun save(profile:Profile) {
        val p=profile.provider
        val edit=prefs.edit().putString("active",p.name)
        if(p!=Provider.DEVICE) {
            edit.putString("url.$p",profile.endpoint.removeSuffix("/chat/completions")).putString("id.$p",profile.model)
            if(p.keyed) edit.putString("secret.$p",lock(profile.key,"$p|${profile.endpoint}"))
        }
        edit.apply()
    }
}
