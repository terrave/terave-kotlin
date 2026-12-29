package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Park
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.DateUtils
import com.example.core.GeoMath
import com.example.data.model.GardenDto
import com.example.data.model.UnitDetail
import com.example.data.model.UnitIdentifier
import com.example.data.model.UnitListItem
import com.example.ui.UnitScreenState
import com.example.ui.components.CodePill
import com.example.ui.components.ErrorBanner
import com.example.ui.components.IconCircle
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusBadge
import com.example.ui.components.TerravePrimaryButton
import com.example.ui.components.TerraveStatusBarEffect
import com.example.ui.components.mapUnitTypeIcon
import com.example.ui.theme.ForestDeep
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnitDetailScreen(
    unitId: String,
    unitState: UnitScreenState,
    breadcrumb: List<UnitListItem>,
    pendingGardenToMap: GardenDto?,
    actionBusy: Boolean,
    actionError: String?,
    onBack: () -> Unit,
    onSelectBreadcrumb: (Int) -> Unit = {},
    onSelectTab: (Int) -> Unit = {},
    onOpenChild: (UnitListItem) -> Unit,
    onAddChild: (parentId: String, childTypeId: String) -> Unit,
    onEditProfile: (UnitDetail) -> Unit,
    onOpenGarden: (String) -> Unit,
    onCreateGarden: (unitId: String, code: String?, plantedAt: String?) -> Unit,
    onMapPendingGarden: (String) -> Unit,
    onDismissMapPrompt: () -> Unit,
    onOpenSearch: () -> Unit = {},
    onRetry: () -> Unit
) {
    TerraveStatusBarEffect(darkIcons = false)
    BackHandler { onBack() }

    val detail = unitState.detail
    val isLeaf = detail != null && detail.childType == null
    val listState = rememberLazyListState()
    var showAddGardenSheet by remember { mutableStateOf(false) }

    // Only show real identifiers (never dump profile templates here)
    val displayIdentifiers = remember(detail, breadcrumb) {
        if (detail == null) return@remember emptyList<UnitIdentifier>()
        val fromList = breadcrumb.lastOrNull { it.id == detail.id }?.identifiers.orEmpty()
        val fromFields = detail.templates.flatMap { it.fields }
            .filter { it.isIdentifier && !it.textValue.isNullOrBlank() }
            .map { UnitIdentifier(it.fieldName, it.textValue.orEmpty()) }
        val merged = (detail.identifiers + fromList + fromFields)
            .map { it.copy(fieldName = it.fieldName.trim(), value = it.value.trim()) }
            .filter { it.value.isNotBlank() }
            .distinctBy { it.value.lowercase() }
        val codeTrimmed = detail.code.trim()
        merged.filterNot { codeTrimmed.isNotEmpty() && it.value.equals(codeTrimmed, ignoreCase = true) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ForestDeep)
                    .statusBarsPadding(),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("unit_back_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = Color.White
                        )
                    }
                    Text(
                        text = detail?.unitType?.name ?: "Unit",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (detail != null) {
                        IconButton(
                            onClick = { onEditProfile(detail) },
                            modifier = Modifier.testTag("unit_edit_profile_button")
                        ) {
                            Icon(
                                Icons.Outlined.Edit,
                                contentDescription = stringResource(R.string.unit_edit_profile),
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (unitState.isLoading && detail == null) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else if (unitState.error != null && detail == null) {
                Column(modifier = Modifier.padding(20.dp)) {
                    ErrorBanner(message = unitState.error, onRetry = onRetry)
                }
            } else if (detail != null) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 16.dp,
                        bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Single updated unit summary card: core metadata + ID + where it belongs + identifiers
                    item(key = "header") {
                        SectionCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    IconCircle(
                                        icon = mapUnitTypeIcon(detail.unitType.icon),
                                        modifier = Modifier.size(50.dp)
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = detail.name,
                                            style = MaterialTheme.typography.headlineSmall.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = detail.unitType.name,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    UnitMetaRow(label = "ID") {
                                        CodePill(code = detail.code, emphasized = true)
                                    }

                                    if (detail.parent != null) {
                                        UnitMetaRow(label = "Belongs to") {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = detail.parent.name,
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontWeight = FontWeight.Medium
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                CodePill(code = detail.parent.code)
                                            }
                                        }
                                    }

                                    displayIdentifiers.forEach { identifier ->
                                        UnitMetaRow(label = identifier.fieldName.ifBlank { "Identifier" }) {
                                            Text(
                                                text = identifier.value,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = FontWeight.Medium
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                textAlign = TextAlign.End
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (unitState.error != null) {
                        item(key = "error") {
                            ErrorBanner(message = unitState.error, onRetry = onRetry)
                        }
                    }

                    // Children (or Gardens) header row right before the list
                    item(key = "collection_header") {
                        val sectionTitle = if (!isLeaf && detail.childType != null) {
                            detail.childType.pluralName
                        } else {
                            "Gardens"
                        }
                        val itemCount = if (!isLeaf && detail.childType != null) {
                            unitState.children.size
                        } else {
                            unitState.gardens.size
                        }
                        val addLabel = if (!isLeaf && detail.childType != null) {
                            "Add ${detail.childType.name}"
                        } else {
                            stringResource(R.string.unit_add_garden)
                        }
                        val addTag = if (!isLeaf && detail.childType != null) {
                            "unit_add_child_button"
                        } else {
                            "unit_add_garden_button"
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            ) {
                                Text(
                                    text = sectionTitle,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        text = itemCount.toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    if (!isLeaf && detail.childType != null) {
                                        onAddChild(detail.id, detail.childType.id)
                                    } else {
                                        showAddGardenSheet = true
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                elevation = ButtonDefaults.buttonElevation(
                                    defaultElevation = 0.dp,
                                    pressedElevation = 0.dp
                                ),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag(addTag)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = addLabel,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Children list (or Gardens list on leaf units)
                    if (!isLeaf && detail.childType != null) {
                        if (unitState.children.isEmpty()) {
                            item(key = "empty_children") {
                                EmptySublistCard(
                                    title = "No ${detail.childType.pluralName.lowercase()} yet",
                                    body = "Tap Add ${detail.childType.name} above to record the first entry under ${detail.name}."
                                )
                            }
                        } else {
                            items(unitState.children, key = { it.id }) { child ->
                                UnitListCard(
                                    item = child,
                                    subtitle = buildChildSummary(child),
                                    onClick = { onOpenChild(child) },
                                    testTag = "child_unit_${child.code}",
                                    showAllIdentifiers = true
                                )
                            }
                        }
                    } else {
                        if (unitState.gardens.isEmpty()) {
                            item(key = "empty_gardens") {
                                EmptySublistCard(
                                    title = "No gardens yet",
                                    body = "Tap Add garden above to add one for ${detail.name} and map its boundary."
                                )
                            }
                        } else {
                            items(unitState.gardens, key = { it.id }) { garden ->
                                GardenListCard(
                                    garden = garden,
                                    onClick = { onOpenGarden(garden.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddGardenSheet && detail != null) {
        AddGardenSheet(
            ownerName = detail.name,
            isBusy = actionBusy,
            error = actionError,
            onDismiss = { showAddGardenSheet = false },
            onSubmit = { code, plantedAt ->
                onCreateGarden(detail.id, code, plantedAt)
                showAddGardenSheet = false
            }
        )
    }

    if (pendingGardenToMap != null) {
        AlertDialog(
            onDismissRequest = onDismissMapPrompt,
            containerColor = MaterialTheme.colorScheme.surface,
            icon = {
                Icon(
                    Icons.Outlined.Map,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Map boundary now?") },
            text = {
                Text("${pendingGardenToMap.gardenCode} was created. Walk or draw the garden boundary now so it can be reviewed.")
            },
            confirmButton = {
                TerravePrimaryButton(
                    text = "Map boundary",
                    onClick = { onMapPendingGarden(pendingGardenToMap.id) },
                    modifier = Modifier.testTag("prompt_map_boundary_button")
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    val id = pendingGardenToMap.id
                    onDismissMapPrompt()
                    onOpenGarden(id)
                }) {
                    Text("Later")
                }
            }
        )
    }
}

@Composable
private fun UnitMetaRow(
    label: String,
    valueContent: @Composable () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp)
        )
        Box(modifier = Modifier.weight(1f, fill = false), contentAlignment = Alignment.CenterEnd) {
            valueContent()
        }
    }
}

@Composable
private fun GardenListCard(
    garden: GardenDto,
    onClick: () -> Unit
) {
    SectionCard(
        onClick = onClick,
        modifier = Modifier.testTag("garden_card_${garden.gardenCode}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconCircle(
                    icon = Icons.Outlined.Park,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = garden.gardenCode,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Planted ${DateUtils.shortDisplayDate(garden.plantedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Open ${garden.gardenCode}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusBadge(status = garden.status)
                garden.polygon?.let { poly ->
                    StatusBadge(status = poly.status, prefix = "Map")
                } ?: StatusBadge(status = "draft", prefix = "Unmapped")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = garden.polygon?.let { GeoMath.formatHectares(it.areaHectares) } ?: "No boundary yet",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${garden.plantedCountSummary} planted",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EmptySublistCard(title: String, body: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddGardenSheet(
    ownerName: String,
    isBusy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (code: String?, plantedAt: String?) -> Unit
) {
    var code by remember { mutableStateOf("") }
    var plantedAt by remember { mutableStateOf(DateUtils.todayIsoDate()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Add garden", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Under $ownerName. Leave garden code blank to auto-allocate one.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (error != null) ErrorBanner(message = error)
            OutlinedTextField(
                value = code,
                onValueChange = { code = it },
                label = { Text("Garden code (optional)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_garden_code_input")
            )
            OutlinedTextField(
                value = plantedAt,
                onValueChange = { plantedAt = it },
                label = { Text("Planted date (YYYY-MM-DD)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_garden_date_input")
            )
            TerravePrimaryButton(
                text = "Create garden",
                loading = isBusy,
                onClick = { onSubmit(code.ifBlank { null }, plantedAt.ifBlank { null }) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_garden_submit_button")
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}
