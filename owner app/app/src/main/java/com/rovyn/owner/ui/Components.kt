package com.rovyn.owner.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rovyn.owner.ui.theme.RovynType
import com.rovyn.owner.ui.theme.rovynPalette

data class RovynNavItem(val label: String, val icon: ImageVector)

@Composable
fun RovynCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = rovynPalette.card,
    contentPadding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = rovynPalette
    val shape = RoundedCornerShape(22.dp)
    val base = modifier
        .fillMaxWidth()
        .clip(shape)
        .background(containerColor)
        .border(1.dp, p.divider, shape)
    val interactive = if (onClick != null) {
        base.clickable(role = Role.Button, onClick = onClick)
    } else {
        base
    }
    Column(
        modifier = interactive.padding(contentPadding),
        content = content
    )
}

@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    val p = rovynPalette
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text, style = RovynType.label, color = p.textDim)
        trailing?.invoke()
    }
}

@Composable
fun StatusPill(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = rovynPalette.recess,
    contentColor: Color = rovynPalette.text,
    leadingIcon: ImageVector? = null,
    live: Boolean = false
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(container)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (live) {
            LiveDot(contentColor)
        } else if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, tint = contentColor, modifier = Modifier.size(14.dp))
        }
        Text(
            text = text,
            style = RovynType.label,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun LiveDot(color: Color = rovynPalette.accent, size: Dp = 7.dp) {
    val transition = rememberInfiniteTransition(label = "live-dot")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(1400), repeatMode = RepeatMode.Reverse),
        label = "live-alpha"
    )
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha))
    )
}

@Composable
fun PrimaryAction(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val p = rovynPalette
    val container by animateColorAsState(
        targetValue = if (enabled) p.forest else p.recess,
        label = "primary-container"
    )
    val content = if (enabled) p.onForest else p.textDim
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(container)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = RovynType.title.copy(fontSize = 15.sp), color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SecondaryAction(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    val p = rovynPalette
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(p.card)
            .border(1.dp, p.divider, RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = p.text, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = RovynType.bodySmall, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun CommandButton(
    title: String,
    caption: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val p = rovynPalette
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(p.card)
            .border(1.dp, p.divider, RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 16.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(p.recess),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(title, style = RovynType.bodySmall.copy(fontSize = 14.sp), color = p.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(2.dp))
        Text(caption, style = RovynType.label.copy(fontSize = 12.sp), color = p.textDim, textAlign = TextAlign.Center)
    }
}

@Composable
fun MetricTile(
    label: String,
    value: String,
    unit: String,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    valueColor: Color = rovynPalette.text
) {
    val p = rovynPalette
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(p.recess)
            .padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = RovynType.label.copy(fontSize = 12.sp), color = p.textDim, maxLines = 1)
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = p.textDim, modifier = Modifier.size(14.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = RovynType.mono, color = valueColor, maxLines = 1)
            if (unit.isNotBlank()) {
                Spacer(Modifier.width(4.dp))
                Text(unit, style = RovynType.monoSmall.copy(fontSize = 12.sp), color = p.textDim)
            }
        }
    }
}

@Composable
fun InfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = rovynPalette.text,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null
) {
    val p = rovynPalette
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = p.textDim, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(label, style = RovynType.bodySmall, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(value, style = RovynType.monoSmall, color = valueColor, textAlign = TextAlign.End)
            if (onClick != null) {
                Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = p.olive, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun RovynSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val p = rovynPalette
    val trackColor by animateColorAsState(if (checked) p.accent else p.recess, label = "track")
    val thumbOffset by animateDpAsState(if (checked) 22.dp else 2.dp, label = "thumb")
    Box(
        modifier = modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(trackColor)
            .border(1.dp, p.divider, RoundedCornerShape(999.dp))
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .padding(start = thumbOffset)
                .size(22.dp)
                .clip(CircleShape)
                .background(p.cardHigh)
        )
    }
}

@Composable
fun ToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val p = rovynPalette
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(p.recess),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = RovynType.bodySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = p.text)
            Text(description, style = RovynType.bodySmall.copy(fontSize = 12.5.sp), color = p.textDim)
        }
        Spacer(Modifier.width(12.dp))
        RovynSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun TopBar(
    title: String,
    modifier: Modifier = Modifier,
    status: String? = null,
    onSettings: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    showBrand: Boolean = false
) {
    val p = rovynPalette
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = p.text)
            }
            Spacer(Modifier.width(4.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            if (showBrand) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(com.rovyn.owner.R.drawable.rovyn_mark_on_light), contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("ROVYN", style = RovynType.label, color = p.accent)
                }
            }
            Text(title, style = RovynType.title, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (status != null) {
            StatusPill(text = status)
            Spacer(Modifier.width(8.dp))
        }
        if (onSettings != null) {
            IconButton(onClick = onSettings, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Outlined.Settings, contentDescription = "Open settings", tint = p.textDim)
            }
        }
    }
}

