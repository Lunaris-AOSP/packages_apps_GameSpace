/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package io.chaldeaprjkt.gamespace.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.chaldeaprjkt.gamespace.R
import io.chaldeaprjkt.gamespace.data.VulkanDriver
import io.chaldeaprjkt.gamespace.ui.components.*
import io.chaldeaprjkt.gamespace.ui.viewmodel.SettingsViewModel

@Composable
fun VulkanDriversSheet(viewModel: SettingsViewModel, onDismiss: () -> Unit) {
    var removing by remember { mutableStateOf<VulkanDriver?>(null) }
    val importer =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(viewModel::importVulkanDriver)
        }
    SettingsModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            SettingsHeading(
                stringResource(R.string.vulkan_drivers_title),
                stringResource(R.string.vulkan_drivers_warning),
            )
            Button(
                onClick = { importer.launch(arrayOf("*/*")) },
                enabled = !viewModel.vulkanDriverImporting,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Icon(Icons.Rounded.Add, null)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(
                        if (viewModel.vulkanDriverImporting) R.string.vulkan_driver_importing
                        else R.string.vulkan_driver_import
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (viewModel.vulkanDrivers.isNotEmpty()) {
                SettingsGroup(
                    stringResource(R.string.vulkan_drivers_imported),
                    Icons.Rounded.Memory,
                ) {
                    viewModel.vulkanDrivers.forEach { driver ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceBright,
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 72.dp)
                                    .padding(start = 20.dp, end = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    driver.name,
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                IconButton(onClick = { removing = driver }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        stringResource(R.string.vulkan_driver_remove_title),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    removing?.let { driver ->
        AlertDialog(
            onDismissRequest = { removing = null },
            icon = { Icon(Icons.Rounded.DeleteOutline, null) },
            title = { Text(stringResource(R.string.vulkan_driver_remove_title)) },
            text = { Text(stringResource(R.string.vulkan_driver_remove_message, driver.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.removeVulkanDriver(driver.id)
                        removing = null
                    },
                    colors =
                        ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                ) {
                    Text(stringResource(R.string.game_remove_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { removing = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}
