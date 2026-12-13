package com.daxtune.core.root

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import com.topjohnwu.superuser.ipc.RootService
import java.io.File

/**
 * Isolated UID-0 RootService hosting all privileged Dolby operations and live AudioEffect transport.
 * Uses Android Messenger IPC (zero AIDL build-tool requirement on ARM64).
 */
class DaxRootService : RootService() {

    private lateinit var workerThread: HandlerThread
    private lateinit var messenger: Messenger
    private val effectTransport = DapAudioEffectTransport()

    override fun onCreate() {
        super.onCreate()
        workerThread = HandlerThread("DaxRootWorker").apply { start() }
        messenger = Messenger(object : Handler(workerThread.looper) {
            override fun handleMessage(msg: Message) {
                val replyTo = msg.replyTo
                val reqId = msg.arg1
                val replyBundle = try {
                    handleCommand(msg.what, msg.data)
                } catch (t: Throwable) {
                    Bundle().apply {
                        putBoolean(KEY_OK, false)
                        putString(KEY_MESSAGE, "${t.javaClass.simpleName}: ${t.message}")
                    }
                }
                if (replyTo != null) {
                    val reply = Message.obtain(null, msg.what, reqId, 0).apply {
                        data = replyBundle
                    }
                    runCatching { replyTo.send(reply) }
                }
            }
        })
    }

    private fun handleCommand(what: Int, req: Bundle): Bundle {
        return when (what) {
            MSG_PROBE_DEVICE -> {
                val backupDir = File(req.getString(KEY_BACKUP_DIR, "/data/local/tmp/daxtune_backup"))
                val liveDapVer = effectTransport.queryDapCoreVersion()
                val liveDeviceIds = effectTransport.queryAllSelectedTuningDevices()
                val env = DolbyRootOperations.probeEnvironment(backupDir, liveDapVer, liveDeviceIds)
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putInt(KEY_UID, env.rootUid)
                    putInt(KEY_PID, env.rootPid)
                    putString(KEY_SELINUX, env.selinuxContext)
                    putString(KEY_DAX_VERSION, env.daxVersion)
                    putString(KEY_DAP_CORE_VERSION, env.dapCoreVersion)
                    putString(KEY_XML_FORMAT_VERSION, env.xmlFormatVersion)
                    putString(KEY_XML_TOOL_VERSION, env.xmlToolVersion)
                    putString(KEY_OEM_PROP_VERSION, env.oemPropVersion)
                    putString(KEY_CUSTOM_BIN_MOD, env.customBinaryModId)
                    putString(KEY_HAL_INFO, env.halInfo)
                    putString(KEY_XML_PATH, env.activeXmlPath)
                    putString(KEY_SPATIALIZER_PATH, env.spatializerXmlPath)
                    putString(KEY_DB_PATH, env.sqliteDbPath)
                    putLong(KEY_DB_SIZE_KB, env.sqliteDbSizeKb)
                    putString(KEY_DB_MD5, env.sqliteSignatureMd5)
                    putInt(KEY_ACTIVE_PROFILE, env.activeProfileId)
                    putBoolean(KEY_DAP_ENABLED, env.dapEnabled)
                    putString(KEY_SOURCE_TYPE, env.externalMod.sourceType.name)
                    putString(KEY_MOD_ID, env.externalMod.moduleId)
                    putString(KEY_MOD_SOURCE_PATH, env.externalMod.sourcePath)
                    putString(KEY_ACTIVE_SHA256, env.externalMod.activeSha256)
                    putString(KEY_OEM_SHA256, env.externalMod.oemStockSha256)
                    putBoolean(KEY_CONFLICT, env.externalMod.conflictWithDaxTune)
                    putString(KEY_LAST_COMMIT_SHA, env.externalMod.lastCommittedSha256)
                    putBoolean(KEY_GOLDEN_EXISTS, env.goldenBackupExists)
                    putBoolean(KEY_MODULE_INSTALLED, env.daxTuneModuleInstalled)
                    putStringArrayList(KEY_TUNING_PORTS, ArrayList(env.activeTuningsByPort.keys))
                    putStringArrayList(KEY_TUNING_NAMES, ArrayList(env.activeTuningsByPort.values))
                    putString(KEY_QUARANTINE_MOD_ID, env.quarantinedModuleId)
                    putString(KEY_QUARANTINE_ORIG_PATH, env.quarantinedOriginalPath)
                }
            }

            MSG_LOAD_XML_LAYERS -> {
                val xmlPath = req.getString(KEY_XML_PATH, "")
                val ipcDir = File(req.getString(KEY_IPC_DIR, ""))
                val backupDir = File(req.getString(KEY_BACKUP_DIR, ""))
                val layers = DolbyRootOperations.loadXmlLayersToIpc(xmlPath, ipcDir, backupDir)
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putString(KEY_ACTIVE_IPC_FILE, layers.activePath)
                    putString(KEY_OEM_IPC_FILE, layers.oemPath)
                    putString(KEY_LIVE_MOUNTED_IPC_FILE, layers.liveMountedPath)
                    putString(KEY_SAVED_PATCH_IPC_FILE, layers.savedPatchPath)
                }
            }

