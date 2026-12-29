package com.example.ui.screens

import android.app.Activity
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.R
import com.example.data.local.OutboxEntity
import com.example.data.model.SessionPayload
import com.example.data.model.UnitListItem
import com.example.ui.components.ErrorBanner
import com.example.ui.components.IconCircle
import com.example.ui.components.TerravePrimaryButton
import com.example.ui.components.TerraveStatusBarEffect
import com.example.ui.components.mapUnitTypeIcon
import com.example.ui.theme.ForestDeep
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.StatusPendingBg
import com.example.ui.theme.StatusPendingBorder
import com.example.ui.theme.StatusPendingFg
import com.example.ui.theme.StatusVerifiedFg
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssignmentsScreen(
    session: SessionPayload?,
    assignments: List<UnitListItem>,
    isLoading: Boolean,
    error: String?,
    isOnline: Boolean,
    isSyncing: Boolean,
    pendingSyncCount: Int,
    cachedUnitsCount: Int,
    cachedGardensCount: Int,
    outboxItems: List<OutboxEntity>,
    onSyncNow: () -> Unit,
    onOpenAssignment: (UnitListItem) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAccount: () -> Unit,
    onRefresh: () -> Unit
) {
    var showSyncSheet by remember { mutableStateOf(false) }

    // Keep device status bar icons crisp white on the solid forest-green header.
    TerraveStatusBarEffect(darkIcons = false)

    val directItemsTotal = remember(assignments) {
        assignments.sumOf { if (it.childType != null) it.childrenCount else it.gardensCount }
    }
    val cachedTotal = cachedUnitsCount + cachedGardensCount
    val roleLabel = remember(session?.role) {
        session?.role?.replace("-", " ")?.replaceFirstChar { it.uppercase() }.orEmpty()
    }
    val isManagerOrAdmin = session?.role == "admin" || session?.role == "manager"
    val firstName = remember(session?.user?.name) {
        session?.user?.name?.trim()?.split(Regex("\\s+"))?.firstOrNull().orEmpty()
    }
    val greeting = remember(firstName) {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val part = when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
        if (firstName.isNotBlank()) "$part, $firstName" else part
    }

    val showSkeleton = isLoading && assignments.isEmpty()
    val showHeaderSkeleton = isLoading && session == null
    val skeletonTransition = rememberInfiniteTransition(label = "home_skeleton")
    val skeletonAlpha by skeletonTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 780),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeleton_alpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Solid flat forest green header + status bar area (zero gradients)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(ForestDeep)
                .statusBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .padding(start = 20.dp, end = 14.dp, top = 14.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (showHeaderSkeleton) {
                            Box(
                                modifier = Modifier
                                    .width(120.dp)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.White.copy(alpha = 0.22f * skeletonAlpha))
                            )
                            Box(
                                modifier = Modifier
                                    .width(200.dp)
                                    .height(26.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White.copy(alpha = 0.30f * skeletonAlpha))
                            )
                            Box(
                                modifier = Modifier
                                    .width(86.dp)
                                    .height(18.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.18f * skeletonAlpha))
                            )
                        } else {
                            if (session != null) {
                                Text(
                                    text = session.organisation.name.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.9.sp
                                    ),
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = greeting,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (roleLabel.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.White.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = roleLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = Color.White.copy(alpha = 0.94f),
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                    AccountInitialsButton(
                        name = session?.user?.name,
                        onClick = onOpenAccount,
                        modifier = Modifier.testTag("assignments_account_button")
                    )
                }

                // Crisp white search bar trigger inside green header
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 6.dp)
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenSearch)
                        .testTag("assignments_search_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = stringResource(R.string.search_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Search areas, names, or codes",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Pure white dashboard body
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (error != null) {
                    item(key = "error_banner") {
                        ErrorBanner(message = error, onRetry = onRefresh)
                    }
                }

                // 2x2 Flat KPI Summary Grid
                item(key = "kpi_grid") {
                    val (connLabel, connDot) = when {
                        isSyncing -> "Syncing…" to StatusPendingFg
                        !isOnline -> "Offline" to StatusPendingFg
                        pendingSyncCount > 0 -> "$pendingSyncCount pending" to StatusPendingFg
                        else -> "Online" to StatusVerifiedFg
                    }
                    val connSub = when {
                        isSyncing -> "Uploading changes"
                        !isOnline -> if (pendingSyncCount > 0) "$pendingSyncCount queued to sync" else "Auto-retrying"
                        pendingSyncCount > 0 -> "Tap to sync now"
                        else -> "All synced"
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (showSkeleton) {
                                SkeletonKpiTile(alpha = skeletonAlpha, modifier = Modifier.weight(1f))
                                SkeletonKpiTile(alpha = skeletonAlpha, modifier = Modifier.weight(1f))
                            } else {
                                DashboardKpiTile(
                                    label = "Assigned areas",
                                    value = assignments.size.toString(),
                                    sublabel = if (assignments.size == 1) "Root unit" else "Root units",
                                    modifier = Modifier.weight(1f)
                                )
                                DashboardKpiTile(
                                    label = "Direct items",
                                    value = directItemsTotal.toString(),
                                    sublabel = "Across assignments",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (showHeaderSkeleton) {
                                SkeletonKpiTile(alpha = skeletonAlpha, modifier = Modifier.weight(1f))
                            } else {
                                DashboardKpiTile(
                                    label = "Saved offline",
                                    value = cachedTotal.toString(),
                                    sublabel = "$cachedUnitsCount units · $cachedGardensCount gardens",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            DashboardStatusTile(
                                label = "Connection",
                                status = connLabel,
                                sublabel = connSub,
                                dotColor = connDot,
                                onClick = { showSyncSheet = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("assignments_sync_status_bar")
                            )
                        }
                    }
                }

                // Quick attention row when queued offline changes exist
                if (pendingSyncCount > 0) {
                    item(key = "pending_attention") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = StatusPendingBg,
                            border = BorderStroke(1.dp, StatusPendingBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showSyncSheet = true }
                                .testTag("assignments_pending_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudUpload,
                                    contentDescription = null,
                                    tint = StatusPendingFg,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isOnline) {
                                        "$pendingSyncCount change(s) ready to sync"
                                    } else {
                                        "$pendingSyncCount change(s) saved locally — will sync automatically"
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = StatusPendingFg,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Open sync queue",
                                    tint = StatusPendingFg,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Assignments section header
                item(key = "assignments_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.assignments_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.testTag("assignments_refresh_button")
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Refresh assignments",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                if (assignments.isNotEmpty()) {
                    items(assignments, key = { it.id }) { item ->
                        UnitListCard(
                            item = item,
                            subtitle = buildChildSummary(item),
                            onClick = { onOpenAssignment(item) },
                            testTag = "assignment_card_${item.code}"
                        )
                    }
                } else if (isLoading) {
                    items(4, key = { "skeleton_$it" }) {
                        SkeletonAssignmentCard(alpha = skeletonAlpha)
                    }
                } else {
                    item {
                        EmptyAssignmentsCard(
                            isManagerOrAdmin = isManagerOrAdmin,
                            onBrowseSearch = onOpenSearch
                        )
                    }
                }
            }
        }
    }

    if (showSyncSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSyncSheet = false },
            containerColor = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Connection & sync", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = if (isOnline) {
                        "Connected to your server. Any queued changes upload automatically."
                    } else {
                        "Server unreachable right now. Checking automatically in the background and keeping your changes saved on this device."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (outboxItems.isEmpty()) {
                    Text(
                        text = "All changes are synced.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    outboxItems.forEachIndexed { idx, item ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = item.lastError ?: "Queued (${item.status})",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.lastError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                TerravePrimaryButton(
                    text = if (outboxItems.isEmpty()) "Check connection" else "Sync now",
                    loading = isSyncing,
                    onClick = {
                        onSyncNow()
                        showSyncSheet = false
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun DashboardKpiTile(
    label: String,
    value: String,
    sublabel: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = sublabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DashboardStatusTile(
    label: String,
    status: String,
    sublabel: String,
    dotColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .background(dotColor, CircleShape)
                )
                Text(
                    text = status,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = sublabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AccountInitialsButton(
    name: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val initials = remember(name) {
        name?.trim()
            ?.split(Regex("\\s+"))
            ?.filter { it.isNotBlank() }
            ?.take(2)
            ?.mapNotNull { it.firstOrNull()?.uppercaseChar() }
            ?.joinToString("")
            .orEmpty()
    }
    IconButton(onClick = onClick, modifier = modifier) {
        if (initials.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(Color.White.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initials,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
        } else {
            Icon(
                imageVector = Icons.Outlined.AccountCircle,
                contentDescription = stringResource(R.string.account_title),
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnitListCard(
    item: UnitListItem,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    val extraIdentifiers = remember(item.identifiers, item.code, item.displayTitle) {
        item.identifiers
            .filter { it.fieldName.isNotBlank() && it.value.isNotBlank() }
            .distinctBy { "${it.fieldName.trim().lowercase()}=${it.value.trim().lowercase()}" }
            .filterNot {
                it.value.equals(item.code, ignoreCase = true) ||
                    it.value.equals(item.displayTitle, ignoreCase = true)
            }
    }

    Surface(
        modifier = (if (testTag != null) modifier.testTag(testTag) else modifier)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                IconCircle(icon = mapUnitTypeIcon(item.unitType.icon))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = item.displayTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (item.code.isNotBlank()) {
                            Text(
                                text = item.code,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Open ${item.displayTitle}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.size(22.dp)
                )
            }

            if (extraIdentifiers.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 58.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    extraIdentifiers.forEach { identifier ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${identifier.fieldName}:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Text(
                                    text = identifier.value,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyAssignmentsCard(
    isManagerOrAdmin: Boolean,
    onBrowseSearch: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .background(MaterialTheme.colorScheme.background, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = if (isManagerOrAdmin) "Browse your organisation" else stringResource(R.string.assignments_empty_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (isManagerOrAdmin) {
                    "No specific roots are assigned. Search to open any unit in your organisation."
                } else {
                    stringResource(R.string.assignments_empty_body)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (isManagerOrAdmin) {
                Spacer(Modifier.height(4.dp))
                TerravePrimaryButton(
                    text = "Browse with Search",
                    leadingIcon = Icons.Outlined.Search,
                    onClick = onBrowseSearch,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

fun buildChildSummary(item: UnitListItem): String {
    val child = item.childType
    return if (child != null) {
        val label = if (item.childrenCount == 1) child.name else child.pluralName
        "${item.unitType.name} · ${item.childrenCount} $label"
    } else {
        val gLabel = if (item.gardensCount == 1) "garden" else "gardens"
        "${item.unitType.name} · ${item.gardensCount} $gLabel"
    }
}

@Composable
private fun SkeletonKpiTile(
    alpha: Float,
    modifier: Modifier = Modifier
) {
    val barColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = alpha)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(74.dp)
                    .height(10.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(barColor)
            )
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(barColor)
            )
            Box(
                modifier = Modifier
                    .width(92.dp)
                    .height(10.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(barColor)
            )
        }
    }
}

@Composable
private fun SkeletonAssignmentCard(alpha: Float) {
    val barColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = alpha)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(barColor)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(barColor)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.42f)
                        .height(11.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(barColor)
                )
            }
        }
    }
}

