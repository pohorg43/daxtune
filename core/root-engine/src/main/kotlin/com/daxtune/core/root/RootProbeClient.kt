package com.daxtune.core.root

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import com.topjohnwu.superuser.ipc.RootService

data class DeviceProbeResult(
    val uid: Int,
    val pid: Int,
    val selinuxContext: String,
    val daxVersion: String,
    val xmlPath: String,
    val overlayModule: String,
    val dbInfo: String
)

class RootProbeClient(private val context: Context) {

    private var remoteMessenger: Messenger? = null
    private var connection: ServiceConnection? = null
    private var pendingCallback: ((Result<DeviceProbeResult>) -> Unit)? = null

    private val replyMessenger = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (msg.what == DaxRootService.MSG_PROBE_RESULT) {
                val b = msg.data
                val result = DeviceProbeResult(
                    uid = b.getInt(DaxRootService.KEY_UID, -1),
                    pid = b.getInt(DaxRootService.KEY_PID, -1),
                    selinuxContext = b.getString(DaxRootService.KEY_SELINUX, "unknown"),
                    daxVersion = b.getString(DaxRootService.KEY_DAX_VERSION, "unknown"),
                    xmlPath = b.getString(DaxRootService.KEY_XML_PATH, "not found"),
                    overlayModule = b.getString(DaxRootService.KEY_OVERLAY_MODULE, ""),
                    dbInfo = b.getString(DaxRootService.KEY_DB_INFO, "not found")
                )
                pendingCallback?.invoke(Result.success(result))
                pendingCallback = null
            }
        }
    })

    fun probe(onResult: (Result<DeviceProbeResult>) -> Unit) {
        pendingCallback = onResult
        val existing = remoteMessenger
        if (existing != null) {
            sendProbeMessage(existing)
            return
        }

        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val messenger = Messenger(service)
                remoteMessenger = messenger
                sendProbeMessage(messenger)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                remoteMessenger = null
            }
        }
        connection = conn
        val intent = Intent(context, DaxRootService::class.java)
        try {
            RootService.bind(intent, conn)
        } catch (t: Throwable) {
            pendingCallback?.invoke(Result.failure(t))
            pendingCallback = null
        }
    }

    private fun sendProbeMessage(messenger: Messenger) {
        val msg = Message.obtain(null, DaxRootService.MSG_PROBE_DEVICE).apply {
            replyTo = replyMessenger
        }
        try {
            messenger.send(msg)
        } catch (t: Throwable) {
            remoteMessenger = null
            pendingCallback?.invoke(Result.failure(t))
            pendingCallback = null
        }
    }

    fun release() {
        connection?.let {
            runCatching { RootService.unbind(it) }
        }
        connection = null
        remoteMessenger = null
        pendingCallback = null
    }
}
