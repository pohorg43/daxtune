package com.daxtune.core.root

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.system.Os
import com.topjohnwu.superuser.ipc.RootService
import java.io.File

/**
 * Isolated root IPC service running as UID 0 via libsu RootService.
 * Uses Messenger IPC to avoid external AIDL toolchain dependency on ARM64 hosts.
 */
class DaxRootService : RootService() {

    private lateinit var workerThread: HandlerThread
    private lateinit var messenger: Messenger

    override fun onCreate() {
        super.onCreate()
        workerThread = HandlerThread("DaxRootWorker").apply { start() }
        messenger = Messenger(object : Handler(workerThread.looper) {
            override fun handleMessage(msg: Message) {
                when (msg.what) {
                    MSG_PROBE_DEVICE -> {
                        val replyTo = msg.replyTo ?: return
                        val reply = Message.obtain(null, MSG_PROBE_RESULT).apply {
                            data = runReadOnlyProbe()
                        }
                        runCatching { replyTo.send(reply) }
                    }
                    else -> super.handleMessage(msg)
                }
            }
        })
    }

    override fun onBind(intent: Intent): IBinder = messenger.binder

    override fun onDestroy() {
        if (::workerThread.isInitialized) {
            workerThread.quitSafely()
        }
        super.onDestroy()
    }

    /**
     * Strictly read-only Phase 3 smoke-test probe verifying RootService IPC and Dolby detection.
     */
    private fun runReadOnlyProbe(): Bundle {
        val uid = Os.getuid()
        val pid = Process.myPid()
        val selinux = runCatching { File("/proc/self/attr/current").readText().trim('\u0000', '\n', ' ') }
            .getOrDefault("unknown")

        val daxVersion = getSystemProperty("ro.vendor.dolby.dax.version")
            .ifBlank { getSystemProperty("vendor.audio.dolby.dax.version") }
            .ifBlank { "unknown" }

        val xmlPath = findActiveDaxXml()
        val overlayModule = xmlPath?.let { detectOverlayModule(it) } ?: ""
        val dbFile = File("/data/vendor/dolby/dax_sqlite3.db")
        val dbInfo = if (dbFile.exists()) "${dbFile.absolutePath} (${dbFile.length() / 1024} KB)" else "not found"

        return Bundle().apply {
            putInt(KEY_UID, uid)
            putInt(KEY_PID, pid)
            putString(KEY_SELINUX, selinux)
            putString(KEY_DAX_VERSION, daxVersion)
            putString(KEY_XML_PATH, xmlPath ?: "not found")
            putString(KEY_OVERLAY_MODULE, overlayModule)
            putString(KEY_DB_INFO, dbInfo)
        }
    }

    private fun getSystemProperty(key: String): String {
        return runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, key, "") as? String).orEmpty().trim()
        }.getOrDefault("")
    }

    private fun findActiveDaxXml(): String? {
        val searchDirs = listOf(
            "/odm/etc/dolby",
            "/my_product/etc/dolby",
            "/vendor/etc/dolby",
            "/system_ext/etc/dolby",
            "/system/etc/dolby"
        )
        for (dirPath in searchDirs) {
            val dir = File(dirPath)
            if (!dir.isDirectory) continue
            val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".xml", ignoreCase = true) }.orEmpty()
            val match = files.firstOrNull {
                val n = it.name.lowercase()
                (n.contains("dax") && n.contains("default")) && !n.contains("spatializer")
            } ?: files.firstOrNull { it.name.equals("dax-default.xml", ignoreCase = true) }
            if (match != null) return match.absolutePath
        }
        return null
    }

    private fun detectOverlayModule(targetPath: String): String {
        val mountInfo = runCatching { File("/proc/1/mountinfo").readLines() }.getOrDefault(emptyList())
        for (line in mountInfo) {
            val parts = line.split(" ")
            if (parts.size >= 5 && parts[4] == targetPath) {
                val rootField = parts[3]
                val marker = "/adb/modules/"
                val idx = rootField.indexOf(marker)
                if (idx >= 0) {
                    val rest = rootField.substring(idx + marker.length)
                    val modId = rest.substringBefore("/")
                    return "$modId (bind-mount)"
                }
                return "overlaid ($rootField)"
            }
        }
        return ""
    }

    companion object {
        const val MSG_PROBE_DEVICE = 1
        const val MSG_PROBE_RESULT = 2

        const val KEY_UID = "uid"
        const val KEY_PID = "pid"
        const val KEY_SELINUX = "selinux"
        const val KEY_DAX_VERSION = "dax_version"
        const val KEY_XML_PATH = "xml_path"
        const val KEY_OVERLAY_MODULE = "overlay_module"
        const val KEY_DB_INFO = "db_info"
    }
}
