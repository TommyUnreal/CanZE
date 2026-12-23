package lu.fisch.canze.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lu.fisch.canze.R
import lu.fisch.canze.ui.theme.CanzeTokens
import lu.fisch.canze.ui.theme.NumericStyles

enum class ConnectionState {
    CONNECTED,
    CONNECTING,
    DISCONNECTED
}

enum class SyncVisualState {
    IDLE,
    SYNCING,
    OK,
    OFFLINE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CanzeTopBar(
    title: String,
    subtitle: String? = null,
    btState: ConnectionState,
    btLabel: String,
    syncState: SyncVisualState = SyncVisualState.IDLE,
    compact: Boolean = false,
    centerContent: (@Composable () -> Unit)? = null,
    onBtClick: () -> Unit,
    onHelpClick: () -> Unit
) {
    val colors = CanzeTokens.colors
    val dotColor = when (btState) {
        ConnectionState.CONNECTED -> colors.ok
        ConnectionState.CONNECTING -> colors.warn
        ConnectionState.DISCONNECTED -> colors.critical
    }

    Column {
        if (compact) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = if (centerContent != null) Modifier else Modifier.weight(1f)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (centerContent == null && !subtitle.isNullOrBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (centerContent != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        centerContent()
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(6.dp))
                            .clickable(onClick = onBtClick)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = btLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    if (syncState != SyncVisualState.IDLE) {
                        val (icon, tint) = when (syncState) {
                            SyncVisualState.SYNCING -> Icons.Filled.Sync to colors.charge
                            SyncVisualState.OK -> Icons.Filled.CloudDone to colors.ok
                            SyncVisualState.OFFLINE -> Icons.Filled.CloudOff to colors.textMuted
                            SyncVisualState.IDLE -> Icons.Filled.CloudOff to colors.textMuted
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(onClick = onHelpClick, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                            contentDescription = stringResource(R.string.ui_help),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        } else {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = {
                    Column {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    Row(
                        modifier = Modifier.padding(end = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Compact BT status pill (Vgate iCar BT3.0)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(6.dp))
                                .clickable(onClick = onBtClick)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = btLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        // Optional sync badge
                        if (syncState != SyncVisualState.IDLE) {
                            val (icon, tint) = when (syncState) {
                                SyncVisualState.SYNCING -> Icons.Filled.Sync to colors.charge
                                SyncVisualState.OK -> Icons.Filled.CloudDone to colors.ok
                                SyncVisualState.OFFLINE -> Icons.Filled.CloudOff to colors.textMuted
                                SyncVisualState.IDLE -> Icons.Filled.CloudOff to colors.textMuted
                            }
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(onClick = onHelpClick, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                                contentDescription = stringResource(R.string.ui_help),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            )
        }
        HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
    }
}

data class SubtabIconItem(
    val labelRes: Int,
    val icon: ImageVector
)

/**
 * Ultra-compact single-row icon submenu bar for in-car screens.
 * Unselected tabs display only their icon; the active tab expands to show icon + short label.
 */
@Composable
fun SubtabIconBar(
    items: List<SubtabIconItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    inline: Boolean = false,
    showAllLabels: Boolean = inline
) {
    val colors = CanzeTokens.colors
    val rowModifier = if (inline) {
        modifier
            .height(34.dp)
            .horizontalScroll(rememberScrollState())
    } else {
        modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
            .padding(horizontal = 4.dp, vertical = 3.dp)
    }
    val horizontalArrangement = if (!inline && !showAllLabels) {
        Arrangement.SpaceEvenly
    } else {
        Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally)
    }
    Row(
        modifier = rowModifier,
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { idx, item ->
            val selected = idx == selectedIndex
            val label = stringResource(item.labelRes)
            if (showAllLabels) {
                Row(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .let { mod ->
                            if (selected) {
                                mod
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                            } else {
                                mod
                            }
                        }
                        .clickable { onSelect(idx) }
                        .padding(horizontal = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = label,
                        tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else if (selected) {
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                        .clickable { onSelect(idx) }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = label,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(width = 40.dp, height = 32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onSelect(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = label,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun CanzeCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    accentColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    fillHeight: Boolean = false,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = CanzeTokens.colors
    val shape = RoundedCornerShape(8.dp)
    val baseModifier = modifier
        .clip(shape)
        .background(MaterialTheme.colorScheme.surface)
        .border(1.dp, colors.borderSubtle, shape)
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }
        .let {
            if (fillHeight) {
                it.fillMaxHeight()
            } else if (accentColor != null) {
                it.height(IntrinsicSize.Min)
            } else {
                it
            }
        }

    Box(modifier = baseModifier) {
        if (accentColor != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .padding(vertical = 8.dp)
                    .width(3.dp)
                    .background(accentColor, RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp))
            )
        }
        Column(
            modifier = Modifier
                .let { if (fillHeight) it.fillMaxSize() else it.fillMaxWidth() }
                .padding(contentPadding),
            verticalArrangement = verticalArrangement,
            content = content
        )
    }
}

@Composable
fun MetricTile(
    label: String,
    value: String,
    unit: String = "",
    modifier: Modifier = Modifier,
    sublabel: String? = null,
    accentColor: Color? = null,
    compact: Boolean = false,
    fillHeight: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val labelStyle = if (compact) {
        MaterialTheme.typography.labelSmall.copy(
            fontSize = 9.5.sp,
            lineHeight = 12.sp,
            letterSpacing = 0.2.sp
        )
    } else {
        MaterialTheme.typography.labelSmall
    }
    val valueStyle = if (compact) {
        NumericStyles.TileValue.copy(
            fontSize = 20.sp,
            lineHeight = 24.sp
        )
    } else {
        NumericStyles.TileValue
    }
    val unitStyle = if (compact) {
        MaterialTheme.typography.labelSmall.copy(
            fontSize = 10.sp,
            letterSpacing = 0.sp
        )
    } else {
        MaterialTheme.typography.labelMedium
    }

    CanzeCard(
        modifier = modifier,
        onClick = onClick,
        accentColor = accentColor,
        contentPadding = if (compact) {
            PaddingValues(horizontal = 8.dp, vertical = 6.dp)
        } else {
            PaddingValues(horizontal = 12.dp, vertical = 10.dp)
        },
        fillHeight = fillHeight,
        verticalArrangement = if (fillHeight) Arrangement.Center else Arrangement.Top
    ) {
        Text(
            text = label.uppercase(),
            style = labelStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = valueStyle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alignByBaseline()
            )
            if (unit.isNotEmpty()) {
                Spacer(Modifier.width(if (compact) 2.dp else 4.dp))
                Text(
                    text = unit,
                    style = unitStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alignByBaseline()
                )
            }
        }
        if (!sublabel.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = sublabel,
                style = MaterialTheme.typography.labelSmall,
                color = CanzeTokens.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    topPadding: Dp = 0.dp
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = topPadding, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = CanzeTokens.colors.textMuted
            )
        }
    }
}

@Composable
fun StatusBadge(
    text: String,
    color: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = backgroundColor,
        shape = RoundedCornerShape(4.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1
        )
    }
}

@Composable
fun LinearGaugeBar(
    label: String,
    valueText: String,
    fraction: Float,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = valueText,
                style = NumericStyles.CompactValue,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(barColor)
            )
        }
    }
}

@Composable
fun BiDirectionalPowerBar(
    powerKw: Double,
    maxRegenKw: Double = 30.0,
    maxDriveKw: Double = 65.0,
    modifier: Modifier = Modifier
) {
    val colors = CanzeTokens.colors
    val isRegen = powerKw < -0.1
    val isDrive = powerKw > 0.1
    val regenFraction = if (isRegen) ((-powerKw) / maxRegenKw).toFloat().coerceIn(0f, 1f) else 0f
    val driveFraction = if (isDrive) (powerKw / maxDriveKw).toFloat().coerceIn(0f, 1f) else 0f

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.ui_power_regen),
                style = MaterialTheme.typography.labelSmall,
                color = if (isRegen) colors.ok else colors.textMuted
            )
            Text(
                text = String.format(java.util.Locale.US, "%+.1f kW", powerKw),
                style = NumericStyles.CompactValue,
                color = when {
                    isRegen -> colors.ok
                    isDrive -> colors.charge
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Text(
                text = stringResource(R.string.ui_power_drive),
                style = MaterialTheme.typography.labelSmall,
                color = if (isDrive) colors.charge else colors.textMuted
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left half: Regen grows right-to-left from center
            Box(modifier = Modifier.weight(1f).height(10.dp)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxWidth(regenFraction)
                        .height(10.dp)
                        .background(colors.ok)
                )
            }
            // Center tick
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(10.dp)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            )
            // Right half: Drive grows left-to-right from center
            Box(modifier = Modifier.weight(1f).height(10.dp)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxWidth(driveFraction)
                        .height(10.dp)
                        .background(colors.charge)
                )
            }
        }
    }
}

@Composable
fun KeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = NumericStyles.CompactValue,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End
        )
    }
}

/**
 * Resolves a numeric CAN enum field into its localized label from a string-array resource.
 */
fun formatEnumField(value: Double?, labels: Array<String>): String {
    if (value == null || value.isNaN() || !value.isFinite()) return "--"
    val idx = value.toInt()
    return if (idx in labels.indices && labels[idx].isNotBlank()) labels[idx] else idx.toString()
}