@Composable
fun BottomNav(
    items: List<RovynNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = rovynPalette
    Column(modifier = modifier.fillMaxWidth().background(p.card)) {
        HorizontalDivider(color = p.divider)
        NavigationBar(containerColor = p.card, tonalElevation = 0.dp) {
            items.forEachIndexed { index, item ->
                NavigationBarItem(
                    selected = index == selectedIndex,
                    onClick = { onSelect(index) },
                    icon = { Icon(item.icon, contentDescription = item.label, modifier = Modifier.size(22.dp)) },
                    label = { Text(item.label, style = RovynType.label.copy(fontSize = 12.sp)) },
                    alwaysShowLabel = true,
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = p.accent,
                        selectedTextColor = p.accent,
                        indicatorColor = p.recess,
                        unselectedIconColor = p.textDim,
                        unselectedTextColor = p.textDim
                    )
                )
            }
        }
    }
}

@Composable
fun VehicleSilhouette(modifier: Modifier = Modifier) {
    val p = rovynPalette
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val ground = h * 0.80f
        drawOval(
            color = p.forest.copy(alpha = 0.10f),
            topLeft = Offset(w * 0.10f, ground - h * 0.02f),
            size = Size(w * 0.80f, h * 0.12f)
        )
        val body = Path().apply {
            moveTo(w * 0.08f, ground - h * 0.06f)
            lineTo(w * 0.12f, ground - h * 0.30f)
            cubicTo(w * 0.18f, ground - h * 0.38f, w * 0.26f, ground - h * 0.42f, w * 0.38f, ground - h * 0.45f)
            lineTo(w * 0.49f, ground - h * 0.60f)
            cubicTo(w * 0.58f, ground - h * 0.68f, w * 0.72f, ground - h * 0.66f, w * 0.80f, ground - h * 0.54f)
            lineTo(w * 0.87f, ground - h * 0.49f)
            cubicTo(w * 0.94f, ground - h * 0.45f, w * 0.96f, ground - h * 0.32f, w * 0.94f, ground - h * 0.18f)
            lineTo(w * 0.92f, ground - h * 0.06f)
            close()
        }
        drawPath(body, color = p.forest)
        val glass = Path().apply {
            moveTo(w * 0.37f, ground - h * 0.46f)
            lineTo(w * 0.49f, ground - h * 0.58f)
            cubicTo(w * 0.57f, ground - h * 0.64f, w * 0.68f, ground - h * 0.63f, w * 0.74f, ground - h * 0.54f)
            lineTo(w * 0.79f, ground - h * 0.48f)
            close()
        }
        drawPath(glass, color = p.card.copy(alpha = 0.88f))
        val wheelR = h * 0.12f
        val wheelY = ground - wheelR * 0.85f
        drawCircle(color = p.text, radius = wheelR, center = Offset(w * 0.28f, wheelY))
        drawCircle(color = p.card, radius = wheelR * 0.45f, center = Offset(w * 0.28f, wheelY))
        drawCircle(color = p.text, radius = wheelR, center = Offset(w * 0.76f, wheelY))
        drawCircle(color = p.card, radius = wheelR * 0.45f, center = Offset(w * 0.76f, wheelY))
        drawLine(
            color = p.olive.copy(alpha = 0.75f),
            start = Offset(w * 0.15f, ground - h * 0.26f),
            end = Offset(w * 0.88f, ground - h * 0.26f),
            strokeWidth = h * 0.012f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun StylizedMap(
    modifier: Modifier = Modifier,
    latitude: Double? = null,
    longitude: Double? = null,
    emptyMessage: String = "Waiting for a vehicle location"
) {
    OsmMap(
        modifier = modifier,
        latitude = latitude,
        longitude = longitude,
        emptyMessage = emptyMessage
    )
}

@Composable
fun MeterRing(
    progress: Float,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    ringColor: Color = rovynPalette.accent
) {
    val p = rovynPalette
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.085f
            drawArc(
                color = p.recess,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = ringColor,
                startAngle = 135f,
                sweepAngle = 270f * progress.coerceIn(0f, 1f),
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = RovynType.mono, color = p.text)
            Text(label, style = RovynType.label.copy(fontSize = 12.sp), color = p.textDim)
        }
    }
}

