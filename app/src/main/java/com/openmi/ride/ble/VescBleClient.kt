package com.openmi.ride.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import com.openmi.ride.vesc.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class BleDeviceItem(
    val name: String,
    val address: String,
    val rssi: Int
)

enum class BleConnectionState { DISCONNECTED, SCANNING, CONNECTING, CONNECTED }

data class FwInfo(
    val fwMajor: Int = 0,
    val fwMinor: Int = 0,
    val hwName: String = "",
    val uuidHex: String = ""
)

class VescBleClient(private val context: Context) {
    companion object {
        val NUS_SERVICE: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
        val NUS_RX: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
        val NUS_TX: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter: BluetoothAdapter? get() = btManager.adapter

    private var gatt: BluetoothGatt? = null
    private var rxChar: BluetoothGattCharacteristic? = null
    private var pollJob: Job? = null

    private val _connectionState = MutableStateFlow(BleConnectionState.DISCONNECTED)
    val connectionState: StateFlow<BleConnectionState> = _connectionState.asStateFlow()

    private val _connectedName = MutableStateFlow("")
    val connectedName: StateFlow<String> = _connectedName.asStateFlow()

    private val _scannedDevices = MutableStateFlow<List<BleDeviceItem>>(emptyList())
    val scannedDevices: StateFlow<List<BleDeviceItem>> = _scannedDevices.asStateFlow()

    private val _values = MutableStateFlow(VescValues())
    val values: StateFlow<VescValues> = _values.asStateFlow()

    private val _bms = MutableStateFlow(BmsValues())
    val bms: StateFlow<BmsValues> = _bms.asStateFlow()

    private val _dash = MutableStateFlow(DashState())
    val dash: StateFlow<DashState> = _dash.asStateFlow()

    private val _mcConf = MutableStateFlow<McConfPatch?>(null)
    val mcConf: StateFlow<McConfPatch?> = _mcConf.asStateFlow()

    private val _appConf = MutableStateFlow<AppConfPatch?>(null)
    val appConf: StateFlow<AppConfPatch?> = _appConf.asStateFlow()

    private val _fwInfo = MutableStateFlow(FwInfo())
    val fwInfo: StateFlow<FwInfo> = _fwInfo.asStateFlow()

    private val _openMi = MutableStateFlow(OpenMiSettings())
    val openMi: StateFlow<OpenMiSettings> = _openMi.asStateFlow()

    private val _terminalLines = MutableStateFlow<List<String>>(emptyList())
    val terminalLines: StateFlow<List<String>> = _terminalLines.asStateFlow()

    private val _statusBanner = MutableStateFlow("Not connected")
    val statusBanner: StateFlow<String> = _statusBanner.asStateFlow()

    private val parser = VescStreamParser { payload -> handlePacket(payload) }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val dev = result.device ?: return
            val name = result.scanRecord?.deviceName ?: dev.name ?: return
            if (name.isBlank()) return
            val item = BleDeviceItem(name = name, address = dev.address, rssi = result.rssi)
            val current = _scannedDevices.value.toMutableList()
            val idx = current.indexOfFirst { it.address == item.address }
            if (idx >= 0) current[idx] = item else current.add(item)
            current.sortByDescending { (if (it.name.contains("VESC", true) || it.name.contains("Xiaomi", true)) 1000 else 0) + it.rssi }
            _scannedDevices.value = current
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        val scanner = adapter?.bluetoothLeScanner ?: run {
            _statusBanner.value = "Bluetooth unavailable"
            return
        }
        _scannedDevices.value = emptyList()
        _connectionState.value = BleConnectionState.SCANNING
        _statusBanner.value = "Scanning for Xiaomi-VESC..."
        try {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(null, settings, scanCallback)
            scope.launch {
                delay(10_000)
                if (_connectionState.value == BleConnectionState.SCANNING) {
                    stopScan()
                }
            }
        } catch (e: Exception) {
            _statusBanner.value = "Scan error: ${e.message}"
            _connectionState.value = BleConnectionState.DISCONNECTED
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        try {
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {}
        if (_connectionState.value == BleConnectionState.SCANNING) {
            _connectionState.value = BleConnectionState.DISCONNECTED
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String, displayName: String = address) {
        stopScan()
        disconnect()
        val dev = adapter?.getRemoteDevice(address) ?: return
        _connectionState.value = BleConnectionState.CONNECTING
        _connectedName.value = displayName
        _statusBanner.value = "Connecting to $displayName..."
        parser.reset()
        gatt = dev.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        pollJob?.cancel()
        pollJob = null
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {}
        gatt = null
        rxChar = null
        _connectionState.value = BleConnectionState.DISCONNECTED
        _statusBanner.value = "Disconnected"
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                pollJob?.cancel()
                rxChar = null
                _connectionState.value = BleConnectionState.DISCONNECTED
                _statusBanner.value = "Disconnected"
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val svc = g.getService(NUS_SERVICE)
            if (svc == null) {
                _statusBanner.value = "NUS service not found"
                disconnect()
                return
            }
            rxChar = svc.getCharacteristic(NUS_RX)
            val txChar = svc.getCharacteristic(NUS_TX)
            if (txChar != null) {
                g.setCharacteristicNotification(txChar, true)
                val desc = txChar.getDescriptor(CCCD_UUID)
                if (desc != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        g.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        g.writeDescriptor(desc)
                    }
                }
            }
            _connectionState.value = BleConnectionState.CONNECTED
            _statusBanner.value = "Connected"
            startPolling()
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == NUS_TX) {
                parser.feed(value)
            }
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (characteristic.uuid == NUS_TX) {
                @Suppress("DEPRECATION")
                val v = characteristic.value ?: return
                parser.feed(v)
            }
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            delay(400)
            sendCommand(byteArrayOf(VescCommands.COMM_FW_VERSION.toByte()))
            delay(200)
            sendTerminalCmd("mode")
            delay(250)
            requestMcConf()
            delay(350)
            requestAppConf()
            var tick = 0
            while (isActive && _connectionState.value == BleConnectionState.CONNECTED) {
                sendCommand(byteArrayOf(VescCommands.COMM_GET_VALUES.toByte()))
                if (tick % 5 == 0) {
                    delay(45)
                    sendCommand(byteArrayOf(VescCommands.COMM_BMS_GET_VALUES.toByte()))
                }
                if (tick % 3 == 1) {
                    delay(45)
                    sendCommand(byteArrayOf(VescCommands.CAMILO_TO_DASH.toByte()))
                }
                tick++
                delay(180)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun sendCommand(payload: ByteArray) {
        val g = gatt ?: return
        val rx = rxChar ?: return
        val framed = VescProtocol.pack(payload)
        scope.launch {
            var offset = 0
            while (offset < framed.size) {
                val end = minOf(offset + 20, framed.size)
                val chunk = framed.copyOfRange(offset, end)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeCharacteristic(rx, chunk, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
                } else {
                    @Suppress("DEPRECATION")
                    rx.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                    @Suppress("DEPRECATION")
                    rx.value = chunk
                    @Suppress("DEPRECATION")
                    g.writeCharacteristic(rx)
                }
                offset = end
                if (offset < framed.size) delay(10)
            }
        }
    }

    fun requestMcConf() {
        sendCommand(byteArrayOf(VescCommands.COMM_GET_MCCONF.toByte()))
    }

    fun writeMcConf(conf: McConfPatch) {
        val payload = McConfCodec.encodeForSetMcconf(conf)
        sendCommand(payload)
        _mcConf.value = conf
        _statusBanner.value = "Motor config written to Flash"
    }

    fun requestAppConf() {
        sendCommand(byteArrayOf(VescCommands.COMM_GET_APPCONF.toByte()))
    }

    fun writeAppConf(conf: AppConfPatch) {
        val payload = AppConfCodec.encodeForSetAppconf(conf)
        sendCommand(payload)
        _appConf.value = conf
        _statusBanner.value = "App config written to Flash"
    }

    fun sendTerminalCmd(cmd: String) {
        val bytes = cmd.toByteArray(Charsets.UTF_8)
        val payload = ByteArray(bytes.size + 1)
        payload[0] = VescCommands.COMM_TERMINAL_CMD.toByte()
        bytes.copyInto(payload, 1)
        sendCommand(payload)
        appendTerminal("> $cmd")
    }

    fun saveOpenMiSettings(cfg: OpenMiSettings) {
        _openMi.value = cfg
        scope.launch {
            sendTerminalCmd("mode 1 ${cfg.ecoKmh} ${cfg.ecoAmp}")
            delay(360)
            sendTerminalCmd("mode 2 ${cfg.driveKmh} ${cfg.driveAmp}")
            delay(360)
            sendTerminalCmd("mode 3 ${cfg.sportKmh} ${cfg.sportAmp}")
            delay(360)
            sendTerminalCmd("kick ${cfg.kickstartKmh}")
            delay(360)
            sendTerminalCmd("cruise ${cfg.cruiseMode} ${cfg.cruiseDelaySec} ${if (cfg.cruiseBeep) 1 else 0}")
            _statusBanner.value = "OpenMi settings saved"
        }
    }

    private fun appendTerminal(line: String) {
        val list = (_terminalLines.value + line).takeLast(120)
        _terminalLines.value = list
    }

    private fun handlePacket(pl: ByteArray) {
        if (pl.isEmpty()) return
        when (pl[0].toInt() and 0xFF) {
            VescCommands.COMM_GET_VALUES -> {
                val mc = _mcConf.value
                val parsed = VescProtocol.parseValues(
                    pl,
                    wheelDiamM = mc?.wheelDiameterM ?: 0.241f,
                    poles = mc?.motorPoles ?: 30
                ) ?: return
                val battPct = _bms.value.socPct.takeIf { it > 0f } ?: _dash.value.batteryPct.toFloat()
                _values.value = parsed.copy(batteryLevel = battPct)
            }
            VescCommands.COMM_BMS_GET_VALUES -> {
                VescProtocol.parseBmsValues(pl)?.let { _bms.value = it }
            }
            VescCommands.CAMILO_TO_DASH -> {
                VescProtocol.parseDashState(pl)?.let { _dash.value = it }
            }
            VescCommands.COMM_FW_VERSION -> {
                if (pl.size >= 4) {
                    val maj = pl[1].toInt() and 0xFF
                    val min = pl[2].toInt() and 0xFF
                    var idx = 3
                    while (idx < pl.size && pl[idx].toInt() != 0) idx++
                    val hw = String(pl, 3, (idx - 3).coerceAtLeast(0), Charsets.UTF_8)
                    val uuidStart = idx + 1
                    val uuid = if (uuidStart + 12 <= pl.size) {
                        pl.copyOfRange(uuidStart, uuidStart + 12).joinToString("") { "%02X".format(it) }
                    } else ""
                    _fwInfo.value = FwInfo(maj, min, hw, uuid)
                }
            }
            VescCommands.COMM_GET_MCCONF -> {
                McConfCodec.decode(pl)?.let { _mcConf.value = it }
            }
            VescCommands.COMM_SET_MCCONF -> {
                _statusBanner.value = "MCCONF ACK OK"
            }
            VescCommands.COMM_GET_APPCONF -> {
                AppConfCodec.decode(pl)?.let { _appConf.value = it }
            }
            VescCommands.COMM_SET_APPCONF -> {
                _statusBanner.value = "APPCONF ACK OK"
            }
            VescCommands.COMM_PRINT -> {
                val text = String(pl, 1, pl.size - 1, Charsets.UTF_8).trim()
                if (text.isNotEmpty()) {
                    appendTerminal(text)
                    parseOpenMiTerminalReply(text)
                }
            }
        }
    }

    private fun parseOpenMiTerminalReply(text: String) {
        val modeRx = Regex("""1\(ECO\)=(\d+)\s*kmh\s*(\d+)[A%].*2\(D\)=(\d+)\s*kmh\s*(\d+)[A%].*3\(S\)=(\d+)\s*kmh\s*(\d+)[A%]""")
        val m = modeRx.find(text) ?: return
        val kick = Regex("""Kick=(\d+)\s*kmh""").find(text)?.groupValues?.get(1)?.toIntOrNull()
        val cruise = Regex("""Cruise=(\d+),\s*Delay=(\d+),\s*Beep=(\d+)""").find(text)
        _openMi.value = OpenMiSettings(
            ecoKmh = m.groupValues[1].toInt(),
            ecoAmp = m.groupValues[2].toInt(),
            driveKmh = m.groupValues[3].toInt(),
            driveAmp = m.groupValues[4].toInt(),
            sportKmh = m.groupValues[5].toInt(),
            sportAmp = m.groupValues[6].toInt(),
            kickstartKmh = kick ?: _openMi.value.kickstartKmh,
            cruiseMode = cruise?.groupValues?.get(1)?.toIntOrNull() ?: _openMi.value.cruiseMode,
            cruiseDelaySec = cruise?.groupValues?.get(2)?.toIntOrNull() ?: _openMi.value.cruiseDelaySec,
            cruiseBeep = (cruise?.groupValues?.get(3)?.toIntOrNull() ?: 1) != 0
        )
    }
}
