package com.scratch.pausa.core.design

import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.scratch.pausa.core.common.DurationFormatter
import com.scratch.pausa.domain.model.AppBlockConfig
import com.scratch.pausa.domain.model.ProtectionMode
import com.scratch.pausa.domain.model.ProtectionStatus
import com.scratch.pausa.domain.model.ProtectionStatusType

@Immutable
data class PausaNavDestination(
    val routeId: String,
    val label: String,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val selectedIcon: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PausaTopBar(
    title: String,
    onNavigateBack: (() -> Unit)? = null,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        navigationIcon = {
            if (onNavigateBack != null) {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        painter = painterResource(PausaIcons.ArrowBack),
                        contentDescription = "Navigate back"
                    )
                }
            }
        },
        actions = actions,
        expandedHeight = 52.dp,
        windowInsets = windowInsets,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            titleContentColor = MaterialTheme.colorScheme.onBackground,
            navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
            actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    )
}

@Composable
fun PausaNavigationBar(
    destinations: List<PausaNavDestination>,
    selectedIndexState: State<Int>,
    onSelect: (String) -> Unit
) {
    val reducedMotion = rememberReducedMotion()
    val indicatorMs = if (reducedMotion) 0 else PausaMotion.TAB_INDICATOR_MS
    val selectedIndex = selectedIndexState.value.coerceIn(0, (destinations.size - 1).coerceAtLeast(0))
    val pillColor = MaterialTheme.colorScheme.primaryContainer
    val indicatorPosition = remember { Animatable(selectedIndex.toFloat()) }
    val rowPaddingPx = with(LocalDensity.current) { 8.dp.toPx() }
    val pillWidthPx = with(LocalDensity.current) { 60.dp.toPx() }
    val pillHeightPx = with(LocalDensity.current) { 30.dp.toPx() }
    val itemHeightPx = with(LocalDensity.current) { 56.dp.toPx() }
    val pillOffsetYHolder = remember { FloatArray(1) { -1f } }

    LaunchedEffect(selectedIndex, indicatorMs) {
        if (indicatorMs == 0) {
            indicatorPosition.snapTo(selectedIndex.toFloat())
        } else {
            indicatorPosition.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = tween(durationMillis = indicatorMs, easing = PausaMotion.TabEasing)
            )
        }
    }

    val itemShape = remember { RoundedCornerShape(16.dp) }

    // Flat Row without Surface/elevation wrapper and ONE sliding pill drawn strictly in drawBehind.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
            )
            .height(64.dp)
            .drawBehind {
                if (destinations.isNotEmpty()) {
                    val slotWidth = (size.width - rowPaddingPx * 2f) / destinations.size
                    val centerX = rowPaddingPx + slotWidth * (indicatorPosition.value + 0.5f)
                    val topY = if (pillOffsetYHolder[0] >= 0f) {
                        ((size.height - itemHeightPx) * 0.5f) + pillOffsetYHolder[0]
                    } else {
                        (size.height - pillHeightPx) * 0.5f - 8.dp.toPx()
                    }
                    val radius = pillHeightPx * 0.5f
                    drawRoundRect(
                        color = pillColor,
                        topLeft = Offset(centerX - pillWidthPx * 0.5f, topY),
                        size = Size(pillWidthPx, pillHeightPx),
                        cornerRadius = CornerRadius(radius, radius)
                    )
                }
            }
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        destinations.forEachIndexed { index, dest ->
            val isSelected = index == selectedIndex
            val onItemClick = remember(onSelect, dest.routeId) {
                { onSelect(dest.routeId) }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp)
                    .clip(itemShape)
                    .semantics {
                        selected = isSelected
                    }
                    .clickable(role = Role.Tab, onClick = onItemClick),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
            ) {
                Box(
                    modifier = Modifier
                        .width(60.dp)
                        .height(30.dp)
                        .then(
                            if (index == 0) {
                                Modifier.onPlaced { coords ->
                                    pillOffsetYHolder[0] = coords.positionInParent().y
                                }
                            } else {
                                Modifier
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(if (isSelected) dest.selectedIcon else dest.icon),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                Text(
                    text = dest.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes leadingIcon: Int? = null
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        shape = RoundedCornerShape(24.dp),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 11.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    ) {
        if (leadingIcon != null) {
            Icon(
                painter = painterResource(leadingIcon),
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
fun SecondaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes leadingIcon: Int? = null
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp),
        shape = RoundedCornerShape(28.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        )
    ) {
        if (leadingIcon != null) {
            Icon(
                painter = painterResource(leadingIcon),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
fun FocusStatusCard(
    status: ProtectionStatus,
    onActionClick: (() -> Unit)? = null,
    actionLabel: String? = null,
    modifier: Modifier = Modifier
) {
    val containerColor: Color
    val contentColor: Color
    val iconRes: Int

    when (status.type) {
        ProtectionStatusType.READY -> {
            containerColor = MaterialTheme.colorScheme.surfaceContainer
            contentColor = MaterialTheme.colorScheme.onSurface
            iconRes = PausaIcons.Shield
        }
        ProtectionStatusType.ACTIVE -> {
            containerColor = MaterialTheme.colorScheme.primaryContainer
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            iconRes = PausaIcons.ShieldFilled
        }
        ProtectionStatusType.SESSION_COMPLETED -> {
            containerColor = MaterialTheme.colorScheme.primaryContainer
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            iconRes = PausaIcons.CheckCircle
        }
        ProtectionStatusType.PARTIALLY_AVAILABLE -> {
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            iconRes = PausaIcons.Info
        }
        ProtectionStatusType.PERMISSION_REQUIRED,
        ProtectionStatusType.SERVICE_UNAVAILABLE -> {
            containerColor = MaterialTheme.colorScheme.errorContainer
            contentColor = MaterialTheme.colorScheme.onErrorContainer
            iconRes = PausaIcons.Warning
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        contentColor = contentColor
    ) {
        Column(
            modifier = Modifier.padding(PausaSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(contentColor.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = contentColor
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = status.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = contentColor
                    )
                    Text(
                        text = status.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.85f)
                    )
                }
            }
            if (actionLabel != null && onActionClick != null) {
                TextButton(
                    onClick = onActionClick,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = contentColor
                    )
                }
            }
        }
    }
}

@Composable
fun SessionTimer(
    remainingMs: Long,
    modifier: Modifier = Modifier,
    availableWidthDp: Float? = null
) {
    val formatted = DurationFormatter.formatCountdown(remainingMs)
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)

    if (availableWidthDp != null) {
        SessionTimerText(
            formatted = formatted,
            availableWidthDp = availableWidthDp,
            fontScale = fontScale,
            modifier = modifier
        )
    } else {
        BoxWithConstraints(
            modifier = modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            SessionTimerText(
                formatted = formatted,
                availableWidthDp = maxWidth.value,
                fontScale = fontScale
            )
        }
    }
}

@Composable
private fun SessionTimerText(
    formatted: String,
    availableWidthDp: Float,
    fontScale: Float,
    modifier: Modifier = Modifier
) {
    val safeWidthDp = availableWidthDp.coerceAtLeast(80f)
    // Conservative tabular-digit glyph factor (DM Sans Medium + negative tracking)
    val charCount = formatted.length.coerceAtLeast(5)
    val glyphFactor = if (charCount <= 5) 0.56f else 0.59f
    val maxFitSp = (safeWidthDp / (charCount * glyphFactor * fontScale))
    val targetCapSp = when {
        charCount <= 5 -> 44f
        charCount <= 8 -> 33f
        charCount == 9 -> 28f
        else -> 24f
    }
    val fontSizeSp = minOf(targetCapSp, maxFitSp).coerceAtLeast(16f)
    val lineHeightSp = fontSizeSp * 1.08f
    val letterSpacingSp = if (charCount <= 5) -1.4f else -0.8f

    Text(
        text = formatted,
        modifier = modifier,
        style = PausaTimerTextStyle.copy(
            fontSize = fontSizeSp.sp,
            lineHeight = lineHeightSp.sp,
            letterSpacing = letterSpacingSp.sp
        ),
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip
    )
}

@Composable
fun FocusProgressIndicator(
    progress: Float,
    modifier: Modifier = Modifier
) {
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        strokeCap = StrokeCap.Round
    )
}

@Composable
fun AppIconImage(
    drawable: Drawable?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    imageBitmap: ImageBitmap? = null
) {
    val bitmap = imageBitmap ?: remember(drawable) {
        drawable?.let {
            runCatching { it.toBitmap(width = 128, height = 128).asImageBitmap() }.getOrNull()
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = modifier
                .clip(RoundedCornerShape(12.dp))
                .alpha(if (enabled) 1f else 0.45f)
        )
    } else {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(PausaIcons.Apps),
                contentDescription = contentDescription,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ProtectedAppItem(
    name: String,
    drawable: Drawable?,
    modifier: Modifier = Modifier,
    imageBitmap: ImageBitmap? = null
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AppIconImage(
            drawable = drawable,
            imageBitmap = imageBitmap,
            contentDescription = name,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun AppSelectionRow(
    appName: String,
    targetLabel: String,
    statusLabel: String,
    drawable: Drawable?,
    isInstalled: Boolean,
    isSelected: Boolean,
    isLocked: Boolean,
    statusIsPositive: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    imageBitmap: ImageBitmap? = null
) {
    val toggleEnabled = isInstalled && !isLocked
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clickable(enabled = toggleEnabled) { onToggle(!isSelected) }
            .padding(horizontal = PausaSpacing.screenHorizontal, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        AppIconImage(
            drawable = drawable,
            imageBitmap = imageBitmap,
            contentDescription = appName,
            enabled = isInstalled,
            modifier = Modifier.size(44.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = appName,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isInstalled) {
                    MaterialTheme.colorScheme.onBackground
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = targetLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            DetectionStatusIndicator(
                label = statusLabel,
                isPositive = statusIsPositive,
                isNeutral = !isInstalled
            )
        }
        Switch(
            checked = isSelected && isInstalled,
            onCheckedChange = onToggle,
            enabled = toggleEnabled
        )
    }
}

@Composable
fun DetectionStatusIndicator(
    label: String,
    isPositive: Boolean,
    isNeutral: Boolean = false,
    modifier: Modifier = Modifier
) {
    val dotColor = when {
        isNeutral -> MaterialTheme.colorScheme.outline
        isPositive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.secondary
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun PermissionStatusRow(
    title: String,
    purpose: String,
    dataAccessNote: String,
    statusLabel: String,
    isGranted: Boolean,
    isRequired: Boolean,
    actionLabel: String?,
    onActionClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = PausaSpacing.screenHorizontal, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (isGranted) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else if (isRequired) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(
                        when {
                            isGranted -> PausaIcons.CheckCircle
                            isRequired -> PausaIcons.Warning
                            else -> PausaIcons.Info
                        }
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = when {
                        isGranted -> MaterialTheme.colorScheme.onPrimaryContainer
                        isRequired -> MaterialTheme.colorScheme.onErrorContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = when {
                        isGranted -> MaterialTheme.colorScheme.primary
                        isRequired -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
        Text(
            text = purpose,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = dataAccessNote,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (actionLabel != null && onActionClick != null) {
            Spacer(modifier = Modifier.height(2.dp))
            SecondaryActionButton(
                text = actionLabel,
                onClick = onActionClick,
                leadingIcon = PausaIcons.OpenInNew
            )
        }
    }
}

@Composable
fun PausaGroupedCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = PausaSpacing.screenHorizontal),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
fun PausaTonalIconBadge(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.primary
) {
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = contentColor
        )
    }
}

@Composable
fun PausaSelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    heightDp: Int = 40,
    fillTextWidth: Boolean = false
) {
    val shape = remember(heightDp) { RoundedCornerShape((heightDp / 2).dp) }
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val baseModifier = modifier
        .height(heightDp.dp)
        .clip(shape)
        .background(bgColor)
        .then(
            if (selected) {
                Modifier
            } else {
                Modifier.border(width = 1.dp, color = borderColor, shape = shape)
            }
        )
        .clickable(onClick = onClick)
        .padding(horizontal = if (fillTextWidth) 8.dp else 16.dp)

    Box(
        modifier = baseModifier,
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun ProtectionModeSwitcher(
    selectedMode: ProtectionMode,
    enabled: Boolean,
    onSelect: (ProtectionMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val outerShape = remember { RoundedCornerShape(18.dp) }
    val innerShape = remember { RoundedCornerShape(14.dp) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(outerShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ProtectionMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            val bg = if (selected) {
                MaterialTheme.colorScheme.surfaceContainerLowest
            } else {
                Color.Transparent
            }
            val fg = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            val iconRes = when (mode) {
                ProtectionMode.NORMAL -> PausaIcons.Tune
                ProtectionMode.STRICT -> PausaIcons.ShieldLock
            }
            val onItemClick = remember(onSelect, mode) { { onSelect(mode) } }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .alpha(if (enabled || selected) 1f else 0.50f)
                    .clip(innerShape)
                    .background(bg)
                    .clickable(enabled = enabled, onClick = onItemClick)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (selected) MaterialTheme.colorScheme.primary else fg
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun AppBlockConfigSelector(
    selectedConfig: AppBlockConfig,
    feedLabel: String,
    reelsLabel: String,
    enabled: Boolean,
    onSelect: (AppBlockConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val chipShape = remember { RoundedCornerShape(14.dp) }
    val reelsLockedByFeed = selectedConfig.blockFeed
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val feedClick = remember(onSelect, selectedConfig) {
            { onSelect(AppBlockConfig.fromToggles(!selectedConfig.blockFeed, selectedConfig.blockReels)) }
        }
        val reelsClick = remember(onSelect, selectedConfig) {
            { onSelect(AppBlockConfig.fromToggles(false, !selectedConfig.blockReels)) }
        }
        AppBlockTogglePill(
            label = feedLabel,
            checked = selectedConfig.blockFeed,
            interactive = enabled,
            locked = false,
            enabled = enabled,
            shape = chipShape,
            onClick = feedClick,
            modifier = Modifier.weight(1f)
        )
        AppBlockTogglePill(
            label = reelsLabel,
            checked = selectedConfig.blockReels || reelsLockedByFeed,
            interactive = enabled && !reelsLockedByFeed,
            locked = reelsLockedByFeed,
            enabled = enabled,
            shape = chipShape,
            onClick = reelsClick,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun AppBlockTogglePill(
    label: String,
    checked: Boolean,
    interactive: Boolean,
    locked: Boolean,
    enabled: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .alpha(
                when {
                    !enabled -> 0.55f
                    locked -> 0.80f
                    else -> 1f
                }
            )
            .clip(shape)
            .background(
                if (checked) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                }
            )
            .clickable(enabled = interactive, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (checked) {
            Icon(
                painter = painterResource(
                    if (locked) PausaIcons.Lock else PausaIcons.CheckCircle
                ),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (checked) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SettingsItem(
    title: String,
    subtitle: String? = null,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    iconContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 66.dp)
            .clickable(enabled = enabled && onClick != null) { onClick?.invoke() }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .alpha(if (enabled) 1f else 0.50f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (icon != null) {
            PausaTonalIconBadge(
                icon = icon,
                containerColor = iconContainerColor,
                contentColor = iconTint
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (trailing != null) {
            trailing()
        } else if (onClick != null) {
            Icon(
                painter = painterResource(PausaIcons.ChevronRight),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SectionHeading(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = PausaSpacing.screenHorizontal,
                end = PausaSpacing.screenHorizontal,
                top = 20.dp,
                bottom = 6.dp
            )
            .semantics { heading() }
    )
}

@Composable
fun ConfirmationDialog(
    title: String,
    description: String,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    @DrawableRes icon: Int? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = icon?.let {
            {
                Icon(
                    painter = painterResource(it),
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(24.dp)
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(dismissLabel)
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge
    )
}

@Composable
fun SessionCompletionDialog(
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(PausaIcons.CheckCircle),
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        },
        title = {
            Text(
                text = "Session completed.",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Text(
                text = "You made time for what matters.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(24.dp)
            ) {
                Text("Done")
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge
    )
}
