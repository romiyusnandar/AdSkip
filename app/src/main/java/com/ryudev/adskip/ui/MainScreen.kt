package com.ryudev.adskip.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ryudev.adskip.AutoSkipService
import com.ryudev.adskip.R
import com.ryudev.adskip.SkipDaySummary
import com.ryudev.adskip.SkipStatsSnapshot
import com.ryudev.adskip.SkipStatsStore
import com.ryudev.adskip.SkipWeekSummary
import com.ryudev.adskip.UpdateManager
import com.ryudev.adskip.isAccessibilityServiceEnabled
import com.ryudev.adskip.ui.components.IosAlertDialog
import com.ryudev.adskip.ui.components.IosGlassTabBar
import com.ryudev.adskip.ui.components.IosGroupedSection
import com.ryudev.adskip.ui.components.IosIconBadge
import com.ryudev.adskip.ui.components.IosInsetDivider
import com.ryudev.adskip.ui.components.IosSegmentedControl
import com.ryudev.adskip.ui.components.IosSwitch
import com.ryudev.adskip.ui.components.IosTabItem
import com.ryudev.adskip.ui.theme.AdSkipTheme
import com.ryudev.adskip.ui.theme.IosTheme

@Composable
fun MainScreen(
    availableUpdate: UpdateManager.UpdateInfo? = null,
    pendingUpdateDialog: UpdateManager.UpdateInfo? = null,
    onShowUpdateDialog: () -> Unit = {},
    onDismissUpdateDialog: () -> Unit = {},
    onConfirmUpdate: () -> Unit = {},
    onCheckUpdateManual: () -> Unit = {},
    onAutoUpdateToggled: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val iosColors = IosTheme.colors

    val appVersion = remember(context) { getAppVersion(context) }
    val isFeatureActive by AutoSkipService.isFeatureEnabled
    val isYouTubeMusicEnabled by AutoSkipService.isYouTubeMusicEnabled
    val isShortsAutoScrollEnabled by AutoSkipService.isShortsAutoScrollEnabled
    val updateStatus by UpdateManager.updateStatusState
    val statsVersion by SkipStatsStore.statsVersion

    var isAutoUpdateEnabled by remember {
        mutableStateOf(UpdateManager.isAutoUpdateEnabled(context))
    }
    var isAccessibilityEnabled by remember {
        mutableStateOf(isAccessibilityServiceEnabled(context, AutoSkipService::class.java))
    }
    var resumeTick by remember { mutableIntStateOf(0) }
    var selectedNavTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedStatsSubTab by rememberSaveable { mutableIntStateOf(0) }
    var showResetStatsDialog by remember { mutableStateOf(false) }

    val statsSnapshot = remember(statsVersion, resumeTick) {
        SkipStatsStore.getSnapshot(context)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isAccessibilityEnabled =
                    isAccessibilityServiceEnabled(context, AutoSkipService::class.java)
                isAutoUpdateEnabled = UpdateManager.isAutoUpdateEnabled(context)
                AutoSkipService.syncFeatureEnabled(context)
                UpdateManager.syncState(context)
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val tabItems = listOf(
        IosTabItem(
            label = stringResource(R.string.nav_dashboard),
            icon = Icons.Default.Home
        ),
        IosTabItem(
            label = stringResource(R.string.nav_stats),
            icon = Icons.Default.DateRange
        ),
        IosTabItem(
            label = stringResource(R.string.nav_youtube),
            icon = Icons.Default.PlayArrow
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(iosColors.groupedBackground)
    ) {
        AnimatedContent(
            targetState = selectedNavTab,
            transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                val spec = tween<IntOffset>(durationMillis = 260, easing = FastOutSlowInEasing)
                val fadeSpec = tween<Float>(durationMillis = 220, easing = FastOutSlowInEasing)
                (slideInHorizontally(animationSpec = spec) { fullWidth -> (fullWidth * 0.14f * direction).toInt() } +
                    fadeIn(animationSpec = fadeSpec)) togetherWith
                    (slideOutHorizontally(animationSpec = spec) { fullWidth -> (-fullWidth * 0.14f * direction).toInt() } +
                        fadeOut(animationSpec = fadeSpec))
            },
            label = "mainTabSlideFade"
        ) { currentTab ->
            when (currentTab) {
                0 -> DashboardTabContent(
                    appVersion = appVersion,
                    isAccessibilityEnabled = isAccessibilityEnabled,
                    isFeatureActive = isFeatureActive,
                    isYouTubeMusicEnabled = isYouTubeMusicEnabled,
                    isShortsAutoScrollEnabled = isShortsAutoScrollEnabled,
                    isAutoUpdateEnabled = isAutoUpdateEnabled,
                    updateStatus = updateStatus,
                    availableUpdate = availableUpdate,
                    todaySummary = statsSnapshot.todaySummary,
                    onOpenAccessibility = { openAccessibilitySettings(context) },
                    onServiceToggled = { AutoSkipService.setFeatureEnabled(context, it) },
                    onYouTubeMusicToggled = { AutoSkipService.setYouTubeMusicEnabled(context, it) },
                    onShortsAutoScrollToggled = { AutoSkipService.setShortsAutoScrollEnabled(context, it) },
                    onAutoUpdateToggled = { enabled ->
                        isAutoUpdateEnabled = enabled
                        onAutoUpdateToggled(enabled)
                    },
                    onCheckUpdateManual = onCheckUpdateManual,
                    onShowUpdateDialog = onShowUpdateDialog,
                    onOpenYouTube = { openYouTube(context) },
                    onOpenYouTubeMusic = { openYouTubeMusic(context) },
                    onOpenStatsTab = { selectedNavTab = 1 }
                )

                else -> StatsTabContent(
                    snapshot = statsSnapshot,
                    selectedSubTab = selectedStatsSubTab,
                    onSubTabSelected = { selectedStatsSubTab = it },
                    onRequestResetHistory = { showResetStatsDialog = true }
                )
            }
        }

        IosGlassTabBar(
            items = tabItems,
            selectedIndex = selectedNavTab,
            onItemClick = { index ->
                if (index == 2) {
                    openYouTube(context)
                } else {
                    selectedNavTab = index
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
        )
    }

    if (pendingUpdateDialog != null) {
        IosAlertDialog(
            title = stringResource(R.string.update_dialog_title),
            message = stringResource(
                R.string.update_dialog_message,
                pendingUpdateDialog.newVersion
            ),
            confirmText = stringResource(R.string.update_action),
            dismissText = stringResource(R.string.later_action),
            onConfirm = onConfirmUpdate,
            onDismiss = onDismissUpdateDialog
        )
    }

    if (showResetStatsDialog) {
        IosAlertDialog(
            title = stringResource(R.string.reset_stats_dialog_title),
            message = stringResource(R.string.reset_stats_dialog_message),
            confirmText = stringResource(R.string.reset_stats_confirm),
            dismissText = stringResource(R.string.cancel_action),
            isDestructiveConfirm = true,
            onConfirm = {
                showResetStatsDialog = false
                SkipStatsStore.clearHistory(context)
                Toast.makeText(
                    context,
                    context.getString(R.string.reset_stats_done),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDismiss = { showResetStatsDialog = false }
        )
    }
}

@Composable
private fun DashboardTabContent(
    appVersion: String,
    isAccessibilityEnabled: Boolean,
    isFeatureActive: Boolean,
    isYouTubeMusicEnabled: Boolean,
    isShortsAutoScrollEnabled: Boolean,
    isAutoUpdateEnabled: Boolean,
    updateStatus: String,
    availableUpdate: UpdateManager.UpdateInfo?,
    todaySummary: SkipDaySummary,
    onOpenAccessibility: () -> Unit,
    onServiceToggled: (Boolean) -> Unit,
    onYouTubeMusicToggled: (Boolean) -> Unit,
    onShortsAutoScrollToggled: (Boolean) -> Unit,
    onAutoUpdateToggled: (Boolean) -> Unit,
    onCheckUpdateManual: () -> Unit,
    onShowUpdateDialog: () -> Unit,
    onOpenYouTube: () -> Unit,
    onOpenYouTubeMusic: () -> Unit,
    onOpenStatsTab: () -> Unit
) {
    val iosColors = IosTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        // iOS Large Title Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                color = iosColors.labelPrimary
            )

            Surface(
                shape = CircleShape,
                color = iosColors.tertiaryFill
            ) {
                Text(
                    text = "v$appVersion",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = iosColors.labelSecondary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = stringResource(R.string.hero_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = iosColors.labelSecondary
        )

        Spacer(modifier = Modifier.height(22.dp))

        // System Status Section
        IosGroupedSection(
            header = stringResource(R.string.status_system)
        ) {
            AccessibilityStatusRow(
                isEnabled = isAccessibilityEnabled,
                onClick = onOpenAccessibility
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Today Skip Summary (Focused on Today on Home screen)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.skip_stats_today).uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = iosColors.labelSecondary
            )
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onOpenStatsTab)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.skip_stats_view_all),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = iosColors.blue
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = iosColors.blue,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        TodayStatsCard(todaySummary = todaySummary)

        Spacer(modifier = Modifier.height(20.dp))

        // Controls Section
        val isServiceSwitchChecked = isAccessibilityEnabled && isFeatureActive
        val isCheckingUpdate = updateStatus == UpdateManager.STATUS_CHECKING
        val controlsFooter = if (isAccessibilityEnabled) {
            stringResource(R.string.accessibility_restart_warning)
        } else {
            stringResource(R.string.accessibility_enable_hint)
        }

        IosGroupedSection(
            header = stringResource(R.string.controls_section),
            footer = controlsFooter
        ) {
            IosSettingSwitchRow(
                title = stringResource(R.string.run_service),
                subtitle = when {
                    !isAccessibilityEnabled -> stringResource(R.string.accessibility_enable_hint)
                    isServiceSwitchChecked -> stringResource(R.string.service_state_running)
                    else -> stringResource(R.string.service_state_standby)
                },
                checked = isServiceSwitchChecked,
                enabled = isAccessibilityEnabled,
                icon = Icons.Default.Settings,
                badgeColor = iosColors.blue,
                onCheckedChange = onServiceToggled
            )

            IosInsetDivider()

            IosSettingSwitchRow(
                title = stringResource(R.string.yt_music_title),
                subtitle = if (isYouTubeMusicEnabled) {
                    stringResource(R.string.yt_music_subtitle_on)
                } else {
                    stringResource(R.string.yt_music_subtitle_off)
                },
                checked = isYouTubeMusicEnabled,
                enabled = isAccessibilityEnabled,
                icon = Icons.Default.PlayArrow,
                badgeColor = iosColors.orange,
                onCheckedChange = onYouTubeMusicToggled
            )

            IosInsetDivider()

            IosSettingSwitchRow(
                title = stringResource(R.string.shorts_auto_scroll_title),
                subtitle = if (isShortsAutoScrollEnabled) {
                    stringResource(R.string.shorts_auto_scroll_subtitle_on)
                } else {
                    stringResource(R.string.shorts_auto_scroll_subtitle_off)
                },
                checked = isShortsAutoScrollEnabled,
                enabled = isAccessibilityEnabled,
                icon = Icons.Default.PlayArrow,
                badgeColor = iosColors.red,
                onCheckedChange = onShortsAutoScrollToggled
            )

            IosInsetDivider()

            IosSettingSwitchRow(
                title = stringResource(R.string.auto_update_title),
                subtitle = if (isAutoUpdateEnabled) {
                    stringResource(updateStatusToTextRes(updateStatus))
                } else {
                    stringResource(R.string.auto_update_status_disabled)
                },
                checked = isAutoUpdateEnabled,
                enabled = true,
                icon = Icons.Default.Refresh,
                badgeColor = iosColors.indigo,
                onCheckedChange = onAutoUpdateToggled
            )

            IosInsetDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isCheckingUpdate, onClick = onCheckUpdateManual)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IosIconBadge(
                    icon = Icons.Default.Refresh,
                    backgroundColor = iosColors.blue
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = if (isCheckingUpdate) {
                        stringResource(R.string.auto_update_status_checking)
                    } else {
                        stringResource(R.string.check_update_now)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = iosColors.blue,
                    modifier = Modifier.weight(1f)
                )
                if (isCheckingUpdate) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = iosColors.blue
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = iosColors.labelTertiary
                    )
                }
            }
        }

        // Manual Update Banner (only when Auto Update is off & update is found)
        AnimatedVisibility(
            visible = !isAutoUpdateEnabled && availableUpdate != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            if (availableUpdate != null) {
                Column {
                    Spacer(modifier = Modifier.height(20.dp))
                    IosGroupedSection {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IosIconBadge(
                                icon = Icons.Default.Refresh,
                                backgroundColor = iosColors.blue
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(
                                    R.string.manual_update_available_title,
                                    availableUpdate.newVersion
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = iosColors.labelPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Surface(
                                shape = CircleShape,
                                color = iosColors.blue,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable(onClick = onShowUpdateDialog)
                            ) {
                                Text(
                                    text = stringResource(R.string.update_action),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Quick Actions Section
        IosGroupedSection(
            header = stringResource(R.string.quick_actions_section)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenYouTube)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IosIconBadge(
                    icon = Icons.Default.PlayArrow,
                    backgroundColor = iosColors.red
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.open_youtube),
                    style = MaterialTheme.typography.bodyLarge,
                    color = iosColors.labelPrimary,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = iosColors.labelTertiary
                )
            }

            IosInsetDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenYouTubeMusic)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IosIconBadge(
                    icon = Icons.Default.PlayArrow,
                    backgroundColor = iosColors.orange
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.open_yt_music),
                    style = MaterialTheme.typography.bodyLarge,
                    color = iosColors.labelPrimary,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = iosColors.labelTertiary
                )
            }
        }

        Spacer(modifier = Modifier.height(104.dp))
    }
}

@Composable
private fun StatsTabContent(
    snapshot: SkipStatsSnapshot,
    selectedSubTab: Int,
    onSubTabSelected: (Int) -> Unit,
    onRequestResetHistory: () -> Unit
) {
    val iosColors = IosTheme.colors
    val totalSavedFormatted = formatTimeSaved(
        SkipStatsStore.estimateSavedSeconds(snapshot.totalAllTimeInRetention)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        // iOS Large Title Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.nav_stats),
                style = MaterialTheme.typography.displaySmall,
                color = iosColors.labelPrimary
            )

            Surface(
                shape = CircleShape,
                color = iosColors.green.copy(alpha = 0.14f)
            ) {
                Text(
                    text = "${stringResource(R.string.time_saved_label)} ~$totalSavedFormatted",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = iosColors.green,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = stringResource(R.string.skip_stats_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = iosColors.labelSecondary
        )

        Spacer(modifier = Modifier.height(18.dp))

        IosSegmentedControl(
            options = listOf(
                stringResource(R.string.skip_stats_daily),
                stringResource(R.string.skip_stats_weekly_history)
            ),
            selectedIndex = selectedSubTab,
            onOptionSelected = onSubTabSelected
        )

        Spacer(modifier = Modifier.height(16.dp))

        if (selectedSubTab == 0) {
            DailyStatsSection(
                todaySummary = snapshot.todaySummary,
                weeklySummaries = snapshot.weeklySummaries
            )
        } else {
            WeeklyStatsList(weeklySummaries = snapshot.weeklySummaries)
        }

        if (snapshot.totalAllTimeInRetention > 0) {
            Spacer(modifier = Modifier.height(22.dp))
            IosGroupedSection {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onRequestResetHistory)
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.reset_stats_action),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = iosColors.red,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(104.dp))
    }
}

@Composable
private fun DailyStatsSection(
    todaySummary: SkipDaySummary,
    weeklySummaries: List<SkipWeekSummary>
) {
    val recentDays = remember(weeklySummaries, todaySummary) {
        weeklySummaries
            .flatMap { it.days }
            .filter { it.dayStartMillis <= todaySummary.dayStartMillis }
            .sortedByDescending { it.dayStartMillis }
            .take(7)
    }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        TodayStatsCard(todaySummary = todaySummary)

        if (recentDays.isNotEmpty()) {
            val maxDaySkips = recentDays.maxOfOrNull { it.skipCount }?.coerceAtLeast(1) ?: 1

            IosGroupedSection(
                header = stringResource(R.string.skip_stats_last_7_days)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    recentDays.forEachIndexed { idx, daySummary ->
                        DayProgressRow(
                            daySummary = daySummary,
                            maxDaySkips = maxDaySkips,
                            showNote = idx < recentDays.lastIndex && daySummary.notes.isNotEmpty()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AccessibilityStatusRow(
    isEnabled: Boolean,
    onClick: () -> Unit
) {
    val iosColors = IosTheme.colors
    val accentColor = if (isEnabled) iosColors.green else iosColors.red

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IosIconBadge(
            icon = if (isEnabled) Icons.Default.CheckCircle else Icons.Default.Warning,
            backgroundColor = accentColor,
            size = 34.dp
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isEnabled) {
                    stringResource(R.string.accessibility_status_on)
                } else {
                    stringResource(R.string.accessibility_status_off)
                },
                style = MaterialTheme.typography.titleMedium,
                color = iosColors.labelPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (isEnabled) {
                    stringResource(R.string.open_accessibility_settings)
                } else {
                    stringResource(R.string.enable_in_accessibility)
                },
                style = MaterialTheme.typography.bodySmall,
                color = iosColors.labelSecondary
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Surface(
            shape = CircleShape,
            color = accentColor.copy(alpha = 0.14f)
        ) {
            Text(
                text = if (isEnabled) {
                    stringResource(R.string.status_active_badge)
                } else {
                    stringResource(R.string.status_off_badge)
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = accentColor,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }

        Spacer(modifier = Modifier.width(4.dp))

        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = iosColors.labelTertiary
        )
    }
}

@Composable
private fun IosSettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    icon: ImageVector,
    badgeColor: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    val iosColors = IosTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.55f)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IosIconBadge(
            icon = icon,
            backgroundColor = badgeColor
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = iosColors.labelPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = iosColors.labelSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        IosSwitch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun TodayStatsCard(todaySummary: SkipDaySummary) {
    val iosColors = IosTheme.colors
    val savedFormatted = formatTimeSaved(
        SkipStatsStore.estimateSavedSeconds(todaySummary.skipCount)
    )

    IosGroupedSection {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = todaySummary.dayLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = iosColors.labelSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = todaySummary.skipCount.toString(),
                        fontSize = 42.sp,
                        lineHeight = 46.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (todaySummary.skipCount > 0) iosColors.blue else iosColors.labelPrimary,
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontFeatureSettings = "tnum"
                        )
                    )
                    Text(
                        text = stringResource(R.string.skip_stats_today_suffix),
                        style = MaterialTheme.typography.bodyMedium,
                        color = iosColors.labelSecondary
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = iosColors.green.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "${stringResource(R.string.time_saved_label)} ~$savedFormatted",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = iosColors.green,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            IosInsetDivider(startPadding = 0.dp)
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.skip_stats_recent_activity),
                style = MaterialTheme.typography.labelMedium,
                color = iosColors.labelSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))

            if (todaySummary.notes.isEmpty()) {
                Text(
                    text = stringResource(R.string.skip_stats_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = iosColors.labelTertiary
                )
            } else {
                todaySummary.notes.forEach { note ->
                    Row(
                        modifier = Modifier.padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(iosColors.green)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            color = iosColors.labelPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeeklyStatsList(weeklySummaries: List<SkipWeekSummary>) {
    val iosColors = IosTheme.colors

    if (weeklySummaries.all { it.totalSkips == 0 }) {
        IosGroupedSection {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp, horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.skip_stats_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = iosColors.labelSecondary
                )
            }
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        weeklySummaries.forEach { weekSummary ->
            val maxDaySkips = weekSummary.days.maxOfOrNull { it.skipCount }?.coerceAtLeast(1) ?: 1
            val weekSaved = formatTimeSaved(
                SkipStatsStore.estimateSavedSeconds(weekSummary.totalSkips)
            )

            IosGroupedSection {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = weekSummary.weekLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = iosColors.labelPrimary
                            )
                            Text(
                                text = "${stringResource(R.string.time_saved_label)} ~$weekSaved",
                                style = MaterialTheme.typography.labelSmall,
                                color = iosColors.green
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = iosColors.blue.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.skip_stats_week_total,
                                    weekSummary.totalSkips
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = iosColors.blue,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    weekSummary.days.forEachIndexed { idx, daySummary ->
                        DayProgressRow(
                            daySummary = daySummary,
                            maxDaySkips = maxDaySkips,
                            showNote = idx < weekSummary.days.lastIndex && daySummary.notes.isNotEmpty()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DayProgressRow(
    daySummary: SkipDaySummary,
    maxDaySkips: Int,
    showNote: Boolean
) {
    val iosColors = IosTheme.colors
    val fraction = if (daySummary.skipCount == 0) {
        0f
    } else {
        (daySummary.skipCount.toFloat() / maxDaySkips.toFloat()).coerceIn(0.08f, 1f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = daySummary.dayLabel,
            style = MaterialTheme.typography.bodySmall,
            color = iosColors.labelSecondary,
            modifier = Modifier.width(88.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .height(7.dp)
                .clip(CircleShape)
                .background(iosColors.tertiaryFill)
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(7.dp)
                        .clip(CircleShape)
                        .background(iosColors.blue)
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Text(
            text = daySummary.skipCount.toString(),
            style = MaterialTheme.typography.bodySmall.copy(
                fontFeatureSettings = "tnum"
            ),
            fontWeight = if (daySummary.skipCount > 0) FontWeight.SemiBold else FontWeight.Normal,
            color = if (daySummary.skipCount > 0) iosColors.labelPrimary else iosColors.labelTertiary,
            modifier = Modifier.width(28.dp)
        )
    }

    if (showNote) {
        Text(
            text = daySummary.notes.first(),
            style = MaterialTheme.typography.labelSmall,
            color = iosColors.labelTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 88.dp, bottom = 2.dp)
        )
    }
}

@Composable
private fun formatTimeSaved(totalSeconds: Int): String {
    val safeSeconds = totalSeconds.coerceAtLeast(0)
    val hours = safeSeconds / 3600
    val minutes = (safeSeconds % 3600) / 60
    val seconds = safeSeconds % 60

    return when {
        hours > 0 -> stringResource(R.string.time_saved_hours_minutes, hours, minutes)
        minutes > 0 && seconds > 0 -> stringResource(R.string.time_saved_minutes_seconds, minutes, seconds)
        minutes > 0 -> stringResource(R.string.time_saved_minutes, minutes)
        else -> stringResource(R.string.time_saved_seconds, seconds)
    }
}

private fun updateStatusToTextRes(status: String): Int {
    return when (status) {
        UpdateManager.STATUS_CHECKING -> R.string.auto_update_status_checking
        UpdateManager.STATUS_DOWNLOADING -> R.string.auto_update_status_downloading
        UpdateManager.STATUS_READY -> R.string.auto_update_status_ready
        UpdateManager.STATUS_WAITING_PERMISSION -> R.string.auto_update_status_waiting_permission
        UpdateManager.STATUS_ERROR -> R.string.auto_update_status_error
        else -> R.string.auto_update_status_enabled
    }
}

private fun getAppVersion(context: Context): String {
    return try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    } catch (_: Exception) {
        "0"
    }
}

private fun openAccessibilitySettings(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }.onFailure {
        Toast.makeText(
            context,
            context.getString(R.string.open_accessibility_settings),
            Toast.LENGTH_SHORT
        ).show()
    }
}

private fun openYouTube(context: Context) {
    val appIntent = context.packageManager.getLaunchIntentForPackage("com.google.android.youtube")
    if (appIntent != null) {
        runCatching { context.startActivity(appIntent) }
        return
    }

    val webIntent = Intent(Intent.ACTION_VIEW, "https://www.youtube.com".toUri())
    runCatching { context.startActivity(webIntent) }
}

private fun openYouTubeMusic(context: Context) {
    val appIntent = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.youtube.music")
    if (appIntent != null) {
        runCatching { context.startActivity(appIntent) }
        return
    }

    val webIntent = Intent(Intent.ACTION_VIEW, "https://music.youtube.com".toUri())
    runCatching { context.startActivity(webIntent) }
}

@Preview(showBackground = true)
@Composable
fun MainScreenPreview() {
    AdSkipTheme {
        MainScreen()
    }
}
