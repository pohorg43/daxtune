package com.daxtune.state

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.daxtune.BuildConfig
import com.daxtune.core.model.BassMbdrcBand
import com.daxtune.core.model.ComplexEqBaseMode
import com.daxtune.core.model.ComplexEqEngine
import com.daxtune.core.model.ComplexEqTuningState
import com.daxtune.core.model.DapEffectPacketEncoder
import com.daxtune.core.model.DaxDocument
import com.daxtune.core.model.EqBand
import com.daxtune.core.model.LosslessDax3XmlAdapter
import com.daxtune.core.model.ParameterRegistry
import com.daxtune.core.model.RawParamEntry
import com.daxtune.core.model.SafetyTier
import com.daxtune.core.model.SemanticPatch
import com.daxtune.core.root.DaxRootClient
import com.daxtune.core.root.DolbyDeviceEnvironment
import com.daxtune.core.root.DolbySystemProperty
import com.daxtune.core.root.TeeVerificationResult
import com.daxtune.ui.theme.ThemeMode
import java.io.File

enum class QuickToggleId {
    BASS,
    SURROUND,
    DIALOGUE,
    LEVELER,
    GEQ,
    PEQ,
    IEQ,
    OPTIMIZER,
    VIRTUAL_BASS,
    SURROUND_DECODER,
    BASS_MBDRC,
    VOLUME_MODELER;

    companion object {
        val DEFAULT_ORDER: List<QuickToggleId> = listOf(
            BASS,
            SURROUND,
            DIALOGUE,
            LEVELER
        )
    }
}

enum class PredictiveBackStyle {
    COLOR_OS,
    MATERIAL_3
}

