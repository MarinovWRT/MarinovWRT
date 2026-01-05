package com.marinov.router

import android.Manifest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*

class RouterManagementActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialHostname = intent.getStringExtra("HOSTNAME") ?: "MarinovWRT"

        setContent {
            val darkTheme = isSystemInDarkTheme()
            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { /* No-op */ }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    permissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                }
            }

            MaterialTheme(colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()) {
                RouterManagementScreen(initialHostname) { finish() }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        RouterManagementCommands.disconnect()
    }
}

// Estados de Navegação
enum class ManagementScreenState {
    DASHBOARD, WIFI_LIST, DHCP_LIST, PORT_FORWARDING, FIRMWARE_UPDATE, INITIAL_SETUP
}

data class EditRadioTarget(val radioName: String, val ifaceSection: String, val bandTag: String)
data class EditSsidTarget(val sectionFullName: String, val currentSsid: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouterManagementScreen(initialHostname: String, onBack: () -> Unit) {
    var currentScreen by remember { mutableStateOf(ManagementScreenState.DASHBOARD) }
    var hostname by remember { mutableStateOf(initialHostname) }
    var editingRadioTarget by remember { mutableStateOf<EditRadioTarget?>(null) }
    var editingSsidTarget by remember { mutableStateOf<EditSsidTarget?>(null) }

    // Estado para Reboot
    var showRebootConfirm by remember { mutableStateOf(false) }
    var isRebooting by remember { mutableStateOf(false) }
    var rebootTimer by remember { mutableIntStateOf(120) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val connectionLostMessage = stringResource(R.string.connection_lost)

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    LaunchedEffect(Unit) {
        hostname = RouterManagementCommands.getRouterHostnameInternal()
        while (true) {
            delay(5000)
            val isSetupRunning = currentScreen == ManagementScreenState.INITIAL_SETUP
            if (!isRebooting && !isSetupRunning && !RouterManagementCommands.isSessionActive()) {
                Toast.makeText(context, connectionLostMessage, Toast.LENGTH_LONG).show()
                onBack()
                break
            }
        }
    }

    BackHandler {
        when {
            isRebooting -> { /* Bloqueia voltar */ }
            editingSsidTarget != null -> editingSsidTarget = null
            editingRadioTarget != null -> editingRadioTarget = null
            currentScreen != ManagementScreenState.DASHBOARD -> currentScreen = ManagementScreenState.DASHBOARD
            else -> onBack()
        }
    }

    fun getElegantBandName(tag: String): String {
        return when (tag) {
            "2g" -> "2.4GHz"
            "5g" -> "5GHz"
            "6g" -> "6GHz"
            else -> tag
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
                            val titleText = when {
                                editingSsidTarget != null -> editingSsidTarget!!.currentSsid
                                editingRadioTarget != null -> getElegantBandName(editingRadioTarget!!.bandTag)
                                currentScreen == ManagementScreenState.WIFI_LIST -> stringResource(R.string.tab_wifi)
                                currentScreen == ManagementScreenState.DHCP_LIST -> stringResource(R.string.dhcp_title)
                                currentScreen == ManagementScreenState.PORT_FORWARDING -> stringResource(R.string.port_forwarding_title)
                                currentScreen == ManagementScreenState.FIRMWARE_UPDATE -> stringResource(R.string.firmware_update_title)
                                currentScreen == ManagementScreenState.INITIAL_SETUP -> stringResource(R.string.quick_setup_title)
                                else -> stringResource(R.string.management_title)
                            }
                            Text(text = titleText, maxLines = 1, overflow = TextOverflow.Ellipsis)

                            val subtitleText = when {
                                editingSsidTarget != null -> "Configurações de Rede"
                                editingRadioTarget != null -> "Configurações de Rádio"
                                currentScreen == ManagementScreenState.DASHBOARD -> "Host: $hostname"
                                else -> null
                            }

                            if (subtitleText != null) {
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Normal
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = {
                            when {
                                editingSsidTarget != null -> editingSsidTarget = null
                                editingRadioTarget != null -> editingRadioTarget = null
                                currentScreen != ManagementScreenState.DASHBOARD -> currentScreen = ManagementScreenState.DASHBOARD
                                else -> onBack()
                            }
                        }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back_desc))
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
            Box(modifier = Modifier.padding(padding)) {
                when {
                    editingSsidTarget != null -> SsidSettingsScreen(editingSsidTarget!!) { editingSsidTarget = null }
                    editingRadioTarget != null -> RadioSettingsScreen(editingRadioTarget!!) { editingRadioTarget = null }
                    currentScreen == ManagementScreenState.WIFI_LIST -> WifiTab(
                        onEditRadio = { radio, section, band -> editingRadioTarget = EditRadioTarget(radio, section, band) },
                        onEditSsid = { section, ssid -> editingSsidTarget = EditSsidTarget(section, ssid) }
                    )
                    currentScreen == ManagementScreenState.DHCP_LIST -> DhcpTab()
                    currentScreen == ManagementScreenState.PORT_FORWARDING -> PortForwardingScreen()
                    currentScreen == ManagementScreenState.FIRMWARE_UPDATE -> FirmwareUpdateScreen(
                        onRebootRequired = {
                            isRebooting = true
                            rebootTimer = 120
                        }
                    )
                    currentScreen == ManagementScreenState.INITIAL_SETUP -> InitialSetupWizard(
                        onFinished = { currentScreen = ManagementScreenState.DASHBOARD }
                    )
                    currentScreen == ManagementScreenState.DASHBOARD -> DashboardScreen(
                        onOpenWifi = { currentScreen = ManagementScreenState.WIFI_LIST },
                        onOpenDhcp = { currentScreen = ManagementScreenState.DHCP_LIST },
                        onOpenPortForward = { currentScreen = ManagementScreenState.PORT_FORWARDING },
                        onOpenFirmware = { currentScreen = ManagementScreenState.FIRMWARE_UPDATE },
                        onOpenSetup = { currentScreen = ManagementScreenState.INITIAL_SETUP },
                        onReboot = { showRebootConfirm = true }
                    )
                }
            }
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
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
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

@Composable
fun DashboardScreen(
    onOpenWifi: () -> Unit,
    onOpenDhcp: () -> Unit,
    onOpenPortForward: () -> Unit,
    onOpenFirmware: () -> Unit,
    onOpenSetup: () -> Unit,
    onReboot: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())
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
                DashboardCard(title, icon, action)
            }
        }
    }
}

