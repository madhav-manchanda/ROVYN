package com.rovyn.car.ui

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
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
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
import com.rovyn.car.ui.theme.CarType
import com.rovyn.car.ui.theme.carPalette

data class CarNavItem(val label: String, val icon: ImageVector)

@Composable
fun CarCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = carPalette.surface,
    contentPadding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = carPalette
    val shape = RoundedCornerShape(16.dp)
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
    Column(modifier = interactive.padding(contentPadding), content = content)
}

@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    val p = carPalette
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text, style = CarType.label, color = p.textDim)
        trailing?.invoke()
    }
}

@Composable
fun LiveDot(color: Color = carPalette.olive, size: Dp = 7.dp) {
    val transition = rememberInfiniteTransition(label = "car-live-dot")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(1400), repeatMode = RepeatMode.Reverse),
        label = "car-live-alpha"
    )
    Box(modifier = Modifier.size(size).clip(CircleShape).background(color.copy(alpha = alpha)))
}

@Composable
fun StatusBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: Color = carPalette.olive,
    live: Boolean = false,
    container: Color = carPalette.recess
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
            LiveDot(tone)
        } else {
            Box(Modifier.size(6.dp).clip(CircleShape).background(tone))
        }
        Text(
            text,
            style = CarType.label.copy(fontSize = 11.sp),
            color = tone,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CarTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String = "Volvo XC60 · ROVYN-04",
    status: String? = "Normal",
    statusTone: Color = carPalette.olive,
    onSettings: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null
) {
    val p = carPalette
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = p.text)
            }
            Spacer(Modifier.width(4.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            if (onBack == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(com.rovyn.car.R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("ROVYN", style = CarType.label, color = p.sand)
                }
            }
            Text(title, style = CarType.title, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = CarType.bodySmall.copy(fontSize = 11.5.sp), color = p.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (status != null) {
            StatusBadge(status, tone = statusTone, live = status == "Live")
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
fun CarBottomNav(
    items: List<CarNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = carPalette
    Column(modifier = modifier.fillMaxWidth().background(p.surface)) {
        HorizontalDivider(color = p.divider)
        NavigationBar(containerColor = p.surface, tonalElevation = 0.dp) {
            items.forEachIndexed { index, item ->
                NavigationBarItem(
                    selected = index == selectedIndex,
                    onClick = { onSelect(index) },
                    icon = { Icon(item.icon, contentDescription = item.label, modifier = Modifier.size(22.dp)) },
                    label = { Text(item.label, style = CarType.label.copy(fontSize = 11.sp)) },
                    alwaysShowLabel = true,
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = p.sand,
                        selectedTextColor = p.sand,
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
fun CarMetric(
    label: String,
    value: String,
    unit: String = "",
    modifier: Modifier = Modifier,
    valueColor: Color = carPalette.text,
    icon: ImageVector? = null
) {
    val p = carPalette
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
            Text(
                label,
                style = CarType.label.copy(fontSize = 11.sp),
                color = p.textDim,
                maxLines = 1
            )
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = p.textDim, modifier = Modifier.size(14.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = CarType.mono, color = valueColor, maxLines = 1)
            if (unit.isNotBlank()) {
                Spacer(Modifier.width(4.dp))
                Text(unit, style = CarType.monoSmall.copy(fontSize = 11.sp), color = p.textDim)
            }
        }
    }
}

@Composable
fun DetailRow(
    label: String,
    value: String,
    note: String,
    modifier: Modifier = Modifier,
    valueColor: Color = carPalette.text,
    onClick: (() -> Unit)? = null
) {
    val p = carPalette
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 44.dp)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = CarType.label.copy(fontSize = 11.sp), color = p.textDim)
            Spacer(Modifier.height(2.dp))
            Text(note, style = CarType.bodySmall.copy(fontSize = 11.5.sp), color = p.textDim)
        }
        Spacer(Modifier.width(10.dp))
        Text(value, style = CarType.monoSmall, color = valueColor, textAlign = TextAlign.End)
        if (onClick != null) {
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = p.textDim, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun CarSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val p = carPalette
    val trackColor by animateColorAsState(if (checked) p.sand else p.recess, label = "car-track")
    val thumbOffset by animateDpAsState(if (checked) 22.dp else 2.dp, label = "car-thumb")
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
                .background(if (checked) p.onSand else p.elevated)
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
    val p = carPalette
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(p.recess),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = p.sand, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = CarType.bodySmall, color = p.text)
            Text(description, style = CarType.bodySmall.copy(fontSize = 11.5.sp), color = p.textDim)
        }
        Spacer(Modifier.width(12.dp))
        CarSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun PrimaryAction(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val p = carPalette
    val container by animateColorAsState(if (enabled) p.sand else p.recess, label = "car-primary")
    val content = if (enabled) p.onSand else p.textDim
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
        Text(text, style = CarType.title.copy(fontSize = 15.sp), color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SecondaryAction(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    val p = carPalette
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(p.elevated)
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
        Text(text, style = CarType.bodySmall, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun ChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = carPalette
    Text(
        text = label,
        style = CarType.bodySmall,
        color = if (selected) p.onSand else p.textDim,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) p.sand else p.surface)
            .border(1.dp, if (selected) p.sand else p.divider, RoundedCornerShape(999.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    )
}

@Composable
fun CarMap(
    modifier: Modifier = Modifier,
    latitude: Double? = null,
    longitude: Double? = null,
    emptyMessage: String = "Waiting for a location fix",
    routePoints: List<Pair<Double, Double>> = emptyList(),
    playbackIndex: Int = routePoints.lastIndex
) {
    OsmMap(modifier = modifier, latitude = latitude, longitude = longitude, emptyMessage = emptyMessage, routePoints = routePoints, playbackIndex = playbackIndex)
}

@Composable
fun OfflineBanner(onDismiss: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val p = carPalette
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(p.elevated)
            .border(1.dp, p.divider, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = p.warning, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("Showing cached data", style = CarType.bodySmall, color = p.text)
            Text("Showing locally recorded data. Check each item's timestamp for freshness.", style = CarType.bodySmall.copy(fontSize = 11.5.sp), color = p.textDim)
        }
        if (onDismiss != null) {
            IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.Check, contentDescription = "Dismiss offline notice", tint = p.textDim, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun EmptyState(
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = carPalette
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(52.dp).clip(CircleShape).background(p.recess),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = p.sand, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = CarType.title, color = p.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(message, style = CarType.bodySmall, color = p.textDim, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        SecondaryAction(text = actionLabel, onClick = onAction, icon = Icons.Outlined.Refresh)
    }
}

@Composable
fun ArrowText(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = carPalette
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = CarType.label, color = p.sand)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Outlined.ArrowForward, contentDescription = null, tint = p.sand, modifier = Modifier.size(14.dp))
    }
}
