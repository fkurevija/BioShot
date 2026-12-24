package com.combustiblelemonlabs.bioshot.feature.settings

import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import com.combustiblelemonlabs.bioshot.core.usecase.BackupCoordinatorAdapter
import com.combustiblelemonlabs.bioshot.core.usecase.BackupConflictStrategy
import com.combustiblelemonlabs.bioshot.core.usecase.CreateBackupUseCase
import com.combustiblelemonlabs.bioshot.core.usecase.ImportBackupUseCase
import com.combustiblelemonlabs.bioshot.feature.settings.components.ConflictStrategy
import com.combustiblelemonlabs.bioshot.feature.settings.components.ImportDataDialog
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupImportScreen(
    migrationError: String? = null,
    onCheckDatabaseErrors: () -> Unit = {},
    onResetDatabase: () -> Unit = {},
    onDataImported: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()

    val backupClient = remember(appContext) { BackupCoordinatorAdapter(appContext) }
    val importBackupUseCase = remember(backupClient) { ImportBackupUseCase(backupClient) }
    val createBackupUseCase = remember(backupClient) { CreateBackupUseCase(backupClient) }

    // Store the path rather than the File so the pending export survives recreation.
    var pendingBackupFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingBackupFile = pendingBackupFilePath?.let(::File)
    var showExportDialog by rememberSaveable { mutableStateOf(value = false) }
    var showImportDialog by remember { mutableStateOf(value = false) }

    val saveFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if ((uri != null) && (pendingBackupFile != null)) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                    pendingBackupFile?.inputStream()?.use { inputStream ->
                        inputStream.copyTo(outputStream)
                    }
                }
                android.widget.Toast.makeText(context, "Backup saved successfully!", android.widget.Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                e.printStackTrace()
                android.widget.Toast.makeText(context, "Failed to save backup file", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        pendingBackupFilePath = null
    }

    if (showImportDialog) {
        ImportDataDialog(
            onDismiss = { showImportDialog = false },
            onImportConfirmed = { uri, conflictStrategy ->
                scope.launch {
                    val jsonString = try {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    } catch (e: Exception) {
                        null
                    }
                    if (jsonString.isNullOrBlank()) {
                        android.widget.Toast.makeText(context, "Import failed: could not read file", android.widget.Toast.LENGTH_LONG).show()
                        return@launch
                    }

                    val strategy = when (conflictStrategy) {
                        ConflictStrategy.MERGE -> BackupConflictStrategy.MERGE
                        ConflictStrategy.OVERWRITE -> BackupConflictStrategy.OVERWRITE
                        ConflictStrategy.SKIP -> BackupConflictStrategy.SKIP
                    }
                    val result = importBackupUseCase(jsonString, strategy)
                    if (result.isSuccess) {
                        // An import replaces the whole store; route it through the ViewModel's
                        // single reminder-invalidation funnel like every other mutation.
                        onDataImported()
                        android.widget.Toast.makeText(context, "Data imported successfully!", android.widget.Toast.LENGTH_LONG).show()
                    } else {
                        android.widget.Toast.makeText(
                            context,
                            "Import failed: ${result.exceptionOrNull()?.localizedMessage}",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    if ((showExportDialog) && (pendingBackupFile != null)) {
        AlertDialog(
            onDismissRequest = {
                showExportDialog = false
                pendingBackupFilePath = null
            },
            title = { Text("Export Data Backup") },
            text = { Text("Choose how you would like to export your BioShot data backup file.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExportDialog = false
                        // The dialog is only composed while pendingBackupFile is non-null, and it is
                        // a local val, so the smart cast holds here without a second check.
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            pendingBackupFile
                        )
                        val sendIntent = Intent().apply {
                            action = Intent.ACTION_SEND
                            putExtra(Intent.EXTRA_SUBJECT, "BioShot Data Backup")
                            clipData = ClipData.newUri(
                                context.contentResolver,
                                "BioShot Data Backup",
                                uri
                            )
                            type = "application/json"
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        val shareIntent = Intent.createChooser(sendIntent, "Export Data Backup").apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(shareIntent)
                        pendingBackupFilePath = null
                    }
                ) {
                    Text("Share")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showExportDialog = false
                        val defaultName = "BioShot_Backup_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())}.json"
                        saveFileLauncher.launch(defaultName)
                    }
                ) {
                    Text("Save to Device")
                }
            }
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth().then(modifier),
    ) {
        Column(
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 3. Database Errors Check / Reset
            var hasChecked by remember { mutableStateOf(value = false) }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (hasChecked) {
                            hasChecked = false
                        } else {
                            hasChecked = true
                            onCheckDatabaseErrors()
                        }
                    }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    when {
                        !hasChecked -> {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Column {
                                Text(
                                    text = "Check for Database Errors",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Tap to verify database integrity and check for migration issues.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        migrationError != null -> {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Column {
                                Text(
                                    text = "Reset Database",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = migrationError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        else -> {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF4CAF50)
                            )
                            Column {
                                Text(
                                    text = "No Database Errors Found",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Your database is healthy.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                if ((hasChecked) && (migrationError != null)) {
                    Button(
                        onClick = { onResetDatabase() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text("Reset Now")
                    }
                }
            }

            HorizontalDivider()

            // 4. Backup Your Data
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        scope.launch {
                            val backupFile = createBackupUseCase().getOrNull()
                            if (backupFile != null) {
                                pendingBackupFilePath = backupFile.absolutePath
                                showExportDialog = true
                            } else {
                                android.widget.Toast.makeText(context, "No data to backup yet", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Backup,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Column {
                        Text(
                            text = "Backup Your Data",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Save a secure copy of your treatment logs, weight, and history.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider()

            // 5. Import My Data
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        showImportDialog = true
                    }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Column {
                        Text(
                            text = "Import My Data",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Restore your treatment logs and history from a backup file.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
