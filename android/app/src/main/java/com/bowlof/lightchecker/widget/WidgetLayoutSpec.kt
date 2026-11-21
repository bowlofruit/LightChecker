package com.bowlof.lightchecker.widget

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class WidgetLayoutSpec(
    val columns: Int,
    val useFullQueueLabel: Boolean,
    val useFullDayLabel: Boolean,
    val canFillVertically: Boolean,
    val containerPadding: Dp,
    val headerGap: Dp,
    val headerChipPaddingH: Dp,
    val columnGap: Dp,
    val rowGap: Dp,
    val cellPaddingV: Dp,
    val cellPaddingH: Dp,
    val headerSize: TextUnit,
    val dayToggleSize: TextUnit,
    val intervalSize: TextUnit,
    val emptySize: TextUnit,
)

private data class GridCandidate(
    val cols: Int,
    val intervalSp: Float,
    val canFill: Boolean,
    val score: Float,
)

internal fun computeWidgetLayoutSpec(
    size: DpSize,
    itemCount: Int,
    fontScale: Float,
): WidgetLayoutSpec {
    val safeFontScale = fontScale.coerceAtLeast(1f)
    val isCompactWidth = size.width < 190.dp
    val containerPadding = if (size.width >= 260.dp && size.height >= 130.dp) 8.dp else 6.dp
    val headerGap = if (isCompactWidth) 3.dp else 5.dp
    val headerChipPaddingH = if (isCompactWidth) 4.dp else 6.dp
    val rowGap = if (size.height >= 140.dp) 5.dp else 3.dp
    val cellPaddingH = 3.dp
    val cellPaddingV = 3.dp

    val minHeaderSp = if (isCompactWidth) 11.5f else 13.5f
    val minToggleSp = if (isCompactWidth) 10.5f else 12f
    val headerSp = (size.width.value / (13.5f * safeFontScale)).coerceIn(minHeaderSp, 22f)
    val dayToggleSp = (headerSp - 1f).coerceIn(minToggleSp, 18f)
    val headerEstimatedHeight = headerSp * safeFontScale * 1.45f + 8f

    val availableWidth = (size.width.value - containerPadding.value * 2).coerceAtLeast(90f)
    val rawBodyHeight = size.height.value - containerPadding.value * 2 - headerEstimatedHeight - 6f
    val availableBodyHeight = rawBodyHeight.coerceAtLeast(36f)
    val minReadableSp = if (size.height < 150.dp) 12f else 13f

    val best = selectBestGrid(
        maxWidth = size.width,
        availableWidth = availableWidth,
        availableBodyHeight = availableBodyHeight,
        itemCount = itemCount,
        safeFontScale = safeFontScale,
        minReadableSp = minReadableSp,
        rowGapValue = rowGap.value,
        cellPaddingV = cellPaddingV.value,
        cellPaddingH = cellPaddingH.value,
    )

    val columnGap = if (best.cols > 1) 5.dp else 0.dp
    val emptySp = (best.intervalSp * 0.85f).coerceIn(13f, 22f)

    return WidgetLayoutSpec(
        columns = best.cols,
        useFullQueueLabel = size.width >= 295.dp,
        useFullDayLabel = size.width >= 245.dp,
        canFillVertically = best.canFill,
        containerPadding = containerPadding,
        headerGap = headerGap,
        headerChipPaddingH = headerChipPaddingH,
        columnGap = columnGap,
        rowGap = rowGap,
        cellPaddingV = cellPaddingV,
        cellPaddingH = cellPaddingH,
        headerSize = headerSp.sp,
        dayToggleSize = dayToggleSp.sp,
        intervalSize = best.intervalSp.sp,
        emptySize = emptySp.sp,
    )
}

@Suppress("LongParameterList")
private fun selectBestGrid(
    maxWidth: Dp,
    availableWidth: Float,
    availableBodyHeight: Float,
    itemCount: Int,
    safeFontScale: Float,
    minReadableSp: Float,
    rowGapValue: Float,
    cellPaddingV: Float,
    cellPaddingH: Float,
): GridCandidate {
    val maxColsForWidth = when {
        maxWidth >= 360.dp -> 3
        maxWidth >= 210.dp -> 2
        else -> 1
    }
    val maxColsAllowed = if (itemCount > 0) minOf(maxColsForWidth, itemCount) else 1

    var best = GridCandidate(cols = 1, intervalSp = minReadableSp, canFill = true, score = -1_000f)
    for (cols in 1..maxColsAllowed) {
        val candidate = evaluateColumnCandidate(
            cols = cols,
            availableWidth = availableWidth,
            availableBodyHeight = availableBodyHeight,
            itemCount = itemCount,
            safeFontScale = safeFontScale,
            minReadableSp = minReadableSp,
            rowGapValue = rowGapValue,
            cellPaddingV = cellPaddingV,
            cellPaddingH = cellPaddingH,
        )
        if (candidate != null && candidate.score > best.score) {
            best = candidate
        }
    }
    return best
}

@Suppress("LongParameterList")
private fun evaluateColumnCandidate(
    cols: Int,
    availableWidth: Float,
    availableBodyHeight: Float,
    itemCount: Int,
    safeFontScale: Float,
    minReadableSp: Float,
    rowGapValue: Float,
    cellPaddingV: Float,
    cellPaddingH: Float,
): GridCandidate? {
    val colGap = if (cols > 1) 5f else 0f
    val cellInnerW = ((availableWidth - colGap * (cols - 1)) / cols) - cellPaddingH * 2
    val hardWidthCeil = (cellInnerW / (6.8f * safeFontScale)).coerceAtLeast(10f)
    if (hardWidthCeil < 11.5f && cols > 1) return null

    val rows = if (itemCount > 0) ((itemCount + cols - 1) / cols) else 1
    val totalRowGaps = rowGapValue * (rows - 1).coerceAtLeast(0)
    val rowTotalH = (availableBodyHeight - totalRowGaps) / rows
    val cellInnerH = (rowTotalH - cellPaddingV * 2).coerceAtLeast(14f)

    val minScrollRowH = minReadableSp * safeFontScale * 1.35f + cellPaddingV * 2
    val canFill = rows <= 6 && rowTotalH >= minScrollRowH

    val desiredByHeight = if (canFill) {
        (cellInnerH / (1.35f * safeFontScale)).coerceIn(minReadableSp, 36f)
    } else {
        22f
    }
    val candidateSp = minOf(hardWidthCeil, desiredByHeight)

    val emptySlots = if (itemCount > 0) (cols * rows - itemCount) else 0
    val orphanPenalty = if (emptySlots > 0 && canFill) emptySlots * 3.5f else 0f
    val scrollPenalty = if (canFill) 0f else 12f
    return GridCandidate(
        cols = cols,
        intervalSp = candidateSp,
        canFill = canFill,
        score = candidateSp - orphanPenalty - scrollPenalty,
    )
}
