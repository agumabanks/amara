package co.sanaa.agent.api

import android.content.Context
import android.provider.Settings
import co.sanaa.agent.core.Redactor
import co.sanaa.agent.core.SecureConfig
import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.TerminalShopIdentity
import co.sanaa.agent.core.work.AgentEventOutbox
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.UUID
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class BackendSync(private val context: Context, private val config: SecureConfig, private val memory: AmaraMemory? = null) {
    val eventOutbox = AgentEventOutbox(context)
    val healthOutbox = co.sanaa.agent.core.work.HealthSnapshotOutbox(context)
    private val healthSyncMutex = Mutex()
    @Volatile private var healthHistoryEndpoint: String? = null
    fun supportsHealthHistory(): Boolean = healthHistoryEndpoint == config.backendUrl
    private val eventSyncMutex = Mutex()
    private val client = OkHttpClient.Builder().dns(BackendDns.forUrl { config.backendUrl })
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(45, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS).build()

    suspend fun registerAndSync(): JSONObject {
        require(co.sanaa.agent.core.OwnerPower(context).isOn()) { "Amara is off by owner request" }
        require(config.configSyncEnabled) { "Configuration sync is disabled by the owner." }
        ensureDeviceId()
        if (config.agentToken.isBlank()) {
            val response = post("register", JSONObject()
                .put("device_id", config.deviceId).put("agent_name", config.agentName)
                .put("business_name", config.businessName).put("owner_phone", config.ownerPhone), authenticated = false)
            config.agentToken = response.getString("agent_token")
        }
        return fetchConfig()
    }

    fun pairingDeviceId(): String { ensureDeviceId(); return config.deviceId }

    suspend fun pair(code: String): Boolean {
        require(config.ownerAllowsWork()) { "Turn Amara on before connecting to Cards." }
        require(config.configSyncEnabled) { "Configuration sync is disabled on this device." }
        require(code.matches(Regex("[a-fA-F0-9]{24}"))) { "Enter the 24-character code from Cards Devices." }
        ensureDeviceId()
        val response = post("pair", JSONObject().put("device_id", config.deviceId).put("code", code.lowercase()), authenticated = false)
        config.agentToken = response.getString("agent_token")
        return runCatching { fetchConfig() }.isSuccess
    }

    suspend fun fetchConfig(): JSONObject {
        require(co.sanaa.agent.core.OwnerPower(context).isOn()) { "Amara is off by owner request" }
        require(config.configSyncEnabled) { "Configuration sync is disabled by the owner." }
        val endpoint = config.backendUrl
        return get("config/${config.deviceId}").also {
            healthHistoryEndpoint = endpoint.takeIf { _ -> it.optInt("heartbeat_history_version") == 1 }
            config.saveRemoteConfig(it)
        }
    }

    /** Explicit server grants bind this device/shop to a shared destination. */
    suspend fun coordinatePublication(operation:String,channel:String,scope:String,claimId:String,leaseToken:String,
        workHash:String,mediaSha256:String,outcome:String?=null,evidenceHash:String?=null,isolationIdentity:String?=null):JSONObject {
        require(config.configSyncEnabled && config.ownerAllowsWork() && config.agentToken.isNotBlank()) {
            "Shared publication coordination requires the existing authenticated connection"
        }
        ensureDeviceId()
        val payload=JSONObject().put("device_id",config.deviceId).put("operation",operation)
            .put("channel",channel).put("shop_scope",scope).put("claim_id",claimId).put("lease_token",leaseToken)
            .put("work_hash",workHash).put("media_sha256",mediaSha256)
        isolationIdentity?.let { require(it.matches(Regex("[a-f0-9]{64}")));payload.put("isolation_version",2).put("content_identity",it) }
        outcome?.let { payload.put("outcome",it) }
        if(outcome=="not_dispatched")payload.put("external_trigger_dispatched",false)
        evidenceHash?.let { payload.put("evidence_hash",it) }
        return post("publication-coordinate",payload)
    }

    suspend fun status(): JSONObject {
        require(co.sanaa.agent.core.OwnerPower(context).isOn()) { "Amara is off by owner request" }
        require(config.configSyncEnabled) { "Configuration sync is disabled by the owner." }
        return get("status/${config.deviceId}")
    }

    suspend fun conversationLearning(scope: String): JSONObject {
        require(config.ownerAllowsWork() && config.configSyncEnabled && config.telemetryOptIn && config.agentToken.isNotBlank())
        require(scope.matches(Regex("[0-9]+:[0-9]+")))
        ensureDeviceId()
        val endpoint=url("learning-insights").toHttpUrl().newBuilder()
            .addQueryParameter("device_id",config.deviceId).addQueryParameter("shop_scope",scope).build()
        return request(Request.Builder().url(endpoint).get().authenticated().build())
    }

    fun boundPromoteMedia(scope: String, offer: co.sanaa.agent.core.promote.UploadedOffer, channel: String,
        binding: String, directory: String, original: Boolean = false): java.io.File {
        val shop = TerminalShopIdentity.readFresh(context)
        check(shop.scope == scope && config.ownerAllowsWork() && config.configSyncEnabled && offer.valid())
        val digest = if (channel == "youtube_shorts") offer.shortDigest else if(channel=="whatsapp_status") offer.statusDigest else if (original) offer.originalDigest else offer.portraitDigest
        val extension = if (!original || offer.mime == "video/mp4") "mp4" else when (offer.mime) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        val limit = 40 * 1024 * 1024
        return co.sanaa.agent.actions.BoundTikTokMedia.prepare(java.io.File(context.filesDir, directory),binding,extension,limit) {
            val address = url("promote-assets").toHttpUrl().newBuilder().addPathSegment(offer.id).addPathSegment(channel)
                .addQueryParameter("device_id",pairingDeviceId()).build()
            val request = Request.Builder().url(address).header("X-Terminal-Identity",shop.assertion).authenticated().build()
            client.newCall(request).execute().use { response ->
                check(response.isSuccessful && response.header("X-Content-SHA256") == digest) { "Saved media could not be verified." }
                val content = checkNotNull(response.body)
                check(content.contentLength() in 1..limit.toLong())
                val bytes = content.bytes()
                check(co.sanaa.agent.actions.BoundTikTokMedia.sha256(bytes) == digest)
                bytes
            }
        }.also { check(co.sanaa.agent.actions.BoundTikTokMedia.sha256(it) == digest) }
    }

    suspend fun promoteAssetLibrary(): JSONObject {
        require(config.configSyncEnabled && config.ownerAllowsWork()) { "Connect Amara to Cards first." }
        val shop = TerminalShopIdentity.readFresh(context)
        val address = url("promote-assets").toHttpUrl().newBuilder()
            .addQueryParameter("device_id", pairingDeviceId()).build()
        return request(Request.Builder().url(address).get().header("Accept", "application/json")
            .header("X-Terminal-Identity", shop.assertion).authenticated().build())
    }

    private fun mediaBody(uri: android.net.Uri): okhttp3.RequestBody {
        val resolver = context.contentResolver
        return object : okhttp3.RequestBody() {
            override fun contentType() = (resolver.getType(uri) ?: "application/octet-stream").toMediaType()
            override fun writeTo(sink: okio.BufferedSink) {
                val input = resolver.openInputStream(uri) ?: error("Choose your asset again.")
                input.use {
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = it.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > 40L * 1024 * 1024) throw IOException("Choose a file up to 40 MiB.")
                        sink.write(buffer, 0, count)
                    }
                }
            }
        }
    }

    fun renderPromotePreview(recipe: Map<*, *>): android.net.Uri {
        val shop = TerminalShopIdentity.readFresh(context)
        require(config.configSyncEnabled && config.ownerAllowsWork() && recipe["scope"] == shop.scope)
        val sources = (recipe["sources"] as? List<*>)?.filterIsInstance<String>().orEmpty()
        require(sources.size in 1..5 && ((recipe["layoutVersion"] as? Number)?.toInt()==3 || sources.distinct().size == sources.size))
        val form = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
            .addFormDataPart("device_id", pairingDeviceId()).addFormDataPart("render_preview", "1")
        val photoSeconds = (recipe["photoSeconds"] as? Number)?.toDouble() ?: 2.5
        require(photoSeconds in listOf(1.5, 2.5, 4.0, 6.0)) { "Choose a supported photo pace." }
        form.addFormDataPart("photo_seconds", photoSeconds.toString())
        val version=(recipe["layoutVersion"] as? Number)?.toInt() ?: 0
        val modern=version>=2
        val studio=version==3
        var uploadBytes=0L
        val clipIndexes=org.json.JSONArray()
        if(modern) {
            val designer=co.sanaa.agent.core.promote.OfferDesigner(context,recipe)
            val edits=(recipe["media"] as? List<*>)?.filterIsInstance<Map<*,*>>().orEmpty()
            val ordered=org.json.JSONArray().also { rows -> sources.forEachIndexed { index,source ->
                val edit=(if(studio)edits.getOrNull(index) else edits.firstOrNull { it["uri"]==source }).orEmpty()
                rows.put(org.json.JSONObject().also { row ->
                    for(key in listOf("fit","zoom","focalX","focalY","rotate","trimStart","trimEnd"))
                        edit[key]?.let { row.put(key,it) }
                })
            } }
            form.addFormDataPart("layout_version",version.toString()).addFormDataPart("aspect",recipe["aspect"] as? String ?: "portrait")
                .addFormDataPart("family",((recipe["design"] as? Int ?: 0)%5).toString())
                .addFormDataPart("scene_edits",ordered.toString()).addFormDataPart("matte",designer.heroMatte)
        }
        if(studio)for(key in listOf("arrangement","transition","treatment","motion"))
            form.addFormDataPart(key,recipe[key] as? String ?: when(key){"arrangement"->"single";"transition"->"dissolve";"treatment"->"clean";else->"still"})
        var hasClip = false
        sources.forEachIndexed { index, source ->
            val uri = android.net.Uri.parse(source)
            require(uri.scheme == "content")
            val order=listOf(index)+sources.indices.filter {it!=index}
            val scene = recipe.entries.associate { it.key to it.value }.toMutableMap().apply {
                put("sources", order.map {sources[it]})
                if(studio)put("media",order.map { (recipe["media"] as? List<*>)?.getOrNull(it) ?: emptyMap<String,Any>() })
            }
            val designer = co.sanaa.agent.core.promote.OfferDesigner(context, scene)
            if (index == 0) form.addFormDataPart("movie_y", designer.movieY.toString())
            val poster=if(studio)designer.renderMotionBase() else designer.render()
            uploadBytes+=poster.size
            form.addFormDataPart("slides[]", "slide.jpg", poster.toRequestBody("image/jpeg".toMediaType()))
            if(studio) {
                val overlay=designer.renderMotionOverlay();uploadBytes+=overlay.size
                form.addFormDataPart("overlays[]","graphics.png",overlay.toRequestBody("image/png".toMediaType()))
            }
            if (context.contentResolver.getType(uri) == "video/mp4") {
                require(studio || !hasClip) { "Use one clip per design." }
                hasClip = true
                if(studio) {
                    clipIndexes.put(index);require(clipIndexes.length()<=2) {"Choose up to two clips."}
                    var size=context.contentResolver.openFileDescriptor(uri,"r")!!.use {it.statSize}
                    if(size<0)size=context.contentResolver.openInputStream(uri)!!.use { input ->
                        val buffer=ByteArray(65536);var total=0L
                        while(true){val n=input.read(buffer);if(n<0)break;total+=n;require(total<=40L*1024*1024)};total
                    }
                    uploadBytes+=size
                    form.addFormDataPart("clips[]","clip.mp4",mediaBody(uri))
                } else form.addFormDataPart("clip_index", index.toString()).addFormDataPart("clip", "clip.mp4", mediaBody(uri))
            }
        }
        if(studio) {
            require(uploadBytes<=40L*1024*1024) {"Shorten the clips so all assets fit within 40 MiB."}
            form.addFormDataPart("clip_indexes",clipIndexes.toString())
        }
        val request = Request.Builder().url(url("promote-assets")).post(form.build())
            .header("Accept", "application/json").header("X-Terminal-Identity", shop.assertion).authenticated().build()
        return uploadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val message = runCatching { JSONObject(response.peekBody(4096).string()).optString("message") }.getOrNull()
                error(message?.takeIf { it.isNotBlank() } ?: "Could not render this video. Try a smaller clip.")
            }
            val content = requireNotNull(response.body)
            check(content.contentType()?.toString() == "video/mp4" && content.contentLength() in 1..40L*1024*1024)
            val bytes = content.bytes()
            val digest = co.sanaa.agent.actions.BoundTikTokMedia.sha256(bytes)
            check(response.header("X-Content-SHA256") == digest)
            val dir = java.io.File(context.cacheDir, "agent-creatives/promote-" + shop.scope.replace(':', '-'))
            dir.mkdirs()
            dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis()-86400000L }?.forEach { it.delete() }
            val file = java.io.File.createTempFile("review-", ".mp4", dir)
            file.writeBytes(bytes)
            androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
        }
    }

    suspend fun savePromoteAsset(uri: android.net.Uri, expectedScope: String, briefId: String,
        title: String, description: String, price: String, hours: Int, design: ByteArray? = null, movieY: Int = 0, portraitUri:android.net.Uri?=null): JSONObject {
        require(config.configSyncEnabled && config.ownerAllowsWork()) { "Connect Amara to Cards first." }
        require(uri.scheme == "content") { "Choose your asset again." }
        val shop = TerminalShopIdentity.readFresh(context)
        require(shop.scope == expectedScope) { "Your shop changed. Reopen the offer in the correct shop." }
        val resolver = context.contentResolver
        val body = mediaBody(uri)
        val approvedDigest=portraitUri?.let { portrait ->
            require(portrait.scheme=="content")
            val size=resolver.openFileDescriptor(uri,"r")!!.use {it.statSize}
            val verticalSize=resolver.openFileDescriptor(portrait,"r")!!.use {it.statSize}
            require(size>0 && verticalSize>0 && size+verticalSize<=40L*1024*1024) {"Shorten the video so both formats fit within 40 MiB."}
            resolver.openInputStream(portrait)!!.use {co.sanaa.agent.actions.BoundTikTokMedia.sha256(it.readBytes())}
        }
        val approvedOriginalDigest=portraitUri?.let {
            resolver.openInputStream(uri)!!.use { input -> co.sanaa.agent.actions.BoundTikTokMedia.sha256(input.readBytes()) }
        }
        val poster = design?.toRequestBody("image/jpeg".toMediaType())
        val movie = poster != null && resolver.getType(uri) == "video/mp4"
        val form = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
            .addFormDataPart("device_id", pairingDeviceId()).addFormDataPart("brief_id", briefId)
            .addFormDataPart("title", title).addFormDataPart("description", description)
            .addFormDataPart("price", price).addFormDataPart("hours", hours.toString())
            .addFormDataPart("asset", "creative", if (movie) body else poster ?: body)
            .apply {
                if(portraitUri!=null)addFormDataPart("portrait_asset","portrait.mp4",mediaBody(portraitUri))
                if (movie) {
                    addFormDataPart("poster", "layout.jpg", requireNotNull(poster))
                    addFormDataPart("movie_y", movieY.toString())
                }
            }.build()
        return request(Request.Builder().url(url("promote-assets")).post(form)
            .header("Accept", "application/json").header("X-Terminal-Identity", shop.assertion)
            .authenticated().build(), uploadClient).also { response ->
                check(portraitUri==null || response.optBoolean("portrait_approved") && response.optString("portrait_digest")==approvedDigest) {"Review the portrait version again."}
                check(portraitUri==null || response.optString("original_digest")==approvedOriginalDigest) {"Review the exported video again."}
                check(!movie || response.optBoolean("design_applied")) { "Cards could not confirm the selected video design." }
            }
    }

    /** Report only the shop named in Terminal's signed, short-lived assertion. */
    suspend fun observeTerminalShop(shop: TerminalShopIdentity): Boolean {
        if (!config.configSyncEnabled || !config.ownerAllowsWork() || config.agentToken.isBlank()) return false
        ensureDeviceId()
        val response = request(Request.Builder().url(url("shop-observation"))
            .post(JSONObject().put("device_id", config.deviceId).toString().toRequestBody(JSON))
            .header("Accept", "application/json")
            .header("X-Terminal-Identity", shop.assertion)
            .authenticated().build())
        val confirmed = response.getJSONObject("shop_identity")
        check(confirmed.getLong("seller_id") == shop.sellerId && confirmed.getLong("shop_id") == shop.shopId) {
            "Cards confirmed a different Terminal shop"
        }
        eventOutbox.bindShop(shop.scope, response.getLong("binding_revision"))
        return true
    }

    /** Replays a small durable batch; only server acknowledged IDs leave the outbox. */
    suspend fun syncEvents(): Int = eventSyncMutex.withLock {
        if (!config.telemetryOptIn || !config.configSyncEnabled || !config.ownerAllowsWork() || config.agentToken.isBlank()) return@withLock 0
        val batch = eventOutbox.pending()
        if (batch.isEmpty()) return@withLock 0
        ensureDeviceId()
        val payload = JSONArray().apply { batch.forEach { put(it.second) } }
        val response = post("events", JSONObject().put("device_id", config.deviceId).put("events", payload))
        val acknowledged = mutableListOf<String>()
        for (field in listOf("accepted", "duplicates")) {
            val ids = response.optJSONArray(field) ?: continue
            for (i in 0 until ids.length()) ids.getString(i).takeIf { id -> batch.any { it.first == id } }?.let(acknowledged::add)
        }
        eventOutbox.acknowledge(acknowledged)
        val rejected = response.optJSONArray("rejected") ?: JSONArray()
        for (i in 0 until rejected.length()) {
            val item = rejected.getJSONObject(i)
            val id = item.optString("event_id")
            if (batch.none { it.first == id }) continue
            val code = item.optString("code")
            if (code == "unknown_binding_revision") eventOutbox.waitForBinding(id)
            else eventOutbox.reject(id, code)
        }
        acknowledged.size
    }

    /** One bounded health sample. Consent is independent of bulk telemetry. */
    suspend fun heartbeat(snapshot: Map<String, Any>): Boolean {
        if (!config.operationalReportingEnabled || !config.configSyncEnabled ||
            !config.ownerAllowsWork() || config.agentToken.isBlank()) return false
        ensureDeviceId()
        val body = healthPayload(snapshot).put("device_id", config.deviceId)
        post("heartbeat", body)
        return true
    }

    private fun healthPayload(snapshot: Map<String, Any>): JSONObject {
        val body = JSONObject()
            .put("agent_version", co.sanaa.agent.BuildConfig.VERSION_NAME)
            .put("uptime_ms", android.os.SystemClock.elapsedRealtime())
            .put("accessibility_bound", snapshot["accessibilityBound"] == true)
        (snapshot["pendingWorkCount"] as? Number)?.toInt()?.takeIf { it >= 0 }
            ?.let { body.put("pending_tasks", it) }
        (snapshot["batteryPercent"] as? Number)?.toInt()?.takeIf { it in 0..100 }
            ?.let { body.put("battery_level", it) }
        (snapshot["charging"] as? Boolean)?.let { body.put("is_charging", it) }
        (snapshot["network"] as? String)?.let { body.put("network_state", it) }
        (snapshot["remoteCommandRevision"] as? Number)?.let { body.put("remote_command_revision", it.toLong()) }
        (snapshot["remoteWorkPaused"] as? Boolean)?.let { body.put("remote_work_paused", it) }
        (snapshot["systemLockout"] as? Boolean)?.let { body.put("system_lockout", it) }
        (snapshot["operationalAlerts"] as? org.json.JSONArray)?.let { body.put("operational_alerts", it) }
        return body
    }

    /** Persist before network I/O. Revocation discards unsent samples. */
    fun queueHeartbeat(snapshot: Map<String, Any>): Boolean {
        if (!config.operationalReportingEnabled || !config.configSyncEnabled) {
            healthOutbox.clear()
            return false
        }
        if (!config.ownerAllowsWork()) return false
        healthOutbox.enqueue(healthPayload(snapshot))
        return true
    }

    suspend fun syncHeartbeats(): Int = healthSyncMutex.withLock {
        if (!config.operationalReportingEnabled || !config.configSyncEnabled) {
            healthOutbox.clear()
            return@withLock 0
        }
        if (!config.ownerAllowsWork() || config.agentToken.isBlank()) return@withLock 0
        if (!supportsHealthHistory()) return@withLock 0
        ensureDeviceId()
        var acknowledged = 0
        for ((id, sample) in healthOutbox.pending()) {
            if (!config.ownerAllowsWork() || !config.operationalReportingEnabled || !config.configSyncEnabled) break
            val response = post("heartbeat", sample.put("device_id", config.deviceId))
            // Historical samples require the upgraded receiver to echo their identity.
            if (!response.optBoolean("received") || response.optString("sample_id") != id) break
            healthOutbox.acknowledge(id)
            acknowledged++
        }
        acknowledged
    }

    suspend fun log(module: String, action: String, platform: String?, summary: String, success: Boolean, escalated: Boolean = false, error: String? = null, metadata: JSONObject? = null, recordMemory: Boolean = true): Boolean {
        if (recordMemory) runCatching {
            memory?.recordAction(
                type = "$module:$action", targetContact = null, targetApp = platform,
                command = Redactor.redact(summary), whatAmaraDid = Redactor.redact(summary),
                result = if (success) "Completed." else (error?.let(Redactor::redact) ?: "Failed."), groqResponse = null, success = success,
            )
        }
        // Telemetry is strictly opt-in and always redacted before export.
        val decision = co.sanaa.agent.core.TelemetryPolicy.gate(config.telemetryOptIn, summary)
        if (!decision.allowed) return false
        val errorDecision = error?.let { co.sanaa.agent.core.TelemetryPolicy.gateError(true, it) }
        return runCatching {
            post("log", JSONObject().put("device_id", config.deviceId).put("module", module).put("action", action)
            .put("platform", platform).put("summary", decision.payload).put("success", success).put("escalated", escalated)
            .put("error_message", errorDecision?.payload).put("metadata", metadata))
            true
        }.getOrDefault(false)
    }

    // Owner-directed control channel: escalations reach the owner-configured backend so
    // handoffs are never silently dropped. Content is still redacted before export;
    // bulk operational logging remains gated behind telemetryOptIn.
    suspend fun escalate(message: String, context: String, urgency: String, replies: List<String>): Boolean = runCatching {
        post("escalate", JSONObject().put("device_id", config.deviceId).put("agent_name", config.agentName)
            .put("message", Redactor.redactForExport(message)).put("context", Redactor.redactForExport(context)).put("urgency", urgency).put("suggested_replies", JSONArray(replies.map(Redactor::redact))))
        true
    }.getOrDefault(false)

    suspend fun generateAd(listing: SokoListing): JSONObject {
        // Listing content leaves the device only after the owner opted into artifact upload.
        require(config.artifactUploadOptIn) { "Artifact upload is not opted in; listing data stayed on the device." }
        return post("generate-ad", JSONObject().put("device_id", config.deviceId).put("listing", listing.raw))
    }

    suspend fun saveMemorySnapshot(snapshot: JSONObject): JSONObject {
        require(config.memoryBackupEnabled) { "Memory backup is disabled by the owner." }
        ensureRegistered()
        return post("memory", JSONObject()
            .put("device_id", config.deviceId)
            .put("schema_version", snapshot.optInt("schema_version", 1))
            .put("snapshot", snapshot))
    }

    suspend fun latestMemorySnapshot(): JSONObject {
        require(config.memoryBackupEnabled) { "Memory backup is disabled by the owner." }
        ensureRegistered()
        return get("memory/${config.deviceId}")
    }

    private suspend fun ensureRegistered() {
        ensureDeviceId()
        if (config.agentToken.isBlank()) registerAndSync()
    }

    private fun ensureDeviceId() {
        if (config.deviceId.isBlank()) config.deviceId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: java.util.UUID.randomUUID().toString()
    }

    suspend fun pollFinanceOtp(ready: Boolean): JSONObject = post("otp/poll", JSONObject()
        .put("device_id", config.deviceId).put("ready", ready))

    suspend fun financeOtpResult(id: String, token: String, action: String): JSONObject = post("otp/$id/result", JSONObject()
        .put("device_id", config.deviceId).put("claim_token", token).put("action", action))

    private suspend fun get(path: String): JSONObject = request(Request.Builder().url(url(path)).get().authenticated().build())
    private suspend fun post(path: String, body: JSONObject, authenticated: Boolean = true): JSONObject {
        val builder = Request.Builder().url(url(path)).post(body.toString().toRequestBody(JSON)).header("Accept", "application/json")
        if (authenticated) builder.authenticated()
        return request(builder.build())
    }

    private val uploadClient by lazy { client.newBuilder().callTimeout(4,TimeUnit.MINUTES).readTimeout(2,TimeUnit.MINUTES).build() }

    private suspend fun request(request: Request, http: OkHttpClient = client): JSONObject = suspendCancellableCoroutine { continuation ->
        val requestId = UUID.randomUUID().toString()
        val correlated = request.newBuilder().header("X-Amara-Request-ID", requestId).build()
        val call = http.newCall(correlated)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!continuation.isActive) return
                    try {
                        val body = response.body?.string().orEmpty()
                        if (!response.isSuccessful) throw IllegalStateException(when (response.code) {
                            507 -> "Your Promote storage is full."
                            413 -> "The upload exceeds the server limit."
                            401 -> "Cards connection needs pairing. Open Settings → Connect to Cards admin."
                            429 -> "Cards is receiving too many requests. Try again in a minute."
                            else -> "Cards could not complete the request (HTTP ${response.code}; reference $requestId). Try again shortly."
                        })
                        continuation.resume(JSONObject(body))
                    } catch (e: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }
                }
            }
        })
    }

    private fun Request.Builder.authenticated() = apply {
        if (config.agentToken.isBlank()) throw IllegalStateException("Agent is not registered")
        header("Authorization", "Bearer ${config.agentToken}")
    }
    private fun url(path: String) = "${config.backendUrl.trimEnd('/')}/${path.trimStart('/')}"
    companion object { private val JSON = "application/json".toMediaType() }
}
