package com.daxtune.core.root

import android.database.sqlite.SQLiteDatabase
import android.os.Process
import android.system.Os
import java.io.File
import java.security.MessageDigest

/**
 * Root-privileged Dolby inspection, multi-layer external mod detection,
 * immutable Golden Stock Backup, persistence drivers (Systemless + SQLite),
 * and dap.param.tee verification.
 */
object DolbyRootOperations {

    const val MODULE_ID = "zz_daxtune_overlay"
    const val MODULE_DIR = "/data/adb/modules/$MODULE_ID"
    const val MODULES_ROOT = "/data/adb/modules"
    const val SQLITE_DB_PATH = "/data/vendor/dolby/dax_sqlite3.db"
    const val LAST_COMMIT_SHA_FILE = "$MODULE_DIR/.last_commit_sha256"
    const val LAST_COMMIT_BOOT_ID_FILE = "$MODULE_DIR/.last_commit_boot_id"
    const val SYSTEM_PROP_FILE = "$MODULE_DIR/system.prop"
    const val SAVED_USER_PATCH_FILE = "$MODULE_DIR/user_patch.json"
    const val QUARANTINE_DIR = "$MODULE_DIR/quarantine"
    const val QUARANTINE_MANIFEST_FILE = "$QUARANTINE_DIR/manifest.txt"
    const val QUARANTINE_STASH_FILE = "$QUARANTINE_DIR/stashed.xml"

    private val xmlSearchDirs = listOf(
        "/odm/etc/dolby",
        "/my_product/etc/dolby",
        "/vendor/etc/dolby",
        "/system_ext/etc/dolby",
        "/system/etc/dolby"
    )

    fun probeEnvironment(
        backupDir: File,
        liveDapVersion: String = "",
        liveDeviceIdsByPort: Map<String, String> = emptyMap()
    ): DolbyDeviceEnvironment {
        val uid = Os.getuid()
        val pid = Process.myPid()
        val selinux = runCatching {
            File("/proc/self/attr/current").readText().trim('\u0000', '\n', ' ')
        }.getOrDefault("unknown")

        val oemPropVersion = getSystemProperty("ro.vendor.dolby.dax.version")
            .ifBlank { getSystemProperty("vendor.audio.dolby.dax.version") }

        val halInfo = detectHalService()
        val activeXmlPath = findActiveDaxXml() ?: ""
        val spatializerPath = findSpatializerXml() ?: ""

        val dbFile = File(SQLITE_DB_PATH)
        val dbSizeKb = if (dbFile.exists()) dbFile.length() / 1024L else 0L
        val dbMeta = readSqliteMetadata(dbFile, liveDeviceIdsByPort)

        val (xmlFmtParsed, xmlToolVersion) = readXmlHeaderVersions(activeXmlPath)
        val xmlFormatVersion = xmlFmtParsed.ifBlank { dbMeta.xmlVersion }
        val loadedLibs = findLoadedDolbyLibraries()
        val customBinaryModId = detectCustomDolbyBinaryMod(loadedLibs)
        val resolvedDapCore = liveDapVersion.ifBlank { extractDapCoreVersionFromLoadedLib(loadedLibs) }
        val dapCoreClean = formatDapCoreVersion(resolvedDapCore)
        val runtimeDaxVersion = buildList {
            if (dapCoreClean.isNotBlank()) add(dapCoreClean)
            if (xmlFormatVersion.isNotBlank()) add("XML $xmlFormatVersion")
        }.joinToString(" · ").ifBlank {
            oemPropVersion.ifBlank { "unknown" }
        }

        val externalMod = if (activeXmlPath.isNotEmpty()) {
            detectExternalModInfo(activeXmlPath)
        } else {
            ExternalModInfo(
                sourceType = ConfigSourceType.OEM_STOCK,
                moduleId = "",
                sourcePath = "",
                activeSha256 = "",
                oemStockSha256 = "",
                conflictWithDaxTune = false,
                lastCommittedSha256 = ""
            )
        }

        val goldenExists = File(backupDir, "golden_metadata.txt").exists()
        val moduleInstalled = File("$MODULE_DIR/module.prop").exists() && !File("$MODULE_DIR/disable").exists()
        val (quarModId, quarOrigPath) = readQuarantineInfo()

        return DolbyDeviceEnvironment(
            rootUid = uid,
            rootPid = pid,
            selinuxContext = selinux,
            daxVersion = runtimeDaxVersion,
            halInfo = halInfo,
            activeXmlPath = activeXmlPath,
            spatializerXmlPath = spatializerPath,
            sqliteDbPath = if (dbFile.exists()) SQLITE_DB_PATH else "",
            sqliteDbSizeKb = dbSizeKb,
            sqliteSignatureMd5 = dbMeta.signatureMd5,
            activeProfileId = dbMeta.profileId,
            dapEnabled = dbMeta.dapEnabled,
            externalMod = externalMod,
            goldenBackupExists = goldenExists,
            daxTuneModuleInstalled = moduleInstalled,
            dapCoreVersion = resolvedDapCore,
            xmlFormatVersion = xmlFormatVersion,
            xmlToolVersion = xmlToolVersion,
            oemPropVersion = oemPropVersion,
            customBinaryModId = customBinaryModId,
            activeTuningsByPort = dbMeta.activeTuningsByPort,
            quarantinedModuleId = quarModId,
            quarantinedOriginalPath = quarOrigPath
        )
    }

    data class IpcXmlLayers(
        val activePath: String,
        val oemPath: String,
        val liveMountedPath: String,
        val savedPatchPath: String
    )

