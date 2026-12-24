package com.example.bthidgamepad

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val AXIS_OPTIONS = listOf("NONE", "X_NEG", "X_POS", "Y_NEG", "Y_POS")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val controller = HidGamepadController(this)

        setContent {
            MaterialTheme {
                HidGamepadScreen(controller)
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
fun HidGamepadScreen(controller: HidGamepadController) {
    val context = LocalContext.current
    val status by controller.status.collectAsState()
    val connectedDeviceName by controller.connectedDeviceName.collectAsState()

    var bondedDevices by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }
    var mappings by remember {
        mutableStateOf(
            listOf(
                KeyMapping("up", "SU", buttonBit = 0, axisTarget = "Y_NEG"),
                KeyMapping("down", "GIÙ", buttonBit = 1, axisTarget = "Y_POS"),
                KeyMapping("left", "SINISTRA", buttonBit = 2, axisTarget = "X_NEG"),
                KeyMapping("right", "DESTRA", buttonBit = 3, axisTarget = "X_POS"),
                KeyMapping("a", "TASTO A", buttonBit = 4, axisTarget = "NONE"),
                KeyMapping("b", "TASTO B", buttonBit = 5, axisTarget = "NONE")
            )
        )
    }

    val permissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            )
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grantedMap ->
        if (grantedMap.values.all { it }) {
            controller.initProxy(context)
            bondedDevices = controller.getBondedDevices()
        }
    }

    LaunchedEffect(Unit) {
        permissionLauncher.launch(permissions)
    }

    DisposableEffect(Unit) {
        onDispose { controller.release(context) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Stato: $status", style = MaterialTheme.typography.titleMedium)

        if (connectedDeviceName != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Host attivo: $connectedDeviceName")
                OutlinedButton(onClick = { controller.disconnectHost() }) {
                    Text("Disconnetti")
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Dispositivi associati", style = MaterialTheme.typography.titleSmall)
            Button(onClick = { bondedDevices = controller.getBondedDevices() }) {
                Text("Aggiorna")
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 120.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(bondedDevices, key = { it.address }) { device ->
                val title = "${device.name ?: "Dispositivo"} (${device.address})"
                OutlinedButton(
                    onClick = { controller.connectToHost(device) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(title)
                }
            }
        }

        HorizontalDivider()
        Text("Tasti rimappabili (tieni premuto per testare)", style = MaterialTheme.typography.titleSmall)

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(mappings, key = { it.id }) { item ->
                MappingRow(
                    mapping = item,
                    onChangeBit = { newBit ->
                        mappings = mappings.map {
                            if (it.id == item.id) it.copy(buttonBit = newBit) else it
                        }
                    },
                    onChangeAxis = { newAxis ->
                        mappings = mappings.map {
                            if (it.id == item.id) it.copy(axisTarget = newAxis) else it
                        }
                    },
                    onPressChanged = { pressed ->
                        controller.setKeyState(item, pressed, mappings)
                    }
                )
            }
        }
    }
}

@Composable
private fun MappingRow(
    mapping: KeyMapping,
    onChangeBit: (Int) -> Unit,
    onChangeAxis: (String) -> Unit,
    onPressChanged: (Boolean) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(mapping.label, style = MaterialTheme.typography.titleSmall)

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.pointerInput(mapping.id) {
                        detectTapGestures(
                            onPress = {
                                onPressChanged(true)
                                tryAwaitRelease()
                                onPressChanged(false)
                            }
                        )
                    }
                ) {
                    Text(
                        text = "PREMI / TIENI",
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Pulsante:", style = MaterialTheme.typography.bodySmall)
                Button(
                    onClick = { onChangeBit((mapping.buttonBit + 1) % 8) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("B${mapping.buttonBit + 1}")
                }

                Text("Asse:", style = MaterialTheme.typography.bodySmall)
                Button(
                    onClick = {
                        val idx = AXIS_OPTIONS.indexOf(mapping.axisTarget)
                        val next = AXIS_OPTIONS[(idx + 1) % AXIS_OPTIONS.size]
                        onChangeAxis(next)
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(mapping.axisTarget)
                }
            }
        }
    }
}
