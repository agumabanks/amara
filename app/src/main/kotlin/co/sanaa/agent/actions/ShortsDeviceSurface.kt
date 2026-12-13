package co.sanaa.agent.actions

import android.content.Context
import android.content.Intent
import android.content.ClipData
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.FileProvider
import co.sanaa.agent.services.AccessibilityAgentService
import co.sanaa.agent.core.VerificationEvidence
import co.sanaa.agent.core.shorts.ShortsMediaInspector
import kotlinx.coroutines.delay
import java.io.File

/** Stage recognition uses live semantics and local OCR, never screen-specific coordinates. */
internal class ShortsDeviceSurface(private val context: Context, private val actions: AccessibilityActions) {
    private var ownsPreparation=false
    var lastStage="import"
        private set
    private fun stage(value: String) {
        lastStage=value
        co.sanaa.agent.core.EvaluationJournal(context).record("youtube_preparation_stage",fields=org.json.JSONObject().put("stage",value))
    }
    private suspend fun policyReady(): Boolean = co.sanaa.agent.core.shorts.YouTubePolicyGuard(context).observe(actions) ==
        co.sanaa.agent.core.shorts.YouTubePolicyStore.State.OWNER_REVIEWED
    private val ocr = LocalScreenText(actions)
    private suspend fun labels(): List<String> = (actions.snapshot().visibleText + ocr.read(PACKAGE).map { it.text })
        .flatMap { it.lines() }.map(String::trim).filter(String::isNotBlank).distinct()
    private suspend fun tap(label: String): Boolean {
        if(co.sanaa.agent.core.shorts.YouTubePolicyGuard.ownerOnly(label) || !policyReady()) return false
        if(actions.snapshot().packageName != PACKAGE || !co.sanaa.agent.core.OwnerPower(context).isOn() ||
            co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive()) return false
        val before=actions.snapshot().signature
        val accepted=actions.clickExactLabel(label) || ocr.tap(PACKAGE,label)
        val changed=accepted && actions.waitForScreenChange(before,4_000)
        co.sanaa.agent.core.AgentRuntime.get(context).memory.recordSelectorOutcome(PACKAGE,"shorts_${label.lowercase()}","semantic_or_local_text:$label",
            changed,if(changed) "Observed transition" else "Transition not proven")
        // Some custom-rendered controls change pixels or a checked state without
        // changing Accessibility labels. The next stage verifies their result.
        return accepted
    }
    private fun fields(): List<AccessibilityNodeInfo> {
        val root = actions.foregroundRoot() ?: return emptyList()
        if(root.packageName?.toString()!=PACKAGE) return emptyList()
        fun collect(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> =
            (if(node.isVisibleToUser && node.isEditable) listOf(node) else emptyList()) +
                (0 until node.childCount).flatMap { node.getChild(it)?.let(::collect).orEmpty() }
        return collect(root)
    }
    private suspend fun fill(value: String): Boolean {
        if (!policyReady()) return false
        val input = fields().singleOrNull() ?: return false
        if(!input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value)
        })) return false
        repeat(5) {
            if(fields().singleOrNull()?.text?.toString()==value) return true
            delay(200)
        }
        return false
    }
    suspend fun prepare(file: File, title: String, description: String, channel: String,
                        visibility: String = "Public", madeForKids: Boolean = false, allowSilentOriginal: Boolean = false): Boolean {
        ownsPreparation=false
        if (!policyReady()) { stage("POLICY_STATE_DETECTED_OR_UNKNOWN"); return false }
        if (!co.sanaa.agent.core.shorts.YouTubeLinkPolicy.allowed(title, description,
                co.sanaa.agent.core.shorts.ShortsSettings(context).linksEnabled)) {
            stage("LINK_BLOCKED")
            return false
        }
        stage("import")
        val tracks = ShortsMediaInspector.inspect(file)
        check(tracks.readyForImport(allowSilentOriginal)) { "Export needs audio duration normalization before YouTube import" }
        // Warm the app before delivering a share. TPS repeatedly exposed a blank
        // cold-start Shell_UploadActivity and never reached an import editor.
        stage("app_start")
        val launch = context.packageManager.getLaunchIntentForPackage(PACKAGE) ?: return false
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        if (actions.waitForForegroundPackage(PACKAGE,90_000) == null) {
            stage("app_start_not_ready")
            actions.captureScreenshot("youtube_app_start_not_ready")
            return false
        }
        stage("idle_surface")
        if(!ShortsPreparationStartPolicy.safe(labels(),fields().size)) {
            stage("existing_upload_or_editor")
            actions.captureScreenshot("youtube_existing_upload_or_editor")
            return false
        }
        val importSignature=actions.snapshot().signature
        stage("import")
        val uri = FileProvider.getUriForFile(context,"${context.packageName}.files",file)
        context.startActivity(Intent(Intent.ACTION_SEND).apply {
            type="video/mp4"; setPackage(PACKAGE);putExtra(Intent.EXTRA_STREAM,uri)
            clipData=ClipData.newRawUri("Verified ad",uri)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
        if(actions.waitForForegroundPackage(PACKAGE,30_000)==null) {
            stage("import_app_not_ready")
            actions.captureScreenshot("youtube_import_app_not_ready")
            return false
        }
        if(!actions.waitForScreenChange(importSignature,15_000)) {
            stage("import_transition_unconfirmed");return false
        }
        val budget=UiProgressBudget(30_000,180_000)
        var stage="import"
        while(!budget.expired()) {
            if(actions.snapshot().packageName!=PACKAGE) {
                stage("import_left_youtube"); actions.captureScreenshot("youtube_import_left_app"); return false
            }
            val text=labels()
            if(text.any { it in setOf("Add details","Add sound","Next") })ownsPreparation=true
            when {
                "Add details" in text -> break
                "Next" in text -> {
                    val observed=if("Add sound" in text) "editor" else "trim"
                    if(stage!=observed && tap("Next")) {stage=observed;budget.progress(stage)}
                }
            }
            delay(800)
        }
        var text=labels()
        if ("Add details" !in text) {
            stage("import_editor_not_advanced")
            actions.captureScreenshot("youtube_import_editor_not_advanced")
            return false
        }
        stage("details_channel")
        val channelDeadline = android.os.SystemClock.elapsedRealtime() + 12_000L
        while ("Add details" !in text || text.none { it.equals(channel,true) }) {
            if (android.os.SystemClock.elapsedRealtime() >= channelDeadline) return false
            val activePackage = actions.snapshot().packageName
            if (activePackage.isNotBlank() && activePackage != PACKAGE) return false
            delay(500)
            text = labels()
        }
        stage("title")
        if(!fill(title.take(100))) return false
        stage("description")
        if("Add description" !in text) { if(!tap("Show more")) return false;delay(500) }
        if(!tap("Add description")) return false
        delay(500)
        if(!fill(description)) return false
        if(!actions.clickExactLabel("Navigate up","Back")) return false
        delay(500)
        stage("audience")
        text=labels()
        if (!ShortsDispatchGuards.onDetailsScreen(text)) return audienceFailure("details_lost")
        // YouTube can remember the prior choice and replace the placeholder row.
        if (!audienceMatches(text,madeForKids)) {
            // The description editor can return while the details row is still
            // animating. Observe the audience page within a bounded budget, rather
            // than finalizing the job after one rejected navigation tap.
            val openDeadline=android.os.SystemClock.elapsedRealtime()+12_000L
            var choiceReady=false
            do {
                text=labels()
                if(actions.snapshot().packageName!=PACKAGE || PostingAccountWarning.reason(text)!=null)
                    return audienceFailure("foreground_or_warning")
                if(ShortsAudienceNavigationPolicy.choiceReady(text,madeForKids)) { choiceReady=true;break }
                val control=ShortsDispatchGuards.audienceControl(text)
                if(control!=null)tap(control)
                delay(300)
            } while(android.os.SystemClock.elapsedRealtime()<openDeadline)
            if(!choiceReady)return audienceFailure("selection_page_unconfirmed")
            val choice=ShortsAudienceNavigationPolicy.choice(madeForKids)
            val choiceDeadline=android.os.SystemClock.elapsedRealtime()+8_000L
            var chosen=false
            do {
                text=labels()
                if(actions.snapshot().packageName!=PACKAGE || !ShortsAudienceNavigationPolicy.choiceReady(text,madeForKids))break
                chosen=tap(choice)
                if(chosen)break
                delay(300)
            } while(android.os.SystemClock.elapsedRealtime()<choiceDeadline)
            if(!chosen)return audienceFailure("choice_not_accepted")
            delay(300);text=labels()
            // Some layouts return automatically. Otherwise close only the
            // observed audience page, never an unknown editor or publishing view.
            if(!ShortsDispatchGuards.onDetailsScreen(text)) {
                if(!ShortsAudienceNavigationPolicy.choiceReady(text,madeForKids) ||
                    !actions.clickExactLabel("Navigate up","Back"))return audienceFailure("return_control_not_observed")
                delay(300)
            }
            val deadline=android.os.SystemClock.elapsedRealtime()+6_000L
            do {
                text=labels()
                if (ShortsDispatchGuards.onDetailsScreen(text) && audienceMatches(text,madeForKids)) break
                if (actions.snapshot().packageName!=PACKAGE) return audienceFailure("foreground_lost")
                delay(300)
            } while (android.os.SystemClock.elapsedRealtime()<deadline)
            if (!ShortsDispatchGuards.onDetailsScreen(text) || !audienceMatches(text,madeForKids))
                return audienceFailure("selected_choice_unconfirmed")
        }
        stage("visibility")
        if(visibility !in text) {
            val current = listOf("Public", "Unlisted", "Private").singleOrNull { it in text } ?: return false
            if(!tap(current)) return false
            delay(500)
            if(!tap(visibility)) return false
            if(!actions.clickExactLabel("Navigate up","Back")) return false
            delay(500)
        }
        text=labels()
        stage("final_details")
        return "Add details" in text && text.any { it.equals(channel,true) } &&
            fields().singleOrNull()?.text?.toString()==title.take(100) && visibility in text &&
            audienceMatches(text, madeForKids)
    }
    private suspend fun audienceFailure(reason:String):Boolean {
        stage("audience:$reason")
        actions.captureScreenshot("youtube_audience_$reason")
        return false
    }
    /** Only invoked inside AccessibilityActions.TransactionScope. */
    suspend fun dispatch(channel: String, title: String, description: String, canDispatch: () -> Boolean = { true }): Boolean {
        val settings=co.sanaa.agent.core.shorts.ShortsSettings(context)
        stage("dispatch")
        if (!policyReady()) return reject("POLICY_STATE_DETECTED_OR_UNKNOWN")
        if (!co.sanaa.agent.core.shorts.YouTubeLinkPolicy.allowed(title, description, settings.linksEnabled))
            return reject("LINK_BLOCKED")
        if(actions.snapshot().packageName!=PACKAGE) return reject(ShortsDispatchGuards.WINDOW_NOT_READY)
        var text=labels()
        if(!ShortsDispatchGuards.onDetailsScreen(text)) return reject(ShortsDispatchGuards.DETAILS_NOT_VISIBLE)
        if(!ShortsDispatchGuards.channelVisible(text,channel)) return reject(ShortsDispatchGuards.CHANNEL_NOT_VISIBLE)
        // prepare() verified the filled description inside the editor moments ago.
        // After returning, the row shows the entered text (or a truncated preview),
        // not the placeholder; requiring the placeholder tap then blocked the final
        // dispatch (release39 ACTING→FAILED). Only re-enter when it is still needed.
        if(!ShortsDispatchGuards.descriptionVisible(text,description)) {
            var control=ShortsDispatchGuards.descriptionControl(text,description)
            if(control==null && tap("Show more")) {
                delay(500)
                text=labels()
                control=ShortsDispatchGuards.descriptionControl(text,description)
            }
            if(control==null) return reject(ShortsDispatchGuards.DESCRIPTION_NOT_OBSERVABLE)
            if(!tap(control)) return reject(ShortsDispatchGuards.DESCRIPTION_CONTROL)
            delay(500)
            // The preview only chooses a read-only editor. It never proves the
            // description: require the complete saved value inside that editor.
            if(!ShortsDispatchGuards.singleFieldEquals(fields().map { it.text?.toString().orEmpty() },description))
                return reject(ShortsDispatchGuards.DESCRIPTION_TEXT)
            if(!actions.clickExactLabel("Navigate up","Back")) return reject(ShortsDispatchGuards.EDITOR_CLOSE)
            delay(500)
            text=labels()
        }
        if(!settings.enabled) return reject(ShortsDispatchGuards.SHORTS_DISABLED)
        if(!settings.audioCleared) return reject(ShortsDispatchGuards.SOUNDTRACK_NOT_CLEARED)
        if(settings.channel!=channel) return reject(ShortsDispatchGuards.CHANNEL_CHANGED)
        if(!ShortsDispatchGuards.visibilityVisible(text,settings.visibility)) return reject(ShortsDispatchGuards.VISIBILITY_NOT_VISIBLE)
        if(!ShortsDispatchGuards.audienceMatches(text,settings.madeForKids)) return reject(ShortsDispatchGuards.AUDIENCE_MISMATCH)
        if(!ShortsDispatchGuards.onDetailsScreen(text) || !ShortsDispatchGuards.channelVisible(text,channel)) return reject(ShortsDispatchGuards.DETAILS_NOT_VISIBLE)
        if(!ShortsDispatchGuards.titleFilled(fields().map { it.text?.toString().orEmpty() },title.take(100))) return reject(ShortsDispatchGuards.TITLE_DRIFT)
        if(!co.sanaa.agent.core.OwnerPower(context).isOn()) return reject(ShortsDispatchGuards.OWNER_OFF)
        PostingAccountWarning.reason(text)?.let { return reject(it) }
        if(!canDispatch()) return reject("daily_schedule_dispatch_blocked")
        co.sanaa.agent.core.PublicationDeviceGate(context).blocker()?.let { return reject(it) }
        var accepted=false
        repeat(12) {
            if (!accepted) co.sanaa.agent.core.PublicationDeviceGate(context).blocker()?.let { return reject(it) }
            if (accepted || actions.snapshot().packageName != PACKAGE || !co.sanaa.agent.core.OwnerPower(context).isOn()) return@repeat
            // Current YouTube exposes a stable button ID even when its semantic label
            // arrives late or is clipped below the accessibility viewport.
            accepted = actions.clickViewId("$PACKAGE:id/upload_bottom_button") ||
                actions.clickExactLabel("Upload Short") || ocr.tap(PACKAGE,"Upload Short")
            if (!accepted) delay(500)
        }
        co.sanaa.agent.core.AgentRuntime.get(context).memory.recordSelectorOutcome(PACKAGE,"shorts_upload_short",
            "semantic_or_local_text:Upload Short",accepted,
            if(accepted) "Upload control accepted tap" else "Upload control not found or not clickable")
        if(!accepted) return reject(ShortsDispatchGuards.UPLOAD_CONTROL)
        return true
    }
    /** Privacy-safe rejection: a bounded reason code only, never screen content. */
    private suspend fun reject(reason: String): Boolean {
        lastStage="dispatch:$reason"
        actions.captureScreenshot("youtube_dispatch_$reason")
        co.sanaa.agent.core.EvaluationJournal(context).record("youtube_dispatch_rejection",
            fields=org.json.JSONObject().put("reason",reason).put("stage",lastStage))
        return false
    }
    suspend fun discardPreparation(): Boolean {
        if(!ownsPreparation)return actions.snapshot().packageName==PACKAGE &&
            ShortsPreparationStartPolicy.safe(labels(),fields().size)
        repeat(6) {
            if(!co.sanaa.agent.core.OwnerPower(context).isOn() ||
                co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive())return false
            if(actions.snapshot().packageName!=PACKAGE) return false
            val text=labels()
            if ("Delete edits?" in text && "Continue" in text) {
                if(!tap("Continue")) return false
            } else if(text.any { it.equals("Discard",true) }) {
                if(!tap("Discard")) return false
            } else if(text.any { it in setOf("Add details","Add sound","Next","Exit editor") }) {
                if(!actions.clickExactLabel("Exit editor","Navigate up","Back")) {
                    if(!actions.globalBack()) return false
                }
            } else {
                val idle=ShortsPreparationStartPolicy.safe(text,fields().size)
                if(idle)ownsPreparation=false
                return idle
            }
            delay(700)
        }
        return false
    }
    suspend fun verify(title: String, channel: String): VerificationEvidence {
        if(!policyReady()) return VerificationEvidence(false,0.0,PACKAGE,null,System.currentTimeMillis(),"POLICY_STATE_DETECTED_OR_UNKNOWN")
        val visibility=co.sanaa.agent.core.shorts.ShortsSettings(context).visibility
        val budget=UiProgressBudget(if(actions.extraObservation("shorts_upload")) 60_000 else 45_000,180_000)
        var openedYou=false
        var openedLatest=false
        var ownUploadsAttempts=0
        var returnedOwnGallery=false
        var openedOwnChannel=false
        var observedChannel=""
        var observedChannelAt=0L
        val publicationProof=ShortsPublicationProof(title,channel,visibility)
        val rowProof=ShortsUploadRowProof(title,channel,visibility)
        var ownVideos=false
        var progressCaptured=false
        stage("receipt")
        var lastForegroundAt=android.os.SystemClock.elapsedRealtime()
        while(!budget.expired()) {
            if(!policyReady()) return VerificationEvidence(false,0.0,PACKAGE,null,System.currentTimeMillis(),"POLICY_STATE_DETECTED_OR_UNKNOWN")
            if (!co.sanaa.agent.core.OwnerPower(context).isOn() ||
                co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive()) break
            if(actions.snapshot().packageName!=PACKAGE) {
                // Upload can briefly replace the application root. Wait for the
                // existing upload view; never tap Upload again or reopen an editor.
                if(android.os.SystemClock.elapsedRealtime()-lastForegroundAt>=10_000L) break
                delay(250)
                continue
            }
            lastForegroundAt=android.os.SystemClock.elapsedRealtime()
            val text=labels()
            budget.progress(text.firstOrNull { it.matches(Regex(".*\\b[0-9]{1,3}%.*")) })
            // Metadata on an older same-headline video cannot prove this upload.
            // Only a fresh, matching upload-progress -> completed transition qualifies.
            if(publicationProof.observe(text))
                return VerificationEvidence(true,0.9,PACKAGE,"own_channel_upload_transition_completed",System.currentTimeMillis())
            val row = if (ownVideos && text.any { it.equals("Your videos",true) }) uploadRow(title) else null
            val matched = rowProof.observe(text, row)
            co.sanaa.agent.core.EvaluationJournal(context).record("youtube_receipt_observation", fields=org.json.JSONObject()
                .put("own_videos",ownVideos).put("matching_row",row!=null)
                .put("progress_observed",rowProof.progressObserved).put("verified",matched))
            if (rowProof.progressObserved && !progressCaptured) {
                progressCaptured=true; actions.captureScreenshot("youtube_matching_upload_progress")
            }
            if(matched) return VerificationEvidence(true,0.9,PACKAGE,"own_channel_matching_row_upload_completed",System.currentTimeMillis())
            if (!returnedOwnGallery && fields().isEmpty() &&
                ShortsReceiptNavigationPolicy.canLeaveOwnGallery(text, channel)) {
                // Mark attempted before tapping, so an unchanged gallery cannot
                // trigger repeated navigation. Re-read the native control only;
                // OCR alone cannot authorize this gallery escape.
                returnedOwnGallery=true
                val root=actions.foregroundRoot()
                if(root?.packageName?.toString()==PACKAGE &&
                    ShortsReceiptNavigationPolicy.canLeaveOwnGallery(actions.snapshot().visibleText
                        .flatMap { it.lines() }.map(String::trim).filter(String::isNotBlank), channel) &&
                    !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() &&
                    co.sanaa.agent.core.OwnerPower(context).isOn() && actions.clickExactLabel("Navigate up")) {
                    ownVideos=false
                    observedChannel=channel
                    observedChannelAt=System.currentTimeMillis()
                    rowProof.anchorOwnChannel(channel)
                    openedYou=false
                    openedLatest=false
                    budget.progress("own_gallery_to_library")
                    delay(500)
                    continue
                }
            }
            val nativeLabels=actions.snapshot().visibleText.flatMap { it.lines() }
                .map(String::trim).filter(String::isNotBlank)
            val currentOwnLibrary=ShortsReceiptNavigationPolicy.currentOwnLibrary(nativeLabels,channel)
            if (!openedLatest && (currentOwnLibrary ||
                ShortsReceiptNavigationPolicy.canOpenOwnUploads(text,channel,observedChannel,observedChannelAt,System.currentTimeMillis()))) {
                val before=actions.snapshot().signature
                ownUploadsAttempts++
                val clicked=actions.clickExactLabel("Your videos")
                val transitioned=clicked && actions.waitForScreenChange(before,4_000)
                co.sanaa.agent.core.EvaluationJournal(context).record("youtube_own_uploads_navigation",
                    fields=org.json.JSONObject().put("current_native_channel",currentOwnLibrary)
                        .put("click_acknowledged",clicked).put("transition_observed",transitioned)
                        .put("attempt",ownUploadsAttempts).put("publication_attempted",false))
                if (transitioned) {
                    openedLatest=true;ownVideos=true;rowProof.anchorOwnChannel(channel)
                    budget.progress("your_videos");delay(500);continue
                }
                // An accepted click alone is not arrival. Retry this read-only
                // navigation at most once; never repeat an upload or edit a draft.
                if(ownUploadsAttempts>=2)break
                delay(500);continue
            }
            if(!openedOwnChannel && ShortsReceiptNavigationPolicy.ownLibrary(text)) {
                openedOwnChannel=true
                if(actions.clickExactLabel("View channel")) { budget.progress("own_channel_identity");delay(700);continue }
            }
            if (!openedYou && "You" in text) {
                if (actions.clickExactLabel("You")) { openedYou=true;budget.progress("you");delay(1000);continue }
            }
            delay(1500)
        }
        actions.captureScreenshot("youtube_receipt_unconfirmed")
        stage("receipt_unconfirmed")
        return VerificationEvidence.impossible("YouTube publication remains unproven; review without reuploading")
    }
    /** Associate progress and completion with one visible upload row, never a
     * whole list containing another video's status. No resource-ID guessing. */
    private fun uploadRow(title: String): List<String>? {
        val root = actions.foregroundRoot() ?: return null
        if(root.packageName?.toString()!=PACKAGE) return null
        fun nodes(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> =
            (if(node.isVisibleToUser) listOf(node) else emptyList()) +
                (0 until node.childCount).flatMap { node.getChild(it)?.let(::nodes).orEmpty() }
        fun labels(values: List<AccessibilityNodeInfo>) = values.flatMap {
            listOfNotNull(it.text?.toString(),it.contentDescription?.toString())
        }.flatMap { it.lines() }.map(String::trim).filter(String::isNotBlank).distinct()
        val titles=nodes(root).filter { it.text?.toString()?.trim()==title.take(100) }
        val node=titles.singleOrNull() ?: return null
        val titleId=node.viewIdResourceName?.takeIf(String::isNotBlank) ?: return null
        val window=android.graphics.Rect().also(root::getBoundsInScreen)
        var parent=node.parent
        repeat(4) {
            val current=parent ?: return null
            val descendants=nodes(current)
            // Multiple same-title rows cannot borrow each other's status.
            if(descendants.count { it.text?.toString()?.trim()==title.take(100) }!=1) return null
            val row=labels(descendants)
            val bounds=android.graphics.Rect().also(current::getBoundsInScreen)
            if(bounds.height() in 1..(window.height()/3) && window.contains(bounds) &&
                descendants.count { it.viewIdResourceName==titleId }==1 &&
                ShortsUploadRowProof.hasUploadState(row)) return row
            parent=current.parent
        }
        return null
    }

    companion object { const val PACKAGE="com.google.android.youtube" }

    private fun audienceMatches(text: List<String>, madeForKids: Boolean): Boolean =
        ShortsDispatchGuards.audienceMatches(text, madeForKids)
}
