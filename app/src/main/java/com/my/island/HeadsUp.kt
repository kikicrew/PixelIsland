package com.my.island

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * 섬을 쓰는 동안 시스템 팝업(헤드업) 알림 끄기.
 *
 * 다른 앱의 팝업을 앱별로 막는 공개 API가 없어서, 시스템 설정 heads_up_notifications_enabled 를 끔.
 * 이 설정을 바꾸려면 WRITE_SECURE_SETTINGS 가 필요하고, 일반 앱은 adb로 한 번 받아야 함:
 *   adb shell pm grant com.my.island android.permission.WRITE_SECURE_SETTINGS
 *
 * 섬이 숨어 있을 때(전체화면·가로)나 섬이 꺼지면 원래 값으로 되돌림.
 * 알림 자체는 알림창에 그대로 남고, 화면 위로 내려오는 팝업만 사라짐.
 */
object HeadsUp {
    private const val KEY = "heads_up_notifications_enabled"

    fun canWrite(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /**
     * 지금 시스템 팝업이 꺼져 있는지. 저장해 둔 값이 아니라 실제 설정을 봄:
     * 앱을 다시 설치해 기록이 사라졌어도 전화·알람을 섬에 띄울 수 있게.
     */
    fun suppressed(ctx: Context) = try {
        Settings.Global.getInt(ctx.contentResolver, KEY, 1) == 0
    } catch (_: Exception) { false }

    /** 권한이 없을 때 PC에서 팝업을 되돌리는 명령 */
    const val RESTORE_CMD = "adb shell settings put global $KEY 1"

    /**
     * 섬 상태에 맞게 시스템 팝업을 끄거나 되돌림.
     * @param islandVisible 섬이 화면에 보이고 알림을 띄울 수 있는 상태인지
     */
    fun apply(ctx: Context, islandVisible: Boolean) {
        if (!canWrite(ctx)) return
        val want = islandVisible && Settings.canDrawOverlays(ctx) && Prefs.enabled(ctx) && Prefs.hidePopups(ctx)
        try {
            val cr = ctx.contentResolver
            if (want) {
                // 이미 꺼져 있으면(사용자가 직접 꺼 둔 경우 포함) 건드리지 않음 → 나중에 멋대로 켜지 않음
                val cur = Settings.Global.getInt(cr, KEY, 1)
                if (cur != 0) {
                    Prefs.setSavedHeadsUp(ctx, cur)
                    Settings.Global.putInt(cr, KEY, 0)
                }
            } else {
                restore(ctx)
            }
        } catch (_: Exception) {
        }
    }

    /** 이 앱이 껐던 시스템 팝업을 원래대로 */
    fun restore(ctx: Context) {
        val saved = Prefs.savedHeadsUp(ctx)
        if (saved < 0 || !canWrite(ctx)) return
        try {
            Settings.Global.putInt(ctx.contentResolver, KEY, saved)
        } catch (_: Exception) {
        }
        Prefs.setSavedHeadsUp(ctx, -1)
    }

    /** 사용자가 직접 '팝업 끄기'를 껐을 때: 누가 껐는지 기록이 없어도 팝업을 켬 */
    fun forceOn(ctx: Context) {
        if (!canWrite(ctx)) return
        try {
            Settings.Global.putInt(ctx.contentResolver, KEY, 1)
            Prefs.setSavedHeadsUp(ctx, -1)
        } catch (_: Exception) {
        }
    }

    private var guarded = false

    /** 앱이 오류로 멈추면 죽기 전에 팝업부터 되돌림 (강제 종료·삭제 때는 실행될 수 없음) */
    fun guardCrash(ctx: Context) {
        if (guarded) return
        guarded = true
        val app = ctx.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { restore(app) } catch (_: Throwable) {}
            prev?.uncaughtException(t, e)
        }
    }
}