@Composable
fun BarChart(
    values: List<Float>,
    labels: List<String>,
    highlightIndex: Int,
    modifier: Modifier = Modifier
) {
    val p = rovynPalette
    Column(modifier = modifier) {
        Canvas(Modifier.fillMaxWidth().height(64.dp)) {
            if (values.isEmpty()) return@Canvas
            val maxValue = values.maxOrNull()?.takeIf { it > 0f } ?: 1f
            val gap = size.width / (values.size * 3.2f)
            val barWidth = (size.width - gap * (values.size - 1)) / values.size
            values.forEachIndexed { index, value ->
                val barHeight = (value / maxValue) * (size.height - 6f)
                val x = index * (barWidth + gap)
                drawRoundRect(
                    color = if (index == highlightIndex) p.accent else p.recess,
                    topLeft = Offset(x, size.height - barHeight),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth * 0.28f, barWidth * 0.28f)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.forEachIndexed { index, label ->
                Text(
                    label,
                    style = RovynType.label.copy(fontSize = 12.sp),
                    color = if (index == highlightIndex) p.accent else p.textDim
                )
            }
        }
    }
}

@Composable
fun Sparkline(
    values: List<Float>,
    modifier: Modifier = Modifier,
    lineColor: Color = rovynPalette.accent
) {
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val maxValue = values.maxOrNull() ?: 1f
        val minValue = values.minOrNull() ?: 0f
        val range = (maxValue - minValue).takeIf { it > 0f } ?: 1f
        val step = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = step * index
            val y = size.height - ((value - minValue) / range) * (size.height * 0.78f) - size.height * 0.11f
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = lineColor, style = Stroke(width = 3f, cap = StrokeCap.Round))
    }
}

@Composable
fun EmptyState(
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.Info
) {
    val p = rovynPalette
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(52.dp).clip(CircleShape).background(p.recess),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = RovynType.title, color = p.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(message, style = RovynType.bodySmall, color = p.textDim, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        SecondaryAction(text = actionLabel, onClick = onAction, icon = Icons.Outlined.Refresh)
    }
}

@Composable
fun LoadingState(message: String, modifier: Modifier = Modifier) {
    val p = rovynPalette
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 26.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = p.accent)
        Spacer(Modifier.width(12.dp))
        Text(message, style = RovynType.bodySmall, color = p.textDim)
    }
}

@Composable
fun ErrorState(
    title: String,
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = rovynPalette
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Outlined.Warning, contentDescription = null, tint = p.critical, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(10.dp))
        Text(title, style = RovynType.title, color = p.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(message, style = RovynType.bodySmall, color = p.textDim, textAlign = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        SecondaryAction(text = "Retry", onClick = onRetry, icon = Icons.Outlined.Refresh)
    }
}

@Composable
fun OfflineBanner(onDismiss: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val p = rovynPalette
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(p.recess)
            .border(1.dp, p.divider, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = p.critical, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("No vehicle connection", style = RovynType.bodySmall, color = p.text)
            Text("Showing the last saved vehicle data when available. Check the update time before relying on it.", style = RovynType.bodySmall.copy(fontSize = 12.5.sp), color = p.textDim)
        }
        if (onDismiss != null) {
            IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.Check, contentDescription = "Dismiss offline notice", tint = p.olive, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun AddActionRow(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = rovynPalette
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(p.recess)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Outlined.Add, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = RovynType.bodySmall, color = p.text)
    }
}

@Composable
fun ChevronRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val p = rovynPalette
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(p.recess),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = RovynType.bodySmall, color = p.text)
            Text(subtitle, style = RovynType.bodySmall.copy(fontSize = 12.5.sp), color = p.textDim)
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = p.olive, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun ArrowText(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = rovynPalette
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = RovynType.label, color = p.accent)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, tint = p.accent, modifier = Modifier.size(14.dp))
    }
}
