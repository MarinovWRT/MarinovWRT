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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

// Data classes para estado de edição
data class EditRadioTarget(val radioName: String, val ifaceSection: String)
data class EditSsidTarget(val sectionFullName: String, val currentSsid: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouterManagementScreen(initialHostname: String, onBack: () -> Unit) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var hostname by remember { mutableStateOf(initialHostname) }
    var editingRadioTarget by remember { mutableStateOf<EditRadioTarget?>(null) }
    var editingSsidTarget by remember { mutableStateOf<EditSsidTarget?>(null) }

    val tabs = listOf(
        stringResource(R.string.tab_status),
        stringResource(R.string.tab_wifi),
        stringResource(R.string.tab_clients)
    )

    LaunchedEffect(Unit) {
        hostname = RouterManagementCommands.getRouterHostnameInternal()
    }

    BackHandler(enabled = editingRadioTarget != null || editingSsidTarget != null) {
        when {
            editingSsidTarget != null -> editingSsidTarget = null
            editingRadioTarget != null -> editingRadioTarget = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val titleText = when {
                        editingSsidTarget != null -> stringResource(R.string.edit_ssid_title, editingSsidTarget!!.currentSsid)
                        editingRadioTarget != null -> stringResource(R.string.radio_title, editingRadioTarget!!.radioName)
                        else -> hostname
                    }
                    Text(text = titleText, style = MaterialTheme.typography.titleMedium)
                },
                navigationIcon = {
                    IconButton(onClick = {
                        when {
                            editingSsidTarget != null -> editingSsidTarget = null
                            editingRadioTarget != null -> editingRadioTarget = null
                            else -> onBack()
                        }
                    }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back_desc))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when {
                editingSsidTarget != null -> SsidSettingsScreen(editingSsidTarget!!) { editingSsidTarget = null }
                editingRadioTarget != null -> RadioSettingsScreen(editingRadioTarget!!) { editingRadioTarget = null }
                else -> {
                    Column {
                        TabRow(selectedTabIndex = selectedTab) {
                            tabs.forEachIndexed { index, title ->
                                Tab(
                                    selected = selectedTab == index,
                                    onClick = { selectedTab = index },
                                    text = { Text(text = title) }
                                )
                            }
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            when (selectedTab) {
                                0 -> StatusTab(hostname)
                                1 -> WifiTab(
                                    onEditRadio = { radio, section -> editingRadioTarget = EditRadioTarget(radio, section) },
                                    onEditSsid = { section, ssid -> editingSsidTarget = EditSsidTarget(section, ssid) }
                                )
                                2 -> ClientsTab()
                            }
                        }
                    }
                }
            }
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

    val msgSuccess = stringResource(R.string.save_ssid_success)
    val msgError = stringResource(R.string.save_ssid_error)

    LaunchedEffect(target) {
        config = RouterManagementCommands.getSsidConfig(target.sectionFullName)
    }

    if (config == null) {
        LoadingState(stringResource(R.string.reading_ssid_config))
    } else {
        val isNetworkOpen = config!!.encryption == "none"
        val passwordLength = config!!.key.length
        val isPasswordValid = isNetworkOpen || (passwordLength in 8..63)

        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text(stringResource(R.string.network_settings), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)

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
                enabled = !config!!.disabled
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
            }

            Button(
                onClick = {
                    isSaving = true
                    scope.launch {
                        val success = RouterManagementCommands.saveSsidConfig(config!!)
                        isSaving = false
                        if (success) {
                            Toast.makeText(context, msgSuccess, Toast.LENGTH_LONG).show()
                            onSaved()
                        } else {
                            Toast.makeText(context, msgError, Toast.LENGTH_LONG).show()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                enabled = !isSaving && (config!!.disabled || isPasswordValid)
            ) {
                if (isSaving) CircularProgressIndicator(modifier = Modifier.size(24.dp))
                else Text(stringResource(R.string.btn_save_changes))
            }
        }
    }
}

@Composable
fun CardSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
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

    val msgSuccess = stringResource(R.string.save_radio_success)
    val msgError = stringResource(R.string.save_radio_error)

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
            Text(stringResource(R.string.radio_config_title, config!!.bandTag), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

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
                            Toast.makeText(context, msgSuccess, Toast.LENGTH_LONG).show()
                            onSaved()
                        } else {
                            Toast.makeText(context, msgError, Toast.LENGTH_LONG).show()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                enabled = !isSaving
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
            modifier = Modifier.menuAnchor().fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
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

@Composable
fun StatusTab(hostname: String) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var isRebooting by remember { mutableStateOf(false) }
    val msgReboot = stringResource(R.string.rebooting_msg)

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Router, null, Modifier.size(80.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.management_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.host_label, hostname), color = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(48.dp))
        Button(
            onClick = {
                isRebooting = true
                scope.launch {
                    RouterManagementCommands.rebootRouter()
                    Toast.makeText(context, msgReboot, Toast.LENGTH_SHORT).show()
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth().height(56.dp),
            enabled = !isRebooting
        ) {
            Icon(Icons.Default.PowerSettingsNew, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.reboot_router))
        }
    }
}

@Composable
fun WifiTab(onEditRadio: (String, String) -> Unit, onEditSsid: (String, String) -> Unit) {
    var radios by remember { mutableStateOf<List<RouterManagementCommands.WifiInterface>?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { radios = RouterManagementCommands.getWifiInterfaces() }

    if (radios == null) {
        LoadingState(stringResource(R.string.loading_wifi))
    } else if (radios!!.isEmpty()) {
        EmptyState(stringResource(R.string.no_wifi_found))
    } else {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.CenterEnd) {
                IconButton(onClick = {
                    isRefreshing = true
                    scope.launch { radios = RouterManagementCommands.getWifiInterfaces(); isRefreshing = false }
                }) {
                    if (isRefreshing) CircularProgressIndicator(modifier = Modifier.size(20.dp))
                    else Icon(Icons.Default.Refresh, stringResource(R.string.refresh_desc))
                }
            }
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                items(radios!!) { radio -> WifiRadioGroup(radio, onEditRadio, onEditSsid) }
            }
        }
    }
}

@Composable
fun WifiRadioGroup(radio: RouterManagementCommands.WifiInterface, onEditRadio: (String, String) -> Unit, onEditSsid: (String, String) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onEditRadio(radio.radio, radio.ifaceSection) }.padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.SettingsInputAntenna, null, modifier = Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(text = "${radio.frequencyBand} - ${radio.radio}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(text = stringResource(R.string.current_channel, radio.channel), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
            }
            IconButton(onClick = { onEditRadio(radio.radio, radio.ifaceSection) }) {
                Icon(Icons.Default.Edit, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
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
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(modifier = Modifier.size(44.dp), shape = RoundedCornerShape(10.dp), color = color.copy(alpha = 0.1f)) {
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