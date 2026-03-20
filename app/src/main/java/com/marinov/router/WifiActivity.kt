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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// -----------------------------------------------------------------------------------------
// DATA CLASSES DE NAVEGAÇÃO INTERNA (antes em RouterManagementActivity)
// -----------------------------------------------------------------------------------------

data class EditRadioTarget(val radioName: String, val ifaceSection: String, val bandTag: String)
data class EditSsidTarget(val sectionFullName: String, val currentSsid: String)

// -----------------------------------------------------------------------------------------
// ACTIVITY
// -----------------------------------------------------------------------------------------

class WifiActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val darkTheme = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()) {
                WifiScreen(onBack = { finish() })
            }
        }
    }
}

// -----------------------------------------------------------------------------------------
// TELA RAIZ: gerencia a navegação interna (Lista → Rádio → SSID)
// -----------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiScreen(onBack: () -> Unit) {
    var editingRadioTarget by remember { mutableStateOf<EditRadioTarget?>(null) }
    var editingSsidTarget by remember { mutableStateOf<EditSsidTarget?>(null) }

    ConnectionMonitor(onConnectionLost = onBack)

    BackHandler {
        when {
            editingSsidTarget != null -> editingSsidTarget = null
            editingRadioTarget != null -> editingRadioTarget = null
            else -> onBack()
        }
    }

    fun getElegantBandName(tag: String): String = when (tag) {
        "2g" -> "2.4GHz"
        "5g" -> "5GHz"
        "6g" -> "6GHz"
        else -> tag
    }

    val titleText = when {
        editingSsidTarget != null -> editingSsidTarget!!.currentSsid
        editingRadioTarget != null -> getElegantBandName(editingRadioTarget!!.bandTag)
        else -> stringResource(R.string.tab_wifi)
    }

    val subtitleText: String? = when {
        editingSsidTarget != null -> "Configurações de Rede"
        editingRadioTarget != null -> "Configurações de Rádio"
        else -> null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = titleText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subtitleText != null) {
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        when {
                            editingSsidTarget != null -> editingSsidTarget = null
                            editingRadioTarget != null -> editingRadioTarget = null
                            else -> onBack()
                        }
                    }) {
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
            when {
                editingSsidTarget != null ->
                    SsidSettingsScreen(editingSsidTarget!!) { editingSsidTarget = null }

                editingRadioTarget != null ->
                    RadioSettingsScreen(editingRadioTarget!!) { editingRadioTarget = null }

                else ->
                    WifiTab(
                        onEditRadio = { radio, section, band ->
                            editingRadioTarget = EditRadioTarget(radio, section, band)
                        },
                        onEditSsid = { section, ssid ->
                            editingSsidTarget = EditSsidTarget(section, ssid)
                        }
                    )
            }
        }
    }
}

