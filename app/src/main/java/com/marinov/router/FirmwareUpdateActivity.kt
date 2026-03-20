package com.marinov.router

import android.Manifest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// -----------------------------------------------------------------------------------------
// ACTIVITY
// -----------------------------------------------------------------------------------------

class FirmwareUpdateActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val darkTheme = isSystemInDarkTheme()

            // Solicita permissão de acesso a arquivos (compatibilidade com Android < 10)
            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { /* no-op */ }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    permissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                }
            }

            MaterialTheme(colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()) {
                FirmwareUpdateActivityScreen(onBack = { finish() })
            }
        }
    }
}

// -----------------------------------------------------------------------------------------
// TELA RAIZ
// -----------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FirmwareUpdateActivityScreen(onBack: () -> Unit) {
    var isRebooting by remember { mutableStateOf(false) }
    var rebootTimer by remember { mutableIntStateOf(120) }

    // Nota: NÃO adicionamos ConnectionMonitor aqui.
    // Durante o upload/reboot o SSH cai intencionalmente.
    // A RouterManagementActivity (pausada) retomará o monitor ao voltar ao foreground.

    if (isRebooting) {
        RebootTimerScreen(seconds = rebootTimer)
        LaunchedEffect(Unit) {
            while (rebootTimer > 0) {
                delay(1000)
                rebootTimer--
            }
            // Retorna para RouterManagementActivity, que detectará a sessão morta
            // e navegará de volta para RouterConnectActivity automaticamente.
            onBack()
        }
    } else {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.firmware_update_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.Default.ArrowBack,
                                contentDescription = stringResource(R.string.back_desc)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        ) { padding ->
            Box(modifier = Modifier.padding(padding)) {
                FirmwareUpdateScreen(
                    onRebootRequired = {
                        isRebooting = true
                        rebootTimer = 120
                    }
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------------------
// TELA: UPLOAD DE FIRMWARE
// -----------------------------------------------------------------------------------------

@Composable
fun FirmwareUpdateScreen(onRebootRequired: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var keepSettings by remember { mutableStateOf(true) }
    var isUploading by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> selectedUri = uri }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Button(onClick = { launcher.launch("*/*") }) {
            Text(stringResource(R.string.select_firmware_file))
        }

        if (selectedUri != null) {
            Text(selectedUri!!.path ?: "Arquivo selecionado")
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = keepSettings,
                onCheckedChange = { keepSettings = it }
            )
            Text(stringResource(R.string.keep_settings))
        }

        if (isUploading) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Button(
            onClick = {
                if (selectedUri != null) {
                    isUploading = true
                    scope.launch {
                        val stream = context.contentResolver.openInputStream(selectedUri!!)
                        if (stream != null) {
                            val success = RouterManagementCommands.uploadFile(
                                stream,
                                "/tmp/firmware.bin"
                            ) { p -> progress = p }
                            if (success) {
                                RouterManagementCommands.runSysupgrade(
                                    "/tmp/firmware.bin",
                                    keepSettings
                                )
                                onRebootRequired()
                            }
                        }
                    }
                }
            },
            enabled = !isUploading && selectedUri != null
        ) {
            Text(stringResource(R.string.start_update))
        }
    }
}