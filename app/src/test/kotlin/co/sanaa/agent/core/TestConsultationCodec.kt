package co.sanaa.agent.core

import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** JVM AES-GCM seam only; never a production Keystore fallback. */
object TestConsultationCodec : SecretCodec {
    private val keys=mutableMapOf<String,SecretKey>()
    @Synchronized override fun encrypt(alias:String,plaintext:CharArray):Pair<String,String> {
        val key=keys.getOrPut(alias) { KeyGenerator.getInstance("AES").apply { init(256) }.generateKey() }
        val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key)
        val bytes=String(plaintext).toByteArray(Charsets.UTF_8)
        return try { Base64.getEncoder().encodeToString(cipher.doFinal(bytes)) to Base64.getEncoder().encodeToString(cipher.iv) }
            finally { bytes.fill(0) }
    }
    @Synchronized override fun decrypt(alias:String,blob:String,iv:String):CharArray {
        val key=keys[alias] ?: throw KeystoreKeyMissingException()
        val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,Base64.getDecoder().decode(iv)))
        val bytes=cipher.doFinal(Base64.getDecoder().decode(blob))
        return try { String(bytes,Charsets.UTF_8).toCharArray() } finally { bytes.fill(0) }
    }
    @Synchronized override fun deleteAlias(alias:String) { keys.remove(alias) }
    @Synchronized fun clear() { keys.clear() }
}
