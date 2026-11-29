package com.ryudev.adskip

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.ryudev.adskip.ui.MainScreen
import com.ryudev.adskip.ui.theme.AdSkipTheme

class MainActivity : ComponentActivity() {
    private lateinit var updateManager: UpdateManager
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private var hasPromptedThisForeground = false
    private var hasCheckedForUpdates = false
    private var lastAutoUpdateEnabled = true
    private var availableUpdate: UpdateManager.UpdateInfo? by mutableStateOf(null)
    private var pendingUpdateDialog: UpdateManager.UpdateInfo? by mutableStateOf(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updateManager = UpdateManager(applicationContext)
        lastAutoUpdateEnabled = UpdateManager.isAutoUpdateEnabled(this)
        UpdateManager.syncState(this)
        AutoSkipService.syncFeatureEnabled(this)
        AutoSkipService.clearStaleNotificationIfNeeded(this)
        enableEdgeToEdge()
        setContent {
            AdSkipTheme {
                MainScreen(
                    availableUpdate = availableUpdate,
                    pendingUpdateDialog = pendingUpdateDialog,
                    onShowUpdateDialog = {
                        pendingUpdateDialog = availableUpdate
                    },
                    onDismissUpdateDialog = {
                        pendingUpdateDialog = null
                    },
                    onConfirmUpdate = {
                        val updateToInstall = pendingUpdateDialog ?: availableUpdate ?: return@MainScreen
                        startUpdateFlow(updateToInstall)
                    },
                    onCheckUpdateManual = {
                        checkForUpdatesManual()
                    },
                    onAutoUpdateToggled = { enabled ->
                        UpdateManager.setAutoUpdateEnabled(this, enabled)
                        if (enabled) {
                            val existingUpdate = availableUpdate
                            if (existingUpdate != null) {
                                availableUpdate = null
                                pendingUpdateDialog = existingUpdate
                            }
                            hasCheckedForUpdates = false
                            checkForUpdatesIfNeeded()
                        } else {
                            pendingUpdateDialog?.let {
                                availableUpdate = it
                                pendingUpdateDialog = null
                            }
                        }
                    }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AutoSkipService.syncFeatureEnabled(this)
        AutoSkipService.clearStaleNotificationIfNeeded(this)
        UpdateManager.syncState(this)
        requestNotificationPermissionIfNeeded()
        checkForUpdatesIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        val currentAutoUpdateEnabled = UpdateManager.isAutoUpdateEnabled(this)
        if (currentAutoUpdateEnabled && !lastAutoUpdateEnabled) {
            hasCheckedForUpdates = false
        }
        lastAutoUpdateEnabled = currentAutoUpdateEnabled

        resumePendingInstallIfPossible()
    }

    override fun onStop() {
        hasPromptedThisForeground = false
        hasCheckedForUpdates = false
        super.onStop()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (hasPromptedThisForeground) return

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            hasPromptedThisForeground = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun checkForUpdatesIfNeeded() {
        if (hasCheckedForUpdates) return
        hasCheckedForUpdates = true

        updateManager.checkForUpdates(
            currentVersion = currentAppVersion(),
            onUpdateAvailable = { update ->
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    UpdateManager.setUpdateStatus(this, UpdateManager.STATUS_IDLE)
                    if (UpdateManager.isAutoUpdateEnabled(this)) {
                        availableUpdate = null
                        pendingUpdateDialog = update
                    } else {
                        availableUpdate = update
                    }
                }
            },
            onUpToDate = {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    availableUpdate = null
                    UpdateManager.setUpdateStatus(this, UpdateManager.STATUS_IDLE)
                }
            },
            onError = { error ->
                runOnUiThread {
                    Log.w("Update", error)
                }
            }
        )
    }

    private fun checkForUpdatesManual() {
        updateManager.checkForUpdates(
            currentVersion = currentAppVersion(),
            onUpdateAvailable = { update ->
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    UpdateManager.setUpdateStatus(this, UpdateManager.STATUS_IDLE)
                    availableUpdate = null
                    pendingUpdateDialog = update
                }
            },
            onUpToDate = {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    availableUpdate = null
                    UpdateManager.setUpdateStatus(this, UpdateManager.STATUS_IDLE)
                    Toast.makeText(
                        this,
                        getString(R.string.check_update_up_to_date),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onError = { error ->
                runOnUiThread {
                    Log.w("Update", error)
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    Toast.makeText(
                        this,
                        getString(R.string.check_update_failed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    private fun resumePendingInstallIfPossible() {
        val pendingUri = updateManager.consumePendingInstallUri() ?: return
        if (updateManager.canInstallPackages()) {
            UpdateManager.setUpdateStatus(this, UpdateManager.STATUS_READY)
            updateManager.installApk(pendingUri)
        } else {
            UpdateManager.setUpdateStatus(this, UpdateManager.STATUS_WAITING_PERMISSION)
            updateManager.savePendingInstallUri(pendingUri)
        }
    }

    private fun startUpdateFlow(update: UpdateManager.UpdateInfo) {
        pendingUpdateDialog = null
        availableUpdate = null
        Toast.makeText(
            this,
            getString(R.string.update_found_downloading, update.newVersion),
            Toast.LENGTH_SHORT
        ).show()
        updateManager.downloadUpdate(update)
    }

    private fun currentAppVersion(): String {
        return try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "0"
        } catch (_: Exception) {
            "0"
        }
    }
}

fun isAccessibilityServiceEnabled(context: Context, service: Class<out AccessibilityService>): Boolean {
    val expectedComponentName = ComponentName(context, service)
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false

    val colonSplitter = TextUtils.SimpleStringSplitter(':')
    colonSplitter.setString(enabledServices)
    while (colonSplitter.hasNext()) {
        val componentName = colonSplitter.next()
        val enabledService = ComponentName.unflattenFromString(componentName)
        if (enabledService != null && enabledService == expectedComponentName) {
            return true
        }
    }
    return false
}
