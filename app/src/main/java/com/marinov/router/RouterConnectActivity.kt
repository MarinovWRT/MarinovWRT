package com.marinov.router

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.launch
import java.net.Inet4Address

class RouterConnectActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val darkTheme = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()) {
                RouterConnectScreen(
                    onConnectSuccess = { hostname ->
                        val intent = Intent(this, RouterManagementActivity::class.java)
                        intent.putExtra("HOSTNAME", hostname)
                        startActivity(intent)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouterConnectScreen(onConnectSuccess: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("router_prefs", Context.MODE_PRIVATE) }
    val lifecycleOwner = LocalLifecycleOwner.current

    var routerList by remember { mutableStateOf<List<RouterManagementCommands.RouterDevice>>(emptyList()) }
    var isScanning by remember { mutableStateOf(false) }
    var isPullRefreshing by remember { mutableStateOf(false) }
    var showLoginDialog by remember { mutableStateOf(false) }
    var selectedRouter by remember { mutableStateOf<RouterManagementCommands.RouterDevice?>(null) }

    // Estados de Login
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var rememberMe by remember { mutableStateOf(true) }
    var isConnecting by remember { mutableStateOf(false) }

    // Carregar credenciais salvas ao abrir o diálogo
    LaunchedEffect(showLoginDialog) {
        if (showLoginDialog) {
            username = prefs.getString("saved_user", "root") ?: "root"
            password = prefs.getString("saved_pass", "") ?: ""
            rememberMe = prefs.getBoolean("remember_me", true)
        }
    }

    val msgNoIp = stringResource(R.string.no_ip_detected)
    val msgAuthFailed = stringResource(R.string.auth_failed)

    fun startScan(isPull: Boolean = false) {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val linkProperties: LinkProperties? = connectivityManager.getLinkProperties(connectivityManager.activeNetwork)
        val localIp = linkProperties?.linkAddresses?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress

        val ipToScan = localIp ?: ""
        if (localIp == null) {
            Toast.makeText(context, msgNoIp, Toast.LENGTH_SHORT).show()
        }

        if (isPull) isPullRefreshing = true else isScanning = true

        scope.launch {
            val result = RouterManagementCommands.scanForRouters(ipToScan)
            routerList = result
            isScanning = false
            isPullRefreshing = false
        }
    }

    // CORREÇÃO: Observar o ciclo de vida para recarregar ao voltar (ON_RESUME)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Ao voltar para esta tela, se a lista estiver vazia ou antiga,
                // podemos disparar um novo scan para garantir que está tudo atualizado.
                startScan(isPull = false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.connect_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = isPullRefreshing,
            onRefresh = { startScan(isPull = true) },
            modifier = Modifier.padding(innerPadding).fillMaxSize()
        ) {
            val scrollState = rememberScrollState()
            val configuration = LocalConfiguration.current
            val screenHeight = configuration.screenHeightDp.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(16.dp)
            ) {
                if (routerList.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = screenHeight - 120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (isScanning && !isPullRefreshing) {
                                CircularProgressIndicator(modifier = Modifier.size(48.dp))
                                Spacer(modifier = Modifier.height(24.dp))
                                Text(
                                    stringResource(R.string.scanning_routers),
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    stringResource(R.string.scanning_details),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline,
                                    textAlign = TextAlign.Center
                                )
                            } else {
                                Icon(
                                    Icons.Default.Router,
                                    null,
                                    Modifier.size(80.dp),
                                    tint = MaterialTheme.colorScheme.outlineVariant
                                )
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    stringResource(R.string.no_routers_found),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.outline,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    stringResource(R.string.ssh_active_check),
                                    textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        stringResource(R.string.found_devices),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                    routerList.forEach { router ->
                        RouterCard(router = router) {
                            selectedRouter = router
                            showLoginDialog = true
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }
    }

    if (showLoginDialog && selectedRouter != null) {
        AlertDialog(
            onDismissRequest = { showLoginDialog = false },
            title = { Text(stringResource(R.string.connect_to, selectedRouter!!.hostname)) },
            text = {
                Column {
                    Text("IP: ${selectedRouter!!.ip}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(stringResource(R.string.user_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.password_label)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { rememberMe = !rememberMe }
                    ) {
                        Checkbox(
                            checked = rememberMe,
                            onCheckedChange = { rememberMe = it }
                        )
                        Text(
                            text = stringResource(R.string.remember_credentials),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        isConnecting = true
                        scope.launch {
                            val success = RouterManagementCommands.connectToRouter(selectedRouter!!.ip, username, password)
                            isConnecting = false
                            if (success) {
                                if (rememberMe) {
                                    prefs.edit()
                                        .putString("saved_user", username)
                                        .putString("saved_pass", password)
                                        .putBoolean("remember_me", true)
                                        .apply()
                                } else {
                                    prefs.edit().clear().apply()
                                }

                                showLoginDialog = false
                                onConnectSuccess(selectedRouter!!.hostname)
                            } else {
                                Toast.makeText(context, msgAuthFailed, Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    enabled = !isConnecting
                ) {
                    if (isConnecting) CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    else Text(stringResource(R.string.btn_connect))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLoginDialog = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }
}

@Composable
fun RouterCard(router: RouterManagementCommands.RouterDevice, onClick: () -> Unit) {
    Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = androidx.compose.foundation.shape.CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Router,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(
                    text = router.hostname,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(text = router.ip, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = "SSH: 2007",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}