// -----------------------------------------------------------------------------------------
// TELA: LISTA DE RÁDIOS E REDES WI-FI
// -----------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiTab(
    onEditRadio: (String, String, String) -> Unit,
    onEditSsid: (String, String) -> Unit
) {
    var radios by remember { mutableStateOf<List<RouterManagementCommands.WifiInterface>?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    var showRadioDisabledAlert by remember { mutableStateOf<String?>(null) }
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
                        val updatedRadio = radios?.find { it.radio == rName }
                        if (updatedRadio != null) {
                            val rawBandTag = when (updatedRadio.frequencyBand) {
                                "2.4GHz" -> "2g"
                                "5GHz" -> "5g"
                                "6GHz" -> "6g"
                                else -> "2g"
                            }
                            onEditRadio(rName, updatedRadio.ifaceSection, rawBandTag)
                        }
                    }
                }) {
                    Text(stringResource(R.string.btn_enable_radio))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRadioDisabledAlert = null }) {
                    Text(stringResource(R.string.btn_cancel))
                }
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
                Box(Modifier.fillMaxSize()) {
                    EmptyState(stringResource(R.string.no_wifi_found))
                }
            } else {
                LazyColumn(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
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
                        WifiRadioGroup(
                            radio = radio,
                            rawBandTag = rawBandTag,
                            onEditRadio = { r, s, b -> handleRadioEditClick(r, s, b) },
                            onEditSsid = onEditSsid
                        )
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------------------
// COMPOSABLE: GRUPO DE RÁDIO (cabeçalho + card de redes)
// -----------------------------------------------------------------------------------------

@Composable
fun WifiRadioGroup(
    radio: RouterManagementCommands.WifiInterface,
    rawBandTag: String,
    onEditRadio: (String, String, String) -> Unit,
    onEditSsid: (String, String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onEditRadio(radio.radio, radio.ifaceSection, rawBandTag) }
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.SettingsInputAntenna,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "${radio.frequencyBand} - ${radio.radio}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.current_channel, radio.channel),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            IconButton(onClick = { onEditRadio(radio.radio, radio.ifaceSection, rawBandTag) }) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
        ) {
            Column {
                if (radio.networks.isEmpty()) {
                    Text(
                        stringResource(R.string.no_ssids),
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.outline
                    )
                } else {
                    radio.networks.forEachIndexed { index, network ->
                        WifiNetworkRow(network) { onEditSsid(network.section, network.ssid) }
                        if (index < radio.networks.size - 1) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------------------
// COMPOSABLE: LINHA DE REDE WI-FI
// -----------------------------------------------------------------------------------------

@Composable
fun WifiNetworkRow(network: RouterManagementCommands.WifiNetwork, onClick: () -> Unit) {
    val statusColor = if (network.up) Color(0xFF4CAF50) else MaterialTheme.colorScheme.outline
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (network.up) Icons.Default.Wifi else Icons.Default.WifiOff,
            contentDescription = null,
            tint = statusColor
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = network.ssid, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            val details = mutableListOf<String>()
            if (network.hidden) details.add(stringResource(R.string.wifi_hidden))
            if (network.isolate) details.add(stringResource(R.string.wifi_isolated))
            details.add(
                if (network.encryption != "none")
                    stringResource(R.string.wifi_secure)
                else
                    stringResource(R.string.wifi_open)
            )
            Text(
                text = details.joinToString(" • "),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.outline
            )
        }
        Icon(
            Icons.Default.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outlineVariant
        )
    }
}

// -----------------------------------------------------------------------------------------
// TELA: CONFIGURAÇÕES DE SSID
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
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            CardSwitchRow(
                title = stringResource(R.string.enable_wifi),
                subtitle = if (config!!.disabled)
                    stringResource(R.string.network_off)
                else
                    stringResource(R.string.network_on),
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

            DropdownSelector(
                label = stringResource(R.string.network_interface_label),
                options = availableNetworks,
                selectedOption = config!!.network,
                onOptionSelected = { config = config!!.copy(network = it) }
            )

            if (!config!!.disabled) {
                val encryptionOptions = mapOf(
                    "Sem Senha (Aberto)" to "none",
                    "WPA2-PSK" to "psk2",
                    "WPA3-SAE" to "sae",
                    "WPA2-PSK/WPA3-SAE (Misto)" to "sae-mixed",
                    "WPA-PSK" to "psk"
                )
                val encryptionLabels = encryptionOptions.keys.toList()
                val currentEncLabel =
                    encryptionOptions.entries.find { it.value == config!!.encryption }?.key
                        ?: config!!.encryption

                DropdownSelector(
                    label = stringResource(R.string.security_label),
                    options = encryptionLabels,
                    selectedOption = currentEncLabel,
                    onOptionSelected = { label ->
                        config = config!!.copy(encryption = encryptionOptions[label] ?: "none")
                    }
                )

                if (!isNetworkOpen) {
                    OutlinedTextField(
                        value = config!!.key,
                        onValueChange = {
                            config = config!!.copy(key = it)
                            passwordTouched = true
                        },
                        label = { Text(stringResource(R.string.wifi_password)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = !isPasswordValid && passwordTouched,
                        visualTransformation = if (passwordVisible)
                            VisualTransformation.None
                        else
                            PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible)
                                        Icons.Default.Visibility
                                    else
                                        Icons.Default.VisibilityOff,
                                    contentDescription = null
                                )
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

                Text(
                    stringResource(R.string.roaming_header),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )

                CardSwitchRow(
                    title = stringResource(R.string.enable_80211r),
                    subtitle = "",
                    checked = config!!.ieee80211r,
                    onCheckedChange = { config = config!!.copy(ieee80211r = it) }
                )

                if (config!!.ieee80211r) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                        )
                    ) {
                        Column(
                            Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = config!!.nasid,
                                onValueChange = { config = config!!.copy(nasid = it) },
                                label = { Text(stringResource(R.string.nas_id_label)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = config!!.mobilityDomain,
                                onValueChange = {
                                    config = config!!.copy(
                                        mobilityDomain = it.uppercase().take(4)
                                    )
                                },
                                label = { Text(stringResource(R.string.mobility_domain_label)) },
                                modifier = Modifier.fillMaxWidth(),
                                isError = !isMobilityDomainValid
                            )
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
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                ),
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
                            Toast.makeText(context, R.string.save_ssid_success, Toast.LENGTH_LONG)
                                .show()
                            onSaved()
                        } else {
                            Toast.makeText(context, R.string.save_ssid_error, Toast.LENGTH_LONG)
                                .show()
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                enabled = !isSaving && isSsidValid &&
                        (config!!.disabled || (isPasswordValid &&
                                (!config!!.ieee80211r || isMobilityDomainValid))),
                shape = RoundedCornerShape(16.dp)
            ) {
                if (isSaving)
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                else
                    Text(stringResource(R.string.btn_save_changes))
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
                    if (RouterManagementCommands.deleteSsid(config!!.section)) {
                        onSaved()
                    }
                }
            },
            onDismiss = { showDeleteDialog = false }
        )
    }
}

// -----------------------------------------------------------------------------------------
// TELA: CONFIGURAÇÕES DE RÁDIO
// -----------------------------------------------------------------------------------------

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

    if (config == null) {
        LoadingState(stringResource(R.string.reading_radio_config))
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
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

            val currentCountryName =
                RouterManagementCommands.countryList.find { it.code == config!!.countryCode }?.name
                    ?: "Driver Default"
            val countryNames = RouterManagementCommands.countryList.map { it.name }
            DropdownSelector(
                label = stringResource(R.string.country_code_label),
                options = countryNames,
                selectedOption = currentCountryName,
                onOptionSelected = { name ->
                    config = config!!.copy(
                        countryCode = RouterManagementCommands.countryList
                            .find { it.name == name }?.code ?: ""
                    )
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
                        if (RouterManagementCommands.saveRadioConfig(config!!)) {
                            onSaved()
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                enabled = !isSaving
            ) {
                if (isSaving)
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                else
                    Text(stringResource(R.string.btn_save_radio))
            }
        }
    }
}