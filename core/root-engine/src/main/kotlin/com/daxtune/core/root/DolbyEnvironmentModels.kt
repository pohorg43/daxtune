package com.daxtune.core.root

enum class ConfigSourceType {
    OEM_STOCK,
    BIND_MOUNT,
    OVERLAYFS,
    NOMOUNT_OR_HIDDEN,
    DAXTUNE_OVERLAY
}

enum class PersistenceStrategy {
    SYSTEMLESS_MODULE,
    DIRECT_SQLITE_SYNC
}

data class ExternalModInfo(
    val sourceType: ConfigSourceType,
    val moduleId: String,
    val sourcePath: String,
    val activeSha256: String,
    val oemStockSha256: String,
    val conflictWithDaxTune: Boolean,
    val lastCommittedSha256: String
) {
    val isExternalMod: Boolean
        get() = sourceType != ConfigSourceType.OEM_STOCK && sourceType != ConfigSourceType.DAXTUNE_OVERLAY
}

data class DolbyDeviceEnvironment(
    val rootUid: Int,
    val rootPid: Int,
    val selinuxContext: String,
    val daxVersion: String,
    val halInfo: String,
    val activeXmlPath: String,
    val spatializerXmlPath: String,
    val sqliteDbPath: String,
    val sqliteDbSizeKb: Long,
    val sqliteSignatureMd5: String,
    val activeProfileId: Int,
    val dapEnabled: Boolean,
    val externalMod: ExternalModInfo,
    val goldenBackupExists: Boolean,
    val daxTuneModuleInstalled: Boolean
)

data class LiveApplyResult(
    val success: Boolean,
    val statusCode: Int,
    val message: String
)

data class TeeVerificationResult(
    val success: Boolean,
    val lines: List<String>,
    val parsedParams: Map<String, String>,
    val error: String = ""
)

enum class PropVerificationStatus {
    /** Confirmed in ELF64 binary importing property_get* AND loaded by AArch64 ADRP+ADD / ADR instruction. */
    VERIFIED_CODE_REF,
    /** Present in ELF64 binary importing property_get* (indirect/table ref). */
    VERIFIED_BINARY_STR,
    /** Present only in getprop / build.prop / external module — NOT read by any Dolby binary on this device. */
    UNVERIFIED_PLACEBO
}

enum class PropSubsystem {
    AUDIO_DAP,
    VISION_CODEC,
    SYSTEM_ID,
    UNKNOWN
}

data class DolbySystemProperty(
    val name: String,
    val currentValue: String,
    val persistedValue: String,
    val status: PropVerificationStatus,
    val subsystem: PropSubsystem,
    val verifiedBinaries: List<String>,
    val isReadOnly: Boolean,
    val note: String = ""
)
