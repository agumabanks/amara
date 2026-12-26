package co.sanaa.agent.actions

import android.graphics.Rect
import android.graphics.Path
import android.accessibilityservice.GestureDescription
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import co.sanaa.agent.core.*
import co.sanaa.agent.core.social.TikTokSocialPolicy
import co.sanaa.agent.services.AccessibilityAgentService
import kotlinx.coroutines.delay
import org.json.JSONObject

/** Version-observed controls, with exact creator/caption binding before every send. */
class TikTokSocialSurface(private val actions: AccessibilityActions) {
    companion object { const val PACKAGE = "com.zhiliaoapp.musically" }
    data class Post(val creator: String, val caption: String, val comments: List<String>) {
        val key get() = ContentHashing.hash("$creator\n$caption")
        fun json() = JSONObject().put("creator",creator).put("caption",Redactor.redactForExport(caption))
            .put("comments",org.json.JSONArray(comments.map(Redactor::redactForExport)))
    }
    private fun root() = actions.foregroundRoot()?.takeIf { it.packageName?.toString()==PACKAGE }
    private fun refreshProfileTree(): Boolean {
        val service = AccessibilityAgentService.instance ?: return false
        if (!service.refreshScreenObservation()) return false
        val r = root() ?: return false
        return r.refresh()
    }
    private suspend fun revealOwnProfileHeader(): Boolean {
        val r = root() ?: return false
        val direct = freshOwnerHeader()
        val values = visible()
        if (profileNavigationHeld(values)) return false
        val window = Rect().also(r::getBoundsInScreen)
        val headers = ownerHandleIds.flatMap { r.findAccessibilityNodeInfosByViewId("$PACKAGE:id/$it") }
            .filter { it.refresh() && it.windowId == r.windowId && label(it).matches(Regex("@[A-Za-z0-9._]{2,40}")) }
            .distinct()
        val header = headers.singleOrNull() ?: return revealRecycledProfileHeader()
        val bounds = Rect().also(header::getBoundsInScreen)
        val ownerSeen = direct.second.any { label(it).equals("Business Suite", true) || label(it).equals("Edit profile", true) }
        when (TikTokProfileHeaderScroll.recovery(direct.first, headers.size == 1, header.isVisibleToUser,
                bounds.width() > 0 && bounds.bottom <= maxOf(window.top, bounds.top), ownerSeen, false,
                actions.tikTokSoundFrame(r))) {
            TikTokProfileHeaderScroll.Recovery.NONE -> return false
            TikTokProfileHeaderScroll.Recovery.PANEL -> return revealRecycledProfileHeader()
            TikTokProfileHeaderScroll.Recovery.ANCESTOR -> Unit
        }
        var ancestor = header.parent
        repeat(12) {
            val node = ancestor ?: return@repeat
            val viewport = Rect().also(node::getBoundsInScreen)
            if (node.refresh() && node.isScrollable && node.isVisibleToUser && node.isEnabled &&
                node.windowId == r.windowId && !viewport.isEmpty && window.contains(viewport)) {
                // Revalidate the selected tab and active owner immediately before
                // scrolling this exact ancestor of the off-screen account header.
                if (!freshOwnerHeader().first || !co.sanaa.agent.core.OwnerPower(
                        AccessibilityAgentService.instance?.applicationContext ?: return false).isOn()) return false
                val scrolled = node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
                recordProfileTransition("profile_header_scroll", scrolled)
                if (scrolled) return true
            }
            ancestor = node.parent
        }
        // This observed TikTok build scrolls its custom profile panel without
        // exposing ACTION_SCROLL. Bind the gesture to that exact header ancestor.
        val panel = r.findAccessibilityNodeInfosByViewId("$PACKAGE:id/v9o").singleOrNull() ?: return false
        if (!panel.refresh() || !panel.isVisibleToUser || !panel.isEnabled || panel.windowId != r.windowId) return false
        var parent = header.parent
        var belongs = false
        repeat(12) { val current = parent; if (current != null) { if (current == panel) belongs = true; parent = current.parent } }
        if (!belongs) return false
        val tab = profileTab(visible()) ?: return false
        if (!tab.refresh() || !tab.isSelected) return false
        val panelBounds = Rect().also(panel::getBoundsInScreen)
        val tabBounds = Rect().also(tab::getBoundsInScreen)
        val geometry = TikTokProfileHeaderScroll.gesture(
            TikTokProfileHeaderScroll.Bounds(panelBounds.left,panelBounds.top,panelBounds.right,panelBounds.bottom),
            TikTokProfileHeaderScroll.Bounds(window.left,window.top,window.right,window.bottom),tabBounds.top) ?: return false
        val path = Path().apply { moveTo(geometry.x,geometry.startY); lineTo(geometry.x,geometry.endY) }
        val service = AccessibilityAgentService.instance ?: return false
        val completed = kotlinx.coroutines.withTimeoutOrNull(3_000L) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                val live = root() ?: return@withContext false
                val livePanel = live.findAccessibilityNodeInfosByViewId("$PACKAGE:id/v9o").singleOrNull() ?: return@withContext false
                if (!co.sanaa.agent.core.OwnerPower(service.applicationContext).isOn() || live.windowId != r.windowId ||
                    !freshOwnerHeader().first || !livePanel.refresh() || !livePanel.isVisibleToUser ||
                    Rect().also(livePanel::getBoundsInScreen) != panelBounds || profileNavigationHeld(visible())) return@withContext false
                kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { continuation ->
                    val accepted = service.dispatchGesture(GestureDescription.Builder().addStroke(
                        GestureDescription.StrokeDescription(path,0,500L)).build(),
                        object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                            override fun onCompleted(gestureDescription: GestureDescription?) {
                                if (continuation.isActive) continuation.resumeWith(Result.success(true))
                            }
                            override fun onCancelled(gestureDescription: GestureDescription?) {
                                if (continuation.isActive) continuation.resumeWith(Result.success(false))
                            }
                        },android.os.Handler(android.os.Looper.getMainLooper()))
                    if (!accepted && continuation.isActive) continuation.resumeWith(Result.success(false))
                }
            }
        } == true
        recordProfileTransition("profile_header_gesture", completed)
        return completed
    }
    private suspend fun revealRecycledProfileHeader():Boolean {
        val service=AccessibilityAgentService.instance ?: return false
        val before=root()?.let(actions::tikTokSoundFrame) ?: return false
        val swipe=TikTokProfileHeaderScroll.recycledGesture(before) ?: return false
        if(!OwnerPower(service.applicationContext).isOn() || DeviceActivityMonitor.isUserLikelyActive())return false
        val path=Path().apply { moveTo(swipe.x,swipe.startY);lineTo(swipe.x,swipe.endY) }
        val completed=kotlinx.coroutines.withTimeoutOrNull(3_000L) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                val live=root()?.let(actions::tikTokSoundFrame) ?: return@withContext false
                if(!before.sameWindow(live) || TikTokProfileHeaderScroll.recycledGesture(live)!=swipe ||
                    !OwnerPower(service.applicationContext).isOn() || DeviceActivityMonitor.isUserLikelyActive())return@withContext false
                kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { continuation ->
                    val accepted=service.dispatchGesture(GestureDescription.Builder().addStroke(
                        GestureDescription.StrokeDescription(path,0,500L)).build(),
                        object:android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                            override fun onCompleted(gestureDescription:GestureDescription?) { if(continuation.isActive)continuation.resumeWith(Result.success(true)) }
                            override fun onCancelled(gestureDescription:GestureDescription?) { if(continuation.isActive)continuation.resumeWith(Result.success(false)) }
                        },android.os.Handler(android.os.Looper.getMainLooper()))
                    if(!accepted && continuation.isActive)continuation.resumeWith(Result.success(false))
                }
            }
        }==true
        recordProfileTransition("recycled_profile_header_scroll",completed)
        return completed
    }
    private fun nodes(id: String): List<AccessibilityNodeInfo> {
        val r=root() ?: return emptyList()
        return TikTokSocialControls.ids(id).flatMap { r.findAccessibilityNodeInfosByViewId("$PACKAGE:id/$it") }.filter { it.isVisibleToUser }.distinct()
    }
    private fun all(n: AccessibilityNodeInfo): List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap { n.getChild(it)?.let(::all).orEmpty() }
    private fun visible()=root()?.let(::all).orEmpty().filter { it.isVisibleToUser }
    private fun label(n: AccessibilityNodeInfo)=n.text?.toString().orEmpty().ifBlank { n.contentDescription?.toString().orEmpty() }.trim()
    private fun tapLabel(wanted: String): Boolean {
        val candidates=visible().filter { label(it).equals(wanted,true) && !Rect().also(it::getBoundsInScreen).isEmpty }
        return candidates.firstOrNull()?.let(::tap) ?: false
    }
    private fun text(id: String) = nodes(id).map { it.text?.toString().orEmpty().trim() }.filter(String::isNotBlank).distinct()
    private val ownerHandleIds = setOf("t1b", "t2z", "t3a", "t3y", "t9q", "t6f", "t4s", "tb8", "t92", "taw", "tgm", "username")
    private fun freshOwnerHeader(): Pair<Boolean, List<AccessibilityNodeInfo>> {
        val r = root() ?: return false to emptyList()
        // A resource ID can identify Home in an earlier version. Always bind
        // the live Profile label before treating this as the selected tab.
        val tab = TikTokProfileTab.OBSERVED_IDS.flatMap { r.findAccessibilityNodeInfosByViewId(it) }
            .singleOrNull { label(it).equals("Profile",true) && it.isVisibleToUser && it.isClickable }
            ?: adaptiveNode(TikTokAdaptiveNavigation.Role.PROFILE) ?: return false to emptyList()
        val window = Rect().also(r::getBoundsInScreen)
        val bounds = Rect().also(tab::getBoundsInScreen)
        if (!tab.refresh() || !tab.isVisibleToUser || !tab.isEnabled || !tab.isClickable ||
            tab.windowId != r.windowId || bounds.isEmpty || !window.contains(bounds) || !tab.isSelected)
            return false to emptyList()
        // Android 11 can retain children from the previous TikTok fragment. Query
        // the observed header controls directly and refresh each returned node.
        val direct = (ownerHandleIds + setOf("alb", "t89")).flatMap {
            r.findAccessibilityNodeInfosByViewId("$PACKAGE:id/$it")
        } + listOf("Edit profile", "Edit", "Business Suite", "Followers", "TikTok Studio", "Profile menu").flatMap {
            r.findAccessibilityNodeInfosByText(it)
        }
        val fresh = direct.filter { it.refresh() && it.isVisibleToUser && it.windowId == r.windowId }.distinct()
        if (fresh.any { it.viewIdResourceName in ownerHandleIds.map { id -> "$PACKAGE:id/$id" } &&
                label(it).matches(Regex("@[A-Za-z0-9._]{2,40}")) }) return true to fresh
        val semanticHandle = TikTokAdaptiveNavigation.ownerHandle(actions.tikTokSoundFrame(r))?.let { expected ->
            r.findAccessibilityNodeInfosByViewId(expected.id).singleOrNull { node ->
                node.refresh() && label(node) == expected.text.ifBlank { expected.description }.trim() &&
                    node.windowId == expected.windowId && Rect().also(node::getBoundsInScreen) ==
                    Rect(expected.bounds.left,expected.bounds.top,expected.bounds.right,expected.bounds.bottom)
            }
        }
        return true to (fresh + listOfNotNull(semanticHandle)).distinct()
    }
    private fun ownerHeaderHandle(profileNodes: List<AccessibilityNodeInfo>): String? {
        val direct = freshOwnerHeader()
        if (!direct.first) return null
        val header = direct.second
        val labels = header.map(::label)
        val handles = header.filter {
            label(it).matches(Regex("@[A-Za-z0-9._]{2,40}"))
        }.map(::label)
        return co.sanaa.agent.core.social.TikTokProfileIdentity.handle(labels, handles)
    }
    private fun profileTab(values: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        val r = root() ?: return null
        val window = Rect().also(r::getBoundsInScreen)
        val direct = TikTokProfileTab.OBSERVED_IDS.flatMap { r.findAccessibilityNodeInfosByViewId(it) }
            .filter { it.refresh() }
        val candidates = (values + direct).distinct()
        val index = TikTokProfileTab.index(candidates.map { node ->
            val bounds = Rect().also(node::getBoundsInScreen)
            TikTokProfileTab.Control(node.viewIdResourceName.orEmpty(), label(node), node.isVisibleToUser,
                node.isEnabled, node.isClickable,
                node.windowId == r.windowId && !bounds.isEmpty && window.contains(bounds))
        })
        return index?.let(candidates::get)?.takeIf { it.viewIdResourceName in TikTokProfileTab.OBSERVED_IDS }
            ?: adaptiveNode(TikTokAdaptiveNavigation.Role.PROFILE)
    }
    private fun adaptiveNode(role: TikTokAdaptiveNavigation.Role, observed:TikTokSoundSelection.Frame?=null): AccessibilityNodeInfo? {
        val r = root() ?: return null
        val frame = observed ?: actions.tikTokSoundFrame(r) ?: return null
        val expected = TikTokAdaptiveNavigation.target(frame,role) ?: return null
        return r.findAccessibilityNodeInfosByViewId(expected.id).singleOrNull { node ->
            node.refresh() && node.isVisibleToUser && node.isEnabled && node.isClickable &&
                node.windowId == expected.windowId && node.packageName?.toString() == PACKAGE &&
                label(node) == expected.text.ifBlank { expected.description }.trim() &&
                Rect().also(node::getBoundsInScreen) == Rect(expected.bounds.left,expected.bounds.top,expected.bounds.right,expected.bounds.bottom)
        }
    }
    private fun tapAdaptive(role: TikTokAdaptiveNavigation.Role, observed:TikTokSoundSelection.Frame?=null): Boolean {
        val before = observed ?: root()?.let(actions::tikTokSoundFrame) ?: return false
        val expected = TikTokAdaptiveNavigation.target(before,role) ?: return false
        val target = adaptiveNode(role,before) ?: return false
        val live = root()?.let(actions::tikTokSoundFrame) ?: return false
        if (!before.sameWindow(live) || TikTokAdaptiveNavigation.target(live,role) != expected ||
            !OwnerPower(AccessibilityAgentService.instance?.applicationContext ?: return false).isOn()) return false
        val accepted = target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        AccessibilityAgentService.instance?.applicationContext?.let { context ->
            EvaluationJournal(context).record("adaptive_public_navigation", fields=JSONObject()
                .put("role",role.name).put("control",expected.id).put("click_accepted",accepted)
                .put("read_only",true).put("publication_attempted",false).put("transition_verified",false))
        }
        return accepted
    }
    private fun tapProfileGesture(node: AccessibilityNodeInfo): Boolean {
        if (node.viewIdResourceName !in TikTokProfileTab.OBSERVED_IDS) return tapAdaptive(TikTokAdaptiveNavigation.Role.PROFILE)
        if (!node.refresh()) return false
        val r = root() ?: return false
        val values = visible()
        val exact = profileTab(values) ?: return false
        if (exact != node || !node.isVisibleToUser || !node.isEnabled || !node.isClickable ||
            node.windowId != r.windowId) return false
        val bounds = Rect().also(node::getBoundsInScreen)
        val window = Rect().also(r::getBoundsInScreen)
        if (bounds.isEmpty || !window.contains(bounds)) return false
        val dispatched = actions.tapByPosition(bounds.centerX(), bounds.centerY())
        recordProfileTransition("profile_tab_gesture", dispatched)
        return dispatched
    }
    private fun tap(node: AccessibilityNodeInfo): Boolean {
        if(node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        val bounds=Rect().also(node::getBoundsInScreen);val window=root()?.let { Rect().also(it::getBoundsInScreen) } ?: return false
        return !bounds.isEmpty && window.contains(bounds) && actions.tapByPosition(bounds.centerX(),bounds.centerY())
    }
    private fun dismissObservedShareSheet(): Boolean {
        val before = root()?.let(actions::tikTokSoundFrame) ?: return false
        val close = TikTokShareSheetReturn.close(before) ?: return false
        val liveRoot = root() ?: return false
        val liveFrame = actions.tikTokSoundFrame(liveRoot) ?: return false
        if (!before.sameWindow(liveFrame) || TikTokShareSheetReturn.close(liveFrame) != close) return false
        val target = liveRoot.findAccessibilityNodeInfosByViewId(close.id).filter { it.isVisibleToUser }
            .singleOrNull() ?: return false
        val bounds = Rect().also(target::getBoundsInScreen)
        if (target.windowId != close.windowId || !target.isEnabled || !target.isClickable ||
            bounds != Rect(close.bounds.left, close.bounds.top, close.bounds.right, close.bounds.bottom) ||
            !OwnerPower(AccessibilityAgentService.instance?.applicationContext ?: return false).isOn()) return false
        return target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }
    private val profileCommentEditorIds = TikTokCommentSheetReturn.EDITOR_IDS + TikTokPhotoCommentComposer.editorIds

    private fun commentReaderNeedsRecovery(current: List<AccessibilityNodeInfo>): Boolean {
        val candidates = current.filter { it.viewIdResourceName in profileCommentEditorIds &&
            (it.viewIdResourceName != TikTokPhotoCommentComposer.PHONE_EDITOR ||
                current.any { node -> node.viewIdResourceName=="$PACKAGE:id/g3s" }) &&
            (it.viewIdResourceName != TikTokCommentSheetReturn.TABLET_EDITOR ||
                current.any { node -> node.viewIdResourceName=="$PACKAGE:id/eut" }) }
        if (candidates.isEmpty()) return false
        val node = candidates.singleOrNull() ?: return true
        // TikTok also uses lg4 for the non-interactive grid on the selected owner profile.
        // Every other shape still goes through the verified comment-reader recovery.
        return !TikTokCommentSheetReturn.isOwnerGridContainer(node.viewIdResourceName,
            node.className?.toString(), node.isClickable, current.any { it.isEditable }) ||
            ownerHeaderHandle(current) == null
    }

    private fun emptyCommentPlaceholder(root: AccessibilityNodeInfo): Boolean =
        profileCommentEditorIds.flatMap { root.findAccessibilityNodeInfosByViewId(it) }
            .filter { it.isVisibleToUser }.singleOrNull()?.let {
                it.isEditable && (it.viewIdResourceName !in setOf(TikTokCommentSheetReturn.FEED_EDITOR_ID,
                    TikTokCommentSheetReturn.TABLET_EDITOR,TikTokPhotoCommentComposer.PHONE_EDITOR) || !it.isFocused) &&
                    TikTokCommentHint.shown(it.isShowingHintText, it.hintText?.toString(), it.text?.toString())
            } == true
    private fun dismissObservedCommentSheet(): Boolean {
        val initialRoot = root() ?: return false
        val before = actions.tikTokSoundFrame(initialRoot) ?: return false
        val initialPlaceholder = emptyCommentPlaceholder(initialRoot)
        if (TikTokCommentSheetReturn.retainedDraft(before, initialPlaceholder)) {
            draftBlocker = TikTokDraftResume.COMMENT_MESSAGE
            recordProfileTransition("comment_draft_needs_owner",true)
            return false
        }
        val close = TikTokCommentSheetReturn.close(before, initialPlaceholder)
        AccessibilityAgentService.instance?.applicationContext?.let { context ->
            EvaluationJournal(context).record("tiktok_profile_comment_sheet_check", fields = JSONObject()
                .put("empty_placeholder_proven", initialPlaceholder).put("close_available", close != null)
                .put("visible_editors", before.nodes.count { it.visible && it.editable })
                .put("current_editor", before.visible("$PACKAGE:id/erj").any { it.editable })
                .put("current_headers", before.visible("$PACKAGE:id/eu5").size)
                .put("current_panels", before.visible("$PACKAGE:id/ofm").size)
                .put("current_close_controls", before.visible("$PACKAGE:id/c09").count { it.description == "Close" })
                .put("publication_attempted", false))
        }
        if (close == null) return false
        val liveRoot = root() ?: return false
        val liveFrame = actions.tikTokSoundFrame(liveRoot) ?: return false
        if (!before.sameWindow(liveFrame) || TikTokCommentSheetReturn.close(liveFrame, emptyCommentPlaceholder(liveRoot)) != close) return false
        val target = liveRoot.findAccessibilityNodeInfosByViewId(close.id).filter { it.isVisibleToUser &&
            Rect().also(it::getBoundsInScreen) == Rect(close.bounds.left, close.bounds.top, close.bounds.right, close.bounds.bottom) }.singleOrNull() ?: return false
        if (!target.refresh() || !target.isVisibleToUser || target.viewIdResourceName!=close.id ||
            target.contentDescription?.toString().orEmpty()!=close.description) return false
        val bounds = Rect().also(target::getBoundsInScreen)
        if (target.windowId != close.windowId || !target.isEnabled || !target.isClickable ||
            bounds != Rect(close.bounds.left, close.bounds.top, close.bounds.right, close.bounds.bottom) ||
            !OwnerPower(AccessibilityAgentService.instance?.applicationContext ?: return false).isOn() ||
            DeviceActivityMonitor.isUserLikelyActive()) return false
        return target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }
    private fun dismissEmptyNativeCommentComposer():Boolean {
        val service=AccessibilityAgentService.instance ?: return false
        fun permitted()=OwnerPower(service.applicationContext).isOn() && !DeviceActivityMonitor.isUserLikelyActive()
        val r=root() ?: return false
        val editor=TikTokPhotoCommentComposer.editorIds.flatMap(r::findAccessibilityNodeInfosByViewId)
            .singleOrNull {it.isVisibleToUser && it.isEditable && it.isClickable} ?: return false
        fun placeholder(node:AccessibilityNodeInfo)=TikTokCommentHint.shown(node.isShowingHintText,
            node.hintText?.toString(),node.text?.toString())
        if(!permitted())return false
        val before=actions.tikTokSoundFrame(r) ?: return false
        if(!TikTokPhotoCommentComposer.canLeaveEmpty(before,placeholder(editor)))return false
        val liveRoot=root() ?: return false
        val live=actions.tikTokSoundFrame(liveRoot) ?: return false
        val current=TikTokPhotoCommentComposer.editorIds.flatMap(liveRoot::findAccessibilityNodeInfosByViewId)
            .singleOrNull {it.refresh() && it.isVisibleToUser && it.isEditable && it.isClickable} ?: return false
        if(!before.sameWindow(live) || !TikTokPhotoCommentComposer.canLeaveEmpty(live,placeholder(current)) || !permitted())return false
        val accepted=actions.globalBack()
        EvaluationJournal(service.applicationContext).record("tiktok_empty_comment_return",fields=JSONObject()
            .put("back_dispatched",accepted).put("typed_text_present",false).put("publication_attempted",false))
        return accepted
    }
    private fun leaveObservedPublicVideo():Boolean {
        fun placeholder(r:AccessibilityNodeInfo)=listOf("ejs","eko","snj","ss6","el7","erj","es8","g4y").flatMap {
            r.findAccessibilityNodeInfosByViewId("$PACKAGE:id/$it") }.filter { it.isVisibleToUser }
            .singleOrNull()?.let { !it.isFocused && TikTokCommentHint.shown(it.isShowingHintText,it.hintText?.toString(),it.text?.toString())} == true
        val beforeRoot=root() ?: return false
        val before=actions.tikTokSoundFrame(beforeRoot) ?: return false
        val back=TikTokPublicVideoReturn.back(before,placeholder(beforeRoot))
            ?: photoReader(beforeRoot,frame=before)?.back ?: return false
        val liveRoot=root() ?: return false
        val live=actions.tikTokSoundFrame(liveRoot) ?: return false
        val liveBack=TikTokPublicVideoReturn.back(live,placeholder(liveRoot))
            ?: photoReader(liveRoot,frame=live)?.back
        if(!before.sameWindow(live) || liveBack!=back) return false
        val target=liveRoot.findAccessibilityNodeInfosByViewId(back.id).singleOrNull { it.isVisibleToUser } ?: return false
        if(!target.refresh() || target.windowId!=back.windowId || !target.isEnabled || !target.isClickable ||
            Rect().also(target::getBoundsInScreen)!=Rect(back.bounds.left,back.bounds.top,back.bounds.right,back.bounds.bottom) ||
            DeviceActivityMonitor.isUserLikelyActive() || !OwnerPower(AccessibilityAgentService.instance?.applicationContext ?: return false).isOn()) return false
        if(back.id=="$PACKAGE:id/ddr" && (target.contentDescription?.toString()!="Back" ||
            target.viewIdResourceName!=back.id || !target.isVisibleToUser || !placeholder(liveRoot)))return false
        if(back.id=="$PACKAGE:id/c27" && (!target.contentDescription.isNullOrBlank() || !target.text.isNullOrBlank() ||
            target.className?.toString()!=back.className || target.viewIdResourceName!=back.id || !target.isVisibleToUser || !placeholder(liveRoot)))return false
        val clicked=target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        AccessibilityAgentService.instance?.applicationContext?.let { EvaluationJournal(it).record("tiktok_public_video_return",fields=JSONObject().put("back_dispatched",clicked).put("publication_attempted",false)) }
        return clicked
    }
    private suspend fun leaveObservedPublicSearch(): Boolean {
        val before = root()?.let(actions::tikTokSoundFrame) ?: return false
        fun fields(frame: TikTokSoundSelection.Frame) = frame.nodes.filter { it.visible && it.editable }.map {
            TikTokSearchNavigation.Field(it.id, it.text, it.description, false, it.packageName, it.windowId, it.bounds)
        }
        val originalFields = fields(before)
        val originalBack = TikTokSearchNavigation.back(before, originalFields,allowEmptyQuery=true) ?: return false
        fun bound(): Pair<TikTokSoundSelection.Frame, TikTokSoundSelection.Node>? {
            val frame = root()?.let(actions::tikTokSoundFrame) ?: return null
            val liveFields = fields(frame)
            val back = TikTokSearchNavigation.back(frame, liveFields,allowEmptyQuery=true) ?: return null
            val context = AccessibilityAgentService.instance?.applicationContext ?: return null
            if (!before.sameWindow(frame) || liveFields != originalFields || back != originalBack ||
                !OwnerPower(context).isOn() || DeviceActivityMonitor.isUserLikelyActive() || PostingAccountWarning.reason(frame.nodes.map { it.text + " " + it.description }) != null ||
                searchProtection(frame) != null) return null
            return frame to back
        }
        val returned = TikTokSearchReturnRecovery.await(
            owned = { bound() != null },
            ready = {
                refreshProfileTree()
                val frame = root()?.let(actions::tikTokSoundFrame)
                frame != null && !TikTokSearchNavigation.publicSearch(frame) &&
                    visible().any { label(it).equals("Profile", true) || label(it).equals("Home", true) }
            },
            semantic = {
                val live = bound()
                val node = live?.let { bound -> root()?.findAccessibilityNodeInfosByViewId(bound.second.id)?.singleOrNull { it.isVisibleToUser && it.isEnabled && it.isClickable } }
                live != null && node != null && node.windowId == live.first.windowId && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            },
            gesture = { bound()?.second?.let { actions.tapByPosition(
                it.bounds.left + (it.bounds.right-it.bounds.left)/2,
                it.bounds.top + (it.bounds.bottom-it.bounds.top)/2) } == true },
            systemBack = {
                if (bound() == null) false else {
                    val dispatched = actions.globalBack()
                    AccessibilityAgentService.instance?.applicationContext?.let { context ->
                        EvaluationJournal(context).record("tiktok_public_search_system_back", fields = JSONObject()
                            .put("back_dispatched", dispatched).put("publication_attempted", false))
                    }
                    dispatched
                }
            },
            settle = { delay(250) })
        AccessibilityAgentService.instance?.applicationContext?.let {
            val after = root()?.let(actions::tikTokSoundFrame)
            val afterFields = after?.let(::fields).orEmpty()
            EvaluationJournal(it).record("tiktok_search_return_transition", fields = JSONObject()
                .put("returned", returned).put("query_hash", ContentHashing.hash(originalFields.single().text))
                .put("before_window_id", before.windowId).put("after_window_id", after?.windowId ?: -1)
                .put("after_root_available", after != null).put("same_window", after?.let(before::sameWindow) == true)
                .put("after_search_field_count", afterFields.size)
                .put("after_query_hash", afterFields.singleOrNull()?.let { field -> ContentHashing.hash(field.text) }.orEmpty())
                .put("after_back_bound", after?.let { frame -> TikTokSearchNavigation.back(frame, afterFields) == originalBack } == true)
                .put("after_header_hold", TikTokSearchNavigation.holdReason(after, afterFields).orEmpty())
                .put("publication_attempted", false))
        }
        val after=root()?.let(actions::tikTokSoundFrame)
        val progress=!returned && TikTokSearchNavigation.changedPublicQuery(originalFields,after,after?.let(::fields).orEmpty())
        if(returned) AccessibilityAgentService.instance?.applicationContext?.let {
            AgentRuntime.get(it).memory.recordSelectorOutcome(PACKAGE,"return_from_public_search",originalBack.id,true,
                "Fresh public Search header and destination verified; selector identity alone never permits navigation or posting")
        }
        if(progress) AccessibilityAgentService.instance?.applicationContext?.let {
            EvaluationJournal(it).record("tiktok_search_return_progress",fields=JSONObject().put("next_public_search_step",true).put("publication_attempted",false))
        }
        return returned || progress
    }
    private fun searchProtection(frame: TikTokSoundSelection.Frame): co.sanaa.agent.core.ProtectedScreen? {
        val nodes = frame.nodes.filter(frame::usable)
        val protection = ProtectedScreenClassifier.classify(nodes.flatMap { listOf(it.text, it.description) })
        if (protection?.kind != co.sanaa.agent.core.ProtectedScreenKind.ANDROID_PERMISSION ||
            !TikTokSearchNavigation.publicSearch(frame)) return protection
        // Search results can contain both "allow" and "access" in unrelated captions.
        // A real Android permission window supersedes the TikTok root. Keep native
        // permission prompts inside TikTok protected when their controls are present.
        return protection.takeIf {
            nodes.any { node ->
                node.className.endsWith("Dialog") || listOf(node.text, node.description).any { label ->
                    label.trim().lowercase() in setOf("allow", "don't allow", "deny", "only this time", "while using the app")
                }
            }
        }
    }

    private fun feedFields(editable: List<AccessibilityNodeInfo>) = editable.map { node ->
            val bounds=Rect().also(node::getBoundsInScreen)
            TikTokProfileFeedNavigation.Field(node.viewIdResourceName.orEmpty(),node.text?.toString().orEmpty(),
                node.contentDescription?.toString().orEmpty(),node.isFocused,node.packageName?.toString().orEmpty(),
                node.windowId,TikTokSoundSelection.Bounds(bounds.left,bounds.top,bounds.right,bounds.bottom),
                showingHint=node.isShowingHintText)
        }

    private fun profileNavigationHeld(values: List<AccessibilityNodeInfo>): Boolean {
        val warning = PostingAccountWarning.reason(values.map(::label))
        val inputs=values.filter { it.isEditable }
        val legacy=inputs.singleOrNull()
        val confirmedLegacy=legacy!=null && legacy.viewIdResourceName=="$PACKAGE:id/sk0" &&
            !legacy.isFocused && legacy.text?.toString().orEmpty() in setOf("", "Add comment...") &&
            TikTokCommentHint.shown(legacy.isShowingHintText,legacy.hintText?.toString(),legacy.text?.toString()) &&
            actions.confirmedTikTokExpandedPhoto()?.windowId==legacy.windowId
        val editable=if(confirmedLegacy) emptyList() else inputs
        // The bounded generic reader supports Search and feed surfaces. A public
        // query is preserved by Back; focused publication drafts remain protected.
        val frame=if(editable.isNotEmpty()) root()?.let(actions::tikTokSoundFrame) else null
        val searchFields = editable.map { node ->
            val bounds=Rect().also(node::getBoundsInScreen)
            TikTokSearchNavigation.Field(node.viewIdResourceName.orEmpty(), node.text?.toString().orEmpty(),
                node.contentDescription?.toString().orEmpty(), node.isFocused, node.packageName?.toString().orEmpty(),
                node.windowId, TikTokSoundSelection.Bounds(bounds.left,bounds.top,bounds.right,bounds.bottom))
        }
        val searchReason = TikTokSearchNavigation.holdReason(frame, searchFields,allowEmptyQuery=true)
        val canLeaveSearch = searchReason == null
        val protected = if (canLeaveSearch && frame != null) searchProtection(frame)
            else ProtectedScreenClassifier.classify(values.map(::label))
        if (searchFields.any { TikTokSearchNavigation.isQueryId(it.id) } || canLeaveSearch) {
            AccessibilityAgentService.instance?.applicationContext?.let { context ->
                EvaluationJournal(context).record("tiktok_search_return_check", fields = JSONObject()
                    .put("allowed",canLeaveSearch).put("hold_reason",searchReason.orEmpty())
                    .put("field_focused",searchFields.singleOrNull()?.focused ?: false)
                    .put("frame_available",frame!=null).put("publication_attempted",false))
            }
        }
        val canLeaveEmptyFeedField=TikTokProfileFeedNavigation.canLeave(frame,feedFields(editable))
        val held = warning != null || protected != null || (editable.isNotEmpty() && !canLeaveEmptyFeedField && !canLeaveSearch)
        if (held) recordProfileRead("navigation_held", values, warning, protected?.kind?.name)
        return held
    }
    private fun recordProfileRead(stage: String, values: List<AccessibilityNodeInfo>, warning: String? = null, protected: String? = null) {
        AccessibilityAgentService.instance?.applicationContext?.let { context ->
            val direct = freshOwnerHeader()
            EvaluationJournal(context).record("tiktok_profile_read_check", fields = JSONObject()
                .put("fresh_profile_tab_selected", direct.first)
                .put("fresh_header_nodes", direct.second.size)
                .put("fresh_owner_controls", co.sanaa.agent.core.social.TikTokProfileIdentity.hasOwnerControls(direct.second.map(::label)))
                .put("service_flags", AccessibilityAgentService.instance?.serviceInfo?.flags ?: -1)
                .put("tree_nodes", root()?.let(::all)?.size ?: 0)
                .put("header_controls", org.json.JSONArray().apply {
                    val r = root()
                    if (r != null) for (id in ownerHandleIds + setOf("alb", "t89")) {
                        for (node in r.findAccessibilityNodeInfosByViewId("$PACKAGE:id/$id")) {
                            val beforeVisible = node.isVisibleToUser
                            val refreshed = node.refresh()
                            val bounds = Rect().also(node::getBoundsInScreen)
                            put(JSONObject().put("id", id).put("refresh", refreshed)
                                .put("visible_before", beforeVisible).put("visible_after", node.isVisibleToUser)
                                .put("window_matches", node.windowId == r.windowId)
                                .put("bounds", bounds.toShortString())
                                .put("ancestors", org.json.JSONArray().apply {
                                    var parent = node.parent
                                    repeat(12) {
                                        val current = parent ?: return@repeat
                                        val parentBounds = Rect().also(current::getBoundsInScreen)
                                        put(JSONObject().put("id", current.viewIdResourceName.orEmpty())
                                            .put("scrollable", current.isScrollable).put("visible", current.isVisibleToUser)
                                            .put("bounds", parentBounds.toShortString()))
                                        parent = current.parent
                                    }
                                })
                                .put("label_kind", when {
                                    label(node).matches(Regex("@[A-Za-z0-9._]{2,40}")) -> "handle"
                                    label(node).equals("Followers", true) -> "followers"
                                    label(node).equals("Business Suite", true) || label(node).equals("Edit profile", true) || label(node).equals("Edit", true) -> "owner_control"
                                    else -> "other"
                                }))
                        }
                    }
                })
                .put("window_frames", org.json.JSONArray().apply {
                    if(stage=="header_unreadable" && TikTokProfileReadEvidence.sampling.due(android.os.SystemClock.elapsedRealtime())) {
                        val service=AccessibilityAgentService.instance
                        for(window in service?.windows.orEmpty().take(8)) {
                            val windowRoot=window.root ?: continue
                            if(windowRoot.packageName?.toString()!=PACKAGE) continue
                            val frame=actions.tikTokSoundFrame(windowRoot) ?: continue
                            // Omit input/security windows rather than export private fields.
                            if(frame.nodes.any { it.visible && it.editable } ||
                                ProtectedScreenClassifier.classify(frame.nodes.filter { it.visible }.flatMap {
                                    listOf(it.text,it.description) })!=null) continue
                            put(TikTokProfileReadEvidence.capture(frame)
                                .put("window_type",window.type).put("active",window.isActive)
                                .put("focused",window.isFocused).put("title",window.title?.toString().orEmpty())
                                .put("root_actions",org.json.JSONArray(windowRoot.actionList.map { it.id })))
                        }
                    }
                })
                .put("stage", stage).put("visible_nodes", values.size)
                .put("owner_controls", co.sanaa.agent.core.social.TikTokProfileIdentity.hasOwnerControls(values.map(::label)))
                .put("header_handle_nodes", values.count { it.viewIdResourceName == "$PACKAGE:id/t3y" })
                .put("unique_handle_labels", values.map(::label).filter { it.matches(Regex("@[A-Za-z0-9._]{2,40}")) }.distinct().size)
                .put("editable_ids", org.json.JSONArray(values.filter { it.isEditable }.map { it.viewIdResourceName.orEmpty() }.distinct()))
                .put("editable_state",org.json.JSONArray(values.filter {it.isEditable}.take(4).map {
                    JSONObject().put("id",it.viewIdResourceName.orEmpty()).put("focused",it.isFocused)
                        .put("showing_hint",it.isShowingHintText).put("blank",it.text.isNullOrBlank())
                        .put("standard_comment_hint",(it.hintText?.toString() ?: it.text?.toString())=="Add comment...")
                }))
                .put("all_visible_editor_state",org.json.JSONArray(root()?.let(::all).orEmpty()
                    .filter {it.isVisibleToUser && it.isEditable}.take(4).map {
                        JSONObject().put("id",it.viewIdResourceName.orEmpty()).put("enabled",it.isEnabled)
                            .put("showing_hint",it.isShowingHintText).put("blank",it.text.isNullOrBlank())
                            .put("standard_comment_hint",TikTokCommentHint.shown(it.isShowingHintText,
                                it.hintText?.toString(),it.text?.toString()))
                    }))
                .put("warning", warning.orEmpty()).put("protected", protected.orEmpty()).put("publication_attempted", false))
        }
    }
    private fun recordProfileTransition(stage: String, acknowledged: Boolean) {
        val service = AccessibilityAgentService.instance ?: return
        val r = actions.foregroundRoot()
        val bounds = r?.let { Rect().also(it::getBoundsInScreen) }
        EvaluationJournal(service.applicationContext).record("tiktok_profile_transition", fields = JSONObject()
            .put("stage", stage).put("acknowledged", acknowledged)
            .put("observed_package", r?.packageName?.toString().orEmpty())
            .put("window_id", r?.windowId ?: -1)
            .put("root_bounds", bounds?.toShortString().orEmpty()).put("publication_attempted", false))
    }
    suspend fun saveObservedResumeDraft(): Boolean {
        val service=AccessibilityAgentService.instance ?: return false
        val appId=root()?.windowId ?: return false
        fun boundRoot(id:Int):AccessibilityNodeInfo? {
            val current=root()?.takeIf { it.windowId==appId } ?: return null
            if (id==appId) return current
            val windows=service.windows.orEmpty().filter {
                it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION
            }
            val app=windows.singleOrNull { it.id==appId } ?: return null
            val popup=windows.singleOrNull { it.id==id } ?: return null
            if (!TikTokDraftResume.attached(app.id,popup.id,popup.parent?.id,app.isActive,app.isFocused,
                    popup.layer>app.layer,(0 until app.childCount).mapNotNull { app.getChild(it)?.id },
                    windows.filter { it.layer>app.layer }.map { it.id })) return null
            return popup.root?.takeIf { it.windowId==id && it.packageName?.toString()==PACKAGE }
        }
        val candidates=service.windows.orEmpty().mapNotNull { window ->
            if(window.type!=android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION)return@mapNotNull null
            val r=window.root ?: return@mapNotNull null
            if (r.packageName?.toString()!=PACKAGE ||
                r.findAccessibilityNodeInfosByText(TikTokDraftResume.PROMPT).none { it.isVisibleToUser })return@mapNotNull null
            val frame=actions.tikTokSoundFrame(r) ?: return@mapNotNull null
            if (TikTokDraftResume.preserveCandidate(frame) == null) return@mapNotNull null
            frame
        }
        val before = candidates.singleOrNull() ?: return false
        if(boundRoot(before.windowId)==null)return false
        delay(300)
        val r = boundRoot(before.windowId) ?: return false
        if(!OwnerPower(service.applicationContext).isOn() || DeviceActivityMonitor.isUserLikelyActive() || !r.refresh()) return false
        val after = actions.tikTokSoundFrame(r) ?: return false
        val live = TikTokDraftResume.stableSave(before,after) ?: return false
        val node=r.findAccessibilityNodeInfosByViewId(live.id).singleOrNull {
            it.isVisibleToUser && it.isEnabled && it.isClickable && it.text?.toString()=="Save draft"
        } ?: return false
        if (!node.refresh() || node.windowId != live.windowId || boundRoot(live.windowId)==null ||
            node.text?.toString() != "Save draft" || !node.isEnabled || !node.isVisibleToUser || !node.isClickable ||
            Rect().also(node::getBoundsInScreen) != Rect(live.bounds.left,live.bounds.top,live.bounds.right,live.bounds.bottom) ||
            !OwnerPower(service.applicationContext).isOn() || DeviceActivityMonitor.isUserLikelyActive()) return false
        val saved=node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        recordProfileTransition("resume_prompt_saved_as_draft",saved)
        if(saved) { delay(600); refreshProfileTree() }
        return saved
    }

    var draftBlocker: String? = null
        private set

    suspend fun profile(allowDraftRecovery: Boolean = true): JSONObject? {
        draftBlocker = null
        return readOwnProfile(allowDraftRecovery, allowWindowRefresh = true)
    }

    private fun ownerDraftBlocksProfile(): Boolean {
        val service = AccessibilityAgentService.instance ?: return false
        if (root() == null) return false
        val prompts = service.windows.orEmpty().filter { window ->
            window.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION
        }.mapNotNull { window ->
            val current = window.root ?: return@mapNotNull null
            if (current.packageName?.toString() != PACKAGE ||
                current.findAccessibilityNodeInfosByText(TikTokDraftResume.PROMPT).none { it.isVisibleToUser }) return@mapNotNull null
            actions.tikTokSoundFrame(current)
        }.count(TikTokDraftResume::needsOwner)
        if (prompts == 0) return false
        draftBlocker = TikTokDraftResume.OWNER_MESSAGE
        recordProfileTransition("draft_needs_owner", true)
        return true
    }

    /** Keep selected-tab/header account proof intact. An inconsistent tree may
     * leave the public profile once, then must pass the original proof anew. */
    private suspend fun refreshInconsistentProfileWindow():Boolean? {
        val service=AccessibilityAgentService.instance ?: return null
        val before=root()?.let(actions::tikTokSoundFrame) ?: return null
        if(!TikTokAdaptiveNavigation.inconsistentOwnProfile(before))return null
        fun permitted()=OwnerPower(service.applicationContext).isOn() && !DeviceActivityMonitor.isUserLikelyActive()
        if(!permitted())return false
        val launcher=service.packageManager.resolveActivity(android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_HOME),android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName?.takeUnless {it in setOf("android",PACKAGE)} ?: return false
        refreshProfileTree()
        val live=root()?.let(actions::tikTokSoundFrame) ?: return false
        if(!permitted())return false
        // A refreshed tree may already have recovered. Let the original reader
        // re-prove it rather than declaring a failed navigation we never attempted.
        if(!before.sameWindow(live) || !TikTokAdaptiveNavigation.inconsistentOwnProfile(live))return null
        val home=actions.globalHome()
        recordProfileTransition("inconsistent_profile_home",home)
        if(!home)return false
        var away=false
        for(attempt in 0 until 12) {
            if(!permitted())return false
            service.refreshScreenObservation()
            if(actions.foregroundRoot()?.packageName?.toString()==launcher) {away=true;break}
            delay(150)
        }
        if(!away || !permitted())return false
        val reopened=actions.openTikTok() && actions.waitForForegroundPackage(PACKAGE)!=null
        recordProfileTransition("inconsistent_profile_reopened",reopened)
        return reopened && permitted()
    }

    private suspend fun readOwnProfile(allowDraftRecovery:Boolean,allowWindowRefresh:Boolean):JSONObject? {
        // Relaunching between account observations can open TikTok's draft prompt.
        // Refresh the foreground tree and repeat every account check in place.
        val foregroundProfile = root()?.let { it.refresh() && it.packageName?.toString()==PACKAGE } == true &&
            profileTab(visible())?.isSelected == true
        val launched = foregroundProfile || actions.openTikTok()
        recordProfileTransition(if(foregroundProfile) "profile_in_place" else "launch", launched)
        if (!launched) return null
        val foreground = actions.waitForForegroundPackage(PACKAGE)
            ?: TikTokReadOnlyTransition.refreshed(
                owned={
                    val service=AccessibilityAgentService.instance
                    service!=null && OwnerPower(service.applicationContext).isOn() &&
                        !DeviceActivityMonitor.isUserLikelyActive() && root()!=null
                },
                renew={ refreshProfileTree() },
                observe={ actions.waitForForegroundPackage(PACKAGE,3_000) })
            ?: if (leaveUnreadableVideoAnalytics()) actions.waitForForegroundPackage(PACKAGE) else null
        recordProfileTransition("foreground", foreground?.packageName == PACKAGE)
        if (foreground?.packageName != PACKAGE) return null
        // Android 11 can expose children of the previously active app as soon as
        // TikTok's window appears. Refresh before treating an editable node or a
        // missing tab as the current screen. This only renews observations; the
        // original editor, warning and account checks remain below.
        recordProfileTransition("launch_cache_refreshed", refreshProfileTree())
        delay(400)
        val extraReads=actions.extraObservation("profile_settle")
        if(extraReads) {
            delay(400)
            recordProfileTransition("peer_profile_refresh",refreshProfileTree())
        }
        // Navigate by the visible tab, with narrowly observed read-only sheet recovery.
        var shareDismissAttempts = 0
        var commentDismissAttempts = 0
        var nativeComposerDismissAttempts = 0
        var footerRefreshes = 0
        var draftRecoveries = 0
        for(attempt in 0 until 12) {
            // Feed captions often contain @mentions. They are not profile identity
            // and must never stop navigation before owner controls are present.
            if(allowDraftRecovery && draftRecoveries < 3 && saveObservedResumeDraft()) { draftRecoveries++; continue }
            if (ownerDraftBlocksProfile()) return null
            val current = visible()
            if(nativeComposerDismissAttempts<2 && dismissEmptyNativeCommentComposer()) {
                nativeComposerDismissAttempts++;delay(250);refreshProfileTree();continue
            }
            if(current.none { it.viewIdResourceName=="$PACKAGE:id/eut" } && leaveObservedPublicVideo()) { delay(600);refreshProfileTree();continue }
            // The comments reader exposes an obscured Profile tab beneath its Share
            // button. Close this observed reader first; never tap through its footer.
            if (commentReaderNeedsRecovery(current)) {
                if (commentDismissAttempts++ >= 2) return null
                val dismissed = dismissObservedCommentSheet()
                AccessibilityAgentService.instance?.applicationContext?.let { context ->
                    EvaluationJournal(context).record("tiktok_profile_comment_sheet_recovery", fields = JSONObject()
                        .put("close_dispatched", dismissed).put("publication_attempted", false))
                }
                if (!dismissed) {
                    // A partially attached reader can expose the editor before
                    // its header. Retry observation once, never a draft.
                    if (draftBlocker!=null || commentDismissAttempts!=1 || !refreshProfileTree()) return null
                    delay(450)
                    continue
                }
                delay(600)
                continue
            }
            if (profileNavigationHeld(current)) {
                // A public viewer can expose its empty footer before the search
                // header. Re-observe the whole surface, never Back on a hint alone.
                val footer=current.singleOrNull { it.isEditable } ?: return null
                if(footerRefreshes>=2 || footer.isFocused || footer.viewIdResourceName!="$PACKAGE:id/es8" ||
                    !TikTokCommentHint.shown(footer.isShowingHintText,footer.hintText?.toString(),footer.text?.toString()) ||
                    DeviceActivityMonitor.isUserLikelyActive())return null
                footerRefreshes++
                delay(400)
                refreshProfileTree()
                continue
            }
            if (TikTokSearchNavigation.publicSearch(root()?.let(actions::tikTokSoundFrame))) {
                // Acknowledged global Back left the observed Search unchanged.
                // Leave only through its exact freshly bound header Back control.
                if (!leaveObservedPublicSearch()) return null
                continue
            }
            if (ownerHeaderHandle(current) != null) break
            // Back alone did not leave the captured OPPO share sheet. Dismiss only
            // its freshly revalidated close control before attempting the Profile tab.
            if (current.any { label(it) == "Send to" }) {
                if (shareDismissAttempts++ >= 2) return null
                val dismissed = dismissObservedShareSheet()
                AccessibilityAgentService.instance?.applicationContext?.let { context ->
                    EvaluationJournal(context).record("tiktok_profile_share_sheet_recovery", fields = JSONObject()
                        .put("close_dispatched", dismissed).put("publication_attempted", false))
                }
                if (!dismissed) return null
                delay(600)
                continue
            }
            val tab = profileTab(current)
            recordProfileTransition("profile_tab_lookup", tab != null)
            if (tab != null) {
                val bounds = Rect().also(tab::getBoundsInScreen)
                val window = root()?.let { Rect().also(it::getBoundsInScreen) }
                if (!bounds.isEmpty && window?.contains(bounds) == true &&
                    tab.isEnabled && tab.isVisibleToUser &&
                    (if (tab.viewIdResourceName in TikTokProfileTab.OBSERVED_IDS) tap(tab)
                        else tapAdaptive(TikTokAdaptiveNavigation.Role.PROFILE))) break
            }
            if (root() == null) {
                if (actions.snapshot().packageName.isNotBlank()) return null
                delay(400)
                continue
            }
            actions.globalBack();delay(400)
        }
        // TikTok can keep a previous fragment in Android 11's node cache even
        // while the Profile tab is selected. Invalidate that observation only.
        recordProfileTransition("screen_cache_refreshed", refreshProfileTree())
        delay(250)
        var profileNodes=emptyList<AccessibilityNodeInfo>()
        var handle: String? = null
        var display: String? = null
        var headerScrollAttempts = 0
        for(wait in 0 until 20) {
            // Resume prompts can arrive after the Profile tab transition.
            if(allowDraftRecovery && draftRecoveries < 3 && saveObservedResumeDraft()) {
                draftRecoveries++
                continue
            }
            if (ownerDraftBlocksProfile()) return null
            if(extraReads && wait%3==2)refreshProfileTree()
            profileNodes=visible()
            if (profileNavigationHeld(profileNodes)) return null
            handle = ownerHeaderHandle(profileNodes)
            display=nodes("profile_name")
                .map(::label).filter(String::isNotBlank).distinct().singleOrNull()
            if(handle != null) break
            if(allowWindowRefresh && wait in setOf(0,4,8)) {
                when(refreshInconsistentProfileWindow()) {
                    true -> return readOwnProfile(allowDraftRecovery,allowWindowRefresh=false)
                    false -> return null
                    null -> Unit
                }
            }
            if (wait in setOf(0, 4, 8) && headerScrollAttempts < 3 && revealOwnProfileHeader()) {
                headerScrollAttempts++
                delay(600)
                refreshProfileTree()
                continue
            }
            // A dispatched gesture is not proof that navigation completed. Retry the
            // observed tab twice while waiting, without leaving the TikTok surface.
            if (wait in setOf(6, 12)) {
                val tab = profileTab(visible())
                val bounds = tab?.let { Rect().also(it::getBoundsInScreen) }
                val window = root()?.let { Rect().also(it::getBoundsInScreen) }
                if (tab != null && bounds != null && window?.contains(bounds) == true && tab.isEnabled && tab.isVisibleToUser)
                    // Some TikTok tab controls acknowledge ACTION_CLICK while
                    // retaining the feed. Retry this freshly observed tab using a
                    // gesture, then require selected-tab and account proof.
                    tapProfileGesture(tab)
                recordProfileTransition("screen_cache_refreshed", refreshProfileTree())
            }
            delay(400)
        }
        if(handle == null) {
            recordProfileRead("header_unreadable", profileNodes)
            android.util.Log.w("SanaaAgentSocial", "Own profile incomplete: nodes=${profileNodes.size} edit=${profileNodes.any { label(it).equals("Edit",true) || label(it).equals("Edit profile",true) }} header_handle_missing=true display=${display != null}")
            return null
        }
        recordProfileRead("ready", profileNodes)
        val hasKnownProfile=TikTokProfileTab.OBSERVED_IDS.any { root()?.findAccessibilityNodeInfosByViewId(it)?.isNotEmpty()==true }
        val adaptiveProfile=if(hasKnownProfile) null else adaptiveNode(TikTokAdaptiveNavigation.Role.PROFILE)
        if(adaptiveProfile!=null) {
            AccessibilityAgentService.instance?.applicationContext?.let { context ->
                AgentRuntime.get(context).memory.recordSelectorOutcome(PACKAGE,"read_own_profile",
                    adaptiveProfile.viewIdResourceName.orEmpty(),true,"Selected Profile and own account header verified; semantics revalidated on every use")
            }
        }
        val result=JSONObject().put("handle",handle).put("display_name",display ?: handle.removePrefix("@"))
        for(stat in profileNodes.filter { label(it).lowercase() in setOf("following","followers","likes") }) {
            val values=stat.parent?.let(::all).orEmpty().map(::label).mapNotNull(TikTokSocialPolicy::parseCount).distinct()
            values.singleOrNull()?.let { result.put(label(stat).lowercase(),it) }
        }
        return result
    }

    private suspend fun leaveUnreadableVideoAnalytics(): Boolean {
        val service = AccessibilityAgentService.instance ?: return false
        fun permitted() = OwnerPower(service.applicationContext).isOn() && !DeviceActivityMonitor.isUserLikelyActive()
        if (!permitted()) return false
        val before = root()?.let(actions::tikTokSoundFrame) ?: return false
        if (!TikTokVideoAnalyticsNavigation.isUnreadableAnalytics(before)) return false
        refreshProfileTree()
        val fresh = root()?.let(actions::tikTokSoundFrame) ?: return false
        if (!before.sameWindow(fresh) || !TikTokVideoAnalyticsNavigation.isUnreadableAnalytics(fresh) || !permitted()) return false
        val dispatched = actions.globalBack()
        recordProfileTransition("unreadable_video_analytics_back", dispatched)
        if (!dispatched) return false
        for (attempt in 0 until 12) {
            if (!permitted()) return false
            delay(200)
            refreshProfileTree()
            val current = root()?.let(actions::tikTokSoundFrame) ?: continue
            if (current.windowId != fresh.windowId && !TikTokVideoAnalyticsNavigation.isUnreadableAnalytics(current)) return true
        }
        return false
    }
    /** Preparation only. Existing configured shop/account settings must still match. */
    suspend fun configuredPostingProfile(expected:String,shop:String):JSONObject? {
        val context=AccessibilityAgentService.instance?.applicationContext ?: return null
        val runtime=AgentRuntime.get(context)
        fun permitted()=OwnerPower(context).isOn() && runtime.config.tikTokTestMode && !DeviceActivityMonitor.isUserLikelyActive() &&
            TikTokConfiguredAccount.valid(expected) && shop.isNotBlank() &&
            runtime.dailyPosting.tikTokHandle().equals(expected,true) &&
            runtime.dailyPosting.storedSettingsAccount("tiktok",expected)?.shop==shop
        var observed:JSONObject?=null
        fun frame()=root()?.let(actions::tikTokSoundFrame)
        fun click(select:(TikTokSoundSelection.Frame?)->TikTokSoundSelection.Node?):Boolean {
            if(!permitted() || !refreshProfileTree())return false
            val before=frame() ?: return false;val target=select(before) ?: return false
            val fresh=frame() ?: return false
            if(!before.sameWindow(fresh) || select(fresh)!=target || !permitted())return false
            var node=root() ?: return false
            for(index in target.path.split("/").drop(1).map {it.toIntOrNull() ?: return false})
                node=node.getChild(index) ?: return false
            if(!node.refresh() || node.windowId!=target.windowId || !node.isVisibleToUser || !node.isEnabled ||
                !node.isClickable || node.packageName?.toString()!=PACKAGE ||
                node.viewIdResourceName.orEmpty()!=target.id || node.text?.toString().orEmpty()!=target.text ||
                node.contentDescription?.toString().orEmpty()!=target.description ||
                Rect().also(node::getBoundsInScreen)!=Rect(target.bounds.left,target.bounds.top,target.bounds.right,target.bounds.bottom))return false
            return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        val restored=restoreConfiguredTikTokAccount(expected,::permitted,
            observe={profile(allowDraftRecovery=false).also {observed=it}?.optString("handle")},
            switchOnce={
                val opened=click(TikTokConfiguredAccount::menu)
                recordProfileTransition("configured_account_menu",opened)
                if(!opened)return@restoreConfiguredTikTokAccount false
                delay(500);refreshProfileTree()
                if(TikTokConfiguredAccount.picker(frame(),expected)==null) {
                    var switchOpened=click {f -> f?.let {TikTokConfiguredAccount.exactControl(it,setOf("Switch account","Switch accounts"))}}
                    if(!switchOpened) {
                        val settings=click {f -> f?.let {TikTokConfiguredAccount.exactControl(it,setOf("Settings and privacy"))}}
                        if(!settings)return@restoreConfiguredTikTokAccount false
                        delay(500);refreshProfileTree()
                        switchOpened=click {f -> f?.let {TikTokConfiguredAccount.exactControl(it,setOf("Switch account","Switch accounts"))}}
                    }
                    if(!switchOpened)return@restoreConfiguredTikTokAccount false
                    delay(500);refreshProfileTree()
                }
                recordProfileRead("configured_account_picker",visible())
                val selected=click {TikTokConfiguredAccount.picker(it,expected)}
                recordProfileTransition("configured_account_selected",selected)
                if(selected)delay(800)
                selected
            })
        EvaluationJournal(context).record("tiktok_configured_account_restore",fields=JSONObject()
            .put("restored_or_already_matching",restored!=null).put("publication_attempted",false)
            .put("settings_changed",false))
        return observed?.takeIf {restored!=null}
    }

    private fun homeVisible(visibleNodes:List<AccessibilityNodeInfo> = visible()): Boolean {
        val home=visibleNodes.filter { label(it).equals("Home",true) }
        return TikTokFeedReadiness.ready(
            homeTabPresent=home.isNotEmpty(),homeSelected=home.any { it.isSelected },
            ownerHeaderPresent=ownerHeaderHandle(visibleNodes)!=null,
            avatarPresent=nodes("user_avatar").isNotEmpty(),
            feedHeadingPresent=visibleNodes.any { label(it).equals("For You",true) || label(it).equals("Following",true) },
            globalSearchPresent=nodes("global_search").size==1,
            uniqueCaptionPresent=text("desc").size==1,
            uniqueCreatorPresent=TikTokSocialText.creator(::text)!=null)
    }

    private fun discoveryStage(stage:String) {
        AccessibilityAgentService.instance?.applicationContext?.let {
            EvaluationJournal(it).record("tiktok_discovery_navigation",fields=JSONObject()
                .put("stage",stage).put("publication_attempted",false))
        }
    }

    suspend fun home(): Boolean {
        // Discovery often follows a verified profile read. Relaunching the
        // foreground task can rebuild the tablet feed under a stale tab tree.
        if(root()==null && (!actions.openTikTok() || actions.waitForForegroundPackage(PACKAGE)==null)) return false
        var readerDismissals = 0
        var nativeComposerDismissals=0
        for(attempt in 0 until 6) {
            refreshProfileTree()
            val current = visible()
            // The profile grid on slower devices can take several seconds per traversal.
            // Reuse the one observed tree to skip unrelated video/composer probes.
            val ownerProfile=current.none { it.isEditable } && ownerHeaderHandle(current)!=null
            if(!ownerProfile && current.any { it.isEditable } && nativeComposerDismissals<2 && dismissEmptyNativeCommentComposer()) {
                nativeComposerDismissals++;delay(250);refreshProfileTree();continue
            }
            // On a complete tablet feed there is no need to build several
            // more full accessibility frames for the public-video and query probes.
            if(!ownerProfile && current.none { it.isEditable } &&
                current.any { it.viewIdResourceName=="$PACKAGE:id/kfv" } &&
                !commentReaderNeedsRecovery(current) && !profileNavigationHeld(current) &&
                root()?.let(actions::tikTokSoundFrame)?.let(TikTokAdaptiveNavigation::staleTabletHome)!=null &&
                homeVisible(current)) return true
            if(!ownerProfile && current.none { it.viewIdResourceName=="$PACKAGE:id/eut" } && leaveObservedPublicVideo()) { delay(600);refreshProfileTree();continue }
            // The exact empty reader can remain attached when Home is selected.
            // A typed comment or publication editor must never be left by this path.
            if (commentReaderNeedsRecovery(current)) {
                if (readerDismissals++ >= 2 || !dismissObservedCommentSheet()) return false
                delay(600)
                continue
            }
            if (profileNavigationHeld(current)) return false
            if (!ownerProfile && TikTokSearchNavigation.publicSearch(root()?.let(actions::tikTokSoundFrame))) {
                if (!leaveObservedPublicSearch()) return false
                continue
            }
            if(!ownerProfile && homeVisible(current)) return true
            val original = root()?.let(actions::tikTokSoundFrame)
            if (original != null && TikTokAdaptiveNavigation.target(original,TikTokAdaptiveNavigation.Role.HOME) != null) {
                if (!tapAdaptive(TikTokAdaptiveNavigation.Role.HOME,original)) return false
                delay(800)
                continue
            }
            val tab=current.firstOrNull { label(it).equals("Home",true) && !Rect().also(it::getBoundsInScreen).isEmpty }
            if(tab != null) {
                val bounds=Rect().also(tab::getBoundsInScreen)
                actions.tapByPosition(bounds.centerX(),bounds.centerY())
            } else actions.globalBack()
            delay(800)
        }
        return homeVisible()
    }
    private suspend fun refreshStaleTabletHome(onPublicFeed:(TikTokSoundSelection.Frame)->Unit):Boolean {
        val root=root() ?: return false
        if(root.findAccessibilityNodeInfosByViewId("$PACKAGE:id/kfv").none { it.isVisibleToUser })return true
        val before=actions.tikTokSoundFrame(root) ?: return false
        val home=TikTokAdaptiveNavigation.staleTabletHome(before) ?: return true
        val context=AccessibilityAgentService.instance?.applicationContext ?: return false
        fun allowed()=OwnerPower(context).isOn() && !DeviceActivityMonitor.isUserLikelyActive()
        if(!allowed())return false
        val current=actions.foregroundRoot() ?: return false
        val frame=actions.tikTokSoundFrame(current) ?: return false
        if(!before.sameWindow(frame) || TikTokAdaptiveNavigation.staleTabletHome(frame)!=home)return false
        val tab=current.findAccessibilityNodeInfosByViewId(home.id).singleOrNull { it.isVisibleToUser } ?: return false
        val b=home.bounds
        if(!tab.refresh() || tab.windowId!=home.windowId || tab.isSelected || label(tab)!="Home" ||
            !tab.isClickable || !tab.isEnabled || !tab.isVisibleToUser || tab.viewIdResourceName!=home.id ||
            Rect().also(tab::getBoundsInScreen)!=Rect(b.left,b.top,b.right,b.bottom) ||
            !allowed() || !tab.performAction(AccessibilityNodeInfo.ACTION_CLICK))return false
        discoveryStage("tablet_home_reselected")
        repeat(5) {
            delay(350)
            if(!allowed())return false
            if(!refreshProfileTree())return@repeat
            val live=actions.foregroundRoot() ?: return@repeat
            if(live.windowId!=home.windowId || live.packageName?.toString()!=PACKAGE)return false
            val ready=live.findAccessibilityNodeInfosByViewId(home.id).singleOrNull { it.isVisibleToUser }
            if(ready!=null && ready.isSelected && label(ready)=="Home" &&
                live.findAccessibilityNodeInfosByViewId("$PACKAGE:id/ose").none { it.isVisibleToUser && it.isSelected } &&
                homeVisible() && !profileNavigationHeld(visible()))return true
        }
        // A feed refresh can change videos between reads. Require a consecutive
        // matching pair in the original window, without tapping Home again.
        var previous:TikTokSoundSelection.Frame?=null
        repeat(4) {
            if(it>0)delay(350)
            if(!allowed())return false
            val root=actions.foregroundRoot() ?: return false
            if(root.windowId!=home.windowId || root.packageName?.toString()!=PACKAGE)return false
            if(profileNavigationHeld(visible()))return false
            val current=actions.tikTokSoundFrame(root)
            val first=previous
            if(first!=null && current!=null && allowed() &&
                TikTokAdaptiveNavigation.refreshedFeedSearch(first,current)!=null) {
                onPublicFeed(current)
                discoveryStage("tablet_public_feed_confirmed")
                return true
            }
            previous=current
        }
        discoveryStage("tablet_home_unconfirmed")
        return false
    }

    // Refresh only while locating Search. A click, including a rejected one,
    // ends the attempt. Never retap, open a suggestion or choose a coordinate.
    private suspend fun openPublicSearch(window: Int): Boolean {
        val context = AccessibilityAgentService.instance?.applicationContext ?: return false
        fun allowed() = OwnerPower(context).isOn() && !DeviceActivityMonitor.isUserLikelyActive()
        var previous: TikTokSoundSelection.Node? = null
        var viewport: TikTokSoundSelection.Bounds? = null
        var attempts = 3
        var attempt = 0
        while (attempt < attempts) {
            if (attempt++ > 0) {
                delay(350)
                if (!allowed()) return false
                if (!refreshProfileTree()) {
                    previous = null
                    continue
                }
            }
            val r = root()?.takeIf { it.windowId == window && allowed() } ?: return false
            val inputs = all(r).filter { it.isVisibleToUser && it.isEditable }
            val frame = actions.tikTokSoundFrame(r)
            if (frame == null) {
                previous = null
                continue
            }
            val target = TikTokAdaptiveNavigation.feedSearch(frame, feedFields(inputs))
            if (target != null && target == previous && frame.bounds == viewport) {
                val b = target.bounds
                val native = r.findAccessibilityNodeInfosByViewId(target.id).distinct().singleOrNull {
                    it.refresh() && it.windowId == window && it.packageName?.toString() == PACKAGE &&
                        it.isEnabled && it.isVisibleToUser && it.isClickable && label(it) == "Search" &&
                        it.className?.toString() == target.className &&
                        Rect().also(it::getBoundsInScreen) == Rect(b.left,b.top,b.right,b.bottom)
                } ?: return false
                if (!allowed() || root()?.windowId != window) return false
                val accepted = native.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                discoveryStage(if (accepted) "public_search_recovered" else "public_search_click_rejected")
                return accepted
            }
            previous = target
            viewport = frame.bounds
            if (attempt == 3 && target == null && inputs.isEmpty() &&
                TikTokAdaptiveNavigation.settlingPhoneFeed(frame)) {
                discoveryStage("search_waiting_for_home")
                attempts = 6
            }
            if (attempt == attempts) {
                discoveryStage(when {
                    target != null -> "search_control_unstable"
                    inputs.isNotEmpty() -> "search_feed_editor_unconfirmed"
                    frame.nodes.none { it.visible && it.clickable && it.description.trim() == "Search" } ->
                        "search_label_unavailable"
                    else -> "search_header_unconfirmed"
                })
                return false
            }
        }
        return false
    }

    suspend fun search(query: String): Boolean {
        discoveryStage("home_requested")
        if(query.isBlank() || query.length>80 || !home()) return false
        discoveryStage("home_bound")
        if(profileNavigationHeld(visible())) return false
        var refreshedFeed:TikTokSoundSelection.Frame?=null
        if(!refreshStaleTabletHome { refreshedFeed=it })return false
        // The feed also has a contextual Search label near the caption. Use the
        // observed global search control, never the first matching label.
        val searchRoot = root() ?: return false
        val viewport = Rect().also(searchRoot::getBoundsInScreen)
        val globalSearch = nodes("global_search").singleOrNull { node ->
            if (!node.refresh() || node.windowId != searchRoot.windowId || !node.isVisibleToUser ||
                !node.isClickable || !node.isEnabled ||
                !TikTokSocialControls.globalSearch(node.viewIdResourceName.orEmpty(), label(node))) {
                false
            } else if (node.viewIdResourceName == "$PACKAGE:id/kfv") {
                val box=Rect().also(node::getBoundsInScreen)
                val home=searchRoot.findAccessibilityNodeInfosByViewId("$PACKAGE:id/osc").distinct()
                    .singleOrNull { it.isVisibleToUser && it.isEnabled && it.isClickable && it.windowId==searchRoot.windowId }
                TikTokSocialControls.tabletSearch(node.viewIdResourceName.orEmpty(),label(node),
                    node.className?.toString().orEmpty(),home!=null && home.isSelected && label(home)=="Home",
                    TikTokSoundSelection.Bounds(viewport.left,viewport.top,viewport.right,viewport.bottom),
                    TikTokSoundSelection.Bounds(box.left,box.top,box.right,box.bottom))
            } else if (node.viewIdResourceName == "$PACKAGE:id/ls6") {
                val box=Rect().also(node::getBoundsInScreen)
                val home=searchRoot.findAccessibilityNodeInfosByViewId("$PACKAGE:id/q3z").distinct()
                    .singleOrNull { it.isVisibleToUser && it.isEnabled && it.isClickable && it.windowId==searchRoot.windowId }
                home?.isSelected==true && label(home)=="Home" && label(node)=="Search" &&
                    node.className?.toString()=="android.widget.ImageView" && !box.isEmpty && viewport.contains(box) &&
                    box.left>=viewport.left+viewport.width()*3/4 && box.bottom<=viewport.top+viewport.height()/6
            } else if (node.viewIdResourceName == "$PACKAGE:id/kax" && label(node).isBlank()) {
                val bounds = Rect().also(node::getBoundsInScreen)
                node.className?.toString() == "android.widget.ImageView" &&
                    !bounds.isEmpty && viewport.contains(bounds) &&
                    bounds.left >= viewport.left + viewport.width() * 3 / 4 &&
                    bounds.bottom <= viewport.top + viewport.height() / 6
            } else true
        }
        val boundFeed=refreshedFeed
        if(boundFeed!=null) {
            val context=AccessibilityAgentService.instance?.applicationContext ?: return false
            val live=actions.foregroundRoot() ?: return false
            val fresh=actions.tikTokSoundFrame(live) ?: return false
            val icon=TikTokAdaptiveNavigation.refreshedFeedSearch(boundFeed,fresh) ?: return false
            val node=live.findAccessibilityNodeInfosByViewId(icon.id).distinct()
                .singleOrNull { it.isVisibleToUser && it.windowId==icon.windowId } ?: return false
            val b=icon.bounds
            if(!node.refresh() || !node.isEnabled || !node.isClickable || label(node).isNotBlank() ||
                node.viewIdResourceName!=icon.id || Rect().also(node::getBoundsInScreen)!=Rect(b.left,b.top,b.right,b.bottom) ||
                !OwnerPower(context).isOn() || DeviceActivityMonitor.isUserLikelyActive() ||
                !node.performAction(AccessibilityNodeInfo.ACTION_CLICK))return false
        } else if (globalSearch != null) {
            val context = AccessibilityAgentService.instance?.applicationContext ?: return false
            if (!OwnerPower(context).isOn() || DeviceActivityMonitor.isUserLikelyActive() ||
                root()?.windowId != searchRoot.windowId || !globalSearch.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                return false
        } else if (!openPublicSearch(searchRoot.windowId)) {
            discoveryStage("search_control_unavailable")
            return false
        }
        discoveryStage("search_control_opened")
        delay(600)
        // ACTION_SET_TEXT acknowledges delivery before Android refreshes the
        // node text. Bind the public Search header and observe fresh nodes;
        // never choose a generic first editable field or trust a stale snapshot.
        fun queryNode(): AccessibilityNodeInfo? {
            val r = root() ?: return null
            if (!r.refresh()) return null
            val frame = actions.tikTokSoundFrame(r) ?: return null
            val fields = frame.nodes.filter { it.visible && it.editable }.map {
                TikTokSearchNavigation.Field(it.id,it.text,it.description,false,it.packageName,it.windowId,it.bounds)
            }
            val target = TikTokSearchNavigation.queryInput(frame,fields) ?: return null
            val context = AccessibilityAgentService.instance?.applicationContext ?: return null
            if (!OwnerPower(context).isOn() || PostingAccountWarning.reason(visible().map(::label)) != null) return null
            return r.findAccessibilityNodeInfosByViewId(target.id).singleOrNull {
                it.refresh() && it.isVisibleToUser && it.isEnabled && it.isEditable && it.windowId == target.windowId &&
                    Rect().also(it::getBoundsInScreen) == Rect(target.bounds.left,target.bounds.top,target.bounds.right,target.bounds.bottom)
            }
        }
        val original = kotlinx.coroutines.withTimeoutOrNull(5_000L) {
            repeat(8) {
                if (root() == null || DeviceActivityMonitor.isUserLikelyActive()) return@withTimeoutOrNull null
                queryNode()?.let { return@withTimeoutOrNull it }
                delay(250)
                refreshProfileTree()
            }
            null
        } ?: return false
        discoveryStage("search_header_bound")
        val queryWindow = original.windowId
        val queryId = original.viewIdResourceName
        val oldText = original.text?.toString().orEmpty()
        fun boundQuery():AccessibilityNodeInfo? {
            if(DeviceActivityMonitor.isUserLikelyActive())return null
            // A transient null tree during keyboard attachment may be refreshed
            // once. Never write into a replacement window or changed query.
            val node=queryNode() ?: run {
                if(root()?.windowId!=queryWindow || !refreshProfileTree())return null
                queryNode()
            }
            return node?.takeIf { it.windowId==queryWindow && it.viewIdResourceName==queryId &&
                it.text?.toString().orEmpty() in setOf(oldText,query) && !DeviceActivityMonitor.isUserLikelyActive() }
        }
        val value = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,query) }
        val entered = actions.enterSearchText("tiktok", query,
            read={ boundQuery()?.let { it.text?.toString().orEmpty() } },
            write={ boundQuery()?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,value)==true },
            refocusAndWrite={
                boundQuery()?.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                boundQuery()?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,value)==true
            })
        AccessibilityAgentService.instance?.applicationContext?.let { context ->
            EvaluationJournal(context).record("tiktok_search_input",fields=JSONObject()
                .put("query_hash",ContentHashing.hash(query)).put("input_observed",entered).put("publication_attempted",false))
        }
        if (!entered) return false
        fun editors(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> =
            (if(node.isEditable && node.isVisibleToUser) listOf(node) else emptyList()) +
                (0 until node.childCount).flatMap { node.getChild(it)?.let(::editors).orEmpty() }
        val input=editors(root() ?: return false).singleOrNull { it.text?.toString()==query } ?: return false
        val inputId=input.viewIdResourceName
        val searchButton=nodes("tv_search_textview").singleOrNull() ?: return false
        val initial=root() ?: return false
        val bounds=Rect().also(searchButton::getBoundsInScreen)
        val initialWindow=initial.windowId
        fun exactInput(): Boolean {
            val r=root() ?: return false
            val fields=editors(r)
            return fields.size==1 && fields.single().refresh() && fields.single().windowId==r.windowId &&
                fields.single().viewIdResourceName==inputId &&
                fields.single().text?.toString()==query
        }
        fun boundButton(): AccessibilityNodeInfo? {
            val r=root() ?: return null
            if(DeviceActivityMonitor.isUserLikelyActive() || !r.refresh() || r.windowId!=initialWindow || !exactInput()) return null
            val button=nodes("tv_search_textview").singleOrNull() ?: return null
            if(!button.refresh()) return null
            val liveBounds=Rect().also(button::getBoundsInScreen)
            val window=Rect().also(r::getBoundsInScreen)
            return button.takeIf { it.isVisibleToUser && it.isEnabled && it.isClickable && it.windowId==initialWindow &&
                label(it).equals("Search",true) && !liveBounds.isEmpty && liveBounds==bounds && window.contains(liveBounds) &&
                co.sanaa.agent.core.OwnerPower(AccessibilityAgentService.instance?.applicationContext ?: return null).isOn() }
        }
        fun resultsReady(): Boolean {
            if(!exactInput() || text("tvl_unified_sug").isNotEmpty()) return false
            val frame = root()?.let(actions::tikTokSoundFrame) ?: return false
            val fields = frame.nodes.filter { it.visible && it.editable }.map {
                TikTokSearchNavigation.Field(it.id,it.text,it.description,false,it.packageName,it.windowId,it.bounds)
            }
            return fields.singleOrNull()?.text == query && TikTokSearchNavigation.canLeave(frame,fields) &&
                frame.nodes.none { frame.usable(it) && it.id == "$PACKAGE:id/tv_search_textview" }
        }
        val submitted=TikTokReadOnlyTransition.await(
            owned={ boundButton()!=null },ready={ resultsReady() },
            semantic={
                // 48.2.4 may acknowledge the button while leaving suggestions visible.
                // Submit only through the focused, freshly proven public query editor.
                val button=boundButton()
                val editor=if(button!=null && inputId=="$PACKAGE:id/jen") boundQuery() else null
                if(editor!=null && editor.isFocused && editor.text?.toString()==query &&
                    editor.windowId==initialWindow && android.os.Build.VERSION.SDK_INT>=30 &&
                    editor.actionList.any { it.id==AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id }) {
                    !DeviceActivityMonitor.isUserLikelyActive() && boundButton()!=null &&
                        editor.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                } else button?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true
            },
            gesture={ boundButton()?.let { actions.tapByPosition(bounds.centerX(),bounds.centerY()) }==true },
            settle={ delay(250) })
        AccessibilityAgentService.instance?.applicationContext?.let { context ->
            EvaluationJournal(context).record("tiktok_search_transition",fields=JSONObject()
                .put("query_hash",ContentHashing.hash(query)).put("results_ready",submitted).put("publication_attempted",false))
        }
        return submitted
    }

    suspend fun discover(
        query: String,
        visitedCaptions: Set<String> = emptySet(),
        acceptCreator: ((String) -> Boolean)? = null,
    ): Boolean {
        if(!search(query)) return false
        return openSearchResult(query,visitedCaptions,acceptCreator)
    }

    /** Reuse the exact previous results after a skip. Do not lose most of the
     * decision budget by returning through Home and typing a second query. */
    internal suspend fun anotherSearchResult(query:String,visited:Set<String>,acceptCreator:(String)->Boolean):Boolean {
        if(visited.isEmpty() || query.isBlank() || !leaveObservedPublicVideo())return false
        delay(700)
        if(DeviceActivityMonitor.isUserLikelyActive() || !refreshProfileTree())return false
        val frame=root()?.let(actions::tikTokSoundFrame) ?: return false
        if(TikTokSearchResultCard.select(frame,query,visited,acceptCreator)==null)return false
        discoveryStage("bound_grid_reused")
        return openSearchResult(query,visited,acceptCreator)
    }

    // A results tile can abbreviate the caption shown on the video. This
    // transient preview is only for avoiding a repeat, never for a send.
    internal var openedCardCaption: String? = null
        private set

    private suspend fun openSearchResult(query:String,visitedCaptions:Set<String>,acceptCreator:((String)->Boolean)?):Boolean {
        openedCardCaption=null
        var resultScrolls=0
        for(attempt in 0 until 12) {
            if(!co.sanaa.agent.core.OwnerPower(AccessibilityAgentService.instance?.applicationContext ?: return false).isOn() ||
                co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive())return false
            AccessibilityAgentService.instance?.refreshScreenObservation()
            root()?.refresh()
            val cards=nodes("desc").filter { it.refresh() && it.isVisibleToUser && it.text?.toString().orEmpty().length>=20 }
            if(cards.isNotEmpty()) {
                val initial=root() ?: return false
                val originalWindow=initial.windowId
                val captured=actions.tikTokSoundFrame(initial) ?: return false
                val selected=TikTokSearchResultCard.select(captured, query, visitedCaptions, acceptCreator ?: { true })
                // On 48.2.4 the captions can mount before creator rows, and a
                // suggestion strip moves the grid once more. Re-read before
                // scrolling. A changed query or window cannot reuse this card.
                if (captured.nodes.any { it.id=="$PACKAGE:id/jen" && it.visible } && attempt<3) {
                    if (captured.nodes.singleOrNull { it.visible && it.editable }?.text!=query) return false
                    delay(450)
                    val settled=root() ?: return false
                    if(settled.windowId!=originalWindow || DeviceActivityMonitor.isUserLikelyActive())return false
                    val fresh=actions.tikTokSoundFrame(settled) ?: return false
                    if(!captured.sameWindow(fresh) || fresh.nodes.singleOrNull { it.visible && it.editable }?.text!=query)
                        return false
                    if(selected==null || TikTokSearchResultCard.rebind(fresh,query,selected)==null) {
                        discoveryStage("result_grid_settling")
                        continue
                    }
                }
                val candidate=selected?.let {proof -> cards.singleOrNull {it.text?.toString()==proof.caption}} ?: cards.first()
                val caption=candidate.text?.toString().orEmpty()
                if(selected!=null && caption!=selected.caption)return false
                val control=selected?.control
                // Captured 47 results use an expandable caption inside the video cell.
                // Bind that cell; a caption tap can leave us in the search grid.
                if((acceptCreator!=null || visitedCaptions.isNotEmpty() || captured.nodes.any{it.id in setOf("$PACKAGE:id/hvg","$PACKAGE:id/hy0","$PACKAGE:id/i3_","$PACKAGE:id/jen")}) && control==null) {
                    if(resultScrolls>=2 || !scrollPublicSearchResults(query))return false
                    resultScrolls++
                    delay(500)
                    continue
                }
                val bounds=control?.bounds?.let{Rect(it.left,it.top,it.right,it.bottom)} ?: Rect().also(candidate::getBoundsInScreen)
                fun boundCard(): AccessibilityNodeInfo? {
                    val r=root() ?: return null
                    if(!r.refresh() || r.windowId!=originalWindow || nodes("hu0").singleOrNull()?.text?.toString()!=query) return null
                    val node=if(control!=null) {
                        val live=actions.tikTokSoundFrame(r) ?: return null
                        val fresh=TikTokSearchResultCard.rebind(live,query,selected ?: return null) ?: return null
                        if(fresh.path!=control.path || fresh.bounds!=control.bounds) return null
                        r.findAccessibilityNodeInfosByViewId(fresh.id).singleOrNull{it.refresh() && Rect().also(it::getBoundsInScreen)==bounds}
                    } else nodes("desc").singleOrNull { it.refresh() && it.text?.toString()==caption && Rect().also(it::getBoundsInScreen)==bounds }
                    if(node==null) return null
                    val window=Rect().also(r::getBoundsInScreen)
                    return node.takeIf { it.isVisibleToUser && it.isEnabled && it.windowId==originalWindow && !bounds.isEmpty &&
                        window.contains(bounds) && co.sanaa.agent.core.OwnerPower(
                            AccessibilityAgentService.instance?.applicationContext ?: return null).isOn() }
                }
                val opened=TikTokReadOnlyTransition.await(
                    owned={ boundCard()!=null },
                    ready={ root()!=null && nodes("hu0").isEmpty() &&
                        (text("desc").size==1 && (nodes("user_avatar").isNotEmpty() || nodes("eli").isNotEmpty()) ||
                            expandedReader()!=null) },
                    semantic={ boundCard()?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true },
                    gesture={ boundCard()?.let { actions.tapByPosition(bounds.centerX(),bounds.top+(bounds.height()/3)) }==true },
                    settle={ delay(250) })
                if(opened) openedCardCaption=selected?.caption
                discoveryStage(if(opened) "result_video_opened" else "result_transition_held")
                return opened
            }
            delay(500)
        }
        return false
    }
    private fun scrollPublicSearchResults(query:String):Boolean {
        val service=AccessibilityAgentService.instance ?: return false
        if(!OwnerPower(service.applicationContext).isOn() || DeviceActivityMonitor.isUserLikelyActive())return false
        val before=root()?.let(actions::tikTokSoundFrame) ?: return false
        val target=TikTokSearchResultCard.scroll(before,query) ?: return false
        val liveRoot=root() ?: return false
        val live=actions.tikTokSoundFrame(liveRoot) ?: return false
        if(!before.sameWindow(live) || TikTokSearchResultCard.scroll(live,query)!=target)return false
        val list=liveRoot.findAccessibilityNodeInfosByViewId(target.id).singleOrNull {it.isVisibleToUser && it.isScrollable} ?: return false
        if(!list.refresh() || !list.isEnabled || list.windowId!=target.windowId ||
            Rect().also(list::getBoundsInScreen)!=Rect(target.bounds.left,target.bounds.top,target.bounds.right,target.bounds.bottom) ||
            !OwnerPower(service.applicationContext).isOn() || DeviceActivityMonitor.isUserLikelyActive())return false
        val accepted=list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        EvaluationJournal(service.applicationContext).record("tiktok_search_results_read_scroll",fields=JSONObject()
            .put("query_hash",ContentHashing.hash(query)).put("scroll_accepted",accepted).put("publication_attempted",false))
        return accepted
    }
    private fun expandedReader(): Post? {
        val r=root() ?: return null
        if(r.findAccessibilityNodeInfosByViewId("$PACKAGE:id/ss6").any {it.isVisibleToUser}) {
            val content=photoReader(r) ?: return null
            return Post(content.creator,content.caption,content.comments)
        }
        val editorPresent=TikTokCommentSheetReturn.EDITOR_IDS.any { id ->
            r.findAccessibilityNodeInfosByViewId(id).any { it.isVisibleToUser }
        }
        val evidence=TikTokExpandedReaderEvidence.readWhenPresent(editorPresent,
            frame={actions.tikTokSoundFrame(r)},placeholderShown={emptyCommentPlaceholder(r)}) ?: return null
        return Post(evidence.creator,evidence.caption,evidence.comments)
    }
    private fun photoReader(r:AccessibilityNodeInfo,allowDisabledMetadata:Boolean=false,
        frame:TikTokSoundSelection.Frame?=actions.tikTokSoundFrame(r)):TikTokPublicPhotoReader.Proof? {
        val placeholder=r.findAccessibilityNodeInfosByViewId("$PACKAGE:id/ss6").singleOrNull {it.isVisibleToUser}
            ?.let {TikTokCommentHint.shown(it.isShowingHintText,it.hintText?.toString(),it.text?.toString())} == true
        val inactive=all(r).filter {it.isVisibleToUser && it.isEditable && !it.isEnabled}
        val inactiveEmpty=inactive.isNotEmpty() && inactive.all {it.text.isNullOrBlank() ||
            TikTokCommentHint.shown(it.isShowingHintText,it.hintText?.toString(),it.text?.toString())}
        return TikTokPublicPhotoReader.read(frame,placeholder,allowDisabledMetadata,inactiveEmpty)
    }
    suspend fun readPost(): Post? {
        if(nodes("hu0").isNotEmpty()) return null
        // Home can become selected before TikTok populates the feed. Wait for
        // both post fields instead of treating its empty shell as a bad caption.
        // Only an actual description can be expanded, and only once.
        var expanded=false
        var caption: String? = null
        var creator: String? = null
        for(wait in 0 until 20) {
            if(root()==null) break
            expandedReader()?.let { return it }
            caption=TikTokSocialText.caption(::text)
            creator=TikTokSocialText.creator(::text)
            if(caption!=null && creator!=null) break
            if(!expanded && caption==null) nodes("desc").singleOrNull()?.let {
                expanded=tap(it)
            }
            delay(400)
        }
        if (caption == null || creator == null) {
            android.util.Log.i("SanaaAgentSocial", "Post unreadable: package=${root()?.packageName} desc=${text("desc").size} old_expanded=${text("efv").size} new_body=${text("skr").size} old_creator=${text("user_name").size} new_creator=${text("k2w").size} avatar=${nodes("user_avatar").size}")
            return null
        }
        return Post(creator,caption,text("f15").take(8).map { it.take(240) })
    }
    private fun samePost(post: Post): Boolean {
        expandedReader()?.let { return it.creator==post.creator && it.caption==post.caption }
        return TikTokSocialText.creator(::text)==post.creator && TikTokSocialText.caption(::text)==post.caption
    }
    /** A completed gesture is only a bounded seek, never proof of a new post or send.
     * Captionless feed items cannot supply model context; move past at most one per
     * caller iteration, then require readPost() again before any decision. */
    suspend fun skipUnreadableFeedPost(): Boolean {
        if(root()==null) return false
        val values=visible()
        if(!TikTokFeedReadiness.canSkipUnreadable(
                feedReady=homeVisible(), avatarPresent=nodes("user_avatar").size==1,
                ownerHeaderPresent=ownerHeaderHandle(values)!=null,
                readablePostPresent=TikTokSocialText.caption(::text)!=null && TikTokSocialText.creator(::text)!=null,
                warningPresent=PostingAccountWarning.reason(values.map(::label))!=null)) return false
        if(!actions.swipeUpForPostNavigation(PACKAGE)) return false
        delay(600)
        return root()!=null
    }

    suspend fun next(): Boolean {
        if(root()==null || PostingAccountWarning.reason(visible().map(::label))!=null) return false
        fun identity(navigationOnly:Boolean=false):TikTokPostAdvance.Identity? {
            expandedReader()?.let { return TikTokPostAdvance.Identity(it.creator,it.caption) }
            val creator=TikTokSocialText.creator(::text) ?: return null
            val caption=(if(navigationOnly) TikTokSocialText.navigationCaption(::text)
                else TikTokSocialText.caption(::text)) ?: return null
            return TikTokPostAdvance.Identity(creator,caption)
        }
        var before=identity(navigationOnly=true) ?: return false
        suspend fun advanced():Boolean {
            repeat(10) {
                if(root()==null) return false
                if(TikTokPostAdvance.changed(before,identity(navigationOnly=true))) return true
                delay(400)
            }
            return false
        }
        // Expanded photo captions can consume the swipe as a text scroll. Collapse
        // the unique visible affordance first; never interpret animation as navigation.
        val less=visible().filter { label(it).equals("less",true) }.singleOrNull()
        val close=nodes("ywb").singleOrNull()
        if(expandedReader()!=null) {
            if(!dismissObservedCommentSheet())return false
            delay(400)
        } else if(less!=null) { tap(less);delay(400) }
        else if(close!=null) { tap(close);delay(400) }
        else if(TikTokSocialText.expandedSheetVisible(::text)) { actions.globalBack();delay(400) }
        if(root()==null || (text("desc").isEmpty() && !homeVisible())) return false
        // Collapsing deliberately creates an incomplete preview. It can anchor a
        // swipe, but readPost() still requires full text before any decision/send.
        before=identity(navigationOnly=true) ?: return false
        if(actions.swipeUpForPostNavigation(PACKAGE) && advanced()) return true
        if(root()==null || !home()) return false
        if(TikTokPostAdvance.changed(before,identity(navigationOnly=true))) return true
        return actions.swipeUpForPostNavigation(PACKAGE) && advanced()
    }
    private fun commentEntry(): AccessibilityNodeInfo? {
        val r = root() ?: return null
        val specific = (TikTokSocialControls.ids("l8h").filter { it != "v_touch_area" }
            .flatMap { r.findAccessibilityNodeInfosByViewId("$PACKAGE:id/$it") }
            .filter { it.isVisibleToUser } + TikTokCommentEntryChoice.OBSERVED_BUTTON_IDS
            .flatMap { r.findAccessibilityNodeInfosByViewId("$PACKAGE:id/$it") }
            .filter { it.isVisibleToUser && it.isEnabled && it.isClickable && TikTokCommentEntryChoice.observedCommentButton(
                it.viewIdResourceName.orEmpty(), it.className?.toString().orEmpty(), it.contentDescription?.toString().orEmpty()) }).distinct()
        val inline = r.findAccessibilityNodeInfosByViewId("$PACKAGE:id/v_touch_area")
            .filter { it.isVisibleToUser && TikTokCommentEntryChoice.inlineCommentLabel(all(it).map(::label)) }.distinct()
        return when (TikTokCommentEntryChoice.choose(specific.size, inline.size)) {
            TikTokCommentEntryChoice.Choice.SPECIFIC -> specific.single()
            TikTokCommentEntryChoice.Choice.INLINE -> inline.single()
            TikTokCommentEntryChoice.Choice.NONE -> null
        }
    }
    internal var commentHoldStage: String? = null
        private set
    private var dispatchedCommentWindow: Pair<String,Int>? = null
    @RequiresTransaction(reason = "public TikTok comment")
    suspend fun comment(post: Post, response: String): Boolean {
        dispatchedCommentWindow = null
        commentHoldStage = null
        fun ownerAllowsEditing() = AccessibilityAgentService.instance?.applicationContext?.let {
            OwnerPower(it).isOn() && !DeviceActivityMonitor.isUserLikelyActive()
        } == true
        var stagedObservation: TikTokSoundSelection.Frame? = null
        var nativeReason = "not_observed"
        fun held(stage: String, stagedTextCleared: Boolean = false): Boolean {
            commentHoldStage = stage
            android.util.Log.i("SanaaAgentSocial", "Comment held before dispatch: stage=$stage")
            AccessibilityAgentService.instance?.applicationContext?.let { context ->
                if (stage in setOf("comment_entry_unavailable_or_ambiguous","comment_editor_unavailable_or_ambiguous",
                        "tablet_composer_not_bound","comment_composer_not_bound")) {
                    // Capture structure before clearing our draft. Never export its contents.
                    val frame = stagedObservation ?: root()?.let(actions::tikTokSoundFrame)
                    co.sanaa.agent.core.EvaluationJournal(context).record("tiktok_comment_entry_frame", post.key,
                        org.json.JSONObject().put("package", frame?.packageName.orEmpty())
                            .put("window_id", frame?.windowId ?: -1).put("stage",stage)
                            .put("before_clear",stagedObservation!=null)
                            .put("native_observation", nativeReason)
                            .put("visible_editors", frame?.nodes?.count { it.visible && it.editable })
                            .put("disabled_editors", frame?.nodes?.count { it.visible && it.editable && !it.enabled })
                            .put("nodes", org.json.JSONArray(frame?.nodes.orEmpty().filter { frame?.usable(it) == true }.map { node ->
                                val label = "${node.text} ${node.description}".lowercase()
                                org.json.JSONObject().put("id", node.id).put("path", node.path).put("parent", node.parent)
                                    .put("class", node.className).put("clickable", node.clickable).put("editable", node.editable)
                                    .put("send_action",node.clickLabel.trim() in setOf("Send","Send comment","Post comment"))
                                    .put("send_label", node.description=="Send").put("send_text",node.text=="Send")
                                    .put("staged_match",node.editable && node.text==response)
                                    .put("comment_label", "comment" in label).put("reply_label", "reply" in label)
                                    .put("count_label",TikTokCommentEntryChoice.visibleCommentCount(node.text))
                                    .put("comment_prompt",TikTokCommentEntryChoice.inlineCommentLabel(listOf(node.text)))
                                    .put("left", node.bounds.left).put("top", node.bounds.top)
                                    .put("right", node.bounds.right).put("bottom", node.bounds.bottom)
                            })).put("publication_attempted", false))
                }
                co.sanaa.agent.core.EvaluationJournal(context).record("tiktok_comment_pre_dispatch_held", post.key,
                    org.json.JSONObject().put("stage",stage).put("staged_text_clear_accepted", stagedTextCleared))
            }
            return false
        }
        if(!samePost(post)) return held("post_identity_changed_or_unreadable")
        val originalPhotoWindow=root()?.takeIf {photoReader(it)?.let {p -> p.creator==post.creator && p.caption==post.caption}==true}?.windowId
        fun photoStillBound():Boolean {
            if(originalPhotoWindow==null)return false
            return AccessibilityAgentService.instance?.windows.orEmpty().any {window ->
                val r=window.root ?: return@any false
                r.windowId==originalPhotoWindow && r.refresh() && photoReader(r,allowDisabledMetadata=true)?.let {
                    it.creator==post.creator && it.caption==post.caption } == true
            }
        }
        fun alreadyVisible() = (TikTokRecentComment.bodyIds + "f15").any { id ->
            text(id).any { ContentHashing.normalize(it) == ContentHashing.normalize(response) }
        }
        if (response.isBlank() || alreadyVisible()) return held("matching_comment_already_visible")
        val entry=commentEntry() ?: return held("comment_entry_unavailable_or_ambiguous")
        val phone=entry.viewIdResourceName=="$PACKAGE:id/g_d"
        if (!entry.refresh() || !samePost(post)) return held("post_changed_before_comment_open")
        if (commentEntry()!=entry || !ownerAllowsEditing()) return held("comment_entry_unavailable_or_ambiguous")
        if(!tap(entry)) return held("comment_entry_tap_failed")
        fun tabletEditor():AccessibilityNodeInfo? {
            val live=root() ?: return null
            val node=live.findAccessibilityNodeInfosByViewId("$PACKAGE:id/es8").distinct().singleOrNull {
                it.isVisibleToUser && it.windowId==live.windowId && it.isEnabled && it.isEditable && it.isClickable
            } ?: return null
            if(!node.refresh() || node.isFocused || !TikTokCommentHint.shown(node.isShowingHintText,
                    node.hintText?.toString(),node.text?.toString()))return null
            val frame=actions.tikTokSoundFrame(live) ?: return null
            val expected=TikTokCommentEntryChoice.tabletSheet(frame,true) ?: return null
            val b=expected.bounds
            return node.takeIf { Rect().also(node::getBoundsInScreen)==Rect(b.left,b.top,b.right,b.bottom) }
        }
        var editor: AccessibilityNodeInfo? = null
        for(wait in 0 until 20) {
            if(wait%4==3) AccessibilityAgentService.instance?.refreshScreenObservation()
            editor=if(phone)nodes("g4y").singleOrNull { it.isEditable && it.isClickable && it.isEnabled &&
                it.isVisibleToUser && it.windowId==root()?.windowId } else nodes("eg4").singleOrNull { it.isEditable && it.isEnabled && it.isClickable }
                ?: tabletEditor()
            if(editor != null) break
            delay(250)
        }
        val boundEditor=editor ?: return held("comment_editor_unavailable_or_ambiguous")
        fun emptyEditor(node: AccessibilityNodeInfo) = node.text.isNullOrBlank() ||
            TikTokCommentHint.shown(node.isShowingHintText, node.hintText?.toString(), node.text?.toString())
        if (!boundEditor.refresh() || !emptyEditor(boundEditor)) return held("comment_editor_contains_draft")
        val sheetWindow = boundEditor.windowId
        val visibleSheetCount = nodes("wqo").singleOrNull {
            it.windowId == sheetWindow && TikTokCommentEntryChoice.visibleCommentCount(it.text?.toString().orEmpty())
        }
        val sheetProvenBeforeTyping = samePost(post) || visibleSheetCount != null ||
            nodes("comment_header").singleOrNull()?.windowId == sheetWindow
        val tablet=boundEditor.viewIdResourceName=="$PACKAGE:id/es8"
        if(tablet && tabletEditor()!=boundEditor)return held("comment_editor_unavailable_or_ambiguous")
        // OPPO can open either the keyboard or just the comments list. Give
        // auto-focus time to settle before looking for the closed reader twice.
        if (alreadyVisible()) return held("matching_comment_already_visible")
        if (phone) {
            delay(400)
            fun closedSheet(): TikTokSoundSelection.Node? {
                val live = root()?.takeIf { it.windowId == sheetWindow } ?: return null
                val frame = actions.tikTokSoundFrame(live) ?: return null
                if (TikTokRecentComment.conflicts(frame, post.creator, post.caption)) return null
                return TikTokCommentEntryChoice.phoneSheet(frame, emptyCommentPlaceholder(live))
            }
            val focus = closedSheet()
            if (focus != null) {
                val b = focus.bounds
                if (sheetWindow != entry.windowId || closedSheet() != focus || !boundEditor.refresh() ||
                    !boundEditor.isVisibleToUser || !boundEditor.isEnabled || !boundEditor.isClickable ||
                    !boundEditor.isEditable || boundEditor.isFocused || boundEditor.windowId != sheetWindow ||
                    boundEditor.viewIdResourceName != focus.id || boundEditor.packageName?.toString() != PACKAGE ||
                    Rect().also(boundEditor::getBoundsInScreen) != Rect(b.left,b.top,b.right,b.bottom) ||
                    !TikTokCommentHint.shown(boundEditor.isShowingHintText, boundEditor.hintText?.toString(), boundEditor.text?.toString()) ||
                    !ownerAllowsEditing() || !boundEditor.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    return held("comment_editor_focus_failed")
            }
        } else if (!ownerAllowsEditing() || !tap(boundEditor)) return held("comment_editor_focus_failed")
        // The native composer can replace the comment reader altogether. Bind
        // the empty native window that appears once the keyboard and footer settle.
        val delayedFooter=tablet && actions.extraObservation("comment_footer")
        val nativeComposer = kotlinx.coroutines.withTimeoutOrNull(12_000L) {
            repeat(if(delayedFooter) 36 else 24) { attempt ->
                delay(200)
                if (attempt % 3 == 0) AccessibilityAgentService.instance?.refreshScreenObservation()
                val live = root() ?: return@repeat
                val editorNode = TikTokPhotoCommentComposer.editorIds.flatMap(live::findAccessibilityNodeInfosByViewId)
                    .distinct().singleOrNull { it.isVisibleToUser && it.isEditable && it.isEnabled &&
                        it.isClickable && it.windowId == live.windowId }
                if (editorNode == null) { nativeReason = "editor_not_unique"; return@repeat }
                if (!emptyEditor(editorNode)) { nativeReason = "hint_not_proven"; return@repeat }
                val frame = actions.tikTokSoundFrame(live)
                if (frame == null) { nativeReason = "tree_not_ready"; return@repeat }
                nativeReason = "layout_not_bound"
                if ((!phone || frame.windowId==sheetWindow && editorNode.viewIdResourceName==TikTokPhotoCommentComposer.PHONE_EDITOR) &&
                    (!tablet || frame.windowId==sheetWindow && editorNode.viewIdResourceName==TikTokCommentSheetReturn.TABLET_EDITOR) &&
                    TikTokPhotoCommentComposer.canLeaveEmpty(frame, true) && editorNode.refresh() &&
                    editorNode.isVisibleToUser && editorNode.isEnabled && editorNode.isClickable &&
                    editorNode.isEditable && editorNode.windowId == frame.windowId && emptyEditor(editorNode))
                    return@withTimeoutOrNull frame
            }
            null
        }
        if(phone && nativeComposer==null)return held("comment_composer_not_bound")
        if(alreadyVisible()) return held("matching_comment_already_visible")
        if(tablet && nativeComposer==null)return held("tablet_composer_not_bound")
        // Focus can replace the inline editor with a separate native composer.
        // Use the unique focused editor when both trees are visible during the switch.
        fun liveEditor(): AccessibilityNodeInfo? {
            val live = root() ?: return null
            val candidates = (if (nativeComposer != null) {
                if (live.windowId != nativeComposer.windowId) return null
                TikTokPhotoCommentComposer.editorIds.flatMap(live::findAccessibilityNodeInfosByViewId).distinct()
                    .filter { it.isClickable && it.windowId == nativeComposer.windowId }
            } else nodes("eg4")).filter {
                it.refresh() && it.isVisibleToUser && it.isEditable && it.isEnabled &&
                    (it.isFocused || it.isClickable)
            }
            return (candidates.singleOrNull() ?: candidates.singleOrNull { it.isFocused })
                ?.takeIf { emptyEditor(it) || it.text?.toString() == response }
        }
        val value = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,response) }
        var stagedEditorIdentity: Pair<Int, String>? = null
        var stageReason = "binding_unavailable"
        fun stageResponse(): Boolean {
            stageReason = "editor_changed"
            val current = liveEditor()?.takeIf(::emptyEditor) ?: return false
            stageReason = "composer_changed"
            val controlId = current.viewIdResourceName ?: return false
            if (nativeComposer != null) {
                val frame = root()?.let(actions::tikTokSoundFrame) ?: return false
                if (!nativeComposer.sameWindow(frame) ||
                    ((phone || tablet) && TikTokRecentComment.conflicts(frame, post.creator, post.caption)) ||
                    !TikTokPhotoCommentComposer.canLeaveEmpty(frame, true) ||
                    current.windowId != frame.windowId || controlId !in TikTokPhotoCommentComposer.editorIds) return false
            } else if (!samePost(post) && !photoStillBound() &&
                (!sheetProvenBeforeTyping || current.windowId != sheetWindow)) {
                return false
            }
            stageReason = "owner_or_package_changed"
            if (current.packageName?.toString() != PACKAGE || !ownerAllowsEditing()) return false
            stageReason = "editor_refresh_failed"
            if (!current.refresh() || !current.isVisibleToUser || !current.isEditable || !current.isEnabled ||
                !emptyEditor(current) || current.windowId != root()?.windowId || !ownerAllowsEditing()) return false
            val accepted = current.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, value)
            stageReason = if (accepted) "text_not_observed" else "edit_rejected"
            if (accepted) stagedEditorIdentity = current.windowId to controlId
            return accepted
        }
        fun heldAfterStaging(stage: String): Boolean {
            val current = liveEditor()
            val cleared = current != null && stagedEditorIdentity != null &&
                stagedEditorIdentity == (current.windowId to current.viewIdResourceName) &&
                current.packageName?.toString() == PACKAGE && current.text?.toString() == response &&
                ownerAllowsEditing() && current.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                })
            return held(stage, cleared)
        }
        // The keyboard may reattach after the empty-composer proof. Wait for the
        // exact editor to return without typing, changing focus or touching Send.
        if (nativeComposer != null) {
            for (attempt in 0 until 6) {
                if (liveEditor()?.let(::emptyEditor) == true) break
                delay(200)
                AccessibilityAgentService.instance?.refreshScreenObservation()
            }
        }
        val staged = TikTokReadOnlyTransition.await(
            owned = { liveEditor()!=null && (originalPhotoWindow==null || photoStillBound() || nativeComposer != null) },
            ready = { liveEditor()?.text?.toString()==response },
            semantic = ::stageResponse,
            gesture = {
                // Refocus only our still-empty editor, then recheck the complete
                // post and editor binding before one more text-entry attempt.
                val current = liveEditor()?.takeIf(::emptyEditor)
                if (current != null && ownerAllowsEditing() && current.packageName?.toString()==PACKAGE &&
                    current.windowId == root()?.windowId && current.isClickable && !current.isFocused)
                    current.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                stageResponse()
            },
            settle = { delay(250); AccessibilityAgentService.instance?.refreshScreenObservation() })
        if(!staged || stagedEditorIdentity == null) {
            AccessibilityAgentService.instance?.applicationContext?.let { context ->
                EvaluationJournal(context).record("tiktok_comment_input_check", fields=JSONObject()
                    .put("reason",stageReason).put("native_bound",nativeComposer!=null)
                    .put("native_observation",if(nativeComposer==null) nativeReason else "bound")
                    .put("sheet_proven",sheetProvenBeforeTyping).put("publication_attempted",false))
            }
            return heldAfterStaging("comment_text_not_staged")
        }
        // The TPS comment sheet intentionally hides the underlying feed nodes.
        // It is still bound to the exact post proven immediately before opening;
        // require the unique sheet/editor transition and exact staged text.
        val stagedEditor = liveEditor()
        val sheetBound = when {
            nativeComposer != null -> root()?.let(actions::tikTokSoundFrame)?.let(nativeComposer::sameWindow) == true
            originalPhotoWindow != null -> photoStillBound()
            else -> samePost(post) || (sheetProvenBeforeTyping && stagedEditor?.windowId == sheetWindow) ||
                nodes("comment_header").singleOrNull()?.windowId == stagedEditor?.windowId && stagedEditor != null
        }
        if(!sheetBound || stagedEditor == null || stagedEditor.text?.toString()!=response ||
            stagedEditorIdentity != (stagedEditor.windowId to stagedEditor.viewIdResourceName))
            return heldAfterStaging("comment_sheet_or_staged_text_not_bound")
        // A click without acknowledgement may already have dispatched. Never
        // follow it with a coordinate tap or classify it as safe to repeat.
        fun dispatch(target: AccessibilityNodeInfo): Boolean {
            if (target.packageName?.toString() != PACKAGE || !target.isVisibleToUser ||
                !target.isEnabled || !target.isClickable || target.windowId != root()?.windowId ||
                !ownerAllowsEditing()) return heldAfterStaging("comment_send_control_changed")
            TikTokPublishControl.dispatch { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
            dispatchedCommentWindow = post.key to sheetWindow
            return true
        }
        if(nativeComposer != null || originalPhotoWindow != null) {
            var before=root()?.let(actions::tikTokSoundFrame) ?: return heldAfterStaging("comment_composer_unavailable")
            fun sendIn(frame:TikTokSoundSelection.Frame) = if (nativeComposer != null)
                TikTokPhotoCommentComposer.boundSend(nativeComposer,frame,response)
            else TikTokPhotoCommentComposer.send(frame,response)
            // The editor can acknowledge the draft before the footer finishes relayout.
            // Observe only. Losing the editor, owner, text or window ends the wait.
            if ((tablet || phone) && nativeComposer!=null) {
                for (attempt in 0 until (if(delayedFooter) 8 else 4)) {
                    if (sendIn(before)!=null) break
                    stagedObservation=before
                    if (!nativeComposer.sameWindow(before) || !ownerAllowsEditing()) break
                    delay(300)
                    if (AccessibilityAgentService.instance?.refreshScreenObservation()!=true) break
                    val current=liveEditor() ?: break
                    if (current.windowId!=sheetWindow || current.text?.toString()!=response ||
                        current.viewIdResourceName!=boundEditor.viewIdResourceName || !ownerAllowsEditing()) break
                    val observed=root()?.let(actions::tikTokSoundFrame) ?: break
                    if (!nativeComposer.sameWindow(observed)) break
                    before=observed
                }
            }
            stagedObservation=before
            val send=sendIn(before) ?: return heldAfterStaging("comment_composer_not_bound")
            val live=root() ?: return heldAfterStaging("comment_composer_unavailable")
            val fresh=actions.tikTokSoundFrame(live) ?: return heldAfterStaging("comment_composer_unavailable")
            val destinationStillBound = nativeComposer?.sameWindow(fresh) ?: photoStillBound()
            if(!before.sameWindow(fresh) || sendIn(fresh)!=send || !destinationStillBound ||
                ((phone || tablet) && TikTokRecentComment.conflicts(fresh, post.creator, post.caption)) ||
                stagedEditor.windowId != fresh.windowId || !ownerAllowsEditing())
                return heldAfterStaging("comment_post_or_composer_changed")
            val target=live.findAccessibilityNodeInfosByViewId(send.id).singleOrNull {it.isVisibleToUser && it.isEnabled && it.isClickable}
                ?: return heldAfterStaging("comment_send_control_unavailable_or_ambiguous")
            if(!target.refresh() || target.windowId!=send.windowId || target.viewIdResourceName!=send.id ||
                ((tablet || phone) && (target.text?.toString().orEmpty()!=send.text ||
                    target.contentDescription?.toString().orEmpty()!=send.description ||
                    tikTokButtonClickLabel(target)!=send.clickLabel || !ownerAllowsEditing())) ||
                Rect().also(target::getBoundsInScreen)!=Rect(send.bounds.left,send.bounds.top,send.bounds.right,send.bounds.bottom))
                return heldAfterStaging("comment_send_control_changed")
            return dispatch(target)
        }
        val send=nodes("cz_").singleOrNull()?.takeIf { it.refresh() && it.isEnabled && it.windowId == stagedEditor.windowId }
            ?: return heldAfterStaging("comment_send_control_unavailable_or_ambiguous")
        if (!samePost(post) || liveEditor()?.text?.toString()!=response || nodes("cz_").singleOrNull()!=send)
            return heldAfterStaging("comment_post_or_composer_changed")
        return dispatch(send)
    }
    // Bind both current phone layouts and the tablet row twice, then use
    // the existing profile-handle check. A display name alone cannot verify it.
    private fun currentCommentAuthor(post: Post, response: String): AccessibilityNodeInfo? {
        val window = dispatchedCommentWindow?.takeIf { it.first == post.key }?.second ?: return null
        val initial = root()?.takeIf { it.windowId == window } ?: return null
        if (TikTokRecentComment.bodyIds.none { id -> initial.findAccessibilityNodeInfosByViewId("$PACKAGE:id/$id").any { it.isVisibleToUser } }) return null
        fun author(r: AccessibilityNodeInfo) = actions.tikTokSoundFrame(r)?.let {
            if (TikTokRecentComment.conflicts(it, post.creator, post.caption)) null
            else TikTokRecentComment.author(it, window, response, emptyCommentPlaceholder(r))
        }
        val expected = author(initial) ?: return null
        val live = root() ?: return null
        if (author(live) != expected) return null
        val context = AccessibilityAgentService.instance?.applicationContext ?: return null
        if (!OwnerPower(context).isOn() || DeviceActivityMonitor.isUserLikelyActive()) return null
        return live.findAccessibilityNodeInfosByViewId(expected.id).singleOrNull {
            it.refresh() && it.isVisibleToUser && it.isEnabled && it.isClickable && it.windowId == window &&
                it.text?.toString() == expected.text &&
                Rect().also(it::getBoundsInScreen) == Rect(expected.bounds.left,expected.bounds.top,expected.bounds.right,expected.bounds.bottom)
        }
    }
    // Older readers still expose f15. A repeated display name, a draft, or a
    // pending row may never serve as delivery proof, even during reconciliation.
    private fun legacyCommentAuthor(post: Post, response: String): AccessibilityNodeInfo? {
        val comment = nodes("f15").singleOrNull {
            ContentHashing.normalize(it.text?.toString().orEmpty()) == ContentHashing.normalize(response)
        } ?: return null
        if (!samePost(post) || !comment.refresh() || !comment.isVisibleToUser ||
            comment.isEditable || comment.text?.toString() != response || comment.windowId != root()?.windowId) return null
        var row = comment.parent
        repeat(5) {
            val container = row ?: return null
            fun fields(ids: List<String>) = ids.flatMap { container.findAccessibilityNodeInfosByViewId("$PACKAGE:id/$it") }
                .filter { it.isVisibleToUser && it.windowId == comment.windowId }
            val texts = fields(TikTokSocialControls.ids("f15"))
            val statuses = fields(TikTokSocialControls.ids("ekn"))
            if (texts.singleOrNull() != comment || statuses.any {
                TikTokRecentComment.pending(listOf(it.text?.toString().orEmpty(), it.contentDescription?.toString().orEmpty()))
            }) return null
            val authors = fields(listOf("title"))
            if (authors.isNotEmpty() && statuses.isNotEmpty()) {
                return authors.singleOrNull()?.takeIf { it.refresh() && it.isVisibleToUser && it.isEnabled &&
                    it.isClickable && it.windowId == comment.windowId && it.packageName?.toString() == PACKAGE &&
                    !it.text.isNullOrBlank() }
            }
            row = container.parent
        }
        return null
    }
    suspend fun verify(post: Post,response: String,ownName: String,ownHandle: String = ""): VerificationEvidence {
        fun permitted() = AccessibilityAgentService.instance?.applicationContext?.let {
            OwnerPower(it).isOn() && !DeviceActivityMonitor.isUserLikelyActive()
        } == true
        fun currentSheet() = nodes("eut").isNotEmpty() || nodes("g3s").isNotEmpty() || nodes("eu5").isNotEmpty()
        if (response.isBlank() || !ownHandle.matches(Regex("@[A-Za-z0-9._]{2,40}")))
            return VerificationEvidence.impossible("Expected comment or account unavailable", PACKAGE)
        var emptyComposerReturns=0
        repeat(12) {
            if(root()==null || !permitted()) return VerificationEvidence.impossible("TikTok foreground or control lost",PACKAGE)
            if(emptyComposerReturns<2 && dismissEmptyNativeCommentComposer()) {
                emptyComposerReturns++;delay(250);return@repeat
            }
            root()?.takeIf { !currentSheet() && nodes("f15").none { n -> n.text?.toString() == response } &&
                it.findAccessibilityNodeInfosByViewId("$PACKAGE:id/ss6").any { n -> n.isVisibleToUser }
            }?.let { r ->
                val current=photoReader(r)
                if(current==null || current.creator!=post.creator || current.caption!=post.caption)
                    return VerificationEvidence.impossible("TikTok photo post identity changed or unreadable",PACKAGE)
                // An inline photo footer is not an open comments list. Open the
                // actual reading control, never the composer again during verification.
                val before=actions.tikTokSoundFrame(r)
                val control=current.commentsControl
                val liveRoot=root()
                val live=liveRoot?.let(actions::tikTokSoundFrame)
                if(control!=null && before!=null && liveRoot!=null && live!=null && before.sameWindow(live) &&
                    photoReader(liveRoot,frame=live)?.commentsControl==control &&
                    photoReader(liveRoot)?.let {it.creator==post.creator && it.caption==post.caption}==true &&
                    OwnerPower(AccessibilityAgentService.instance?.applicationContext ?: return VerificationEvidence.impossible("Accessibility lost",PACKAGE)).isOn() &&
                    !DeviceActivityMonitor.isUserLikelyActive()) {
                    val target=liveRoot.findAccessibilityNodeInfosByViewId(control.id).singleOrNull {
                        it.refresh() && it.isVisibleToUser && it.isEnabled && it.isClickable && it.windowId==control.windowId &&
                            Rect().also(it::getBoundsInScreen)==Rect(control.bounds.left,control.bounds.top,control.bounds.right,control.bounds.bottom)}
                    if(target!=null && tap(target)) {delay(350);return@repeat}
                }
            }
            val commentSurface = currentSheet() || nodes("eg4").isNotEmpty() || nodes("comment_header").isNotEmpty()
            if(!commentSurface) {
                val reopened=readPost()
                if(reopened!=null && reopened.key!=post.key)
                    return VerificationEvidence.impossible("TikTok post identity changed",PACKAGE)
                if(!samePost(post)) { delay(500); return@repeat }
                val entry=commentEntry()
                if(entry==null || !permitted() || !samePost(post) || commentEntry()!=entry ||
                    !entry.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { delay(500);return@repeat }
                delay(500)
            }
            val modern = currentSheet()
            val author = if (modern) currentCommentAuthor(post,response) else legacyCommentAuthor(post,response)
            if (author != null && permitted() && author.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                var observedHandle: String? = null
                var matched = false
                for(attempt in 0 until 24) {
                    val r=root() ?: break
                    if (!permitted()) break
                    val bounds=Rect().also(r::getBoundsInScreen)
                    val semantic = TikTokAdaptiveNavigation.ownerHandle(actions.tikTokSoundFrame(r))
                    val directHandles=ownerHandleIds.flatMap { r.findAccessibilityNodeInfosByViewId("$PACKAGE:id/$it") }
                        .filter { node -> node.refresh() && node.isVisibleToUser && node.windowId==r.windowId &&
                            Rect().also(node::getBoundsInScreen).let { bounds.contains(it) && it.bottom < bounds.top+bounds.height()/2 } }
                        .map(::label).filter { it.matches(Regex("@[A-Za-z0-9._]{2,40}")) }.distinct()
                    val handles = (directHandles + listOfNotNull(semantic?.let {
                        it.text.ifBlank { it.description }.trim()
                    })).distinct()
                    val profile = visible()
                    if (!currentSheet() && profile.none { it.isEditable || it.className?.toString()?.endsWith("Dialog")==true } &&
                        co.sanaa.agent.core.social.TikTokProfileIdentity.hasOwnerControls(profile.map(::label))) {
                        observedHandle = handles.singleOrNull()
                        if (observedHandle!=null) {
                            matched=observedHandle.equals(ownHandle,true)
                            break
                        }
                    }
                    delay(350)
                }
                AccessibilityAgentService.instance?.applicationContext?.let { context ->
                    EvaluationJournal(context).record("tiktok_comment_author_check",post.key,JSONObject()
                        .put("matched",matched).put("header_observed",observedHandle!=null).put("publication_attempted",false))
                }
                if (!matched || root()==null || !permitted() || !actions.globalBack())
                    return VerificationEvidence.impossible("Exact comment author handle could not be bound",PACKAGE)
                // A modal comments sheet can hide the entire post. Recheck the
                // exact row before closing it, then bind both creator and caption.
                var closed = false
                repeat(8) {
                    delay(350)
                    if (root()==null || !permitted()) return VerificationEvidence.impossible("Comment context lost", PACKAGE)
                    if (modern && currentSheet()) {
                        if (!closed && currentCommentAuthor(post,response) != null) {
                            if (!dismissObservedCommentSheet())
                                return VerificationEvidence.impossible("Comment sheet changed", PACKAGE)
                            closed = true
                        }
                    } else if ((!modern || closed) && samePost(post)) {
                        return VerificationEvidence(true,0.95,PACKAGE,"exact_comment_author_handle",System.currentTimeMillis())
                    }
                }
                return VerificationEvidence.impossible("Original creator and caption not proven after comment check", PACKAGE)
            }
            delay(500)
        }
        actions.captureScreenshot("tiktok_comment_unverified_${post.key.take(12)}")
        return VerificationEvidence.impossible("Own exact comment was not proven on the bound post",PACKAGE)
    }
}

// Some native buttons expose their purpose only on the Android click action.
internal fun tikTokButtonClickLabel(node:AccessibilityNodeInfo):String {
    if(!node.isClickable || node.className?.toString()!="android.widget.Button")return ""
    val clicks=node.actionList.filter { it.id==AccessibilityNodeInfo.ACTION_CLICK }
    if(clicks.size>1)return "ambiguous"
    return clicks.singleOrNull()?.label?.toString().orEmpty()
}
