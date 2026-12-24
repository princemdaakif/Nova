package com.nova.aakif.ui.screens

import android.app.StatusBarManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nova.aakif.R
import com.nova.aakif.quick.NovaQuickSettingsTile
import com.nova.aakif.ui.NovaPermissionId
import com.nova.aakif.ui.PermissionItemState
import com.nova.aakif.ui.PermissionsHelper
import com.nova.aakif.ui.i18n.UiStrings
import com.nova.aakif.ui.theme.NovaSuccess

@Composable
fun PermissionsScreen(
    strings: UiStrings,
    permissions: List<PermissionItemState>,
    showFinishButton: Boolean,
    onRefreshPermissions: () -> Unit,
    onFinishSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val runtimeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onRefreshPermissions()
    }
    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        onRefreshPermissions()
        if (!PermissionsHelper.isDefaultAssistant(context)) {
            Toast.makeText(
                context,
                "Select Nova as your Digital assistant app",
                Toast.LENGTH_LONG
            ).show()
            PermissionsHelper.openDefaultAssistantSettings(context)
        }
    }

    val grantedCount = permissions.count { it.granted }
    val progress = if (permissions.isEmpty()) 0f else grantedCount.toFloat() / permissions.size.toFloat()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = strings.setupTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = strings.setupSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "$grantedCount of ${permissions.size} permissions ready",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        items(permissions, key = { it.id.name }) { item ->
            PermissionRowCard(
                strings = strings,
                item = item,
                onRequest = {
                    if (item.isRuntimePermission && item.runtimePermissionName != null) {
                        runtimeLauncher.launch(item.runtimePermissionName)
                    } else if (item.id == NovaPermissionId.DEFAULT_ASSISTANT && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val rm = context.getSystemService(RoleManager::class.java)
                        val launched = if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                            runCatching {
                                roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
                            }.isSuccess
                        } else {
                            false
                        }
                        if (!launched) {
                            PermissionsHelper.launchSpecialPermission(context, item.id)
                        }
                    } else {
                        PermissionsHelper.launchSpecialPermission(context, item.id)
                    }
                }
            )
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quick_controls_setup_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Tune,
                        contentDescription = "Quick Settings Tile",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Quick Settings Tile & Widget",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Start, mute, or stop Nova from the Quick Settings shade or by adding the Nova widget to your home screen.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                val sbm = context.getSystemService(StatusBarManager::class.java)
                                if (sbm != null) {
                                    sbm.requestAddTileService(
                                        ComponentName(context, NovaQuickSettingsTile::class.java),
                                        context.getString(R.string.qs_tile_label),
                                        Icon.createWithResource(context, R.drawable.ic_qs_nova),
                                        context.mainExecutor
                                    ) { result ->
                                        val msg = when (result) {
                                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                                "Nova tile added to Quick Settings!"
                                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                                "Nova tile is already in Quick Settings."
                                            else ->
                                                "You can also drag Nova in Quick Settings -> Edit."
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } else {
                                Toast.makeText(
                                    context,
                                    "Pull down Quick Settings, tap Edit, and drag Nova to your tiles.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        modifier = Modifier.testTag("add_qs_tile_button")
                    ) {
                        Text("Add Tile")
                    }
                }
            }
        }

        if (showFinishButton) {
            item {
                Button(
                    onClick = onFinishSetup,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .testTag("finish_onboarding_button")
                ) {
                    Text(strings.finishSetup)
                }
            }
        }
    }
}

@Composable
private fun PermissionRowCard(
    strings: UiStrings,
    item: PermissionItemState,
    onRequest: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("perm_card_${item.id.name}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = permissionIcon(item.id),
                contentDescription = item.title,
                tint = if (item.granted) NovaSuccess else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = if (item.granted) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                        contentDescription = if (item.granted) strings.grantedBadge else "Not granted",
                        tint = if (item.granted) NovaSuccess else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = item.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (item.granted) {
                Text(
                    text = strings.grantedBadge,
                    style = MaterialTheme.typography.labelLarge,
                    color = NovaSuccess
                )
            } else {
                FilledTonalButton(
                    onClick = onRequest,
                    modifier = Modifier.testTag("grant_perm_${item.id.name}")
                ) {
                    Spacer(Modifier.width(2.dp))
                    Text(strings.grantPermission)
                }
            }
        }
    }
}

private fun permissionIcon(id: NovaPermissionId): ImageVector = when (id) {
    NovaPermissionId.MICROPHONE -> Icons.Filled.Mic
    NovaPermissionId.CONTACTS -> Icons.Filled.Contacts
    NovaPermissionId.PHONE -> Icons.Filled.Phone
    NovaPermissionId.SMS -> Icons.Filled.Sms
    NovaPermissionId.NOTIFICATIONS -> Icons.Filled.Notifications
    NovaPermissionId.ACCESSIBILITY -> Icons.Filled.TouchApp
    NovaPermissionId.OVERLAY -> Icons.Filled.Layers
    NovaPermissionId.BATTERY_OPTIMIZATION -> Icons.Filled.BatteryChargingFull
    NovaPermissionId.DEFAULT_ASSISTANT -> Icons.Filled.RecordVoiceOver
    NovaPermissionId.WRITE_SETTINGS -> Icons.Filled.Tune
    NovaPermissionId.DND_ACCESS -> Icons.Filled.DoNotDisturbOn
    NovaPermissionId.NOTIFICATION_ACCESS -> Icons.Filled.Notifications
}