    /**
     * Reads Layer 1 (active/payload XML), Layer 0 (True OEM Stock via isolated bind,ro),
     * live mounted system XML (for conflict rebase), and saved user_patch.json into [ipcDir],
     * and creates the immutable Golden Stock Snapshot if it does not yet exist.
     */
    fun loadXmlLayersToIpc(
        activeXmlPath: String,
        ipcDir: File,
        backupDir: File
    ): IpcXmlLayers {
        ipcDir.mkdirs()
        val activeFile = File(activeXmlPath)
        val activeOut = File(ipcDir, "active_dax.xml")
        val oemOut = File(ipcDir, "oem_stock_dax.xml")
        val liveMountedOut = File(ipcDir, "live_mounted_dax.xml")
        val patchOut = File(ipcDir, "saved_user_patch.json")

        val liveMountedBytes = activeFile.readBytes()
        liveMountedOut.writeBytes(liveMountedBytes)
        makeWorldReadableInAppDir(liveMountedOut)

        val moduleInstalled = File("$MODULE_DIR/module.prop").exists() &&
            !File("$MODULE_DIR/disable").exists() &&
            !File("$MODULE_DIR/remove").exists()
        val payloadFile = File(MODULE_DIR, "payload.xml")
        val activeBytes = if (moduleInstalled && payloadFile.isFile && payloadFile.length() > 0L) {
            payloadFile.readBytes()
        } else {
            liveMountedBytes
        }
        activeOut.writeBytes(activeBytes)
        makeWorldReadableInAppDir(activeOut)

        val oemBytes = readTrueOemStockBytes(activeXmlPath)
        if (oemBytes != null && oemBytes.isNotEmpty()) {
            oemOut.writeBytes(oemBytes)
            makeWorldReadableInAppDir(oemOut)
        } else {
            oemOut.delete()
        }

        val savedPatchFile = File(SAVED_USER_PATCH_FILE)
        val patchPath = if (savedPatchFile.isFile && savedPatchFile.length() > 0L) {
            runCatching {
                patchOut.writeBytes(savedPatchFile.readBytes())
                makeWorldReadableInAppDir(patchOut)
                patchOut.absolutePath
            }.getOrDefault("")
        } else {
            patchOut.delete()
            ""
        }

        ensureGoldenBackup(activeXmlPath, activeBytes, oemBytes, backupDir)
        return IpcXmlLayers(
            activePath = activeOut.absolutePath,
            oemPath = if (oemOut.exists()) oemOut.absolutePath else "",
            liveMountedPath = liveMountedOut.absolutePath,
            savedPatchPath = patchPath
        )
    }

    /**
     * Immutable Golden Stock Snapshot created once on first run (never overwritten).
     */
    fun ensureGoldenBackup(
        activeXmlPath: String,
        activeBytes: ByteArray,
        oemBytes: ByteArray?,
        backupDir: File
    ) {
        val metaFile = File(backupDir, "golden_metadata.txt")
        if (metaFile.exists()) return
        backupDir.mkdirs()

        File(backupDir, "golden_active.xml").writeBytes(activeBytes)
        if (oemBytes != null && oemBytes.isNotEmpty()) {
            File(backupDir, "golden_oem_stock.xml").writeBytes(oemBytes)
        }
        val dbFile = File(SQLITE_DB_PATH)
        if (dbFile.exists()) {
            runCatching { dbFile.copyTo(File(backupDir, "golden_dax_sqlite3.db"), overwrite = false) }
        }
        val selinux = runShell("ls -Z \"$activeXmlPath\" 2>/dev/null").trim()
        val meta = buildString {
            appendLine("active_xml_path=$activeXmlPath")
            appendLine("active_sha256=${sha256(activeBytes)}")
            appendLine("oem_stock_sha256=${oemBytes?.let { sha256(it) } ?: "unavailable"}")
            appendLine("selinux_ls=$selinux")
            appendLine("timestamp_ms=${System.currentTimeMillis()}")
        }
        metaFile.writeText(meta)
    }

