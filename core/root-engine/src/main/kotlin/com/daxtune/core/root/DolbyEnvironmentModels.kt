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
