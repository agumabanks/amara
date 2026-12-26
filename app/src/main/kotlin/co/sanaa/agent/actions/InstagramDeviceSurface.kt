package co.sanaa.agent.actions
import android.content.Context
import android.content.Intent
import android.content.ClipData
import android.os.Bundle
import androidx.core.content.FileProvider
import co.sanaa.agent.services.AccessibilityAgentService
import co.sanaa.agent.core.*
import kotlinx.coroutines.delay
import java.io.File
internal class InstagramDeviceSurface(private val context:Context,private val actions:AccessibilityActions) {
    var lastStage="profile"
        private set
    private fun stage(value:String) {
        lastStage=value
        co.sanaa.agent.core.EvaluationJournal(context).record("instagram_preparation_stage",
            fields=org.json.JSONObject().put("stage",value).put("publication_attempted",false))
    }
    private suspend fun rejected(reason:String):Boolean {
        stage(reason);actions.captureScreenshot("instagram_"+reason);return false
    }
    private fun captionFields():List<android.view.accessibility.AccessibilityNodeInfo> {
        val root=root() ?: return emptyList()
        fun collect(n:android.view.accessibility.AccessibilityNodeInfo):List<android.view.accessibility.AccessibilityNodeInfo> =
            (if(n.isVisibleToUser && n.isEditable)listOf(n) else emptyList())+
                (0 until n.childCount).flatMap { n.getChild(it)?.let(::collect).orEmpty() }
        return collect(root)
    }
    private suspend fun tap(label:String):Boolean = actions.clickExactLabel(label) || ocr.tap(PACKAGE,label)
    /** Select only the exact observed Instagram destination in Android's resolver. */
    private fun selectImportDestination(reel:Boolean,confirmOnly:Boolean=false):Boolean {
        val root=actions.foregroundRoot() ?: return false
        if(!InstagramChooserPolicy.resolver(root.packageName?.toString().orEmpty()))return false
        fun text(n:android.view.accessibility.AccessibilityNodeInfo):List<String> =
            listOf(n.text?.toString().orEmpty(),n.contentDescription?.toString().orEmpty())+
                (0 until n.childCount).flatMap { n.getChild(it)?.let(::text).orEmpty() }
        val candidates=mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
        fun visit(n:android.view.accessibility.AccessibilityNodeInfo) {
            if(n.isVisibleToUser && n.isEnabled && n.isClickable &&
                InstagramChooserPolicy.destination(text(n),reel))candidates+=n
            for(i in 0 until n.childCount)n.getChild(i)?.let(::visit)
        }
        visit(root)
        // Nested containers can both be clickable: use the smallest exact row,
        // never a larger dialog containing several destinations.
        val rows=candidates.filter { n -> candidates.none { other ->
            if(other==n)false else {
                var parent=other.parent;var child=false
                while(parent!=null) { if(parent==n) { child=true;break };parent=parent.parent }
                child
            }
        } }
        val row=rows.singleOrNull()
        if(!confirmOnly && row!=null)return row.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
        // A single resolver tap can select a row before Android asks confirmation.
        // Never persist a default with Always.
        if(!confirmOnly)return false
        val once=root.findAccessibilityNodeInfosByText("Just once").filter {
            it.isVisibleToUser && it.isEnabled && it.text?.toString()=="Just once"
        }.singleOrNull() ?: return false
        return once.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
    }
    private var preparedAccount=""
    private var preparedCaption=""
    private val ocr=LocalScreenText(actions)
    private suspend fun labels()=(actions.snapshot().visibleText+ocr.read(PACKAGE).map { it.text }).flatMap { it.lines() }.map(String::trim).filter(String::isNotBlank).distinct()
    private fun root():android.view.accessibility.AccessibilityNodeInfo? =
        actions.foregroundRoot()?.takeIf { it.packageName?.toString()==PACKAGE }
    /** Keep each read-only node's whole caption; navigation labels are line-split. */
    private fun publishedCaptionMatches(caption:String):Boolean {
        val current=root() ?: return false
        val nodes=mutableListOf<InstagramPublicationCaptionPolicy.Node>()
        fun visit(n:android.view.accessibility.AccessibilityNodeInfo) {
            nodes+=InstagramPublicationCaptionPolicy.Node(n.text?.toString(),n.contentDescription?.toString(),
                n.isVisibleToUser,n.isEditable)
            for(i in 0 until n.childCount)n.getChild(i)?.let(::visit)
        }
        visit(current)
        return InstagramPublicationCaptionPolicy.exact(nodes,caption)
    }
    private fun refresh() { AccessibilityAgentService.instance?.refreshScreenObservation() }
    private var verifiedProfileAccount=""
    private var verifiedProfileAt=0L
    private var preparedWindow=-1
    private var shareAcceptedAt=0L
    private fun headerAccounts(root:android.view.accessibility.AccessibilityNodeInfo):List<String> =
        listOf("$PACKAGE:id/action_bar_title","$PACKAGE:id/profile_header_username","$PACKAGE:id/row_profile_header_username")
            .flatMap { root.findAccessibilityNodeInfosByViewId(it) }.filter { it.isVisibleToUser }
            .map { it.text?.toString().orEmpty().trim().removePrefix("@") }
            .filter { co.sanaa.agent.core.instagram.InstagramSettings.validAccount(it) }.distinct()
    /** Save only a caption joined to a completed Amara job and verified public source.
     * This preserves local edits; it never taps Share, Retry, Discard or edits a receipt. */
    private suspend fun preserveKnownEditor(account:String,text:List<String>):Boolean {
        val current=root() ?: return false
        val field=captionFields().singleOrNull() ?: return false
        val caption=field.text?.toString().orEmpty()
        if(!InstagramEditorPolicy.captionEditor(text,caption,caption) ||
            PostingAccountWarning.reason(text)!=null ||
            text.any { it in setOf("Switch accounts","Switch account","Choose account","Account switcher") } ||
            headerAccounts(current).any { !it.equals(account,true) })return false
        val scope=TerminalShopIdentity.observedScopeHint(context) ?: return false
        val runtime=AgentRuntime.get(context)
        val records=runtime.memory.allSideEffectTransactions()
        val known=runtime.workQueue.readableDatabase.rawQuery(
            "SELECT dedupe_key,status,payload,created_at FROM work_items WHERE kind='INSTAGRAM_PUBLISH' AND status='COMPLETED'",null).use { c ->
            var match=false
            while(c.moveToNext() && !match) {
                val payload=runCatching { org.json.JSONObject(c.getString(2)) }.getOrNull() ?: continue
                val base=co.sanaa.agent.core.instagram.InstagramCrossPostPolicy.key(account,scope,
                    co.sanaa.agent.core.instagram.InstagramCrossPostPolicy.contentIdentity(payload))
                val prior=records.filter { it.idempotencyKey==base || it.idempotencyKey.startsWith("$base:preparation:") }
                val source=runtime.memory.findSideEffectTransaction(payload.optString("source_post_key"))
                val sourceVerified=source?.state==SideEffectState.VERIFIED &&
                    source.capability==payload.optString("source_capability") &&
                    source.capability in setOf(CapabilityIds.POST_TIKTOK,CapabilityIds.POST_WHATSAPP_MEDIA_STATUS)
                match=co.sanaa.agent.core.instagram.InstagramEditorRecoveryHistory.matches(
                    account,scope,caption,c.getString(0),c.getString(1),payload,prior.firstOrNull(),
                    System.currentTimeMillis(),sourceVerified,c.getLong(3)) && prior.all {
                        it.state in setOf(SideEffectState.UNCERTAIN,SideEffectState.VERIFIED)
                    }
            }
            match
        }
        if(!known || !OwnerPower(context).isOn() || DeviceActivityMonitor.isUserLikelyActive())return false
        val fresh=root() ?: return false
        if(fresh.windowId!=current.windowId || captionFields().singleOrNull()?.text?.toString()!=caption)return false
        val save=fresh.findAccessibilityNodeInfosByViewId("$PACKAGE:id/save_draft_button").filter {
            it.isVisibleToUser && it.isEnabled && it.isClickable && !it.isEditable &&
                listOf(it.text?.toString(),it.contentDescription?.toString()).any { value -> value=="Save draft" }
        }.singleOrNull() ?: return false
        if(!save.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))return false
        co.sanaa.agent.core.EvaluationJournal(context).record("instagram_editor_preserved",fields=org.json.JSONObject()
            .put("exact_generated_caption",true).put("verified_public_source",true)
            .put("publication_attempted",false).put("receipts_preserved",true))
        delay(600);refresh()
        return true
    }
    private fun openProfileApplication():Boolean {
        if(!OwnerPower(context).isOn() || DeviceActivityMonitor.isUserLikelyActive())return false
        val declared=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(PACKAGE)
        val candidates=context.packageManager.queryIntentActivities(declared,0).map { resolved ->
            InstagramMainLaunchPolicy.Candidate(resolved.activityInfo.packageName,resolved.activityInfo.name,
                resolved.activityInfo.enabled && resolved.activityInfo.applicationInfo.enabled,resolved.activityInfo.exported)
        }
        val target=InstagramMainLaunchPolicy.choose(candidates) ?: return actions.openAppByName("instagram")
        // Bring the installed main task forward without RESET_TASK/CLEAR_TASK.
        // The abandoned share editor remains retained in Instagram; no media is deleted.
        return runCatching {
            (AccessibilityAgentService.instance ?: context).startActivity(Intent().setComponent(
                android.content.ComponentName(target.packageName,target.activity)).addFlags(InstagramMainLaunchPolicy.flags))
            co.sanaa.agent.core.EvaluationJournal(context).record("instagram_main_navigation",fields=org.json.JSONObject()
                .put("installed_main_entry",true).put("publication_attempted",false).put("task_data_retained",true))
            true
        }.getOrDefault(false)
    }
    // The tablet sometimes renders just the left navigation. Never navigate
    // away from an editor, dialog, scroller, warning or populated content.
    private fun blankTabletTab(window:android.view.accessibility.AccessibilityNodeInfo):String? {
        if(window.packageName?.toString()!=PACKAGE)return null
        val nodes=mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
        fun collect(node:android.view.accessibility.AccessibilityNodeInfo,depth:Int):Boolean {
            if(depth>32 || nodes.size>=64 || node.windowId!=window.windowId)return false
            if(node.isVisibleToUser) {
                if(node.packageName?.toString()!=PACKAGE || node.isEditable || node.isScrollable ||
                    !node.text.isNullOrBlank() || node.className?.toString()?.endsWith("Dialog")==true)return false
                nodes+=node
            }
            for(i in 0 until node.childCount)if(!collect(node.getChild(i) ?: return false,depth+1))return false
            return true
        }
        if(!collect(window,0))return null
        fun unique(id:String)=nodes.singleOrNull { it.viewIdResourceName=="$PACKAGE:id/$id" }
        unique("ls_nav_bar") ?: return null
        val home=unique("feed_tab") ?: return null
        val profile=unique("profile_tab") ?: return null
        val selected=listOf(home,profile).singleOrNull { it.isSelected && it.isEnabled && it.isClickable }
        return selected?.viewIdResourceName?.substringAfterLast('/')
    }

    private fun reopenInstagram(window:Int,tab:String,account:String):Boolean {
        val current=root() ?: return false
        if(current.windowId!=window || blankTabletTab(current)!=tab ||
            !OwnerPower(context).isOn() || DeviceActivityMonitor.isUserLikelyActive())return false
        val url=InstagramMainLaunchPolicy.profileUrl(account) ?: return false
        val route=Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url))
            .setPackage(PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            (AccessibilityAgentService.instance ?: context).startActivity(route)
            true
        }.getOrDefault(false)
    }

    suspend fun detectAccount():String? {
        verifiedProfileAccount="";verifiedProfileAt=0L
        if(!openProfileApplication())return null
        if(actions.waitForForegroundPackage(PACKAGE,30_000)==null)return null
        var deadline=android.os.SystemClock.elapsedRealtime()+20_000L
        var recoveryAccount:String?=null
        val blank=InstagramBlankNavigation()
        var profileRequested=false
        var preservedEditors=0
        while(android.os.SystemClock.elapsedRealtime()<deadline) {
            if(!OwnerPower(context).isOn() || DeviceActivityMonitor.isUserLikelyActive())return null
            refresh()
            // The profile route can keep its own activity. Only read it while
            // settling, without tapping tabs or navigating through an editor.
            if(recoveryAccount!=null) {
                val current=root() ?: return null
                val visible=actions.snapshot().visibleText
                if(PostingAccountWarning.reason(visible)!=null ||
                    ProtectedScreenClassifier.classify(visible)!=null || captionFields().isNotEmpty())return null
                val header=headerAccounts(current).singleOrNull()
                val controls=visible.any { it in setOf("Edit profile","Professional dashboard","Share profile","Your dashboard") }
                if(controls && header!=null) {
                    if(!recoveryAccount.equals(header,true) || current.windowId!=root()?.windowId ||
                        !OwnerPower(context).isOn() || DeviceActivityMonitor.isUserLikelyActive())return null
                    verifiedProfileAccount=header
                    verifiedProfileAt=android.os.SystemClock.elapsedRealtime()
                    stage("blank_profile_verified")
                    return header
                }
                delay(500)
                continue
            }
            val text=labels()
            if(PostingAccountWarning.reason(text)!=null)return null
            if(preservedEditors<3 && preserveKnownEditor(
                    co.sanaa.agent.core.instagram.InstagramSettings(context).account,text)) {
                preservedEditors++;profileRequested=false;continue
            }
            val root=root()
            val controls=text.any { it in setOf("Edit profile","Professional dashboard","Share profile","Your dashboard") }
            val account=if(controls && root!=null)headerAccounts(root).singleOrNull() else null
            if(account!=null) {
                verifiedProfileAccount=account;verifiedProfileAt=android.os.SystemClock.elapsedRealtime()
                co.sanaa.agent.core.EvaluationJournal(context).record("instagram_account_detection",fields=org.json.JSONObject()
                    .put("owner_controls",true).put("unique_header_account",true).put("publication_attempted",false))
                return account
            }
            val tab=root?.let(::blankTabletTab)
            if(blank.observe(android.os.SystemClock.elapsedRealtime(),root?.windowId ?: -1,tab)) {
                val expected=co.sanaa.agent.core.instagram.InstagramSettings(context).account
                if(root==null || tab==null || !reopenInstagram(root.windowId,tab,expected))return null
                stage("blank_profile_requested")
                recoveryAccount=expected
                deadline=android.os.SystemClock.elapsedRealtime()+20_000L
                delay(1200)
                continue
            }
            if(!profileRequested)profileRequested=actions.clickExactLabel("Profile","Profile tab","Your profile") ||
                actions.clickViewId("$PACKAGE:id/profile_tab")
            delay(300)
        }
        return null
    }
    suspend fun profile(account:String):Boolean = detectAccount()?.equals(account,true)==true
    suspend fun prepare(file:File,caption:String,account:String,reel:Boolean):Boolean {
        prepared=null;preparedAccount="";preparedCaption="";preparedWindow=-1;shareAcceptedAt=0L
        stage("profile")
        if(!profile(account))return rejected("profile_unconfirmed")
        stage("share_import")
        val uri=FileProvider.getUriForFile(context,"${context.packageName}.files",file)
        val share=Intent(Intent.ACTION_SEND).apply {
            setPackage(PACKAGE);type=if(reel)"video/mp4" else "image/jpeg"
            putExtra(Intent.EXTRA_STREAM,uri);putExtra(Intent.EXTRA_TEXT,caption)
            clipData=ClipData.newRawUri("Verified public ad",uri)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val targets=context.packageManager.queryIntentActivities(share,android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            .map { resolved -> InstagramShareTargetPolicy.Candidate(resolved.activityInfo.packageName,
                resolved.activityInfo.name,resolved.activityInfo.loadLabel(context.packageManager).toString(),
                resolved.activityInfo.enabled && resolved.activityInfo.applicationInfo.enabled,resolved.activityInfo.exported) }
        val target=InstagramShareTargetPolicy.choose(targets,reel)
        if(target!=null)share.component=android.content.ComponentName(target.packageName,target.activity)
        co.sanaa.agent.core.EvaluationJournal(context).record("instagram_share_target_resolution",fields=org.json.JSONObject()
            .put("desired",if(reel)"reel" else "feed").put("installed_handlers",targets.size)
            .put("explicit_target",target!=null).put("publication_attempted",false))
        context.startActivity(share)
        // Instagram's share editor can expose pixels/fields while its accessible
        // labels are empty. Observe the exact package and its own local text rather
        // than relying on the general semantic-only foreground readiness helper.
        val importDeadline=android.os.SystemClock.elapsedRealtime()+30_000L
        var importReady=false
        var destinationSelected=false
        while(android.os.SystemClock.elapsedRealtime()<importDeadline) {
            refresh()
            val foreground=actions.foregroundRoot()?.packageName?.toString().orEmpty()
            if(InstagramChooserPolicy.resolver(foreground)) {
                if(!destinationSelected && selectImportDestination(reel)) {
                    destinationSelected=true;stage("android_destination_selected")
                } else if(destinationSelected)selectImportDestination(reel,confirmOnly=true)
                delay(300);continue
            }
            val importText=labels()
            if(InstagramImportPolicy.ready(actions.snapshot().packageName,root()!=null,importText,
                    captionFields().singleOrNull()?.text?.toString(),caption,reel)) {
                importReady=true;break
            }
            delay(300)
        }
        if(!importReady)return rejected("import_foreground_unavailable")
        stage("editor")
        val budget=UiProgressBudget(30_000,120_000)
        while(!budget.expired()) {
            refresh();val text=labels()
            // Sharing and editor transitions can briefly replace the application
            // root. Keep waiting within the existing absolute budget; do not treat
            // an unfinished transition as a permanently unsupported editor.
            if(actions.snapshot().packageName!=PACKAGE) { delay(300);continue }
            if(PostingAccountWarning.reason(text)!=null)return rejected("editor_account_warning")
            val fields=captionFields()
            val input=fields.singleOrNull()
            // Android's share intent can prefill the caption, replacing its hint.
            // Require an observed publication editor and a unique caption field;
            // never infer a caption control from an arbitrary search box.
            if(InstagramEditorPolicy.captionEditor(text,input?.text?.toString(),caption)) {
                stage("caption")
                if(input==null)return rejected("caption_field_ambiguous")
                if(input.text?.toString()!=caption && !input.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {
                    putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,caption)
                }))return rejected("caption_input_rejected")
                delay(300);refresh()
                if(captionFields().singleOrNull()?.text?.toString()!=caption)return rejected("caption_readback_failed")
                preparedAccount=account;preparedCaption=caption
                preparedWindow=root()?.windowId ?: return rejected("editor_window_unavailable")
                prepared = this
                stage("prepared")
                return true
            }
            val next=InstagramEditorPolicy.next(text,reel)
            if(next!=null && tap(next)) {
                stage("navigate_"+next.lowercase().replace(" ","_"))
                budget.progress(text.joinToString("|").take(500))
            }
            delay(500)
        }
        return rejected("editor_unconfirmed")
    }
    /** Called only from the universal transaction's private dispatch wrapper. */
    suspend fun dispatch(account:String,caption:String):Boolean {
        refresh();val text=labels();val settings=co.sanaa.agent.core.instagram.InstagramSettings(context)
        if(!settings.enabled || settings.account!=account || preparedAccount!=account || preparedCaption!=caption ||
            actions.snapshot().packageName!=PACKAGE || !OwnerPower(context).isOn() ||
            !DeviceAvailabilityGuard.checkOrWake(context).available || PublicationDeviceGate(context).blocker()!=null ||
            PostingAccountWarning.reason(text)!=null || !InstagramEditorPolicy.exactCaption(captionFields().map { it.text?.toString().orEmpty() },caption) ||
            !InstagramAccountBindingPolicy.matches(account,verifiedProfileAccount,
                android.os.SystemClock.elapsedRealtime()-verifiedProfileAt,preparedWindow,root()?.windowId ?: -1,
                headerAccounts(root() ?: return false),text.any { it in setOf("Switch accounts","Switch account","Choose account","Account switcher") })) {
            stage("dispatch_binding_or_editor_changed");actions.captureScreenshot("instagram_dispatch_binding_rejected");return false
        }
        stage("dispatch_ready")
        val accepted=actions.clickExactLabel("Share")
        if(accepted)shareAcceptedAt=android.os.SystemClock.elapsedRealtime()
        return accepted
    }
    /** Only this instance's unchanged generated editor may be closed before publish. */
    suspend fun discardUnpublishedPreparation():Boolean {
        if(!OwnerPower(context).isOn() || DeviceActivityMonitor.isUserLikelyActive())return false
        refresh();val text=labels()
        if(root()?.windowId!=preparedWindow || !InstagramEditorPolicy.captionEditor(text,
                captionFields().singleOrNull()?.text?.toString(),preparedCaption) ||
            !InstagramEditorPolicy.exactCaption(captionFields().map { it.text?.toString().orEmpty() },preparedCaption))return false
        if(!actions.clickExactLabel("Navigate up","Back") && !actions.globalBack())return false
        repeat(3) {
            delay(400);refresh()
            if(actions.snapshot().packageName!=PACKAGE)return true
            val labels=labels()
            if(labels.any { it in setOf("Discard reel?","Discard edits?","Discard changes?","Save draft?") } && "Discard" in labels) {
                if(!actions.clickExactLabel("Discard"))return false
            } else if(labels.none { it in setOf("New reel","New post","Write a caption","Add a caption") })return true
            else return false
        }
        return false
    }
    private fun expandOwnPublishedCaption(account:String,caption:String,text:List<String>):Boolean {
        val root=root() ?: return false
        if(text.none { it.removePrefix("@").equals(account,true) } ||
            text.none { it in setOf("View insights","Boost reel","Boost post") } || captionFields().isNotEmpty())return false
        val prefix=co.sanaa.agent.core.ContentHashing.normalize(caption.lineSequence().firstOrNull().orEmpty()).take(45)
        if(prefix.length<15)return false
        val candidates=mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
        fun visit(n:android.view.accessibility.AccessibilityNodeInfo) {
            val observed=listOf(n.text?.toString().orEmpty(),n.contentDescription?.toString().orEmpty())
            if(n.isVisibleToUser && n.isEnabled && n.isClickable && !n.isEditable && observed.any {
                co.sanaa.agent.core.ContentHashing.normalize(it).startsWith(prefix) && (it.contains("…") || it.contains("..."))
            })candidates+=n
            for(i in 0 until n.childCount)n.getChild(i)?.let(::visit)
        }
        visit(root)
        return candidates.singleOrNull()?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)==true
    }
    suspend fun verify(account:String,caption:String):VerificationEvidence {
        val budget=UiProgressBudget(if(actions.extraObservation("instagram_upload")) 45_000 else 30_000,120_000)
        var lastForegroundAt=android.os.SystemClock.elapsedRealtime()
        var uploadProgressObserved=false
        var expandedCaption=false
        while(!budget.expired()) {
            if(!OwnerPower(context).isOn() || DeviceActivityMonitor.isUserLikelyActive())break
            refresh()
            val foreground=actions.snapshot().packageName
            if(foreground!=PACKAGE) {
                if(foreground !in setOf("","android","co.sanaa.agent") ||
                    android.os.SystemClock.elapsedRealtime()-lastForegroundAt>6_000L)break
                delay(300);continue
            }
            lastForegroundAt=android.os.SystemClock.elapsedRealtime()
            val text=labels()
            if(PostingAccountWarning.reason(text)!=null)break
            val uploading=InstagramReceiptPolicy.uploading(text)
            if(uploading)uploadProgressObserved=true
            val ownControls=text.any { it in setOf("View insights","Boost reel","Boost post") }
            if(!expandedCaption && uploadProgressObserved && !uploading && expandOwnPublishedCaption(account,caption,text)) {
                expandedCaption=true;delay(400);continue
            }
            val completion=text.any { it in setOf("Your reel has been shared","Your post has been shared","Post shared","Reel shared") }
            val exactCaption=publishedCaptionMatches(caption)
            val exactAccount=text.any { it.removePrefix("@").equals(account,true) }
            val editor=captionFields().any { it.text?.toString()==caption }
            val afterDispatch=shareAcceptedAt>0 && android.os.SystemClock.elapsedRealtime()-shareAcceptedAt in 0L..120_000L
            co.sanaa.agent.core.EvaluationJournal(context).record("instagram_receipt_observation",fields=org.json.JSONObject()
                .put("completion",completion).put("exact_caption",exactCaption).put("exact_account",exactAccount)
                .put("editor_visible",editor).put("after_dispatch",afterDispatch)
                .put("current_upload_progress",uploadProgressObserved).put("own_published_controls",ownControls)
                .put("unscoped_failure_row",text.any { it in setOf("Not posted yet. Try again.","Couldn't upload. Try again.") }))
            if(InstagramReceiptPolicy.verified(completion,exactCaption,exactAccount,editor,afterDispatch,uploadProgressObserved,ownControls,uploading))
                return VerificationEvidence(true,0.9,PACKAGE,"fresh_matching_instagram_publication",System.currentTimeMillis())
            budget.progress(text.firstOrNull { it.matches(Regex(".*[0-9]{1,3}%.*")) });delay(600)
        }
        if(OwnerPower(context).isOn() && !DeviceActivityMonitor.isUserLikelyActive() &&
            actions.snapshot().packageName==PACKAGE) actions.captureScreenshot("instagram_receipt_unconfirmed")
        return VerificationEvidence.impossible("Instagram may have published; match the configured account and saved content before retrying")
    }
    companion object { const val PACKAGE="com.instagram.android"
        @Volatile private var prepared:InstagramDeviceSurface?=null
        suspend fun dispatchPrepared(account:String,caption:String):Boolean {
            val surface=prepared ?: return false
            prepared=null
            return surface.dispatch(account,caption)
        }
    }
}