    /**
     * Commits patched XML safely via systemless module /data/adb/modules/zz_daxtune_overlay/.
     * Compatible with Magisk, KernelSU (+ forks), APatch, Mountify, and NoMount,
     * with adaptive post-fs-data.sh fallback when an external skip_mount module (e.g. NLSound)
     * or custom OEM partition (/my_product) overrides the target path.
     */
    fun commitSystemlessModule(
        targetXmlPath: String,
        stagedXmlFile: File,
        userPatchJson: String = ""
    ): Pair<Boolean, String> {
        return try {
            val content = stagedXmlFile.readBytes()
            val commitSha = sha256(content)
            val modRoot = File(MODULE_DIR)
            modRoot.mkdirs()

            // Remove disable flag if previously disabled
            File(modRoot, "disable").delete()
            File(modRoot, "remove").delete()

            // Opt-in handshake marker for friendly modules (e.g., future NLSound integration)
            File(modRoot, "takeover_dax_xml").writeText("active\n")
            File(LAST_COMMIT_SHA_FILE).writeText(commitSha)
            val bootId = readBootId()
            if (bootId.isNotEmpty()) {
                File(LAST_COMMIT_BOOT_ID_FILE).writeText(bootId)
            }

            if (userPatchJson.isNotBlank()) {
                File(SAVED_USER_PATCH_FILE).writeText(userPatchJson)
                runShell("chmod 0644 \"$SAVED_USER_PATCH_FILE\"")
            }

            // Standard module.prop
            File(modRoot, "module.prop").writeText(
                """
                id=$MODULE_ID
                name=DaxTune Dolby Overlay
                version=v1.0
                versionCode=1
                author=DaxTune
                description=Systemless Dolby DAX configuration overlay managed by DaxTune.
                """.trimIndent() + "\n"
            )

            // Mirror into standard system/<rel> for Magisk / KSU / APatch / Mountify / NoMount
            val relPath = targetXmlPath.removePrefix("/")
            val systemRelPath = if (relPath.startsWith("system/")) relPath else "system/$relPath"
            val overlayTarget = File(modRoot, systemRelPath)
            overlayTarget.parentFile?.mkdirs()
            overlayTarget.writeBytes(content)

            // Also keep canonical copy in modRoot/payload.xml for adaptive boot-stage hooks
            val payloadFile = File(modRoot, "payload.xml")
            payloadFile.writeBytes(content)

            // Ensure proper permissions and SELinux context
            runShell(
                "chmod 0644 \"${overlayTarget.absolutePath}\" \"${payloadFile.absolutePath}\" && " +
                    "(chcon --reference=\"$targetXmlPath\" \"${overlayTarget.absolutePath}\" \"${payloadFile.absolutePath}\" 2>/dev/null || " +
                    "chcon u:object_r:vendor_configs_file:s0 \"${overlayTarget.absolutePath}\" \"${payloadFile.absolutePath}\" 2>/dev/null || true)"
            )

            // Shared idempotent bind-mount guard:
            // Only performs mount -o bind if active file does NOT already match our committed SHA-256
            // (stays mount-clean on Mountify / NoMount when no external module conflicts, while
            // reliably reclaiming priority over aggressive skip_mount modules such as NLSound).
            val earlyMountScript = """
                #!/system/bin/sh
                MODDIR=${'$'}{0%/*}
                TARGET="$targetXmlPath"
                PAYLOAD="${'$'}MODDIR/payload.xml"
                EXPECTED="$commitSha"

                [ -f "${'$'}PAYLOAD" ] || exit 0
                [ -f "${'$'}TARGET" ] || exit 0
                grep -q '</dolby>' "${'$'}PAYLOAD" 2>/dev/null || exit 0

                CURRENT=${'$'}(sha256sum "${'$'}TARGET" 2>/dev/null | cut -d' ' -f1)
                if [ "${'$'}CURRENT" != "${'$'}EXPECTED" ]; then
                    chmod 0644 "${'$'}PAYLOAD"
                    chcon --reference="${'$'}TARGET" "${'$'}PAYLOAD" 2>/dev/null || chcon u:object_r:vendor_configs_file:s0 "${'$'}PAYLOAD" 2>/dev/null
                    mount -o bind "${'$'}PAYLOAD" "${'$'}TARGET" 2>/dev/null
                fi
            """.trimIndent() + "\n"

            // Stage 1: post-fs-data.sh (early boot on Magisk / KSU / APatch)
            val postFsScript = File(modRoot, "post-fs-data.sh")
            postFsScript.writeText(earlyMountScript)

            // Stage 2: post-mount.sh (KernelSU / APatch: runs strictly AFTER all post-fs-data.sh & overlays,
            // BEFORE audio HAL starts — wins deterministically regardless of f2fs/ext4 directory order)
            val postMountScript = File(modRoot, "post-mount.sh")
            postMountScript.writeText(earlyMountScript)

            // Stage 3: service.sh (Magisk fallback & safety net against late service.sh bind-mounts):
            // Checks once on late_start and once after sys.boot_completed=1; ONLY if another module
            // overrode TARGET does it re-bind in init namespace (PID 1) and softly restart Dolby DMS.
            val serviceScript = File(modRoot, "service.sh")
            serviceScript.writeText(
                """
                #!/system/bin/sh
                MODDIR=${'$'}{0%/*}
                TARGET="$targetXmlPath"
                PAYLOAD="${'$'}MODDIR/payload.xml"
                EXPECTED="$commitSha"

                enforce_and_reload() {
                    [ -f "${'$'}PAYLOAD" ] || return 0
                    [ -f "${'$'}TARGET" ] || return 0
                    grep -q '</dolby>' "${'$'}PAYLOAD" 2>/dev/null || return 0

                    CURRENT=${'$'}(sha256sum "${'$'}TARGET" 2>/dev/null | cut -d' ' -f1)
                    [ "${'$'}CURRENT" = "${'$'}EXPECTED" ] && return 0

                    chmod 0644 "${'$'}PAYLOAD"
                    chcon --reference="${'$'}TARGET" "${'$'}PAYLOAD" 2>/dev/null || chcon u:object_r:vendor_configs_file:s0 "${'$'}PAYLOAD" 2>/dev/null
                    nsenter -t 1 -m mount -o bind "${'$'}PAYLOAD" "${'$'}TARGET" 2>/dev/null || mount -o bind "${'$'}PAYLOAD" "${'$'}TARGET" 2>/dev/null

                    for svc in ${'$'}(getprop | grep -E '^\[init\.svc\.[^]]*dms[^]]*\]: \[running\]${'$'}' | sed -n 's/^\[init\.svc\.\([^]]*\)\].*/\1/p'); do
                        stop "${'$'}svc" 2>/dev/null
                        sleep 1
                        start "${'$'}svc" 2>/dev/null
                    done
                }

                enforce_and_reload

                i=0
                while [ "${'$'}(getprop sys.boot_completed)" != "1" ] && [ "${'$'}i" -lt 60 ]; do
                    sleep 2
                    i=${'$'}((i + 1))
                done
                sleep 8
                enforce_and_reload
                """.trimIndent() + "\n"
            )

            runShell(
                "chmod 0755 \"${postFsScript.absolutePath}\" \"${postMountScript.absolutePath}\" \"${serviceScript.absolutePath}\""
            )

            true to "Module $MODULE_ID updated (SHA256=${commitSha.take(12)}). Reboot to apply permanently."
        } catch (t: Throwable) {
            false to "Commit failed: ${t.message}"
        }
    }

