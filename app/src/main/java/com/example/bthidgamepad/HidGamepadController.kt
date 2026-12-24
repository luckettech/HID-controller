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
import java.util.concurrent.Executors

/**
 * Azione logica del pulsante sull'app e bit/asse HID a cui è mappata.
 * buttonBit: 0..7 -> corrisponde ai bit 0..7 del byte pulsanti (1 << buttonBit).
 * axisTarget: "NONE", "X_POS", "X_NEG", "Y_POS", "Y_NEG" per mappare un pulsante anche su un asse.
 */
data class KeyMapping(
    val id: String,
    val label: String,
    val buttonBit: Int,
    val axisTarget: String = "NONE"
)

object GamepadHidSpec {
    // Descrittore HID standard: Gamepad con 8 pulsanti (1 byte) + assi X e Y (2 byte signed -127..127)
    val DESCRIPTOR: ByteArray = byteArrayOf(
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x05,       // Usage (Game Pad)
        0xA1.toByte(), 0x01, // Collection (Application)
        0x05, 0x09,       //   Usage Page (Button)
        0x19, 0x01,       //   Usage Minimum (Button 1)
        0x29, 0x08,       //   Usage Maximum (Button 8)
        0x15, 0x00,       //   Logical Minimum (0)
        0x25, 0x01,       //   Logical Maximum (1)
        0x95.toByte(), 0x08, //   Report Count (8)
        0x75, 0x01,       //   Report Size (1 bit)
        0x81.toByte(), 0x02, //   Input (Data, Variable, Absolute) -> 1 byte pulsanti
        0x05, 0x01,       //   Usage Page (Generic Desktop)
        0x09, 0x01,       //   Usage (Pointer)
        0xA1.toByte(), 0x00, //   Collection (Physical)
        0x09, 0x30,       //     Usage (X)
        0x09, 0x31,       //     Usage (Y)
        0x15, 0x81.toByte(), //    Logical Minimum (-127)
        0x25, 0x7F,       //     Logical Maximum (127)
        0x75, 0x08,       //     Report Size (8 bits)
        0x95.toByte(), 0x02, //     Report Count (2 assi)
        0x81.toByte(), 0x02, //     Input (Data, Variable, Absolute, No Wrap)
        0xC0,             //   End Collection
        0xC0              // End Collection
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

    private val _status = MutableStateFlow("Inizializzazione HID...")
    val status: StateFlow<String> = _status

    private val _connectedDeviceName = MutableStateFlow<String?>(null)
    val connectedDeviceName: StateFlow<String?> = _connectedDeviceName

    private val activeKeys = mutableSetOf<String>()

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            isAppRegistered = registered
            _status.value = if (registered) {
                "HID registrato: associa/connetti il dispositivo host"
            } else {
                "Profilo HID non registrato"
            }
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
                    _status.value = "Disconnesso dall'host"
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
                _connectedDeviceName.value = null
                _status.value = "Servizio HID disconnesso"
            }
        }
    }

    fun initProxy(context: Context) {
        val btAdapter = adapter
        if (btAdapter == null) {
            _status.value = "Bluetooth non supportato"
            return
        }
        val ok = btAdapter.getProfileProxy(context.applicationContext, profileListener, BluetoothProfile.HID_DEVICE)
        if (!ok) {
            _status.value = "Profilo HID_DEVICE non disponibile su questo dispositivo"
        }
    }

    private fun registerHidApp() {
        val deviceProfile = hidDevice ?: return
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Android Virtual Gamepad",
            "Customizable BT HID Controller",
            "Android",
            BluetoothHidDevice.SUBCLASS1_GAMEPAD,
            GamepadHidSpec.DESCRIPTOR
        )
        val qos = BluetoothHidDeviceAppQosSettings(
            BluetoothHidDeviceAppQosSettings.SERVICE_GUARANTEED,
            200, 2, 200, 2, 10000
        )
        val registered = deviceProfile.registerApp(sdp, qos, qos, executor, hidCallback)
        if (!registered) {
            _status.value = "Impossibile registrare l'app HID (supporto limitato o in uso)"
        }
    }

    fun getBondedDevices(): List<BluetoothDevice> =
        adapter?.bondedDevices?.toList() ?: emptyList()

    fun connectToHost(device: BluetoothDevice) {
        val profile = hidDevice ?: return
        if (!isAppRegistered) {
            registerHidApp()
        }
        _status.value = "Connessione HID a ${device.name ?: device.address}..."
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

    private fun sendCurrentReport(allMappings: List<KeyMapping>) {
        val profile = hidDevice ?: return
        val host = connectedHost ?: return

        var buttonsByte = 0
        var axisX = 0
        var axisY = 0

        for (m in allMappings) {
            if (m.id in activeKeys) {
                if (m.buttonBit in 0..7) {
                    buttonsByte = buttonsByte or (1 shl m.buttonBit)
                }
                when (m.axisTarget) {
                    "X_POS" -> axisX = 127
                    "X_NEG" -> axisX = -127
                    "Y_POS" -> axisY = 127
                    "Y_NEG" -> axisY = -127
                }
            }
        }

        // Report di 3 byte: [buttons, x, y] (senza Report ID perché non definito nel descrittore)
        val report = byteArrayOf(
            buttonsByte.toByte(),
            axisX.toByte(),
            axisY.toByte()
        )
        profile.sendReport(host, 0, report)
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
