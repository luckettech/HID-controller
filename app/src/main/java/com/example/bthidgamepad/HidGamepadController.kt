package com.example.bthidgamepad

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.Executors

data class KeyMapping(
    val id: String,
    val label: String,
    val buttonBit: Int,
    val axisTarget: String = "NONE"
)

object GamepadHidSpec {
    val DESCRIPTOR: ByteArray = byteArrayOf(
        0x05, 0x01,
        0x09, 0x05,
        0xA1.toByte(), 0x01,
        0x05, 0x09,
        0x19, 0x01,
        0x29, 0x10,
        0x15, 0x00,
        0x25, 0x01,
        0x75, 0x01,
        0x95.toByte(), 0x10,
        0x81.toByte(), 0x02,
        0x05, 0x01,
        0x09, 0x01,
        0xA1.toByte(), 0x00,
        0x09, 0x30,
        0x09, 0x31,
        0x09, 0x32,
        0x09, 0x35,
        0x15, 0x81.toByte(),
        0x25, 0x7F,
        0x75, 0x08,
        0x95.toByte(), 0x04,
        0x81.toByte(), 0x02,
        0xC0.toByte(),
        0xC0.toByte()
    )
}

@SuppressLint("MissingPermission")
class HidGamepadController(context: Context) {

    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    val adapter: BluetoothAdapter? = bluetoothManager.adapter

    private val executor = Executors.newSingleThreadExecutor()
    private var hidDevice: BluetoothHidDevice? = null
    private var connectedHost: BluetoothDevice? = null
    private var isAppRegistered = false

    private var udpEnabled: Boolean = true
    private var udpHostIp: String = ""
    private var udpPort: Int = 5555

    private val _status = MutableStateFlow("Pronto (Wi-Fi UDP)")
    val status: StateFlow<String> = _status

    private val _connectedDeviceName = MutableStateFlow<String?>(null)
    val connectedDeviceName: StateFlow<String?> = _connectedDeviceName

