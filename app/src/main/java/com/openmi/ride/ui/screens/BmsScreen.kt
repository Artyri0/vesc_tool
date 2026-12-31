package com.openmi.ride.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.ble.BleConnectionState

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BmsScreen(vm: MainViewModel, clearance: Dp) {
    val bms by vm.ble.bms.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme

    val connection by vm.ble.connectionState.collectAsStateWithLifecycle()
    val available = connection == BleConnectionState.CONNECTED && bms.cellsMv.isNotEmpty()
    fun reading(value: String) = if (available) value else "—"
    val cells = if (available) bms.cellsMv else List(10) { 0 }
    val minMv = bms.minCellMv
    val maxMv = bms.maxCellMv
    val spreadMv = bms.spreadMv

    // Animate all cell fill fractions smoothly with spring physics
    val animatedFracs = cells.mapIndexed { idx, mv ->
        animateFloatAsState(
            targetValue = ((mv - 3000) / 1200f).coerceIn(0f, 1f),
            animationSpec = motion.defaultSpatialSpec(),
            label = "cell$idx"
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 650.dp
        val cellChart: @Composable () -> Unit = {
            // 2. VESC-Style 10S Cell Voltage Grid with Vertical 3.0..4.2 V Reference Lines
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = cs.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = if (wide) 7.dp else 14.dp)
                ) {
                    val gridLineColor = cs.primary.copy(alpha = 0.45f)
                    val barNormalColor = cs.primary
                    val barLowColor = cs.error
                    val barTrackColor = cs.surfaceContainerHighest.copy(alpha = 0.45f)

                    Box(modifier = Modifier.fillMaxWidth()) {
                        // Background vertical gridlines aligned to the center bar region
                        Row(modifier = Modifier.matchParentSize()) {
                            Spacer(Modifier.width(34.dp))
                            Canvas(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                val steps = 6 // 3.0, 3.2, 3.4, 3.6, 3.8, 4.0, 4.2
                                for (i in 0..steps) {
                                    val x = size.width * (i.toFloat() / steps)
                                    drawLine(
                                        color = gridLineColor,
                                        start = Offset(x, 0f),
                                        end = Offset(x, size.height),
                                        strokeWidth = 1.dp.toPx()
                                    )
                                }
                            }
                            Spacer(Modifier.width(70.dp))
                        }

                        // 10S Cell Rows
                        Column(verticalArrangement = Arrangement.spacedBy(if (wide) 2.dp else 8.dp)) {
                            cells.forEachIndexed { idx, mv ->
                                val progress = animatedFracs[idx]
                                val isLowest = mv > 0 && mv == minMv && spreadMv > 15
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = if (wide) 20.dp else 24.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "C${idx + 1}",
                                        modifier = Modifier.width(34.dp),
                                        fontSize = 12.sp, lineHeight = 18.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isLowest) cs.error else cs.primary
                                    )

                                    Canvas(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(if (wide) 16.dp else 18.dp)
                                    ) {
                                        // Subtle track
                                        drawRoundRect(
                                            color = barTrackColor,
                                            size = Size(size.width, size.height),
                                            cornerRadius = CornerRadius(4.dp.toPx())
                                        )
                                        val frac = progress.value.coerceIn(0f, 1f)
                                        if (frac > 0.005f) {
                                            drawRoundRect(
                                                color = if (isLowest) barLowColor else barNormalColor,
                                                size = Size(size.width * frac, size.height),
                                                cornerRadius = CornerRadius(4.dp.toPx())
                                            )
                                        }
                                    }

                                    Text(
                                        text = if (mv == 0) "—" else String.format("%.3f V", mv / 1000f),
                                        modifier = Modifier
                                            .width(70.dp)
                                            .padding(start = 6.dp),
                                        fontSize = 12.sp, lineHeight = 18.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.End,
                                        color = if (isLowest) cs.error else cs.primary
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // Bottom X-axis Voltage Scale (3.0  3.2  3.4  3.6  3.8  4.0  4.2)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "V",
                            modifier = Modifier.width(34.dp),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = cs.primary
                        )
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            listOf("3.0", "3.2", "3.4", "3.6", "3.8", "4.0", "4.2").forEach { lbl ->
                                Text(
                                    text = lbl,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = cs.primary
                                )
                            }
                        }
                        Spacer(Modifier.width(70.dp))
                    }
                }
            }
        }
        val details: @Composable () -> Unit = {
            // 3. Full VESC-Style Monospace BMS Telemetry Table
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = cs.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = if (wide) 8.dp else 14.dp),
                    verticalArrangement = Arrangement.spacedBy(if (wide) 1.dp else 5.dp)
                ) {
                    BmsTableRow("V Tot", reading(String.format("%.2f V", bms.vTot)))
                    BmsTableRow("V Charge", reading(String.format("%.2f V", bms.vCharge)))
                    BmsTableRow("I In", reading(String.format("%.2f A", bms.current)))
                    BmsTableRow("Ah Cnt", reading(String.format("%.3f Ah", bms.ahCnt)))
                    BmsTableRow("Wh Cnt", reading(String.format("%.2f Wh", bms.whCnt)))
                    BmsTableRow("Power", reading(String.format("%.2f W", bms.powerW)))
                    BmsTableRow("Temp 1", reading(String.format("%.1f °C", bms.temp1C)))
                    BmsTableRow("Temp 2", reading(String.format("%.1f °C", bms.temp2C)))
                    BmsTableRow("Temp Max", reading(String.format("%.1f °C", bms.tempMaxCellC)))
                    BmsTableRow("Humidity", reading(String.format("%.1f %%", bms.humidityPct)))
                    BmsTableRow("SoC", reading(String.format("%.1f %%", bms.socPct)))
                    BmsTableRow("SoH", reading(String.format("%.1f %%", bms.sohPct)))
                    BmsTableRow("Min / Max", reading(String.format("%.3f / %.3f V", minMv / 1000f, maxMv / 1000f)))
                    BmsTableRow("Spread", reading("$spreadMv mV"))
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = clearance)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
                .padding(top = if (wide) 2.dp else 8.dp),
            verticalArrangement = Arrangement.spacedBy(if (wide) 5.dp else 12.dp)
        ) {
            if (!available) {
                Text(if (connection == BleConnectionState.CONNECTED) "Waiting for BMS data" else "Connect to view cell voltages",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
            }
            // 1. Compact Header Summary Strip
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = cs.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = if (wide) 4.dp else 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BmsTopBadge("PACK", reading(String.format("%.2f V", bms.vTot)), cs.onSurface)
                    BmsTopBadge("SOC", reading(String.format("%.0f%%", bms.socPct)), cs.primary)
                    BmsTopBadge("CURRENT", reading(String.format("%.2f A", bms.current)), cs.onSurface)
                    BmsTopBadge(
                        "SPREAD",
                        reading("$spreadMv mV"),
                        if (spreadMv > 20) cs.error else cs.primary
                    )
                }
            }

            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.weight(1f)) { cellChart() }
                    Box(Modifier.weight(1f)) { details() }
                }
            } else {
                cellChart()
                details()
            }
        }
    }
}

@Composable
private fun BmsTopBadge(label: String, value: String, valueColor: Color) {
    val cs = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 9.sp, letterSpacing = 0.8.sp, color = cs.onSurfaceVariant)
        Text(
            text = value,
            fontSize = 15.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
    }
}

@Composable
private fun BmsTableRow(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            modifier = Modifier.width(120.dp),
            fontSize = 13.sp, lineHeight = 17.sp,
            fontFamily = FontFamily.Monospace,
            color = cs.onSurfaceVariant
        )
        Text(
            text = ":",
            modifier = Modifier.width(16.dp),
            fontSize = 13.sp, lineHeight = 17.sp,
            fontFamily = FontFamily.Monospace,
            color = cs.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 13.sp, lineHeight = 17.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface
        )
    }
}
