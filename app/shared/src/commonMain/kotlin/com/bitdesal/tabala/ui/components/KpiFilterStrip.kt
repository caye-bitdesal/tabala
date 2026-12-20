package com.bitdesal.tabala.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bitdesal.tabala.ui.theme.TabalaColors
import com.bitdesal.tabala.ui.theme.TabalaTheme

private val KPI_CARD_MIN_WIDTH_COMPACT = 180.dp
private val KPI_CARD_HEIGHT = 104.dp
private val KPI_TOP_STRIPE_HEIGHT = 3.dp

data class KpiCardItem(
    val id: String,
    val value: String,
    val label: String,
    val sublabel: String? = null,
    val isSelected: Boolean = false,
    val isAlert: Boolean = false,
    val progress: Float? = null,
)

@Composable
fun KpiFilterStrip(
    items: List<KpiCardItem>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    isCompact: Boolean = false,
) {
    Surface(
        color = TabalaColors.SurfaceMuted,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, TabalaColors.BorderLight),
        modifier = modifier.fillMaxWidth(),
    ) {
        if (isCompact) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items.forEach { item ->
                    KpiCard(
                        item = item,
                        onClick = { onSelect(item.id) },
                        modifier = Modifier.width(KPI_CARD_MIN_WIDTH_COMPACT),
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items.forEach { item ->
                    KpiCard(
                        item = item,
                        onClick = { onSelect(item.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun KpiCard(
    item: KpiCardItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backgroundColor = when {
        item.isSelected || item.isAlert -> TabalaColors.CreamHighlight
        else -> TabalaColors.White
    }
    val borderColor = when {
        item.isSelected -> TabalaColors.Navy
        else -> TabalaColors.BorderLight
    }
    val valueColor: Color = when {
        item.isAlert -> TabalaColors.Red
        item.isSelected -> TabalaColors.Navy
        else -> TabalaColors.Black
    }

    Surface(
        color = backgroundColor,
        shape = RoundedCornerShape(3.dp),
        border = BorderStroke(if (item.isSelected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .height(KPI_CARD_HEIGHT)
            .clickable(onClick = onClick),
    ) {
        Box(Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (item.isSelected) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(KPI_TOP_STRIPE_HEIGHT)
                        .background(TabalaColors.Navy),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(
                    text = item.value,
                    color = valueColor,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = item.label,
                    color = TabalaColors.Black,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!item.sublabel.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.sublabel,
                        color = TabalaColors.InkSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
            item.progress?.let { fraction ->
                LinearProgressIndicator(
                    progress = { fraction.coerceIn(0f, 1f) },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp),
                    color = TabalaColors.Navy,
                    trackColor = TabalaColors.BorderLight,
                )
            }
        }
    }
}

@Preview
@Composable
private fun KpiFilterStripPreview() {
    TabalaTheme {
        KpiFilterStrip(
            items = listOf(
                KpiCardItem("month", "8", "Aquest mes", isSelected = true),
                KpiCardItem("next", "5 des.", "Pròxima actuació", "Festes de Novelda"),
                KpiCardItem("late", "2", "Atrasades", isAlert = true),
            ),
            onSelect = {},
        )
    }
}