            MSG_LIVE_APPLY -> {
                val packet = req.getByteArray(KEY_PACKET) ?: ByteArray(0)
                val res = effectTransport.sendParamPacket(packet)
                Bundle().apply {
                    putBoolean(KEY_OK, res.success)
                    putInt(KEY_STATUS_CODE, res.statusCode)
                    putString(KEY_MESSAGE, res.message)
                }
            }

            MSG_SET_BYPASS -> {
                val bypass = req.getBoolean(KEY_BYPASS_FLAG, false)
                val res = effectTransport.setBypass(bypass)
                Bundle().apply {
                    putBoolean(KEY_OK, res.success)
                    putInt(KEY_STATUS_CODE, res.statusCode)
                    putString(KEY_MESSAGE, res.message)
                }
            }

            MSG_SET_SYSTEM_PROFILE -> {
                val profileId = req.getInt(KEY_PROFILE_ID, -1)
                val profileName = req.getString(KEY_PROFILE_NAME, "")
                val oplusDone = req.getBoolean(KEY_OPLUS_ALREADY_CALLED, false)
                val dapRes = if (profileId >= 0) effectTransport.setDapProfile(profileId) else null
                val fallback = if (!oplusDone) {
                    SystemDolbyProfileBridge.setSystemProfileRootFallback(profileId, profileName)
                } else {
                    (dapRes?.success == true) to (dapRes?.message ?: "OK")
                }
                val ok = (dapRes?.success == true) || fallback.first
                val msg = listOfNotNull(
                    dapRes?.message?.takeIf { it.isNotBlank() },
                    fallback.second.takeIf { it.isNotBlank() && it != dapRes?.message }
                ).joinToString("; ")
                Bundle().apply {
                    putBoolean(KEY_OK, ok)
                    putString(KEY_MESSAGE, msg)
                }
            }

