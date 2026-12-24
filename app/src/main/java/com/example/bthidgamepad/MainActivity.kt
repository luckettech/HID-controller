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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val AXIS_OPTIONS = listOf(
    "NONE",
    "X_NEG", "X_POS",
    "Y_NEG", "Y_POS",
    "Z_NEG", "Z_POS",
    "RZ_NEG", "RZ_POS"
)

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
                KeyMapping("cross", "✕", buttonBit = 0),
                KeyMapping("circle", "○", buttonBit = 1),
                KeyMapping("square", "□", buttonBit = 2),
                KeyMapping("triangle", "△", buttonBit = 3),
                KeyMapping("l1", "L1", buttonBit = 4),
                KeyMapping("r1", "R1", buttonBit = 5),
                KeyMapping("l2", "L2", buttonBit = 6),
                KeyMapping("r2", "R2", buttonBit = 7),
                KeyMapping("select", "SEL", buttonBit = 8),
                KeyMapping("start", "STA", buttonBit = 9),
                KeyMapping("l3", "L3", buttonBit = 10),
                KeyMapping("r3", "R3", buttonBit = 11),
                KeyMapping("d_up", "↑", buttonBit = 12, axisTarget = "Y_NEG"),
                KeyMapping("d_down", "↓", buttonBit = 13, axisTarget = "Y_POS"),
                KeyMapping("d_left", "←", buttonBit = 14, axisTarget = "X_NEG"),
                KeyMapping("d_right", "→", buttonBit = 15, axisTarget = "X_POS")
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
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(status, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                if (connectedDeviceName != null) {
                    Text("Host: $connectedDeviceName", style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (connectedDeviceName != null) {
                    OutlinedButton(
                        onClick = { controller.disconnectHost() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Esci", style = MaterialTheme.typography.labelMedium)
                    }
                }
                FilledTonalButton(
                    onClick = { remapMode = !remapMode },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        if (remapMode) "Controller" else "Rimappa",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        if (connectedDeviceName == null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Host associati", style = MaterialTheme.typography.labelMedium)
                Button(
                    onClick = {
                        bondedDevices = controller.getBondedDevices()
                        showDevices = true
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text("Aggiorna", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(
                    onClick = { showDevices = !showDevices },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        if (showDevices) "Nascondi" else "Mostra",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            if (showDevices) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 76.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(bondedDevices, key = { it.address }) { device ->
                        val title = "${device.name ?: "Dispositivo"} (${device.address})"
                        OutlinedButton(
                            onClick = { controller.connectToHost(device) },
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(title, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        if (remapMode) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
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
            Ps2ControllerLayout(
                byId = byId,
                onLeftStickMove = { x, y -> controller.setLeftStick(x, y, mappings) },
                onRightStickMove = { x, y -> controller.setRightStick(x, y, mappings) },
                onPressChanged = { mapping, pressed -> controller.setKeyState(mapping, pressed, mappings) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun Ps2ControllerLayout(
    byId: Map<String, KeyMapping>,
    onLeftStickMove: (Float, Float) -> Unit,
    onRightStickMove: (Float, Float) -> Unit,
    onPressChanged: (KeyMapping, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val cross = byId["cross"]
    val circle = byId["circle"]
    val square = byId["square"]
    val triangle = byId["triangle"]

    val l1 = byId["l1"]
    val r1 = byId["r1"]
    val l2 = byId["l2"]
    val r2 = byId["r2"]

    val select = byId["select"]
    val start = byId["start"]
    val l3 = byId["l3"]
    val r3 = byId["r3"]

    val dUp = byId["d_up"]
    val dDown = byId["d_down"]
    val dLeft = byId["d_left"]
    val dRight = byId["d_right"]

    Column(
        modifier = modifier
            .fillMaxSize()
            .horizontalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                l2?.let { PadHoldButton(it, onPressChanged, Modifier.size(width = 54.dp, height = 38.dp), RoundedCornerShape(10.dp)) }
                l1?.let { PadHoldButton(it, onPressChanged, Modifier.size(width = 54.dp, height = 38.dp), RoundedCornerShape(10.dp)) }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                select?.let { PadHoldButton(it, onPressChanged, Modifier.size(width = 52.dp, height = 32.dp), RoundedCornerShape(16.dp)) }
                start?.let { PadHoldButton(it, onPressChanged, Modifier.size(width = 52.dp, height = 32.dp), RoundedCornerShape(16.dp)) }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                r1?.let { PadHoldButton(it, onPressChanged, Modifier.size(width = 54.dp, height = 38.dp), RoundedCornerShape(10.dp)) }
                r2?.let { PadHoldButton(it, onPressChanged, Modifier.size(width = 54.dp, height = 38.dp), RoundedCornerShape(10.dp)) }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    dUp?.let { PadHoldButton(it, onPressChanged, Modifier.size(46.dp), RoundedCornerShape(8.dp)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        dLeft?.let { PadHoldButton(it, onPressChanged, Modifier.size(46.dp), RoundedCornerShape(8.dp)) }
                        Spacer(modifier = Modifier.size(46.dp))
                        dRight?.let { PadHoldButton(it, onPressChanged, Modifier.size(46.dp), RoundedCornerShape(8.dp)) }
                    }
                    dDown?.let { PadHoldButton(it, onPressChanged, Modifier.size(46.dp), RoundedCornerShape(8.dp)) }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VirtualJoystick(
                        size = 122.dp,
                        knobSize = 46.dp,
                        onMove = onLeftStickMove
                    )
                    l3?.let { PadHoldButton(it, onPressChanged, Modifier.size(width = 48.dp, height = 30.dp), RoundedCornerShape(8.dp)) }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VirtualJoystick(
                        size = 122.dp,
                        knobSize = 46.dp,
                        onMove = onRightStickMove
                    )
                    r3?.let { PadHoldButton(it, onPressChanged, Modifier.size(width = 48.dp, height = 30.dp), RoundedCornerShape(8.dp)) }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    triangle?.let { PadHoldButton(it, onPressChanged, Modifier.size(48.dp), CircleShape) }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        square?.let { PadHoldButton(it, onPressChanged, Modifier.size(48.dp), CircleShape) }
                        Spacer(modifier = Modifier.size(48.dp))
                        circle?.let { PadHoldButton(it, onPressChanged, Modifier.size(48.dp), CircleShape) }
                    }
                    cross?.let { PadHoldButton(it, onPressChanged, Modifier.size(48.dp), CircleShape) }
                }
            }
        }
    }
}

@Composable
private fun VirtualJoystick(
    modifier: Modifier = Modifier,
    size: Dp = 122.dp,
    knobSize: Dp = 46.dp,
    onMove: (x: Float, y: Float) -> Unit
) {
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val maxRadiusPx = remember(size, knobSize, density) {
        with(density) { ((size - knobSize) / 2).toPx() }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .onSizeChanged { boxSize = it }
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape
            )
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { startOffset ->
                        val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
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
                style = MaterialTheme.typography.titleSmall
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
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(mapping.label, style = MaterialTheme.typography.titleSmall)

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { onChangeBit((mapping.buttonBit + 1) % 16) },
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
