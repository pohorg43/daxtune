package com.daxtune.core.root

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import com.topjohnwu.superuser.ipc.RootService
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

data class XmlLayersResult(
    val activeXml: String,
    val oemStockXml: String?,
    val liveMountedXml: String? = null,
    val savedPatchJson: String? = null
)

/**
 * UI-process client communicating with DaxRootService via Messenger IPC.
 * Multiplexes concurrent requests safely by integer requestId.
 */
class DaxRootClient(private val context: Context) {

    private var remoteMessenger: Messenger? = null
    private var connection: ServiceConnection? = null
    private var bindingInProgress = false
    private val nextId = AtomicInteger(1)
    private val pending = ConcurrentHashMap<Int, (Result<Bundle>) -> Unit>()
    private val queued = mutableListOf<Triple<Int, Int, Bundle>>()
    private val binderExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val ipcDir: File = File(context.cacheDir, "dax_ipc")
    private val backupDir: File = File(context.filesDir, "golden_stock_backup")

    private val replyMessenger = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            val cb = pending.remove(msg.arg1) ?: return
            cb(Result.success(msg.data))
        }
    })

    private fun sendRequest(what: Int, payload: Bundle, onReply: (Result<Bundle>) -> Unit) {
        val reqId = nextId.getAndIncrement()
        pending[reqId] = onReply
        val remote = remoteMessenger
        if (remote != null) {
            dispatch(remote, what, reqId, payload)
            return
        }
        synchronized(queued) {
            queued += Triple(what, reqId, payload)
            if (bindingInProgress) return
            bindingInProgress = true
        }
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val m = Messenger(service)
                remoteMessenger = m
                val toSend: List<Triple<Int, Int, Bundle>>
                synchronized(queued) {
                    bindingInProgress = false
                    toSend = queued.toList()
                    queued.clear()
                }
                for ((w, id, b) in toSend) {
                    dispatch(m, w, id, b)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                remoteMessenger = null
                bindingInProgress = false
            }
        }
        connection = conn
        try {
            RootService.bind(Intent(context, DaxRootService::class.java), conn)
        } catch (t: Throwable) {
            synchronized(queued) {
                bindingInProgress = false
                queued.clear()
            }
            pending.remove(reqId)?.invoke(Result.failure(t))
        }
    }

    private fun dispatch(remote: Messenger, what: Int, reqId: Int, payload: Bundle) {
        val msg = Message.obtain(null, what, reqId, 0).apply {
            data = payload
            replyTo = replyMessenger
        }
        try {
            remote.send(msg)
        } catch (t: Throwable) {
            remoteMessenger = null
            pending.remove(reqId)?.invoke(Result.failure(t))
        }
    }

    fun probeEnvironment(onResult: (Result<DolbyDeviceEnvironment>) -> Unit) {
        val req = Bundle().apply { putString(DaxRootService.KEY_BACKUP_DIR, backupDir.absolutePath) }
        sendRequest(DaxRootService.MSG_PROBE_DEVICE, req) { res ->
            onResult(res.mapCatching { b ->
                if (!b.getBoolean(DaxRootService.KEY_OK, false)) {
                    error(b.getString(DaxRootService.KEY_MESSAGE, "Probe failed"))
                }
                val srcType = runCatching {
                    ConfigSourceType.valueOf(b.getString(DaxRootService.KEY_SOURCE_TYPE, "OEM_STOCK"))
                }.getOrDefault(ConfigSourceType.OEM_STOCK)
                DolbyDeviceEnvironment(
                    rootUid = b.getInt(DaxRootService.KEY_UID, -1),
                    rootPid = b.getInt(DaxRootService.KEY_PID, -1),
                    selinuxContext = b.getString(DaxRootService.KEY_SELINUX, "unknown"),
                    daxVersion = b.getString(DaxRootService.KEY_DAX_VERSION, "unknown"),
                    halInfo = b.getString(DaxRootService.KEY_HAL_INFO, ""),
                    activeXmlPath = b.getString(DaxRootService.KEY_XML_PATH, ""),
                    spatializerXmlPath = b.getString(DaxRootService.KEY_SPATIALIZER_PATH, ""),
                    sqliteDbPath = b.getString(DaxRootService.KEY_DB_PATH, ""),
                    sqliteDbSizeKb = b.getLong(DaxRootService.KEY_DB_SIZE_KB, 0L),
                    sqliteSignatureMd5 = b.getString(DaxRootService.KEY_DB_MD5, ""),
                    activeProfileId = b.getInt(DaxRootService.KEY_ACTIVE_PROFILE, -1),
                    dapEnabled = b.getBoolean(DaxRootService.KEY_DAP_ENABLED, false),
                    externalMod = ExternalModInfo(
                        sourceType = srcType,
                        moduleId = b.getString(DaxRootService.KEY_MOD_ID, ""),
                        sourcePath = b.getString(DaxRootService.KEY_MOD_SOURCE_PATH, ""),
                        activeSha256 = b.getString(DaxRootService.KEY_ACTIVE_SHA256, ""),
                        oemStockSha256 = b.getString(DaxRootService.KEY_OEM_SHA256, ""),
                        conflictWithDaxTune = b.getBoolean(DaxRootService.KEY_CONFLICT, false),
                        lastCommittedSha256 = b.getString(DaxRootService.KEY_LAST_COMMIT_SHA, "")
                    ),
                    goldenBackupExists = b.getBoolean(DaxRootService.KEY_GOLDEN_EXISTS, false),
                    daxTuneModuleInstalled = b.getBoolean(DaxRootService.KEY_MODULE_INSTALLED, false),
                    dapCoreVersion = b.getString(DaxRootService.KEY_DAP_CORE_VERSION, ""),
                    xmlFormatVersion = b.getString(DaxRootService.KEY_XML_FORMAT_VERSION, ""),
                    xmlToolVersion = b.getString(DaxRootService.KEY_XML_TOOL_VERSION, ""),
                    oemPropVersion = b.getString(DaxRootService.KEY_OEM_PROP_VERSION, ""),
                    customBinaryModId = b.getString(DaxRootService.KEY_CUSTOM_BIN_MOD, ""),
                    activeTuningsByPort = parseTuningPortMap(b),
                    quarantinedModuleId = b.getString(DaxRootService.KEY_QUARANTINE_MOD_ID, ""),
                    quarantinedOriginalPath = b.getString(DaxRootService.KEY_QUARANTINE_ORIG_PATH, "")
                )
            })
        }
    }

    fun loadXmlLayers(activeXmlPath: String, onResult: (Result<XmlLayersResult>) -> Unit) {
        ipcDir.mkdirs()
        val req = Bundle().apply {
            putString(DaxRootService.KEY_XML_PATH, activeXmlPath)
            putString(DaxRootService.KEY_IPC_DIR, ipcDir.absolutePath)
            putString(DaxRootService.KEY_BACKUP_DIR, backupDir.absolutePath)
        }
        sendRequest(DaxRootService.MSG_LOAD_XML_LAYERS, req) { res ->
            onResult(res.mapCatching { b ->
                if (!b.getBoolean(DaxRootService.KEY_OK, false)) {
                    error(b.getString(DaxRootService.KEY_MESSAGE, "Load XML failed"))
                }
                val activeFile = File(b.getString(DaxRootService.KEY_ACTIVE_IPC_FILE, ""))
                val oemPath = b.getString(DaxRootService.KEY_OEM_IPC_FILE, "")
                val oemText = if (oemPath.isNotEmpty() && File(oemPath).exists()) File(oemPath).readText() else null
                val livePath = b.getString(DaxRootService.KEY_LIVE_MOUNTED_IPC_FILE, "")
                val liveText = if (livePath.isNotEmpty() && File(livePath).exists()) File(livePath).readText() else null
                val patchPath = b.getString(DaxRootService.KEY_SAVED_PATCH_IPC_FILE, "")
                val patchText = if (patchPath.isNotEmpty() && File(patchPath).exists()) File(patchPath).readText() else null
                XmlLayersResult(
                    activeXml = activeFile.readText(),
                    oemStockXml = oemText,
                    liveMountedXml = liveText,
                    savedPatchJson = patchText
                )
            })
        }
    }

    fun applyLivePacket(packet: ByteArray, onResult: (Result<LiveApplyResult>) -> Unit) {
        val req = Bundle().apply { putByteArray(DaxRootService.KEY_PACKET, packet) }
        sendRequest(DaxRootService.MSG_LIVE_APPLY, req) { res ->
            onResult(res.map { b ->
                LiveApplyResult(
                    success = b.getBoolean(DaxRootService.KEY_OK, false),
                    statusCode = b.getInt(DaxRootService.KEY_STATUS_CODE, -1),
                    message = b.getString(DaxRootService.KEY_MESSAGE, "")
                )
            })
        }
    }

    fun setDolbyBypass(bypass: Boolean, onResult: (Result<LiveApplyResult>) -> Unit) {
        val req = Bundle().apply { putBoolean(DaxRootService.KEY_BYPASS_FLAG, bypass) }
        sendRequest(DaxRootService.MSG_SET_BYPASS, req) { res ->
            onResult(res.map { b ->
                LiveApplyResult(
                    success = b.getBoolean(DaxRootService.KEY_OK, false),
                    statusCode = b.getInt(DaxRootService.KEY_STATUS_CODE, -1),
                    message = b.getString(DaxRootService.KEY_MESSAGE, "")
                )
            })
        }
    }

    fun setSystemProfile(profileId: Int, profileName: String, onResult: (Result<String>) -> Unit) {
        binderExecutor.execute {
            val direct = SystemDolbyProfileBridge.tryOplusBinderSwitch(context, profileId, profileName)
            val oplusOk = direct != null && direct.first
            if (oplusOk) {
                // Allow OplusDolbyService's 20ms EffectOperationHandler to settle before enforcing
                // the exact DAP profile via libswdap_sp.so -> IDms::setDapParam.
                runCatching { Thread.sleep(45L) }
            }
            mainHandler.post {
                val req = Bundle().apply {
                    putInt(DaxRootService.KEY_PROFILE_ID, profileId)
                    putString(DaxRootService.KEY_PROFILE_NAME, profileName)
                    putBoolean(DaxRootService.KEY_OPLUS_ALREADY_CALLED, oplusOk)
                }
                sendRequest(DaxRootService.MSG_SET_SYSTEM_PROFILE, req) { res ->
                    onResult(res.mapCatching { b ->
                        val rootMsg = b.getString(DaxRootService.KEY_MESSAGE, "")
                        val rootOk = b.getBoolean(DaxRootService.KEY_OK, false)
                        if (!oplusOk && !rootOk) error(rootMsg.ifBlank { direct?.second ?: "Profile switch failed" })
                        listOfNotNull(direct?.second?.takeIf { oplusOk }, rootMsg.takeIf { it.isNotBlank() })
                            .joinToString(" · ")
                    })
                }
            }
        }
    }

    fun readLiveDolbyState(onResult: (Result<DolbyRootOperations.LiveSqliteState>) -> Unit) {
        sendRequest(DaxRootService.MSG_READ_LIVE_SQLITE, Bundle()) { res ->
            onResult(res.mapCatching { b ->
                if (!b.getBoolean(DaxRootService.KEY_OK, false)) {
                    error(b.getString(DaxRootService.KEY_MESSAGE, "SQLite read failed"))
                }
                DolbyRootOperations.LiveSqliteState(
                    profileId = b.getInt(DaxRootService.KEY_ACTIVE_PROFILE, -1),
                    dapEnabled = b.getBoolean(DaxRootService.KEY_DAP_ENABLED, true),
                    activeTuningsByPort = parseTuningPortMap(b)
                )
            })
        }
    }

    private fun parseTuningPortMap(b: Bundle): Map<String, String> {
        val ports = b.getStringArrayList(DaxRootService.KEY_TUNING_PORTS).orEmpty()
        val names = b.getStringArrayList(DaxRootService.KEY_TUNING_NAMES).orEmpty()
        val out = linkedMapOf<String, String>()
        for (i in 0 until minOf(ports.size, names.size)) {
            out[ports[i]] = names[i]
        }
        return out
    }

    fun commitSystemless(
        targetXmlPath: String,
        patchedXml: String,
        userPatchJson: String = "",
        onResult: (Result<String>) -> Unit
    ) {
        ipcDir.mkdirs()
        val staged = File(ipcDir, "staged_commit.xml").apply { writeText(patchedXml) }
        val req = Bundle().apply {
            putString(DaxRootService.KEY_XML_PATH, targetXmlPath)
            putString(DaxRootService.KEY_STAGED_FILE, staged.absolutePath)
            if (userPatchJson.isNotBlank()) {
                putString(DaxRootService.KEY_PATCH_JSON, userPatchJson)
            }
        }
        sendRequest(DaxRootService.MSG_COMMIT_SYSTEMLESS, req) { res ->
            onResult(res.mapCatching { b ->
                val msg = b.getString(DaxRootService.KEY_MESSAGE, "")
                if (!b.getBoolean(DaxRootService.KEY_OK, false)) error(msg)
                msg
            })
        }
    }

    fun quarantineConflictingXml(
        moduleId: String,
        sourcePath: String,
        targetXmlPath: String,
        onResult: (Result<String>) -> Unit
    ) {
        val req = Bundle().apply {
            putString(DaxRootService.KEY_MOD_ID, moduleId)
            putString(DaxRootService.KEY_MOD_SOURCE_PATH, sourcePath)
            putString(DaxRootService.KEY_XML_PATH, targetXmlPath)
        }
        sendRequest(DaxRootService.MSG_QUARANTINE_CONFLICT, req) { res ->
            onResult(res.mapCatching { b ->
                val msg = b.getString(DaxRootService.KEY_MESSAGE, "")
                if (!b.getBoolean(DaxRootService.KEY_OK, false)) error(msg)
                msg
            })
        }
    }

    fun restoreQuarantinedXml(onResult: (Result<String>) -> Unit) {
        sendRequest(DaxRootService.MSG_RESTORE_QUARANTINE, Bundle()) { res ->
            onResult(res.mapCatching { b ->
                val msg = b.getString(DaxRootService.KEY_MESSAGE, "")
                if (!b.getBoolean(DaxRootService.KEY_OK, false)) error(msg)
                msg
            })
        }
    }

    fun removeSystemlessOverlay(onResult: (Result<String>) -> Unit) {
        sendRequest(DaxRootService.MSG_RESTORE_STOCK, Bundle()) { res ->
            onResult(res.mapCatching { b ->
                val msg = b.getString(DaxRootService.KEY_MESSAGE, "")
                if (!b.getBoolean(DaxRootService.KEY_OK, false)) error(msg)
                msg
            })
        }
    }

    fun captureTeeVerification(onResult: (Result<TeeVerificationResult>) -> Unit) {
        sendRequest(DaxRootService.MSG_TEE_VERIFY, Bundle()) { res ->
            onResult(res.map { b ->
                val keys = b.getStringArrayList(DaxRootService.KEY_TEE_KEYS).orEmpty()
                val vals = b.getStringArrayList(DaxRootService.KEY_TEE_VALS).orEmpty()
                val parsed = linkedMapOf<String, String>()
                for (i in 0 until minOf(keys.size, vals.size)) {
                    parsed[keys[i]] = vals[i]
                }
                TeeVerificationResult(
                    success = b.getBoolean(DaxRootService.KEY_OK, false),
                    lines = b.getStringArrayList(DaxRootService.KEY_TEE_LINES).orEmpty(),
                    parsedParams = parsed,
                    error = b.getString(DaxRootService.KEY_MESSAGE, "")
                )
            })
        }
    }

    fun scanDolbyProperties(onResult: (Result<List<DolbySystemProperty>>) -> Unit) {
        sendRequest(DaxRootService.MSG_SCAN_DOLBY_PROPS, Bundle()) { res ->
            onResult(res.mapCatching { b ->
                if (!b.getBoolean(DaxRootService.KEY_OK, false)) {
                    error(b.getString(DaxRootService.KEY_MESSAGE, "Property scan failed"))
                }
                val names = b.getStringArrayList(DaxRootService.KEY_PROP_NAMES).orEmpty()
                val values = b.getStringArrayList(DaxRootService.KEY_PROP_VALUES).orEmpty()
                val persisted = b.getStringArrayList(DaxRootService.KEY_PROP_PERSISTED).orEmpty()
                val statuses = b.getStringArrayList(DaxRootService.KEY_PROP_STATUSES).orEmpty()
                val subsystems = b.getStringArrayList(DaxRootService.KEY_PROP_SUBSYSTEMS).orEmpty()
                val kinds = b.getStringArrayList(DaxRootService.KEY_PROP_KINDS).orEmpty()
                val ranges = b.getStringArrayList(DaxRootService.KEY_PROP_RANGES).orEmpty()
                val defaults = b.getStringArrayList(DaxRootService.KEY_PROP_DEFAULTS).orEmpty()
                val binaries = b.getStringArrayList(DaxRootService.KEY_PROP_BINARIES).orEmpty()
                val notes = b.getStringArrayList(DaxRootService.KEY_PROP_NOTES).orEmpty()

                List(names.size) { i ->
                    val name = names[i]
                    val status = runCatching {
                        PropVerificationStatus.valueOf(statuses.getOrElse(i) { "UNVERIFIED_PLACEBO" })
                    }.getOrDefault(PropVerificationStatus.UNVERIFIED_PLACEBO)
                    val sub = runCatching {
                        PropSubsystem.valueOf(subsystems.getOrElse(i) { "UNKNOWN" })
                    }.getOrDefault(PropSubsystem.UNKNOWN)
                    val kind = runCatching {
                        PropValueKind.valueOf(kinds.getOrElse(i) { "STRING" })
                    }.getOrDefault(PropValueKind.STRING)
                    val bins = binaries.getOrElse(i) { "" }
                        .split(",")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    DolbySystemProperty(
                        name = name,
                        currentValue = values.getOrElse(i) { "" },
                        persistedValue = persisted.getOrElse(i) { "" },
                        status = status,
                        subsystem = sub,
                        valueKind = kind,
                        rangeHint = ranges.getOrElse(i) { "" },
                        defaultValue = defaults.getOrElse(i) { "" },
                        verifiedBinaries = bins,
                        isReadOnly = name.startsWith("ro."),
                        note = notes.getOrElse(i) { "" }
                    )
                }
            })
        }
    }

    fun setDolbyProperty(
        key: String,
        value: String,
        persistToModule: Boolean,
        onResult: (Result<String>) -> Unit
    ) {
        val req = Bundle().apply {
            putString(DaxRootService.KEY_PROP_KEY, key)
            putString(DaxRootService.KEY_PROP_VAL, value)
            putBoolean(DaxRootService.KEY_PROP_PERSIST_FLAG, persistToModule)
        }
        sendRequest(DaxRootService.MSG_SET_DOLBY_PROP, req) { res ->
            onResult(res.mapCatching { b ->
                val msg = b.getString(DaxRootService.KEY_MESSAGE, "")
                if (!b.getBoolean(DaxRootService.KEY_OK, false)) error(msg)
                msg
            })
        }
    }

    fun getBackupDir(): File = backupDir

    fun release() {
        connection?.let { runCatching { RootService.unbind(it) } }
        connection = null
        remoteMessenger = null
        bindingInProgress = false
        pending.clear()
        synchronized(queued) { queued.clear() }
        runCatching { binderExecutor.shutdownNow() }
    }
}
