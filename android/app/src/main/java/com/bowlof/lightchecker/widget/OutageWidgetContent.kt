package com.bowlof.lightchecker.widget

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.bowlof.lightchecker.MainActivity

@Composable
internal fun OutageWidgetContent(
    data: WidgetData,
    showTomorrow: Boolean,
    fontScale: Float,
) {
    val size = LocalSize.current
    val spec = remember(size, data.slots.size, fontScale) {
        computeWidgetLayoutSpec(size, data.slots.size, fontScale)
    }
    val colors = remember(data.theme) { resolveWidgetColors(data.theme) }
    val rows = remember(data.slots, spec.columns) {
        data.slots.chunked(spec.columns)
    }
    val openActivityAction = if (data.regionId != null && data.queueId != null) {
        actionStartActivity<MainActivity>(
            actionParametersOf(
                OutageGlanceAppWidget.DEEP_LINK_REGION_PARAM to data.regionId,
                OutageGlanceAppWidget.DEEP_LINK_QUEUE_PARAM to data.queueId,
            ),
        )
    } else {
        actionStartActivity<MainActivity>()
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(colors.background)
            .cornerRadius(16.dp)
            .padding(spec.containerPadding),
    ) {
        WidgetHeader(
            data = data,
            showTomorrow = showTomorrow,
            spec = spec,
            colors = colors,
            openActivityAction = openActivityAction,
        )

        Spacer(modifier = GlanceModifier.height(6.dp))

        if (data.emptyMessage != null) {
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight()
                    .clickable(openActivityAction),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = data.emptyMessage,
                    style = TextStyle(
                        color = colors.cityText,
                        fontSize = spec.emptySize,
                        fontWeight = FontWeight.Medium,
                    ),
                )
            }
        } else if (spec.canFillVertically) {
            Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                rows.forEachIndexed { rowIndex, rowSlots ->
                    if (rowIndex > 0) {
                        Spacer(modifier = GlanceModifier.height(spec.rowGap))
                    }
                    SlotGridRow(
                        rowSlots = rowSlots,
                        spec = spec,
                        colors = colors,
                        openActivityAction = openActivityAction,
                        modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                        fillHeight = true,
                    )
                }
            }
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                items(rows) { rowSlots ->
                    SlotGridRow(
                        rowSlots = rowSlots,
                        spec = spec,
                        colors = colors,
                        openActivityAction = openActivityAction,
                        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp),
                        fillHeight = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetHeader(
    data: WidgetData,
    showTomorrow: Boolean,
    spec: WidgetLayoutSpec,
    colors: WidgetThemeColors,
    openActivityAction: Action,
) {
    val useBalancedSpacing = data.cityTitle.length <= 10
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(openActivityAction),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = data.cityTitle,
                modifier = if (useBalancedSpacing) GlanceModifier else GlanceModifier.defaultWeight(),
                style = TextStyle(
                    color = colors.cityText,
                    fontSize = spec.headerSize,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            val queueLabel = if (spec.useFullQueueLabel) data.queueFull else data.queueShort
            if (queueLabel != null) {
                if (useBalancedSpacing) {
                    Spacer(modifier = GlanceModifier.defaultWeight())
                } else {
                    Spacer(modifier = GlanceModifier.width(spec.headerGap))
                }
                Box(
                    modifier = GlanceModifier
                        .background(colors.badgeBackground)
                        .cornerRadius(6.dp)
                        .padding(horizontal = spec.headerChipPaddingH + 1.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = queueLabel,
                        maxLines = 1,
                        style = TextStyle(
                            color = colors.badgeText,
                            fontSize = spec.headerSize,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        ),
                    )
                }
            }
            if (useBalancedSpacing) {
                Spacer(modifier = GlanceModifier.defaultWeight())
            } else {
                Spacer(modifier = GlanceModifier.width(spec.headerGap))
            }
        }
        Box(
            modifier = GlanceModifier
                .background(colors.chipBackground)
                .cornerRadius(8.dp)
                .clickable(
                    actionRunCallback<ToggleDayAction>(
                        actionParametersOf(OutageGlanceAppWidget.TOMORROW_PARAM to !showTomorrow),
                    ),
                )
                .padding(horizontal = spec.headerChipPaddingH, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            val dayText = if (spec.useFullDayLabel) data.dayLabelFull else data.dayLabelShort
            val toggleText = if (showTomorrow) "\u25C0 $dayText" else "$dayText \u25B6"
            Text(
                text = toggleText,
                maxLines = 1,
                style = TextStyle(
                    color = colors.toggleText,
                    fontSize = spec.dayToggleSize,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
    }
}

@Composable
private fun SlotGridRow(
    rowSlots: List<WidgetSlotItem>,
    spec: WidgetLayoutSpec,
    colors: WidgetThemeColors,
    openActivityAction: Action,
    modifier: GlanceModifier,
    fillHeight: Boolean,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (colIdx in 0 until spec.columns) {
            if (colIdx > 0) {
                Spacer(modifier = GlanceModifier.width(spec.columnGap))
            }
            val item = rowSlots.getOrNull(colIdx)
            if (item != null) {
                SlotCell(
                    item = item,
                    spec = spec,
                    colors = colors,
                    openActivityAction = openActivityAction,
                    modifier = GlanceModifier
                        .defaultWeight()
                        .let { if (fillHeight) it.fillMaxHeight() else it },
                )
            } else {
                Spacer(modifier = GlanceModifier.defaultWeight())
            }
        }
    }
}

@Composable
private fun SlotCell(
    item: WidgetSlotItem,
    spec: WidgetLayoutSpec,
    colors: WidgetThemeColors,
    openActivityAction: Action,
    modifier: GlanceModifier,
) {
    val bg = when (item.state) {
        SlotState.ACTIVE -> colors.activeBackground
        SlotState.PAST -> colors.pastBackground
        SlotState.UPCOMING -> colors.chipBackground
    }
    val textColor = when (item.state) {
        SlotState.PAST -> colors.pastText
        SlotState.ACTIVE -> ColorProvider(Color.White, Color.White)
        SlotState.UPCOMING -> colors.slotText
    }
    val textWeight = when (item.state) {
        SlotState.PAST -> FontWeight.Medium
        SlotState.ACTIVE, SlotState.UPCOMING -> FontWeight.Bold
    }
    Box(
        modifier = modifier
            .background(bg)
            .cornerRadius(8.dp)
            .padding(horizontal = spec.cellPaddingH, vertical = spec.cellPaddingV)
            .clickable(openActivityAction),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = item.label,
            maxLines = 1,
            style = TextStyle(
                color = textColor,
                fontSize = spec.intervalSize,
                fontWeight = textWeight,
            ),
        )
    }
}
