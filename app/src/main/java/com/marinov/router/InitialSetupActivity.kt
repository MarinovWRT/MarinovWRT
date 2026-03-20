package com.marinov.router

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.launch

// -----------------------------------------------------------------------------------------
// ACTIVITY
// -----------------------------------------------------------------------------------------

class InitialSetupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val darkTheme = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()) {
                InitialSetupActivityScreen(onBack = { finish() })
            }
        }
    }
}

// -----------------------------------------------------------------------------------------
// TELA RAIZ
// -----------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InitialSetupActivityScreen(onBack: () -> Unit) {
    // Nota: Não adicionamos ConnectionMonitor aqui porque o wizard executa
    // attemptReconnect internamente, o que tornaria o monitor incorreto.

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.quick_setup_title)) },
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
            InitialSetupWizard(onFinished = onBack)
        }
    }
}

// -----------------------------------------------------------------------------------------
// WIZARD: CONFIGURAÇÃO INICIAL COMPLETA
// -----------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InitialSetupWizard(onFinished: () -> Unit) {
    var step by remember { mutableIntStateOf(0) } // 0: Mode, 1: WAN, 2: Wi-Fi, 3: Verifying
    val scope = rememberCoroutineScope()

    var isProcessingWAN by remember { mutableStateOf(false) }
    var isProcessingWiFi by remember { mutableStateOf(false) }

    // Etapa 0 – Modo
    var selectedMode by remember { mutableStateOf("router") }

    // Etapa 1 – WAN
    var wanType by remember { mutableStateOf("dhcp") }
    var pppoeUser by remember { mutableStateOf("") }
    var pppoePass by remember { mutableStateOf("") }
    var staticIp by remember { mutableStateOf("") }
    var staticMask by remember { mutableStateOf("255.255.255.0") }
    var staticGateway by remember { mutableStateOf("") }
    var staticDns1 by remember { mutableStateOf("8.8.8.8") }
    var staticDns2 by remember { mutableStateOf("1.1.1.1") }

    val isWanValid = when (wanType) {
        "dhcp" -> true
        "pppoe" -> pppoeUser.isNotBlank() && pppoePass.isNotBlank()
        "static" -> staticIp.isNotBlank() && staticMask.isNotBlank() &&
                staticGateway.isNotBlank() && staticDns1.isNotBlank()
        else -> false
    }

    // Etapa 2 – Wi-Fi
    var wifiInterfaces by remember { mutableStateOf<List<RouterManagementCommands.WifiInterface>?>(null) }
    val wifiConfigs = remember { mutableStateMapOf<String, Triple<String, String, String>>() }
    val ssidTouchedStates = remember { mutableStateMapOf<String, Boolean>() }
    val keyTouchedStates = remember { mutableStateMapOf<String, Boolean>() }

    val isWiFiValid by derivedStateOf {
        wifiConfigs.all { (_, config) ->
            val (ssid, key, encryption) = config
            ssid.isNotBlank() && (encryption == "none" || key.length in 8..63)
        }
    }

    var finalSsidToConnect by remember { mutableStateOf("") }

    fun checkInternetAndProceed() {
        scope.launch {
            val hasNet = RouterManagementCommands.checkInternetConnection()
            if (hasNet) {
                step = 2
                wifiInterfaces = RouterManagementCommands.getWifiInterfaces()
                wifiInterfaces?.forEach { iface ->
                    if (iface.networks.isNotEmpty()) {
                        val net = iface.networks[0]
                        wifiConfigs[net.section] = Triple(net.ssid, "", "psk2")
                    }
                }
            } else {
                step = 1
            }
        }
    }

    // ── Etapa 0: Seleção de Modo ────────────────────────────────────────────────────────────
    if (step == 0) {
        Column(
            Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                stringResource(R.string.setup_mode_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            ModeSelectionCard(
                title = stringResource(R.string.mode_router),
                icon = Icons.Default.Router,
                selected = selectedMode == "router"
            ) { selectedMode = "router" }
            ModeSelectionCard(
                title = stringResource(R.string.mode_ap),
                icon = Icons.Default.SettingsEthernet,
                selected = selectedMode == "ap"
            ) { selectedMode = "ap" }
            ModeSelectionCard(
                title = stringResource(R.string.mode_repeater),
                icon = Icons.Default.WifiTethering,
                selected = selectedMode == "repeater"
            ) { selectedMode = "repeater" }

            Button(
                onClick = { if (selectedMode == "router") checkInternetAndProceed() },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                enabled = selectedMode == "router"
            ) {
                Text(stringResource(R.string.btn_next))
            }
        }

        // ── Etapa 1: Tipo de WAN ────────────────────────────────────────────────────────────────
    } else if (step == 1) {
        Column(
            Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                stringResource(R.string.wan_type_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                FilterChip(
                    selected = wanType == "dhcp",
                    onClick = { wanType = "dhcp" },
                    label = { Text("DHCP") }
                )
                FilterChip(
                    selected = wanType == "pppoe",
                    onClick = { wanType = "pppoe" },
                    label = { Text("PPPoE") }
                )
                FilterChip(
                    selected = wanType == "static",
                    onClick = { wanType = "static" },
                    label = { Text("Static IP") }
                )
            }

            if (wanType == "pppoe") {
                OutlinedTextField(
                    value = pppoeUser,
                    onValueChange = { pppoeUser = it },
                    label = { Text(stringResource(R.string.pppoe_user)) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = pppoeUser.isBlank(),
                    supportingText = {
                        if (pppoeUser.isBlank())
                            Text(
                                "Usuário não pode ficar em branco",
                                color = MaterialTheme.colorScheme.error
                            )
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
                        if (pppoePass.isBlank())
                            Text(
                                "Senha não pode ficar em branco",
                                color = MaterialTheme.colorScheme.error
                            )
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
                        if (staticIp.isBlank())
                            Text("IP não pode ficar em branco", color = MaterialTheme.colorScheme.error)
                    }
                )
                OutlinedTextField(
                    value = staticMask,
                    onValueChange = { staticMask = it },
                    label = { Text(stringResource(R.string.static_mask)) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = staticMask.isBlank(),
                    supportingText = {
                        if (staticMask.isBlank())
                            Text(
                                "Máscara não pode ficar em branco",
                                color = MaterialTheme.colorScheme.error
                            )
                    }
                )
                OutlinedTextField(
                    value = staticGateway,
                    onValueChange = { staticGateway = it },
                    label = { Text(stringResource(R.string.static_gateway)) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = staticGateway.isBlank(),
                    supportingText = {
                        if (staticGateway.isBlank())
                            Text(
                                "Gateway não pode ficar em branco",
                                color = MaterialTheme.colorScheme.error
                            )
                    }
                )
                OutlinedTextField(
                    value = staticDns1,
                    onValueChange = { staticDns1 = it },
                    label = { Text(stringResource(R.string.static_dns1)) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = staticDns1.isBlank(),
                    supportingText = {
                        if (staticDns1.isBlank())
                            Text(
                                "DNS 1 não pode ficar em branco",
                                color = MaterialTheme.colorScheme.error
                            )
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
                        when (wanType) {
                            "dhcp" -> RouterManagementCommands.configureWanDHCP()
                            "pppoe" -> RouterManagementCommands.configureWanPPPoE(
                                pppoeUser,
                                pppoePass
                            )
                            "static" -> RouterManagementCommands.configureWanStatic(
                                staticIp,
                                staticMask,
                                staticGateway,
                                staticDns1,
                                staticDns2
                            )
                        }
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
                if (isProcessingWAN)
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                else
                    Text(stringResource(R.string.btn_next))
            }
        }

        // ── Etapa 2: Configuração Wi-Fi ─────────────────────────────────────────────────────────
    } else if (step == 2) {
        Column(
            Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                stringResource(R.string.setup_wifi_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                stringResource(R.string.setup_wifi_desc),
                style = MaterialTheme.typography.bodyMedium
            )

            wifiInterfaces?.forEach { iface ->
                if (iface.networks.isNotEmpty()) {
                    val network = iface.networks[0]

                    if (!wifiConfigs.containsKey(network.section)) {
                        wifiConfigs[network.section] = Triple(network.ssid, "", "psk2")
                    }
                    val currentConfig = wifiConfigs[network.section]!!
                    val (ssid, key, encryption) = currentConfig

                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                        )
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                "${iface.frequencyBand}",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(8.dp))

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
                                    if ((ssidTouchedStates[network.section] ?: false) && ssid.isBlank())
                                        Text(
                                            "SSID não pode ficar em branco",
                                            color = MaterialTheme.colorScheme.error
                                        )
                                }
                            )
                            Spacer(Modifier.height(8.dp))

                            val encryptionOptions = mapOf(
                                "Sem Senha (Aberto)" to "none",
                                "WPA2-PSK" to "psk2",
                                "WPA3-SAE" to "sae",
                                "WPA2-PSK/WPA3-SAE (Misto)" to "sae-mixed",
                                "WPA-PSK" to "psk"
                            )
                            val encryptionLabels = encryptionOptions.keys.toList()
                            val currentEncLabel =
                                encryptionOptions.entries.find { it.value == encryption }?.key
                                    ?: encryption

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
                                    isError = (keyTouchedStates[network.section] ?: false) &&
                                            (key.length < 8 || key.length > 63),
                                    supportingText = {
                                        if (keyTouchedStates[network.section] ?: false) {
                                            when {
                                                key.length < 8 -> Text(
                                                    "Senha deve ter pelo menos 8 caracteres",
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                                key.length > 63 -> Text(
                                                    "Senha deve ter no máximo 63 caracteres",
                                                    color = MaterialTheme.colorScheme.error
                                                )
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
                                    val (ssid, key, enc) = config
                                    if (finalSsidToConnect.isEmpty()) finalSsidToConnect = ssid
                                    RouterManagementCommands.updateWifiCredentials(
                                        iface.radio,
                                        network.section,
                                        ssid,
                                        key,
                                        enc
                                    )
                                }
                            }
                        }
                        RouterManagementCommands.applyQuickSetupChanges()
                        isProcessingWiFi = false
                        step = 3
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = isWiFiValid && !isProcessingWiFi
            ) {
                if (isProcessingWiFi)
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                else
                    Text(stringResource(R.string.btn_save_changes))
            }
        }

        // ── Etapa 3: Verificação ────────────────────────────────────────────────────────────────
    } else if (step == 3) {
        VerificationScreen(
            ssidName = finalSsidToConnect,
            onRetry = { step = 0 },
            onIgnore = onFinished,
            onSuccess = onFinished
        )
    }
}

// -----------------------------------------------------------------------------------------
// TELA: VERIFICAÇÃO DE INTERNET PÓS-SETUP
// -----------------------------------------------------------------------------------------

@Composable
fun VerificationScreen(
    ssidName: String,
    onRetry: () -> Unit,
    onIgnore: () -> Unit,
    onSuccess: () -> Unit
) {
    var timeLeft by remember { mutableIntStateOf(30) }
    var status by remember { mutableStateOf("waiting") }
    var showConnectDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        // Timer visual
        launch {
            while (timeLeft > 0) {
                kotlinx.coroutines.delay(1000)
                timeLeft--
            }
            status = "prompt"
            showConnectDialog = true
        }

        // Tentativa passiva de manter SSH vivo
        launch {
            val endTime = System.currentTimeMillis() + 30000
            while (System.currentTimeMillis() < endTime) {
                if (!RouterManagementCommands.isSessionActive()) {
                    RouterManagementCommands.attemptReconnect()
                }
                kotlinx.coroutines.delay(1000)
            }
        }
    }

    LaunchedEffect(status) {
        if (status == "checking") {
            if (!RouterManagementCommands.isSessionActive()) {
                RouterManagementCommands.attemptReconnect()
            }
            val hasNet = RouterManagementCommands.checkInternetConnection()
            status = if (hasNet) "success" else "fail"
        }
    }

    if (showConnectDialog) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Conecte-se ao Wi-Fi") },
            text = {
                Text(
                    "As configurações foram aplicadas. Por favor, vá nas configurações do seu " +
                            "celular e conecte-se à rede Wi-Fi '${
                                if (ssidName.isNotEmpty()) ssidName else "configurada"
                            }' para continuar.\n\nClique em OK quando estiver conectado."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showConnectDialog = false
                    status = "checking"
                }) {
                    Text("OK")
                }
            }
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when (status) {
            "waiting" -> {
                CircularProgressIndicator(modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(24.dp))
                Text(
                    stringResource(R.string.applying_settings),
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    "$timeLeft s",
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            "prompt" -> {
                CircularProgressIndicator(modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(24.dp))
                Text(
                    "Aguardando confirmação...",
                    style = MaterialTheme.typography.titleLarge
                )
            }
            "checking" -> {
                CircularProgressIndicator(modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(24.dp))
                Text(
                    stringResource(R.string.verifying_internet),
                    style = MaterialTheme.typography.titleLarge
                )
            }
            "success" -> {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(80.dp),
                    tint = Color(0xFF4CAF50)
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.setup_success),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(32.dp))
                Button(onClick = onSuccess, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.btn_finish))
                }
            }
            "fail" -> {
                Icon(
                    Icons.Default.Error,
                    contentDescription = null,
                    modifier = Modifier.size(80.dp),
                    tint = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.setup_fail),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center
                )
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
}

// -----------------------------------------------------------------------------------------
// COMPOSABLE: CARD DE SELEÇÃO DE MODO
// -----------------------------------------------------------------------------------------

@Composable
fun ModeSelectionCard(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (selected)
                MaterialTheme.colorScheme.primaryContainer
            else
                MaterialTheme.colorScheme.surface
        ),
        border = if (selected) null
        else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected)
                    MaterialTheme.colorScheme.onPrimaryContainer
                else
                    MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.width(16.dp))
            Text(
                title,
                fontWeight = FontWeight.Bold,
                color = if (selected)
                    MaterialTheme.colorScheme.onPrimaryContainer
                else
                    MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.weight(1f))
            RadioButton(selected = selected, onClick = onClick)
        }
    }
}