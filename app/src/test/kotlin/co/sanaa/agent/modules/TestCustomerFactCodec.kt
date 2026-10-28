package co.sanaa.agent.modules

import co.sanaa.agent.core.SecretCodec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** JVM AES seam only; production continues to require Android Keystore. */
internal class TestCustomerFactCodec:SecretCodec {
    private val keys=mutableMapOf<String,SecretKey>()
    var failEncryption=false
    var failDecryption=false
    override fun encrypt(alias:String,plaintext:CharArray):Pair<String,String> {
        check(!failEncryption)
        val key=keys.getOrPut(alias) { KeyGenerator.getInstance("AES").apply { init(256) }.generateKey() }
        val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key)
        return Base64.getEncoder().encodeToString(cipher.doFinal(String(plaintext).toByteArray(Charsets.UTF_8))) to Base64.getEncoder().encodeToString(cipher.iv)
    }
    override fun decrypt(alias:String,blob:String,iv:String):CharArray {
        check(!failDecryption)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,keys[alias] ?: error("Missing test key"),GCMParameterSpec(128,Base64.getDecoder().decode(iv)))
        return String(cipher.doFinal(Base64.getDecoder().decode(blob)),Charsets.UTF_8).toCharArray()
    }
    override fun deleteAlias(alias:String) { keys.remove(alias) }
    fun loseKeys() { keys.clear() }
}
