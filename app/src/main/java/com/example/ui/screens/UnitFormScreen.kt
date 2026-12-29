package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PinDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.R
import com.example.core.GeoMath
import com.example.data.model.LocationValue
import com.example.data.model.ProfileTemplateDef
import com.example.data.model.SaveUnitRequest
import com.example.data.model.TemplateFieldDef
import com.example.ui.UnitFormState
import com.example.ui.components.CodePill
import com.example.ui.components.ErrorBanner
import com.example.ui.components.SectionCard
import com.example.ui.components.TerraveMapConfig
import com.example.ui.components.TerravePrimaryButton
import com.example.ui.components.TerraveStatusBarEffect
import com.example.ui.theme.ForestDeep
import com.example.ui.theme.JetBrainsMonoFontFamily
import androidx.compose.ui.graphics.Color
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private sealed interface UnitFormStep {
    val label: String

    data object Details : UnitFormStep {
        override val label: String = "Unit details"
    }

    data class Template(val def: ProfileTemplateDef) : UnitFormStep {
        override val label: String get() = def.name
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnitFormScreen(
    parentId: String?,
    unitTypeId: String,
    editingUnitId: String?,
    formState: UnitFormState,
    onBack: () -> Unit,
    onSubmit: (SaveUnitRequest) -> Unit
) {
    TerraveStatusBarEffect(darkIcons = false)
    val context = LocalContext.current
    val unitType = formState.unitType
    val isEdit = editingUnitId != null
    val hasAutoCode = !unitType?.codePrefix.isNullOrBlank()

    val sortedTemplates = remember(formState.templates) {
        formState.templates.sortedBy { it.sortOrder }
    }

    // Multi-step sequence:
    // - On create: Step 1 = Unit details (code preview / manual ID), then one step per template.
    // - On edit: jump straight to template steps when unit code is server-locked, else include Details.
    val steps = remember(sortedTemplates, isEdit, hasAutoCode) {
        buildList {
            val includeDetailsStep = !isEdit || !hasAutoCode || sortedTemplates.isEmpty()
            if (includeDetailsStep) add(UnitFormStep.Details)
            sortedTemplates.forEach { add(UnitFormStep.Template(it)) }
        }
    }

    var currentStepIndex by remember(editingUnitId, unitTypeId) { mutableIntStateOf(0) }
    val safeStepIndex = currentStepIndex.coerceIn(0, (steps.size - 1).coerceAtLeast(0))
    val currentStep = steps.getOrNull(safeStepIndex) ?: UnitFormStep.Details
    val isFirstStep = safeStepIndex == 0
    val isLastStep = safeStepIndex >= steps.lastIndex

    fun handleBack() {
        if (safeStepIndex > 0) {
            currentStepIndex = safeStepIndex - 1
        } else {
            onBack()
        }
    }

    BackHandler { handleBack() }

    var code by remember(formState.initialDetail?.id) {
        mutableStateOf(formState.initialDetail?.code.orEmpty())
    }
    var fallbackName by remember(formState.initialDetail?.id) {
        mutableStateOf(formState.initialDetail?.name.orEmpty())
    }
    val profileValues = remember(formState.initialDetail?.id) { mutableStateMapOf<String, String>() }
    val locationValues = remember(formState.initialDetail?.id) { mutableStateMapOf<String, LocationValue>() }
    val uploadUris = remember(formState.initialDetail?.id) { mutableStateMapOf<String, String>() }
    val uploadLabels = remember(formState.initialDetail?.id) { mutableStateMapOf<String, String>() }

    // Seed form state from initialDetail when editing
    LaunchedEffect(formState.initialDetail, formState.templates) {
        val existing = formState.initialDetail ?: return@LaunchedEffect
        code = existing.code
        fallbackName = existing.name
        existing.templates.flatMap { it.fields }.forEach { f ->
            when (f.fieldType) {
                "location" -> f.locationValue?.let { locationValues[f.id] = it }
                "image", "file" -> f.url?.let {
                    uploadUris[f.id] = it
                    uploadLabels[f.id] = it.substringAfterLast('/')
                }
                else -> f.textValue?.let { profileValues[f.id] = it }
            }
        }
    }

    // Auto-jump to the step containing the first server validation error
    LaunchedEffect(formState.fieldErrors, steps) {
        if (formState.fieldErrors.isEmpty()) return@LaunchedEffect
        val errorKeys = formState.fieldErrors.keys
        val targetIndex = steps.indexOfFirst { step ->
            when (step) {
                UnitFormStep.Details -> "code" in errorKeys
                is UnitFormStep.Template -> step.def.fields.any { it.id in errorKeys }
            }
        }
        if (targetIndex >= 0) {
            currentStepIndex = targetIndex
        }
    }

    val scrollState = rememberScrollState()
    LaunchedEffect(safeStepIndex) {
        scrollState.scrollTo(0)
    }

    // Active pickers
    var selectSheetField by remember { mutableStateOf<TemplateFieldDef?>(null) }
    var datePickerField by remember { mutableStateOf<TemplateFieldDef?>(null) }
    var pinAdjustField by remember { mutableStateOf<TemplateFieldDef?>(null) }
    var pendingMediaFieldId by remember { mutableStateOf<String?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingLocationFieldId by remember { mutableStateOf<String?>(null) }
    var showCameraRationale by remember { mutableStateOf(false) }
    var showLocationRationale by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val fieldId = pendingMediaFieldId
        val uri = pendingCameraUri
        if (ok && fieldId != null && uri != null) {
            uploadUris[fieldId] = uri.toString()
            uploadLabels[fieldId] = "field_photo_${System.currentTimeMillis() % 10000}.jpg"
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val fieldId = pendingMediaFieldId
        if (uri != null && fieldId != null) {
            uploadUris[fieldId] = uri.toString()
            uploadLabels[fieldId] = uri.lastPathSegment?.substringAfterLast('/') ?: "gallery_image.jpg"
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val fieldId = pendingMediaFieldId
        if (uri != null && fieldId != null) {
            uploadUris[fieldId] = uri.toString()
            uploadLabels[fieldId] = uri.lastPathSegment?.substringAfterLast('/') ?: "document.pdf"
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            launchCamera(context, onUriReady = { uri ->
                pendingCameraUri = uri
                cameraLauncher.launch(uri)
            })
        }
    }

    val locationPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val fieldId = pendingLocationFieldId
        if (granted && fieldId != null) {
            val captured = readLastKnownLocation(context)
            locationValues[fieldId] = captured ?: LocationValue(0.3476, 32.5825)
        }
    }

    fun countMissingRequiredForStep(step: UnitFormStep): Int {
        return when (step) {
            UnitFormStep.Details -> {
                var missing = 0
                if (!hasAutoCode && code.isBlank()) missing++
                if (sortedTemplates.isEmpty() && fallbackName.isBlank()) missing++
                missing
            }
            is UnitFormStep.Template -> {
                step.def.fields.count { field ->
                    val visible = field.dependsOnFieldId == null ||
                        profileValues[field.dependsOnFieldId] == field.dependsOnValue
                    if (!visible || !field.isRequired) {
                        false
                    } else {
                        when (field.fieldType) {
                            "location" -> !locationValues.containsKey(field.id)
                            "image", "file" -> uploadUris[field.id].isNullOrBlank() && uploadLabels[field.id].isNullOrBlank()
                            else -> profileValues[field.id].isNullOrBlank()
                        }
                    }
                }
            }
        }
    }

    val currentStepMissingCount by remember(currentStep, hasAutoCode, sortedTemplates) {
        derivedStateOf { countMissingRequiredForStep(currentStep) }
    }

    val isCurrentStepValid by remember(currentStepMissingCount) {
        derivedStateOf { currentStepMissingCount == 0 }
    }

    val isFormValid by remember(steps, hasAutoCode, sortedTemplates) {
        derivedStateOf { steps.all { countMissingRequiredForStep(it) == 0 } }
    }

    val title = if (isEdit) "Edit ${unitType?.name ?: "unit"}" else "Add ${unitType?.name ?: "unit"}"
    val subtitle = buildString {
        if (isEdit && hasAutoCode && code.isNotBlank()) {
            append(code)
        } else if (!formState.parentName.isNullOrBlank()) {
            append("Under ${formState.parentName}")
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
            ) {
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
                            .widthIn(max = 640.dp)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = ::handleBack,
                            modifier = Modifier.testTag("unit_form_back_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back),
                                tint = Color.White
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                title,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = if (isEdit && hasAutoCode) JetBrainsMonoFontFamily else MaterialTheme.typography.bodySmall.fontFamily
                                    ),
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Multi-step progress header (flat segmented bar, zero gradients)
                if (!formState.isLoading && steps.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 14.dp, top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Step ${safeStepIndex + 1} of ${steps.size}",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (currentStepMissingCount > 0) {
                                    "$currentStepMissingCount required left"
                                } else {
                                    "Ready"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Medium
                                ),
                                color = if (currentStepMissingCount > 0) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                        }

                        if (steps.size > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                steps.forEachIndexed { idx, _ ->
                                    val isDoneOrActive = idx <= safeStepIndex
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(
                                                if (isDoneOrActive) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.outlineVariant
                                                }
                                            )
                                    )
                                }
                            }
                        }

                        Text(
                            text = currentStep.label,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
        bottomBar = {
            if (!formState.isLoading) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    tonalElevation = 0.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!isFirstStep) {
                                OutlinedButton(
                                    onClick = { currentStepIndex = safeStepIndex - 1 },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("unit_form_prev_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.back),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            if (!isLastStep) {
                                TerravePrimaryButton(
                                    text = "Next",
                                    enabled = isCurrentStepValid && !formState.isLoading,
                                    onClick = { currentStepIndex = safeStepIndex + 1 },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("unit_form_next_button")
                                )
                            } else {
                                TerravePrimaryButton(
                                    text = if (isEdit) "Save changes" else "Create ${unitType?.name ?: "unit"}",
                                    enabled = isFormValid && !formState.isLoading,
                                    loading = formState.isSaving,
                                    onClick = {
                                        val identifierName = sortedTemplates.flatMap { it.fields }
                                            .firstOrNull { it.isIdentifier && !it.fieldName.endsWith("ID", ignoreCase = true) }
                                            ?.let { profileValues[it.id] }
                                            ?.takeIf { it.isNotBlank() }
                                        onSubmit(
                                            SaveUnitRequest(
                                                unitTypeId = if (isEdit) null else unitTypeId,
                                                parentId = if (isEdit) null else parentId,
                                                name = identifierName ?: fallbackName.ifBlank { code },
                                                code = if (hasAutoCode && !isEdit) null else code.trim().ifBlank { null },
                                                profile = profileValues.toMap(),
                                                locations = locationValues.toMap(),
                                                uploadLabels = uploadLabels.toMap(),
                                                uploadUris = uploadUris.toMap()
                                            )
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("unit_form_submit_button")
                                )
                            }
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
            if (formState.isLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 640.dp)
                        .verticalScroll(scrollState)
                        .imePadding()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (formState.error != null && formState.fieldErrors.isEmpty()) {
                        ErrorBanner(message = formState.error)
                    }

                    AnimatedContent(
                        targetState = currentStep,
                        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) },
                        label = "unit_form_step"
                    ) { step ->
                        when (step) {
                            UnitFormStep.Details -> {
                                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    if (hasAutoCode && !isEdit) {
                                        SectionCard {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(16.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .padding(end = 12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = "${unitType?.name ?: "Unit"} ID",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = "Allocated automatically when saved",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                CodePill(
                                                    code = unitType?.previewNextCode ?: "${unitType?.codePrefix}-AUTO",
                                                    emphasized = true
                                                )
                                            }
                                        }
                                    } else {
                                        OutlinedTextField(
                                            value = code,
                                            onValueChange = { code = it },
                                            label = { Text("${unitType?.name ?: "Unit"} ID *") },
                                            isError = formState.fieldErrors.containsKey("code"),
                                            supportingText = formState.fieldErrors["code"]?.let { e -> { Text(e) } },
                                            singleLine = true,
                                            enabled = !isEdit || !hasAutoCode,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("unit_form_code_input")
                                        )
                                    }

                                    if (sortedTemplates.isEmpty()) {
                                        OutlinedTextField(
                                            value = fallbackName,
                                            onValueChange = { fallbackName = it },
                                            label = { Text("${unitType?.name ?: "Unit"} name *") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else {
                                        Text(
                                            text = "Next, you'll complete ${sortedTemplates.size} ${if (sortedTemplates.size == 1) "section" else "sections"} of profile details.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            is UnitFormStep.Template -> {
                                val sortedFields = remember(step.def) {
                                    step.def.fields.sortedWith(
                                        compareByDescending<TemplateFieldDef> { it.isIdentifier }
                                            .thenBy { it.sortOrder }
                                    )
                                }
                                SectionCard {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        sortedFields.forEach { field ->
                                            val visible = field.dependsOnFieldId == null ||
                                                profileValues[field.dependsOnFieldId] == field.dependsOnValue
                                            AnimatedVisibility(visible = visible) {
                                                val label = if (field.isRequired) "${field.fieldName} *" else field.fieldName
                                                val err = formState.fieldErrors[field.id]
                                                when (field.fieldType) {
                                                    "text" -> OutlinedTextField(
                                                        value = profileValues[field.id].orEmpty(),
                                                        onValueChange = { profileValues[field.id] = it },
                                                        label = { Text(label) },
                                                        isError = err != null,
                                                        supportingText = err?.let { e -> { Text(e) } },
                                                        singleLine = true,
                                                        shape = RoundedCornerShape(14.dp),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .testTag("field_${field.fieldName.lowercase().replace(' ', '_')}")
                                                    )
                                                    "number" -> OutlinedTextField(
                                                        value = profileValues[field.id].orEmpty(),
                                                        onValueChange = { v ->
                                                            if (v.all { it.isDigit() || it == '.' }) profileValues[field.id] = v
                                                        },
                                                        label = { Text(label) },
                                                        isError = err != null,
                                                        supportingText = err?.let { e -> { Text(e) } },
                                                        singleLine = true,
                                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                        shape = RoundedCornerShape(14.dp),
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    "date" -> OutlinedTextField(
                                                        value = profileValues[field.id].orEmpty(),
                                                        onValueChange = {},
                                                        readOnly = true,
                                                        label = { Text(label) },
                                                        placeholder = { Text("YYYY-MM-DD") },
                                                        trailingIcon = {
                                                            IconButton(onClick = { datePickerField = field }) {
                                                                Icon(Icons.Outlined.CalendarToday, contentDescription = "Pick date")
                                                            }
                                                        },
                                                        isError = err != null,
                                                        supportingText = err?.let { e -> { Text(e) } },
                                                        shape = RoundedCornerShape(14.dp),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable { datePickerField = field }
                                                    )
                                                    "select" -> Box(modifier = Modifier.fillMaxWidth()) {
                                                        OutlinedTextField(
                                                            value = profileValues[field.id].orEmpty(),
                                                            onValueChange = {},
                                                            readOnly = true,
                                                            label = { Text(label) },
                                                            trailingIcon = {
                                                                Icon(Icons.Outlined.ExpandMore, contentDescription = "Select option")
                                                            },
                                                            isError = err != null,
                                                            supportingText = err?.let { e -> { Text(e) } },
                                                            shape = RoundedCornerShape(14.dp),
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                        Box(
                                                            modifier = Modifier
                                                                .matchParentSize()
                                                                .clip(RoundedCornerShape(14.dp))
                                                                .clickable { selectSheetField = field }
                                                        )
                                                    }
                                                    "boolean" -> Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                                        Switch(
                                                            checked = profileValues[field.id] == "true",
                                                            onCheckedChange = { checked ->
                                                                profileValues[field.id] = if (checked) "true" else "false"
                                                            },
                                                            modifier = Modifier.testTag("switch_${field.fieldName.lowercase().replace(' ', '_')}")
                                                        )
                                                    }
                                                    "image" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Text(label, style = MaterialTheme.typography.labelLarge)
                                                        val uri = uploadUris[field.id]
                                                        if (!uri.isNullOrBlank()) {
                                                            AsyncImage(
                                                                model = uri,
                                                                contentDescription = field.fieldName,
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .height(148.dp)
                                                                    .clip(RoundedCornerShape(12.dp))
                                                            )
                                                        }
                                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                            OutlinedButton(
                                                                onClick = {
                                                                    pendingMediaFieldId = field.id
                                                                    val granted = ContextCompat.checkSelfPermission(
                                                                        context, Manifest.permission.CAMERA
                                                                    ) == PackageManager.PERMISSION_GRANTED
                                                                    if (granted) {
                                                                        launchCamera(context) { u ->
                                                                            pendingCameraUri = u
                                                                            cameraLauncher.launch(u)
                                                                        }
                                                                    } else {
                                                                        showCameraRationale = true
                                                                    }
                                                                },
                                                                shape = RoundedCornerShape(12.dp),
                                                                modifier = Modifier
                                                                    .weight(1f)
                                                                    .height(48.dp)
                                                            ) {
                                                                Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                                                Spacer(Modifier.width(6.dp))
                                                                Text("Camera")
                                                            }
                                                            OutlinedButton(
                                                                onClick = {
                                                                    pendingMediaFieldId = field.id
                                                                    photoPickerLauncher.launch(
                                                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                                    )
                                                                },
                                                                shape = RoundedCornerShape(12.dp),
                                                                modifier = Modifier
                                                                    .weight(1f)
                                                                    .height(48.dp)
                                                            ) {
                                                                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                                                Spacer(Modifier.width(6.dp))
                                                                Text("Gallery")
                                                            }
                                                        }
                                                        if (err != null) Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                                    }
                                                    "file" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Text(label, style = MaterialTheme.typography.labelLarge)
                                                        OutlinedButton(
                                                            onClick = {
                                                                pendingMediaFieldId = field.id
                                                                filePickerLauncher.launch(arrayOf("*/*"))
                                                            },
                                                            shape = RoundedCornerShape(12.dp),
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .height(48.dp)
                                                        ) {
                                                            Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                                            Spacer(Modifier.width(6.dp))
                                                            Text(uploadLabels[field.id] ?: "Attach file")
                                                        }
                                                        if (err != null) Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                                    }
                                                    "location" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Text(label, style = MaterialTheme.typography.labelLarge)
                                                        val loc = locationValues[field.id]
                                                        if (loc != null) {
                                                            Surface(
                                                                shape = RoundedCornerShape(12.dp),
                                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .padding(12.dp),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                                ) {
                                                                    Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                                                    Text(
                                                                        text = GeoMath.formatCoords(loc.lat, loc.lng),
                                                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                            OutlinedButton(
                                                                onClick = {
                                                                    pendingLocationFieldId = field.id
                                                                    val granted = ContextCompat.checkSelfPermission(
                                                                        context, Manifest.permission.ACCESS_FINE_LOCATION
                                                                    ) == PackageManager.PERMISSION_GRANTED
                                                                    if (granted) {
                                                                        locationValues[field.id] = readLastKnownLocation(context)
                                                                            ?: LocationValue(0.3476, 32.5825)
                                                                    } else {
                                                                        showLocationRationale = true
                                                                    }
                                                                },
                                                                shape = RoundedCornerShape(12.dp),
                                                                modifier = Modifier
                                                                    .weight(1f)
                                                                    .height(48.dp)
                                                            ) {
                                                                Icon(Icons.Outlined.GpsFixed, contentDescription = null, modifier = Modifier.size(18.dp))
                                                                Spacer(Modifier.width(6.dp))
                                                                Text("Capture GPS")
                                                            }
                                                            OutlinedButton(
                                                                onClick = { pinAdjustField = field },
                                                                shape = RoundedCornerShape(12.dp),
                                                                modifier = Modifier
                                                                    .weight(1f)
                                                                    .height(48.dp)
                                                            ) {
                                                                Icon(Icons.Outlined.PinDrop, contentDescription = null, modifier = Modifier.size(18.dp))
                                                                Spacer(Modifier.width(6.dp))
                                                                Text("Adjust pin")
                                                            }
                                                        }
                                                        if (err != null) Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }

    // Select Bottom Sheet
    selectSheetField?.let { field ->
        ModalBottomSheet(
            onDismissRequest = { selectSheetField = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            ) {
                Text(
                    text = field.fieldName,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                field.fieldOptions.forEach { option ->
                    val isSelected = profileValues[field.id] == option
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                profileValues[field.id] = option
                                selectSheetField = null
                            }
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(option, style = MaterialTheme.typography.bodyLarge)
                        if (isSelected) {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }

    // Date Picker Dialog
    datePickerField?.let { field ->
        val pickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { datePickerField = null },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                        sdf.timeZone = TimeZone.getTimeZone("UTC")
                        profileValues[field.id] = sdf.format(Date(millis))
                    }
                    datePickerField = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { datePickerField = null }) { Text(stringResource(R.string.cancel)) }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    // Pin Adjust Modal on real interactive osmdroid Satellite MapView
    pinAdjustField?.let { field ->
        val initial = locationValues[field.id] ?: LocationValue(0.3476, 32.5825)
        var pin by remember { mutableStateOf(initial) }
        remember { TerraveMapConfig.ensureInitialized(context); true }
        AlertDialog(
            onDismissRequest = { pinAdjustField = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Adjust ${field.fieldName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Pan, zoom, or tap on the satellite map to place the pin.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .clip(RoundedCornerShape(14.dp)),
                        factory = { ctx ->
                            MapView(ctx).apply {
                                setTileSource(TerraveMapConfig.EsriSatelliteTileSource)
                                setMultiTouchControls(true)
                                controller.setZoom(17.5)
                                val start = GeoPoint(initial.lat, initial.lng)
                                controller.setCenter(start)
                                val marker = Marker(this).apply {
                                    position = start
                                    isDraggable = true
                                    setOnMarkerDragListener(object : Marker.OnMarkerDragListener {
                                        override fun onMarkerDrag(m: Marker?) {
                                            m?.position?.let { pin = LocationValue(it.latitude, it.longitude) }
                                        }
                                        override fun onMarkerDragEnd(m: Marker?) {
                                            m?.position?.let { pin = LocationValue(it.latitude, it.longitude) }
                                        }
                                        override fun onMarkerDragStart(m: Marker?) = Unit
                                    })
                                }
                                overlays.add(MapEventsOverlay(object : MapEventsReceiver {
                                    override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                                        if (p == null) return false
                                        marker.position = p
                                        pin = LocationValue(p.latitude, p.longitude)
                                        invalidate()
                                        return true
                                    }
                                    override fun longPressHelper(p: GeoPoint?): Boolean = false
                                }))
                                overlays.add(marker)
                            }
                        }
                    )
                    Text(
                        text = GeoMath.formatCoords(pin.lat, pin.lng),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    locationValues[field.id] = pin
                    pinAdjustField = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { pinAdjustField = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showCameraRationale) {
        AlertDialog(
            onDismissRequest = { showCameraRationale = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Camera access") },
            text = { Text(stringResource(R.string.permission_camera_rationale)) },
            confirmButton = {
                TextButton(onClick = {
                    showCameraRationale = false
                    cameraPermLauncher.launch(Manifest.permission.CAMERA)
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { showCameraRationale = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showLocationRationale) {
        AlertDialog(
            onDismissRequest = { showLocationRationale = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Location access") },
            text = { Text(stringResource(R.string.permission_location_rationale)) },
            confirmButton = {
                TextButton(onClick = {
                    showLocationRationale = false
                    locationPermLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { showLocationRationale = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

private fun launchCamera(context: Context, onUriReady: (Uri) -> Unit) {
    val dir = File(context.cacheDir, "photos").apply { mkdirs() }
    val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    onUriReady(uri)
}

@SuppressLint("MissingPermission")
private fun readLastKnownLocation(context: Context): LocationValue? {
    return runCatching {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        loc?.let { LocationValue(it.latitude, it.longitude) }
    }.getOrNull()
}