    private val activeKeys = mutableSetOf<String>()
    private var leftStickX: Int = 0
    private var leftStickY: Int = 0
    private var rightStickX: Int = 0
    private var rightStickY: Int = 0

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            isAppRegistered = registered
        }

        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connectedHost = device
                    _connectedDeviceName.value = device?.name ?: device?.address ?: "Host"
                    _status.value = "Connesso come HID a ${_connectedDeviceName.value}"
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (connectedHost?.address == device?.address) {
                        connectedHost = null
                        _connectedDeviceName.value = null
                    }
                }
            }
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
            if (profile == BluetoothProfile.HID_DEVICE && proxy is BluetoothHidDevice) {
                hidDevice = proxy
                registerHidApp()
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                isAppRegistered = false
                hidDevice = null
                connectedHost = null
            }
        }
    }

    fun configureUdp(enabled: Boolean, hostIp: String, port: Int = 5555) {
        udpEnabled = enabled
        udpHostIp = hostIp.trim()
        udpPort = port
        if (udpEnabled) {
            if (udpHostIp.isBlank()) {
                _status.value = "Inserisci l'IP dell'altro dispositivo"
            } else {
                _status.value = "UDP attivo verso $udpHostIp:$udpPort"
            }
        } else {
            _status.value = "Modalità BT HID"
        }
    }

    fun initProxy(context: Context) {
        val btAdapter = adapter ?: return
        try {
            btAdapter.getProfileProxy(context.applicationContext, profileListener, BluetoothProfile.HID_DEVICE)
        } catch (_: Exception) {
        }
    }

    private fun registerHidApp() {
        val deviceProfile = hidDevice ?: return
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Android PS2 Virtual Pad",
            "DualShock-style Controller",
            "Android",
            BluetoothHidDevice.SUBCLASS1_COMBO,
            GamepadHidSpec.DESCRIPTOR
        )
        val qos = BluetoothHidDeviceAppQosSettings(
            BluetoothHidDeviceAppQosSettings.SERVICE_GUARANTEED,
            200, 2, 200, 2, 10000
        )
        try {
            deviceProfile.registerApp(sdp, qos, qos, executor, hidCallback)
        } catch (_: Exception) {
        }
    }

    fun getBondedDevices(): List<BluetoothDevice> =
        adapter?.bondedDevices?.toList() ?: emptyList()

    fun connectToHost(device: BluetoothDevice) {
        val profile = hidDevice ?: return
        if (!isAppRegistered) {
            registerHidApp()
        }
        profile.connect(device)
    }

    fun disconnectHost() {
        val profile = hidDevice ?: return
        connectedHost?.let { profile.disconnect(it) }
    }

    fun setKeyState(mapping: KeyMapping, pressed: Boolean, allMappings: List<KeyMapping>) {
        if (pressed) {
            activeKeys.add(mapping.id)
        } else {
            activeKeys.remove(mapping.id)
        }
        sendCurrentReport(allMappings)
    }

    fun setLeftStick(x: Float, y: Float, allMappings: List<KeyMapping>) {
        leftStickX = (x.coerceIn(-1f, 1f) * 127).toInt()
        leftStickY = (y.coerceIn(-1f, 1f) * 127).toInt()
        sendCurrentReport(allMappings)
    }

    fun setRightStick(x: Float, y: Float, allMappings: List<KeyMapping>) {
        rightStickX = (x.coerceIn(-1f, 1f) * 127).toInt()
        rightStickY = (y.coerceIn(-1f, 1f) * 127).toInt()
        sendCurrentReport(allMappings)
    }

    private fun sendCurrentReport(allMappings: List<KeyMapping>) {
        var buttonsMask = 0
        var axisX = 0
        var axisY = 0
        var axisZ = 0
        var axisRz = 0

        for (m in allMappings) {
            if (m.id in activeKeys) {
                if (m.buttonBit in 0..15) {
                    buttonsMask = buttonsMask or (1 shl m.buttonBit)
                }
                when (m.axisTarget) {
                    "X_POS" -> axisX = 127
                    "X_NEG" -> axisX = -127
                    "Y_POS" -> axisY = 127
                    "Y_NEG" -> axisY = -127
                    "Z_POS" -> axisZ = 127
                    "Z_NEG" -> axisZ = -127
                    "RZ_POS" -> axisRz = 127
                    "RZ_NEG" -> axisRz = -127
                }
            }
        }

        if (leftStickX != 0) axisX = leftStickX
        if (leftStickY != 0) axisY = leftStickY
        if (rightStickX != 0) axisZ = rightStickX
        if (rightStickY != 0) axisRz = rightStickY

        val btnLow = (buttonsMask and 0xFF).toByte()
        val btnHigh = ((buttonsMask shr 8) and 0xFF).toByte()

        val report = byteArrayOf(
            btnLow,
            btnHigh,
            axisX.toByte(),
            axisY.toByte(),
            axisZ.toByte(),
            axisRz.toByte()
        )

        if (udpEnabled && udpHostIp.isNotBlank()) {
            sendUdpPacket(udpHostIp, udpPort, report)
        }

        val profile = hidDevice
        val host = connectedHost
        if (profile != null && host != null) {
            try {
                profile.sendReport(host, 0, report)
            } catch (_: Exception) {
            }
        }
    }

    private fun sendUdpPacket(hostIp: String, port: Int, payload: ByteArray) {
        executor.execute {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket()
                val address = InetAddress.getByName(hostIp)
                val packet = DatagramPacket(payload, payload.size, address, port)
                socket.send(packet)
            } catch (_: Exception) {
            } finally {
                socket?.close()
            }
        }
    }

    fun release(context: Context) {
        try {
            hidDevice?.let { profile ->
                connectedHost?.let { profile.disconnect(it) }
                if (isAppRegistered) profile.unregisterApp()
            }
            adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hidDevice)
        } catch (_: Exception) {
        }
    }
}
