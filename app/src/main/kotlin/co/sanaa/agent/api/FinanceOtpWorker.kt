package co.sanaa.agent.api

import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.core.TaskQueue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.time.Instant

/** Fixed-format, authenticated delivery. OTP payloads never enter AI, chat memory,
 * the work queue or diagnostic logs. Cards claims are single use, including crashes. */
class FinanceOtpWorker(
    private val backend: BackendSync,
    private val actions: AccessibilityActions,
    private val queue: TaskQueue,
    private val ready: () -> Boolean,
    private val canContinue: () -> Boolean,
    private val ensureAvailable: suspend () -> Boolean,
    private val afterSend: () -> Unit,
) {
    suspend fun run() {
        while (currentCoroutineContext().isActive) {
            try {
                if (ready()) {
                    val acquired = queue.tryWithExclusiveDeviceAction {
                        if (!ready()) return@tryWithExclusiveDeviceAction true
                        val response = withTimeout(8_000) { backend.pollFinanceOtp(true) }
                        response.optJSONObject("job")?.let { deliver(it) }
                        true
                    }
                    if (acquired == null) withTimeout(8_000) { backend.pollFinanceOtp(false) }
                }
            } catch (e: CancellationException) {
                if (!currentCoroutineContext().isActive) throw e
            } catch (e: Exception) {
                android.util.Log.w("FinanceOtp", "Delivery deferred: ${e.javaClass.simpleName}")
                // Network failures leave Finance's independent SMS safety net active.
            }
            delay(5_000)
        }
    }

    private suspend fun deliver(job: JSONObject) {
        val id = job.getString("id")
        val token = job.getString("claim_token")
        val phone = job.getString("phone")
        val otp = job.getString("otp")
        val deadline = Instant.parse(job.getString("deadline_at")).toEpochMilli()
        val expires = Instant.parse(job.getString("expires_at")).toEpochMilli()
        if (!FinanceOtpPolicy.valid(phone, otp, deadline, expires, System.currentTimeMillis())) {
            android.util.Log.w("FinanceOtp", "Invalid claim: phone=${phone.matches(Regex("^\\+256[37][0-9]{8}$"))}, code=${otp.matches(Regex("^[0-9]{6}$"))}, deadlineSeconds=${(deadline-System.currentTimeMillis())/1000}, expirySeconds=${(expires-System.currentTimeMillis())/1000}")
            return
        }
        android.util.Log.i("FinanceOtp", "Valid claim received")
        var sent = false
        try {
            withTimeout(25_000) {
                run delivery@ {
                    if (!ready() || !ensureAvailable()) { android.util.Log.i("FinanceOtp", "Phone unavailable before dispatch"); return@delivery }
                    val allowed = backend.financeOtpResult(id, token, "begin").optBoolean("accepted")
                    if (!allowed) return@delivery
                    val minutes = ((expires-System.currentTimeMillis()+59_999)/60_000).coerceAtLeast(1)
                    val message = if (job.optBoolean("delivery_test"))
                        "Sanaa Finance delivery TEST. Code: $otp. This code cannot verify an account."
                    else "Your Sanaa Finance verification code is: $otp. Valid for $minutes minutes. Do not share."
                    // TRANSACTION-ACT: Cards accepted the single-use begin claim above; OTP content must not enter the general ledger.
                    sent = actions.transacted {
                        sendFinanceOtp(phone, message) {
                            canContinue() && FinanceOtpPolicy.valid(phone,otp,deadline,expires,System.currentTimeMillis())
                        }
                    }
                    android.util.Log.i("FinanceOtp", "Dispatch acknowledged=$sent")
                    afterSend()
                }
            }
        } finally {
            // No automatic redispatch after an uncertain click or lost acknowledgement.
            job.remove("otp")
            runCatching { withTimeout(5_000) { backend.financeOtpResult(id, token, if(sent) "sent" else "failed") } }
        }
    }
}

object FinanceOtpPolicy {
    fun valid(phone: String, otp: String, deadline: Long, expires: Long, now: Long): Boolean =
        phone.matches(Regex("^\\+256[37][0-9]{8}$")) && otp.matches(Regex("^[0-9]{6}$")) &&
            now < deadline && now < expires && expires-now <= 16*60_000
}
