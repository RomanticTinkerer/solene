package com.solene.app.ui.you

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.datastore.DISPLAY_NAME_MAX
import com.solene.app.data.datastore.capDisplayName
import com.solene.app.domain.model.BodyUnit
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.model.formatTemperatureNumber
import com.solene.app.text.resolve
import com.solene.app.data.healthconnect.HealthConnectAvailability
import com.solene.app.data.healthconnect.HealthVitals
import com.solene.app.data.healthconnect.formatMenstruationImportSummary
import com.solene.app.ui.components.SoleneButtonLarge
import com.solene.app.ui.components.SoleneButtonMedium
import com.solene.app.ui.components.SoleneButtonSmall
import com.solene.app.ui.components.SoleneWavyLoader
import com.solene.app.ui.partner.PartnerViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * "You" personal dashboard screen.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun YouScreen(
    onOpenLibrary: () -> Unit = {},
    onOpenPartner: () -> Unit = {},
    partnerMode: Boolean = false,
    viewModel: YouViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = viewModel.getPermissionContract(),
    ) { granted ->
        viewModel.onPermissionsResult(granted)
    }

    // The system photo picker needs no storage permission.
    val photoPicker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        uri?.let(viewModel::setProfilePhoto)
    }
    var editingProfile by rememberSaveable { mutableStateOf(false) }

    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(uiState.snackbarMessage, uiState.snackbarRes) {
        val message = uiState.snackbarRes?.let { context.resolve(it) } ?: uiState.snackbarMessage
        message?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Short)
            viewModel.clearSnackbar()
        }
    }

    if (uiState.isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SoleneWavyLoader()
        }
        return
    }

    if (uiState.showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = uiState.birthDate?.let {
                it.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }
        )
        DatePickerDialog(
            onDismissRequest = { viewModel.toggleDatePicker() },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val date = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            viewModel.updateBirthDate(date)
                        }
                    },
                    enabled = datePickerState.selectedDateMillis != null,
                ) { Text(stringResource(R.string.you_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.toggleDatePicker() }) { Text(stringResource(R.string.you_cancel)) }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (editingProfile) {
        ProfileEditorSheet(
            name = uiState.displayName,
            photo = uiState.profilePhoto,
            onPickPhoto = { photoPicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
            onRemovePhoto = viewModel::removeProfilePhoto,
            onSave = {
                viewModel.saveDisplayName(it)
                editingProfile = false
            },
            onDismiss = { editingProfile = false },
        )
    }

    uiState.menstruationImportPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissMenstruationImport() },
            title = { Text(stringResource(R.string.you_import_periods)) },
            text = { Text(formatMenstruationImportSummary(preview), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                if (preview.daysToImport.isNotEmpty()) {
                    TextButton(onClick = { viewModel.confirmMenstruationImport() }) {
                        Text(stringResource(R.string.you_import))
                    }
                } else {
                    TextButton(onClick = { viewModel.dismissMenstruationImport() }) {
                        Text(stringResource(R.string.you_ok))
                    }
                }
            },
            dismissButton = if (preview.daysToImport.isNotEmpty()) {
                {
                    TextButton(onClick = { viewModel.dismissMenstruationImport() }) {
                        Text(stringResource(R.string.you_cancel))
                    }
                }
            } else {
                null
            },
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ProfileHeader(
                name = uiState.displayName,
                photo = uiState.profilePhoto,
                onEdit = { editingProfile = true },
                averageCycleLength = if (partnerMode) "" else uiState.averageCycleLength,
                averagePeriodLength = if (partnerMode) "" else uiState.averagePeriodLength,
            )

            Spacer(modifier = Modifier.height(20.dp))

            HealthVitalsCard(
                availability = uiState.healthConnectAvailability,
                permissionsGranted = uiState.healthPermissionsGranted,
                basalTempPermissionGranted = uiState.basalTempPermissionGranted,
                vitals = uiState.healthVitals,
                temperatureUnit = uiState.temperatureUnit,
                isLoading = uiState.isLoadingHealth,
                isImportingPeriods = uiState.isImportingPeriods,
                error = uiState.healthError,
                showCycleActions = !partnerMode,
                onRequestPermissions = {
                    permissionLauncher.launch(viewModel.getRequiredPermissions())
                },
                onRequestBasalTempPermission = {
                    permissionLauncher.launch(viewModel.getBasalTemperaturePermission())
                },
                onImportPeriods = {
                    viewModel.startMenstruationImport { permissionLauncher.launch(it) }
                },
                onRefresh = { viewModel.refreshHealthData() },
            )

            Spacer(modifier = Modifier.height(16.dp))

            if (!partnerMode && (uiState.restingHeartRateTrend != null || uiState.temperatureTrend != null)) {
                CycleTrendsCard(
                    restingHeartRate = uiState.restingHeartRateTrend,
                    temperature = uiState.temperatureTrend,
                    temperatureUnit = uiState.temperatureUnit,
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            uiState.weightTrend?.let { weightTrend ->
                WeightCard(
                    trend = weightTrend,
                    showPregnancy = !partnerMode,
                    bodyUnit = uiState.bodyUnit,
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Health Library card in primaryContainer with springy press.
            val libraryShape = RoundedCornerShape(28.dp)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .springyClickable(shape = libraryShape, onClick = onOpenLibrary),
                shape = libraryShape,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    YouShapeIcon(
                        icon = Icons.AutoMirrored.Outlined.MenuBook,
                        shape = MaterialShapes.Clover4Leaf.toShape(),
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.you_library),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = stringResource(R.string.you_library_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Personal Info card
            val fieldShape = RoundedCornerShape(16.dp)
            SectionCard(
                title = stringResource(R.string.you_personal),
                icon = Icons.Outlined.Person,
                badgeShape = MaterialShapes.Cookie4Sided.toShape(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                badgeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                badgeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                if (uiState.bodyUnit == BodyUnit.IMPERIAL) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedTextField(
                            value = uiState.heightFeet,
                            onValueChange = viewModel::updateHeightFeet,
                            label = { Text(stringResource(R.string.you_feet)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = fieldShape,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        )
                        OutlinedTextField(
                            value = uiState.heightInches,
                            onValueChange = viewModel::updateHeightInches,
                            label = { Text(stringResource(R.string.you_inches)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = fieldShape,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = uiState.heightCm,
                        onValueChange = viewModel::updateHeight,
                        label = { Text(stringResource(R.string.you_height_cm)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = fieldShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = uiState.weightKg,
                    onValueChange = viewModel::updateWeight,
                    label = {
                        Text(
                            stringResource(
                                if (uiState.bodyUnit == BodyUnit.IMPERIAL) R.string.you_weight_lb else R.string.you_weight_kg,
                            ),
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = fieldShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = uiState.birthDate?.format(
                        DateTimeFormatter.ofPattern(stringResource(R.string.you_date_pattern)),
                    ) ?: "",
                    onValueChange = {},
                    label = { Text(stringResource(R.string.you_birth_date)) },
                    readOnly = true,
                    enabled = false,
                    shape = fieldShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { viewModel.toggleDatePicker() },
                    colors = OutlinedTextFieldDefaults.colors(
                        disabledTextColor = MaterialTheme.colorScheme.onSurface,
                        disabledBorderColor = MaterialTheme.colorScheme.outline,
                        disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = { viewModel.savePersonalInfo() },
                    shape = RoundedCornerShape(percent = 50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                    modifier = Modifier
                        .align(Alignment.End)
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.you_save))
                }
            }

            if (!partnerMode) {
                Spacer(modifier = Modifier.height(16.dp))

                // Cycle Preferences card
                SectionCard(
                    title = stringResource(R.string.you_cycle_prefs),
                    icon = Icons.Outlined.Loop,
                    badgeShape = MaterialShapes.Clover8Leaf.toShape(),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    badgeContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    badgeContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    OutlinedTextField(
                        value = uiState.averageCycleLength,
                        onValueChange = { viewModel.updateCycleLength(it) },
                        label = { Text(stringResource(R.string.you_avg_cycle)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = fieldShape,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = { Text(stringResource(R.string.you_avg_cycle_hint)) },
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = uiState.averagePeriodLength,
                        onValueChange = { viewModel.updatePeriodLength(it) },
                        label = { Text(stringResource(R.string.you_avg_period)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = fieldShape,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = { Text(stringResource(R.string.you_avg_period_hint)) },
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = { viewModel.saveCyclePreferences() },
                        shape = RoundedCornerShape(percent = 50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary,
                        ),
                        modifier = Modifier
                            .align(Alignment.End)
                            .heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.you_save))
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Partner Links card
            SectionCard(
                title = stringResource(R.string.you_partner_links),
                icon = Icons.Outlined.Link,
                badgeShape = MaterialShapes.Puffy.toShape(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface,
                badgeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                badgeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                val partner = hiltViewModel<PartnerViewModel>().uiState.collectAsStateWithLifecycle().value.settings
                Text(
                    text = when {
                        partner.paired -> stringResource(R.string.settings_partner_paired, partner.partnerLabel)
                        partnerMode -> stringResource(R.string.you_partner_receive)
                        else -> stringResource(R.string.you_partner_share)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
                SoleneButtonMedium(onClick = onOpenPartner, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.PeopleAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.you_partner_sharing))
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ProfileHeader(
    name: String?,
    photo: ImageBitmap?,
    onEdit: () -> Unit,
    averageCycleLength: String,
    averagePeriodLength: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .springyClickable(
                    shape = RoundedCornerShape(28.dp),
                    onClick = onEdit,
                    onClickLabel = stringResource(R.string.you_edit_profile),
                )
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box {
                ProfileAvatar(photo = photo, size = 100.dp)
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(32.dp),
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.padding(7.dp))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Names are capped at 40 chars and wrap, so a long one never clips.
            Text(
                text = name ?: stringResource(R.string.you_your_profile),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }

        val cycleText = averageCycleLength.takeIf { it.isNotBlank() }
        val periodText = averagePeriodLength.takeIf { it.isNotBlank() }
        val cycleSummary = if (cycleText == null) null else stringResource(R.string.you_cycle_pill, cycleText)
        val periodSummary = if (periodText == null) null else stringResource(R.string.you_period_pill, periodText)
        val pills = listOfNotNull(cycleSummary, periodSummary)
        if (pills.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pills.forEachIndexed { index, text ->
                    val container = if (index == 0) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    }
                    val content = if (index == 0) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    }
                    Surface(
                        shape = RoundedCornerShape(percent = 50),
                        color = container,
                    ) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelLarge,
                            color = content,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProfileAvatar(photo: ImageBitmap?, size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(MaterialShapes.Cookie9Sided.toShape())
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) {
            Image(
                bitmap = photo,
                contentDescription = stringResource(R.string.you_profile_photo),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = null,
                modifier = Modifier.size(size * 0.48f),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/** Photo changes apply right away. The name is saved with Save, so closing the sheet drops an unsaved edit. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ProfileEditorSheet(
    name: String?,
    photo: ImageBitmap?,
    onPickPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf(name.orEmpty()) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.you_your_profile),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(16.dp))
            ProfileAvatar(photo = photo, size = 120.dp)
            Spacer(modifier = Modifier.height(16.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SoleneButtonMedium(onClick = onPickPhoto) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(if (photo == null) R.string.you_choose_photo else R.string.you_change_photo))
                }
                if (photo != null) {
                    SoleneButtonSmall(onClick = onRemovePhoto) {
                        Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.you_remove_photo))
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = capDisplayName(it) },
                label = { Text(stringResource(R.string.you_your_name)) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                trailingIcon = if (draft.isNotEmpty()) {
                    {
                        IconButton(onClick = { draft = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.you_clear_name))
                        }
                    }
                } else {
                    null
                },
                supportingText = {
                    Text(
                        text = stringResource(R.string.you_name_count, draft.length, DISPLAY_NAME_MAX),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.End,
                    )
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onSave(draft) }),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(16.dp))
            SoleneButtonLarge(
                onClick = { onSave(draft) },
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(stringResource(R.string.you_save))
            }
        }
    }
}

// Health Vitals Card

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HealthVitalsCard(
    availability: HealthConnectAvailability,
    permissionsGranted: Boolean,
    basalTempPermissionGranted: Boolean,
    vitals: HealthVitals,
    temperatureUnit: TemperatureUnit,
    isLoading: Boolean,
    isImportingPeriods: Boolean,
    error: String?,
    showCycleActions: Boolean,
    onRequestPermissions: () -> Unit,
    onRequestBasalTempPermission: () -> Unit,
    onImportPeriods: () -> Unit,
    onRefresh: () -> Unit,
) {
    SectionCard(
        title = stringResource(R.string.you_vitals),
        icon = Icons.Outlined.MonitorHeart,
        badgeShape = MaterialShapes.Heart.toShape(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        badgeContainerColor = MaterialTheme.colorScheme.primaryContainer,
        badgeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(
            modifier = Modifier.animateContentSize(
                animationSpec = spring(
                    dampingRatio = 0.6f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
        ) {
            when {
                availability == HealthConnectAvailability.NOT_SUPPORTED -> {
                    EmptyHealthState(
                        icon = Icons.Outlined.PhonelinkOff,
                        message = stringResource(R.string.you_hc_unavailable),
                    )
                }
                availability == HealthConnectAvailability.NOT_INSTALLED -> {
                    EmptyHealthState(
                        icon = Icons.Outlined.DownloadForOffline,
                        message = stringResource(R.string.you_hc_install),
                    )
                }
                !permissionsGranted -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        YouShapeIcon(
                            icon = Icons.Outlined.HealthAndSafety,
                            shape = MaterialShapes.Clover4Leaf.toShape(),
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            size = 56.dp,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.you_hc_connect),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = onRequestPermissions,
                            shape = RoundedCornerShape(percent = 50),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.you_connect))
                        }
                    }
                }
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        SoleneWavyLoader()
                    }
                }
                error != null -> {
                    EmptyHealthState(
                        icon = Icons.Outlined.ErrorOutline,
                        message = error,
                    )
                }
                else -> {
                    HealthVitalsGrid(vitals = vitals, temperatureUnit = temperatureUnit, onRefresh = onRefresh)
                    if (showCycleActions && !basalTempPermissionGranted) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.you_prefill_temp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = onRequestBasalTempPermission,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.you_allow))
                            }
                        }
                    }
                }
            }
            if (showCycleActions && availability == HealthConnectAvailability.AVAILABLE && !isLoading) {
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.you_import_hc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onImportPeriods,
                        enabled = !isImportingPeriods,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(if (isImportingPeriods) R.string.you_reading else R.string.you_import))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HealthVitalsGrid(
    vitals: HealthVitals,
    temperatureUnit: TemperatureUnit,
    onRefresh: () -> Unit,
) {
    val hasAnyData = vitals.heartRate != null || vitals.oxygenSaturation != null ||
        vitals.bodyTemperature != null || vitals.stepsToday != null ||
        vitals.sleepDurationMinutes != null || vitals.respiratoryRate != null ||
        vitals.systolicBp != null || vitals.restingHeartRate != null

    if (!hasAnyData) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            YouShapeIcon(
                icon = Icons.Outlined.DataUsage,
                shape = MaterialShapes.Ghostish.toShape(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                size = 52.dp,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.you_no_health_data),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(12.dp))
            FilledTonalButton(
                onClick = onRefresh,
                shape = RoundedCornerShape(percent = 50),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.you_refresh))
            }
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VitalTile(
                icon = Icons.Outlined.FavoriteBorder,
                label = stringResource(R.string.you_heart_rate),
                value = vitals.heartRate?.let { "$it" },
                unit = stringResource(R.string.you_bpm),
                badgeShape = MaterialShapes.Heart.toShape(),
                badgeContainerColor = MaterialTheme.colorScheme.errorContainer,
                badgeContentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            VitalTile(
                icon = Icons.Outlined.Bloodtype,
                label = stringResource(R.string.you_spo2),
                value = vitals.oxygenSaturation?.let { "%.0f".format(it) },
                unit = stringResource(R.string.you_percent),
                badgeShape = MaterialShapes.Cookie4Sided.toShape(),
                badgeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                badgeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VitalTile(
                icon = Icons.Outlined.Thermostat,
                label = stringResource(R.string.you_body_temp),
                value = vitals.bodyTemperature?.let { formatTemperatureNumber(it, temperatureUnit) },
                unit = temperatureUnit.symbol,
                badgeShape = MaterialShapes.Sunny.toShape(),
                badgeContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                badgeContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f),
            )
            VitalTile(
                icon = Icons.Outlined.Air,
                label = stringResource(R.string.you_resp_rate),
                value = vitals.respiratoryRate?.let { "%.0f".format(it) },
                unit = "/min",
                badgeShape = MaterialShapes.Clover4Leaf.toShape(),
                badgeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                badgeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VitalTile(
                icon = Icons.Outlined.Speed,
                label = stringResource(R.string.you_blood_pressure),
                value = if (vitals.systolicBp != null && vitals.diastolicBp != null) {
                    "%.0f/%.0f".format(vitals.systolicBp, vitals.diastolicBp)
                } else null,
                unit = stringResource(R.string.you_mmhg),
                badgeShape = MaterialShapes.Burst.toShape(),
                badgeContainerColor = MaterialTheme.colorScheme.errorContainer,
                badgeContentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            VitalTile(
                icon = Icons.Outlined.MonitorHeart,
                label = stringResource(R.string.you_resting_hr),
                value = vitals.restingHeartRate?.let { "$it" },
                unit = stringResource(R.string.you_bpm),
                badgeShape = MaterialShapes.Cookie6Sided.toShape(),
                badgeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                badgeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VitalTile(
                icon = Icons.AutoMirrored.Outlined.DirectionsWalk,
                label = stringResource(R.string.you_steps),
                value = vitals.stepsToday?.let { "%,d".format(it) },
                unit = "",
                badgeShape = MaterialShapes.VerySunny.toShape(),
                badgeContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                badgeContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f),
            )
            val sleepMinutes = vitals.sleepDurationMinutes
            VitalTile(
                icon = Icons.Outlined.Bedtime,
                label = stringResource(R.string.you_sleep),
                value = if (sleepMinutes == null) {
                    null
                } else {
                    stringResource(R.string.you_sleep_value, sleepMinutes / 60, sleepMinutes % 60)
                },
                unit = "",
                badgeShape = MaterialShapes.Flower.toShape(),
                badgeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                badgeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val syncedAt = vitals.heartRateTimestamp?.atZone(ZoneId.systemDefault())
                ?.format(DateTimeFormatter.ofPattern(stringResource(R.string.you_time_pattern)))
            Text(
                text = if (syncedAt == null) {
                    stringResource(R.string.you_tap_refresh)
                } else {
                    stringResource(R.string.you_last_synced, syncedAt)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )

            IconButton(
                onClick = onRefresh,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    Icons.Outlined.Refresh,
                    contentDescription = stringResource(R.string.you_refresh),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun VitalTile(
    icon: ImageVector,
    label: String,
    value: String?,
    unit: String,
    badgeShape: Shape,
    badgeContainerColor: Color,
    badgeContentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                YouShapeIcon(
                    icon = icon,
                    shape = badgeShape,
                    containerColor = badgeContainerColor,
                    contentColor = badgeContentColor,
                    size = 28.dp,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            if (value != null) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (unit.isNotEmpty()) {
                        Text(
                            text = unit,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.you_dash),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                )
            }
        }
    }
}

@Composable
private fun EmptyHealthState(
    icon: ImageVector,
    message: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

// Shared Section Card

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SectionCard(
    title: String,
    icon: ImageVector,
    badgeShape: Shape = MaterialShapes.Cookie4Sided.toShape(),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    badgeContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    badgeContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                YouShapeIcon(
                    icon = icon,
                    shape = badgeShape,
                    containerColor = badgeContainerColor,
                    contentColor = badgeContentColor,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            content()
        }
    }
}
