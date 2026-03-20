package com.marinov.router

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class RouterManagementActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialHostname = intent.getStringExtra("HOSTNAME") ?: "MarinovWRT"

        setContent {
            val darkTheme = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()) {
                RouterManagementScreen(
                    initialHostname = initialHostname,
                    onBack = { finish() }
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        RouterManagementCommands.disconnect()
    }
}

// -----------------------------------------------------------------------------------------
// TELA PRINCIPAL: DASHBOARD
// -----------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouterManagementScreen(initialHostname: String, onBack: () -> Unit) {
    var hostname by remember { mutableStateOf(initialHostname) }
    var showRebootConfirm by remember { mutableStateOf(false) }
    var isRebooting by remember { mutableStateOf(false) }
    var rebootTimer by remember { mutableIntStateOf(120) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val connectionLostMessage = stringResource(R.string.connection_lost)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    // Busca o hostname real do roteador
    LaunchedEffect(Unit) {
        hostname = RouterManagementCommands.getRouterHostnameInternal()
    }

    // Monitor de conexão pausado enquanto uma sub-activity está em foreground
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(false) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isResumed = when (event) {
                Lifecycle.Event.ON_RESUME -> true
                Lifecycle.Event.ON_PAUSE -> false
                else -> isResumed
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // O LaunchedEffect é reiniciado a cada mudança: para quando a activity vai ao fundo
    // (sub-activity aberta) e retoma quando volta ao foreground.
    LaunchedEffect(isResumed, isRebooting) {
        if (isResumed && !isRebooting) {
            while (true) {
                delay(5000)
                if (!RouterManagementCommands.isSessionActive()) {
                    Toast.makeText(context, connectionLostMessage, Toast.LENGTH_LONG).show()
                    onBack()
                    break
                }
            }
        }
    }

    if (isRebooting) {
        RebootTimerScreen(seconds = rebootTimer)
        LaunchedEffect(Unit) {
            while (rebootTimer > 0) {
                delay(1000)
                rebootTimer--
            }
            RouterManagementCommands.disconnect()
            onBack()
        }
    } else {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                LargeTopAppBar(
                    title = {
                        Column {
                            Text(
                                text = stringResource(R.string.management_title),
                                maxLines = 1
                            )
                            Text(
                                text = "Host: $hostname",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Normal
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.Default.ArrowBack,
                                contentDescription = stringResource(R.string.back_desc)
                            )
                        }
                    },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        ) { padding ->
            DashboardScreen(
                modifier = Modifier.padding(padding),
                onOpenWifi = {
                    context.startActivity(Intent(context, WifiActivity::class.java))
                },
                onOpenDhcp = {
                    context.startActivity(Intent(context, DhcpActivity::class.java))
                },
                onOpenPortForward = {
                    context.startActivity(Intent(context, PortForwardingActivity::class.java))
                },
                onOpenFirmware = {
                    context.startActivity(Intent(context, FirmwareUpdateActivity::class.java))
                },
                onOpenSetup = {
                    context.startActivity(Intent(context, InitialSetupActivity::class.java))
                },
                onReboot = { showRebootConfirm = true }
            )
        }

        if (showRebootConfirm) {
            AlertDialog(
                onDismissRequest = { showRebootConfirm = false },
                title = { Text(stringResource(R.string.reboot_confirm_title)) },
                text = { Text(stringResource(R.string.reboot_confirm_msg)) },
                confirmButton = {
                    Button(
                        onClick = {
                            showRebootConfirm = false
                            isRebooting = true
                            rebootTimer = 120
                            scope.launch { RouterManagementCommands.rebootRouter() }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text(stringResource(R.string.reboot_router))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showRebootConfirm = false }) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                }
            )
        }
    }
}

// -----------------------------------------------------------------------------------------
// COMPOSABLE: GRID DO DASHBOARD
// -----------------------------------------------------------------------------------------

@Composable
fun DashboardScreen(
    modifier: Modifier = Modifier,
    onOpenWifi: () -> Unit,
    onOpenDhcp: () -> Unit,
    onOpenPortForward: () -> Unit,
    onOpenFirmware: () -> Unit,
    onOpenSetup: () -> Unit,
    onReboot: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        val cards = listOf(
            Triple(stringResource(R.string.quick_setup_title), Icons.Default.Build, onOpenSetup),
            Triple(stringResource(R.string.tab_wifi), Icons.Default.Wifi, onOpenWifi),
            Triple(stringResource(R.string.dhcp_title), Icons.Default.Devices, onOpenDhcp),
            Triple(stringResource(R.string.port_forwarding_title), Icons.Default.Security, onOpenPortForward),
            Triple(stringResource(R.string.firmware_update_title), Icons.Default.SystemUpdate, onOpenFirmware),
            Triple(stringResource(R.string.reboot_router), Icons.Default.PowerSettingsNew, onReboot)
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.height(700.dp)
        ) {
            items(cards) { (title, icon, action) ->
                DashboardCard(title = title, icon = icon, onClick = action)
            }
        }
    }
}

@Composable
fun DashboardCard(title: String, icon: ImageVector, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.aspectRatio(1f),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
        }
    }
}