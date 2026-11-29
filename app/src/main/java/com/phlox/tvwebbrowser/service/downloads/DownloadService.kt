package com.phlox.tvwebbrowser.service.downloads

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.format.Formatter
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.phlox.tvwebbrowser.AppContext
import com.phlox.tvwebbrowser.R
import com.phlox.tvwebbrowser.TVBro
import com.phlox.tvwebbrowser.activity.downloads.ActiveDownloadsModel
import com.phlox.tvwebbrowser.domain.DownloadLocationPolicy
import com.phlox.tvwebbrowser.model.Download
import com.phlox.tvwebbrowser.repository.Repositories
import com.phlox.tvwebbrowser.utils.InstallPermissionHelper
import com.phlox.tvwebbrowser.utils.activemodel.ActiveModelsRepository
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Date
import java.util.concurrent.Executors

/**
 * Created by PDT on 23.01.2017.
 */

class DownloadService : Service() {
    private lateinit var model: ActiveDownloadsModel
    private val executor = Executors.newCachedThreadPool()
    private val handler = Handler(Looper.getMainLooper())
    private var notificationBuilder: NotificationCompat.Builder? = null
    private lateinit var notificationManager: NotificationManager

    /**
     * The configured download destination; null means the platform default public downloads
     * directory. Reached through the composition root's config, like the repositories the service
     * already uses.
     */
    private val downloadLocation: String? = AppContext.provideConfig().downloadLocation

    internal var downloadTasksListener: DownloadTask.Callback =
        object : DownloadTask.Callback {
            val MIN_NOTIFY_TIMEOUT = 100
            private var lastNotifyTime = System.currentTimeMillis()

            override fun onProgress(task: DownloadTask) {
                val now = System.currentTimeMillis()
                if (now - lastNotifyTime > MIN_NOTIFY_TIMEOUT) {
                    lastNotifyTime = now
                    handler.post {
                        model.notifyListenersAboutDownloadProgress(task)
                        notificationManager.notify(DOWNLOAD_NOTIFICATION_ID, updateNotification())
                    }
                }
            }

            override fun onError(
                task: DownloadTask,
                responseCode: Int,
                responseMessage: String,
            ) {
                runBlocking { Repositories.downloads.update(task.downloadInfo) }
                handler.post {
                    model.notifyListenersAboutError(task, responseCode, responseMessage)
                    onTaskEnded(task)
                }
            }

            override fun onDone(task: DownloadTask) {
                runBlocking { Repositories.downloads.update(task.downloadInfo) }
                handler.post {
                    model.notifyListenersAboutDownloadProgress(task)
                    onTaskEnded(task)
                }
            }
        }

    override fun onCreate() {
        super.onCreate()
        model = ActiveModelsRepository.get(ActiveDownloadsModel::class, this)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onDestroy() {
        ActiveModelsRepository.markAsNeedless(model, this)
        super.onDestroy()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int = START_STICKY

    private fun updateNotification(): Notification {
        var title = ""
        var downloaded = 0L
        var total = 0L
        var hasUnknownSizedFiles = false
        for (download in model.activeDownloads) {
            title += download.downloadInfo.filename + ","
            downloaded += download.downloadInfo.bytesReceived
            if (download.downloadInfo.size > 0) {
                total += download.downloadInfo.size
            } else {
                hasUnknownSizedFiles = true
            }
        }
        title.trim(',')
        val description =
            if (hasUnknownSizedFiles) {
                Formatter.formatShortFileSize(this, downloaded)
            } else {
                Formatter.formatShortFileSize(this, downloaded) + " of " +
                    Formatter.formatShortFileSize(this, total)
            }
        if (notificationBuilder == null) {
            notificationBuilder =
                NotificationCompat
                    .Builder(this, TVBro.CHANNEL_ID_DOWNLOADS)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setSmallIcon(R.drawable.ic_launcher)
        }
        notificationBuilder!!
            .setContentTitle(title)
            .setContentText(description)
            .setSmallIcon(R.drawable.ic_launcher)
        if (hasUnknownSizedFiles || total == 0L) {
            notificationBuilder!!.setProgress(0, 0, true)
        } else {
            notificationBuilder!!.setProgress(100, (downloaded * 100 / total).toInt(), false)
        }
        return notificationBuilder!!.build()
    }

    override fun onBind(intent: Intent): IBinder = Binder(this)

    private fun onTaskEnded(task: DownloadTask) {
        when (task.downloadInfo.operationAfterDownload) {
            Download.OperationAfterDownload.INSTALL -> {
                if (InstallPermissionHelper.canInstallPackages(this)) {
                    InstallPermissionHelper.launchInstaller(this, task.downloadInfo.filepath)
                }
            }

            Download.OperationAfterDownload.NOP -> {
            }
        }
        model.onDownloadEnded(task)
        if (model.activeDownloads.isEmpty()) {
            // remove the notification: the boolean overload is deprecated in API 33
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } else {
            // A download ended while others are still in flight: refresh the ongoing notification.
            notificationManager.notify(DOWNLOAD_NOTIFICATION_ID, updateNotification())
        }
    }

    fun startDownload(download: Download) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            val extPos = download.filename.lastIndexOf(".")
            val hasExt = extPos != -1
            var ext: String? = null
            var prefix: String? = null
            if (hasExt) {
                ext = download.filename.substring(extPos + 1)
                prefix = download.filename.substring(0, extPos)
            }
            val downloadsDir =
                DownloadLocationPolicy.resolveDownloadDirectory(
                    downloadLocation,
                    { Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) },
                )
            var fileName = download.filename
            var i = 0
            while (File(downloadsDir.absolutePath + File.separator + fileName).exists()) {
                i++
                if (hasExt) {
                    fileName = prefix + "_(" + i + ")." + ext
                } else {
                    fileName = download.filename + "_(" + i + ")"
                }
            }
            download.filename = fileName

            if (Environment.MEDIA_MOUNTED != Environment.getExternalStorageState()) {
                Toast.makeText(this, R.string.storage_not_mounted, Toast.LENGTH_SHORT).show()
                return
            }
            if (!downloadsDir.exists() && !downloadsDir.mkdirs()) {
                Toast
                    .makeText(this, R.string.can_not_create_downloads, Toast.LENGTH_SHORT)
                    .show()
                return
            }
            download.filepath = downloadsDir.absolutePath + File.separator + fileName
        }

        download.time = Date().time
        Log.d(TAG, "Start to downloading url: ${download.url}")
        val downloadTask =
            if (download.base64BlobData != null) {
                BlobDownloadTask(download, download.base64BlobData!!, downloadTasksListener, contentResolver, downloadLocation)
            } else if (download.stream != null) {
                StreamDownloadTask(download, download.stream!!, downloadTasksListener, contentResolver, downloadLocation)
            } else {
                FileDownloadTask(download, download.userAgentString, downloadTasksListener, contentResolver, downloadLocation)
            }
        model.activeDownloads.add(downloadTask)
        executor.execute(downloadTask)

        startService(Intent(this, DownloadService::class.java))
        startForeground(DOWNLOAD_NOTIFICATION_ID, updateNotification())
    }

    class Binder(
        val service: DownloadService,
    ) : android.os.Binder()

    companion object {
        val TAG: String = DownloadService::class.java.simpleName
        const val DOWNLOAD_NOTIFICATION_ID = 101101
    }
}
