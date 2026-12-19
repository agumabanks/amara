package co.sanaa.agent.core

import android.content.Context
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

data class TerminalShopIdentity(val sellerId: Long, val shopId: Long, val name: String, val expiresAt: Long, val assertion: String) {
    val scope: String get() = "$sellerId:$shopId"
    companion object {
        /** Last signed scope acknowledged on this device, for local queue filtering
         * only. This hint is never a Terminal identity or dispatch authorization. */
        fun observedScopeHint(context: Context): String? = context
            .getSharedPreferences("terminal_shop_identity",Context.MODE_PRIVATE)
            .getString("scope",null)?.takeIf { it.matches(Regex("[1-9][0-9]*:[1-9][0-9]*")) }
        /** Bounded, authenticated demand refresh; never reuse an expired proof. */
        internal fun hasRemainingLifetime(identity:TerminalShopIdentity,minimumSeconds:Long,now:Long=System.currentTimeMillis()/1000):Boolean {
            require(minimumSeconds in 30L..150L) { "Invalid shop proof preparation window" }
            return identity.expiresAt-now>minimumSeconds
        }
        /** The Terminal publisher can renew a valid but short lease on its next refresh. */
        internal suspend fun awaitPreparationRenewal(context: Context, expectedScope: String): TerminalShopIdentity? =
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val renewed = awaitSameShopProof(expectedScope, read = {
                    if (OwnerPower(context).isOn()) read(context) else null
                }, settle = { kotlinx.coroutines.delay(3_000) })
                // The wait ran outside the identity lock. Never let a slow renewal
                // overwrite a more recent switch observed by another feature.
                if (renewed == null || !OwnerPower(context).isOn()) null
                else readFresh(context, 150L).takeIf { it.scope == expectedScope }
            }

        internal suspend fun awaitSameShopProof(expectedScope: String, read: () -> TerminalShopIdentity?,
            settle: suspend () -> Unit, now: () -> Long = { System.currentTimeMillis() / 1000 }): TerminalShopIdentity? {
            repeat(16) { attempt ->
                val proof = try { read() } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (_: Exception) { return null }
                if (proof == null || proof.scope != expectedScope || proof.expiresAt <= now()) return null
                if (hasRemainingLifetime(proof, 150L, now())) return proof
                if (attempt < 15) settle()
            }
            return null
        }
        @Synchronized fun readFresh(context: Context,minimumRemainingSeconds:Long=30L): TerminalShopIdentity {
            require(minimumRemainingSeconds in 30L..150L) { "Invalid shop proof preparation window" }
            val current = try { read(context) }
                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (_: Exception) { null }
            if (current != null && hasRemainingLifetime(current,minimumRemainingSeconds)) {
                acknowledgeScope(context, current)
                return current
            }
            check(android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
                "Shop verification refresh must run in background"
            }
            val response = TerminalProviderAccess.read(context, Uri.parse("content://${SokoTerminalBridge.PACKAGE}.amara")) {
                it.call("refresh_identity", null, null)
            }
            check(response?.getBoolean("refreshed") == true) { "Terminal shop verification could not refresh; open Terminal to restore its session." }
            val refreshed = read(context)
            check(hasRemainingLifetime(refreshed,minimumRemainingSeconds)) { "Terminal shop identity refresh did not provide a fresh proof." }
            acknowledgeScope(context, refreshed, event = "terminal_identity_refreshed")
            return refreshed
        }
        @Synchronized internal fun acknowledgeScope(context: Context, identity: TerminalShopIdentity, event: String = "terminal_identity_observed") {
            // Queue isolation and persistence must succeed before consumers see
            // the new shop. Only diagnostic writes are best effort.
            val prefs = context.getSharedPreferences("terminal_shop_identity", Context.MODE_PRIVATE)
            val previous = prefs.getString("scope", null)
            if (previous != identity.scope) {
                co.sanaa.agent.core.work.WorkQueue(context).use { it.quarantineOtherShopAds(identity.scope) }
            }
            val changed = previous != identity.scope || prefs.getString("name", null) != identity.name ||
                prefs.getLong("expires_at", -1L) != identity.expiresAt
            if (changed) check(prefs.edit().putString("scope", identity.scope)
                .putString("name", identity.name).putLong("expires_at", identity.expiresAt).commit())
            if (!changed && event == "terminal_identity_observed") return
            runCatching {
                EvaluationJournal(context).record(event, fields = JSONObject()
                    .put("shop_scope", identity.scope).put("shop_changed", previous != null && previous != identity.scope)
                    .put("expires_at", identity.expiresAt))
                if (previous != null && previous != identity.scope) {
                    EvaluationJournal(context).record("terminal_shop_changed", fields = JSONObject()
                        .put("old_scope", previous).put("new_scope", identity.scope).put("refresh_required", true))
                }
            }
        }
        private fun read(context: Context): TerminalShopIdentity {
            val uri = Uri.parse("content://${SokoTerminalBridge.PACKAGE}.amara/identity")
            val assertion = TerminalProviderAccess.read(context, uri) { client ->
                client.query(uri, arrayOf("assertion"), null, null, null)
                    ?.use { c -> if(c.moveToFirst()) c.getString(0) else null }.orEmpty()
            }
            check(assertion.isNotBlank()) { "Open Soko Terminal to verify the logged-in shop before business automation." }
            return verify(assertion, context.assets.open("soko-identity-public.pem").bufferedReader().use { it.readText() })
        }
        internal fun verify(assertion: String, pem: String, now: Long = System.currentTimeMillis()/1000): TerminalShopIdentity {
            val parts=assertion.split('.')
            require(parts.size==2 && assertion.length<4096) { "Terminal identity is invalid" }
            val bytes=Base64.decode(pem.replace(Regex("-----[^-]+-----|\\s"),""),Base64.DEFAULT)
            val key=KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(bytes))
            val signature=Signature.getInstance("SHA256withRSA").apply { initVerify(key);update(parts[0].toByteArray(Charsets.UTF_8)) }
            check(signature.verify(Base64.decode(parts[1],Base64.URL_SAFE or Base64.NO_WRAP))) { "Terminal identity signature is invalid" }
            val json=JSONObject(String(Base64.decode(parts[0],Base64.URL_SAFE or Base64.NO_WRAP),Charsets.UTF_8))
            val expires=json.optLong("exp");val issued=json.optLong("iat")
            check(json.optString("aud")=="amara-shop-read" && expires>now && issued<=now+30 && expires-issued in 1..180 && json.optLong("seller_id")>0 && json.optLong("shop_id")>0) { "Terminal shop identity expired; open Terminal to refresh it." }
            return TerminalShopIdentity(json.getLong("seller_id"),json.getLong("shop_id"),json.getString("shop_name"),expires,assertion)
        }
    }
}
