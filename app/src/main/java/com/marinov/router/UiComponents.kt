package com.marinov.router

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// -----------------------------------------------------------------------------------------
// ESTADO: CARREGANDO
// -----------------------------------------------------------------------------------------

@Composable
fun LoadingState(msg: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(8.dp))
            Text(msg)
        }
    }
}

// -----------------------------------------------------------------------------------------
// ESTADO: VAZIO
// -----------------------------------------------------------------------------------------

@Composable
fun EmptyState(msg: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(msg)
    }
}

// -----------------------------------------------------------------------------------------
// CARD DE INFORMAÇÃO (usado no DHCP)
// -----------------------------------------------------------------------------------------

@Composable
fun InfoCard(title: String, subtitle: String, icon: ImageVector, color: Color, label: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        )
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(12.dp),
                color = color.copy(alpha = 0.1f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = color)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = color)
        }
    }
}

// -----------------------------------------------------------------------------------------
// DROPDOWN SELECTOR
// -----------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DropdownSelector(
    label: String,
    options: List<String>,
    selectedOption: String,
    onOptionSelected: (String) -> Unit
) {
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
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onOptionSelected(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------------------
// CARD COM SWITCH (reutilizável)
// -----------------------------------------------------------------------------------------

@Composable
fun CardSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        ),
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold)
                if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

// -----------------------------------------------------------------------------------------
// DIÁLOGO DE CONFIRMAÇÃO DE EXCLUSÃO DE SSID
// -----------------------------------------------------------------------------------------

@Composable
fun DeleteConfirmationDialog(
    ssidName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    var ticks by remember { mutableIntStateOf(15) }
    LaunchedEffect(Unit) {
        while (ticks > 0) {
            delay(1000)
            ticks--
        }
    }
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.delete_ssid_title, ssidName)) },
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
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.btn_cancel_caps))
            }
        }
    )
}

// -----------------------------------------------------------------------------------------
// TELA DE TIMER DE REBOOT (reutilizada em RouterManagementActivity e FirmwareUpdateActivity)
// -----------------------------------------------------------------------------------------

@Composable
fun RebootTimerScreen(seconds: Int) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                stringResource(R.string.rebooting_title),
                style = MaterialTheme.typography.headlineMedium
            )
            Text("$seconds s", style = MaterialTheme.typography.displayMedium)
        }
    }
}

// -----------------------------------------------------------------------------------------
// MONITOR DE CONEXÃO SSH (usado pelas sub-activities)
// -----------------------------------------------------------------------------------------

@Composable
fun ConnectionMonitor(onConnectionLost: () -> Unit) {
    val context = LocalContext.current
    val connectionLostMessage = stringResource(R.string.connection_lost)
    LaunchedEffect(Unit) {
        while (true) {
            delay(5000)
            if (!RouterManagementCommands.isSessionActive()) {
                Toast.makeText(context, connectionLostMessage, Toast.LENGTH_LONG).show()
                onConnectionLost()
                break
            }
        }
    }
}