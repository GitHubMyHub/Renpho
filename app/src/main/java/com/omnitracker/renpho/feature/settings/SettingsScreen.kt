package com.omnitracker.renpho.feature.settings

import android.Manifest
import androidx.compose.material.icons.filled.FileDownload
import com.omnitracker.renpho.feature.importdata.PendingImport
import java.io.File
import android.app.Activity
import android.content.IntentSender
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material3.CircularProgressIndicator
import com.omnitracker.renpho.background.CompanionLink
import org.koin.compose.koinInject
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.core.content.ContextCompat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnitracker.renpho.R
import com.omnitracker.renpho.core.presentation.ObserveAsEvents
import com.omnitracker.renpho.domain.model.HeightUnit
import com.omnitracker.renpho.domain.model.Sex
import com.omnitracker.renpho.domain.model.WeightUnit
import com.omnitracker.renpho.ui.theme.RenphoTheme
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun SettingsRoot(
    onEditProfile: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val exportTitle = stringResource(R.string.settings_export_chooser)
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    fun notificationsEnabled() = NotificationManagerCompat.from(context).areNotificationsEnabled()

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { viewModel.onAction(SettingsAction.OnNotificationStatus(notificationsEnabled())) }

    val companionLink: CompanionLink = koinInject()
    val pendingImport: PendingImport = koinInject()
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching {
            val dir = File(context.filesDir, "imports").apply { mkdirs() }
            val target = File(dir, "import-${System.currentTimeMillis()}.csv")
            context.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
            pendingImport.offer(target.absolutePath)
        }
    }
    val linkLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        // Success is reported by CompanionLink.LinkCallback.onLinked
        if (result.resultCode != Activity.RESULT_OK) viewModel.onAction(SettingsAction.OnCompanionLinkResult(false))
    }

    // Re-check when coming back from the system settings
    LifecycleResumeEffect(Unit) {
        viewModel.onAction(SettingsAction.OnNotificationStatus(notificationsEnabled()))
        onPauseOrDispose { }
    }

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            SettingsEvent.NavigateToEditProfile -> onEditProfile()
            SettingsEvent.RequestNotificationPermission -> {
                val needsRequest = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                if (needsRequest) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else viewModel.onAction(SettingsAction.OnNotificationStatus(notificationsEnabled()))
            }
            is SettingsEvent.RequestCompanionLink -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                companionLink.requestLink(event.address, object : CompanionLink.LinkCallback {
                    override fun onPending(intentSender: IntentSender) =
                        linkLauncher.launch(IntentSenderRequest.Builder(intentSender).build())

                    override fun onLinked() = viewModel.onAction(SettingsAction.OnCompanionLinkResult(true))
                    override fun onFailed(reason: String?) =
                        viewModel.onAction(SettingsAction.OnCompanionLinkResult(false))
                })
            }
            SettingsEvent.OpenNotificationSettings -> {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                } else {
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                }
                context.startActivity(intent)
            }
            is SettingsEvent.ShareCsv -> {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_SUBJECT, "measurements.csv")
                    putExtra(Intent.EXTRA_TEXT, event.csv)
                }
                context.startActivity(Intent.createChooser(send, exportTitle))
            }
        }
    }
    SettingsScreen(
        state = state,
        appVersion = version,
        onAction = { action ->
            if (action == SettingsAction.OnImportClick) {
                importPicker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream"))
            } else {
                viewModel.onAction(action)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsState,
    appVersion: String,
    onAction: (SettingsAction) -> Unit,
) {
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.settings_title)) }) }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionTitle(stringResource(R.string.settings_profile))
            Card(Modifier.fillMaxWidth()) {
                val p = state.profile
                SettingsRow(
                    icon = Icons.Filled.Person,
                    title = p?.name?.ifBlank { null } ?: stringResource(R.string.settings_profile),
                    subtitle = p?.let {
                        listOf(
                            stringResource(if (it.sex == Sex.MALE) R.string.sex_male else R.string.sex_female),
                            stringResource(R.string.profile_age, it.age),
                            it.height,
                        ).joinToString(" · ")
                    },
                    onClick = { onAction(SettingsAction.OnEditProfileClick) },
                    showChevron = true,
                )
                HorizontalDivider()
                SettingsRow(
                    icon = Icons.Filled.Flag,
                    title = stringResource(R.string.settings_goal),
                    subtitle = state.goalText ?: stringResource(R.string.settings_goal_none),
                    onClick = { onAction(SettingsAction.OnGoalClick) },
                    showChevron = true,
                )
            }

            SectionTitle(stringResource(R.string.settings_units))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.settings_weight_unit), style = MaterialTheme.typography.labelLarge)
                    val weightOptions = listOf(
                        WeightUnit.KG to R.string.unit_kg,
                        WeightUnit.LB to R.string.unit_lb,
                        WeightUnit.ST to R.string.unit_st,
                    )
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        weightOptions.forEachIndexed { i, (unit, label) ->
                            SegmentedButton(
                                selected = state.weightUnit == unit,
                                onClick = { onAction(SettingsAction.OnWeightUnitSelect(unit)) },
                                shape = SegmentedButtonDefaults.itemShape(i, weightOptions.size),
                            ) { Text(stringResource(label)) }
                        }
                    }
                    Text(stringResource(R.string.settings_height_unit), style = MaterialTheme.typography.labelLarge)
                    val heightOptions = listOf(HeightUnit.CM to R.string.unit_cm, HeightUnit.FT_IN to R.string.unit_ft_in)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        heightOptions.forEachIndexed { i, (unit, label) ->
                            SegmentedButton(
                                selected = state.heightUnit == unit,
                                onClick = { onAction(SettingsAction.OnHeightUnitSelect(unit)) },
                                shape = SegmentedButtonDefaults.itemShape(i, heightOptions.size),
                            ) { Text(stringResource(label)) }
                        }
                    }
                }
            }

            SectionTitle(stringResource(R.string.settings_scale))
            Card(Modifier.fillMaxWidth()) {
                if (state.pairedScaleName != null) {
                    Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.MonitorWeight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.size(16.dp))
                        Text(state.pairedScaleName, modifier = Modifier.weight(1f).padding(vertical = 16.dp))
                        TextButton(onClick = { onAction(SettingsAction.OnForgetScaleClick) }) {
                            Text(stringResource(R.string.settings_forget_scale))
                        }
                    }
                } else {
                    Text(
                        stringResource(R.string.settings_scale_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            SectionTitle(stringResource(R.string.settings_auto))
            Card(Modifier.fillMaxWidth()) {
                val hasScale = state.pairedScaleName != null
                SwitchRow(
                    title = stringResource(R.string.settings_auto_in_app),
                    description = stringResource(
                        if (hasScale) R.string.settings_auto_in_app_desc else R.string.settings_auto_needs_scale,
                    ),
                    checked = state.autoMeasureInApp,
                    enabled = true,
                    onCheckedChange = { onAction(SettingsAction.OnAutoInAppToggle(it)) },
                )
                HorizontalDivider()
                SwitchRow(
                    title = stringResource(R.string.settings_background),
                    description = stringResource(
                        when {
                            !state.backgroundSupported -> R.string.settings_background_unsupported
                            !hasScale -> R.string.settings_auto_needs_scale
                            else -> R.string.settings_background_desc
                        },
                    ),
                    checked = state.backgroundMeasure,
                    enabled = state.backgroundSupported && hasScale,
                    onCheckedChange = { onAction(SettingsAction.OnBackgroundToggle(it)) },
                )
                state.companionStatus?.let { status ->
                    CompanionRow(status, onLinkClick = { onAction(SettingsAction.OnLinkScaleClick) })
                }
                if (state.notificationsBlocked) {
                    Row(
                        Modifier.padding(start = 16.dp, end = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.NotificationsOff, contentDescription = null,
                            tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            stringResource(R.string.settings_notifications_blocked),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onAction(SettingsAction.OnAllowNotificationsClick) }) {
                            Text(stringResource(R.string.settings_notifications_allow))
                        }
                    }
                }
            }

            SectionTitle(stringResource(R.string.settings_data))
            Card(Modifier.fillMaxWidth()) {
                SettingsRow(
                    icon = Icons.Filled.FileDownload,
                    title = stringResource(R.string.settings_import),
                    subtitle = stringResource(R.string.settings_import_desc),
                    onClick = { onAction(SettingsAction.OnImportClick) },
                )
                HorizontalDivider()
                SettingsRow(
                    icon = Icons.Filled.IosShare,
                    title = stringResource(R.string.settings_export),
                    subtitle = null,
                    enabled = state.measurementCount > 0,
                    onClick = { onAction(SettingsAction.OnExportClick) },
                )
                HorizontalDivider()
                SettingsRow(
                    icon = Icons.Filled.DeleteForever,
                    title = stringResource(R.string.settings_delete_all),
                    subtitle = null,
                    enabled = state.measurementCount > 0,
                    onClick = { onAction(SettingsAction.OnDeleteAllClick) },
                )
            }

            SectionTitle(stringResource(R.string.settings_about))
            Text(
                stringResource(R.string.settings_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (appVersion.isNotEmpty()) {
                Text(
                    stringResource(R.string.settings_version, appVersion),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    state.goalDialog?.let { dialog ->
        AlertDialog(
            onDismissRequest = { onAction(SettingsAction.OnGoalDismiss) },
            title = { Text(stringResource(R.string.settings_goal)) },
            text = {
                OutlinedTextField(
                    value = dialog.value,
                    onValueChange = { onAction(SettingsAction.OnGoalValueChange(it)) },
                    label = { Text(stringResource(R.string.add_weight, com.omnitracker.renpho.core.presentation.UnitFormatter.unitLabel(state.weightUnit))) },
                    isError = dialog.isError,
                    supportingText = if (dialog.isError) {
                        { Text(stringResource(R.string.error_goal_invalid)) }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = { onAction(SettingsAction.OnGoalSave) }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                Row {
                    if (state.goalText != null) {
                        TextButton(onClick = { onAction(SettingsAction.OnGoalRemove) }) {
                            Text(stringResource(R.string.settings_goal_remove))
                        }
                    }
                    TextButton(onClick = { onAction(SettingsAction.OnGoalDismiss) }) { Text(stringResource(R.string.cancel)) }
                }
            },
        )
    }

    if (state.showLinkDialog) {
        AlertDialog(
            onDismissRequest = { onAction(SettingsAction.OnLinkDialogDismiss) },
            icon = { Icon(Icons.Filled.Link, contentDescription = null) },
            title = { Text(stringResource(R.string.companion_dialog_title)) },
            text = { Text(stringResource(R.string.companion_dialog_text, state.pairedScaleName.orEmpty())) },
            confirmButton = {
                TextButton(onClick = { onAction(SettingsAction.OnLinkDialogConfirm) }) {
                    Text(stringResource(R.string.companion_dialog_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = { onAction(SettingsAction.OnLinkDialogDismiss) }) {
                    Text(stringResource(R.string.companion_dialog_later))
                }
            },
        )
    }

    if (state.showDeleteAllDialog) {
        AlertDialog(
            onDismissRequest = { onAction(SettingsAction.OnDeleteAllDismiss) },
            title = { Text(stringResource(R.string.settings_delete_all)) },
            text = { Text(stringResource(R.string.settings_delete_all_body)) },
            confirmButton = {
                TextButton(onClick = { onAction(SettingsAction.OnDeleteAllConfirm) }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { onAction(SettingsAction.OnDeleteAllDismiss) }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun CompanionRow(status: CompanionStatus, onLinkClick: () -> Unit) {
    if (status == CompanionStatus.NOT_SUPPORTED) return
    Row(
        Modifier.padding(start = 16.dp, end = 8.dp, bottom = 8.dp).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val linked = status == CompanionStatus.LINKED
        if (status == CompanionStatus.LINKING) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Icon(
                if (linked) Icons.Filled.Link else Icons.Filled.LinkOff, contentDescription = null,
                tint = if (linked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.size(8.dp))
        Text(
            stringResource(
                when (status) {
                    CompanionStatus.LINKED -> R.string.companion_linked
                    CompanionStatus.LINKING -> R.string.companion_linking
                    else -> R.string.companion_not_linked
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = if (linked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (status == CompanionStatus.NOT_LINKED) {
            TextButton(onClick = onLinkClick) { Text(stringResource(R.string.companion_link)) }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
            )
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.size(12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    enabled: Boolean = true,
    showChevron: Boolean = false,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        Icon(icon, contentDescription = null, tint = tint)
        Spacer(Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
            )
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (showChevron) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

@Preview
@Composable
private fun SettingsScreenPreview() {
    RenphoTheme {
        SettingsScreen(
            state = SettingsState(
                profile = ProfileSummaryUi("Alex", Sex.MALE, 34, "178 cm"),
                goalText = "75.0 kg",
                pairedScaleName = "QN-Scale",
                measurementCount = 3,
            ),
            appVersion = "1.0",
            onAction = {},
        )
    }
}
