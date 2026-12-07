package com.daxtune.core.model

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class Dax3XmlAdapterTest {

    private val adapter = LosslessDax3XmlAdapter()

    private val sampleXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <device_data>
          <!-- OEM custom header comment -->
          <format_version major="3" minor="5" maintenance="1"/>
          <tool_version major="3" minor="10" maintenance="2"/>
          <preset id="1" name="detailed" type="ieq">
            <data>
              <ieq-bands>
                <band_ieq frequency="47" target="150"/>
                <band_ieq frequency="141" target="142"/>
              </ieq-bands>
            </data>
          </preset>
          <preset id="2" type="geq">
            <data>
              <graphic-equalizer-bands>
                <band_geq frequency="47" gain="80"/>
                <band_geq frequency="141" gain="16"/>
              </graphic-equalizer-bands>
            </data>
          </preset>
          <profile id="2" name="Music" group="default">
            <data>
              <volume-modeler-enable value="false"/>
              <custom-oem-flag value="42" vendor_attr="keepme"/>
              <endpoint_type id="speaker">
                <include ieq_preset="1"/>
                <volume-leveler-amount value="0"/>
                <graphic-equalizer-enable value="true"/>
              </endpoint_type>
            </data>
          </profile>
          <tuning name="speaker_music" endpoint_type="speaker" mono_device="false" tuned_rate="48000" orientation="1" output_channels="2">
            <device_id id="default_internal_speaker" endpoint_port="internal_speaker"/>
            <data>
              <audio-optimizer-bands>
                <band_optimizer frequency="47" gain_left="-112" gain_right="-64"/>
                <band_optimizer frequency="141" gain_left="0" gain_right="28"/>
              </audio-optimizer-bands>
              <regulator-tuning>
                <band_regulator frequency="47" threshold_low="-525" threshold_high="-333" isolated_band="true"/>
              </regulator-tuning>
              <bass-enhancer-boost value="112"/>
              <audio-optimizer-enable value="true"/>
              <unknown-oem-matrix mode="stereo" coeff="1,2,3"/>
            </data>
          </tuning>
        </device_data>
    """.trimIndent()

    @Test
    fun `lossless parse and patch preserves unknown OEM tags and comments`() {
        assertTrue(adapter.canParse(sampleXml))
        val doc = adapter.parse(sampleXml)
        assertEquals(DaxGeneration.DAX3, doc.generation)
        assertEquals("3.5.1", doc.formatVersion.toString())
        assertEquals(1, doc.ieqPresets.size)
        assertEquals(1, doc.geqPresets.size)
        assertEquals(1, doc.profiles.size)
        assertEquals(1, doc.tunings.size)
        assertEquals(112, doc.tunings.first().getInt("bass-enhancer-boost"))

        val patch = SemanticPatch(
            name = "Test Patch",
            baseSha256 = "abc123",
            deviceModel = "OPLUS PAFM00",
            daxVersion = "DAX3_3.8.5.20_r1",
            appVersionCode = 1,
            entries = listOf(
                PatchEntry(PatchTargetType.GEQ_BAND, "2", "0", "gain", "96", "80"),
                PatchEntry(PatchTargetType.TUNING_PARAM, "speaker_music", "", "bass-enhancer-boost", "160", "112"),
                PatchEntry(PatchTargetType.TUNING_OPTIMIZER_BAND, "speaker_music", "1", "gain_left", "32", "0"),
                PatchEntry(PatchTargetType.PROFILE_ENDPOINT_PARAM, "2", "speaker", "volume-leveler-amount", "4", "0")
            )
        )

        // Verify portable JSON round-trip including hidden schema & device metadata
        val json = patch.toJson()
        val parsedPatch = SemanticPatch.fromJson(json)
        assertEquals(patch.entries.size, parsedPatch.entries.size)
        assertEquals("Test Patch", parsedPatch.name)
        assertEquals("OPLUS PAFM00", parsedPatch.deviceModel)
        assertEquals("DAX3_3.8.5.20_r1", parsedPatch.daxVersion)
        assertEquals(1, parsedPatch.appVersionCode)
        assertTrue(parsedPatch.isSchemaCompatible())

        // Apply losslessly and verify modified values + preserved OEM nodes
        val patchedXml = adapter.applyPatchLossless(sampleXml, parsedPatch)
        assertTrue(patchedXml.contains("OEM custom header comment"))
        assertTrue(patchedXml.contains("custom-oem-flag"))
        assertTrue(patchedXml.contains("vendor_attr=\"keepme\""))
        assertTrue(patchedXml.contains("unknown-oem-matrix"))

        val reparsed = adapter.parse(patchedXml)
        assertEquals(96, reparsed.geqPresets.first().bands[0].gainRaw)
        assertEquals(160, reparsed.tunings.first().getInt("bass-enhancer-boost"))
        assertEquals(32, reparsed.tunings.first().optimizerBands[1].gainLeftRaw)
        assertEquals(4, reparsed.profiles.first().endpoints["speaker"]?.getInt("volume-leveler-amount"))

        // Diff between original and reparsed must match exactly 4 entries
        val recomputed = SemanticPatch.diff(doc, reparsed)
        assertEquals(4, recomputed.entries.size)
    }

    @Test
    fun `packet encoder matches EffectParamParser little-endian binary layout`() {
        val gebsCmd = DapEffectPacketEncoder.encodeGeqBands(
            DapEffectPacketEncoder.AUDIO_DEVICE_OUT_SPEAKER,
            listOf(EqBand(47, 80), EqBand(141, -16))
        )
        val arbsCmd = DapEffectPacketEncoder.encodeRegulatorBands(
            DapEffectPacketEncoder.AUDIO_DEVICE_OUT_SPEAKER,
            listOf(RegulatorBand(47, -525, -333, true))
        )
        val packet = DapEffectPacketEncoder.encodePacket(listOf(gebsCmd, arbsCmd))
        val bb = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)

        assertEquals(DapEffectPacketEncoder.AUDIO_DEVICE_OUT_DEFAULT, bb.int) // commitDevice = 0x40000000
        assertEquals(2, bb.int) // numParams

        // Entry 1: gebs
        assertEquals(0x2, bb.int)
        assertEquals(0x73626567, bb.int) // 'gebs' LE
        assertEquals(5, bb.int)          // 1 + 2*2
        assertEquals(2, bb.int)          // N=2
        assertEquals(47, bb.int)
        assertEquals(141, bb.int)
        assertEquals(80, bb.int)
        assertEquals(-16, bb.int)

        // Entry 2: arbs
        assertEquals(0x2, bb.int)
        assertEquals(0x73627261, bb.int) // 'arbs' LE
        assertEquals(5, bb.int)          // 1 + 4*1
        assertEquals(1, bb.int)
        assertEquals(47, bb.int)
        assertEquals(-525, bb.int)
        assertEquals(-333, bb.int)
        assertEquals(1, bb.int)
    }

    @Test
    fun `parses real OPLUS multimedia_dolby_dax_default xml when present locally`() {
        val realXmlFile = File("/data/data/com.termux/files/home/DaxTune/reverse_dumps/configs/multimedia_dolby_dax_default.xml")
        if (!realXmlFile.exists()) return

        val raw = realXmlFile.readText()
        assertTrue(adapter.canParse(raw))
        val doc = adapter.parse(raw)
        assertEquals(DaxGeneration.DAX3, doc.generation)
        assertEquals("3.5.1", doc.formatVersion.toString())
        assertEquals(3, doc.ieqPresets.size)
        assertEquals(11, doc.geqPresets.size)
        assertEquals(11, doc.profiles.size)
        assertEquals(26, doc.tunings.size)

        val speakerMusic = doc.tunings.firstOrNull { it.name == "speaker_music" }
        assertNotNull(speakerMusic)
        assertEquals(20, speakerMusic.optimizerBands.size)
        assertEquals(20, speakerMusic.regulatorBands.size)
        assertEquals(112, speakerMusic.getInt("bass-enhancer-boost"))

        // Verify output-mode mix_matrix (92 ints) -> `dom` (95 ints on speaker, 3 ints on headphone)
        assertEquals(92, speakerMusic.outputMixMatrix.size)
        val domSpeaker = DapEffectPacketEncoder.encodeOutputMode(
            DapEffectPacketEncoder.AUDIO_DEVICE_OUT_SPEAKER,
            virtualizerEnabled = true,
            endpointType = "speaker",
            monoDevice = speakerMusic.monoDevice,
            mixMatrix = speakerMusic.outputMixMatrix
        )
        assertEquals(95, domSpeaker.values.size)
        assertEquals(1, domSpeaker.values[0])
        assertEquals(0, domSpeaker.values[1])
        assertEquals(1, domSpeaker.values[2])
        val domHp = DapEffectPacketEncoder.encodeOutputMode(
            DapEffectPacketEncoder.AUDIO_DEVICE_OUT_WIRED_HEADPHONE,
            virtualizerEnabled = false,
            endpointType = "headphone",
            monoDevice = false,
            mixMatrix = emptyList()
        )
        assertEquals(listOf(0, 1, 0), domHp.values.toList())
        val arsaCmd = DapEffectPacketEncoder.encodeRegulatorStressAmount(
            DapEffectPacketEncoder.AUDIO_DEVICE_OUT_SPEAKER,
            speakerMusic.getIntList("regulator-stress-amount")
        )
        assertEquals(listOf(2, 96, 108, 0, 0), arsaCmd.values.toList())

        // Verify Bass MBDRC (8 bands x 10 ints = 80 ints) & multi-attribute Virtual Bass params
        val mbdrcBands = speakerMusic.getBassMbdrcBands()
        assertEquals(8, mbdrcBands.size)
        assertEquals(80, BassMbdrcBand.toWireIntArray(mbdrcBands).size)
        assertEquals(40, speakerMusic.getAttrInt("virtual-bass-src-freqs", "frequency_low"))
        assertEquals(151, speakerMusic.getAttrInt("virtual-bass-src-freqs", "frequency_high"))
        assertEquals(-6, speakerMusic.getAttrInt("virtual-bass-subgains", "harmonic_2"))

        val modMbdrc = mbdrcBands.mapIndexed { i, b -> if (i == 0) b.copy(postGainRaw = -96) else b }
        val patch = SemanticPatch(
            name = "Real Smoke Patch",
            entries = listOf(
                PatchEntry(PatchTargetType.TUNING_PARAM, "speaker_music", "", "bass-enhancer-boost", "144", "112"),
                PatchEntry(PatchTargetType.TUNING_PARAM, "speaker_music", "", "bass-mbdrc-tuning", BassMbdrcBand.serializeAll(modMbdrc)),
                PatchEntry(PatchTargetType.TUNING_PARAM, "speaker_music", "", "virtual-bass-subgains", "harmonic_2=0,harmonic_3=-30,harmonic_4=-192")
            )
        )
        val patched = adapter.applyPatchLossless(raw, patch)
        val reparsed = adapter.parse(patched)
        assertEquals(26, reparsed.tunings.size)
        val repSpeaker = reparsed.tunings.first { it.name == "speaker_music" }
        assertEquals(144, repSpeaker.getInt("bass-enhancer-boost"))
        assertEquals(-96, repSpeaker.getBassMbdrcBands()[0].postGainRaw)
        assertEquals(0, repSpeaker.getAttrInt("virtual-bass-subgains", "harmonic_2"))
        assertEquals(3, SemanticPatch.diff(doc, reparsed).entries.size)
    }
}