@Composable
fun DashboardCard(title: String, icon: ImageVector, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.aspectRatio(1f),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun WifiTab(onEditRadio: (String, String, String) -> Unit, onEditSsid: (String, String) -> Unit) {
    var radios by remember { mutableStateOf<List<RouterManagementCommands.WifiInterface>?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    var showRadioDisabledAlert by remember { mutableStateOf<String?>(null) } // Guarda o nome do rádio desativado
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        scope.launch {
            radios = RouterManagementCommands.getWifiInterfaces()
        }
    }

    if (showRadioDisabledAlert != null) {
        AlertDialog(
            onDismissRequest = { showRadioDisabledAlert = null },
            title = { Text(stringResource(R.string.radio_disabled_title)) },
            text = { Text(stringResource(R.string.radio_disabled_msg)) },
            confirmButton = {
                Button(onClick = {
                    val rName = showRadioDisabledAlert!!
                    showRadioDisabledAlert = null
                    scope.launch {
                        Toast.makeText(context, R.string.activating_radio, Toast.LENGTH_SHORT).show()
                        RouterManagementCommands.enableRadio(rName)
                        radios = RouterManagementCommands.getWifiInterfaces()
                        // Tenta abrir a edição novamente
                        val updatedRadio = radios?.find { it.radio == rName }
                        if (updatedRadio != null) {
                            val rawBandTag = when (updatedRadio.frequencyBand) {
                                "2.4GHz" -> "2g"; "5GHz" -> "5g"; "6GHz" -> "6g"; else -> "2g"
                            }
                            onEditRadio(rName, updatedRadio.ifaceSection, rawBandTag)
                        }
                    }
                }) {
                    Text(stringResource(R.string.btn_enable_radio))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRadioDisabledAlert = null }) { Text(stringResource(R.string.btn_cancel)) }
            }
        )
    }

    fun handleRadioEditClick(radioName: String, section: String, band: String) {
        scope.launch {
            val isEnabled = RouterManagementCommands.checkRadioEnabled(radioName)
            if (isEnabled) {
                onEditRadio(radioName, section, band)
            } else {
                showRadioDisabledAlert = radioName
            }
        }
    }

    if (radios == null) {
        LoadingState(stringResource(R.string.loading_wifi))
    } else {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                isRefreshing = true
                scope.launch {
                    radios = RouterManagementCommands.getWifiInterfaces()
                    isRefreshing = false
                }
            },
            modifier = Modifier.fillMaxSize()
        ) {
            if (radios!!.isEmpty()) {
                Box(Modifier.fillMaxSize()) { EmptyState(stringResource(R.string.no_wifi_found)) }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(top = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    items(radios!!) { radio ->
                        val rawBandTag = when (radio.frequencyBand) {
                            "2.4GHz" -> "2g"; "5GHz" -> "5g"; "6GHz" -> "6g"; else -> "2g"
                        }
                        WifiRadioGroup(radio, rawBandTag, { r, s, b -> handleRadioEditClick(r, s, b) }, onEditSsid)
                    }
                }
            }
        }
    }
}

