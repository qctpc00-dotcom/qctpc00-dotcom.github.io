package com.thaicalendar.desk.kiosk

import android.app.Activity
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/**
 * สถานะโหมดหน้าจอหลักของแอป ณ ปัจจุบัน
 */
enum class KioskStatus(val displayThai: String) {
    DEFAULT_LAUNCHER("ตั้งเป็นหน้าจอหลักของเครื่องแล้ว"),
    NOT_SET("ยังไม่ได้ตั้ง"),
}

/**
 * ตัวคุมสถานะ launcher และ intent หน้าจอหลักของเครื่อง
 */
interface KioskController {
    fun isDefaultHomeLauncher(): Boolean
    fun currentStatus(): KioskStatus {
        return if (isDefaultHomeLauncher()) KioskStatus.DEFAULT_LAUNCHER else KioskStatus.NOT_SET
    }

    /** เปิดหน้าต่างขอสิทธิ์หน้าจอหลักของระบบ (API 29+ RoleManager, API 28 HOME_SETTINGS, fallback ACTION_SETTINGS); คืน true หากเปิดหน้าระบบได้ */
    fun requestDefaultHomeLauncher(): Boolean

    /** เปิดหน้าเลือกหน้าจอหลักของระบบ หรือพาออกหน้า Home ของเครื่องเพื่อออกจากโหมดปฏิทิน */
    fun exitCalendarMode()

    /** เปิดหน้าตั้งวันที่และเวลาของระบบ */
    fun openDateSettings()
}

class AndroidKioskController(
    private val activity: Activity,
    private val onRequestRoleIntent: (Intent) -> Unit = { intent ->
        @Suppress("DEPRECATION")
        activity.startActivityForResult(intent, REQUEST_CODE_ROLE_HOME)
    },
) : KioskController {

    override fun isDefaultHomeLauncher(): Boolean =
        isAppDefaultHomeLauncher(activity)

    override fun requestDefaultHomeLauncher(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = activity.getSystemService(RoleManager::class.java)
            if (roleManager != null &&
                roleManager.isRoleAvailable(RoleManager.ROLE_HOME) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            ) {
                try {
                    val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME)
                    onRequestRoleIntent(intent)
                    return true
                } catch (_: Exception) {
                    // ตกไปใช้ ACTION_HOME_SETTINGS ด้านล่าง
                }
            }
        }
        return openHomeSettingsWithFallback()
    }

    override fun exitCalendarMode() {
        val wasDefaultLauncher = isDefaultHomeLauncher()
        val leftApp = if (wasDefaultLauncher) {
            openHomeSettingsWithFallback()
        } else {
            launchSystemHomeLauncher()
        }
        if (!leftApp) {
            try {
                activity.moveTaskToBack(true)
            } catch (_: Exception) {
                // ignore
            }
        }
    }

    override fun openDateSettings() {
        startActivityWithFallback(
            Intent(Settings.ACTION_DATE_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
    }

    private fun openHomeSettingsWithFallback(): Boolean =
        startActivityWithFallback(
            Intent(Settings.ACTION_HOME_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )

    private fun launchSystemHomeLauncher(): Boolean {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val candidates = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.packageManager.queryIntentActivities(
                    homeIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                activity.packageManager.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        } catch (_: Exception) {
            emptyList()
        }
        val externalHome = candidates.firstOrNull {
            it.activityInfo != null && it.activityInfo.packageName != activity.packageName
        }?.activityInfo
        if (externalHome != null) {
            val targetIntent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .setComponent(ComponentName(externalHome.packageName, externalHome.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                activity.startActivity(targetIntent)
                return true
            } catch (_: Exception) {
                // ตกไปใช้ moveTaskToBack ด้านล่าง
            }
        }
        return false
    }

    private fun startActivityWithFallback(primary: Intent, fallback: Intent): Boolean {
        return try {
            activity.startActivity(primary)
            true
        } catch (_: ActivityNotFoundException) {
            try {
                activity.startActivity(fallback)
                true
            } catch (_: Exception) {
                false
            }
        } catch (_: SecurityException) {
            try {
                activity.startActivity(fallback)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    companion object {
        const val REQUEST_CODE_ROLE_HOME = 9001

        fun isAppDefaultHomeLauncher(context: Context): Boolean {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.resolveActivity(
                        homeIntent,
                        PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                }
            } catch (_: Exception) {
                null
            }
            return resolved?.activityInfo?.packageName == context.packageName
        }
    }
}

/**
 * ตัวจำลองสำหรับ unit / Compose UI test
 */
class FakeKioskController(
    var defaultLauncher: Boolean = false,
    var requestHomeLaunchResult: Boolean = false,
    var onRequestHomeLauncher: (() -> Unit)? = null,
) : KioskController {
    var requestHomeLauncherCount: Int = 0
        private set
    var exitCalendarModeCount: Int = 0
        private set
    var openDateSettingsCount: Int = 0
        private set

    override fun isDefaultHomeLauncher(): Boolean = defaultLauncher

    override fun requestDefaultHomeLauncher(): Boolean {
        requestHomeLauncherCount++
        onRequestHomeLauncher?.invoke()
        return requestHomeLaunchResult
    }

    override fun exitCalendarMode() {
        exitCalendarModeCount++
    }

    override fun openDateSettings() {
        openDateSettingsCount++
    }
}