            MSG_READ_LIVE_SQLITE -> {
                val liveDeviceIds = effectTransport.queryAllSelectedTuningDevices()
                val state = DolbyRootOperations.readLiveSqliteState(liveDeviceIds)
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putInt(KEY_ACTIVE_PROFILE, state.profileId)
                    putBoolean(KEY_DAP_ENABLED, state.dapEnabled)
                    putStringArrayList(KEY_TUNING_PORTS, ArrayList(state.activeTuningsByPort.keys))
                    putStringArrayList(KEY_TUNING_NAMES, ArrayList(state.activeTuningsByPort.values))
                }
            }

            MSG_COMMIT_SYSTEMLESS -> {
                val targetXml = req.getString(KEY_XML_PATH, "")
                val stagedFile = File(req.getString(KEY_STAGED_FILE, ""))
                val patchJson = req.getString(KEY_PATCH_JSON, "")
                val (ok, msg) = DolbyRootOperations.commitSystemlessModule(targetXml, stagedFile, patchJson)
                Bundle().apply {
                    putBoolean(KEY_OK, ok)
                    putString(KEY_MESSAGE, msg)
                }
            }

            MSG_QUARANTINE_CONFLICT -> {
                val modId = req.getString(KEY_MOD_ID, "")
                val srcPath = req.getString(KEY_MOD_SOURCE_PATH, "")
                val targetXml = req.getString(KEY_XML_PATH, "")
                val (ok, msg) = DolbyRootOperations.quarantineExternalDolbyXml(modId, srcPath, targetXml)
                Bundle().apply {
                    putBoolean(KEY_OK, ok)
                    putString(KEY_MESSAGE, msg)
                }
            }

            MSG_RESTORE_QUARANTINE -> {
                val (ok, msg) = DolbyRootOperations.restoreQuarantinedXml()
                Bundle().apply {
                    putBoolean(KEY_OK, ok)
                    putString(KEY_MESSAGE, msg)
                }
            }

            MSG_COMMIT_SQLITE -> {
                val tuning = req.getString(KEY_TUNING_NAME, "")
                val col = req.getString(KEY_SQLITE_COL, "")
                val value = req.getString(KEY_SQLITE_VAL, "")
                val (ok, msg) = DolbyRootOperations.commitDirectSqliteTuningParam(tuning, col, value)
                Bundle().apply {
                    putBoolean(KEY_OK, ok)
                    putString(KEY_MESSAGE, msg)
                }
            }

            MSG_RESTORE_STOCK -> {
                effectTransport.release()
                val (ok, msg) = DolbyRootOperations.removeSystemlessModule()
                Bundle().apply {
                    putBoolean(KEY_OK, ok)
                    putString(KEY_MESSAGE, msg)
                }
            }

            MSG_TEE_VERIFY -> {
                val res = DolbyRootOperations.captureTeeSnapshot()
                Bundle().apply {
                    putBoolean(KEY_OK, res.success)
                    putStringArrayList(KEY_TEE_LINES, ArrayList(res.lines))
                    putStringArrayList(KEY_TEE_KEYS, ArrayList(res.parsedParams.keys))
                    putStringArrayList(KEY_TEE_VALS, ArrayList(res.parsedParams.values))
                    putString(KEY_MESSAGE, res.error)
                }
            }

            MSG_SCAN_DOLBY_PROPS -> {
                val props = DolbyRootOperations.scanDolbyProperties()
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putStringArrayList(KEY_PROP_NAMES, ArrayList(props.map { it.name }))
                    putStringArrayList(KEY_PROP_VALUES, ArrayList(props.map { it.currentValue }))
                    putStringArrayList(KEY_PROP_PERSISTED, ArrayList(props.map { it.persistedValue }))
                    putStringArrayList(KEY_PROP_STATUSES, ArrayList(props.map { it.status.name }))
                    putStringArrayList(KEY_PROP_SUBSYSTEMS, ArrayList(props.map { it.subsystem.name }))
                    putStringArrayList(KEY_PROP_KINDS, ArrayList(props.map { it.valueKind.name }))
                    putStringArrayList(KEY_PROP_RANGES, ArrayList(props.map { it.rangeHint }))
                    putStringArrayList(KEY_PROP_DEFAULTS, ArrayList(props.map { it.defaultValue }))
                    putStringArrayList(KEY_PROP_BINARIES, ArrayList(props.map { it.verifiedBinaries.joinToString(",") }))
                    putStringArrayList(KEY_PROP_NOTES, ArrayList(props.map { it.note }))
                }
            }

            MSG_SET_DOLBY_PROP -> {
                val key = req.getString(KEY_PROP_KEY, "")
                val value = req.getString(KEY_PROP_VAL, "")
                val persist = req.getBoolean(KEY_PROP_PERSIST_FLAG, false)
                val (ok, msg) = DolbyRootOperations.setDolbyProperty(key, value, persist)
                Bundle().apply {
                    putBoolean(KEY_OK, ok)
                    putString(KEY_MESSAGE, msg)
                }
            }

            else -> Bundle().apply {
                putBoolean(KEY_OK, false)
                putString(KEY_MESSAGE, "Unknown command $what")
            }
        }
    }

    override fun onBind(intent: Intent): IBinder = messenger.binder

    override fun onDestroy() {
        effectTransport.release()
        if (::workerThread.isInitialized) {
            workerThread.quitSafely()
        }
        super.onDestroy()
    }

    companion object {
        const val MSG_PROBE_DEVICE = 1
        const val MSG_LOAD_XML_LAYERS = 2
        const val MSG_LIVE_APPLY = 3
        const val MSG_COMMIT_SYSTEMLESS = 4
        const val MSG_COMMIT_SQLITE = 5
        const val MSG_RESTORE_STOCK = 6
        const val MSG_TEE_VERIFY = 7
        const val MSG_SCAN_DOLBY_PROPS = 8
        const val MSG_SET_DOLBY_PROP = 9
        const val MSG_SET_BYPASS = 10
        const val MSG_SET_SYSTEM_PROFILE = 11
        const val MSG_READ_LIVE_SQLITE = 12
        const val MSG_QUARANTINE_CONFLICT = 13
        const val MSG_RESTORE_QUARANTINE = 14

        const val KEY_OPLUS_ALREADY_CALLED = "oplus_already_called"
        const val KEY_TUNING_PORTS = "tuning_ports"
        const val KEY_TUNING_NAMES = "tuning_names"
        const val KEY_QUARANTINE_MOD_ID = "quarantine_mod_id"
        const val KEY_QUARANTINE_ORIG_PATH = "quarantine_orig_path"
        const val KEY_LIVE_MOUNTED_IPC_FILE = "live_mounted_ipc_file"
        const val KEY_SAVED_PATCH_IPC_FILE = "saved_patch_ipc_file"
        const val KEY_PATCH_JSON = "patch_json"

        const val KEY_OK = "ok"
        const val KEY_MESSAGE = "message"
        const val KEY_STATUS_CODE = "status_code"
        const val KEY_UID = "uid"
        const val KEY_PID = "pid"
        const val KEY_SELINUX = "selinux"
        const val KEY_DAX_VERSION = "dax_version"
        const val KEY_DAP_CORE_VERSION = "dap_core_version"
        const val KEY_XML_FORMAT_VERSION = "xml_format_version"
        const val KEY_XML_TOOL_VERSION = "xml_tool_version"
        const val KEY_OEM_PROP_VERSION = "oem_prop_version"
        const val KEY_CUSTOM_BIN_MOD = "custom_bin_mod"
        const val KEY_HAL_INFO = "hal_info"
        const val KEY_XML_PATH = "xml_path"
        const val KEY_SPATIALIZER_PATH = "spatializer_path"
        const val KEY_DB_PATH = "db_path"
        const val KEY_DB_SIZE_KB = "db_size_kb"
        const val KEY_DB_MD5 = "db_md5"
        const val KEY_ACTIVE_PROFILE = "active_profile"
        const val KEY_DAP_ENABLED = "dap_enabled"
        const val KEY_SOURCE_TYPE = "source_type"
        const val KEY_MOD_ID = "mod_id"
        const val KEY_MOD_SOURCE_PATH = "mod_source_path"
        const val KEY_ACTIVE_SHA256 = "active_sha256"
        const val KEY_OEM_SHA256 = "oem_sha256"
        const val KEY_CONFLICT = "conflict"
        const val KEY_LAST_COMMIT_SHA = "last_commit_sha"
        const val KEY_GOLDEN_EXISTS = "golden_exists"
        const val KEY_MODULE_INSTALLED = "module_installed"
        const val KEY_IPC_DIR = "ipc_dir"
        const val KEY_BACKUP_DIR = "backup_dir"
        const val KEY_ACTIVE_IPC_FILE = "active_ipc_file"
        const val KEY_OEM_IPC_FILE = "oem_ipc_file"
        const val KEY_PACKET = "packet"
        const val KEY_STAGED_FILE = "staged_file"
        const val KEY_TUNING_NAME = "tuning_name"
        const val KEY_SQLITE_COL = "sqlite_col"
        const val KEY_SQLITE_VAL = "sqlite_val"
        const val KEY_TEE_LINES = "tee_lines"
        const val KEY_TEE_KEYS = "tee_keys"
        const val KEY_TEE_VALS = "tee_vals"
        const val KEY_PROP_NAMES = "prop_names"
        const val KEY_PROP_VALUES = "prop_values"
        const val KEY_PROP_PERSISTED = "prop_persisted"
        const val KEY_PROP_STATUSES = "prop_statuses"
        const val KEY_PROP_SUBSYSTEMS = "prop_subsystems"
        const val KEY_PROP_KINDS = "prop_kinds"
        const val KEY_PROP_RANGES = "prop_ranges"
        const val KEY_PROP_DEFAULTS = "prop_defaults"
        const val KEY_PROP_BINARIES = "prop_binaries"
        const val KEY_PROP_NOTES = "prop_notes"
        const val KEY_PROP_KEY = "prop_key"
        const val KEY_PROP_VAL = "prop_val"
        const val KEY_PROP_PERSIST_FLAG = "prop_persist_flag"
        const val KEY_BYPASS_FLAG = "bypass_flag"
        const val KEY_PROFILE_ID = "profile_id"
        const val KEY_PROFILE_NAME = "profile_name"
    }
}
