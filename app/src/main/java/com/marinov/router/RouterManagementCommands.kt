package com.marinov.router

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Collections
import java.util.Properties

object RouterManagementCommands {

    private const val SSH_PORT = 2007
    private var sshSession: Session? = null

    data class RouterDevice(val ip: String, val hostname: String)

    data class WifiNetwork(
        val section: String,
        val ssid: String,
        val encryption: String,
        val hidden: Boolean,
        val isolate: Boolean,
        val up: Boolean
    )

    data class WifiInterface(
        val radio: String,
        val ifaceSection: String,
        val channel: String,
        val frequencyBand: String,
        val networks: List<WifiNetwork>
    )

    data class RadioConfig(
        val radio: String,
        val ifaceSection: String,
        val bandTag: String,
        var channel: String = "auto",
        var htmode: String = "HT20",
        var wmm: Boolean = true,
        val supportedHtModes: List<String> = emptyList(),
        val supportedChannels: List<String> = emptyList()
    )

    data class SsidConfig(
        val section: String,
        var ssid: String,
        var encryption: String,
        var key: String,
        var hidden: Boolean,
        var isolate: Boolean,
        var disabled: Boolean
    )

    data class ConnectedClient(val hostname: String, val ip: String, val mac: String)

    suspend fun connectToRouter(ip: String, user: String, pass: String): Boolean = withContext(Dispatchers.IO) {
        try {
            disconnect()
            val jsch = JSch()
            val session = jsch.getSession(user, ip, SSH_PORT)
            session.setPassword(pass)
            val config = Properties().apply {
                put("StrictHostKeyChecking", "no")
                put("PreferredAuthentications", "password")
            }
            session.setConfig(config)
            session.timeout = 5000
            session.connect()
            sshSession = session
            session.isConnected
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun disconnect() {
        try {
            sshSession?.disconnect()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            sshSession = null
        }
    }

    private suspend fun executeRaw(command: String): String = withContext(Dispatchers.IO) {
        val session = sshSession ?: return@withContext ""
        if (!session.isConnected) return@withContext ""

        try {
            val channel = session.openChannel("exec") as ChannelExec
            channel.setCommand(command)
            val inputStream = channel.inputStream
            channel.connect(5000)

            val response = inputStream.bufferedReader().use { it.readText() }
            channel.disconnect()
            response.trim()
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        }
    }

    suspend fun scanForRouters(localIp: String): List<RouterDevice> = withContext(Dispatchers.IO) {
        val foundRouters = Collections.synchronizedList(mutableListOf<RouterDevice>())
        val subnetsToScan = LinkedHashSet<String>()

        if (localIp.isNotEmpty()) {
            val localSubnet = localIp.substringBeforeLast(".")
            subnetsToScan.add(localSubnet)
        }
        subnetsToScan.add("192.168.0")
        subnetsToScan.add("192.168.1")
        subnetsToScan.add("192.168.15")
        subnetsToScan.add("192.168.31")
        subnetsToScan.add("10.0.0")

        for (subnet in subnetsToScan) {
            val tasks = (1..254).map { i ->
                async {
                    val targetIp = "$subnet.$i"
                    if (isPortOpen(targetIp, SSH_PORT, timeoutMs = 250)) {
                        foundRouters.add(RouterDevice(targetIp, "MarinovWRT ($targetIp)"))
                    }
                }
            }
            tasks.awaitAll()
        }
        foundRouters.distinctBy { it.ip }.sortedBy { it.ip }
    }

    private fun isPortOpen(ip: String, port: Int, timeoutMs: Int = 150): Boolean {
        return try {
            val socket = Socket()
            socket.connect(InetSocketAddress(ip, port), timeoutMs)
            socket.close()
            true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun getRouterHostnameInternal(): String {
        return executeRaw("cat /proc/sys/kernel/hostname").ifBlank { "MarinovWRT" }
    }

    suspend fun rebootRouter() {
        executeRaw("reboot & exit")
    }

    suspend fun getWifiInterfaces(): List<WifiInterface> {
        val result = mutableListOf<WifiInterface>()
        val uciOutput = executeRaw("uci show wireless")
        val disabledSections = mutableSetOf<String>()
        val radioToIfaceMap = mutableMapOf<String, MutableList<String>>()

        val sectionSsid = mutableMapOf<String, String>()
        val sectionEncryption = mutableMapOf<String, String>()
        val sectionHidden = mutableMapOf<String, Boolean>()
        val sectionIsolate = mutableMapOf<String, Boolean>()

        val radioBands = mutableMapOf<String, String>()
        val radioChannels = mutableMapOf<String, String>()

        uciOutput.lines().forEach { line ->
            val key = line.substringBefore("=")
            val valueRaw = line.substringAfter("='", "").substringBefore("'")
            val valueSimple = if (line.contains("='")) valueRaw else line.substringAfter("=")

            when {
                key.endsWith(".disabled") -> {
                    if (valueSimple == "1") {
                        val section = key.substringAfter("wireless.").substringBefore(".disabled")
                        disabledSections.add(section)
                    }
                }
                key.endsWith(".device") -> {
                    val section = key.substringAfter("wireless.").substringBefore(".device")
                    val radio = valueSimple
                    radioToIfaceMap.getOrPut(radio) { mutableListOf() }.apply {
                        if (!contains(section)) add(section)
                    }
                }
                key.endsWith(".ssid") -> {
                    val section = key.substringAfter("wireless.").substringBefore(".ssid")
                    sectionSsid[section] = valueSimple
                }
                key.endsWith(".encryption") -> {
                    val section = key.substringAfter("wireless.").substringBefore(".encryption")
                    sectionEncryption[section] = valueSimple
                }
                key.endsWith(".hidden") -> {
                    val section = key.substringAfter("wireless.").substringBefore(".hidden")
                    sectionHidden[section] = valueSimple == "1"
                }
                key.endsWith(".isolate") -> {
                    val section = key.substringAfter("wireless.").substringBefore(".isolate")
                    sectionIsolate[section] = valueSimple == "1"
                }
                key.endsWith(".band") -> {
                    val radio = key.substringAfter("wireless.").substringBefore(".band")
                    radioBands[radio] = valueSimple
                }
                key.endsWith(".channel") -> {
                    val radio = key.substringAfter("wireless.").substringBefore(".channel")
                    radioChannels[radio] = valueSimple
                }
            }
        }

        val ubusOutput = executeRaw("ubus call network.wireless status")
        val activeIfnames = mutableMapOf<String, String>()

        if (ubusOutput.isNotBlank() && ubusOutput.startsWith("{")) {
            try {
                val json = JSONObject(ubusOutput)
                val radioKeys = json.keys()
                while (radioKeys.hasNext()) {
                    val rName = radioKeys.next()
                    val interfaces = json.getJSONObject(rName).optJSONArray("interfaces")
                    if (interfaces != null) {
                        for (i in 0 until interfaces.length()) {
                            val iface = interfaces.getJSONObject(i)
                            activeIfnames[iface.optString("section")] = iface.optString("ifname")
                        }
                    }
                }
            } catch (e: Exception) {}
        }

        radioToIfaceMap.keys.sorted().forEach { radioName ->
            val ifaceSections = radioToIfaceMap[radioName] ?: return@forEach
            val networks = mutableListOf<WifiNetwork>()
            val isRadioDisabled = disabledSections.contains(radioName)
            val firstSection = ifaceSections.firstOrNull() ?: ""

            ifaceSections.forEach { section ->
                val isIfaceDisabled = disabledSections.contains(section)
                networks.add(WifiNetwork(
                    section = "wireless.$section",
                    ssid = sectionSsid[section] ?: "Sem Nome",
                    encryption = sectionEncryption[section] ?: "none",
                    hidden = sectionHidden[section] ?: false,
                    isolate = sectionIsolate[section] ?: false,
                    up = !isRadioDisabled && !isIfaceDisabled
                ))
            }

            val rawBand = radioBands[radioName] ?: ""
            val displayBand = when(rawBand) {
                "2g" -> "2.4GHz"
                "5g" -> "5GHz"
                "6g" -> "6GHz"
                else -> "Wi-Fi ($rawBand)"
            }

            var channel = "N/A"
            val ifname = activeIfnames[firstSection]
            if (!ifname.isNullOrBlank() && !isRadioDisabled) {
                val iwinfo = executeRaw("iwinfo $ifname info")
                channel = "Channel:\\s*(\\d+)".toRegex().find(iwinfo)?.groupValues?.get(1) ?: "N/A"
            }
            if (channel == "N/A" || channel == "0") {
                channel = radioChannels[radioName]?.let { if (it == "auto") "Auto" else it } ?: "Auto"
            }

            result.add(WifiInterface(radioName, firstSection, channel, displayBand, networks))
        }
        return result
    }

    private suspend fun getSupportedChannelsFromIwList(radioName: String): List<String> {
        val iwOutput = executeRaw("iw list")
        if (iwOutput.isEmpty()) return listOf("auto")

        val lines = iwOutput.lines()
        val channels = mutableListOf<String>()
        var inCurrentRadio = false
        var inFrequenciesSection = false
        val radioNumber = radioName.removePrefix("radio").toIntOrNull() ?: 0

        for (line in lines) {
            if (line.contains("Wiphy phy$radioNumber")) {
                inCurrentRadio = true
            } else if (line.contains("Wiphy phy") && inCurrentRadio) {
                inCurrentRadio = false
                inFrequenciesSection = false
            }

            if (!inCurrentRadio) continue

            if (line.trim().startsWith("Frequencies:")) {
                inFrequenciesSection = true
                continue
            }

            if (inFrequenciesSection) {
                val regex = Regex("""\*\s+(\d+\.\d+)\s+MHz\s+\[(\d+)\]\s+\([^)]+\)""")
                val match = regex.find(line)

                if (match != null) {
                    val channelNum = match.groupValues[2]
                    if (!line.contains("disabled", ignoreCase = true)) {
                        channels.add(channelNum)
                    }
                } else if (line.trim().isEmpty() || line.contains(":")) {
                    inFrequenciesSection = false
                }
            }
        }
        if (channels.isEmpty()) {
            val band = executeRaw("uci get wireless.$radioName.band").trim()
            return when (band) {
                "2g" -> listOf("auto", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11")
                "5g" -> listOf("auto", "36", "40", "44", "48")
                else -> listOf("auto")
            }
        }
        return listOf("auto") + channels.sortedBy { it.toIntOrNull() ?: 0 }
    }

    suspend fun getRadioConfig(radioName: String, ifaceSection: String): RadioConfig = withContext(Dispatchers.IO) {
        val channel = executeRaw("uci get wireless.$radioName.channel").ifBlank { "auto" }
        val htmode = executeRaw("uci get wireless.$radioName.htmode").ifBlank { "HT20" }
        val bandRaw = executeRaw("uci get wireless.$radioName.band")
        val targetSection = ifaceSection.ifBlank { "default_$radioName" }
        val wmmVal = executeRaw("uci get wireless.$targetSection.wmm")
        val wmm = wmmVal != "0"
        val supportedChannels = getSupportedChannelsFromIwList(radioName)

        val htListRaw = executeRaw("iwinfo $radioName htmodelist")
        val allModes = htListRaw.split(Regex("\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
        val highestCategory = when {
            allModes.any { it.startsWith("HE") } -> "HE"
            allModes.any { it.startsWith("VHT") } -> "VHT"
            else -> "HT"
        }
        val filteredModes = allModes.filter { it.startsWith(highestCategory) }

        RadioConfig(
            radio = radioName,
            ifaceSection = targetSection,
            bandTag = bandRaw,
            channel = channel,
            htmode = htmode,
            wmm = wmm,
            supportedHtModes = if (filteredModes.isNotEmpty()) filteredModes else listOf("HT20"),
            supportedChannels = supportedChannels
        )
    }

    suspend fun getSsidConfig(sectionFullName: String): SsidConfig = withContext(Dispatchers.IO) {
        val ssid = executeRaw("uci get $sectionFullName.ssid").trim()
        val encryption = executeRaw("uci get $sectionFullName.encryption").trim()
        val hiddenVal = executeRaw("uci get $sectionFullName.hidden").trim()
        val isolateVal = executeRaw("uci get $sectionFullName.isolate").trim()
        val disabledVal = executeRaw("uci get $sectionFullName.disabled").trim()
        val keyRaw = executeRaw("uci get $sectionFullName.key").trim()
        val key = if (keyRaw.startsWith("uci:")) "" else keyRaw

        SsidConfig(
            section = sectionFullName,
            ssid = ssid,
            encryption = encryption,
            key = key,
            hidden = hiddenVal == "1",
            isolate = isolateVal == "1",
            disabled = disabledVal == "1"
        )
    }

    suspend fun saveSsidConfig(config: SsidConfig): Boolean = withContext(Dispatchers.IO) {
        val commands = mutableListOf<String>()
        val s = config.section

        // Configurações do SSID
        commands.add("uci set $s.ssid='${config.ssid}'")
        commands.add("uci set $s.disabled='${if (config.disabled) 1 else 0}'")
        commands.add("uci set $s.hidden='${if (config.hidden) 1 else 0}'")
        commands.add("uci set $s.encryption='${config.encryption}'")
        commands.add("uci set $s.isolate='${if (config.isolate) 1 else 0}'")

        if (config.encryption != "none") {
            commands.add("uci set $s.key='${config.key}'")
        } else {
            // Removemos a chave para evitar conflitos na recarga, sem parar a execução se falhar
            commands.add("uci delete $s.key 2>/dev/null")
        }

        // COMMIT E RELOAD OBRIGATÓRIOS
        // Usamos ';' em vez de '&&' para garantir que commit e reload ocorram mesmo se um uci set falhar.
        commands.add("uci commit wireless")
        commands.add("wifi reload")

        val finalCmd = commands.joinToString(" ; ")
        executeRaw(finalCmd)
        true
    }

    suspend fun saveRadioConfig(config: RadioConfig): Boolean = withContext(Dispatchers.IO) {
        val commands = mutableListOf<String>()
        val r = config.radio
        val i = config.ifaceSection

        commands.add("uci set wireless.$r.channel='${config.channel}'")
        commands.add("uci set wireless.$r.htmode='${config.htmode}'")

        if (i.isNotBlank() && !i.contains("N/A")) {
            commands.add("uci set wireless.$i.wmm='${if (config.wmm) 1 else 0}'")
        }

        // COMMIT E RELOAD OBRIGATÓRIOS
        commands.add("uci commit wireless")
        commands.add("wifi reload")

        val finalCmd = commands.joinToString(" ; ")
        executeRaw(finalCmd)
        true
    }

    suspend fun getConnectedClients(): List<ConnectedClient> {
        val clients = mutableListOf<ConnectedClient>()
        val leases = executeRaw("cat /tmp/dhcp.leases")
        if (leases.isBlank()) return emptyList()
        try {
            leases.lines().forEach { line ->
                val parts = line.split(" ")
                if (parts.size >= 4) {
                    clients.add(ConnectedClient(if (parts[3] == "*") "Desconhecido" else parts[3], parts[2], parts[1].uppercase()))
                }
            }
        } catch (e: Exception) { e.printStackTrace() }
        return clients.distinctBy { it.mac }
    }
}