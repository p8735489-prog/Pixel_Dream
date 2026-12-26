package io.inkrealm.app.engine

import io.inkrealm.app.i18n.tr
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/** 下载或生成期间的前台服务，避免切到后台后被系统杀掉。 */
class KeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForeground 在这几种情况下会抛异常，而 onStartCommand 里抛异常 = App 直接崩溃：
        //   · 应用在后台、这次启动没拿到豁免（Android 12+ 的 ForegroundServiceStartNotAllowedException）
        //   · 机型/系统版本不认 specialUse 这个类型，或通知渠道被禁用
        // 所以整段包起来：起不来就正常收尾，任务继续跑，只是不再受前台服务保护。
        val started = runCatching {
            io.inkrealm.app.i18n.I18n.load(this)
        val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, tr("后台任务"), NotificationManager.IMPORTANCE_LOW))
            val notification = Notification.Builder(this, CHANNEL)
                .setContentTitle(if (listening != null) tr("局域网接口监听中") else tr("Pixel Dream 正在工作"))
                .setContentText(listening ?: tr("下载或生成进行中"))
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .build()
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(1, notification)
            }
        }.isSuccess
        if (!started) stopSelf()   // 没有通知的前台服务会被系统立刻杀掉，自己收掉更干净
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "work"
        private var busy = false
        /** 非空表示局域网接口正在监听。 */
        var listening: String? = null

        fun set(context: Context, busy: Boolean) {
            this.busy = busy
            refresh(context)
        }

        fun refresh(context: Context) {
            val intent = Intent(context, KeepAliveService::class.java)
            // 后台启动前台服务会被系统拒绝（Android 12+），这里只能吞掉：
            // 下载/生成照常进行，只是不再受保护，不能因此崩掉。
            runCatching { if (busy || listening != null) context.startForegroundService(intent) else context.stopService(intent) }
        }
    }
}
