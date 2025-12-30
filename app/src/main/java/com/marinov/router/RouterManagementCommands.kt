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
        var disabled: Boolean,
        var ieee80211r: Boolean,
        var nasid: String,
        var mobilityDomain: String,
        var ftOverDs: Boolean,
        var ieee80211k: Boolean
    )

    data class ConnectedClient(val hostname: String, val ip: String, val mac: String)

    fun isSessionActive(): Boolean {
        return sshSession?.isConnected == true
    }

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
        val uciOutput = executeRaw("uci show $sectionFullName")

        var ssid = ""
        var encryption = "none"
        var key = ""
        var hidden = false
        var isolate = false
        var ifaceDisabled = false
        var ieee80211r = false
        var nasid = ""
        var mobilityDomain = ""
        var ftOverDs = false
        var ieee80211k = false
        var deviceName = ""

        uciOutput.lines().forEach { line ->
            val separatorIndex = line.indexOf('=')
            if (separatorIndex != -1) {
                val keyPart = line.substring(0, separatorIndex).trim()
                val valuePart = line.substring(separatorIndex + 1).trim()
                val value = valuePart.replace("'", "").replace("\"", "")

                when {
                    keyPart.endsWith(".ssid") -> ssid = value
                    keyPart.endsWith(".encryption") -> encryption = value
                    keyPart.endsWith(".key") -> key = value
                    keyPart.endsWith(".hidden") -> hidden = value == "1"
                    keyPart.endsWith(".isolate") -> isolate = value == "1"
                    keyPart.endsWith(".disabled") -> ifaceDisabled = value == "1"
                    keyPart.endsWith(".ieee80211r") -> ieee80211r = value == "1"
                    keyPart.endsWith(".nasid") -> nasid = value
                    keyPart.endsWith(".mobility_domain") -> mobilityDomain = value
                    keyPart.endsWith(".ft_over_ds") -> ftOverDs = value == "1"
                    keyPart.endsWith(".ieee80211k") -> ieee80211k = value == "1"
                    keyPart.endsWith(".device") -> deviceName = value
                }
            }
        }

        var isRadioDisabled = false
        if (deviceName.isNotEmpty()) {
            val radioStatus = executeRaw("uci get wireless.$deviceName.disabled").trim()
            if (radioStatus == "1") {
                isRadioDisabled = true
            }
        }

        val effectiveDisabled = ifaceDisabled || isRadioDisabled

        SsidConfig(
            section = sectionFullName,
            ssid = ssid,
            encryption = encryption,
            key = key,
            hidden = hidden,
            isolate = isolate,
            disabled = effectiveDisabled,
            ieee80211r = ieee80211r,
            nasid = nasid,
            mobilityDomain = mobilityDomain,
            ftOverDs = ftOverDs,
            ieee80211k = ieee80211k
        )
    }

    suspend fun saveSsidConfig(config: SsidConfig): Boolean = withContext(Dispatchers.IO) {
        val commands = mutableListOf<String>()
        val s = config.section

        commands.add("uci set $s.ssid='${config.ssid}'")

        if (!config.disabled) {
            val deviceName = executeRaw("uci get $s.device").trim()
            if (deviceName.isNotEmpty() && !deviceName.startsWith("uci:")) {
                commands.add("uci set wireless.$deviceName.disabled='0'")
            }
        }

        commands.add("uci set $s.disabled='${if (config.disabled) 1 else 0}'")
        commands.add("uci set $s.encryption='${config.encryption}'")
        if (config.encryption != "none") {
            commands.add("uci set $s.key='${config.key}'")
        } else {
            commands.add("uci delete $s.key 2>/dev/null")
        }

        commands.add("uci set $s.hidden='${if (config.hidden) 1 else 0}'")
        commands.add("uci set $s.isolate='${if (config.isolate) 1 else 0}'")

        if (config.ieee80211r) {
            commands.add("uci del $s.hidden")
            commands.add("uci del $s.wmm")
            commands.add("uci del $s.isolate")
            commands.add("uci set $s.ieee80211r='1'")
            commands.add("uci set $s.ft_psk_generate_local='1'")

            commands.add("uci set $s.nasid='${config.nasid}'")
            commands.add("uci set $s.mobility_domain='${config.mobilityDomain}'")

            if (config.ftOverDs) {
                commands.add("uci set $s.ft_over_ds='1'")
            } else {
                commands.add("uci set $s.ft_over_ds='0'")
            }

        } else {
            commands.add("uci set $s.ieee80211r='0'")
            commands.add("uci del $s.ieee80211r")
            commands.add("uci del $s.ft_over_ds")
            commands.add("uci del $s.ft_psk_generate_local")
            commands.add("uci del $s.nasid")
            commands.add("uci del $s.mobility_domain")
        }

        if (config.ieee80211r && config.ieee80211k) {
            commands.add("uci set $s.ieee80211k='1'")
            commands.add("uci set $s.wnm_sleep_mode='1'")
            commands.add("uci set $s.wnm_sleep_mode_no_keys='1'")
            commands.add("uci set $s.bss_transition='1'")
            commands.add("uci set $s.proxy_arp='1'")
            commands.add("uci set $s.rrm_neighbor_report='1'")
            commands.add("uci del $s.rrm_beacon_report")
            commands.add("uci set $s.time_advertisement='2'")
        } else {
            commands.add("uci set $s.ieee80211k='0'")
            commands.add("uci del $s.wnm_sleep_mode")
            commands.add("uci del $s.wnm_sleep_mode_no_keys")
            commands.add("uci del $s.bss_transition")
            commands.add("uci del $s.proxy_arp")
            commands.add("uci del $s.time_advertisement")
            commands.add("uci set $s.rrm_neighbor_report='0'")
            commands.add("uci set $s.rrm_beacon_report='0'")
        }

        commands.add("uci commit wireless")
        commands.add("wifi reload")

        val finalCmd = commands.joinToString(" ; ")
        executeRaw(finalCmd)
        true
    }

    suspend fun deleteSsid(sectionName: String): Boolean = withContext(Dispatchers.IO) {
        val commands = mutableListOf<String>()
        commands.add("uci del $sectionName")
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