    /**
     * Opt-in surgical quarantine: moves ONLY the single conflicting Dolby XML file inside a
     * third-party module (e.g. NLSound) into DaxTune's reversible quarantine folder, leaving
     * the rest of the third-party module completely intact and active.
     */
    fun quarantineExternalDolbyXml(
        moduleId: String,
        sourcePath: String,
        targetXmlPath: String
    ): Pair<Boolean, String> {
        return try {
            val normalizedPath = normalizeModulePath(sourcePath)
            val srcFile = File(normalizedPath)
            val canonicalSrc = srcFile.canonicalPath
            val canonicalModulesRoot = File(MODULES_ROOT).canonicalPath
            val canonicalOwnDir = File(MODULE_DIR).canonicalPath

            if (!canonicalSrc.startsWith("$canonicalModulesRoot/") ||
                canonicalSrc.startsWith("$canonicalOwnDir/") ||
                !canonicalSrc.endsWith(".xml", ignoreCase = true) ||
                !srcFile.isFile
            ) {
                return false to "Refused to touch non-module file: $normalizedPath"
            }

            if (File(QUARANTINE_MANIFEST_FILE).isFile && readQuarantineInfo().second != canonicalSrc) {
                restoreQuarantinedXml()
            }

            val qDir = File(QUARANTINE_DIR)
            qDir.mkdirs()
            val stashFile = File(QUARANTINE_STASH_FILE)
            val bytes = srcFile.readBytes()
            val origSha = sha256(bytes)
            stashFile.writeBytes(bytes)
            if (sha256(stashFile.readBytes()) != origSha) {
                return false to "Quarantine backup verification failed"
            }

            val cleanModId = moduleId.ifBlank { extractModuleIdFromPath(canonicalSrc) }
            File(QUARANTINE_MANIFEST_FILE).writeText(
                "moduleId=$cleanModId\noriginalPath=$canonicalSrc\nsha256=$origSha\n"
            )
            if (!srcFile.delete()) {
                return false to "Failed to remove original conflicting XML: $canonicalSrc"
            }

            // Immediately apply DaxTune's payload.xml on top if present, and reload DMS.
            val payload = File(MODULE_DIR, "payload.xml")
            if (payload.isFile && targetXmlPath.isNotBlank() && File(targetXmlPath).exists()) {
                runShell(
                    "chmod 0644 \"${payload.absolutePath}\" && " +
                        "(chcon --reference=\"$targetXmlPath\" \"${payload.absolutePath}\" 2>/dev/null || " +
                        "chcon u:object_r:vendor_configs_file:s0 \"${payload.absolutePath}\" 2>/dev/null || true) && " +
                        "(nsenter -t 1 -m mount -o bind \"${payload.absolutePath}\" \"$targetXmlPath\" 2>/dev/null || " +
                        "mount -o bind \"${payload.absolutePath}\" \"$targetXmlPath\" 2>/dev/null || true)"
                )
                restartDolbyDmsServices()
            }

            true to "Moved $cleanModId Dolby XML to backup (other module features stay intact)."
        } catch (t: Throwable) {
            false to "Quarantine failed: ${t.message}"
        }
    }

    /**
     * Restores a previously quarantined single Dolby XML file back to its original module path.
     */
    fun restoreQuarantinedXml(): Pair<Boolean, String> {
        return try {
            val (modId, origPath) = readQuarantineInfo()
            val stashFile = File(QUARANTINE_STASH_FILE)
            if (origPath.isBlank() || !stashFile.isFile) {
                return false to "No quarantined module XML found"
            }
            val dest = File(origPath)
            dest.parentFile?.mkdirs()
            dest.writeBytes(stashFile.readBytes())
            runShell("chmod 0644 \"${dest.absolutePath}\"")
            runShell("rm -rf \"$QUARANTINE_DIR\"")
            true to "Restored Dolby XML back to ${modId.ifBlank { "module" }}. Reboot to re-apply."
        } catch (t: Throwable) {
            false to "Restore failed: ${t.message}"
        }
    }

    private fun readQuarantineInfo(): Pair<String, String> {
        val manifest = File(QUARANTINE_MANIFEST_FILE)
        if (!manifest.isFile || !File(QUARANTINE_STASH_FILE).isFile) return "" to ""
        return runCatching {
            var modId = ""
            var origPath = ""
            manifest.readLines().forEach { line ->
                when {
                    line.startsWith("moduleId=") -> modId = line.removePrefix("moduleId=").trim()
                    line.startsWith("originalPath=") -> origPath = line.removePrefix("originalPath=").trim()
                }
            }
            modId to origPath
        }.getOrDefault("" to "")
    }

