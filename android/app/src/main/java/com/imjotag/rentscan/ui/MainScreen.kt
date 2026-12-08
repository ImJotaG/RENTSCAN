package com.imjotag.rentscan.ui

import android.annotation.SuppressLint
import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imjotag.rentscan.BuildConfig
import com.imjotag.rentscan.obd.Dtc

/** Pantalla grande (tablet acostada o grande): auto a la izquierda, contenido a la derecha. */
@Composable
private fun isWide() = LocalConfiguration.current.screenWidthDp >= 840

@Composable
fun MainScreen(vm: ScanViewModel) {
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        vm.message?.let { snack.showSnackbar(it); vm.message = null }
    }

    Scaffold(snackbarHost = { SnackbarHost(snack) }, containerColor = Color.White) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Header(vm)
            AnimatedVisibility(vm.update != null) { UpdateBanner(vm) }
            val screen = when {
                vm.showLog -> 3
                vm.connectStep == 2 -> 1
                vm.connected -> 2
                else -> 0
            }
            AnimatedContent(
                targetState = screen,
                transitionSpec = {
                    (fadeIn(tween(300)) + slideInVertically(tween(300)) { it / 16 }) togetherWith
                        fadeOut(tween(150))
                },
                label = "pantalla"
            ) { s ->
                Box(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
                    when (s) {
                        0 -> DevicesScreen(vm)
                        1 -> WaitingCarScreen()
                        2 -> ConnectedScreen(vm)
                        else -> LogScreen(vm)
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(vm: ScanViewModel) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Logo(analyzing = vm.analyzing || vm.connectStep > 0, connected = vm.connected)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { vm.showLog = !vm.showLog }) {
                Text(if (vm.showLog) "Cerrar registro" else "Registro")
            }
        }
        val busy = vm.busy
        AnimatedVisibility(busy != null) {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text(busy ?: "", color = C.Accent, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.Accent, trackColor = C.Soft)
            }
        }
        HorizontalDivider(color = C.Line)
    }
}

@Composable
private fun UpdateBanner(vm: ScanViewModel) {
    val u = vm.update ?: return
    Column(Modifier.fillMaxWidth().background(Color(0xFFFFF4EC)).padding(horizontal = 24.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Nueva versión ${u.name}", fontWeight = FontWeight.SemiBold)
                Text("Instalada: ${BuildConfig.VERSION_NAME}", color = C.Muted, fontSize = 13.sp)
            }
            Button(onClick = { vm.installUpdate() }, enabled = vm.updateProgress == null) {
                Text(if (vm.updateProgress == null) "Actualizar" else "Descargando…")
            }
        }
        vm.updateProgress?.let {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth())
        }
    }
}

// ---------------------------------------------------------------- adaptadores

@SuppressLint("MissingPermission")
@Composable
private fun DevicesScreen(vm: ScanViewModel) {
    // El OBD primero (nombres típicos de los ELM)
    val list = vm.paired.sortedByDescending {
        val n = (it.name ?: "").uppercase()
        n.contains("OBD") || n.contains("ELM") || n.contains("LINK")
    }
    Column {
        Title("Elegí el ELM327", "Vinculado en el Bluetooth de la tablet (PIN 1234 o 0000).")
        OutlinedButton(onClick = { vm.loadPaired() }) { Text("Actualizar lista") }
        Spacer(Modifier.height(16.dp))
        if (list.isEmpty()) Text("No hay dispositivos vinculados.", color = C.Muted)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(280.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            gridItems(list, key = { it.address }) { d ->
                val obd = (d.name ?: "").uppercase().let { it.contains("OBD") || it.contains("ELM") || it.contains("LINK") }
                Card(
                    onClick = { vm.connect(d) },
                    modifier = Modifier.animateItem(),
                    colors = CardDefaults.cardColors(containerColor = if (obd) Color(0xFFFFF4EC) else C.Soft)
                ) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Bluetooth, null, tint = if (obd) C.Accent else C.Muted)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(d.name ?: "Sin nombre", fontWeight = FontWeight.SemiBold)
                            Text(d.address, color = C.Muted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Versión ${BuildConfig.VERSION_NAME}", color = C.Muted, fontSize = 12.sp)
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { vm.checkUpdate(manual = true) }) { Text("Buscar actualización") }
        }
    }
}

// ---------------------------------------------------------------- esperando contacto

@Composable
private fun WaitingCarScreen() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Hablando con el auto", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("El ELM ya está conectado. Falta que el auto despierte.", color = C.Muted)
        Spacer(Modifier.height(32.dp))
        IgnitionAnimation()
    }
}

// ---------------------------------------------------------------- conectado

