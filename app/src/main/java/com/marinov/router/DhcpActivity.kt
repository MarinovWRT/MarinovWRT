package com.marinov.router

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

// -----------------------------------------------------------------------------------------
// ACTIVITY
// -----------------------------------------------------------------------------------------

class DhcpActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val darkTheme = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()) {
                DhcpScreen(onBack = { finish() })
            }
        }
    }
}

// -----------------------------------------------------------------------------------------
// TELA RAIZ
// -----------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DhcpScreen(onBack: () -> Unit) {
    ConnectionMonitor(onConnectionLost = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.dhcp_title)) },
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
            DhcpTab()
        }
    }
}

// -----------------------------------------------------------------------------------------
// TELA: DHCP (Leases Estáticos + Clientes Ativos)
// -----------------------------------------------------------------------------------------

@Composable
fun DhcpTab() {
    var activeClients by remember { mutableStateOf<List<RouterManagementCommands.ConnectedClient>?>(null) }
    var staticLeases by remember { mutableStateOf<List<RouterManagementCommands.StaticLease>?>(null) }
    var routerSubnets by remember { mutableStateOf<List<RouterManagementCommands.RouterSubnet>>(emptyList()) }
    var showAddDialog by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun refreshData() {
        scope.launch {
            coroutineScope {
                val clientsDeferred = async { RouterManagementCommands.getConnectedClients() }
                val leasesDeferred = async { RouterManagementCommands.getStaticLeases() }
                val subnetsDeferred = async { RouterManagementCommands.getRouterSubnets() }
                activeClients = clientsDeferred.await()
                staticLeases = leasesDeferred.await()
                routerSubnets = subnetsDeferred.await()
            }
        }
    }

    LaunchedEffect(Unit) { refreshData() }

    if (activeClients == null || staticLeases == null) {
        LoadingState(stringResource(R.string.loading_dhcp))
    } else {
        Scaffold(
            floatingActionButton = {
                FloatingActionButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = null)
                }
            }
        ) { padding ->
            LazyColumn(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Seção: Leases Estáticos
                item {
                    Text(
                        stringResource(R.string.dhcp_static_leases),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (staticLeases!!.isEmpty()) {
                    item {
                        Text(
                            "Nenhum IP estático configurado.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                } else {
                    items(staticLeases!!) { lease ->
                        InfoCard(
                            title = lease.name.ifEmpty { "Static Lease" },
                            subtitle = "MAC: ${lease.mac}\nIP: ${lease.ip}",
                            icon = Icons.Default.Lock,
                            color = MaterialTheme.colorScheme.secondary,
                            label = "Fixo"
                        )
                    }
                }

                // Seção: Clientes Ativos
                item {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.dhcp_active_clients),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (activeClients!!.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.no_clients),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                } else {
                    items(activeClients!!) { client ->
                        InfoCard(
                            title = client.hostname,
                            subtitle = "IP: ${client.ip}\nMAC: ${client.mac}",
                            icon = Icons.Default.Devices,
                            color = MaterialTheme.colorScheme.primary,
                            label = "Dinâmico"
                        )
                    }
                }
            }
        }
    }

    // -----------------------------------------------------------------------------------------
    // DIÁLOGO: ADICIONAR LEASE ESTÁTICO
    // -----------------------------------------------------------------------------------------

    if (showAddDialog) {
        var mac by remember { mutableStateOf("") }
        var ip by remember { mutableStateOf("") }
        var isSaving by remember { mutableStateOf(false) }
        var errorMsg by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { if (!isSaving) showAddDialog = false },
            title = { Text(stringResource(R.string.btn_add_static)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = mac,
                        onValueChange = { mac = it.uppercase() },
                        label = { Text(stringResource(R.string.mac_address_label)) },
                        placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ip,
                        onValueChange = { ip = it },
                        label = { Text(stringResource(R.string.ip_address_label)) },
                        placeholder = { Text("192.168.1.X") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorMsg.isNotEmpty()) {
                        Text(
                            errorMsg,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val macRegex = Regex("^([0-9A-Fa-f]{2}[:-]){5}([0-9A-Fa-f]{2})$")
                        if (!mac.matches(macRegex)) {
                            errorMsg = context.getString(R.string.mac_invalid_error)
                            return@Button
                        }
                        val isValidIp = routerSubnets.any { subnet ->
                            RouterManagementCommands.isIpInSubnet(ip, subnet.ip, subnet.mask)
                        }
                        if (!isValidIp) {
                            errorMsg = context.getString(R.string.ip_invalid_error)
                            return@Button
                        }
                        isSaving = true
                        scope.launch {
                            Toast.makeText(context, R.string.adding_lease, Toast.LENGTH_SHORT)
                                .show()
                            RouterManagementCommands.addDhcpStaticLease(mac, ip)
                            Toast.makeText(
                                context,
                                R.string.lease_added_success,
                                Toast.LENGTH_SHORT
                            ).show()
                            isSaving = false
                            showAddDialog = false
                            refreshData()
                        }
                    },
                    enabled = !isSaving
                ) {
                    if (isSaving)
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    else
                        Text("Adicionar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }
}