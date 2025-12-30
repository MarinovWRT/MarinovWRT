package com.marinov.router

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class RouterManagementActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialHostname = intent.getStringExtra("HOSTNAME") ?: "MarinovWRT"
        setContent {
            val darkTheme = isSystemInDarkTheme()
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
    DASHBOARD, WIFI_LIST, CLIENTS_LIST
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

    // Scroll Behavior para Material 3 Expressive (Large Top Bar colapsável)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    // Verificação de Conexão SSH
    LaunchedEffect(Unit) {
        hostname = RouterManagementCommands.getRouterHostnameInternal()
        while (true) {
            delay(5000)
            if (!isRebooting && !RouterManagementCommands.isSessionActive()) {
                Toast.makeText(context, connectionLostMessage, Toast.LENGTH_LONG).show()
                onBack()
                break
            }
        }
    }

    // Controle do Botão Voltar
    BackHandler {
        when {
            isRebooting -> { /* Impede voltar durante reboot */ }
            editingSsidTarget != null -> editingSsidTarget = null
            editingRadioTarget != null -> editingRadioTarget = null
            currentScreen != ManagementScreenState.DASHBOARD -> currentScreen = ManagementScreenState.DASHBOARD
            else -> onBack()
        }
    }

    // Utilitário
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
                // Design Material 3 Expressive com LargeTopAppBar
                LargeTopAppBar(
                    title = {
                        Column {
                            val titleText = when {
                                editingSsidTarget != null -> editingSsidTarget!!.currentSsid
                                editingRadioTarget != null -> getElegantBandName(editingRadioTarget!!.bandTag)
                                currentScreen == ManagementScreenState.WIFI_LIST -> stringResource(R.string.tab_wifi)
                                currentScreen == ManagementScreenState.CLIENTS_LIST -> stringResource(R.string.tab_clients)
                                else -> stringResource(R.string.management_title)
                            }

                            Text(
                                text = titleText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            // Subtítulo contextual (Ex: Hostname no Dashboard, ou tipo de config)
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
                    currentScreen == ManagementScreenState.DASHBOARD -> DashboardScreen(
                        onOpenWifi = { currentScreen = ManagementScreenState.WIFI_LIST },
                        onOpenClients = { currentScreen = ManagementScreenState.CLIENTS_LIST },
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
fun DashboardScreen(onOpenWifi: () -> Unit, onOpenClients: () -> Unit, onReboot: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()) // Permite scroll para ativar efeito da TopBar
    ) {
        // Removemos o cabeçalho duplicado daqui, pois agora está na LargeTopAppBar

        // Grid de Cartões
        val cards = listOf(
            Triple(stringResource(R.string.tab_wifi), Icons.Default.Wifi, onOpenWifi),
            Triple(stringResource(R.string.tab_clients), Icons.Default.Devices, onOpenClients),
            Triple(stringResource(R.string.reboot_router), Icons.Default.PowerSettingsNew, onReboot)
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.height(500.dp) // Altura fixa necessária dentro de Column com scroll, ou usar weight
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
        shape = RoundedCornerShape(24.dp) // Bordas mais arredondadas (Expressive)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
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

// -----------------------------------------------------------------------------------------
// COMPONENTES DE EDIÇÃO
// -----------------------------------------------------------------------------------------

@Composable
fun SsidSettingsScreen(target: EditSsidTarget, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var config by remember { mutableStateOf<RouterManagementCommands.SsidConfig?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var passwordVisible by remember { mutableStateOf(false) }
    var passwordTouched by remember { mutableStateOf(false) }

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
        val mobilityDomainRegex = Regex("^[0-9A-Fa-f]{4}$")
        val isMobilityDomainValid = config!!.mobilityDomain.matches(mobilityDomainRegex)

        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Título removido daqui pois já está na LargeTopAppBar

            CardSwitchRow(
                title = stringResource(R.string.enable_wifi),
                subtitle = if (config!!.disabled) stringResource(R.string.network_off) else stringResource(R.string.network_on),
                checked = !config!!.disabled,
                onCheckedChange = { isEnabled -> config = config!!.copy(disabled = !isEnabled) }
            )

            HorizontalDivider()

            OutlinedTextField(
                value = config!!.ssid,
                onValueChange = { config = config!!.copy(ssid = it) },
                label = { Text(stringResource(R.string.ssid_label)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !config!!.disabled,
                shape = RoundedCornerShape(12.dp)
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
                                Text(text = stringResource(R.string.password_error), color = MaterialTheme.colorScheme.error)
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
                enabled = !isSaving && (config!!.disabled || (isPasswordValid && (!config!!.ieee80211r || isMobilityDomainValid))),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiTab(onEditRadio: (String, String, String) -> Unit, onEditSsid: (String, String) -> Unit) {
    var radios by remember { mutableStateOf<List<RouterManagementCommands.WifiInterface>?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { radios = RouterManagementCommands.getWifiInterfaces() }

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
    var items by remember { mutableStateOf<List<RouterManagementCommands.ConnectedClient>?>(null) }
    LaunchedEffect(Unit) { items = RouterManagementCommands.getConnectedClients() }

    if (items == null) LoadingState(stringResource(R.string.loading_clients))
    else if (items!!.isEmpty()) EmptyState(stringResource(R.string.no_clients))
    else {
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items!!) { client ->
                InfoCard(title = client.hostname, subtitle = "IP: ${client.ip}\nMAC: ${client.mac}", icon = Icons.Default.Devices, color = MaterialTheme.colorScheme.primary, label = "Lease")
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
                Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = color, modifier = Modifier.size(24.dp)) }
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