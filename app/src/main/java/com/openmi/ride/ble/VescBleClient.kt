package com.openmi.ride.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.util.Log
import com.openmi.ride.vesc.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class BleDeviceItem(
    val name: String,
    val address: String,
    val rssi: Int
)

enum class BleConnectionState { DISCONNECTED, SCANNING, WAITING, CONNECTING, CONNECTED }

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

    @Volatile private var gatt: BluetoothGatt? = null
    private var rxChar: BluetoothGattCharacteristic? = null
    private var connectionTimeout: Job? = null
    private var pollJob: Job? = null
    private var scanTimeout: Job? = null
    private val writeMutex = Mutex()
    private val configMutex = Mutex()
    private val pollingPaused = AtomicBoolean(false)
    @Volatile private var cccdReady: CompletableDeferred<Unit>? = null
    @Volatile private var pendingMcConf: CompletableDeferred<Boolean>? = null
    @Volatile private var pendingAppConf: CompletableDeferred<Boolean>? = null
    @Volatile private var pendingMcDefault: CompletableDeferred<Boolean>? = null
    @Volatile private var pendingAppDefault: CompletableDeferred<Boolean>? = null
    @Volatile private var pendingModes: CompletableDeferred<Boolean>? = null
    private var writeTimeout: Job? = null
    private var profileModes: OpenMiSettings? = null
    private var expectedModes: OpenMiSettings? = null
    private var modeWriter: Job? = null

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

    private val _dash = MutableStateFlow<DashState?>(null)
    val dash = _dash.asStateFlow()

    private val _setup = MutableStateFlow<SetupReadings?>(null)
    val setup = _setup.asStateFlow()

    private val _mcDefaults = MutableStateFlow<McConfPatch?>(null)
    val mcDefaults = _mcDefaults.asStateFlow()
    private val _appDefaults = MutableStateFlow<AppConfPatch?>(null)
    val appDefaults = _appDefaults.asStateFlow()

    private val _modesRead = MutableStateFlow(false)
    val modesRead = _modesRead.asStateFlow()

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
            if (_connectionState.value != BleConnectionState.SCANNING) return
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

        override fun onScanFailed(errorCode: Int) {
            if (_connectionState.value != BleConnectionState.SCANNING) return
            stopScan()
            _statusBanner.value = "Scan failed ($errorCode)"
        }
    }

    @SuppressLint("MissingPermission")
    fun bluetoothEnabled(): Boolean = try {
        adapter?.isEnabled == true
    } catch (_: SecurityException) { false }

    @SuppressLint("MissingPermission")
    fun startScan() {
        if (_connectionState.value != BleConnectionState.DISCONNECTED) return
        if (!bluetoothEnabled()) {
            _statusBanner.value = "Bluetooth off"
            return
        }
        val scanner = try { adapter?.bluetoothLeScanner } catch (_: SecurityException) { null } ?: run {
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
            scanTimeout?.cancel()
            scanTimeout = scope.launch {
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
        if (_connectionState.value != BleConnectionState.SCANNING) return
        scanTimeout?.cancel()
        try {
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {}
        if (_connectionState.value == BleConnectionState.SCANNING) {
            _statusBanner.value = "Not connected"
            _connectionState.value = BleConnectionState.DISCONNECTED
        }
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun connect(address: String, displayName: String = address, auto: Boolean = false) {
        if (auto && _connectionState.value != BleConnectionState.DISCONNECTED) return
        stopScan()
        disconnect()
        try {
            val dev = adapter?.takeIf { it.isEnabled }?.getRemoteDevice(address)
            _connectionState.value = if (auto) BleConnectionState.WAITING else BleConnectionState.CONNECTING
            _connectedName.value = displayName
            _statusBanner.value = if (auto) "Auto-connect enabled" else "Connecting…"
            parser.reset()
            gatt = dev?.connectGatt(context, auto, gattCallback, BluetoothDevice.TRANSPORT_LE)
            val session = gatt
            if (session == null) disconnect("Bluetooth unavailable")
            else if (!auto) startConnectionTimeout(session)
        } catch (_: SecurityException) {
            disconnect("Bluetooth permission required")
        } catch (_: IllegalArgumentException) {
            disconnect("Invalid device address")
        }
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun disconnect(reason: String = "Disconnected") {
        if (_connectionState.value == BleConnectionState.SCANNING) stopScan()
        connectionTimeout?.cancel()
        connectionTimeout = null
        writeTimeout?.cancel()
        modeWriter?.cancel()
        profileModes = null
        expectedModes = null
        val previous = gatt
        gatt = null
        rxChar = null
        pollJob?.cancel()
        pollJob = null
        pollingPaused.set(false)
        cccdReady?.cancel()
        cccdReady = null
        pendingMcConf?.complete(false); pendingMcConf = null
        pendingAppConf?.complete(false); pendingAppConf = null
        pendingMcDefault?.complete(false); pendingMcDefault = null
        pendingAppDefault?.complete(false); pendingAppDefault = null
        pendingModes?.complete(false); pendingModes = null
        _connectionState.value = BleConnectionState.DISCONNECTED
        _connectedName.value = ""
        _statusBanner.value = reason
        // Never show a previous controller's readings or write its raw payload to a new GATT.
        _values.value = VescValues()
        _dash.value = null
        _setup.value = null
        _bms.value = BmsValues()
        _mcConf.value = null
        _appConf.value = null
        _mcDefaults.value = null
        _appDefaults.value = null
        _fwInfo.value = FwInfo()
        _openMi.value = OpenMiSettings()
        _modesRead.value = false
        try {
            previous?.disconnect()
            previous?.close()
        } catch (_: SecurityException) {}
    }

    private fun startConnectionTimeout(session: BluetoothGatt) {
        connectionTimeout?.cancel()
        connectionTimeout = scope.launch {
            delay(15_000)
            synchronized(this@VescBleClient) {
                if (gatt === session && _connectionState.value == BleConnectionState.CONNECTING)
                    disconnect("Connection timed out")
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (g !== gatt) return
            Log.d("VescBle", "onConnectionStateChange status=$status newState=$newState")
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                stopScan()
                _connectionState.value = BleConnectionState.CONNECTING
                _statusBanner.value = "Connecting…"
                startConnectionTimeout(g)
                g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                if (!g.discoverServices()) disconnect("Could not discover BLE services")
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                disconnect()
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (g !== gatt) return
            Log.d("VescBle", "onServicesDiscovered status=$status")
            val svc = g.getService(NUS_SERVICE)
            if (svc?.getCharacteristic(NUS_RX) == null || svc.getCharacteristic(NUS_TX) == null) {
                disconnect("NUS service not found")
                return
            }
            rxChar = svc.getCharacteristic(NUS_RX)
            val txChar = svc.getCharacteristic(NUS_TX)
            if (txChar != null) {
                g.setCharacteristicNotification(txChar, true)
                val desc = txChar.getDescriptor(CCCD_UUID)
                if (desc != null) {
                    cccdReady = CompletableDeferred()
                    val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        g.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        g.writeDescriptor(desc)
                    }
                    Log.d("VescBle", "writeDescriptor CCCD started=$ok")
                }
            }
            connectionTimeout?.cancel()
            _connectionState.value = BleConnectionState.CONNECTED
            _statusBanner.value = "Connected"
            startPolling()
        }

        override fun onDescriptorWrite(
            g: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (g === gatt && descriptor.uuid == CCCD_UUID) {
                Log.d("VescBle", "onDescriptorWrite CCCD status=$status")
                cccdReady?.complete(Unit)
            }
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (g === gatt && characteristic.uuid == NUS_TX) {
                parser.feed(value)
            }
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (g === gatt && characteristic.uuid == NUS_TX) {
                @Suppress("DEPRECATION")
                val v = characteristic.value ?: return
                parser.feed(v)
            }
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            withTimeoutOrNull(400) { cccdReady?.await() }
            delay(60)
            sendCommand(byteArrayOf(VescCommands.COMM_FW_VERSION.toByte()))
            delay(120)
            // Kick off background config sync while starting fast RT telemetry right away
            syncAllConfigs()
            var tick = 0
            while (isActive && _connectionState.value == BleConnectionState.CONNECTED) {
                if (pollingPaused.get() || _statusBanner.value.startsWith("Waiting for ")) {
                    delay(80)
                    continue
                }
                sendCommand(byteArrayOf(VescCommands.COMM_GET_VALUES.toByte()))
                if (tick % 5 == 0 && !pollingPaused.get()) {
                    delay(45)
                    sendCommand(byteArrayOf(VescCommands.COMM_BMS_GET_VALUES.toByte()))
                }
                if (tick % 5 == 2 && !pollingPaused.get()) {
                    delay(45)
                    sendCommand(byteArrayOf(VescCommands.COMM_GET_VALUES_SETUP.toByte()))
                }
                if (tick % 3 == 1 && !pollingPaused.get()) {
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
            // A poll or another shortcut must not insert packets into a multi-chunk config.
            writeMutex.withLock {
                if (g !== gatt) return@launch
                try {
                    writeFrame(g, rx, framed)
                    delay(10)
                } catch (_: SecurityException) {
                    if (g === gatt) disconnect("Bluetooth permission required")
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun writeFrame(g: BluetoothGatt, rx: BluetoothGattCharacteristic, framed: ByteArray) {
        val writeType = if ((rx.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }
        var offset = 0
        while (offset < framed.size && g === gatt) {
            val end = minOf(offset + 20, framed.size)
            val chunk = framed.copyOfRange(offset, end)
            var sent = false
            for (attempt in 1..6) {
                if (g !== gatt) return
                sent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val rc = g.writeCharacteristic(rx, chunk, writeType)
                    if (rc != BluetoothStatusCodes.SUCCESS && attempt == 6) {
                        Log.w("VescBle", "writeCharacteristic failed rc=$rc len=${chunk.size}")
                    }
                    rc == BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    rx.writeType = writeType
                    @Suppress("DEPRECATION")
                    rx.value = chunk
                    @Suppress("DEPRECATION")
                    g.writeCharacteristic(rx)
                }
                if (sent) break
                delay(20)
            }
            offset = end
            if (offset < framed.size) delay(12)
        }
    }

    private suspend fun fetchSerialized(
        label: String,
        timeoutMs: Long,
        retries: Int,
        setWaiter: (CompletableDeferred<Boolean>?) -> Unit,
        send: () -> Unit
    ): Boolean = configMutex.withLock {
        if (_connectionState.value != BleConnectionState.CONNECTED) return@withLock false
        pollingPaused.set(true)
        try {
            // Let any in-flight telemetry frame drain out of nRF51822 before requesting large configs.
            delay(160)
            for (attempt in 1..retries) {
                if (_connectionState.value != BleConnectionState.CONNECTED) return@withLock false
                if (!_statusBanner.value.startsWith("Waiting for ")) {
                    _statusBanner.value = "Reading $label…"
                }
                val waiter = CompletableDeferred<Boolean>()
                setWaiter(waiter)
                send()
                val ok = withTimeoutOrNull(timeoutMs) { waiter.await() } == true
                setWaiter(null)
                if (ok) return@withLock true
                delay(250)
            }
            false
        } finally {
            setWaiter(null)
            pollingPaused.set(false)
        }
    }

    private suspend fun fetchMcConf(): Boolean = fetchSerialized(
        label = "MCCONF",
        timeoutMs = 1500L,
        retries = 2,
        setWaiter = { pendingMcConf = it },
        send = { sendCommand(byteArrayOf(VescCommands.COMM_GET_MCCONF.toByte())) }
    )

    private suspend fun fetchAppConf(): Boolean = fetchSerialized(
        label = "APPCONF",
        timeoutMs = 1500L,
        retries = 2,
        setWaiter = { pendingAppConf = it },
        send = { sendCommand(byteArrayOf(VescCommands.COMM_GET_APPCONF.toByte())) }
    )

    private suspend fun fetchOpenMiModes(): Boolean = fetchSerialized(
        label = "OpenMi",
        timeoutMs = 1000L,
        retries = 2,
        setWaiter = { pendingModes = it },
        send = { sendTerminalCmd("mode") }
    )

    fun syncAllConfigs() {
        scope.launch {
            val mcOk = fetchMcConf()
            val appOk = fetchAppConf()
            val modeOk = fetchOpenMiModes()
            if (_connectionState.value == BleConnectionState.CONNECTED && !_statusBanner.value.startsWith("Waiting for ")) {
                _statusBanner.value = if (mcOk && appOk && modeOk) "Connected" else "Connected (partial cfg)"
            }
        }
    }

    fun requestMcConf() {
        scope.launch {
            fetchMcConf()
            if (_connectionState.value == BleConnectionState.CONNECTED && !_statusBanner.value.startsWith("Waiting for ")) {
                _statusBanner.value = "Connected"
            }
        }
    }

    fun requestOpenMiModes() {
        scope.launch {
            fetchOpenMiModes()
            if (_connectionState.value == BleConnectionState.CONNECTED && !_statusBanner.value.startsWith("Waiting for ")) {
                _statusBanner.value = "Connected"
            }
        }
    }

    private fun awaitWrite(kind: String) {
        val pending = "Waiting for $kind ACK"
        _statusBanner.value = pending
        writeTimeout?.cancel()
        writeTimeout = scope.launch {
            delay(6000)
            synchronized(this@VescBleClient) {
                if (isActive && _statusBanner.value == pending) {
                    profileModes = null
                    expectedModes = null
                    _statusBanner.value = "Write unconfirmed: $kind"
                }
            }
        }
    }

    fun writeMcConf(conf: McConfPatch) {
        writeMotor(conf, null)
    }

    @Synchronized
    fun writeMotor(conf: McConfPatch, modes: OpenMiSettings?): Boolean {
        if (_connectionState.value != BleConnectionState.CONNECTED ||
            _statusBanner.value.startsWith("Waiting for ") || (modes != null && !_modesRead.value) ||
            conf.rawPayload !== _mcConf.value?.rawPayload || conf.rawPayload.size != McConfCodec.EXPECTED_LENGTH) return false
        profileModes = modes
        awaitWrite("MCCONF")
        sendCommand(McConfCodec.encodeForSetMcconf(conf))
        return true
    }

    fun requestDefaults(motor: Boolean) {
        scope.launch {
            val cmd = if (motor) VescCommands.COMM_GET_MCCONF_DEFAULT else VescCommands.COMM_GET_APPCONF_DEFAULT
            fetchSerialized(
                label = if (motor) "MC defaults" else "APP defaults",
                timeoutMs = 2400L,
                retries = 2,
                setWaiter = { if (motor) pendingMcDefault = it else pendingAppDefault = it },
                send = { sendCommand(byteArrayOf(cmd.toByte())) }
            )
            if (_connectionState.value == BleConnectionState.CONNECTED && !_statusBanner.value.startsWith("Waiting for ")) {
                _statusBanner.value = "Connected"
            }
        }
    }

    fun requestAppConf() {
        scope.launch {
            fetchAppConf()
            if (_connectionState.value == BleConnectionState.CONNECTED && !_statusBanner.value.startsWith("Waiting for ")) {
                _statusBanner.value = "Connected"
            }
        }
    }

    @Synchronized
    fun writeAppConf(conf: AppConfPatch) {
        if (_statusBanner.value.startsWith("Waiting for ")) return
        if (_connectionState.value != BleConnectionState.CONNECTED ||
            conf.rawPayload !== _appConf.value?.rawPayload || conf.rawPayload.size != AppConfCodec.EXPECTED_LENGTH) return
        awaitWrite("APPCONF")
        sendCommand(AppConfCodec.encodeForSetAppconf(conf))
    }

    fun sendTerminalCmd(cmd: String) {
        val bytes = cmd.toByteArray(Charsets.UTF_8)
        val payload = ByteArray(bytes.size + 1)
        payload[0] = VescCommands.COMM_TERMINAL_CMD.toByte()
        bytes.copyInto(payload, 1)
        sendCommand(payload)
        appendTerminal("> $cmd")
    }

    @Synchronized
    fun saveOpenMiSettings(cfg: OpenMiSettings) {
        val session = gatt ?: return
        if (!_modesRead.value || _statusBanner.value.startsWith("Waiting for ")) return
        val changes = OpenMiModes.changes(_openMi.value, cfg)
        if (changes.isEmpty()) return
        expectedModes = cfg
        awaitWrite("OpenMi")
        modeWriter = scope.launch {
            for (cmd in changes) {
                synchronized(this@VescBleClient) {
                    if (gatt !== session || expectedModes !== cfg) return@launch
                    sendTerminalCmd(cmd)
                }
                delay(360)
            }
            synchronized(this@VescBleClient) {
                if (gatt !== session) return@launch
                sendTerminalCmd("mode")
                // Mode commands also change the controller's raw MCCONF.
                requestMcConf()
            }
        }
    }

    private fun appendTerminal(line: String) {
        val list = (_terminalLines.value + line).takeLast(120)
        _terminalLines.value = list
    }

    @Synchronized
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
                val battPct = _bms.value.takeIf { it.cellsMv.isNotEmpty() }?.socPct ?: _dash.value?.batteryPct?.toFloat() ?: 0f
                _values.value = parsed.copy(batteryLevel = battPct)
            }
            VescCommands.COMM_GET_VALUES_SETUP -> VescProtocol.parseSetup(pl)?.let { _setup.value = it }
            VescCommands.COMM_GET_MCCONF_DEFAULT -> {
                McConfCodec.decode(pl.copyOfRange(1, pl.size))?.let {
                    _mcDefaults.value = it
                    pendingMcDefault?.complete(true)
                }
            }
            VescCommands.COMM_GET_APPCONF_DEFAULT -> {
                AppConfCodec.decode(pl.copyOfRange(1, pl.size))?.let {
                    _appDefaults.value = it
                    pendingAppDefault?.complete(true)
                }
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
                val decoded = McConfCodec.decode(pl)
                Log.d("VescBle", "RX COMM_GET_MCCONF len=${pl.size} decoded=${decoded != null} head=${pl.take(6).joinToString(" ") { "%02X".format(it) }}")
                decoded?.let {
                    _mcConf.value = it
                    pendingMcConf?.complete(true)
                }
            }
            VescCommands.COMM_SET_MCCONF -> {
                if (_statusBanner.value != "Waiting for MCCONF ACK") return
                writeTimeout?.cancel()
                _statusBanner.value = "MCCONF ACK OK"
                val modes = profileModes
                profileModes = null
                requestMcConf()
                if (modes != null) saveOpenMiSettings(modes)
            }
            VescCommands.COMM_GET_APPCONF -> {
                val decoded = AppConfCodec.decode(pl)
                Log.d("VescBle", "RX COMM_GET_APPCONF len=${pl.size} decoded=${decoded != null} head=${pl.take(6).joinToString(" ") { "%02X".format(it) }}")
                decoded?.let {
                    _appConf.value = it
                    pendingAppConf?.complete(true)
                }
            }
            VescCommands.COMM_SET_APPCONF -> {
                if (_statusBanner.value != "Waiting for APPCONF ACK") return
                writeTimeout?.cancel()
                _statusBanner.value = "APPCONF ACK OK"
                requestAppConf()
            }
            VescCommands.COMM_PRINT -> {
                val text = String(pl, 1, pl.size - 1, Charsets.UTF_8).trim()
                Log.d("VescBle", "RX COMM_PRINT: $text")
                if (text.isNotEmpty()) {
                    appendTerminal(text)
                    parseOpenMiTerminalReply(text)
                }
            }
        }
    }

    private fun parseOpenMiTerminalReply(text: String) {
        val received = OpenMiModes.parse(text) ?: return
        _modesRead.value = true
        _openMi.value = received
        pendingModes?.complete(true)
        val expected = expectedModes ?: return
        writeTimeout?.cancel()
        expectedModes = null
        _statusBanner.value = if (received == expected) "OpenMi ACK OK" else "Write unconfirmed: OpenMi"
    }
}
