package com.ryudev.adskip

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.NotificationCompat
import androidx.core.content.edit

class AutoSkipService : AccessibilityService() {

    private var cachedSkipKeywords: List<String> = emptyList()
    private var cachedAutoConfirmPromptKeywords: List<String> = emptyList()
    private var cachedAutoConfirmActionKeywords: List<String> = emptyList()
    private var cachedShortsAdKeywords: List<String> = emptyList()

    private val reusableBounds = Rect()
    private var lastScanUptimeMs = 0L
    private var lastClickedNodeKey = ""
    private var lastClickUptimeMs = 0L
    private var lastConfirmUptimeMs = 0L
    private var lastShortsSwipeUptimeMs = 0L
    private var lastShortsProgress = -1f
    private var shortsReachedMidpoint = false
    private var isNotificationShown = false

    companion object {
        const val ACTION_DISABLE_FROM_NOTIFICATION = "com.ryudev.adskip.action.DISABLE_FROM_NOTIFICATION"
        private const val TAG = "AutoSkip"
        private const val CHANNEL_ID = "AdServiceChannel"
        private const val NOTIFICATION_ID = 1
        private const val PREFS_NAME = "adskip_prefs"
        private const val KEY_FEATURE_ENABLED = "feature_enabled"
        private const val KEY_YT_MUSIC_ENABLED = "yt_music_enabled"
        private const val KEY_SHORTS_AUTO_SCROLL_ENABLED = "shorts_auto_scroll_enabled"
        private const val YOUTUBE_PACKAGE = "com.google.android.youtube"
        private const val YOUTUBE_MUSIC_PACKAGE = "com.google.android.apps.youtube.music"
        private const val SCAN_THROTTLE_MS = 350L
        private const val CLICK_COOLDOWN_MS = 1200L
        private const val CONFIRM_COOLDOWN_MS = 1800L
        private const val SHORTS_AD_SWIPE_COOLDOWN_MS = 1800L
        private const val SHORTS_SCROLL_COOLDOWN_MS = 2500L
        private const val SHORTS_SWIPE_DURATION_MS = 240L
        private const val MAX_PARENT_DEPTH = 8
        private const val MAX_SKIP_LABEL_LENGTH = 24
        private const val MAX_SHORTS_AD_LABEL_LENGTH = 28
        private const val MAX_PROGRESS_SCAN_NODES = 120

        private val YOUTUBE_SKIP_VIEW_IDS = listOf(
            "com.google.android.youtube:id/skip_ad_button",
            "com.google.android.youtube:id/skip_ad_button_text",
            "com.google.android.youtube:id/skip_ad_button_container",
            "com.google.android.youtube:id/modern_skip_ad_text",
            "com.google.android.apps.youtube.music:id/skip_ad_button",
            "com.google.android.apps.youtube.music:id/skip_ad_button_text",
            "com.google.android.apps.youtube.music:id/skip_ad_button_container",
            "com.google.android.apps.youtube.music:id/modern_skip_ad_text"
        )

        private val SHORTS_CONTAINER_VIEW_IDS = listOf(
            "com.google.android.youtube:id/reel_recycler",
            "com.google.android.youtube:id/reel_player_page_container",
            "com.google.android.youtube:id/reel_watch_fragment_root",
            "com.google.android.youtube:id/reel_progress_bar"
        )

        private val SHORTS_OVERLAY_VIEW_IDS = listOf(
            "com.google.android.youtube:id/engagement_panel_content",
            "com.google.android.youtube:id/bottom_sheet_list",
            "com.google.android.youtube:id/design_bottom_sheet",
            "com.google.android.youtube:id/comment_composer"
        )

        private val SHORTS_AD_VIEW_IDS = listOf(
            "com.google.android.youtube:id/ad_badge",
            "com.google.android.youtube:id/reel_ad_badge",
            "com.google.android.youtube:id/sponsored_badge",
            "com.google.android.youtube:id/ad_cta_button",
            "com.google.android.youtube:id/reel_ad_cta_button"
        )

        private val SHORTS_PROGRESS_VIEW_IDS = listOf(
            "com.google.android.youtube:id/reel_progress_bar",
            "com.google.android.youtube:id/scrubber",
            "com.google.android.youtube:id/time_bar"
        )

        private val PAUSED_PLAY_BUTTON_LABELS = listOf(
            "Play video",
            "Putar video",
            "Play",
            "Putar"
        )

        var isFeatureEnabled = mutableStateOf(false)
        var isYouTubeMusicEnabled = mutableStateOf(true)
        var isShortsAutoScrollEnabled = mutableStateOf(true)
        private var onFeatureToggle: ((Boolean) -> Unit)? = null

        fun syncFeatureEnabled(context: Context) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            isFeatureEnabled.value = prefs.getBoolean(KEY_FEATURE_ENABLED, false)
            isYouTubeMusicEnabled.value = prefs.getBoolean(KEY_YT_MUSIC_ENABLED, true)
            isShortsAutoScrollEnabled.value = prefs.getBoolean(KEY_SHORTS_AUTO_SCROLL_ENABLED, true)
        }