    private fun normalizeModulePath(raw: String): String {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("/data/adb/modules/") -> trimmed
            trimmed.startsWith("/adb/modules/") -> "/data$trimmed"
            else -> trimmed
        }
    }

    private fun restartDolbyDmsServices() {
        runShell(
            "for svc in \$(getprop | grep -E '^\\[init\\.svc\\.[^]]*dms[^]]*\\]: \\[running\\]\$' | " +
                "sed -n 's/^\\[init\\.svc\\.\\([^]]*\\)\\].*/\\1/p'); do " +
                "stop \"\$svc\" 2>/dev/null; sleep 1; start \"\$svc\" 2>/dev/null; done"
        )
    }

    /**
     * Direct SQLite Sync: updates selected profile/tuning fields inside /data/vendor/dolby/dax_sqlite3.db
     * without creating any filesystem overlay, preserving strict ownership (media:audio, 0600, vendor_data_file).
     */
    fun commitDirectSqliteTuningParam(
        tuningName: String,
        columnName: String,
        newValue: String
    ): Pair<Boolean, String> {
        val dbFile = File(SQLITE_DB_PATH)
        if (!dbFile.exists()) return false to "dax_sqlite3.db not found"
        if (!columnName.matches(Regex("^[a-z0-9_]+$"))) return false to "Invalid SQLite column: $columnName"
        return try {
            val db = SQLiteDatabase.openDatabase(SQLITE_DB_PATH, null, SQLiteDatabase.OPEN_READWRITE)
            db.use {
                val stmt = it.compileStatement("UPDATE tunings SET $columnName = ? WHERE name = ?")
                stmt.bindString(1, newValue)
                stmt.bindString(2, tuningName)
                val rows = stmt.executeUpdateDelete()
                stmt.close()
                runShell("chown media:audio \"$SQLITE_DB_PATH\" && chmod 0600 \"$SQLITE_DB_PATH\" && chcon u:object_r:vendor_data_file:s0 \"$SQLITE_DB_PATH\" 2>/dev/null || true")
                true to "Updated $rows row(s) in dax_sqlite3.db (tunings.$columnName)"
            }
        } catch (t: Throwable) {
            false to "SQLite update failed: ${t.message}"
        }
    }

    /**
     * Removes the DaxTune systemless overlay module to restore previous/stock state.
     */
    fun removeSystemlessModule(): Pair<Boolean, String> {
        return try {
            val restoredNote = if (File(QUARANTINE_MANIFEST_FILE).isFile) {
                val (restored, _) = restoreQuarantinedXml()
                if (restored) " Quarantined module XML restored." else ""
            } else {
                ""
            }
            val dir = File(MODULE_DIR)
            if (dir.exists()) {
                runShell("rm -rf \"$MODULE_DIR\"")
            }
            true to "Removed $MODULE_ID.$restoredNote Reboot to restore previous config."
        } catch (t: Throwable) {
            false to "Restore failed: ${t.message}"
        }
    }

    /**
     * Captures live applied DSP parameters using verified vendor.dolby.dap.param.tee bitmask (bit 1 = logcat).
     * Always resets vendor.dolby.dap.param.tee back to 0 in a finally block.
     */
    fun captureTeeSnapshot(): TeeVerificationResult {
        return try {
            runShell("logcat -c 2>/dev/null || true")
            runShell("setprop vendor.dolby.dap.param.tee 2")
            Thread.sleep(450)
            val raw = runShell("logcat -d -s DlbDlbBufferAdapter:V -t 80 2>/dev/null")
            val lines = raw.lines().filter { it.isNotBlank() }
            val parsed = linkedMapOf<String, String>()
            val paramRegex = Regex("dumpParams\\(([^=\\s]+)\\s*=\\s*(.+?)\\)\\s*$")
            for (line in lines) {
                val m = paramRegex.find(line)
                if (m != null) {
                    parsed[m.groupValues[1]] = m.groupValues[2]
                }
            }
            TeeVerificationResult(success = true, lines = lines, parsedParams = parsed)
        } catch (t: Throwable) {
            TeeVerificationResult(success = false, lines = emptyList(), parsedParams = emptyMap(), error = t.message ?: "error")
        } finally {
            runCatching { runShell("setprop vendor.dolby.dap.param.tee 0") }
        }
    }

    /**
     * Scans native Dolby/audio ELF64 binaries (AArch64 ADRP+ADD verification) + live root getprop
     * + persisted zz_daxtune_overlay/system.prop to separate genuine binary-read props from placebo.
     */
    fun scanDolbyProperties(): List<DolbySystemProperty> {
        val liveProps = linkedMapOf<String, String>()
        val raw = runShell("getprop")
        val lineRegex = Regex("^\\[([^\\]]+)\\]: \\[(.*)\\]$")
        for (line in raw.lines()) {
            val m = lineRegex.matchEntire(line.trim()) ?: continue
            liveProps[m.groupValues[1]] = m.groupValues[2]
        }

        val persistedProps = readPersistedSystemProps()
        return DolbyElfPropScanner.scanDeviceProperties(liveProps, persistedProps)
    }

    /**
     * Sets a Dolby system property live (setprop / resetprop) and optionally persists it
     * in /data/adb/modules/zz_daxtune_overlay/system.prop.
     */
    fun setDolbyProperty(key: String, value: String, persistToModule: Boolean): Pair<Boolean, String> {
        val cleanKey = key.trim()
        val cleanVal = value.trim()
        if (!cleanKey.matches(Regex("^[a-zA-Z0-9._-]{4,92}$"))) {
            return false to "Invalid property key: $cleanKey"
        }
        if (cleanVal.any { it == '\n' || it == '\r' || it == '\u0000' || it == '\'' || it == '"' || it == '`' || it == '$' }) {
            return false to "Unsupported characters in property value"
        }

        val hasResetprop = runShell("command -v resetprop 2>/dev/null").trim().isNotEmpty()
        val isRo = cleanKey.startsWith("ro.")
        val liveCmd = when {
            cleanVal.isEmpty() && hasResetprop -> "resetprop --delete \"$cleanKey\" 2>&1"
            cleanVal.isEmpty() -> "setprop \"$cleanKey\" \"\" 2>&1"
            isRo && hasResetprop -> "resetprop \"$cleanKey\" \"$cleanVal\" 2>&1"
            !isRo -> "setprop \"$cleanKey\" \"$cleanVal\" 2>&1"
            else -> ""
        }

        val liveNote = if (liveCmd.isNotEmpty()) {
            val out = runShell(liveCmd).trim()
            if (out.isNotEmpty()) " ($out)" else ""
        } else {
            " (ro.* requires reboot)"
        }

        if (persistToModule) {
            val modRoot = File(MODULE_DIR)
            modRoot.mkdirs()
            val modProp = File(modRoot, "module.prop")
            if (!modProp.exists()) {
                modProp.writeText(
                    """
                    id=$MODULE_ID
                    name=DaxTune Dolby Overlay
                    version=v1.0
                    versionCode=1
                    author=DaxTune
                    description=Systemless Dolby DAX configuration overlay managed by DaxTune.
                    """.trimIndent() + "\n"
                )
            }
            val map = readPersistedSystemProps().toMutableMap()
            if (cleanVal.isEmpty()) map.remove(cleanKey) else map[cleanKey] = cleanVal
            val propFile = File(SYSTEM_PROP_FILE)
            if (map.isEmpty()) {
                propFile.delete()
            } else {
                val text = map.entries.joinToString("\n") { "${it.key}=${it.value}" } + "\n"
                propFile.writeText(text)
                runShell("chmod 0644 \"${propFile.absolutePath}\"")
            }
        }

        val persistMsg = if (persistToModule) " + system.prop" else ""
        return true to "$cleanKey=$cleanVal$persistMsg$liveNote"
    }

    private fun readPersistedSystemProps(): Map<String, String> {
        val file = File(SYSTEM_PROP_FILE)
        if (!file.isFile) return emptyMap()
        val out = linkedMapOf<String, String>()
        runCatching {
            file.readLines().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
                val idx = trimmed.indexOf('=')
                if (idx > 0) {
                    out[trimmed.substring(0, idx).trim()] = trimmed.substring(idx + 1).trim()
                }
            }
        }
        return out
    }

    /**
     * 4-Signal External Mod Detector (mountinfo of DMS PID + stat st_dev + module SHA-256 + conflict check).
     */
    private fun detectExternalModInfo(activeXmlPath: String): ExternalModInfo {
        val activeFile = File(activeXmlPath)
        val activeBytes = runCatching { activeFile.readBytes() }.getOrNull()
        val activeSha = activeBytes?.let { sha256(it) } ?: ""
        val oemBytes = readTrueOemStockBytes(activeXmlPath)
        val oemSha = oemBytes?.let { sha256(it) } ?: ""
        val lastCommittedSha = runCatching { File(LAST_COMMIT_SHA_FILE).readText().trim() }.getOrDefault("")
        val lastCommitBootId = runCatching { File(LAST_COMMIT_BOOT_ID_FILE).readText().trim() }.getOrDefault("")
        val currentBootId = readBootId()
        val committedThisBoot = currentBootId.isNotEmpty() && lastCommitBootId == currentBootId
        val moduleInstalled = File("$MODULE_DIR/module.prop").exists() && !File("$MODULE_DIR/disable").exists()
        val conflict = moduleInstalled &&
            !committedThisBoot &&
            lastCommittedSha.isNotEmpty() &&
            activeSha.isNotEmpty() &&
            activeSha != lastCommittedSha

        // Signal 1: /proc/<dms_pid>/mountinfo (fallback /proc/1/mountinfo)
        val dmsPid = findDolbyDmsPid()
        val mountInfoPath = if (dmsPid != null) "/proc/$dmsPid/mountinfo" else "/proc/1/mountinfo"
        val mountLines = runCatching { File(mountInfoPath).readLines() }
            .getOrElse { runCatching { File("/proc/1/mountinfo").readLines() }.getOrDefault(emptyList()) }

        for (line in mountLines) {
            val parts = line.split(" ")
            if (parts.size < 5) continue
            val mountPoint = parts[4]
            if (mountPoint == activeXmlPath) {
                val rootField = normalizeModulePath(parts[3])
                val modId = extractModuleIdFromPath(rootField)
                val srcType = if (modId == MODULE_ID) ConfigSourceType.DAXTUNE_OVERLAY else ConfigSourceType.BIND_MOUNT
                return ExternalModInfo(srcType, modId, rootField, activeSha, oemSha, conflict, lastCommittedSha)
            }
            if (activeXmlPath.startsWith("$mountPoint/") && line.contains(" - overlay ")) {
                val modMatch = findModuleBySha256(activeSha)
                val modId = modMatch?.first ?: "overlayfs"
                val srcType = if (modId == MODULE_ID) ConfigSourceType.DAXTUNE_OVERLAY else ConfigSourceType.OVERLAYFS
                return ExternalModInfo(srcType, modId, modMatch?.second ?: mountPoint, activeSha, oemSha, conflict, lastCommittedSha)
            }
        }

        // Signal 2 & 3: stat().st_dev mismatch OR enabled module SHA-256 match (handles NoMount VFS redirect!)
        val devMismatch = runCatching {
            val parent = activeFile.parentFile ?: return@runCatching false
            Os.stat(activeXmlPath).st_dev != Os.stat(parent.absolutePath).st_dev
        }.getOrDefault(false)

        val modMatch = if (activeSha.isNotEmpty()) findModuleBySha256(activeSha) else null
        if (modMatch != null) {
            val srcType = if (modMatch.first == MODULE_ID) ConfigSourceType.DAXTUNE_OVERLAY else ConfigSourceType.NOMOUNT_OR_HIDDEN
            return ExternalModInfo(srcType, modMatch.first, modMatch.second, activeSha, oemSha, conflict, lastCommittedSha)
        }
        if (devMismatch || (oemSha.isNotEmpty() && activeSha.isNotEmpty() && oemSha != activeSha)) {
            return ExternalModInfo(ConfigSourceType.NOMOUNT_OR_HIDDEN, "unknown_mod", activeXmlPath, activeSha, oemSha, conflict, lastCommittedSha)
        }

        return ExternalModInfo(ConfigSourceType.OEM_STOCK, "", activeXmlPath, activeSha, oemSha, conflict, lastCommittedSha)
    }

    /**
     * Reads underlying True OEM Stock file via a non-recursive RO bind-mount of the top-level
     * partition (e.g. /odm, /vendor, /my_product). Linux non-recursive MS_BIND exposes the raw
     * underlying RO filesystem without child bind-mounts and NEVER touches or unmounts live mounts.
     */
    private fun readTrueOemStockBytes(activeXmlPath: String): ByteArray? {
        val segments = activeXmlPath.removePrefix("/").split("/")
        if (segments.size < 2) return null
        val partition = "/${segments[0]}"
        val relPath = segments.drop(1).joinToString("/")
        val peekDir = "/data/local/tmp/.daxtune_oem_peek_${Process.myPid()}"
        return runCatching {
            val script = """
                mkdir -p "$peekDir" 2>/dev/null || exit 1
                if mount -o bind,ro "$partition" "$peekDir" 2>/dev/null; then
                    cat "$peekDir/$relPath" 2>/dev/null
                    rc=${'$'}?
                    umount "$peekDir" 2>/dev/null
                    rmdir "$peekDir" 2>/dev/null
                    exit ${'$'}rc
                else
                    rmdir "$peekDir" 2>/dev/null
                    exit 1
                fi
            """.trimIndent()
            val proc = ProcessBuilder("sh", "-c", script).start()
            val bytes = proc.inputStream.readBytes()
            val code = proc.waitFor()
            if (code == 0 && bytes.isNotEmpty()) bytes else null
        }.getOrNull()
    }

    private fun findModuleBySha256(targetSha: String): Pair<String, String>? {
        val root = File(MODULES_ROOT)
        if (!root.isDirectory) return null
        val modules = root.listFiles()?.filter { it.isDirectory && !File(it, "disable").exists() }.orEmpty()
        for (mod in modules) {
            val xmls = mod.walkTopDown().maxDepth(6).filter {
                it.isFile && it.name.endsWith(".xml", ignoreCase = true) &&
                    (it.name.contains("dax", true) || it.name.contains("dolby", true))
            }
            for (f in xmls) {
                val sha = runCatching { sha256(f.readBytes()) }.getOrNull() ?: continue
                if (sha == targetSha) {
                    return mod.name to f.absolutePath
                }
            }
        }
        return null
    }

    private fun findDolbyDmsPid(): Int? {
        val procDir = File("/proc")
        val pids = procDir.listFiles()?.filter { it.isDirectory && it.name.all(Char::isDigit) }.orEmpty()
        for (p in pids) {
            val cmd = runCatching { File(p, "cmdline").readText() }.getOrDefault("")
            if (cmd.contains("dolby") && cmd.contains("dms")) {
                return p.name.toIntOrNull()
            }
        }
        return null
    }

    private fun extractModuleIdFromPath(path: String): String {
        val marker = "/adb/modules/"
        val idx = path.indexOf(marker)
        if (idx < 0) return "unknown"
        return path.substring(idx + marker.length).substringBefore("/")
    }

    private fun detectHalService(): String {
        val hidl = runShell("lshal 2>/dev/null | grep -iE 'dolby.*dms' | head -n 1").trim()
        if (hidl.isNotEmpty()) {
            val token = hidl.split(Regex("\\s+")).firstOrNull { it.contains("::") } ?: hidl
            return "HIDL: $token"
        }
        val aidl = runShell("service list 2>/dev/null | grep -iE 'dolby.*dms' | head -n 1").trim()
        if (aidl.isNotEmpty()) return "AIDL: $aidl"
        return "AudioEffect DAP (UUID 9d4921da)"
    }

    private fun findActiveDaxXml(): String? {
        for (dirPath in xmlSearchDirs) {
            val dir = File(dirPath)
            if (!dir.isDirectory) continue
            val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".xml", ignoreCase = true) }.orEmpty()
            val match = files.firstOrNull {
                val n = it.name.lowercase()
                n.contains("dax") && n.contains("default") && !n.contains("spatializer")
            } ?: files.firstOrNull { it.name.equals("dax-default.xml", ignoreCase = true) }
            if (match != null) return match.absolutePath
        }
        return null
    }

    private fun findSpatializerXml(): String? {
        for (dirPath in xmlSearchDirs) {
            val dir = File(dirPath)
            if (!dir.isDirectory) continue
            val match = dir.listFiles()?.firstOrNull {
                it.isFile && it.name.lowercase().contains("spatializer") && it.name.endsWith(".xml", true)
            }
            if (match != null) return match.absolutePath
        }
        return null
    }

    data class LiveSqliteState(
        val profileId: Int,
        val dapEnabled: Boolean,
        val activeTuningsByPort: Map<String, String>
    )

    fun readLiveSqliteState(liveDeviceIdsByPort: Map<String, String> = emptyMap()): LiveSqliteState {
        val meta = readSqliteMetadata(File(SQLITE_DB_PATH), liveDeviceIdsByPort)
        return LiveSqliteState(
            profileId = meta.profileId,
            dapEnabled = meta.dapEnabled,
            activeTuningsByPort = meta.activeTuningsByPort
        )
    }

    private data class SqliteMeta(
        val signatureMd5: String,
        val profileId: Int,
        val dapEnabled: Boolean,
        val xmlVersion: String = "",
        val activeTuningsByPort: Map<String, String> = emptyMap()
    )

    private fun readSqliteMetadata(
        dbFile: File,
        liveDeviceIdsByPort: Map<String, String> = emptyMap()
    ): SqliteMeta {
        val knownPorts = listOf("internal_speaker", "headphone", "bluetooth", "usb", "hdmi", "miracast")
        if (!dbFile.exists()) {
            val fallbackByPort = linkedMapOf<String, String>()
            for (port in knownPorts) {
                val dev = liveDeviceIdsByPort[port]?.trim().orEmpty()
                if (dev.isNotEmpty()) fallbackByPort[port] = dev
            }
            return SqliteMeta("", -1, false, activeTuningsByPort = fallbackByPort)
        }
        return runCatching {
            val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            db.use {
                val map = mutableMapOf<String, String>()
                it.rawQuery("SELECT key, value FROM configuration", null).use { c ->
                    while (c.moveToNext()) {
                        map[c.getString(0)] = c.getString(1) ?: ""
                    }
                }
                val deviceToTuning = mutableMapOf<Pair<String, String>, String>()
                runCatching {
                    it.rawQuery("SELECT port, device, tuning FROM device_tunings", null).use { c ->
                        while (c.moveToNext()) {
                            val port = c.getString(0) ?: continue
                            val device = c.getString(1) ?: continue
                            val tuning = c.getString(2) ?: continue
                            deviceToTuning[port.lowercase() to device.lowercase()] = tuning
                        }
                    }
                }
                val activeByPort = linkedMapOf<String, String>()
                for (port in knownPorts) {
                    val activeDevId = liveDeviceIdsByPort[port]?.trim().takeIf { !it.isNullOrEmpty() }
                        ?: map[port]?.trim().orEmpty()
                    if (activeDevId.isEmpty()) continue
                    val resolved = deviceToTuning[port to activeDevId.lowercase()]
                        ?: deviceToTuning.entries.firstOrNull { (k, _) -> k.second == activeDevId.lowercase() }?.value
                        ?: activeDevId
                    activeByPort[port] = resolved
                }
                SqliteMeta(
                    signatureMd5 = map["signature"].orEmpty(),
                    profileId = map["Profile"]?.toIntOrNull() ?: -1,
                    dapEnabled = map["State"].equals("true", ignoreCase = true) || map["State"] == "1",
                    xmlVersion = map["version"].orEmpty(),
                    activeTuningsByPort = activeByPort
                )
            }
        }.getOrDefault(
            SqliteMeta("", -1, false, activeTuningsByPort = liveDeviceIdsByPort)
        )
    }

    private fun formatDapCoreVersion(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""
        val m = Regex("^(DAP\\d+)v([A-Za-z])(.*)$").find(s)
        if (m != null) {
            return "${m.groupValues[1]} ${m.groupValues[2]}${m.groupValues[3]}".trim()
        }
        val mNum = Regex("^(DAP\\d+)v(\\d.*)$").find(s)
        if (mNum != null) {
            return "${mNum.groupValues[1]} v${mNum.groupValues[2]}".trim()
        }
        return s
    }

    private fun readXmlHeaderVersions(xmlPath: String): Pair<String, String> {
        if (xmlPath.isBlank()) return "" to ""
        return runCatching {
            val file = File(xmlPath)
            if (!file.isFile) return "" to ""
            val buf = ByteArray(4096)
            val n = file.inputStream().use { it.read(buf) }
            if (n <= 0) return "" to ""
            val head = String(buf, 0, n, Charsets.UTF_8)
            fun parseTag(tag: String): String {
                val tagRegex = Regex("<$tag\\b([^>]*)>")
                val attrs = tagRegex.find(head)?.groupValues?.get(1) ?: return ""
                val maj = Regex("major\\s*=\\s*\"([^\"]+)\"").find(attrs)?.groupValues?.get(1) ?: return ""
                val min = Regex("minor\\s*=\\s*\"([^\"]+)\"").find(attrs)?.groupValues?.get(1) ?: "0"
                val mnt = Regex("maintenance\\s*=\\s*\"([^\"]+)\"").find(attrs)?.groupValues?.get(1) ?: "0"
                return "$maj.$min.$mnt"
            }
            parseTag("format_version") to parseTag("tool_version")
        }.getOrDefault("" to "")
    }

    private data class LoadedDolbyLibs(val paths: Set<String>, val samplePid: Int?)

    private fun findLoadedDolbyLibraries(): LoadedDolbyLibs {
        return runCatching {
            val loadedLibs = linkedSetOf<String>()
            val procDir = File("/proc")
            val pids = procDir.listFiles()?.filter { it.isDirectory && it.name.all(Char::isDigit) }.orEmpty()
            var targetMountPid: Int? = null
            for (p in pids) {
                val cmd = runCatching { File(p, "cmdline").readText() }.getOrDefault("")
                if (!cmd.contains("audio") && !cmd.contains("dolby")) continue
                val lines = runCatching { File(p, "maps").readLines() }.getOrDefault(emptyList())
                for (line in lines) {
                    val idx = line.indexOf('/')
                    if (idx < 0) continue
                    val path = line.substring(idx).trim()
                    val name = path.substringAfterLast('/')
                    if ((name.startsWith("libswdap") || name.startsWith("libdlbdsservice")) && name.endsWith(".so")) {
                        loadedLibs += path
                        if (targetMountPid == null) targetMountPid = p.name.toIntOrNull()
                    }
                }
            }
            LoadedDolbyLibs(loadedLibs, targetMountPid)
        }.getOrDefault(LoadedDolbyLibs(emptySet(), null))
    }

    /**
     * Fallback runtime core version reader directly from the live-mapped `libswdap*.so` binary
     * when AudioEffect.getParameter(EFFECT_PARAM_VERSION) returns -ENOSYS (effect standby/inactive).
     */
    private fun extractDapCoreVersionFromLoadedLib(loaded: LoadedDolbyLibs): String {
        val swdapPath = loaded.paths.firstOrNull { it.substringAfterLast('/').startsWith("libswdap") }
            ?: return ""
        return runCatching {
            val bytes = File(swdapPath).readBytes()
            val latin = String(bytes, Charsets.ISO_8859_1)
            val prefix = when {
                latin.contains("DAP3v\u0000") -> "DAP3v"
                latin.contains("DAP2v\u0000") -> "DAP2v"
                else -> "DAP2v"
            }
            val mobileMatch = Regex("\u0000(MOBILE v\\d+\\.\\d+(?:\\.\\d+)?)\u0000").find(latin)
            if (mobileMatch != null) {
                return "$prefix${mobileMatch.groupValues[1]}"
            }
            val genericMatch = Regex("\u0000(DAP\\d+v[A-Za-z0-9._ -]{2,20})\u0000").find(latin)
            genericMatch?.groupValues?.get(1)?.trim().orEmpty()
        }.getOrDefault("")
    }

    /**
     * Checks whether loaded Dolby native libraries (libswdap*.so / libdlbdsservice*.so)
     * were replaced by a custom Magisk/KSU module.
     */
    private fun detectCustomDolbyBinaryMod(loaded: LoadedDolbyLibs): String {
        return runCatching {
            val loadedLibs = loaded.paths
            val targetMountPid = loaded.samplePid
            if (loadedLibs.isEmpty()) return ""

            // Signal 1: bind-mount directly from /data/adb/modules/<id>/
            val mountLines = runCatching {
                File(if (targetMountPid != null) "/proc/$targetMountPid/mountinfo" else "/proc/1/mountinfo").readLines()
            }.getOrDefault(emptyList())
            for (libPath in loadedLibs) {
                for (ml in mountLines) {
                    val parts = ml.split(" ")
                    if (parts.size < 5) continue
                    if (parts[4] == libPath) {
                        val modId = extractModuleIdFromPath(parts[3])
                        if (modId != "unknown" && modId != MODULE_ID) return modId
                    }
                }
            }

            // Signal 2: active module shipping an identical libswdap*/libdlbdsservice* binary (OverlayFS / NoMount)
            val modulesRoot = File(MODULES_ROOT)
            val modules = modulesRoot.listFiles()
                ?.filter { it.isDirectory && it.name != MODULE_ID && !File(it, "disable").exists() }
                .orEmpty()
            if (modules.isEmpty()) return ""
            for (libPath in loadedLibs) {
                val activeFile = File(libPath)
                if (!activeFile.isFile) continue
                val activeLen = activeFile.length()
                val activeName = activeFile.name
                var activeSha: String? = null
                for (mod in modules) {
                    val candidates = mod.walkTopDown().maxDepth(6).filter {
                        it.isFile && it.name == activeName && it.length() == activeLen
                    }
                    for (cand in candidates) {
                        if (activeSha == null) activeSha = runCatching { sha256(activeFile.readBytes()) }.getOrNull()
                        val candSha = runCatching { sha256(cand.readBytes()) }.getOrNull()
                        if (activeSha != null && activeSha == candSha) {
                            return mod.name
                        }
                    }
                }
            }
            ""
        }.getOrDefault("")
    }

    private fun getSystemProperty(key: String): String {
        return runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, key, "") as? String).orEmpty().trim()
        }.getOrDefault("")
    }

    private fun runShell(cmd: String): String {
        return runCatching {
            val proc = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText()
            proc.waitFor()
            out
        }.getOrDefault("")
    }

    private fun makeWorldReadableInAppDir(file: File) {
        runCatching { Os.chmod(file.absolutePath, 0b110_100_100) } // 0644
    }

    private fun readBootId(): String =
        runCatching { File("/proc/sys/kernel/random/boot_id").readText().trim() }.getOrDefault("")

    fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
