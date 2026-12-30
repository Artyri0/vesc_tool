package com.openmi.ride.ui.screens

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BmsScreen(vm: MainViewModel) {
    val bms by vm.ble.bms.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme
    val animSoc by animateFloatAsState(
        targetValue = (bms.socPct / 100f).coerceIn(0f, 1f),
        animationSpec = WavyProgressIndicatorDefaults.ProgressAnimationSpec,
        label = "bmsSoc"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Battery & 10S BMS", style = MaterialTheme.typography.headlineMedium)

        // Hero pack card with WavyProgressIndicator
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    BmsMetric("Pack", String.format("%.2f V", bms.vTot))
                    BmsMetric("Current", String.format("%.2f A", bms.current))
                    BmsMetric("SoC", String.format("%.0f%%", bms.socPct))
                    BmsMetric("Spread", "${bms.spreadMv} mV")
                }
                LinearWavyProgressIndicator(
                    progress = { animSoc },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = String.format("Power %.1f W · SoH %.0f%%", bms.vTot * bms.current, bms.sohPct),
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = cs.onSurfaceVariant
                    )
                    Text(
                        text = String.format("T1 %.1f° · T2 %.1f°", bms.temp1C, bms.temp2C),
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = cs.onSurfaceVariant
                    )
                }
            }
        }

        // 10S cell voltage bars (3.0V - 4.2V scale)
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Cell Voltages", style = MaterialTheme.typography.titleMedium)
                    Text("3.0 V — 4.2 V", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                }
                val cells = if (bms.cellsMv.isNotEmpty()) bms.cellsMv else List(10) { 0 }
                val minMv = bms.minCellMv
                cells.forEachIndexed { idx, mv ->
                    val frac by animateFloatAsState(
                        targetValue = ((mv - 3000) / 1200f).coerceIn(0f, 1f),
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        label = "cell$idx"
                    )
                    val isLowest = mv > 0 && mv == minMv && bms.spreadMv > 15
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "C${idx + 1}",
                            modifier = Modifier.width(28.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = cs.onSurfaceVariant
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(14.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(cs.surfaceContainerHighest)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(frac)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (isLowest) cs.error else cs.primary)
                            )
                        }
                        Text(
                            text = String.format("%.3f V", mv / 1000f),
                            modifier = Modifier.width(64.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = if (isLowest) cs.error else cs.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BmsMetric(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, color = cs.onSurface)
    }
}
