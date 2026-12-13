package com.daxtune.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.daxtune.R
import com.daxtune.core.model.DaxTuning
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.charts.EqualizerCardHeader
import com.daxtune.ui.charts.SibilanceCanvas
import com.daxtune.ui.components.DaxSectionCard

private const val SIB_ENABLE_TAG = "regulator-sibilance-suppress-enable"
private const val SIB_LEFT_TAG = "regulator-sibilance-suppress-amounts-left"
private const val SIB_RIGHT_TAG = "regulator-sibilance-suppress-amounts-right"

@Composable
fun SibilanceSection(
    controller: DaxTuneController,
    selectedTuning: DaxTuning,
    baseTuning: DaxTuning?
) {
    var isLocked by rememberSaveable(selectedTuning.name) { mutableStateOf(false) }

    val left = selectedTuning.getIntList(SIB_LEFT_TAG)
    val right = selectedTuning.getIntList(SIB_RIGHT_TAG)
    val baseLeft = baseTuning?.getIntList(SIB_LEFT_TAG).orEmpty()
    val baseRight = baseTuning?.getIntList(SIB_RIGHT_TAG).orEmpty()

    val enableChanged = baseTuning != null &&
        baseTuning.params.containsKey(SIB_ENABLE_TAG) &&
        selectedTuning.params[SIB_ENABLE_TAG]?.value != baseTuning.params[SIB_ENABLE_TAG]?.value
    val amountsChanged = baseLeft.size == 6 && baseRight.size == 6 &&
        (left != baseLeft || right != baseRight)

    // Master switch stays always active (unlocked); reset is gated by lock + any change
    // across amounts AND the enable flag.
    val canReset = !isLocked && (amountsChanged || enableChanged)

    DaxSectionCard {
        EqualizerCardHeader(
            title = stringResource(R.string.tuner_section_sibilance_only),
            canReset = canReset,
            onReset = {
                if (!isLocked) {
                    // Amounts first, then enable LAST (mirrors Bass/VB endpoint-last order).
                    // baseTuning is nullable: capture it once so both steps are null-safe.
                    val base = baseTuning
                    if (amountsChanged) {
                        controller.updateSibilanceAmounts(selectedTuning.name, baseLeft, baseRight)
                    }
                    val baseEnableValue = base?.params?.get(SIB_ENABLE_TAG)?.value
                    if (enableChanged && baseEnableValue != null) {
                        controller.updateTuningParam(
                            selectedTuning.name,
                            SIB_ENABLE_TAG,
                            baseEnableValue
                        )
                    }
                }
            },
            isLocked = isLocked,
            onLockToggle = { isLocked = it },
            checked = selectedTuning.getBool(SIB_ENABLE_TAG),
            // Master switch stays always functional, even while locked (mirrors Bass/VB
            // headers). Lock gates only reset, the canvas, and internal edits.
            onCheckedChange = { next ->
                controller.updateTuningParam(
                    selectedTuning.name,
                    SIB_ENABLE_TAG,
                    next.toString()
                )
            }
        )

        if (left.size == 6 && right.size == 6) {
            Spacer(Modifier.height(10.dp))

            SibilanceCanvas(
                gainsRaw = left,
                enabled = selectedTuning.getBool(SIB_ENABLE_TAG),
                isLocked = isLocked,
                onGainChanged = { index, raw ->
                    if (!isLocked && index in left.indices) {
                        val snappedRaw = (raw.coerceIn(-560, 0) / 8) * 8
                        val nextLeft = left.toMutableList()
                        val nextRight = right.toMutableList()
                        nextLeft[index] = snappedRaw
                        nextRight[index] = snappedRaw
                        controller.updateSibilanceAmounts(selectedTuning.name, nextLeft, nextRight)
                    }
                }
            )
        }
    }
}
