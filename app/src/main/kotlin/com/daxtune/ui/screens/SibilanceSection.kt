package com.daxtune.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.daxtune.R
import com.daxtune.core.model.DaxTuning
import com.daxtune.state.DaxTuneController
import com.daxtune.ui.charts.SibilanceCanvas
import com.daxtune.ui.components.DaxCollapsibleSectionCard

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

    val diff = DaxBaseDiff(controller, selectedTuning, baseTuning)
    val amountsChanged = baseLeft.size == 6 && baseRight.size == 6 && (left != baseLeft || right != baseRight)
    val reset = DaxBaseReset(
        BaseParam(amountsChanged) { controller.updateSibilanceAmounts(selectedTuning.name, baseLeft, baseRight) },
        enable = diff.tuningParam(SIB_ENABLE_TAG, "false")
    )

    DaxCollapsibleSectionCard(
        title = stringResource(R.string.tuner_section_sibilance_only),
        checked = selectedTuning.getBool(SIB_ENABLE_TAG),
        onCheckedChange = { controller.updateTuningParam(selectedTuning.name, SIB_ENABLE_TAG, it.toString()) },
        canReset = reset.changed && !isLocked,
        onReset = reset::restore,
        isLocked = isLocked,
        onLockToggle = { isLocked = it }
    ) {
        if (left.size == 6 && right.size == 6) {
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