class DaxTuneController(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("daxtune_prefs", Context.MODE_PRIVATE)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val rootClient = DaxRootClient(appContext)
    private val xmlAdapter = LosslessDax3XmlAdapter()
    private val presetsDir = File(appContext.filesDir, "presets").apply { mkdirs() }
    private val peqStoreFile = File(appContext.filesDir, "peq_profiles.dat")
    private val mainHandler = Handler(Looper.getMainLooper())
    private var autoPersistRunnable: Runnable? = null
    private var profileLiveSyncRunnable: Runnable? = null
    private var autoPersistInFlight = false
    private var autoPersistDirtyWhileInFlight = false
    private var autoApplyDeclinedForSession = false
    private var userManuallySelectedRoute = false

    var showFirstAutoApplyDialog by mutableStateOf(false)
        private set
    var isAutoSaving by mutableStateOf(false)
        private set

    var peqStates by mutableStateOf<Map<String, ComplexEqTuningState>>(loadPeqStore())
        private set

    var themeMode by mutableStateOf(
        runCatching { ThemeMode.valueOf(prefs.getString("theme_mode", ThemeMode.SYSTEM.name)!!) }
            .getOrDefault(ThemeMode.SYSTEM)
    )
        private set

    var useDynamicColor by mutableStateOf(prefs.getBoolean("dynamic_color", true))
        private set

    var showStockCurve by mutableStateOf(prefs.getBoolean("show_stock_curve", false))
        private set

    var autoFollowRoute by mutableStateOf(prefs.getBoolean("auto_follow_route", true))
        private set

    var hapticFeedbackEnabled by mutableStateOf(prefs.getBoolean("haptic_feedback", true))
        private set

    var showUnusedProfiles by mutableStateOf(prefs.getBoolean("show_unused_profiles", false))
        private set

    var syncSystemProfile by mutableStateOf(prefs.getBoolean("sync_system_profile", false))
        private set

    var predictiveBackStyle by mutableStateOf(
        runCatching { PredictiveBackStyle.valueOf(prefs.getString("predictive_back_style", PredictiveBackStyle.COLOR_OS.name)!!) }
            .getOrDefault(PredictiveBackStyle.COLOR_OS)
    )
        private set

    var predictiveBackScrim by mutableStateOf(prefs.getBoolean("predictive_back_scrim", true))
        private set

    var predictiveBackFullScreenSwipe by mutableStateOf(prefs.getBoolean("predictive_back_full_screen_swipe", true))
        private set

    var quickToggleIds by mutableStateOf(loadQuickToggleIds())
        private set

    var isLoading by mutableStateOf(true)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var statusBanner by mutableStateOf<String?>(null)
        private set

    var env by mutableStateOf<DolbyDeviceEnvironment?>(null)
        private set

    var activeXmlRaw by mutableStateOf<String?>(null)
        private set
    var oemStockXmlRaw by mutableStateOf<String?>(null)
        private set
    var liveMountedXmlRaw by mutableStateOf<String?>(null)
        private set
    var savedCommittedPatch by mutableStateOf<SemanticPatch?>(null)
        private set
    var isResolvingConflict by mutableStateOf(false)
        private set
    var useOemStockAsBase by mutableStateOf(false)
        private set

    var baseDocument by mutableStateOf<DaxDocument?>(null)
        private set
    var workingDocument by mutableStateOf<DaxDocument?>(null)
        private set

    var selectedProfileId by mutableStateOf(2)
    var selectedEndpoint by mutableStateOf("speaker")
    var selectedTuningName by mutableStateOf("")
    var detectedRouteLabel by mutableStateOf("Speaker")
        private set
    var detectedAudioPort by mutableStateOf("internal_speaker")
        private set
    var detectedAudioDeviceMask by mutableStateOf(DapEffectPacketEncoder.AUDIO_DEVICE_OUT_SPEAKER)
        private set
    var realActiveTuningsByPort by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    val realActiveTuningName: String
        get() {
            val doc = workingDocument
            val raw = realActiveTuningsByPort[detectedAudioPort]
            if (!raw.isNullOrBlank()) {
                if (doc != null) {
                    if (doc.tunings.any { it.name == raw }) return raw
                    doc.tunings.firstOrNull { t ->
                        t.deviceRefs.any {
                            it.endpointPort.equals(detectedAudioPort, ignoreCase = true) &&
                                it.deviceId.equals(raw, ignoreCase = true)
                        }
                    }?.let { return it.name }
                    doc.tunings.firstOrNull { t ->
                        t.deviceRefs.any { it.deviceId.equals(raw, ignoreCase = true) }
                    }?.let { return it.name }
                }
                return raw
            }
            if (doc != null) {
                val resolved = resolveTuningForPortAndProfile(doc, detectedAudioPort, selectedProfileId)
                if (resolved != null) return resolved
            }
            return selectedTuningName
        }

    var livePreviewEnabled by mutableStateOf(prefs.getBoolean("live_preview_default", true))
    var dolbyProcessingEnabled by mutableStateOf(true)
        private set
    var isTogglingDolby by mutableStateOf(false)
        private set
    var expertModeUnlocked by mutableStateOf(false)
    var lastLiveStatus by mutableStateOf<String?>(null)
        private set
    var teeResult by mutableStateOf<TeeVerificationResult?>(null)
        private set
    var isTeeRunning by mutableStateOf(false)
        private set

    var dolbyProps by mutableStateOf<List<DolbySystemProperty>>(emptyList())
        private set
    var isScanningProps by mutableStateOf(false)
        private set

    var savedPresets by mutableStateOf<List<SemanticPatch>>(emptyList())
        private set

    val currentDeviceLabel: String = listOf(Build.MANUFACTURER, Build.MODEL)
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .trim()

    val currentDiff: SemanticPatch
        get() {
            val base = baseDocument ?: return SemanticPatch("Diff", entries = emptyList())
            val work = workingDocument ?: return SemanticPatch("Diff", entries = emptyList())
            val baseSha = if (useOemStockAsBase) env?.externalMod?.oemStockSha256.orEmpty()
            else env?.externalMod?.activeSha256.orEmpty()
            return SemanticPatch.diff(base, work, name = "DaxTune Diff", baseSha256 = baseSha).copy(
                deviceModel = currentDeviceLabel,
                daxVersion = env?.daxVersion.orEmpty(),
                schemaVersion = SemanticPatch.CURRENT_SCHEMA_VERSION,
                appVersionCode = BuildConfig.VERSION_CODE
            )
        }

    fun updateThemeMode(mode: ThemeMode) {
        themeMode = mode
        prefs.edit().putString("theme_mode", mode.name).apply()
    }

    fun updateDynamicColor(enabled: Boolean) {
        useDynamicColor = enabled
        prefs.edit().putBoolean("dynamic_color", enabled).apply()
    }

    fun updateShowStockCurve(enabled: Boolean) {
        showStockCurve = enabled
        prefs.edit().putBoolean("show_stock_curve", enabled).apply()
    }

    fun updateAutoFollowRoute(enabled: Boolean) {
        autoFollowRoute = enabled
        prefs.edit().putBoolean("auto_follow_route", enabled).apply()
        if (enabled) {
            userManuallySelectedRoute = false
            detectActiveAudioRoute(autoSelect = true)
        }
    }

    fun updateLivePreviewDefault(enabled: Boolean) {
        livePreviewEnabled = enabled
        prefs.edit().putBoolean("live_preview_default", enabled).apply()
    }

    fun updateHapticFeedback(enabled: Boolean) {
        hapticFeedbackEnabled = enabled
        prefs.edit().putBoolean("haptic_feedback", enabled).apply()
    }

    fun updateShowUnusedProfiles(enabled: Boolean) {
        showUnusedProfiles = enabled
        prefs.edit().putBoolean("show_unused_profiles", enabled).apply()
    }

    fun updateSyncSystemProfile(enabled: Boolean) {
        syncSystemProfile = enabled
        prefs.edit().putBoolean("sync_system_profile", enabled).apply()
    }

    fun updatePredictiveBackStyle(style: PredictiveBackStyle) {
        predictiveBackStyle = style
        prefs.edit().putString("predictive_back_style", style.name).apply()
    }

    fun updatePredictiveBackScrim(enabled: Boolean) {
        predictiveBackScrim = enabled
        prefs.edit().putBoolean("predictive_back_scrim", enabled).apply()
    }

    fun updatePredictiveBackFullScreenSwipe(enabled: Boolean) {
        predictiveBackFullScreenSwipe = enabled
        prefs.edit().putBoolean("predictive_back_full_screen_swipe", enabled).apply()
    }

    private fun loadQuickToggleIds(): List<QuickToggleId> {
        val raw = prefs.getString("quick_toggle_ids", null) ?: return QuickToggleId.DEFAULT_ORDER
        if (raw.isEmpty()) return emptyList()
        return raw.split(",")
            .mapNotNull { name -> runCatching { QuickToggleId.valueOf(name) }.getOrNull() }
            .distinct()
    }

    private fun saveQuickToggleIds(list: List<QuickToggleId>) {
        quickToggleIds = list
        prefs.edit().putString("quick_toggle_ids", list.joinToString(",") { it.name }).apply()
    }

    fun addQuickToggle(id: QuickToggleId) {
        if (id in quickToggleIds) return
        saveQuickToggleIds(quickToggleIds + id)
    }

    fun removeQuickToggle(id: QuickToggleId) {
        saveQuickToggleIds(quickToggleIds.filterNot { it == id })
    }

    fun moveQuickToggle(id: QuickToggleId, delta: Int) {
        val current = quickToggleIds.toMutableList()
        val idx = current.indexOf(id)
        if (idx < 0) return
        val target = (idx + delta).coerceIn(0, current.lastIndex)
        if (target == idx) return
        current.removeAt(idx)
        current.add(target, id)
        saveQuickToggleIds(current)
    }

    fun resetQuickTogglesToDefault() {
        saveQuickToggleIds(QuickToggleId.DEFAULT_ORDER)
    }

    fun isQuickToggleChecked(id: QuickToggleId): Boolean {
        val doc = workingDocument ?: return false
        val profile = doc.profiles.firstOrNull { it.id == selectedProfileId } ?: return false
        val ep = profile.endpoints[selectedEndpoint] ?: profile.endpoints.values.firstOrNull()
        val tuning = doc.tunings.firstOrNull { it.name == selectedTuningName }
            ?: doc.tunings.firstOrNull { it.endpointType == selectedEndpoint }
        return when (id) {
            QuickToggleId.BASS -> ep?.getBool("bass-enhancer-enable") == true
            QuickToggleId.SURROUND -> ep?.getBool("virtualizer-enable") == true
            QuickToggleId.DIALOGUE -> ep?.getBool("dialog-enhancer-enable") == true
            QuickToggleId.LEVELER -> ep?.getBool("volume-leveler-enable") == true
            QuickToggleId.GEQ -> ep?.getBool("graphic-equalizer-enable") == true
            QuickToggleId.PEQ -> tuning?.getBool("complex-equalizer-enable") == true
            QuickToggleId.IEQ -> ep?.getBool("ieq-enable") == true
            QuickToggleId.OPTIMIZER -> tuning?.getBool("audio-optimizer-enable") == true
            QuickToggleId.VIRTUAL_BASS -> ep?.getBool("virtual-bass-process-enable") == true
            QuickToggleId.SURROUND_DECODER -> ep?.getBool("surround-decoder-enable") == true
            QuickToggleId.BASS_MBDRC -> tuning?.getBool("bass-mbdrc-enable") == true
            QuickToggleId.VOLUME_MODELER -> profile.getBool("volume-modeler-enable")
        }
    }

    fun setQuickToggleChecked(id: QuickToggleId, enabled: Boolean) {
        val doc = workingDocument ?: return
        val profile = doc.profiles.firstOrNull { it.id == selectedProfileId } ?: return
        val ep = profile.endpoints[selectedEndpoint] ?: profile.endpoints.values.firstOrNull()
        val tuning = doc.tunings.firstOrNull { it.name == selectedTuningName }
            ?: doc.tunings.firstOrNull { it.endpointType == selectedEndpoint }
        val v = enabled.toString()
        when (id) {
            QuickToggleId.BASS -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "bass-enhancer-enable", v)
            QuickToggleId.SURROUND -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "virtualizer-enable", v)
            QuickToggleId.DIALOGUE -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "dialog-enhancer-enable", v)
            QuickToggleId.LEVELER -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "volume-leveler-enable", v)
            QuickToggleId.GEQ -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "graphic-equalizer-enable", v)
            QuickToggleId.PEQ -> if (tuning != null) updateTuningParam(tuning.name, "complex-equalizer-enable", v)
            QuickToggleId.IEQ -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "ieq-enable", v)
            QuickToggleId.OPTIMIZER -> if (tuning != null) updateTuningParam(tuning.name, "audio-optimizer-enable", v)
            QuickToggleId.VIRTUAL_BASS -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "virtual-bass-process-enable", v)
            QuickToggleId.SURROUND_DECODER -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "surround-decoder-enable", v)
            QuickToggleId.BASS_MBDRC -> if (tuning != null) updateTuningParam(tuning.name, "bass-mbdrc-enable", v)
            QuickToggleId.VOLUME_MODELER -> updateProfileParam(profile.id, "volume-modeler-enable", v)
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            detectActiveAudioRoute(autoSelect = autoFollowRoute && !userManuallySelectedRoute)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            detectActiveAudioRoute(autoSelect = autoFollowRoute && !userManuallySelectedRoute)
        }
    }

    init {
        reloadSavedPresets()
        detectActiveAudioRoute(autoSelect = true)
        audioManager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
    }

    fun onAppResumed() {
        detectActiveAudioRoute(autoSelect = autoFollowRoute && !userManuallySelectedRoute)
    }

    fun detectActiveAudioRoute(autoSelect: Boolean) {
        val activeMediaOutputs: List<AudioDeviceInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                audioManager.getAudioDevicesForAttributes(attrs)
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val outputs = if (activeMediaOutputs.isNotEmpty()) {
            activeMediaOutputs
        } else {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        }
        var routeLabel = "Speaker"
        var endpoint = "speaker"
        var mask = DapEffectPacketEncoder.AUDIO_DEVICE_OUT_SPEAKER
        var preferredPort = "internal_speaker"

        val hasBle = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            outputs.any { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER }
        val hasBtA2dp = outputs.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        val hasUsb = outputs.any {
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }
        val hasWired = outputs.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
        }
        val hasHdmi = outputs.any {
            it.type == AudioDeviceInfo.TYPE_HDMI ||
                it.type == AudioDeviceInfo.TYPE_HDMI_ARC ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_HDMI_EARC)
        }

        when {
            hasBle -> {
                routeLabel = "Bluetooth LE Audio"
                endpoint = "headphone"
                mask = DapEffectPacketEncoder.AUDIO_DEVICE_OUT_BLE_HEADSET
                preferredPort = "bluetooth"
            }
            hasBtA2dp -> {
                routeLabel = "Bluetooth A2DP"
                endpoint = "headphone"
                mask = DapEffectPacketEncoder.AUDIO_DEVICE_OUT_BLUETOOTH_A2DP
                preferredPort = "bluetooth"
            }
            hasUsb -> {
                routeLabel = "USB Audio"
                endpoint = "headphone"
                mask = DapEffectPacketEncoder.AUDIO_DEVICE_OUT_USB_HEADSET
                preferredPort = "usb"
            }
            hasWired -> {
                routeLabel = "Wired Headphones"
                endpoint = "headphone"
                mask = DapEffectPacketEncoder.AUDIO_DEVICE_OUT_WIRED_HEADPHONE
                preferredPort = "headphone"
            }
            hasHdmi -> {
                routeLabel = "HDMI"
                endpoint = "speaker"
                mask = DapEffectPacketEncoder.AUDIO_DEVICE_OUT_SPEAKER
                preferredPort = "hdmi"
            }
        }

        detectedRouteLabel = routeLabel
        detectedAudioPort = preferredPort
        detectedAudioDeviceMask = mask
        if (autoSelect) {
            selectedEndpoint = endpoint
            val doc = workingDocument
            if (doc != null) {
                val match = resolveTuningForPortAndProfile(doc, preferredPort, selectedProfileId)
                if (match != null) {
                    selectedTuningName = match
                }
            }
        }
        if (env != null) {
            refreshLiveDolbyState(syncSelectedTuning = autoSelect)
        }
    }

    fun refreshLiveDolbyState(syncSelectedTuning: Boolean = false) {
        rootClient.readLiveDolbyState { res ->
            res.onSuccess { live ->
                if (live.activeTuningsByPort.isNotEmpty()) {
                    realActiveTuningsByPort = live.activeTuningsByPort
                }
                if (syncSelectedTuning) {
                    val doc = workingDocument
                    if (doc != null) {
                        val port = if (selectedEndpoint == "speaker") "internal_speaker" else {
                            if (detectedAudioPort != "internal_speaker") detectedAudioPort else "headphone"
                        }
                        val resolved = resolveTuningForPortAndProfile(doc, port, selectedProfileId)
                        if (resolved != null) {
                            selectedTuningName = resolved
                        }
                    }
                }
            }
        }
    }

    private fun resolveTuningForPortAndProfile(
        doc: DaxDocument,
        port: String,
        profileId: Int
    ): String? {
        // 1. Prefer real active tuning reported by dax_sqlite3.db for this port,
        //    unless speaker profile explicitly selects Game1/Game2 which maps to game1/game2 device_ids.
        val profile = doc.profiles.firstOrNull { it.id == profileId }
        val profKey = profile?.name.orEmpty().lowercase()

        if (port == "internal_speaker") {
            val gameTag = when {
                profKey.contains("game1") || profileId == 3 -> "game1"
                profKey.contains("game2") || profileId == 4 -> "game2"
                else -> null
            }
            if (gameTag != null) {
                val gameMatch = doc.tunings.firstOrNull { t ->
                    t.deviceRefs.any {
                        it.endpointPort.equals("internal_speaker", ignoreCase = true) &&
                            it.deviceId.lowercase().contains(gameTag)
                    }
                }
                if (gameMatch != null) return gameMatch.name
            }
        }

        val dbTuning = realActiveTuningsByPort[port]
        if (!dbTuning.isNullOrBlank()) {
            if (doc.tunings.any { it.name == dbTuning }) return dbTuning
            doc.tunings.firstOrNull { t ->
                t.deviceRefs.any {
                    it.endpointPort.equals(port, ignoreCase = true) &&
                        it.deviceId.equals(dbTuning, ignoreCase = true)
                }
            }?.let { return it.name }
        }

        // 2. Match canonical default_<port> device_id in XML (e.g. default_bluetooth -> headphone_default_bluetooth,
        //    default_headphone -> headphone_OPLUS_MH138, default_speaker_portrait -> speaker_music).
        val defaultDevId = when (port) {
            "internal_speaker" -> "default_speaker_portrait"
            "bluetooth" -> "default_bluetooth"
            "usb" -> "default_usb"
            else -> "default_headphone"
        }
        doc.tunings.firstOrNull { t ->
            t.deviceRefs.any {
                it.endpointPort.equals(port, ignoreCase = true) &&
                    it.deviceId.equals(defaultDevId, ignoreCase = true)
            }
        }?.let { return it.name }

        doc.tunings.firstOrNull { t ->
            t.deviceRefs.any { it.endpointPort.equals(port, ignoreCase = true) }
        }?.let { return it.name }

        val epType = if (port == "internal_speaker") "speaker" else "headphone"
        return doc.tunings.firstOrNull { it.endpointType == epType }?.name
    }

    fun refreshAll() {
        isLoading = true
        errorMessage = null
        rootClient.probeEnvironment { probeRes ->
            probeRes.onFailure { t ->
                isLoading = false
                errorMessage = t.message ?: t.javaClass.simpleName
            }.onSuccess { environment ->
                env = environment
                if (environment.activeTuningsByPort.isNotEmpty()) {
                    realActiveTuningsByPort = environment.activeTuningsByPort
                }
                if (environment.activeXmlPath.isBlank()) {
                    isLoading = false
                    errorMessage = "Active Dolby DAX XML not found on device"
                    return@onSuccess
                }
                rootClient.loadXmlLayers(environment.activeXmlPath) { xmlRes ->
                    isLoading = false
                    xmlRes.onFailure { t ->
                        errorMessage = t.message ?: "Failed to read Dolby XML"
                    }.onSuccess { layers ->
                        activeXmlRaw = layers.activeXml
                        oemStockXmlRaw = layers.oemStockXml
                        liveMountedXmlRaw = layers.liveMountedXml
                        savedCommittedPatch = layers.savedPatchJson
                            ?.takeIf { it.isNotBlank() }
                            ?.let { runCatching { SemanticPatch.fromJson(it) }.getOrNull() }
                            ?.takeIf { it.entries.isNotEmpty() }
                        applySelectedBase(preserveEdits = false)
                        if (environment.activeProfileId >= 0) {
                            selectedProfileId = environment.activeProfileId
                        }
                        detectActiveAudioRoute(autoSelect = !userManuallySelectedRoute)
                    }
                }
            }
        }
    }

    fun switchBaseLayer(useOemStock: Boolean) {
        if (useOemStock && oemStockXmlRaw.isNullOrBlank()) return
        val pendingPatch = currentDiff
        useOemStockAsBase = useOemStock
        applySelectedBase(preserveEdits = pendingPatch.entries.isNotEmpty(), patchToRebase = pendingPatch)
    }

    private fun applySelectedBase(preserveEdits: Boolean, patchToRebase: SemanticPatch? = null) {
        val raw = if (useOemStockAsBase && !oemStockXmlRaw.isNullOrBlank()) {
            oemStockXmlRaw!!
        } else {
            activeXmlRaw ?: return
        }
        val parsedBase = runCatching { xmlAdapter.parse(raw) }.getOrElse {
            errorMessage = "XML parse error: ${it.message}"
            return
        }
        baseDocument = parsedBase
        workingDocument = if (preserveEdits && patchToRebase != null && patchToRebase.entries.isNotEmpty()) {
            val rebasedXml = xmlAdapter.applyPatchLossless(raw, patchToRebase)
            runCatching { xmlAdapter.parse(rebasedXml) }.getOrDefault(parsedBase)
        } else {
            parsedBase
        }
        if (selectedTuningName.isBlank() || parsedBase.tunings.none { it.name == selectedTuningName }) {
            selectedTuningName = parsedBase.tunings.firstOrNull { it.endpointType == selectedEndpoint }?.name
                ?: parsedBase.tunings.firstOrNull()?.name.orEmpty()
        }
    }

    fun selectEndpointAndTuning(endpoint: String) {
        userManuallySelectedRoute = true
        selectedEndpoint = endpoint
        val doc = workingDocument ?: return
        val port = if (endpoint == "speaker") {
            "internal_speaker"
        } else {
            if (detectedAudioPort != "internal_speaker") detectedAudioPort else "headphone"
        }
        val match = resolveTuningForPortAndProfile(doc, port, selectedProfileId)
            ?: doc.tunings.firstOrNull { it.endpointType == endpoint }?.name
        if (match != null) {
            selectedTuningName = match
        }
    }

    fun selectProfileAndMatchTuning(
        profileId: Int,
        profileName: String,
        syncWithSystem: Boolean = syncSystemProfile
    ) {
        selectedProfileId = profileId
        val doc = workingDocument
        if (doc != null) {
            val port = if (selectedEndpoint == "speaker") {
                "internal_speaker"
            } else {
                if (detectedAudioPort != "internal_speaker") detectedAudioPort else "headphone"
            }
            val matched = resolveTuningForPortAndProfile(doc, port, profileId)
            if (matched != null) {
                selectedTuningName = matched
            }
        }
        if (syncWithSystem) {
            profileLiveSyncRunnable?.let { mainHandler.removeCallbacks(it) }
            // 1. Immediately push the selected profile's full live DSP parameters from workingDocument
            //    so audio responds instantaneously without waiting for any Quick Toggle interaction.
            if (livePreviewEnabled && doc != null) {
                pushFullDocumentLive(doc)
            }
            // 2. Switch system-wide Dolby profile via OplusDolbyService + IDms::setDapParam, then
            //    re-assert workingDocument's live parameters so custom pre-reboot edits are preserved
            //    and refresh the real active tuning from dax_sqlite3.db.
            rootClient.setSystemProfile(profileId, profileName) { res ->
                res.onFailure { t ->
                    statusBanner = t.message ?: "System profile switch failed"
                }
                val settle = Runnable {
                    val latest = workingDocument
                    if (livePreviewEnabled && latest != null && selectedProfileId == profileId) {
                        pushFullDocumentLive(latest)
                    }
                    refreshLiveDolbyState(syncSelectedTuning = false)
                    mainHandler.postDelayed({ refreshLiveDolbyState(syncSelectedTuning = false) }, 220L)
                }
                profileLiveSyncRunnable = settle
                mainHandler.postDelayed(settle, 70L)
            }
        }
    }

    fun toggleDolbyProcessing(enabled: Boolean) {
        if (isTogglingDolby) return
        isTogglingDolby = true
        dolbyProcessingEnabled = enabled
        rootClient.setDolbyBypass(bypass = !enabled) { res ->
            isTogglingDolby = false
            res.onSuccess { r ->
                if (!r.success) {
                    dolbyProcessingEnabled = !enabled
                    statusBanner = r.message
                }
            }.onFailure { t ->
                dolbyProcessingEnabled = !enabled
                statusBanner = "Bypass error: ${t.message}"
            }
        }
    }

    fun updateGeqBand(presetId: Int, bandIndex: Int, rawGain: Int) {
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag("graphic-equalizer-bands")
        val clamped = spec?.clampForTier(rawGain, expertModeUnlocked) ?: rawGain
        val updatedGeqs = doc.geqPresets.map { g ->
            if (g.id != presetId) g else g.copy(
                bands = g.bands.mapIndexed { i, b -> if (i == bandIndex) EqBand(b.frequencyHz, clamped) else b }
            )
        }
        workingDocument = doc.copy(geqPresets = updatedGeqs)
        scheduleAutoPersist()

        if (livePreviewEnabled) {
            val preset = updatedGeqs.firstOrNull { it.id == presetId } ?: return
            val geqEnabled = workingDocument?.profiles
                ?.firstOrNull { it.id == selectedProfileId }
                ?.endpoints?.get(selectedEndpoint)
                ?.getBool("graphic-equalizer-enable") ?: true
            val geonFourcc = ParameterRegistry.findByTag("graphic-equalizer-enable")?.fourcc ?: 0
            val cmds = buildList {
                DapEffectPacketEncoder.profileGlobalDevices().forEach { dev ->
                    add(DapEffectPacketEncoder.encodeGeqBands(dev, preset.bands))
                }
                if (geqEnabled && geonFourcc != 0) {
                    DapEffectPacketEncoder.endpointOnlyDevices(selectedEndpoint).forEach { dev ->
                        add(DapEffectPacketEncoder.encodeScalar(dev, geonFourcc, 1))
                    }
                }
            }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateOptimizerBand(tuningName: String, bandIndex: Int, leftRaw: Int, rightRaw: Int) {
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag("audio-optimizer-bands")
        val cl = spec?.clampForTier(leftRaw, expertModeUnlocked) ?: leftRaw
        val cr = spec?.clampForTier(rightRaw, expertModeUnlocked) ?: rightRaw
        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else t.copy(
                optimizerBands = t.optimizerBands.mapIndexed { i, b ->
                    if (i == bandIndex) b.copy(gainLeftRaw = cl, gainRightRaw = cr) else b
                }
            )
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()

        if (livePreviewEnabled) {
            val tuning = updatedTunings.firstOrNull { it.name == tuningName } ?: return
            val devices = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
            val cmds = devices.map { dev -> DapEffectPacketEncoder.encodeAudioOptimizerBands(dev, tuning.optimizerBands) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateRegulatorBand(
        tuningName: String,
        bandIndex: Int,
        thresholdLowRaw: Int,
        thresholdHighRaw: Int,
        isolated: Boolean
    ) {
        if (!expertModeUnlocked) return
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag("regulator-tuning")
        val cLow = spec?.clampForTier(thresholdLowRaw, true) ?: thresholdLowRaw
        val cHigh = (spec?.clampForTier(thresholdHighRaw, true) ?: thresholdHighRaw).coerceAtLeast(cLow)
        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else t.copy(
                regulatorBands = t.regulatorBands.mapIndexed { i, b ->
                    if (i == bandIndex) b.copy(thresholdLowRaw = cLow, thresholdHighRaw = cHigh, isolatedBand = isolated) else b
                }
            )
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()

        if (livePreviewEnabled) {
            val tuning = updatedTunings.firstOrNull { it.name == tuningName } ?: return
            val devices = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
            val cmds = devices.map { dev -> DapEffectPacketEncoder.encodeRegulatorBands(dev, tuning.regulatorBands) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateTuningParam(tuningName: String, xmlTag: String, rawValue: String) {
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag(xmlTag)
        if (spec?.safetyTier == SafetyTier.EXPERT_HARDWARE_RISK && !expertModeUnlocked) return

        val finalValue = rawValue.toIntOrNull()?.let { v ->
            spec?.clampForTier(v, expertModeUnlocked)?.toString() ?: rawValue
        } ?: rawValue

        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                val old = map[xmlTag]
                map[xmlTag] = RawParamEntry(xmlTag, finalValue, old?.attributes ?: mapOf("value" to finalValue))
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()

        if (livePreviewEnabled && spec != null && spec.fourcc != 0) {
            val intVal = when {
                finalValue.equals("true", true) -> 1
                finalValue.equals("false", true) -> 0
                else -> finalValue.toIntOrNull() ?: return
            }
            val tuning = updatedTunings.firstOrNull { it.name == tuningName } ?: return
            val devices = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
            val cmds = buildList {
                for (dev in devices) {
                    if (xmlTag == "virtual-bass-mode" && intVal > 0) {
                        add(DapEffectPacketEncoder.encodeScalar(dev, ParameterRegistry.FOURCC_VBON, 1))
                    }
                    if (xmlTag == "complex-equalizer-enable" && intVal == 1) {
                        val ceqL = tuning.getIntList("complex-equalizer-tuning-left")
                        val ceqR = tuning.getIntList("complex-equalizer-tuning-right")
                        if (ceqL.size == ComplexEqEngine.RAW_CHANNEL_LEN || ceqR.size == ComplexEqEngine.RAW_CHANNEL_LEN) {
                            add(DapEffectPacketEncoder.encodeComplexEqTuning(dev, ceqL, ceqR))
                        }
                    }
                    add(DapEffectPacketEncoder.encodeScalar(dev, spec.fourcc, intVal))
                }
            }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    private fun loadPeqStore(): Map<String, ComplexEqTuningState> {
        return runCatching {
            if (!peqStoreFile.exists()) emptyMap()
            else ComplexEqEngine.deserializeStore(peqStoreFile.readText())
        }.getOrDefault(emptyMap())
    }

    private fun savePeqStore(map: Map<String, ComplexEqTuningState>) {
        runCatching {
            peqStoreFile.writeText(ComplexEqEngine.serializeStore(map))
        }
    }

    fun getComplexEqState(tuningName: String): ComplexEqTuningState {
        peqStates[tuningName]?.let { return it }
        val baseTuning = baseDocument?.tunings?.firstOrNull { it.name == tuningName }
        val oemL = baseTuning?.getIntList("complex-equalizer-tuning-left").orEmpty()
        val oemR = baseTuning?.getIntList("complex-equalizer-tuning-right").orEmpty()
        val hasOem = ComplexEqEngine.hasNonFlatOemCurve(oemL, oemR)
        return ComplexEqTuningState(
            baseMode = if (hasOem) ComplexEqBaseMode.OVERLAY_OEM else ComplexEqBaseMode.FLAT
        )
    }

    fun updateComplexEqState(
        tuningName: String,
        newState: ComplexEqTuningState,
        persistStore: Boolean = true,
        sendLiveNow: Boolean = true,
        autoEnable: Boolean = false
    ) {
        val doc = workingDocument ?: return
        val baseTuning = baseDocument?.tunings?.firstOrNull { it.name == tuningName }
        val oemL = baseTuning?.getIntList("complex-equalizer-tuning-left")
        val oemR = baseTuning?.getIntList("complex-equalizer-tuning-right")

        val updatedMap = peqStates.toMutableMap().apply { put(tuningName, newState) }
        peqStates = updatedMap
        if (persistStore) {
            savePeqStore(updatedMap)
        }

        val compiled = ComplexEqEngine.compile(newState, oemL, oemR)
        val leftCsv = compiled.leftRaw.joinToString(",")
        val rightCsv = compiled.rightRaw.joinToString(",")

        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                map["complex-equalizer-tuning-left"] = RawParamEntry(
                    "complex-equalizer-tuning-left", leftCsv, mapOf("value" to leftCsv)
                )
                map["complex-equalizer-tuning-right"] = RawParamEntry(
                    "complex-equalizer-tuning-right", rightCsv, mapOf("value" to rightCsv)
                )
                if (autoEnable) {
                    map["complex-equalizer-enable"] = RawParamEntry(
                        "complex-equalizer-enable", "true", mapOf("value" to "true")
                    )
                }
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        if (persistStore) {
            scheduleAutoPersist()
        }

        if (livePreviewEnabled && sendLiveNow) {
            sendComplexEqLiveFast(tuningName, compiled.leftRaw, compiled.rightRaw, forceEnable = autoEnable)
        }
    }

    /**
     * Zero-overhead live DSP update during 120 Hz drag/draw gestures:
     * skips workingDocument cloning, CSV formatting, and disk I/O; only pushes `ceqt` (+ `ceon`) to AudioEffect.
     */
    fun sendComplexEqLiveFast(
        tuningName: String,
        leftRaw: List<Int>,
        rightRaw: List<Int>,
        forceEnable: Boolean = false
    ) {
        if (!livePreviewEnabled) return
        val tuning = workingDocument?.tunings?.firstOrNull { it.name == tuningName } ?: return
        val isEnabled = tuning.getBool("complex-equalizer-enable")
        val devices = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
        val cmds = buildList {
            for (dev in devices) {
                add(DapEffectPacketEncoder.encodeComplexEqTuning(dev, leftRaw, rightRaw))
                if (isEnabled || forceEnable) {
                    add(DapEffectPacketEncoder.encodeScalar(dev, ParameterRegistry.FOURCC_CEON, 1))
                }
            }
        }
        sendLive(DapEffectPacketEncoder.encodePacket(cmds))
    }

    fun resetComplexEqToFlat(tuningName: String) {
        val current = getComplexEqState(tuningName)
        val flatState = ComplexEqTuningState(
            mode = current.mode,
            phaseMode = current.phaseMode,
            baseMode = ComplexEqBaseMode.FLAT,
            preampDb = 0f,
            delayRightMs = 0f,
            filters = ComplexEqTuningState.defaultFilters(),
            drawLeftDb = List(ComplexEqEngine.BIN_COUNT) { 0f },
            drawRightDb = List(ComplexEqEngine.BIN_COUNT) { 0f },
            drawLinked = true
        )
        updateComplexEqState(tuningName, flatState, persistStore = true, sendLiveNow = true, autoEnable = false)
    }

    fun resetComplexEqToOem(tuningName: String) {
        val doc = workingDocument ?: return
        val baseTuning = baseDocument?.tunings?.firstOrNull { it.name == tuningName } ?: return
        val updatedMap = peqStates.toMutableMap().apply { remove(tuningName) }
        peqStates = updatedMap
        savePeqStore(updatedMap)

        val oemL = baseTuning.params["complex-equalizer-tuning-left"]
        val oemR = baseTuning.params["complex-equalizer-tuning-right"]
        val oemEn = baseTuning.params["complex-equalizer-enable"]

        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                if (oemL != null) map["complex-equalizer-tuning-left"] = oemL
                if (oemR != null) map["complex-equalizer-tuning-right"] = oemR
                if (oemEn != null) map["complex-equalizer-enable"] = oemEn
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist(promptIfNotInstalled = false)

        if (livePreviewEnabled) {
            val tuning = updatedTunings.firstOrNull { it.name == tuningName } ?: return
            val devices = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
            val ceqL = tuning.getIntList("complex-equalizer-tuning-left")
            val ceqR = tuning.getIntList("complex-equalizer-tuning-right")
            val ceqOn = if (tuning.getBool("complex-equalizer-enable")) 1 else 0
            val cmds = buildList {
                for (dev in devices) {
                    if (ceqL.size == ComplexEqEngine.RAW_CHANNEL_LEN || ceqR.size == ComplexEqEngine.RAW_CHANNEL_LEN) {
                        add(DapEffectPacketEncoder.encodeComplexEqTuning(dev, ceqL, ceqR))
                    }
                    add(DapEffectPacketEncoder.encodeScalar(dev, ParameterRegistry.FOURCC_CEON, ceqOn))
                }
            }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateTuningIntArrayParam(tuningName: String, xmlTag: String, values: List<Int>) {
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag(xmlTag)
        if (spec?.safetyTier == SafetyTier.EXPERT_HARDWARE_RISK && !expertModeUnlocked) return

        val clamped = values.map { v -> spec?.clampForTier(v, expertModeUnlocked) ?: v }
        val csv = clamped.joinToString(",")
        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                map[xmlTag] = RawParamEntry(xmlTag, csv, mapOf("value" to csv))
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()

        if (livePreviewEnabled && spec != null && spec.fourcc != 0) {
            val tuning = updatedTunings.firstOrNull { it.name == tuningName } ?: return
            val devices = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
            val cmds = devices.map { dev ->
                if (xmlTag == "regulator-stress-amount") {
                    DapEffectPacketEncoder.encodeRegulatorStressAmount(dev, clamped)
                } else {
                    DapEffectPacketEncoder.encodeIntArray(dev, spec.fourcc, clamped.toIntArray())
                }
            }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateTuningAttrParam(
        tuningName: String,
        xmlTag: String,
        attrs: Map<String, Int>,
        wireOrderedValues: IntArray
    ) {
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag(xmlTag)
        if (spec?.safetyTier == SafetyTier.EXPERT_HARDWARE_RISK && !expertModeUnlocked) return

        val strAttrs = attrs.mapValues { it.value.toString() }
        val encodedVal = strAttrs.entries.joinToString(",") { "${it.key}=${it.value}" }
        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                map[xmlTag] = RawParamEntry(xmlTag, encodedVal, strAttrs)
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()

        if (livePreviewEnabled && spec != null && spec.fourcc != 0) {
            val tuning = updatedTunings.firstOrNull { it.name == tuningName } ?: return
            val devices = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
            val cmds = devices.map { dev -> DapEffectPacketEncoder.encodeIntArray(dev, spec.fourcc, wireOrderedValues) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateBassMbdrcBand(tuningName: String, bandIndex: Int, updatedBand: BassMbdrcBand) {
        val doc = workingDocument ?: return
        val tuning = doc.tunings.firstOrNull { it.name == tuningName } ?: return
        val current = tuning.getBassMbdrcBands()
        if (bandIndex !in current.indices) return
        val newBands = current.mapIndexed { i, b -> if (i == bandIndex) updatedBand else b }
        val csv = BassMbdrcBand.serializeAll(newBands)
        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                map["bass-mbdrc-tuning"] = RawParamEntry("bass-mbdrc-tuning", csv, mapOf("value" to csv))
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()

        if (livePreviewEnabled) {
            val devices = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
            val cmds = devices.map { dev -> DapEffectPacketEncoder.encodeBassMbdrcTuning(dev, newBands) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateAllBassMbdrcBands(tuningName: String, bands: List<BassMbdrcBand>) {
        val doc = workingDocument ?: return
        val tuning = doc.tunings.firstOrNull { it.name == tuningName } ?: return
        val current = tuning.getBassMbdrcBands()
        val fallback = bands.lastOrNull() ?: current.lastOrNull() ?: return
        val normalized = List(BassMbdrcBand.BAND_COUNT) { i ->
            bands.getOrNull(i) ?: current.getOrNull(i) ?: fallback
        }
        val csv = BassMbdrcBand.serializeAll(normalized)
        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                map["bass-mbdrc-tuning"] = RawParamEntry("bass-mbdrc-tuning", csv, mapOf("value" to csv))
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()

        if (livePreviewEnabled) {
            val devices = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
            val cmds = devices.map { dev -> DapEffectPacketEncoder.encodeBassMbdrcTuning(dev, normalized) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun resetBassMbdrcBands(tuningName: String) {
        val baseTuning = baseDocument?.tunings?.firstOrNull { it.name == tuningName } ?: return
        val baseBands = baseTuning.getBassMbdrcBands()
        if (baseBands.isEmpty()) return
        updateAllBassMbdrcBands(tuningName, baseBands)
    }

    fun updateSibilanceAmounts(tuningName: String, left: List<Int>, right: List<Int>) {
        val doc = workingDocument ?: return
        val clampedL = left.map { it.coerceIn(-560, 0) }
        val clampedR = right.map { it.coerceIn(-560, 0) }
        val csvL = clampedL.joinToString(",")
        val csvR = clampedR.joinToString(",")
        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                map["regulator-sibilance-suppress-amounts-left"] =
                    RawParamEntry("regulator-sibilance-suppress-amounts-left", csvL, mapOf("value" to csvL))
                map["regulator-sibilance-suppress-amounts-right"] =
                    RawParamEntry("regulator-sibilance-suppress-amounts-right", csvR, mapOf("value" to csvR))
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()

        if (livePreviewEnabled) {
            val tuning = updatedTunings.firstOrNull { it.name == tuningName } ?: return
            val devices = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
            val cmds = devices.map { dev -> DapEffectPacketEncoder.encodeSibilanceAmounts(dev, clampedL, clampedR) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateProfileParam(profileId: Int, xmlTag: String, rawValue: String) {
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag(xmlTag)
        if (spec?.safetyTier == SafetyTier.EXPERT_HARDWARE_RISK && !expertModeUnlocked) return

        val finalValue = rawValue.toIntOrNull()?.let { v ->
            spec?.clampForTier(v, expertModeUnlocked)?.toString() ?: rawValue
        } ?: rawValue

        val updatedProfiles = doc.profiles.map { p ->
            if (p.id != profileId) p else {
                val params = p.params.toMutableMap()
                params[xmlTag] = RawParamEntry(xmlTag, finalValue, mapOf("value" to finalValue))
                p.copy(params = params)
            }
        }
        workingDocument = doc.copy(profiles = updatedProfiles)
        scheduleAutoPersist()

        if (livePreviewEnabled && spec != null && spec.fourcc != 0) {
            val intVal = when {
                finalValue.equals("true", true) -> 1
                finalValue.equals("false", true) -> 0
                else -> finalValue.toIntOrNull() ?: return
            }
            val devices = DapEffectPacketEncoder.profileGlobalDevices()
            val cmds = devices.map { dev -> DapEffectPacketEncoder.encodeScalar(dev, spec.fourcc, intVal) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateProfileEndpointIeqPreset(profileId: Int, endpointId: String, ieqPresetId: Int) {
        val doc = workingDocument ?: return
        val updatedProfiles = doc.profiles.map { p ->
            if (p.id != profileId) p else {
                val eps = p.endpoints.toMutableMap()
                val ep = eps[endpointId] ?: return@map p
                val params = ep.params.toMutableMap()
                // Selecting a preset explicitly enables IEQ if it was disabled in XML/state
                params["ieq-enable"] = RawParamEntry("ieq-enable", "true", mapOf("value" to "true"))
                eps[endpointId] = ep.copy(selectedIeqPresetId = ieqPresetId, params = params)
                p.copy(endpoints = eps)
            }
        }
        workingDocument = doc.copy(profiles = updatedProfiles)
        scheduleAutoPersist()
        if (livePreviewEnabled) {
            sendIeqFullSync(profileId, endpointId, explicitPresetId = ieqPresetId)
        }
    }

    fun updateIeqBand(presetId: Int, bandIndex: Int, rawGain: Int) {
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag("ieq-bands")
        val clamped = spec?.clampForTier(rawGain, expertModeUnlocked) ?: rawGain
        val updatedIeqs = doc.ieqPresets.map { g ->
            if (g.id != presetId) g else g.copy(
                bands = g.bands.mapIndexed { i, b -> if (i == bandIndex) EqBand(b.frequencyHz, clamped) else b }
            )
        }
        workingDocument = doc.copy(ieqPresets = updatedIeqs)
        scheduleAutoPersist()
        if (livePreviewEnabled) {
            sendIeqFullSync(selectedProfileId, selectedEndpoint, explicitPresetId = presetId)
        }
    }

    fun resetIeqPreset(presetId: Int) {
        val base = baseDocument ?: return
        val doc = workingDocument ?: return
        val basePreset = base.ieqPresets.firstOrNull { it.id == presetId } ?: return
        val updated = doc.ieqPresets.map { if (it.id == presetId) basePreset else it }
        workingDocument = doc.copy(ieqPresets = updated)
        scheduleAutoPersist(promptIfNotInstalled = false)
        if (livePreviewEnabled) {
            sendIeqFullSync(selectedProfileId, selectedEndpoint, explicitPresetId = presetId)
        }
    }

    /**
     * Atomically sends [iebs, iea, ieon] to DAP in a single packet.
     * Required because OEM SQLite custom rows may have ieq_enable=0 / preset=0 on speaker,
     * so pushing iebs or iea alone without ieon=1 produces zero audible change.
     */
    private fun sendIeqFullSync(
        profileId: Int,
        endpointId: String,
        explicitPresetId: Int? = null
    ) {
        val doc = workingDocument ?: return
        val ep = doc.profiles.firstOrNull { it.id == profileId }?.endpoints?.get(endpointId)
        val ieqEnabled = ep?.getBool("ieq-enable") ?: true
        val ieqAmount = (ep?.getInt("ieq-amount", 5) ?: 5).coerceIn(0, 16)
        val presetId = explicitPresetId ?: ep?.selectedIeqPresetId ?: doc.ieqPresets.firstOrNull()?.id
        val preset = doc.ieqPresets.firstOrNull { it.id == presetId } ?: doc.ieqPresets.firstOrNull()

        val ieonFourcc = ParameterRegistry.findByTag("ieq-enable")?.fourcc ?: 0
        val ieaFourcc = ParameterRegistry.findByTag("ieq-amount")?.fourcc ?: 0
        val devices = DapEffectPacketEncoder.endpointOnlyDevices(endpointId)
        val cmds = buildList {
            for (dev in devices) {
                if (preset != null && ieqEnabled) {
                    add(DapEffectPacketEncoder.encodeIeqBands(dev, preset.bands))
                }
                if (ieaFourcc != 0 && ieqEnabled) {
                    add(DapEffectPacketEncoder.encodeScalar(dev, ieaFourcc, ieqAmount))
                }
                if (ieonFourcc != 0) {
                    add(DapEffectPacketEncoder.encodeScalar(dev, ieonFourcc, if (ieqEnabled) 1 else 0))
                }
            }
        }
        if (cmds.isNotEmpty()) {
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateProfileEndpointParam(profileId: Int, endpointId: String, xmlTag: String, rawValue: String) {
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag(xmlTag)
        if (spec?.safetyTier == SafetyTier.EXPERT_HARDWARE_RISK && !expertModeUnlocked) return

        val finalValue = rawValue.toIntOrNull()?.let { v ->
            spec?.clampForTier(v, expertModeUnlocked)?.toString() ?: rawValue
        } ?: rawValue

        val updatedProfiles = doc.profiles.map { p ->
            if (p.id != profileId) p else {
                val eps = p.endpoints.toMutableMap()
                val ep = eps[endpointId] ?: return@map p
                val params = ep.params.toMutableMap()
                params[xmlTag] = RawParamEntry(xmlTag, finalValue, mapOf("value" to finalValue))
                eps[endpointId] = ep.copy(params = params)
                p.copy(endpoints = eps)
            }
        }
        workingDocument = doc.copy(profiles = updatedProfiles)
        scheduleAutoPersist()

        if (!livePreviewEnabled) return

        val devices = DapEffectPacketEncoder.endpointOnlyDevices(endpointId)
        val activeTuning = workingDocument?.tunings?.firstOrNull { it.name == selectedTuningName }
            ?: workingDocument?.tunings?.firstOrNull { it.endpointType == endpointId }

        when (xmlTag) {
            "ieq-enable", "ieq-amount" -> {
                sendIeqFullSync(profileId, endpointId)
                return
            }
            "virtual-bass-process-enable" -> {
                val enabled = finalValue.equals("true", true) || finalValue == "1"
                val vbMode = if (enabled) (activeTuning?.getInt("virtual-bass-mode", 3) ?: 3).coerceAtLeast(1) else 0
                val cmds = buildList {
                    for (dev in devices) {
                        add(DapEffectPacketEncoder.encodeScalar(dev, ParameterRegistry.FOURCC_VBON, if (enabled) 1 else 0))
                        add(DapEffectPacketEncoder.encodeScalar(dev, ParameterRegistry.FOURCC_VBM, vbMode))
                    }
                }
                sendLive(DapEffectPacketEncoder.encodePacket(cmds))
                return
            }
            "virtualizer-enable" -> {
                val enabled = finalValue.equals("true", true) || finalValue == "1"
                val mono = activeTuning?.monoDevice ?: false
                val mix = activeTuning?.outputMixMatrix.orEmpty()
                val cmds = devices.map { dev ->
                    DapEffectPacketEncoder.encodeOutputMode(dev, enabled, endpointId, mono, mix)
                }
                sendLive(DapEffectPacketEncoder.encodePacket(cmds))
                return
            }
            "bass-enhancer-enable" -> {
                val enabled = finalValue.equals("true", true) || finalValue == "1"
                val beonFc = ParameterRegistry.findByTag("bass-enhancer-enable")?.fourcc ?: 0
                val bebFc = ParameterRegistry.findByTag("bass-enhancer-boost")?.fourcc ?: 0
                val becfFc = ParameterRegistry.findByTag("bass-enhancer-cutoff-frequency")?.fourcc ?: 0
                val bewFc = ParameterRegistry.findByTag("bass-enhancer-width")?.fourcc ?: 0
                val cmds = buildList {
                    for (dev in devices) {
                        if (enabled && activeTuning != null) {
                            if (bebFc != 0) add(DapEffectPacketEncoder.encodeScalar(dev, bebFc, activeTuning.getInt("bass-enhancer-boost", 112)))
                            if (becfFc != 0) add(DapEffectPacketEncoder.encodeScalar(dev, becfFc, activeTuning.getInt("bass-enhancer-cutoff-frequency", 105)))
                            if (bewFc != 0) add(DapEffectPacketEncoder.encodeScalar(dev, bewFc, activeTuning.getInt("bass-enhancer-width", 2)))
                        }
                        if (beonFc != 0) add(DapEffectPacketEncoder.encodeScalar(dev, beonFc, if (enabled) 1 else 0))
                    }
                }
                if (cmds.isNotEmpty()) sendLive(DapEffectPacketEncoder.encodePacket(cmds))
                return
            }
        }

        if (spec != null && spec.fourcc != 0) {
            val intVal = when {
                finalValue.equals("true", true) -> 1
                finalValue.equals("false", true) -> 0
                else -> finalValue.toIntOrNull() ?: return
            }
            val cmds = devices.map { dev -> DapEffectPacketEncoder.encodeScalar(dev, spec.fourcc, intVal) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun resetGeqPreset(presetId: Int) {
        val base = baseDocument ?: return
        val doc = workingDocument ?: return
        val basePreset = base.geqPresets.firstOrNull { it.id == presetId } ?: return
        val updated = doc.geqPresets.map { if (it.id == presetId) basePreset else it }
        workingDocument = doc.copy(geqPresets = updated)
        scheduleAutoPersist(promptIfNotInstalled = false)
        if (livePreviewEnabled) {
            val cmds = DapEffectPacketEncoder.profileGlobalDevices().map { dev ->
                DapEffectPacketEncoder.encodeGeqBands(dev, basePreset.bands)
            }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun resetOptimizerBands(tuningName: String) {
        val base = baseDocument ?: return
        val doc = workingDocument ?: return
        val baseTuning = base.tunings.firstOrNull { it.name == tuningName } ?: return
        val updated = doc.tunings.map {
            if (it.name == tuningName) it.copy(optimizerBands = baseTuning.optimizerBands) else it
        }
        workingDocument = doc.copy(tunings = updated)
        scheduleAutoPersist(promptIfNotInstalled = false)
        if (livePreviewEnabled) {
            val devices = DapEffectPacketEncoder.endpointOnlyDevices(baseTuning.endpointType)
            val cmds = devices.map { dev -> DapEffectPacketEncoder.encodeAudioOptimizerBands(dev, baseTuning.optimizerBands) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun resetRegulatorBands(tuningName: String) {
        if (!expertModeUnlocked) return
        val base = baseDocument ?: return
        val doc = workingDocument ?: return
        val baseTuning = base.tunings.firstOrNull { it.name == tuningName } ?: return
        val updated = doc.tunings.map {
            if (it.name == tuningName) it.copy(regulatorBands = baseTuning.regulatorBands) else it
        }
        workingDocument = doc.copy(tunings = updated)
        scheduleAutoPersist(promptIfNotInstalled = false)
        if (livePreviewEnabled) {
            val devices = DapEffectPacketEncoder.endpointOnlyDevices(baseTuning.endpointType)
            val cmds = devices.map { dev -> DapEffectPacketEncoder.encodeRegulatorBands(dev, baseTuning.regulatorBands) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    /**
     * Full Live DSP Sync: pushes EVERY active profile, endpoint, GEQ, IEQ, virtualizer (`dom`),
     * virtual bass (`vbon`/`vbm`), bass MBDRC, sibilance, optimizer, and tuning parameter from [doc]
     * to `libswdap_sp.so` in one atomic transaction (mirrors `DapController::onSelectedProfileChanged`).
     */
    private fun pushFullDocumentLive(doc: DaxDocument) {
        val cmds = mutableListOf<DapEffectPacketEncoder.ParamCommand>()
        val globalDevs = DapEffectPacketEncoder.profileGlobalDevices()
        val epDevs = DapEffectPacketEncoder.endpointOnlyDevices(selectedEndpoint)
        val profile = doc.profiles.firstOrNull { it.id == selectedProfileId }
        val ep = profile?.endpoints?.get(selectedEndpoint)
        val tuning = doc.tunings.firstOrNull { it.name == selectedTuningName }
            ?: doc.tunings.firstOrNull { it.endpointType == selectedEndpoint }

        // 1. Virtual Bass process enable FIRST (changing vbon resets DAP engine & replays cache)
        if (ep != null) {
            val vbEn = ep.getBool("virtual-bass-process-enable")
            epDevs.forEach { dev ->
                cmds += DapEffectPacketEncoder.encodeScalar(dev, ParameterRegistry.FOURCC_VBON, if (vbEn) 1 else 0)
            }
        }

        // 2. Profile-global params & GEQ -> AUDIO_DEVICE_OUT_DEFAULT (0x40000000)
        if (profile != null) {
            for ((tag, entry) in profile.params) {
                val spec = ParameterRegistry.findByTag(tag) ?: continue
                if (spec.fourcc == 0) continue
                val intVal = when {
                    entry.value.equals("true", true) -> 1
                    entry.value.equals("false", true) -> 0
                    else -> entry.value.toIntOrNull() ?: continue
                }
                globalDevs.forEach { dev -> cmds += DapEffectPacketEncoder.encodeScalar(dev, spec.fourcc, intVal) }
            }
        }
        doc.geqPresets.firstOrNull { it.id == selectedProfileId }?.let { geq ->
            globalDevs.forEach { dev -> cmds += DapEffectPacketEncoder.encodeGeqBands(dev, geq.bands) }
        }

        // 3. Profile-endpoint params + IEQ + Output Mode (virtualizer `dom`) -> concrete endpoint devices
        if (ep != null) {
            val vbEn = ep.getBool("virtual-bass-process-enable")
            val virtEn = ep.getBool("virtualizer-enable")
            val ieqEn = ep.getBool("ieq-enable")
            val ieqPreset = doc.ieqPresets.firstOrNull { it.id == ep.selectedIeqPresetId }
                ?: doc.ieqPresets.firstOrNull()

            for ((tag, entry) in ep.params) {
                if (tag == "virtual-bass-process-enable" || tag == "virtualizer-enable") continue
                val spec = ParameterRegistry.findByTag(tag) ?: continue
                if (spec.fourcc == 0) continue
                val intVal = when {
                    entry.value.equals("true", true) -> 1
                    entry.value.equals("false", true) -> 0
                    else -> entry.value.toIntOrNull() ?: continue
                }
                epDevs.forEach { dev -> cmds += DapEffectPacketEncoder.encodeScalar(dev, spec.fourcc, intVal) }
            }
            if (ieqPreset != null) {
                epDevs.forEach { dev -> cmds += DapEffectPacketEncoder.encodeIeqBands(dev, ieqPreset.bands) }
            }
            epDevs.forEach { dev ->
                cmds += DapEffectPacketEncoder.encodeOutputMode(
                    audioDevice = dev,
                    virtualizerEnabled = virtEn,
                    endpointType = selectedEndpoint,
                    monoDevice = tuning?.monoDevice ?: false,
                    mixMatrix = tuning?.outputMixMatrix.orEmpty()
                )
                val vbMode = if (vbEn) (tuning?.getInt("virtual-bass-mode", 3) ?: 3) else 0
                cmds += DapEffectPacketEncoder.encodeScalar(dev, ParameterRegistry.FOURCC_VBM, vbMode)
                if (!ieqEn) {
                    val ieonFc = ParameterRegistry.findByTag("ieq-enable")?.fourcc ?: 0
                    if (ieonFc != 0) cmds += DapEffectPacketEncoder.encodeScalar(dev, ieonFc, 0)
                }
            }
        }

        // 4. All active tuning params (curves, MBDRC, sibilance, virtual bass, virtualizer angles, regulator)
        if (tuning != null) {
            val tDevs = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
            tDevs.forEach { dev ->
                if (tuning.optimizerBands.isNotEmpty()) {
                    cmds += DapEffectPacketEncoder.encodeAudioOptimizerBands(dev, tuning.optimizerBands)
                }
                if (tuning.regulatorBands.isNotEmpty()) {
                    cmds += DapEffectPacketEncoder.encodeRegulatorBands(dev, tuning.regulatorBands)
                }
                val mbdrc = tuning.getBassMbdrcBands()
                if (mbdrc.isNotEmpty()) {
                    cmds += DapEffectPacketEncoder.encodeBassMbdrcTuning(dev, mbdrc)
                }
                val sibL = tuning.getIntList("regulator-sibilance-suppress-amounts-left")
                val sibR = tuning.getIntList("regulator-sibilance-suppress-amounts-right")
                if (sibL.size == 6 && sibR.size == 6) {
                    cmds += DapEffectPacketEncoder.encodeSibilanceAmounts(dev, sibL, sibR)
                }
                val stress = tuning.getIntList("regulator-stress-amount")
                if (stress.isNotEmpty()) {
                    cmds += DapEffectPacketEncoder.encodeRegulatorStressAmount(dev, stress)
                }
                val srcLow = tuning.getAttrInt("virtual-bass-src-freqs", "frequency_low", -1)
                val srcHigh = tuning.getAttrInt("virtual-bass-src-freqs", "frequency_high", -1)
                if (srcLow >= 0 && srcHigh >= 0) {
                    cmds += DapEffectPacketEncoder.encodeIntArray(dev, ParameterRegistry.FOURCC_VBSF, intArrayOf(srcLow, srcHigh))
                }
                val mixLow = tuning.getAttrInt("virtual-bass-mix-freqs", "frequency_low", -1)
                val mixHigh = tuning.getAttrInt("virtual-bass-mix-freqs", "frequency_high", -1)
                if (mixLow >= 0 && mixHigh >= 0) {
                    cmds += DapEffectPacketEncoder.encodeIntArray(dev, ParameterRegistry.FOURCC_VBMF, intArrayOf(mixLow, mixHigh))
                }
                if (tuning.params.containsKey("virtual-bass-subgains")) {
                    val h2 = tuning.getAttrInt("virtual-bass-subgains", "harmonic_2", -6)
                    val h3 = tuning.getAttrInt("virtual-bass-subgains", "harmonic_3", -30)
                    val h4 = tuning.getAttrInt("virtual-bass-subgains", "harmonic_4", -192)
                    cmds += DapEffectPacketEncoder.encodeIntArray(dev, ParameterRegistry.FOURCC_VBHG, intArrayOf(h2, h3, h4))
                }
                val ceqL = tuning.getIntList("complex-equalizer-tuning-left")
                val ceqR = tuning.getIntList("complex-equalizer-tuning-right")
                if (ceqL.size == ComplexEqEngine.RAW_CHANNEL_LEN || ceqR.size == ComplexEqEngine.RAW_CHANNEL_LEN) {
                    cmds += DapEffectPacketEncoder.encodeComplexEqTuning(dev, ceqL, ceqR)
                }
                for ((tag, entry) in tuning.params) {
                    if (tag in setOf(
                            "virtual-bass-mode", "bass-mbdrc-tuning", "regulator-stress-amount",
                            "regulator-sibilance-suppress-amounts-left", "regulator-sibilance-suppress-amounts-right",
                            "virtual-bass-src-freqs", "virtual-bass-mix-freqs", "virtual-bass-subgains"
                        )
                    ) continue
                    val spec = ParameterRegistry.findByTag(tag) ?: continue
                    if (spec.fourcc == 0) continue
                    if (spec.unit == com.daxtune.core.model.ParamUnit.INT_ARRAY) {
                        val arr = tuning.getIntList(tag)
                        if (arr.isNotEmpty()) cmds += DapEffectPacketEncoder.encodeIntArray(dev, spec.fourcc, arr.toIntArray())
                    } else {
                        val intVal = when {
                            entry.value.equals("true", true) -> 1
                            entry.value.equals("false", true) -> 0
                            else -> entry.value.toIntOrNull() ?: continue
                        }
                        cmds += DapEffectPacketEncoder.encodeScalar(dev, spec.fourcc, intVal)
                    }
                }
            }
        }

        if (cmds.isNotEmpty()) {
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    /**
     * Instant Panic Restore: reverts working state to base and pushes ALL base DSP params live.
     */
    fun panicRestoreLive() {
        val base = baseDocument ?: return
        workingDocument = base
        pushFullDocumentLive(base)
        scheduleAutoPersist(promptIfNotInstalled = false)
        statusBanner = "Restored working DSP parameters to base"
    }

    /**
     * Seamless debounced background persistence:
     * - If zz_daxtune_overlay is not yet installed, shows the one-time warning dialog on the first edit.
     * - Once installed, batches rapid edits (650 ms debounce) and writes silently to the systemless overlay
     *   without interrupting audio or resetting workingDocument.
     */
    private fun scheduleAutoPersist(promptIfNotInstalled: Boolean = true) {
        val environment = env ?: return
        if (!environment.daxTuneModuleInstalled) {
            if (promptIfNotInstalled && !autoApplyDeclinedForSession && !showFirstAutoApplyDialog && currentDiff.entries.isNotEmpty()) {
                showFirstAutoApplyDialog = true
            }
            return
        }
        autoPersistRunnable?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            autoPersistRunnable = null
            runAutoPersistNow(firstInstallBanner = null)
        }
        autoPersistRunnable = task
        mainHandler.postDelayed(task, 650L)
    }

    fun confirmFirstAutoApply(firstInstallBanner: String) {
        showFirstAutoApplyDialog = false
        autoApplyDeclinedForSession = false
        runAutoPersistNow(firstInstallBanner = firstInstallBanner)
    }

    fun dismissFirstAutoApply() {
        showFirstAutoApplyDialog = false
        autoApplyDeclinedForSession = true
    }

    fun flushPendingAutoPersist() {
        val pending = autoPersistRunnable ?: return
        mainHandler.removeCallbacks(pending)
        autoPersistRunnable = null
        if (env?.daxTuneModuleInstalled == true) {
            runAutoPersistNow(firstInstallBanner = null)
        }
    }

    private fun runAutoPersistNow(firstInstallBanner: String?) {
        val environment = env ?: return
        val baseRaw = if (useOemStockAsBase && !oemStockXmlRaw.isNullOrBlank()) oemStockXmlRaw!! else activeXmlRaw ?: return
        if (autoPersistInFlight) {
            autoPersistDirtyWhileInFlight = true
            return
        }
        val patch = currentDiff
        val patchJson = if (patch.entries.isNotEmpty()) patch.toJson() else ""
        val patchedXml = xmlAdapter.applyPatchLossless(baseRaw, patch)
        autoPersistInFlight = true
        isAutoSaving = true
        rootClient.commitSystemless(environment.activeXmlPath, patchedXml, patchJson) { res ->
            autoPersistInFlight = false
            isAutoSaving = false
            res.onSuccess {
                if (patch.entries.isNotEmpty()) {
                    savedCommittedPatch = patch
                }
                if (env?.daxTuneModuleInstalled != true) {
                    env = env?.copy(daxTuneModuleInstalled = true)
                }
                if (firstInstallBanner != null) {
                    statusBanner = firstInstallBanner
                }
            }.onFailure { err ->
                statusBanner = "Auto-save error: ${err.message}"
            }
            if (autoPersistDirtyWhileInFlight) {
                autoPersistDirtyWhileInFlight = false
                runAutoPersistNow(firstInstallBanner = null)
            }
        }
    }

    fun rebaseSavedPatchOntoExternalMod(successMessage: String) {
        val environment = env ?: return
        val freshModXml = liveMountedXmlRaw ?: activeXmlRaw ?: return
        val patch = savedCommittedPatch?.takeIf { it.entries.isNotEmpty() }
            ?: currentDiff.takeIf { it.entries.isNotEmpty() }
            ?: return
        if (isResolvingConflict) return

        val rebasedXml = xmlAdapter.applyPatchLossless(freshModXml, patch)
        val parsedBase = runCatching { xmlAdapter.parse(freshModXml) }.getOrElse {
            statusBanner = "XML parse error: ${it.message}"
            return
        }
        val parsedRebased = runCatching { xmlAdapter.parse(rebasedXml) }.getOrElse {
            statusBanner = "Rebase parse error: ${it.message}"
            return
        }

        isResolvingConflict = true
        useOemStockAsBase = false
        activeXmlRaw = freshModXml
        baseDocument = parsedBase
        workingDocument = parsedRebased
        if (livePreviewEnabled) {
            pushFullDocumentLive(parsedRebased)
        }
        rootClient.commitSystemless(environment.activeXmlPath, rebasedXml, patch.toJson()) { res ->
            isResolvingConflict = false
            res.onSuccess {
                savedCommittedPatch = patch
                statusBanner = successMessage
                refreshAll()
            }.onFailure { err ->
                statusBanner = "Rebase error: ${err.message}"
            }
        }
    }

    fun quarantineConflictingModXml(successMessage: String) {
        val environment = env ?: return
        val mod = environment.externalMod
        if (isResolvingConflict || mod.sourcePath.isBlank()) return
        isResolvingConflict = true
        rootClient.quarantineConflictingXml(mod.moduleId, mod.sourcePath, environment.activeXmlPath) { res ->
            isResolvingConflict = false
            res.onSuccess {
                statusBanner = successMessage
                refreshAll()
            }.onFailure { err ->
                statusBanner = "Error: ${err.message}"
            }
        }
    }

    fun restoreQuarantinedModXml(successMessage: String) {
        if (isResolvingConflict) return
        isResolvingConflict = true
        rootClient.restoreQuarantinedXml { res ->
            isResolvingConflict = false
            res.onSuccess {
                statusBanner = successMessage
                refreshAll()
            }.onFailure { err ->
                statusBanner = "Error: ${err.message}"
            }
        }
    }

    fun removeSystemlessOverlay() {
        autoPersistRunnable?.let { mainHandler.removeCallbacks(it) }
        autoPersistRunnable = null
        autoApplyDeclinedForSession = false
        rootClient.removeSystemlessOverlay { res ->
            res.onSuccess { msg ->
                statusBanner = msg
                refreshAll()
            }.onFailure { err ->
                statusBanner = "Error: ${err.message}"
            }
        }
    }

    fun runTeeVerification() {
        isTeeRunning = true
        rootClient.captureTeeVerification { res ->
            isTeeRunning = false
            res.onSuccess { teeResult = it }
                .onFailure { teeResult = TeeVerificationResult(false, emptyList(), emptyMap(), it.message ?: "error") }
        }
    }

    fun scanDolbyProperties() {
        if (isScanningProps) return
        isScanningProps = true
        rootClient.scanDolbyProperties { res ->
            isScanningProps = false
            res.onSuccess { dolbyProps = it }
                .onFailure { statusBanner = "Prop scan error: ${it.message}" }
        }
    }

    fun setDolbyProperty(key: String, value: String, persistToModule: Boolean) {
        rootClient.setDolbyProperty(key, value, persistToModule) { res ->
            res.onSuccess { msg ->
                statusBanner = msg
                scanDolbyProperties()
                if (persistToModule) refreshAll()
            }.onFailure { err ->
                statusBanner = "Prop error: ${err.message}"
            }
        }
    }

    fun saveCurrentAsPreset(name: String) {
        val cleanName = name.trim().ifBlank { "Preset_${System.currentTimeMillis() / 1000}" }
        val patch = currentDiff.copy(name = cleanName)
        val fileName = cleanName.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".json"
        File(presetsDir, fileName).writeText(patch.toJson())
        reloadSavedPresets()
        statusBanner = "Saved preset '$cleanName' (${patch.entries.size} changes)"
    }

    fun applyPreset(patch: SemanticPatch) {
        val baseRaw = if (useOemStockAsBase && !oemStockXmlRaw.isNullOrBlank()) oemStockXmlRaw!! else activeXmlRaw ?: return
        val patchedXml = xmlAdapter.applyPatchLossless(baseRaw, patch)
        val parsed = runCatching { xmlAdapter.parse(patchedXml) }.getOrElse {
            statusBanner = "Preset apply failed: ${it.message}"
            return
        }
        workingDocument = parsed
        scheduleAutoPersist()
        if (livePreviewEnabled) {
            pushFullDocumentLive(parsed)
        }
        statusBanner = "Applied preset '${patch.name}' (${patch.entries.size} params)"
    }

    fun parsePresetJson(json: String): SemanticPatch? =
        runCatching { SemanticPatch.fromJson(json) }.getOrNull()?.takeIf { it.entries.isNotEmpty() }

    fun saveAndApplyImportedPreset(patch: SemanticPatch) {
        if (!patch.isSchemaCompatible()) {
            statusBanner = "Incompatible preset format (schema v${patch.schemaVersion})"
            return
        }
        val fileName = patch.name.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".json"
        File(presetsDir, fileName).writeText(patch.toJson())
        reloadSavedPresets()
        applyPreset(patch)
    }

    fun showStatus(message: String) {
        statusBanner = message
    }

    fun importPresetJson(json: String) {
        val patch = parsePresetJson(json)
        if (patch == null) {
            statusBanner = "Invalid preset JSON"
            return
        }
        saveAndApplyImportedPreset(patch)
    }

    fun deletePreset(patch: SemanticPatch) {
        val fileName = patch.name.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".json"
        File(presetsDir, fileName).delete()
        reloadSavedPresets()
    }

    fun clearBanner() {
        statusBanner = null
    }

    private fun reloadSavedPresets() {
        savedPresets = presetsDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?.mapNotNull { runCatching { SemanticPatch.fromJson(it.readText()) }.getOrNull() }
            .orEmpty()
    }

    private fun sendLive(packet: ByteArray) {
        rootClient.applyLivePacket(packet) { res ->
            res.onSuccess { r ->
                lastLiveStatus = if (r.success) "Live OK" else r.message
            }.onFailure { t ->
                lastLiveStatus = "Live err: ${t.message}"
            }
        }
    }

    fun release() {
        flushPendingAutoPersist()
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
        rootClient.release()
    }
}
