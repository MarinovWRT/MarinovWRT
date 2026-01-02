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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RouterManagementActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialHostname = intent.getStringExtra("HOSTNAME") ?: "MarinovWRT"

        setContent {
            val darkTheme = isSystemInDarkTheme()
            // Solicitação de permissão (apenas para conformidade, o Picker lida com acesso a arquivo)
            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { /* No-op */ }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    // Permissão de notificação como proxy para "permissões gerais" em Android moderno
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
    DASHBOARD, WIFI_LIST, CLIENTS_LIST, FIRMWARE_UPDATE, INITIAL_SETUP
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
            // CORREÇÃO: Não verificar conexão se estiver reiniciando OU no meio do setup inicial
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
                                currentScreen == ManagementScreenState.CLIENTS_LIST -> stringResource(R.string.tab_clients)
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
                    currentScreen == ManagementScreenState.CLIENTS_LIST -> ClientsTab()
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
                        onOpenClients = { currentScreen = ManagementScreenState.CLIENTS_LIST },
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
    onOpenClients: () -> Unit,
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
            Triple(stringResource(R.string.tab_clients), Icons.Default.Devices, onOpenClients),
            Triple(stringResource(R.string.firmware_update_title), Icons.Default.SystemUpdate, onOpenFirmware),
            Triple(stringResource(R.string.reboot_router), Icons.Default.PowerSettingsNew, onReboot)
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.height(600.dp)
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

// -----------------------------------------------------------------------------------------
// NOVA TELA: Firmware Update
// -----------------------------------------------------------------------------------------

@Composable
fun FirmwareUpdateScreen(onRebootRequired: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var keepSettings by remember { mutableStateOf(true) }
    var isUploading by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf("") }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        selectedUri = uri
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.SystemUpdate, null, Modifier.size(80.dp), tint = MaterialTheme.colorScheme.primary)

        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(16.dp)) {
                Button(
                    onClick = { launcher.launch("*/*") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isUploading
                ) {
                    Icon(Icons.Default.UploadFile, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.select_firmware_file))
                }

                if (selectedUri != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(text = selectedUri!!.path ?: "Arquivo selecionado", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        CardSwitchRow(
            title = stringResource(R.string.keep_settings),
            subtitle = stringResource(R.string.keep_settings_desc),
            checked = keepSettings,
            onCheckedChange = { keepSettings = it }
        )

        if (isUploading) {
            LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth().height(8.dp))
            Text(text = statusText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }

        Button(
            onClick = {
                if (selectedUri == null) return@Button
                isUploading = true
                statusText = context.getString(R.string.uploading_firmware, 0)

                scope.launch {
                    try {
                        val inputStream = context.contentResolver.openInputStream(selectedUri!!)
                        if (inputStream != null) {
                            val uploadSuccess = RouterManagementCommands.uploadFile(inputStream, "/tmp/firmware.bin") { p ->
                                progress = p
                                statusText = context.getString(R.string.uploading_firmware, p)
                            }

                            if (uploadSuccess) {
                                statusText = context.getString(R.string.flashing_firmware)
                                RouterManagementCommands.runSysupgrade("/tmp/firmware.bin", keepSettings)
                                onRebootRequired()
                            } else {
                                Toast.makeText(context, R.string.update_error, Toast.LENGTH_LONG).show()
                                isUploading = false
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                        Toast.makeText(context, R.string.update_error, Toast.LENGTH_LONG).show()
                        isUploading = false
                    }
                }
            },
            enabled = selectedUri != null && !isUploading,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Text(stringResource(R.string.start_update))
        }
    }
}

// -----------------------------------------------------------------------------------------
// NOVA TELA: Configuração Inicial (Wizard)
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
        // IMPORTANTE: Isso APENAS tenta reconectar o SSH em background, NÃO muda o status
        // e NÃO dispara verificação de internet.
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

    // Monitora mudança de status para iniciar verificação.
    // Isso garante que o teste SÓ rode quando status == "checking",
    // que só acontece ao clicar no botão do diálogo.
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
@Composable
fun SsidSettingsScreen(target: EditSsidTarget, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var config by remember { mutableStateOf<RouterManagementCommands.SsidConfig?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var passwordVisible by remember { mutableStateOf(false) }
    var passwordTouched by remember { mutableStateOf(false) }
    var ssidTouched by remember { mutableStateOf(false) }

    var showDeleteDialog by remember { mutableStateOf(false) }

    val saveSuccessMsg = stringResource(R.string.save_ssid_success)
    val saveErrorMsg = stringResource(R.string.save_ssid_error)
    val ssidDeletedMsg = "SSID Deletado"

    LaunchedEffect(target) {
        config = RouterManagementCommands.getSsidConfig(target.sectionFullName)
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
                onValueChange = {
                    config = config!!.copy(ssid = it)
                    ssidTouched = true
                },
                label = { Text(stringResource(R.string.ssid_label)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !config!!.disabled,
                shape = RoundedCornerShape(12.dp),
                isError = ssidTouched && config!!.ssid.isBlank(),
                supportingText = {
                    if (ssidTouched && config!!.ssid.isBlank()) {
                        Text(text = "SSID não pode ficar em branco", color = MaterialTheme.colorScheme.error)
                    }
                }
            )

            if (!config!!.disabled) {
                val encryptionOptions = mapOf(
                    "Sem Senha (Aberto)" to "none",
                    "WPA2-PSK" to "psk2",
                    "WPA3-SAE" to "sae",
                    "WPA2-PSK/WPA3-SAE (Misto)" to "sae-mixed",
                    "WPA2-PSK/WPA-PSK (Misto)" to "psk-mixed",
                    "WPA-PSK" to "psk"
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
                        shape = RoundedCornerShape(12.dp),
                        trailingIcon = {
                            val image = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(imageVector = image, contentDescription = null)
                            }
                        },
                        supportingText = {
                            if (!isPasswordValid && passwordTouched) {
                                if (config!!.key.length < 8) {
                                    Text(text = "Senha deve ter pelo menos 8 caracteres", color = MaterialTheme.colorScheme.error)
                                } else if (config!!.key.length > 63) {
                                    Text(text = "Senha deve ter no máximo 63 caracteres", color = MaterialTheme.colorScheme.error)
                                }
                            } else {
                                Text(stringResource(R.string.char_count, config!!.key.length))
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
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = config!!.nasid,
                                onValueChange = { config = config!!.copy(nasid = it) },
                                label = { Text(stringResource(R.string.nas_id_label)) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp)
                            )
                            OutlinedTextField(
                                value = config!!.mobilityDomain,
                                onValueChange = { config = config!!.copy(mobilityDomain = it.uppercase().take(4)) },
                                label = { Text(stringResource(R.string.mobility_domain_label)) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                isError = !isMobilityDomainValid,
                                shape = RoundedCornerShape(12.dp),
                                supportingText = {
                                    if (!isMobilityDomainValid) {
                                        Text(stringResource(R.string.mobility_domain_error), color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            )
                            Text(stringResource(R.string.ft_protocol_label), style = MaterialTheme.typography.bodyMedium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = !config!!.ftOverDs, onClick = { config = config!!.copy(ftOverDs = false) })
                                Text(stringResource(R.string.ft_over_air), modifier = Modifier.padding(end = 16.dp))
                                RadioButton(selected = config!!.ftOverDs, onClick = { config = config!!.copy(ftOverDs = true) })
                                Text(stringResource(R.string.ft_over_ds))
                            }
                            CardSwitchRow(
                                title = stringResource(R.string.enable_80211k),
                                subtitle = "",
                                checked = config!!.ieee80211k,
                                onCheckedChange = { config = config!!.copy(ieee80211k = it) }
                            )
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
            ) {
                Text(stringResource(R.string.delete_ssid_btn))
            }

            Button(
                onClick = {
                    isSaving = true
                    scope.launch {
                        val success = RouterManagementCommands.saveSsidConfig(config!!)
                        isSaving = false
                        if (success) {
                            Toast.makeText(context, saveSuccessMsg, Toast.LENGTH_LONG).show()
                            onSaved()
                        } else {
                            Toast.makeText(context, saveErrorMsg, Toast.LENGTH_LONG).show()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                enabled = !isSaving && isSsidValid && (config!!.disabled || (isPasswordValid && (!config!!.ieee80211r || isMobilityDomainValid))),
                shape = RoundedCornerShape(16.dp)
            ) {
                if (isSaving) CircularProgressIndicator(modifier = Modifier.size(24.dp))
                else Text(stringResource(R.string.btn_save_changes))
            }
        }
    }

    if (showDeleteDialog && config != null) {
        DeleteConfirmationDialog(
            ssidName = config!!.ssid,
            onConfirm = {
                showDeleteDialog = false
                isSaving = true
                scope.launch {
                    val success = RouterManagementCommands.deleteSsid(config!!.section)
                    isSaving = false
                    if (success) {
                        Toast.makeText(context, ssidDeletedMsg, Toast.LENGTH_SHORT).show()
                        onSaved()
                    }
                }
            },
            onDismiss = { showDeleteDialog = false }
        )
    }
}

@Composable
fun DeleteConfirmationDialog(ssidName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    var ticks by remember { mutableIntStateOf(15) }
    LaunchedEffect(Unit) {
        while (ticks > 0) {
            delay(1000)
            ticks--
        }
    }
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.delete_ssid_title, ssidName), color = MaterialTheme.colorScheme.error) },
        text = {
            if (ticks > 0) Text(stringResource(R.string.delete_ssid_msg, ticks))
            else Text(stringResource(R.string.delete_ssid_msg_ready))
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = ticks == 0,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text(stringResource(R.string.btn_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel_caps)) }
        }
    )
}

@Composable
fun CardSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold)
                if (subtitle.isNotEmpty()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                }
            }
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

    val saveRadioSuccessMsg = stringResource(R.string.save_radio_success)
    val saveRadioErrorMsg = stringResource(R.string.save_radio_error)

    LaunchedEffect(target) {
        config = RouterManagementCommands.getRadioConfig(target.radioName, target.ifaceSection)
    }

    if (config == null) {
        LoadingState(stringResource(R.string.reading_radio_config))
    } else {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            DropdownSelector(
                label = stringResource(R.string.wifi_channel),
                options = config!!.supportedChannels,
                selectedOption = config!!.channel,
                onOptionSelected = { config = config!!.copy(channel = it) }
            )
            DropdownSelector(
                label = stringResource(R.string.channel_width),
                options = config!!.supportedHtModes,
                selectedOption = config!!.htmode,
                onOptionSelected = { config = config!!.copy(htmode = it) }
            )

            val currentCountryName = RouterManagementCommands.countryList
                .find { it.code == config!!.countryCode }?.name ?: "Driver Default"

            val countryNames = RouterManagementCommands.countryList.map { it.name }

            DropdownSelector(
                label = stringResource(R.string.country_code_label),
                options = countryNames,
                selectedOption = currentCountryName,
                onOptionSelected = { selectedName ->
                    val selectedCode = RouterManagementCommands.countryList
                        .find { it.name == selectedName }?.code ?: ""
                    config = config!!.copy(countryCode = selectedCode)
                }
            )

            CardSwitchRow(
                title = stringResource(R.string.wmm_mode),
                subtitle = stringResource(R.string.wmm_desc),
                checked = config!!.wmm,
                onCheckedChange = { config = config!!.copy(wmm = it) }
            )
            Button(
                onClick = {
                    isSaving = true
                    scope.launch {
                        val success = RouterManagementCommands.saveRadioConfig(config!!)
                        isSaving = false
                        if (success) {
                            Toast.makeText(context, saveRadioSuccessMsg, Toast.LENGTH_LONG).show()
                            onSaved()
                        } else {
                            Toast.makeText(context, saveRadioErrorMsg, Toast.LENGTH_LONG).show()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                enabled = !isSaving,
                shape = RoundedCornerShape(16.dp)
            ) {
                if (isSaving) CircularProgressIndicator(modifier = Modifier.size(24.dp))
                else Text(stringResource(R.string.btn_save_radio))
            }
        }
    }
}

@Composable
fun RebootTimerScreen(seconds: Int) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.rebooting_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(48.dp))
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(200.dp)) {
                CircularProgressIndicator(
                    progress = { seconds / 120f },
                    modifier = Modifier.fillMaxSize(),
                    strokeWidth = 12.dp,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Text(
                    text = stringResource(R.string.seconds_short, seconds),
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(48.dp))
            Text(
                text = stringResource(R.string.rebooting_wait),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiTab(onEditRadio: (String, String, String) -> Unit, onEditSsid: (String, String) -> Unit) {
    var radios by remember { mutableStateOf<List<RouterManagementCommands.WifiInterface>?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        scope.launch {
            radios = RouterManagementCommands.getWifiInterfaces()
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
                Box(Modifier.fillMaxSize()) {
                    EmptyState(stringResource(R.string.no_wifi_found))
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(top = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    items(radios!!) { radio ->
                        val rawBandTag = when (radio.frequencyBand) {
                            "2.4GHz" -> "2g"
                            "5GHz" -> "5g"
                            "6GHz" -> "6g"
                            else -> "2g"
                        }
                        WifiRadioGroup(radio, rawBandTag, onEditRadio, onEditSsid)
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
            shape = RoundedCornerShape(24.dp), // Bordas mais arredondadas (Expressive)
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

@Composable
fun ClientsTab() {
    var clientList by remember { mutableStateOf<List<RouterManagementCommands.ConnectedClient>?>(null) }

    LaunchedEffect(Unit) {
        clientList = RouterManagementCommands.getConnectedClients()
    }

    if (clientList == null) {
        LoadingState(stringResource(R.string.loading_clients))
    } else if (clientList!!.isEmpty()) {
        EmptyState(stringResource(R.string.no_clients))
    } else {
        LazyColumn(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(clientList!!) { client ->
                InfoCard(
                    title = client.hostname,
                    subtitle = "IP: ${client.ip}\nMAC: ${client.mac}",
                    icon = Icons.Default.Devices,
                    color = MaterialTheme.colorScheme.primary,
                    label = "Lease"
                )
            }
        }
    }
}

@Composable
fun LoadingState(msg: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(strokeWidth = 3.dp)
            Spacer(Modifier.height(12.dp))
            Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
fun EmptyState(msg: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(msg, color = MaterialTheme.colorScheme.outline)
    }
}

@Composable
fun InfoCard(title: String, subtitle: String, icon: ImageVector, color: Color, label: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp), // Bordas mais arredondadas (Expressive)
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(modifier = Modifier.size(44.dp), shape = RoundedCornerShape(12.dp), color = color.copy(alpha = 0.1f)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = color, modifier = Modifier.size(24.dp))
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 16.sp)
            }
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Black, color = color)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DropdownSelector(label: String, options: List<String>, selectedOption: String, onOptionSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selectedOption,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = { onOptionSelected(option); expanded = false },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
        }
    }
}