package com.openmi.ride.ui.screens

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

@Composable
fun BmsScreen(vm: MainViewModel) {
    val bms by vm.ble.bms.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Battery & BMS", style = MaterialTheme.typography.headlineSmall)

        // Summary card
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                BmsMetric("Pack", String.format("%.2f V", bms.vTot))
                BmsMetric("SoC", String.format("%.0f%%", bms.socPct))
                BmsMetric("Spread", "${bms.spreadMv} mV")
                BmsMetric("Temp", String.format("%.0f / %.0f °C", bms.temp1C, bms.temp2C))
            }
        }

        // 10-cell bar list
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Cell voltages (10S)", style = MaterialTheme.typography.titleMedium)
                val cells = if (bms.cellsMv.isNotEmpty()) bms.cellsMv else List(10) { 0 }
                val minMv = bms.minCellMv
                cells.forEachIndexed { idx, mv ->
                    val frac = ((mv - 3000) / 1200f).coerceIn(0f, 1f)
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
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(cs.surfaceContainerHigh)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(frac)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isLowest) cs.error else cs.primary)
                            )
                        }
                        Text(
                            text = String.format("%.3f V", mv / 1000f),
                            modifier = Modifier.width(62.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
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
        Text(label, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, color = cs.onSurface)
    }
}
