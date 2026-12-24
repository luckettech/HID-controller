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
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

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
    var showDevices by remember { mutableStateOf(true) }
    var remapMode by remember { mutableStateOf(false) }

    var mappings by remember {
        mutableStateOf(
            listOf(
                KeyMapping("up", "SU", buttonBit = 0, axisTarget = "Y_NEG"),
                KeyMapping("down", "GIÙ", buttonBit = 1, axisTarget = "Y_POS"),
                KeyMapping("left", "SIN", buttonBit = 2, axisTarget = "X_NEG"),
                KeyMapping("right", "DES", buttonBit = 3, axisTarget = "X_POS"),
                KeyMapping("a", "A", buttonBit = 4, axisTarget = "NONE"),
                KeyMapping("b", "B", buttonBit = 5, axisTarget = "NONE"),
                KeyMapping("x", "X", buttonBit = 6, axisTarget = "NONE"),
                KeyMapping("y", "Y", buttonBit = 7, axisTarget = "NONE")
            )
        )
    }

    val byId = remember(mappings) { mappings.associateBy { it.id } }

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
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(status, style = MaterialTheme.typography.titleSmall)
                if (connectedDeviceName != null) {
                    Text(
                        "Host: $connectedDeviceName",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (connectedDeviceName != null) {
                    OutlinedButton(
                        onClick = { controller.disconnectHost() },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("Esci")
                    }
                }
                FilledTonalButton(
                    onClick = { remapMode = !remapMode },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(if (remapMode) "Controller" else "Rimappa")
                }
            }
        }

        if (connectedDeviceName == null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Dispositivi associati", style = MaterialTheme.typography.labelLarge)
                Button(
                    onClick = {
                        bondedDevices = controller.getBondedDevices()
                        showDevices = true
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("Aggiorna")
                }
                OutlinedButton(
                    onClick = { showDevices = !showDevices },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(if (showDevices) "Nascondi" else "Mostra")
                }
            }

            if (showDevices) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 96.dp),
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
            }
        }

        HorizontalDivider()

        if (remapMode) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(mappings, key = { it.id }) { item ->
                    MappingEditorCard(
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
                        }
                    )
                }
            }
        } else {
            GamepadControllerView(
                byId = byId,
                onJoystickMove = { x, y ->
                    controller.setJoystick(x, y, mappings)
                },
                onPressChanged = { mapping, pressed ->
                    controller.setKeyState(mapping, pressed, mappings)
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun GamepadControllerView(
    byId: Map<String, KeyMapping>,
    onJoystickMove: (Float, Float) -> Unit,
    onPressChanged: (KeyMapping, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val a = byId["a"]
    val b = byId["b"]
    val x = byId["x"]
    val y = byId["y"]

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        VirtualJoystick(
            size = 156.dp,
            knobSize = 58.dp,
            onMove = onJoystickMove
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            y?.let { PadHoldButton(it, onPressChanged, Modifier.size(64.dp), CircleShape) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                x?.let { PadHoldButton(it, onPressChanged, Modifier.size(64.dp), CircleShape) }
                Spacer(modifier = Modifier.size(64.dp))
                b?.let { PadHoldButton(it, onPressChanged, Modifier.size(64.dp), CircleShape) }
            }
            a?.let { PadHoldButton(it, onPressChanged, Modifier.size(64.dp), CircleShape) }
        }
    }
}

@Composable
private fun VirtualJoystick(
    modifier: Modifier = Modifier,
    size: Dp = 156.dp,
    knobSize: Dp = 58.dp,
    onMove: (x: Float, y: Float) -> Unit
) {
    var offset by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val maxRadiusPx = remember(size, knobSize, density) {
        with(density) { ((size - knobSize) / 2).toPx() }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape
            )
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { startOffset ->
                        val center = Offset(this.size.width / 2f, this.size.height / 2f)
                        val delta = startOffset - center
                        val dist = delta.getDistance()
                        val clamped = if (dist > maxRadiusPx && dist > 0f) {
                            delta * (maxRadiusPx / dist)
                        } else {
                            delta
                        }
                        offset = clamped
                        if (maxRadiusPx > 0f) {
                            onMove(clamped.x / maxRadiusPx, clamped.y / maxRadiusPx)
                        }
                    },
                    onDragEnd = {
                        offset = Offset.Zero
                        onMove(0f, 0f)
                    },
                    onDragCancel = {
                        offset = Offset.Zero
                        onMove(0f, 0f)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val next = offset + dragAmount
                        val dist = next.getDistance()
                        val clamped = if (dist > maxRadiusPx && dist > 0f) {
                            next * (maxRadiusPx / dist)
                        } else {
                            next
                        }
                        offset = clamped
                        if (maxRadiusPx > 0f) {
                            onMove(clamped.x / maxRadiusPx, clamped.y / maxRadiusPx)
                        }
                    }
                )
            }
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
                .size(knobSize)
                .background(
                    color = MaterialTheme.colorScheme.primary,
                    shape = CircleShape
                )
        )
    }
}

@Composable
private fun PadHoldButton(
    mapping: KeyMapping,
    onPressChanged: (KeyMapping, Boolean) -> Unit,
    modifier: Modifier,
    shape: Shape
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = shape,
        modifier = modifier.pointerInput(mapping.id) {
            detectTapGestures(
                onPress = {
                    onPressChanged(mapping, true)
                    tryAwaitRelease()
                    onPressChanged(mapping, false)
                }
            )
        }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = mapping.label,
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

@Composable
private fun MappingEditorCard(
    mapping: KeyMapping,
    onChangeBit: (Int) -> Unit,
    onChangeAxis: (String) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(mapping.label, style = MaterialTheme.typography.titleSmall)

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { onChangeBit((mapping.buttonBit + 1) % 8) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("B${mapping.buttonBit + 1}")
                }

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