@Composable
fun WifiRadioGroup(radio: RouterManagementCommands.WifiInterface, rawBandTag: String, onEditRadio: (String, String, String) -> Unit, onEditSsid: (String, String) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onEditRadio(radio.radio, radio.ifaceSection, rawBandTag) }.padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.SettingsInputAntenna, null, modifier = Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(text = "${radio.frequencyBand} - ${radio.radio}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(text = stringResource(R.string.current_channel, radio.channel), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
            }
            IconButton(onClick = { onEditRadio(radio.radio, radio.ifaceSection, rawBandTag) }) {
                Icon(Icons.Default.Edit, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        ) {
            Column {
                if (radio.networks.isEmpty()) {
                    Text(stringResource(R.string.no_ssids), modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.outline)
                } else {
                    radio.networks.forEachIndexed { index, network ->
                        WifiNetworkRow(network) { onEditSsid(network.section, network.ssid) }
                        if (index < radio.networks.size - 1) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WifiNetworkRow(network: RouterManagementCommands.WifiNetwork, onClick: () -> Unit) {
    val statusColor = if (network.up) Color(0xFF4CAF50) else MaterialTheme.colorScheme.outline
    Row(modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(imageVector = if (network.up) Icons.Default.Wifi else Icons.Default.WifiOff, contentDescription = null, tint = statusColor)
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = network.ssid, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            val details = mutableListOf<String>()
            if (network.hidden) details.add(stringResource(R.string.wifi_hidden))
            if (network.isolate) details.add(stringResource(R.string.wifi_isolated))
            details.add(if (network.encryption != "none") stringResource(R.string.wifi_secure) else stringResource(R.string.wifi_open))
            Text(text = details.joinToString(" • "), fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
        }
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.outlineVariant)
    }
}

// -----------------------------------------------------------------------------------------
// TELA: DHCP (Static Leases & Clients)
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
                    Icon(Icons.Default.Add, null)
                }
            }
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Seção: Leases Estáticos
                item {
                    Text(stringResource(R.string.dhcp_static_leases), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
                if (staticLeases!!.isEmpty()) {
                    item { Text("Nenhum IP estático configurado.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline) }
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
                    Text(stringResource(R.string.dhcp_active_clients), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
                if (activeClients!!.isEmpty()) {
                    item { Text(stringResource(R.string.no_clients), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline) }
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
                        Text(errorMsg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        // Validação MAC
                        val macRegex = Regex("^([0-9A-Fa-f]{2}[:-]){5}([0-9A-Fa-f]{2})$")
                        if (!mac.matches(macRegex)) {
                            errorMsg = context.getString(R.string.mac_invalid_error)
                            return@Button
                        }
                        // Validação IP (checa se pertence a alguma rede do router)
                        val isValidIp = routerSubnets.any { subnet ->
                            RouterManagementCommands.isIpInSubnet(ip, subnet.ip, subnet.mask)
                        }
                        if (!isValidIp) {
                            errorMsg = context.getString(R.string.ip_invalid_error)
                            return@Button
                        }

                        isSaving = true
                        scope.launch {
                            Toast.makeText(context, R.string.adding_lease, Toast.LENGTH_SHORT).show()
                            RouterManagementCommands.addDhcpStaticLease(mac, ip)
                            Toast.makeText(context, R.string.lease_added_success, Toast.LENGTH_SHORT).show()
                            isSaving = false
                            showAddDialog = false
                            refreshData()
                        }
                    },
                    enabled = !isSaving
                ) {
                    if (isSaving) CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    else Text("Adicionar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(stringResource(R.string.btn_cancel)) }
            }
        )
    }
}

// -----------------------------------------------------------------------------------------
// TELA: PORT FORWARDING
// -----------------------------------------------------------------------------------------

@Composable
fun PortForwardingScreen() {
    var rules by remember { mutableStateOf<List<RouterManagementCommands.FirewallRedirect>?>(null) }
    var routerSubnets by remember { mutableStateOf<List<RouterManagementCommands.RouterSubnet>>(emptyList()) }
    var showAddDialog by remember { mutableStateOf(false) }
    var ruleToDelete by remember { mutableStateOf<RouterManagementCommands.FirewallRedirect?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun refreshRules() {
        scope.launch {
            coroutineScope {
                val r = async { RouterManagementCommands.getPortForwards() }
                val s = async { RouterManagementCommands.getRouterSubnets() }
                rules = r.await()
                routerSubnets = s.await()
            }
        }
    }

    LaunchedEffect(Unit) { refreshRules() }

    if (rules == null) {
        LoadingState("Carregando regras de firewall...")
    } else {
        Scaffold(
            floatingActionButton = {
                FloatingActionButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Default.Add, null)
                }
            }
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { Text(stringResource(R.string.pf_list_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
                if (rules!!.isEmpty()) {
                    item { Text("Nenhuma regra de encaminhamento ativa.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline) }
                } else {
                    items(rules!!) { rule ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(rule.name, fontWeight = FontWeight.Bold)
                                    Text("WAN:${rule.srcDport} -> LAN:${rule.destIp}", style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = { ruleToDelete = rule }) {
                                    Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Dialog ADD RULE
    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var port by remember { mutableStateOf("") }
        var destIp by remember { mutableStateOf("") }
        var isSaving by remember { mutableStateOf(false) }
        var errorMsg by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { if (!isSaving) showAddDialog = false },
            title = { Text(stringResource(R.string.btn_add_rule)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.pf_rule_name)) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = port, onValueChange = { port = it.filter { c -> c.isDigit() } }, label = { Text(stringResource(R.string.pf_src_port)) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = destIp, onValueChange = { destIp = it }, label = { Text(stringResource(R.string.pf_dest_ip)) }, placeholder = { Text("192.168.1.X") }, modifier = Modifier.fillMaxWidth())
                    if (errorMsg.isNotEmpty()) Text(errorMsg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isBlank() || port.isBlank() || destIp.isBlank()) {
                            errorMsg = "Preencha todos os campos."
                            return@Button
                        }
                        // Validação: IP deve ser da LAN (ou qualquer rede interna conhecida)
                        val isValidIp = routerSubnets.any { RouterManagementCommands.isIpInSubnet(destIp, it.ip, it.mask) }
                        if (!isValidIp) {
                            errorMsg = "IP de destino inválido (deve pertencer à rede local)."
                            return@Button
                        }

                        isSaving = true
                        scope.launch {
                            Toast.makeText(context, R.string.adding_rule, Toast.LENGTH_SHORT).show()
                            RouterManagementCommands.addPortForward(name, port, destIp)
                            Toast.makeText(context, R.string.rule_added_success, Toast.LENGTH_SHORT).show()
                            isSaving = false
                            showAddDialog = false
                            refreshRules()
                        }
                    },
                    enabled = !isSaving
                ) {
                    if (isSaving) CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    else Text("Adicionar")
                }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancelar") } }
        )
    }

    // Dialog DELETE RULE
    if (ruleToDelete != null) {
        AlertDialog(
            onDismissRequest = { ruleToDelete = null },
            title = { Text(stringResource(R.string.rule_delete_title)) },
            text = { Text(stringResource(R.string.rule_delete_msg)) },
            confirmButton = {
                Button(onClick = {
                    val rule = ruleToDelete!!
                    ruleToDelete = null
                    scope.launch {
                        RouterManagementCommands.deleteFirewallRule(rule.section)
                        refreshRules()
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                    Text("Deletar")
                }
            },
            dismissButton = { TextButton(onClick = { ruleToDelete = null }) { Text("Cancelar") } }
        )
    }
}

// -----------------------------------------------------------------------------------------
// TELA: CONFIGURAÇÃO INICIAL COMPLETA (COM SELEÇÃO DE CRIPTOGRAFIA)
// -----------------------------------------------------------------------------------------

@Composable
fun InitialSetupWizard(onFinished: () -> Unit) {
    var step by remember { mutableIntStateOf(0) } // 0: Mode, 1: WAN, 2: Wi-Fi, 3: Verifying
    val scope = rememberCoroutineScope()

    // Estados de Loading para os botões de ação
    var isProcessingWAN by remember { mutableStateOf(false) }
    var isProcessingWiFi by remember { mutableStateOf(false) }

    // States for Step 1 (Mode)
    var selectedMode by remember { mutableStateOf("router") } // router, ap, repeater

    // States for Step 2 (WAN)
    var wanType by remember { mutableStateOf("dhcp") } // dhcp, pppoe, static
    var pppoeUser by remember { mutableStateOf("") }
    var pppoePass by remember { mutableStateOf("") }
    var staticIp by remember { mutableStateOf("") }
    var staticMask by remember { mutableStateOf("255.255.255.0") }
    var staticGateway by remember { mutableStateOf("") }
    var staticDns1 by remember { mutableStateOf("8.8.8.8") }
    var staticDns2 by remember { mutableStateOf("1.1.1.1") }

    // Validação de campos WAN
    val isWanValid = when (wanType) {
        "dhcp" -> true
        "pppoe" -> pppoeUser.isNotBlank() && pppoePass.isNotBlank()
        "static" -> staticIp.isNotBlank() && staticMask.isNotBlank() && staticGateway.isNotBlank() && staticDns1.isNotBlank()
        else -> false
    }

    // States for Step 3 (WiFi)
    var wifiInterfaces by remember { mutableStateOf<List<RouterManagementCommands.WifiInterface>?>(null) }
    // Map agora guarda: Section -> Triple(SSID, Key, Encryption)
    val wifiConfigs = remember { mutableStateMapOf<String, Triple<String, String, String>>() }

    // Estados de validação para campos WiFi
    val ssidTouchedStates = remember { mutableStateMapOf<String, Boolean>() }
    val keyTouchedStates = remember { mutableStateMapOf<String, Boolean>() }

    // Validação de campos WiFi
    val isWiFiValid by derivedStateOf {
        wifiConfigs.all { (_, config) ->
            val (ssid, key, encryption) = config
            val isSsidValid = ssid.isNotBlank()
            val isKeyValid = encryption == "none" || (key.length in 8..63)
            isSsidValid && isKeyValid
        }
    }

    // Para passar o nome do SSID para a tela de verificação
    var finalSsidToConnect by remember { mutableStateOf("") }

    fun checkInternetAndProceed() {
        scope.launch {
            val hasNet = RouterManagementCommands.checkInternetConnection()
            if (hasNet) {
                step = 2 // Pula config WAN se já tem net
                // Carregar WiFi infos antecipadamente
                wifiInterfaces = RouterManagementCommands.getWifiInterfaces()
                wifiInterfaces?.forEach { iface ->
                    if (iface.networks.isNotEmpty()) {
                        val net = iface.networks[0]
                        // Padrão WPA2 se não definido
                        wifiConfigs[net.section] = Triple(net.ssid, "", "psk2")
                    }
                }
            } else {
                step = 1
            }
        }
    }

    if (step == 0) {
        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.setup_mode_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            ModeSelectionCard(stringResource(R.string.mode_router), Icons.Default.Router, selectedMode == "router") { selectedMode = "router" }
            ModeSelectionCard(stringResource(R.string.mode_ap), Icons.Default.SettingsEthernet, selectedMode == "ap") { selectedMode = "ap" } // Placeholder
            ModeSelectionCard(stringResource(R.string.mode_repeater), Icons.Default.WifiTethering, selectedMode == "repeater") { selectedMode = "repeater" } // Placeholder

            Button(
                onClick = { if (selectedMode == "router") checkInternetAndProceed() },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                enabled = selectedMode == "router"
            ) { Text(stringResource(R.string.btn_next)) }
        }
    } else if (step == 1) {
        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.wan_type_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                FilterChip(selected = wanType == "dhcp", onClick = { wanType = "dhcp" }, label = { Text("DHCP") })
                FilterChip(selected = wanType == "pppoe", onClick = { wanType = "pppoe" }, label = { Text("PPPoE") })
                FilterChip(selected = wanType == "static", onClick = { wanType = "static" }, label = { Text("Static IP") })
            }

            if (wanType == "pppoe") {
                OutlinedTextField(
                    value = pppoeUser,
                    onValueChange = { pppoeUser = it },
                    label = { Text(stringResource(R.string.pppoe_user)) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = pppoeUser.isBlank(),
                    supportingText = {
                        if (pppoeUser.isBlank()) {
                            Text("Usuário não pode ficar em branco", color = MaterialTheme.colorScheme.error)
                        }
                    }
                )
                OutlinedTextField(
                    value = pppoePass,
                    onValueChange = { pppoePass = it },
                    label = { Text(stringResource(R.string.pppoe_pass)) },
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    isError = pppoePass.isBlank(),
                    supportingText = {
                        if (pppoePass.isBlank()) {
                            Text("Senha não pode ficar em branco", color = MaterialTheme.colorScheme.error)
                        }
                    }
                )
            } else if (wanType == "static") {
                OutlinedTextField(
                    value = staticIp,
                    onValueChange = { staticIp = it },
                    label = { Text(stringResource(R.string.static_ip)) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = staticIp.isBlank(),
                    supportingText = {
                        if (staticIp.isBlank()) {
                            Text("IP não pode ficar em branco", color = MaterialTheme.colorScheme.error)
                        }
                    }
                )
                OutlinedTextField(
                    value = staticMask,
                    onValueChange = { staticMask = it },
                    label = { Text(stringResource(R.string.static_mask)) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = staticMask.isBlank(),
                    supportingText = {
                        if (staticMask.isBlank()) {
                            Text("Máscara não pode ficar em branco", color = MaterialTheme.colorScheme.error)
                        }
                    }
                )
                OutlinedTextField(
                    value = staticGateway,
                    onValueChange = { staticGateway = it },
                    label = { Text(stringResource(R.string.static_gateway)) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = staticGateway.isBlank(),
                    supportingText = {
                        if (staticGateway.isBlank()) {
                            Text("Gateway não pode ficar em branco", color = MaterialTheme.colorScheme.error)
                        }
                    }
                )
                OutlinedTextField(
                    value = staticDns1,
                    onValueChange = { staticDns1 = it },
                    label = { Text(stringResource(R.string.static_dns1)) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = staticDns1.isBlank(),
                    supportingText = {
                        if (staticDns1.isBlank()) {
                            Text("DNS 1 não pode ficar em branco", color = MaterialTheme.colorScheme.error)
                        }
                    }
                )
                OutlinedTextField(
                    value = staticDns2,
                    onValueChange = { staticDns2 = it },
                    label = { Text(stringResource(R.string.static_dns2)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = {
                    isProcessingWAN = true
                    scope.launch {
                        // Aplicar configurações WAN (apenas stage, sem commit/restart)
                        when (wanType) {
                            "dhcp" -> RouterManagementCommands.configureWanDHCP()
                            "pppoe" -> RouterManagementCommands.configureWanPPPoE(pppoeUser, pppoePass)
                            "static" -> RouterManagementCommands.configureWanStatic(staticIp, staticMask, staticGateway, staticDns1, staticDns2)
                        }
                        // Avançar para WiFi
                        wifiInterfaces = RouterManagementCommands.getWifiInterfaces()
                        wifiInterfaces?.forEach { iface ->
                            if (iface.networks.isNotEmpty()) {
                                val net = iface.networks[0]
                                wifiConfigs[net.section] = Triple(net.ssid, "", "psk2")
                            }
                        }
                        isProcessingWAN = false
                        step = 2
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = isWanValid && !isProcessingWAN
            ) {
                if (isProcessingWAN) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(stringResource(R.string.btn_next))
                }
            }
        }
    } else if (step == 2) {
        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.setup_wifi_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.setup_wifi_desc), style = MaterialTheme.typography.bodyMedium)

            wifiInterfaces?.forEach { iface ->
                if (iface.networks.isNotEmpty()) {
                    val network = iface.networks[0]

                    // Inicializa se não existir
                    if (!wifiConfigs.containsKey(network.section)) {
                        wifiConfigs[network.section] = Triple(network.ssid, "", "psk2")
                    }
                    val currentConfig = wifiConfigs[network.section]!!
                    val (ssid, key, encryption) = currentConfig

                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha=0.3f))) {
                        Column(Modifier.padding(16.dp)) {
                            Text("${iface.frequencyBand}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(8.dp))

                            // SSID
                            OutlinedTextField(
                                value = ssid,
                                onValueChange = {
                                    wifiConfigs[network.section] = Triple(it, key, encryption)
                                    ssidTouchedStates[network.section] = true
                                },
                                label = { Text("SSID") },
                                modifier = Modifier.fillMaxWidth(),
                                isError = (ssidTouchedStates[network.section] ?: false) && ssid.isBlank(),
                                supportingText = {
                                    if ((ssidTouchedStates[network.section] ?: false) && ssid.isBlank()) {
                                        Text("SSID não pode ficar em branco", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            )
                            Spacer(Modifier.height(8.dp))

                            // Criptografia
                            val encryptionOptions = mapOf(
                                "Sem Senha (Aberto)" to "none",
                                "WPA2-PSK" to "psk2",
                                "WPA3-SAE" to "sae",
                                "WPA2-PSK/WPA3-SAE (Misto)" to "sae-mixed",
                                "WPA-PSK" to "psk"
                            )
                            val encryptionLabels = encryptionOptions.keys.toList()
                            val currentEncLabel = encryptionOptions.entries.find { it.value == encryption }?.key ?: encryption

                            DropdownSelector(
                                label = stringResource(R.string.security_label),
                                options = encryptionLabels,
                                selectedOption = currentEncLabel,
                                onOptionSelected = { label ->
                                    val newEnc = encryptionOptions[label] ?: "none"
                                    wifiConfigs[network.section] = Triple(ssid, key, newEnc)
                                }
                            )
                            Spacer(Modifier.height(8.dp))

                            // Senha
                            if (encryption != "none") {
                                OutlinedTextField(
                                    value = key,
                                    onValueChange = {
                                        wifiConfigs[network.section] = Triple(ssid, it, encryption)
                                        keyTouchedStates[network.section] = true
                                    },
                                    label = { Text("Senha (Min 8 chars)") },
                                    modifier = Modifier.fillMaxWidth(),
                                    visualTransformation = PasswordVisualTransformation(),
                                    isError = (keyTouchedStates[network.section] ?: false) && (key.length < 8 || key.length > 63),
                                    supportingText = {
                                        if ((keyTouchedStates[network.section] ?: false)) {
                                            if (key.length < 8) {
                                                Text("Senha deve ter pelo menos 8 caracteres", color = MaterialTheme.colorScheme.error)
                                            } else if (key.length > 63) {
                                                Text("Senha deve ter no máximo 63 caracteres", color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    isProcessingWiFi = true
                    scope.launch {
                        wifiInterfaces?.forEach { iface ->
                            if (iface.networks.isNotEmpty()) {
                                val network = iface.networks[0]
                                val config = wifiConfigs[network.section]
                                if (config != null) {
                                    val (ssid, key, encryption) = config
                                    // Guardar SSID para a tela de aviso
                                    if (finalSsidToConnect.isEmpty()) finalSsidToConnect = ssid
                                    // Stage wifi settings
                                    RouterManagementCommands.updateWifiCredentials(iface.radio, network.section, ssid, key, encryption)
                                }
                            }
                        }

                        // Aplicar TODAS as mudanças (WAN e WiFi) agora, reiniciar network e recarregar wifi
                        RouterManagementCommands.applyQuickSetupChanges()
                        isProcessingWiFi = false
                        step = 3
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = isWiFiValid && !isProcessingWiFi
            ) {
                if (isProcessingWiFi) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(stringResource(R.string.btn_save_changes))
                }
            }
        }
    } else if (step == 3) {
        VerificationScreen(
            ssidName = finalSsidToConnect,
            onRetry = { step = 0 },
            onIgnore = onFinished,
            onSuccess = onFinished
        )
    }
}

@Composable
fun VerificationScreen(ssidName: String, onRetry: () -> Unit, onIgnore: () -> Unit, onSuccess: () -> Unit) {
    var timeLeft by remember { mutableIntStateOf(30) }
    var status by remember { mutableStateOf("waiting") } // waiting, prompt, checking, success, fail
    var showConnectDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        // Corrotina para o timer visual
        launch {
            while (timeLeft > 0) {
                delay(1000)
                timeLeft--
            }
            // Ao terminar o tempo, muda o status para 'prompt' e exibe o diálogo
            status = "prompt"
            showConnectDialog = true
        }

        // Corrotina para monitoramento passivo (tentar manter SSH vivo se possível)
        launch {
            val endTime = System.currentTimeMillis() + 30000
            while (System.currentTimeMillis() < endTime) {
                if (!RouterManagementCommands.isSessionActive()) {
                    RouterManagementCommands.attemptReconnect()
                }
                delay(1000)
            }
        }
    }

    // Monitora mudança de status para iniciar verificação
    LaunchedEffect(status) {
        if (status == "checking") {
            // Última tentativa de garantir SSH antes do ping
            if (!RouterManagementCommands.isSessionActive()) {
                RouterManagementCommands.attemptReconnect()
            }

            val hasNet = RouterManagementCommands.checkInternetConnection()
            status = if (hasNet) "success" else "fail"
        }
    }

    if (showConnectDialog) {
        AlertDialog(
            onDismissRequest = { /* Não pode dispensar sem confirmar */ },
            title = { Text("Conecte-se ao Wi-Fi") },
            text = {
                Text("As configurações foram aplicadas. Por favor, vá nas configurações do seu celular e conecte-se à rede Wi-Fi '${if(ssidName.isNotEmpty()) ssidName else "configurada"}' para continuar.\n\nClique em OK quando estiver conectado.")
            },
            confirmButton = {
                Button(onClick = {
                    showConnectDialog = false
                    status = "checking" // Gatilho explícito para iniciar o teste
                }) {
                    Text("OK")
                }
            }
        )
    }

    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (status == "waiting") {
            CircularProgressIndicator(modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.applying_settings), style = MaterialTheme.typography.titleLarge)
            Text("$timeLeft s", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
        } else if (status == "prompt") {
            // Estado visual enquanto aguarda o usuário no diálogo
            CircularProgressIndicator(modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(24.dp))
            Text("Aguardando confirmação...", style = MaterialTheme.typography.titleLarge)
        } else if (status == "checking") {
            CircularProgressIndicator(modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.verifying_internet), style = MaterialTheme.typography.titleLarge)
        } else if (status == "success") {
            Icon(Icons.Default.CheckCircle, null, Modifier.size(80.dp), tint = Color(0xFF4CAF50))
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.setup_success), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(32.dp))
            Button(onClick = onSuccess, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.btn_finish))
            }
        } else if (status == "fail") {
            Icon(Icons.Default.Error, null, Modifier.size(80.dp), tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.setup_fail), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(32.dp))
            Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.btn_retry))
            }
            TextButton(onClick = onIgnore, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.btn_ignore))
            }
        }
    }
}

@Composable
fun ModeSelectionCard(title: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        ),
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(16.dp))
            Text(title, fontWeight = FontWeight.Bold, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.weight(1f))
            RadioButton(selected = selected, onClick = onClick)
        }
    }
}

// -----------------------------------------------------------------------------------------
// COMPONENTES EXISTENTES (ATUALIZADOS)
// -----------------------------------------------------------------------------------------

@Composable
fun SsidSettingsScreen(target: EditSsidTarget, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var config by remember { mutableStateOf<RouterManagementCommands.SsidConfig?>(null) }
    var availableNetworks by remember { mutableStateOf<List<String>>(emptyList()) }
    var isSaving by remember { mutableStateOf(false) }
    var passwordVisible by remember { mutableStateOf(false) }
    var passwordTouched by remember { mutableStateOf(false) }
    var ssidTouched by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(target) {
        coroutineScope {
            val c = async { RouterManagementCommands.getSsidConfig(target.sectionFullName) }
            val n = async { RouterManagementCommands.getAvailableNetworks() }
            config = c.await()
            availableNetworks = n.await()
        }
    }

    if (config == null) {
        LoadingState(stringResource(R.string.reading_ssid_config))
    } else {
        val isNetworkOpen = config!!.encryption == "none"
        val passwordLength = config!!.key.length
        val isPasswordValid = isNetworkOpen || (passwordLength in 8..63)
        val isSsidValid = config!!.ssid.isNotBlank()
        val mobilityDomainRegex = Regex("^[0-9A-Fa-f]{4}$")
        val isMobilityDomainValid = config!!.mobilityDomain.matches(mobilityDomainRegex)

        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            CardSwitchRow(
                title = stringResource(R.string.enable_wifi),
                subtitle = if (config!!.disabled) stringResource(R.string.network_off) else stringResource(R.string.network_on),
                checked = !config!!.disabled,
                onCheckedChange = { isEnabled -> config = config!!.copy(disabled = !isEnabled) }
            )

            HorizontalDivider()

            OutlinedTextField(
                value = config!!.ssid,
                onValueChange = { config = config!!.copy(ssid = it); ssidTouched = true },
                label = { Text(stringResource(R.string.ssid_label)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !config!!.disabled,
                isError = ssidTouched && config!!.ssid.isBlank()
            )

            // NOVO: Seletor de Rede (Network Interface)
            DropdownSelector(
                label = stringResource(R.string.network_interface_label),
                options = availableNetworks,
                selectedOption = config!!.network,
                onOptionSelected = { config = config!!.copy(network = it) }
            )

            if (!config!!.disabled) {
                val encryptionOptions = mapOf(
                    "Sem Senha (Aberto)" to "none", "WPA2-PSK" to "psk2", "WPA3-SAE" to "sae",
                    "WPA2-PSK/WPA3-SAE (Misto)" to "sae-mixed", "WPA-PSK" to "psk"
                )
                val encryptionLabels = encryptionOptions.keys.toList()
                val currentEncLabel = encryptionOptions.entries.find { it.value == config!!.encryption }?.key ?: config!!.encryption

                DropdownSelector(
                    label = stringResource(R.string.security_label),
                    options = encryptionLabels,
                    selectedOption = currentEncLabel,
                    onOptionSelected = { label -> config = config!!.copy(encryption = encryptionOptions[label] ?: "none") }
                )

                if (!isNetworkOpen) {
                    OutlinedTextField(
                        value = config!!.key,
                        onValueChange = { config = config!!.copy(key = it); passwordTouched = true },
                        label = { Text(stringResource(R.string.wifi_password)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = !isPasswordValid && passwordTouched,
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff, contentDescription = null)
                            }
                        }
                    )
                }

                CardSwitchRow(
                    title = stringResource(R.string.hide_ssid),
                    subtitle = stringResource(R.string.hide_ssid_desc),
                    checked = config!!.hidden,
                    onCheckedChange = { config = config!!.copy(hidden = it) }
                )

                CardSwitchRow(
                    title = stringResource(R.string.isolate_clients),
                    subtitle = stringResource(R.string.isolate_desc),
                    checked = config!!.isolate,
                    onCheckedChange = { config = config!!.copy(isolate = it) }
                )

                HorizontalDivider()
                Text(stringResource(R.string.roaming_header), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)

                CardSwitchRow(
                    title = stringResource(R.string.enable_80211r),
                    subtitle = "",
                    checked = config!!.ieee80211r,
                    onCheckedChange = { config = config!!.copy(ieee80211r = it) }
                )

                if (config!!.ieee80211r) {
                    Card(modifier = Modifier.fillMaxWidth().padding(start = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f))) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(value = config!!.nasid, onValueChange = { config = config!!.copy(nasid = it) }, label = { Text(stringResource(R.string.nas_id_label)) }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = config!!.mobilityDomain, onValueChange = { config = config!!.copy(mobilityDomain = it.uppercase().take(4)) }, label = { Text(stringResource(R.string.mobility_domain_label)) }, modifier = Modifier.fillMaxWidth(), isError = !isMobilityDomainValid)
                            CardSwitchRow(title = stringResource(R.string.enable_80211k), subtitle = "", checked = config!!.ieee80211k, onCheckedChange = { config = config!!.copy(ieee80211k = it) })
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = { showDeleteDialog = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                shape = RoundedCornerShape(12.dp)
            ) { Text(stringResource(R.string.delete_ssid_btn)) }

            Button(
                onClick = {
                    isSaving = true
                    scope.launch {
                        val success = RouterManagementCommands.saveSsidConfig(config!!)
                        isSaving = false
                        if (success) { Toast.makeText(context, R.string.save_ssid_success, Toast.LENGTH_LONG).show(); onSaved() }
                        else Toast.makeText(context, R.string.save_ssid_error, Toast.LENGTH_LONG).show()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                enabled = !isSaving && isSsidValid && (config!!.disabled || (isPasswordValid && (!config!!.ieee80211r || isMobilityDomainValid))),
                shape = RoundedCornerShape(16.dp)
            ) { if (isSaving) CircularProgressIndicator(modifier = Modifier.size(24.dp)) else Text(stringResource(R.string.btn_save_changes)) }
        }
    }
    if (showDeleteDialog && config != null) {
        DeleteConfirmationDialog(ssidName = config!!.ssid, onConfirm = {
            showDeleteDialog = false; isSaving = true
            scope.launch { if (RouterManagementCommands.deleteSsid(config!!.section)) { onSaved() } }
        }, onDismiss = { showDeleteDialog = false })
    }
}

@Composable
fun DeleteConfirmationDialog(ssidName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    var ticks by remember { mutableIntStateOf(15) }
    LaunchedEffect(Unit) { while (ticks > 0) { delay(1000); ticks-- } }
    AlertDialog(
        onDismissRequest = {}, title = { Text(stringResource(R.string.delete_ssid_title, ssidName)) },
        text = { if (ticks > 0) Text(stringResource(R.string.delete_ssid_msg, ticks)) else Text(stringResource(R.string.delete_ssid_msg_ready)) },
        confirmButton = { Button(onClick = onConfirm, enabled = ticks == 0, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text(stringResource(R.string.btn_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel_caps)) } }
    )
}

@Composable
fun CardSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
            Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.Bold); if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall) }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
fun RadioSettingsScreen(target: EditRadioTarget, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var config by remember { mutableStateOf<RouterManagementCommands.RadioConfig?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(target) {
        withContext(Dispatchers.IO) {
            config = RouterManagementCommands.getRadioConfig(target.radioName, target.ifaceSection)
        }
    }

    if (config == null) { LoadingState(stringResource(R.string.reading_radio_config)) } else {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            DropdownSelector(label = stringResource(R.string.wifi_channel), options = config!!.supportedChannels, selectedOption = config!!.channel, onOptionSelected = { config = config!!.copy(channel = it) })
            DropdownSelector(label = stringResource(R.string.channel_width), options = config!!.supportedHtModes, selectedOption = config!!.htmode, onOptionSelected = { config = config!!.copy(htmode = it) })

            val currentCountryName = RouterManagementCommands.countryList.find { it.code == config!!.countryCode }?.name ?: "Driver Default"
            val countryNames = RouterManagementCommands.countryList.map { it.name }
            DropdownSelector(label = stringResource(R.string.country_code_label), options = countryNames, selectedOption = currentCountryName, onOptionSelected = { name -> config = config!!.copy(countryCode = RouterManagementCommands.countryList.find { it.name == name }?.code ?: "") })

            CardSwitchRow(title = stringResource(R.string.wmm_mode), subtitle = stringResource(R.string.wmm_desc), checked = config!!.wmm, onCheckedChange = { config = config!!.copy(wmm = it) })

            Button(onClick = { isSaving = true; scope.launch { if (RouterManagementCommands.saveRadioConfig(config!!)) { onSaved() } } }, modifier = Modifier.fillMaxWidth().height(56.dp), enabled = !isSaving) {
                if (isSaving) CircularProgressIndicator(modifier = Modifier.size(24.dp)) else Text(stringResource(R.string.btn_save_radio))
            }
        }
    }
}

@Composable
fun FirmwareUpdateScreen(onRebootRequired: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var keepSettings by remember { mutableStateOf(true) }
    var isUploading by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> selectedUri = uri }

    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Button(onClick = { launcher.launch("*/*") }) { Text(stringResource(R.string.select_firmware_file)) }
        if (selectedUri != null) Text(selectedUri!!.path ?: "Arquivo selecionado")

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = keepSettings, onCheckedChange = { keepSettings = it })
            Text(stringResource(R.string.keep_settings))
        }

        if (isUploading) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())

        Button(onClick = {
            if (selectedUri != null) {
                isUploading = true
                scope.launch {
                    val stream = context.contentResolver.openInputStream(selectedUri!!)
                    if (stream != null) {
                        val success = RouterManagementCommands.uploadFile(stream, "/tmp/firmware.bin") { p -> progress = p }
                        if (success) {
                            RouterManagementCommands.runSysupgrade("/tmp/firmware.bin", keepSettings)
                            onRebootRequired()
                        }
                    }
                }
            }
        }, enabled = !isUploading && selectedUri != null) {
            Text(stringResource(R.string.start_update))
        }
    }
}

@Composable
fun RebootTimerScreen(seconds: Int) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(stringResource(R.string.rebooting_title), style = MaterialTheme.typography.headlineMedium)
            Text("$seconds s", style = MaterialTheme.typography.displayMedium)
        }
    }
}

@Composable
fun LoadingState(msg: String) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(); Text(msg) } } }

@Composable
fun EmptyState(msg: String) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(msg) } }

@Composable
fun InfoCard(title: String, subtitle: String, icon: ImageVector, color: Color, label: String) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(modifier = Modifier.size(44.dp), shape = RoundedCornerShape(12.dp), color = color.copy(alpha = 0.1f)) { Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = color) } }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.Bold); Text(subtitle, style = MaterialTheme.typography.bodySmall) }
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = color)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DropdownSelector(label: String, options: List<String>, selectedOption: String, onOptionSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(value = selectedOption, onValueChange = {}, readOnly = true, label = { Text(label) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) }, modifier = Modifier.menuAnchor().fillMaxWidth(), shape = RoundedCornerShape(12.dp))
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { onOptionSelected(option); expanded = false }) }
        }
    }
}