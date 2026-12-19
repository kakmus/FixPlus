package com.example.ui.feature.report

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.extendedColors

data class RecapColumn<T>(
    val id: String,
    val title: String,
    val widthPercent: Float,
    val minWidth: Dp = 92.dp,
    val textAlign: TextAlign = TextAlign.Start,
    val sortSelector: ((T) -> Comparable<*>?)? = null,
    val totalText: String = "",
    val cellContent: @Composable (T) -> Unit
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> RecapTable(
    columns: List<RecapColumn<T>>,
    rows: List<T>,
    modifier: Modifier = Modifier,
    rowKey: ((index: Int, item: T) -> Any)? = null,
    showTotalRow: Boolean = true,
    totalLabel: String = "Total",
    totalBadgeText: String? = null,
    initialSortColumnId: String? = null,
    initialSortAscending: Boolean = true,
    emptyTitle: String = "Belum ada data pada periode ini",
    emptySubtitle: String = "Ubah filter teknisi atau rentang tanggal untuk melihat data lain.",
    topContent: (@Composable () -> Unit)? = null,
    bottomContent: (@Composable () -> Unit)? = null,
    onRowClick: ((T) -> Unit)? = null,
    tableTestTag: String = "recap_table"
) {
    if (columns.isEmpty()) return

    var sortColumnId by remember(initialSortColumnId) { mutableStateOf(initialSortColumnId) }
    var sortAscending by remember(initialSortAscending) { mutableStateOf(initialSortAscending) }

    val sortedRows = remember(rows, columns, sortColumnId, sortAscending) {
        val activeCol = columns.firstOrNull { it.id == sortColumnId }
        val selector = activeCol?.sortSelector
        if (selector == null) {
            rows
        } else {
            rows.sortedWith { a, b ->
                val va = selector(a)
                val vb = selector(b)
                val cmp = compareComparableNullable(va, vb)
                if (sortAscending) cmp else -cmp
            }
        }
    }

    val horizontalScrollState = rememberScrollState()

    val onHeaderClick: (RecapColumn<T>) -> Unit = { col ->
        if (col.sortSelector != null) {
            if (sortColumnId == col.id) {
                sortAscending = !sortAscending
            } else {
                sortColumnId = col.id
                sortAscending = true
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val availableWidth = maxWidth
        val totalPercent = remember(columns) {
            columns.sumOf { it.widthPercent.toDouble() }.toFloat().coerceAtLeast(0.01f)
        }
        val minTotalWidth = remember(columns) {
            columns.fold(0.dp) { acc, col -> acc + col.minWidth }
        }
        val needsScroll = columns.size > 1 && availableWidth < minTotalWidth

        val resolvedWidths: List<Dp> = remember(columns, availableWidth, totalPercent, needsScroll) {
            if (needsScroll) {
                columns.map { it.minWidth }
            } else {
                columns.map { col ->
                    val proportional = availableWidth * (col.widthPercent / totalPercent)
                    if (proportional < col.minWidth) col.minWidth else proportional
                }
            }
        }

        val frozenCol = columns.first()
        val frozenWidth = resolvedWidths.first()
        val scrollableCols = if (columns.size > 1) columns.drop(1) else emptyList()
        val scrollableWidths = if (resolvedWidths.size > 1) resolvedWidths.drop(1) else emptyList()

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag(tableTestTag),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (topContent != null) {
                item(key = "recap_table_top") {
                    topContent()
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }

            stickyHeader(key = "recap_table_header") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RecapHeaderCell(
                                column = frozenCol,
                                width = frozenWidth,
                                isSorted = sortColumnId == frozenCol.id,
                                sortAscending = sortAscending,
                                onClick = { onHeaderClick(frozenCol) }
                            )
                            if (scrollableCols.isNotEmpty()) {
                                if (needsScroll && horizontalScrollState.value > 0) {
                                    VerticalDivider(
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                        modifier = Modifier.height(36.dp)
                                    )
                                }
                                Row(
                                    modifier = if (needsScroll) {
                                        Modifier
                                            .weight(1f)
                                            .horizontalScroll(horizontalScrollState)
                                    } else {
                                        Modifier.weight(1f)
                                    },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    scrollableCols.forEachIndexed { idx, col ->
                                        RecapHeaderCell(
                                            column = col,
                                            width = scrollableWidths[idx],
                                            isSorted = sortColumnId == col.id,
                                            sortAscending = sortAscending,
                                            onClick = { onHeaderClick(col) }
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }

            if (sortedRows.isEmpty()) {
                item(key = "recap_table_empty") {
                    Surface(
                        shape = RadiusLarge,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.TableRows,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = emptyTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = emptySubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = sortedRows,
                    key = { index, item -> rowKey?.invoke(index, item) ?: index }
                ) { index, item ->
                    val rowBg = if (index % 2 == 0) {
                        MaterialTheme.colorScheme.surface
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(rowBg)
                            .let { base ->
                                if (onRowClick != null) {
                                    base.clickable { onRowClick(item) }
                                } else {
                                    base
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(frozenWidth)
                                    .background(rowBg)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                contentAlignment = alignmentFor(frozenCol.textAlign)
                            ) {
                                frozenCol.cellContent(item)
                            }
                            if (scrollableCols.isNotEmpty()) {
                                if (needsScroll && horizontalScrollState.value > 0) {
                                    VerticalDivider(
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.height(36.dp)
                                    )
                                }
                                Row(
                                    modifier = if (needsScroll) {
                                        Modifier
                                            .weight(1f)
                                            .horizontalScroll(horizontalScrollState)
                                    } else {
                                        Modifier.weight(1f)
                                    },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    scrollableCols.forEachIndexed { idx, col ->
                                        Box(
                                            modifier = Modifier
                                                .width(scrollableWidths[idx])
                                                .padding(horizontal = 10.dp, vertical = 10.dp),
                                            contentAlignment = alignmentFor(col.textAlign)
                                        ) {
                                            col.cellContent(item)
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    }
                }
            }

            if (showTotalRow && sortedRows.isNotEmpty()) {
                item(key = "recap_table_total") {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("${tableTestTag}_total_row")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(frozenWidth)
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                contentAlignment = alignmentFor(frozenCol.textAlign)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = frozenCol.totalText.ifBlank { totalLabel },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!totalBadgeText.isNullOrBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50.dp))
                                                .background(MaterialTheme.extendedColors.warningContainer)
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = totalBadgeText,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.extendedColors.onWarningContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            if (scrollableCols.isNotEmpty()) {
                                if (needsScroll && horizontalScrollState.value > 0) {
                                    VerticalDivider(
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                                        modifier = Modifier.height(36.dp)
                                    )
                                }
                                Row(
                                    modifier = if (needsScroll) {
                                        Modifier
                                            .weight(1f)
                                            .horizontalScroll(horizontalScrollState)
                                    } else {
                                        Modifier.weight(1f)
                                    },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    scrollableCols.forEachIndexed { idx, col ->
                                        Box(
                                            modifier = Modifier
                                                .width(scrollableWidths[idx])
                                                .padding(horizontal = 10.dp, vertical = 12.dp),
                                            contentAlignment = alignmentFor(col.textAlign)
                                        ) {
                                            Text(
                                                text = col.totalText,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = col.textAlign
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (bottomContent != null) {
                item(key = "recap_table_bottom") {
                    Spacer(modifier = Modifier.height(16.dp))
                    bottomContent()
                }
            }
        }
    }
}

@Composable
private fun <T> RecapHeaderCell(
    column: RecapColumn<T>,
    width: Dp,
    isSorted: Boolean,
    sortAscending: Boolean,
    onClick: () -> Unit
) {
    val clickableMod = if (column.sortSelector != null) {
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .testTag("recap_sort_${column.id}")
    } else {
        Modifier
    }

    Row(
        modifier = Modifier
            .width(width)
            .heightIn(min = 48.dp)
            .then(clickableMod)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = when (column.textAlign) {
            TextAlign.End -> Arrangement.End
            TextAlign.Center -> Arrangement.Center
            else -> Arrangement.Start
        },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = column.title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = if (isSorted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = column.textAlign,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (column.sortSelector != null && isSorted) {
            Spacer(modifier = Modifier.width(3.dp))
            Icon(
                imageVector = if (sortAscending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                contentDescription = if (sortAscending) "Urut naik" else "Urut turun",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

private fun alignmentFor(textAlign: TextAlign): Alignment = when (textAlign) {
    TextAlign.End -> Alignment.CenterEnd
    TextAlign.Center -> Alignment.Center
    else -> Alignment.CenterStart
}

@Suppress("UNCHECKED_CAST")
private fun compareComparableNullable(a: Comparable<*>?, b: Comparable<*>?): Int {
    if (a == null && b == null) return 0
    if (a == null) return 1
    if (b == null) return -1
    return try {
        (a as Comparable<Any>).compareTo(b)
    } catch (_: ClassCastException) {
        a.toString().compareTo(b.toString(), ignoreCase = true)
    }
}