        fun setYouTubeMusicEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                putBoolean(KEY_YT_MUSIC_ENABLED, enabled)
            }
            isYouTubeMusicEnabled.value = enabled
        }

        fun setShortsAutoScrollEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                putBoolean(KEY_SHORTS_AUTO_SCROLL_ENABLED, enabled)
            }
            isShortsAutoScrollEnabled.value = enabled
        }

        fun setFeatureEnabled(context: Context, enabled: Boolean) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val previousEnabled = prefs.getBoolean(KEY_FEATURE_ENABLED, false)
            val hasChanged = previousEnabled != enabled

            prefs.edit { putBoolean(KEY_FEATURE_ENABLED, enabled) }
            isFeatureEnabled.value = enabled

            if (!enabled) {
                cancelStatusNotification(context)
            }

            if (hasChanged) {
                onFeatureToggle?.invoke(enabled)
            }
        }

        fun clearStaleNotificationIfNeeded(context: Context) {
            val enabled = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_FEATURE_ENABLED, false)
            if (!enabled) {
                cancelStatusNotification(context)
            }
        }

        private fun cancelStatusNotification(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.cancel(NOTIFICATION_ID)
        }

        internal fun computeProgressRatio(current: Float, min: Float, max: Float): Float? {
            val span = max - min
            if (span <= 0f) return null
            return ((current - min) / span).coerceIn(0f, 1f)
        }

        internal fun isShortsAdBadgeText(candidate: String, keywords: List<String>): Boolean {
            val trimmed = candidate.trim()
            if (trimmed.isEmpty() || trimmed.length > MAX_SHORTS_AD_LABEL_LENGTH) return false
            return keywords.any { keyword ->
                trimmed.equals(keyword, ignoreCase = true) ||
                    trimmed.startsWith("$keyword ·", ignoreCase = true) ||
                    trimmed.startsWith("$keyword •", ignoreCase = true) ||
                    trimmed.startsWith("$keyword -", ignoreCase = true)
            }
        }

        internal fun shouldScrollShortsOnProgress(
            previousProgress: Float,
            currentProgress: Float,
            reachedMidpoint: Boolean
        ): Boolean {
            if (currentProgress >= 0.96f) return true
            if (reachedMidpoint && previousProgress >= 0.75f && currentProgress <= 0.15f) return true
            return false
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        reloadKeywords()
        createNotificationChannel()
        syncFeatureEnabled(this)
        onFeatureToggle = { enabled ->
            if (enabled) showStatusNotification() else hideStatusNotification()
        }

        if (isFeatureEnabled.value) {
            showStatusNotification()
        } else {
            hideStatusNotification()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        reloadKeywords()
    }

    private fun reloadKeywords() {
        cachedSkipKeywords = resources.getStringArray(R.array.skip_keywords)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        cachedAutoConfirmPromptKeywords = resources.getStringArray(R.array.auto_confirm_prompt_keywords)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        cachedAutoConfirmActionKeywords = resources.getStringArray(R.array.auto_confirm_action_keywords)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        cachedShortsAdKeywords = resources.getStringArray(R.array.shorts_ad_keywords)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    private fun showStatusNotification() {
        if (isNotificationShown) return

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, NotificationActionReceiver::class.java).apply {
            action = ACTION_DISABLE_FROM_NOTIFICATION
        }
        val stopPendingIntent = PendingIntent.getBroadcast(
            this,
            1001,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title_active))
            .setContentText(getString(R.string.notification_text_waiting))
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.notification_action_disable),
                stopPendingIntent
            )
            .build()

        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager?.notify(NOTIFICATION_ID, notification)
            isNotificationShown = true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to show service notification: ${e.message}")
            val reason = e.message ?: getString(R.string.generic_unknown_error)
            Toast.makeText(
                this,
                getString(R.string.service_start_failed_with_reason, reason),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun hideStatusNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.cancel(NOTIFICATION_ID)
        isNotificationShown = false
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }

            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(serviceChannel)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!isFeatureEnabled.value || event == null) return

        try {
            val pkg = event.packageName?.toString()
            val isSupportedPackage = pkg == YOUTUBE_PACKAGE ||
                (isYouTubeMusicEnabled.value && pkg == YOUTUBE_MUSIC_PACKAGE)
            if (!isSupportedPackage) return

            val eventType = event.eventType
            val isSupportedEvent = eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
                eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            if (!isSupportedEvent) return

            val now = SystemClock.uptimeMillis()
            if (now - lastScanUptimeMs < SCAN_THROTTLE_MS) return
            lastScanUptimeMs = now

            val rootNode = rootInActiveWindow ?: return
            try {
                if (tryAutoConfirmContinuePrompt(rootNode, now)) {
                    Log.d(TAG, "Continue watching dialog auto-confirmed")
                    return
                }

                // 1. Fast & accurate path: match known YouTube Skip Ad resource IDs
                val matchedById = findAndClickByViewIds(rootNode, now)
                if (matchedById != null) {
                    notifyAdSkipped(matchedById)
                    return
                }

                // 2. Fallback path: match exact/short skip button labels to avoid false clicks on video titles
                for (keyword in cachedSkipKeywords) {
                    val matchedLabel = findAndClickByKeyword(rootNode, keyword, now)
                    if (matchedLabel != null) {
                        notifyAdSkipped(matchedLabel)
                        return
                    }
                }

                // 3. YouTube Shorts: skip Shorts ads immediately & auto-scroll when Short finishes
                if (pkg == YOUTUBE_PACKAGE && isShortsAutoScrollEnabled.value) {
                    handleYouTubeShorts(rootNode, now)
                }
            } finally {
                rootNode.safeRecycle()
            }
        } catch (e: Exception) {
            Log.e(TAG, "onAccessibilityEvent error: ${e.message}", e)
        }
    }

    private fun handleYouTubeShorts(rootNode: AccessibilityNodeInfo, now: Long) {
        if (!isOnYouTubeShorts(rootNode)) {
            resetShortsProgressTracker()
            return
        }

        if (isShortsOverlayOpen(rootNode)) {
            return
        }

        // Priority A: Detect Sponsored / Ad Short and immediately swipe past it
        if (now - lastShortsSwipeUptimeMs >= SHORTS_AD_SWIPE_COOLDOWN_MS && isShortsAd(rootNode)) {
            if (performSwipeUp()) {
                lastShortsSwipeUptimeMs = now
                resetShortsProgressTracker()
                val message = getString(R.string.shorts_ad_skipped)
                SkipStatsStore.recordSkip(this, matchedText = "Shorts Ad", note = message)
                Log.d(TAG, message)
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            }
            return
        }

        // Priority B: Auto-scroll when normal Short reaches end or loops
        if (now - lastShortsSwipeUptimeMs < SHORTS_SCROLL_COOLDOWN_MS) return
        if (isShortsVideoPaused(rootNode)) return

        val progress = findShortsProgressRatio(rootNode) ?: return
        if (progress >= 0.5f) {
            shortsReachedMidpoint = true
        }

        val shouldScroll = shouldScrollShortsOnProgress(
            previousProgress = lastShortsProgress,
            currentProgress = progress,
            reachedMidpoint = shortsReachedMidpoint
        )
        lastShortsProgress = progress

        if (shouldScroll) {
            if (performSwipeUp()) {
                lastShortsSwipeUptimeMs = now
                resetShortsProgressTracker()
                Log.d(TAG, "Auto-scrolled to next YouTube Short (progress=$progress)")
            }
        }
    }

    private fun resetShortsProgressTracker() {
        lastShortsProgress = -1f
        shortsReachedMidpoint = false
    }

    private fun isOnYouTubeShorts(rootNode: AccessibilityNodeInfo): Boolean {
        return hasAnyVisibleViewId(rootNode, SHORTS_CONTAINER_VIEW_IDS)
    }

    private fun isShortsOverlayOpen(rootNode: AccessibilityNodeInfo): Boolean {
        if (hasAnyVisibleViewId(rootNode, SHORTS_OVERLAY_VIEW_IDS)) return true
        val focusedInput = rootNode.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focusedInput != null) {
            val isEditable = focusedInput.isEditable
            focusedInput.safeRecycle()
            if (isEditable) return true
        }
        return false
    }

    private fun isShortsAd(rootNode: AccessibilityNodeInfo): Boolean {
        if (hasAnyVisibleViewId(rootNode, SHORTS_AD_VIEW_IDS)) return true

        for (keyword in cachedShortsAdKeywords) {
            val nodes = rootNode.findAccessibilityNodeInfosByText(keyword)
            try {
                for (node in nodes) {
                    if (!node.isVisibleToUser) continue
                    val label = extractLabel(node) ?: continue
                    if (isShortsAdBadgeText(label, cachedShortsAdKeywords)) {
                        return true
                    }
                }
            } finally {
                nodes.forEach { it.safeRecycle() }
            }
        }
        return false
    }

    private fun isShortsVideoPaused(rootNode: AccessibilityNodeInfo): Boolean {
        for (label in PAUSED_PLAY_BUTTON_LABELS) {
            val nodes = rootNode.findAccessibilityNodeInfosByText(label)
            try {
                for (node in nodes) {
                    if (!node.isVisibleToUser) continue
                    if (matchesExactLabel(node, label)) {
                        return true
                    }
                }
            } finally {
                nodes.forEach { it.safeRecycle() }
            }
        }
        return false
    }

    private fun findShortsProgressRatio(rootNode: AccessibilityNodeInfo): Float? {
        for (viewId in SHORTS_PROGRESS_VIEW_IDS) {
            val nodes = rootNode.findAccessibilityNodeInfosByViewId(viewId)
            try {
                for (node in nodes) {
                    if (!node.isVisibleToUser) continue
                    val range = node.rangeInfo ?: continue
                    val ratio = computeProgressRatio(range.current, range.min, range.max)
                    if (ratio != null) return ratio
                }
            } finally {
                nodes.forEach { it.safeRecycle() }
            }
        }

        // Bounded BFS fallback for SeekBar / ProgressBar with rangeInfo
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        var visited = 0
        for (i in 0 until rootNode.childCount) {
            rootNode.getChild(i)?.let { queue.addLast(it) }
        }

        var foundRatio: Float? = null
        try {
            while (queue.isNotEmpty() && visited < MAX_PROGRESS_SCAN_NODES && foundRatio == null) {
                val node = queue.removeFirst()
                visited++
                try {
                    val className = node.className?.toString().orEmpty()
                    if (node.isVisibleToUser &&
                        (className.contains("SeekBar") || className.contains("ProgressBar"))
                    ) {
                        val range = node.rangeInfo
                        if (range != null) {
                            foundRatio = computeProgressRatio(range.current, range.min, range.max)
                        }
                    }

                    if (foundRatio == null && visited < MAX_PROGRESS_SCAN_NODES) {
                        for (i in 0 until node.childCount) {
                            node.getChild(i)?.let { queue.addLast(it) }
                        }
                    }
                } finally {
                    node.safeRecycle()
                }
            }
        } finally {
            while (queue.isNotEmpty()) {
                queue.removeFirst().safeRecycle()
            }
        }
        return foundRatio
    }

    private fun hasAnyVisibleViewId(rootNode: AccessibilityNodeInfo, viewIds: List<String>): Boolean {
        for (viewId in viewIds) {
            val nodes = rootNode.findAccessibilityNodeInfosByViewId(viewId)
            try {
                if (nodes.any { it.isVisibleToUser }) {
                    return true
                }
            } finally {
                nodes.forEach { it.safeRecycle() }
            }
        }
        return false
    }

    private fun performSwipeUp(): Boolean {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels.toFloat()
        val height = metrics.heightPixels.toFloat()
        if (width <= 0f || height <= 0f) return false

        val centerX = width * 0.5f
        val startY = height * 0.78f
        val endY = height * 0.22f

        val path = Path().apply {
            moveTo(centerX, startY)
            lineTo(centerX, endY)
        }

        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, SHORTS_SWIPE_DURATION_MS))
            .build()

        return dispatchGesture(gesture, null, null)
    }

    private fun notifyAdSkipped(matchedLabel: String) {
        val message = getString(R.string.ad_skipped, matchedLabel)
        SkipStatsStore.recordSkip(this, matchedText = matchedLabel, note = message)
        Log.d(TAG, message)
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun findAndClickByViewIds(rootNode: AccessibilityNodeInfo, now: Long): String? {
        for (viewId in YOUTUBE_SKIP_VIEW_IDS) {
            val nodes = rootNode.findAccessibilityNodeInfosByViewId(viewId)
            try {
                for (node in nodes) {
                    if (!node.isVisibleToUser) continue
                    if (tryClick(node, now)) {
                        return extractLabel(node) ?: "Skip"
                    }
                }
            } finally {
                nodes.forEach { it.safeRecycle() }
            }
        }
        return null
    }

    private fun tryAutoConfirmContinuePrompt(rootNode: AccessibilityNodeInfo, now: Long): Boolean {
        if (now - lastConfirmUptimeMs < CONFIRM_COOLDOWN_MS) return false
        if (!containsAnyKeyword(rootNode, cachedAutoConfirmPromptKeywords)) return false

        if (findAndClickExactAction(rootNode, cachedAutoConfirmActionKeywords, now)) {
            lastConfirmUptimeMs = now
            return true
        }
        return false
    }

    private fun findAndClickExactAction(
        rootNode: AccessibilityNodeInfo,
        actionKeywords: List<String>,
        now: Long
    ): Boolean {
        for (keyword in actionKeywords) {
            val nodes = rootNode.findAccessibilityNodeInfosByText(keyword)
            try {
                for (node in nodes) {
                    if (!node.isVisibleToUser) continue
                    if (!matchesExactLabel(node, keyword)) continue
                    if (tryClick(node, now)) {
                        return true
                    }
                }
            } finally {
                nodes.forEach { it.safeRecycle() }
            }
        }
        return false
    }

    private fun matchesExactLabel(node: AccessibilityNodeInfo, keyword: String): Boolean {
        val expected = keyword.trim()
        if (expected.isEmpty()) return false

        val text = node.text?.toString()?.trim()
        val contentDesc = node.contentDescription?.toString()?.trim()
        return text.equals(expected, ignoreCase = true) ||
            contentDesc.equals(expected, ignoreCase = true)
    }

    private fun isLikelySkipButton(node: AccessibilityNodeInfo, keyword: String): Boolean {
        if (!node.isVisibleToUser) return false
        val text = node.text?.toString()?.trim().orEmpty()
        val contentDesc = node.contentDescription?.toString()?.trim().orEmpty()
        val candidate = when {
            text.isNotEmpty() -> text
            contentDesc.isNotEmpty() -> contentDesc
            else -> return false
        }
        if (candidate.length > MAX_SKIP_LABEL_LENGTH) return false
        return candidate.equals(keyword, ignoreCase = true) ||
            candidate.startsWith("$keyword ", ignoreCase = true)
    }

    private fun extractLabel(node: AccessibilityNodeInfo): String? {
        val text = node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        if (text != null) return text
        return node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun containsAnyKeyword(rootNode: AccessibilityNodeInfo, keywords: List<String>): Boolean {
        for (keyword in keywords) {
            val nodes = rootNode.findAccessibilityNodeInfosByText(keyword)
            try {
                if (nodes.any { it.isVisibleToUser }) {
                    return true
                }
            } finally {
                nodes.forEach { it.safeRecycle() }
            }
        }
        return false
    }

    private fun findAndClickByKeyword(rootNode: AccessibilityNodeInfo, keyword: String, now: Long): String? {
        val nodes = rootNode.findAccessibilityNodeInfosByText(keyword)
        try {
            for (node in nodes) {
                if (!isLikelySkipButton(node, keyword)) continue
                if (tryClick(node, now)) {
                    return extractLabel(node) ?: keyword
                }
            }
        } finally {
            nodes.forEach { it.safeRecycle() }
        }
        return null
    }

    private fun tryClick(node: AccessibilityNodeInfo?, now: Long): Boolean {
        var currentNode = node
        var depth = 0

        try {
            while (currentNode != null && depth <= MAX_PARENT_DEPTH) {
                if (currentNode.isClickable && currentNode.isEnabled) {
                    val nodeKey = buildNodeKey(currentNode)
                    if (nodeKey == lastClickedNodeKey && now - lastClickUptimeMs < CLICK_COOLDOWN_MS) {
                        return false
                    }

                    val clicked = currentNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    if (clicked) {
                        lastClickedNodeKey = nodeKey
                        lastClickUptimeMs = now
                    }
                    return clicked
                }

                val parent = currentNode.parent
                if (currentNode !== node) {
                    currentNode.safeRecycle()
                }
                currentNode = parent
                depth++
            }
            return false
        } finally {
            if (currentNode != null && currentNode !== node) {
                currentNode.safeRecycle()
            }
        }
    }

    private fun buildNodeKey(node: AccessibilityNodeInfo): String {
        node.getBoundsInScreen(reusableBounds)
        return "${node.viewIdResourceName}|${node.text}|${node.contentDescription}|${reusableBounds.flattenToString()}"
    }

    @Suppress("DEPRECATION")
    private fun AccessibilityNodeInfo.safeRecycle() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { recycle() }
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        onFeatureToggle = null
        hideStatusNotification()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        onFeatureToggle = null
        hideStatusNotification()
        super.onDestroy()
    }

    override fun onInterrupt() {
        Toast.makeText(this, getString(R.string.service_interrupted), Toast.LENGTH_SHORT).show()
    }
}
