package com.marinov.router

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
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

class PortForwardingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val darkTheme = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()) {
                PortForwardingActivityScreen(onBack = { finish() })
            }
        }
    }
}

// -----------------------------------------------------------------------------------------
// TELA RAIZ
// -----------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PortForwardingActivityScreen(onBack: () -> Unit) {
    ConnectionMonitor(onConnectionLost = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.port_forwarding_title)) },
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
            PortForwardingScreen()
        }
    }
}

// -----------------------------------------------------------------------------------------
// TELA: REGRAS DE ENCAMINHAMENTO DE PORTA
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
                    Icon(Icons.Default.Add, contentDescription = null)
                }
            }
        ) { padding ->
            LazyColumn(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        stringResource(R.string.pf_list_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (rules!!.isEmpty()) {
                    item {
                        Text(
                            "Nenhuma regra de encaminhamento ativa.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                } else {
                    items(rules!!) { rule ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(
                                    alpha = 0.5f
                                )
                            ),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(
                                Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(rule.name, fontWeight = FontWeight.Bold)
                                    Text(
                                        "WAN:${rule.srcDport} -> LAN:${rule.destIp}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                IconButton(onClick = { ruleToDelete = rule }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // -----------------------------------------------------------------------------------------
    // DIÁLOGO: ADICIONAR REGRA
    // -----------------------------------------------------------------------------------------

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
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.pf_rule_name)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter { c -> c.isDigit() } },
                        label = { Text(stringResource(R.string.pf_src_port)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = destIp,
                        onValueChange = { destIp = it },
                        label = { Text(stringResource(R.string.pf_dest_ip)) },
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
                        if (name.isBlank() || port.isBlank() || destIp.isBlank()) {
                            errorMsg = "Preencha todos os campos."
                            return@Button
                        }
                        val isValidIp = routerSubnets.any { subnet ->
                            RouterManagementCommands.isIpInSubnet(destIp, subnet.ip, subnet.mask)
                        }
                        if (!isValidIp) {
                            errorMsg =
                                "IP de destino inválido (deve pertencer à rede local)."
                            return@Button
                        }
                        isSaving = true
                        scope.launch {
                            Toast.makeText(context, R.string.adding_rule, Toast.LENGTH_SHORT)
                                .show()
                            RouterManagementCommands.addPortForward(name, port, destIp)
                            Toast.makeText(
                                context,
                                R.string.rule_added_success,
                                Toast.LENGTH_SHORT
                            ).show()
                            isSaving = false
                            showAddDialog = false
                            refreshRules()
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
                TextButton(onClick = { showAddDialog = false }) { Text("Cancelar") }
            }
        )
    }

    // -----------------------------------------------------------------------------------------
    // DIÁLOGO: DELETAR REGRA
    // -----------------------------------------------------------------------------------------

    if (ruleToDelete != null) {
        AlertDialog(
            onDismissRequest = { ruleToDelete = null },
            title = { Text(stringResource(R.string.rule_delete_title)) },
            text = { Text(stringResource(R.string.rule_delete_msg)) },
            confirmButton = {
                Button(
                    onClick = {
                        val rule = ruleToDelete!!
                        ruleToDelete = null
                        scope.launch {
                            RouterManagementCommands.deleteFirewallRule(rule.section)
                            refreshRules()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Deletar")
                }
            },
            dismissButton = {
                TextButton(onClick = { ruleToDelete = null }) { Text("Cancelar") }
            }
        )
    }
}