@Composable
private fun ConnectedScreen(vm: ScanViewModel) {
    DisposableEffect(vm.tab) {
        if (vm.tab == 1) vm.startLive()
        onDispose { vm.stopLive() }
    }
    if (isWide()) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            VehicleCard(vm, Modifier.width(340.dp).fillMaxHeight())
            Column(Modifier.weight(1f)) { Tabs(vm) }
        }
    } else {
        Column {
            VehicleCard(vm, Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
            Tabs(vm)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VehicleCard(vm: ScanViewModel, modifier: Modifier) {
    val wide = isWide()
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val enter by animateFloatAsState(if (shown) 1f else 0.92f, spring(dampingRatio = 0.6f), label = "in")

    Column(
        modifier.scale(enter).clip(RoundedCornerShape(20.dp))
            .background(C.Soft).padding(20.dp)
    ) {
        val info = vm.autoInfo
        val title = listOfNotNull(info?.marca ?: vm.brand, info?.modelo).joinToString(" ").ifBlank { "Auto conectado" }
        AnimatedContent(title, label = "titulo") { Text(it, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp) }
        AnimatedVisibility(info?.matricula != null, enter = scaleIn(spring(dampingRatio = 0.5f)) + fadeIn()) {
            Text(
                info?.matricula ?: "", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, letterSpacing = 1.5.sp,
                modifier = Modifier.padding(top = 6.dp).border(2.dp, C.Ink, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp)
            )
        }
        Text(vm.vin?.let { "VIN $it" } ?: "VIN no informado", color = C.Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        val detail = listOfNotNull(info?.anio, info?.color?.lowercase()?.replaceFirstChar { it.uppercase() }, info?.km?.let { "%,d km".format(it).replace(',', '.') }, info?.combustible?.lowercase()?.replaceFirstChar { it.uppercase() })
        if (detail.isNotEmpty()) Text(detail.joinToString(" · "), color = C.Muted, fontSize = 13.sp)
        val h = if (wide) 170.dp else 120.dp
        AnimatedContent(vm.carPhoto, label = "foto", transitionSpec = { fadeIn(tween(500)) togetherWith fadeOut(tween(200)) }) { photo ->
            if (photo != null) {
                androidx.compose.foundation.Image(
                    photo, null,
                    modifier = Modifier.fillMaxWidth().height(h).padding(vertical = 12.dp).clip(RoundedCornerShape(14.dp)),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                )
            } else {
                CarSilhouette(
                    Modifier.fillMaxWidth().height(h).padding(vertical = 12.dp),
                    driving = (vm.liveRaw[0x0D] ?: 0f) > 0f
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip("Batería", vm.battery ?: vm.voltage.ifBlank { "—" }, null)
            vm.mil?.let { (on, n) ->
                StatusChip("Check", if (on) "Encendido" else "Apagado", if (on) C.Bad else C.Ok)
                StatusChip("Fallas", n.toString(), if (n > 0) C.Bad else C.Ok)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(vm.protocol, color = C.Muted, fontSize = 12.sp)
        if (wide) Spacer(Modifier.weight(1f))
        TextButton(onClick = { vm.disconnect() }) { Text("Desconectar") }
    }
}

@Composable
private fun Tabs(vm: ScanViewModel) {
    Column {
        TabRow(selectedTabIndex = vm.tab, containerColor = Color.White, contentColor = C.Accent) {
            Tab(selected = vm.tab == 0, onClick = { vm.tab = 0 }, text = { Text("Fallas") })
            Tab(selected = vm.tab == 1, onClick = { vm.tab = 1 }, text = { Text("En vivo") })
        }
        Spacer(Modifier.height(20.dp))
        AnimatedContent(vm.tab, label = "tab", transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (slideInHorizontally(tween(260)) { dir * it / 6 } + fadeIn(tween(260))) togetherWith fadeOut(tween(120))
        }) { t ->
            if (t == 0) FaultsScreen(vm) else LiveScreen(vm)
        }
    }
}

// ---------------------------------------------------------------- en vivo

@Composable
private fun LiveScreen(vm: ScanViewModel) {
    val rpm = vm.livePids.firstOrNull { it.code == 0x0C }
    val speed = vm.livePids.firstOrNull { it.code == 0x0D }
    val rest = vm.livePids.filter { it.code != 0x0C && it.code != 0x0D }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(170.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (rpm != null || speed != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
                    if (rpm != null) {
                        Gauge("Motor", vm.liveRaw[0x0C], 7000f, "rpm", vm.live[0x0C] ?: "…", Modifier.weight(1f).aspectRatio(1.3f))
                    }
                    if (speed != null) {
                        Gauge("Velocidad", vm.liveRaw[0x0D], 200f, "km/h", vm.live[0x0D] ?: "…", Modifier.weight(1f).aspectRatio(1.3f))
                    }
                }
            }
        }
        gridItems(rest, key = { it.code }) { p ->
            Column(
                Modifier.animateItem().clip(RoundedCornerShape(14.dp)).background(C.Soft).padding(16.dp)
            ) {
                Text(p.name, color = C.Muted, fontSize = 13.sp, maxLines = 1)
                Row(verticalAlignment = Alignment.Bottom) {
                    AnimatedContent(
                        vm.live[p.code] ?: "…", label = "v",
                        transitionSpec = { (fadeIn(tween(150)) + slideInVertically { -it / 3 }) togetherWith fadeOut(tween(100)) }
                    ) { v -> Text(v, fontSize = 28.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(6.dp))
                    Text(p.unit, color = C.Muted, modifier = Modifier.padding(bottom = 5.dp))
                }
            }
        }
    }
}

@Composable
private fun StatusChip(label: String, value: String, color: Color?) {
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White)
            .border(1.dp, C.Line, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(label, color = C.Muted, fontSize = 12.sp)
        AnimatedContent(value, label = "chip") { v ->
            Text(v, fontWeight = FontWeight.SemiBold, color = color ?: C.Ink)
        }
    }
}

// ---------------------------------------------------------------- fallas

@Composable
private fun FaultsScreen(vm: ScanViewModel) {
    var confirm by remember { mutableStateOf(false) }
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { vm.read() }, enabled = vm.busy == null) { Text("Analizar de nuevo") }
            OutlinedButton(onClick = { confirm = true }, enabled = vm.dtcs.isNotEmpty() && vm.busy == null) { Text("Borrar fallas") }
        }
        Spacer(Modifier.height(16.dp))
        AnimatedVisibility(
            vm.readOnce && vm.dtcs.isEmpty() && !vm.analyzing,
            enter = scaleIn(spring(dampingRatio = 0.5f)) + fadeIn()
        ) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFE9F8EF)).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Sin fallas de motor", color = C.Ok, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.dtcs, key = { it.code + it.module + it.kind }) { d ->
                DtcRow(d, Modifier.animateItem())
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Borrar fallas de motor") },
            text = { Text("Se apaga el check. Si la causa sigue, la falla vuelve. Las permanentes solo se van cuando el auto comprueba que se arregló.") },
            confirmButton = { Button(onClick = { confirm = false; vm.clear() }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
            containerColor = Color.White
        )
    }
}

@Composable
private fun DtcRow(d: Dtc, modifier: Modifier = Modifier) {
    val color = if (d.kind == Dtc.Kind.PENDIENTE) C.Warn else C.Bad
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .border(1.dp, C.Line, RoundedCornerShape(12.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(4.dp).height(40.dp).background(color, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(14.dp))
        Text(
            d.code, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            fontSize = 18.sp, modifier = Modifier.width(90.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(d.description ?: "Sin descripción", color = if (d.description == null) C.Muted else C.Ink)
            Text("${d.system} · ${d.kind.name.lowercase()}", color = C.Muted, fontSize = 12.sp)
        }
    }
}

// ---------------------------------------------------------------- registro

@Composable
private fun LogScreen(vm: ScanViewModel) {
    val ctx = LocalContext.current
    Column {
        Title("Registro", "Se envía solo al hosting después de cada acción. Ver en imjotag.com/rentscan/ver.php")
        var key by remember { mutableStateOf(vm.serverKey) }
        OutlinedTextField(
            value = key, onValueChange = { key = it }, singleLine = true,
            label = { Text("Clave del servidor (4 números)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.width(260.dp)
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { vm.saveKey(key) }) { Text("Guardar clave") }
            OutlinedButton(onClick = { vm.saveKey(key); vm.sendLogNow() }) { Text("Enviar ahora") }
            OutlinedButton(onClick = {
                val text = "RentScan ${BuildConfig.VERSION_NAME}\n" + vm.log.joinToString("\n")
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                ctx.startActivity(Intent.createChooser(send, "Compartir registro"))
            }) { Text("Compartir") }
        }
        vm.lastUpload?.let { Text(it, color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(12.dp))
        SelectionContainer {
            LazyColumn(
                Modifier.fillMaxSize().background(C.Soft, RoundedCornerShape(10.dp)).padding(12.dp)
            ) {
                items(vm.log) { Text(it, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun Title(title: String, sub: String) {
    Column(Modifier.padding(bottom = 16.dp)) {
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(sub, color = C.Muted)
    }
}
