package com.marinov.router

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Collections
import java.util.Properties

object RouterManagementCommands {

    private const val SSH_PORT = 2007
    private var sshSession: Session? = null

    // Cache de credenciais para reconexão automática
    private var lastIp: String = ""
    private var lastUser: String = ""
    private var lastPass: String = ""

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
        var countryCode: String = "",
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
        var network: String,
        var ieee80211r: Boolean,
        var nasid: String,
        var mobilityDomain: String,
        var ftOverDs: Boolean,
        var ieee80211k: Boolean
    )

    data class ConnectedClient(val hostname: String, val ip: String, val mac: String)

    data class StaticLease(val name: String, val ip: String, val mac: String, val section: String)

    data class FirewallRedirect(
        val section: String,
        val name: String,
        val src: String,
        val srcDport: String,
        val destIp: String,
        val target: String
    )

    data class RouterSubnet(val ip: String, val mask: String)

    data class CountryOption(val code: String, val name: String)

    val countryList = listOf(
        CountryOption("", "Driver Default"),
        CountryOption("00", "00 - World"),
        CountryOption("BR", "BR - Brazil"),
        CountryOption("US", "US - United States"),
        CountryOption("DE", "DE - Germany"),
        CountryOption("JP", "JP - Japan"),
        CountryOption("CN", "CN - China"),
        CountryOption("CA", "CA - Canada"),
        CountryOption("AU", "AU - Australia"),
        CountryOption("GB", "GB - United Kingdom"),
        CountryOption("FR", "FR - France"),
        CountryOption("IT", "IT - Italy"),
        CountryOption("ES", "ES - Spain"),
        CountryOption("RU", "RU - Russian Federation"),
        CountryOption("KR", "KR - South Korea"),
        CountryOption("IN", "IN - India")
    )

    fun isSessionActive(): Boolean {
        return sshSession?.isConnected == true
    }

    suspend fun attemptReconnect(): Boolean = withContext(Dispatchers.IO) {
        if (isSessionActive()) return@withContext true
        if (lastIp.isBlank() || lastUser.isBlank()) return@withContext false
        try {
            connectToRouter(lastIp, lastUser, lastPass)
        } catch (e: Exception) {
            false
        }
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

            lastIp = ip
            lastUser = user
            lastPass = pass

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

    // --- TASK 1: NETWORK SELECTOR & VALIDATIONS ---

    suspend fun getAvailableNetworks(): List<String> = withContext(Dispatchers.IO) {
        val output = executeRaw("uci show network | grep '=interface'")
        val networks = mutableListOf<String>()
        output.lines().forEach { line ->
            if (line.contains("=interface")) {
                val key = line.substringBefore("=interface")
                val netName = key.substringAfter("network.")
                if (netName.isNotEmpty() && netName != "loopback") {
                    networks.add(netName)
                }
            }
        }
        if (networks.isEmpty()) listOf("lan", "wan") else networks
    }

    suspend fun getRouterSubnets(): List<RouterSubnet> = withContext(Dispatchers.IO) {
        val subnets = mutableListOf<RouterSubnet>()
        val output = executeRaw("uci show network")

        val ipMap = mutableMapOf<String, String>()
        val maskMap = mutableMapOf<String, String>()

        output.lines().forEach { line ->
            if (line.contains(".ipaddr=")) {
                val section = line.substringBefore(".ipaddr=").substringAfter("network.")
                val value = line.substringAfter("=").replace("'", "")
                ipMap[section] = value
            }
            if (line.contains(".netmask=")) {
                val section = line.substringBefore(".netmask=").substringAfter("network.")
                val value = line.substringAfter("=").replace("'", "")
                maskMap[section] = value
            }
        }

        ipMap.forEach { (section, ip) ->
            val mask = maskMap[section] ?: "255.255.255.0"
            subnets.add(RouterSubnet(ip, mask))
        }
        subnets
    }

    fun isIpInSubnet(ip: String, subnetIp: String, mask: String): Boolean {
        try {
            val ipParts = ip.split(".").map { it.toInt() }
            val subnetParts = subnetIp.split(".").map { it.toInt() }
            val maskParts = mask.split(".").map { it.toInt() }

            if (ipParts.size != 4 || subnetParts.size != 4 || maskParts.size != 4) return false

            for (i in 0 until 4) {
                if ((ipParts[i] and maskParts[i]) != (subnetParts[i] and maskParts[i])) {
                    return false
                }
            }
            return true
        } catch (e: Exception) {
            return false
        }
    }

    // --- TASK 2: DHCP MANAGEMENT ---

    suspend fun getStaticLeases(): List<StaticLease> = withContext(Dispatchers.IO) {
        val output = executeRaw("uci show dhcp")
        val leases = mutableListOf<StaticLease>()

        val nameMap = mutableMapOf<String, String>()
        val ipMap = mutableMapOf<String, String>()
        val macMap = mutableMapOf<String, String>()

        output.lines().forEach { line ->
            if (line.startsWith("dhcp.@host")) {
                val sectionIndex = line.substringBefore("].").substringAfter("dhcp.@host[")
                val fullSection = "dhcp.@host[$sectionIndex]"

                if (line.contains(".name=")) nameMap[fullSection] = line.substringAfter("=").replace("'", "")
                if (line.contains(".ip=")) ipMap[fullSection] = line.substringAfter("=").replace("'", "")
                if (line.contains(".mac=")) macMap[fullSection] = line.substringAfter("=").replace("'", "")
            }
        }

        macMap.forEach { (section, mac) ->
            val ip = ipMap[section] ?: ""
            val name = nameMap[section] ?: "Static Lease"
            if (ip.isNotEmpty()) {
                leases.add(StaticLease(name, ip, mac, section))
            }
        }
        leases
    }

    suspend fun addDhcpStaticLease(mac: String, ip: String): Boolean = withContext(Dispatchers.IO) {
        val cmds = mutableListOf<String>()
        cmds.add("uci add dhcp host")
        cmds.add("uci set dhcp.@host[-1].mac='$mac'")
        cmds.add("uci set dhcp.@host[-1].ip='$ip'")
        cmds.add("uci set dhcp.@host[-1].leasetime='infinite'")
        cmds.add("uci commit dhcp")
        cmds.add("/etc/init.d/dnsmasq restart")

        executeRaw(cmds.joinToString(" ; "))
        true
    }

    // --- TASK 3: FIREWALL OPTIMIZATION & RULES ---

    suspend fun applyFirewallOptimizations() = withContext(Dispatchers.IO) {
        val defaultsSection = executeRaw("uci show firewall | grep '=defaults'").substringBefore("=")
        val targetSection = if (defaultsSection.isNotBlank()) defaultsSection else "firewall.@defaults[0]"

        val cmds = listOf(
            "uci set $targetSection.synflood_protect='1'",
            "uci set $targetSection.flow_offloading='1'",
            "uci set $targetSection.flow_offloading_hw='1'",
            "uci commit firewall",
            "/etc/init.d/firewall restart"
        )
        executeRaw(cmds.joinToString(" ; "))
    }

    // --- TASK 4: PORT FORWARDING ---

    suspend fun getPortForwards(): List<FirewallRedirect> = withContext(Dispatchers.IO) {
        val output = executeRaw("uci show firewall")
        val redirects = mutableListOf<FirewallRedirect>()

        val nameMap = mutableMapOf<String, String>()
        val srcMap = mutableMapOf<String, String>()
        val srcDportMap = mutableMapOf<String, String>()
        val destIpMap = mutableMapOf<String, String>()
        val targetMap = mutableMapOf<String, String>()

        output.lines().forEach { line ->
            if (line.startsWith("firewall.@redirect")) {
                val idx = line.substringBefore("].").substringAfter("[")
                val section = "firewall.@redirect[$idx]"
                val valClean = line.substringAfter("=").replace("'", "")

                when {
                    line.contains(".name=") -> nameMap[section] = valClean
                    line.contains(".src=") -> srcMap[section] = valClean
                    line.contains(".src_dport=") -> srcDportMap[section] = valClean
                    line.contains(".dest_ip=") -> destIpMap[section] = valClean
                    line.contains(".target=") -> targetMap[section] = valClean
                }
            }
        }

        srcDportMap.forEach { (section, port) ->
            val name = nameMap[section] ?: "Regra Sem Nome"
            val destIp = destIpMap[section] ?: ""
            if (destIp.isNotEmpty()) {
                redirects.add(FirewallRedirect(
                    section, name, srcMap[section]?:"", port, destIp, targetMap[section]?:""
                ))
            }
        }
        redirects
    }

    suspend fun addPortForward(name: String, port: String, destIp: String): Boolean = withContext(Dispatchers.IO) {
        val cmds = mutableListOf<String>()
        cmds.add("uci add firewall redirect")
        cmds.add("uci set firewall.@redirect[-1].dest='lan'")
        cmds.add("uci set firewall.@redirect[-1].target='DNAT'")
        cmds.add("uci set firewall.@redirect[-1].name='$name'")
        cmds.add("uci set firewall.@redirect[-1].src='wan'")
        cmds.add("uci set firewall.@redirect[-1].src_dport='$port'")
        cmds.add("uci set firewall.@redirect[-1].dest_ip='$destIp'")
        cmds.add("uci commit firewall")
        cmds.add("/etc/init.d/firewall restart")

        executeRaw(cmds.joinToString(" ; "))
        true
    }

    suspend fun deleteFirewallRule(section: String): Boolean = withContext(Dispatchers.IO) {
        val cmds = listOf(
            "uci del $section",
            "uci commit firewall",
            "/etc/init.d/firewall restart"
        )
        executeRaw(cmds.joinToString(" ; "))
        true
    }

    // --- TASK 7: RADIO CONTROL ---

    suspend fun checkRadioEnabled(radioName: String): Boolean = withContext(Dispatchers.IO) {
        val output = executeRaw("uci get wireless.$radioName.disabled")
        output.trim() != "1"
    }

    suspend fun enableRadio(radioName: String): Boolean = withContext(Dispatchers.IO) {
        val cmds = listOf(
            "uci set wireless.$radioName.disabled='0'",
            "uci commit wireless",
            "wifi reload"
        )
        executeRaw(cmds.joinToString(" ; "))
        true
    }

    // --- EXISTING FUNCTIONS (PRESERVED COMPLETE) ---

    suspend fun uploadFile(inputStream: java.io.InputStream, remotePath: String, onProgress: (Int) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val session = sshSession ?: return@withContext false
        if (!session.isConnected) return@withContext false

        var channel: ChannelExec? = null
        var os: java.io.OutputStream? = null
        var `in`: java.io.InputStream? = null

        try {
            val buffer = java.io.ByteArrayOutputStream()
            val data = ByteArray(1024)
            var nRead: Int
            while (inputStream.read(data, 0, data.size).also { nRead = it } != -1) {
                buffer.write(data, 0, nRead)
            }
            val fileContent = buffer.toByteArray()
            val fileSize = fileContent.size.toLong()

            val command = "scp -t $remotePath"
            channel = session.openChannel("exec") as ChannelExec
            channel.setCommand(command)

            os = channel.outputStream
            `in` = channel.inputStream

            channel.connect()

            if (checkAck(`in`) != 0) return@withContext false

            val fileName = remotePath.substringAfterLast("/")
            val header = "C0644 $fileSize $fileName\n"
            os.write(header.toByteArray())
            os.flush()

            if (checkAck(`in`) != 0) return@withContext false

            var totalSent = 0
            val chunkSize = 4096
            var offset = 0

            while (offset < fileContent.size) {
                val remaining = fileContent.size - offset
                val bToWrite = if (remaining < chunkSize) remaining else chunkSize

                os.write(fileContent, offset, bToWrite)
                offset += bToWrite
                totalSent += bToWrite

                val percentage = ((totalSent.toFloat() / fileSize.toFloat()) * 100).toInt()
                onProgress(percentage)
            }

            val terminationBuf = ByteArray(1)
            terminationBuf[0] = 0
            os.write(terminationBuf, 0, 1)
            os.flush()

            if (checkAck(`in`) != 0) return@withContext false

            os.close()
            channel.disconnect()

            onProgress(100)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } finally {
            try { os?.close() } catch (e: Exception) {}
            try { `in`?.close() } catch (e: Exception) {}
            channel?.disconnect()
        }
    }

    private fun checkAck(`in`: java.io.InputStream): Int {
        val b = `in`.read()
        if (b == 0) return 0
        if (b == -1) return b
        if (b == 1 || b == 2) {
            val sb = StringBuffer()
            var c: Int
            do {
                c = `in`.read()
                sb.append(c.toChar())
            } while (c != '\n'.code)
        }
        return b
    }

    suspend fun runSysupgrade(remotePath: String, keepSettings: Boolean): Boolean = withContext(Dispatchers.IO) {
        val session = sshSession ?: return@withContext false
        if (!session.isConnected) return@withContext false

        try {
            val channel = session.openChannel("exec") as ChannelExec
            val args = if (keepSettings) "-v" else "-n -v"
            val command = "(sleep 5; /sbin/sysupgrade $args $remotePath) > /dev/null 2>&1 &"

            channel.setCommand(command)
            channel.connect(5000)
            channel.disconnect()
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun checkInternetConnection(): Boolean = withContext(Dispatchers.IO) {
        val result = executeRaw("ping -c 1 -W 2 8.8.8.8")
        result.contains("bytes from") && !result.contains("100% packet loss")
    }

    suspend fun configureWanDHCP() = withContext(Dispatchers.IO) {
        val currentProto = executeRaw("uci get network.wan.proto")
        if (currentProto.trim() == "dhcp") return@withContext

        val cmds = listOf("uci set network.wan.proto='dhcp'")
        executeRaw(cmds.joinToString(" ; "))
    }

    suspend fun configureWanPPPoE(user: String, pass: String) {
        val cmds = listOf(
            "uci set network.wan.proto='pppoe'",
            "uci set network.wan.username='$user'",
            "uci set network.wan.password='$pass'",
            "uci set network.wan.ipv6='auto'",
            "uci set network.wan.norelease='1'",
            "uci del network.wan6",
            "uci set network.globals.packet_steering='1'"
        )
        executeRaw(cmds.joinToString(" ; "))
    }

    suspend fun configureWanStatic(ip: String, mask: String, gateway: String, dns1: String, dns2: String) {
        val broadcast = try {
            val parts = ip.split(".")
            if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}.255" else "192.168.1.255"
        } catch (e: Exception) { "192.168.1.255" }

        val cmds = mutableListOf(
            "uci set network.wan.proto='static'",
            "uci set network.wan.ipaddr='$ip'",
            "uci set network.wan.netmask='$mask'",
            "uci set network.wan.gateway='$gateway'",
            "uci set network.wan.broadcast='$broadcast'",
            "uci del network.wan.dns",
            "uci add_list network.wan.dns='$dns1'"
        )
        if (dns2.isNotBlank()) {
            cmds.add("uci add_list network.wan.dns='$dns2'")
        }
        cmds.add("uci del network.wan6")
        cmds.add("uci set network.globals.packet_steering='1'")

        executeRaw(cmds.joinToString(" ; "))
    }

    suspend fun updateWifiCredentials(radioName: String, ssidSection: String, newSsid: String, newKey: String, encryption: String) {
        val cmds = mutableListOf<String>()
        cmds.add("uci set wireless.$radioName.disabled='0'")
        cmds.add("uci set $ssidSection.disabled='0'")
        cmds.add("uci set $ssidSection.ssid='$newSsid'")
        cmds.add("uci set $ssidSection.encryption='$encryption'")

        if (encryption != "none") {
            cmds.add("uci set $ssidSection.key='$newKey'")
        } else {
            cmds.add("uci del $ssidSection.key")
        }
        executeRaw(cmds.joinToString(" ; "))
    }

    suspend fun applyAndReloadWifi() {
        executeRaw("uci commit wireless ; wifi reload")
    }

    suspend fun applyQuickSetupChanges() = withContext(Dispatchers.IO) {
        try {
            // Apply Firewall optimizations as requested in Step 3
            applyFirewallOptimizations()
            executeRaw("uci commit network ; uci commit wireless ; /etc/init.d/network restart ; wifi reload")
        } catch (e: Exception) {
            // Network restart might break connection momentarily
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

    private suspend fun getVirtualInterfaceForRadio(radioName: String, ifaceSection: String): String {
        val ubusOutput = executeRaw("ubus call network.wireless status")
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
                            val section = iface.optString("section")
                            if (section == ifaceSection) {
                                return iface.optString("ifname", "")
                            }
                        }
                    }
                }
            } catch (e: Exception) {}
        }

        val iwinfoOutput = executeRaw("iwinfo")
        if (iwinfoOutput.isNotBlank()) {
            val lines = iwinfoOutput.lines()
            for (line in lines) {
                if (line.contains("ESSID") && line.contains(ifaceSection)) {
                    val parts = line.split("\\s+".toRegex())
                    if (parts.isNotEmpty()) {
                        return parts[0]
                    }
                }
            }
        }

        val radioNumber = radioName.removePrefix("radio").toIntOrNull() ?: 0
        return "phy${radioNumber}-ap0"
    }

    suspend fun getRadioConfig(radioName: String, ifaceSection: String): RadioConfig = withContext(Dispatchers.IO) {
        val channel = executeRaw("uci get wireless.$radioName.channel").ifBlank { "auto" }
        val htmode = executeRaw("uci get wireless.$radioName.htmode").ifBlank { "HT20" }
        val country = executeRaw("uci get wireless.$radioName.country").trim().replace("'", "")
        val bandRaw = executeRaw("uci get wireless.$radioName.band")
        val targetSection = ifaceSection.ifBlank { "default_$radioName" }
        val wmmVal = executeRaw("uci get wireless.$targetSection.wmm")
        val wmm = wmmVal != "0"
        val supportedChannels = getSupportedChannelsFromIwList(radioName)

        val virtualInterface = getVirtualInterfaceForRadio(radioName, targetSection)

        val htListRaw = if (virtualInterface.isNotBlank()) {
            executeRaw("iwinfo $virtualInterface htmodelist")
        } else {
            executeRaw("iwinfo $radioName htmodelist")
        }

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
            countryCode = country,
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
        var network = "lan"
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
                    keyPart.endsWith(".network") -> network = value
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
            network = network,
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
        commands.add("uci set $s.network='${config.network}'")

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

        if (config.countryCode.isEmpty()) {
            commands.add("uci del wireless.$r.country")
        } else {
            commands.add("uci set wireless.$r.country='${config.countryCode}'")
        }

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