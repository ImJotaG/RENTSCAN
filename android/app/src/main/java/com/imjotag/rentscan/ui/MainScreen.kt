package com.imjotag.rentscan.ui

import android.annotation.SuppressLint
import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.*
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

    Box(Modifier.fillMaxSize()) {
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
                        1 -> WaitingCarScreen(vm)
                        2 -> ConnectedScreen(vm)
                        else -> LogScreen(vm)
                    }
                }
            }
        }
    }
    AnimatedVisibility(
        vm.showUnplug,
        enter = fadeIn(tween(250)) + scaleIn(initialScale = 0.96f),
        exit = fadeOut(tween(300))
    ) { UnplugOverlay(vm) }
    }
}

/** Pantalla completa que no se va hasta confirmar que el ELM se sacó del auto. */
@Composable
private fun UnplugOverlay(vm: ScanViewModel) {
    val t = rememberInfiniteTransition(label = "alerta")
    val pulse by t.animateFloat(1f, 1.06f, infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "p")
    Column(
        Modifier.fillMaxSize().background(Color.White).clickable(enabled = false) {}.padding(32.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "Sacá el escáner del auto", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = C.Accent,
            modifier = Modifier.scale(pulse)
        )
        Spacer(Modifier.height(8.dp))
        Text("Si queda enchufado, gasta la batería y te lo olvidás.", color = C.Muted, fontSize = 16.sp)
        Spacer(Modifier.height(28.dp))
        UnplugAnimation(Modifier.fillMaxWidth(0.8f).widthIn(max = 560.dp).aspectRatio(2.2f))
        Spacer(Modifier.height(32.dp))
        Button(onClick = { vm.unplugDone() }, modifier = Modifier.height(56.dp).widthIn(min = 260.dp)) {
            Text("Ya lo saqué", fontSize = 18.sp)
        }
    }
}

@Composable
private fun Header(vm: ScanViewModel) {
    Column {
        val ctx = LocalContext.current
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            // Casa: vuelve a la pantalla de inicio (el launcher)
            HeaderIcon(Icons.Outlined.Home, "Inicio", Modifier.align(Alignment.CenterStart)) {
                ctx.startActivity(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            Box(Modifier.align(Alignment.Center)) {
                Logo(analyzing = vm.analyzing || vm.connectStep > 0, connected = vm.connected)
            }
            HeaderIcon(
                if (vm.showLog) Icons.Outlined.Close else Icons.Outlined.ReceiptLong,
                if (vm.showLog) "Cerrar" else "Registro",
                Modifier.align(Alignment.CenterEnd)
            ) { vm.showLog = !vm.showLog }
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

/** Botón redondo con ícono y texto chico abajo. */
@Composable
private fun HeaderIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(50)).background(Color(0xFFFFF4EC)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, label, tint = C.Accent, modifier = Modifier.size(26.dp)) }
        Text(label, color = C.Muted, fontSize = 11.sp)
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
    if (vm.showDeviceList) { DeviceList(vm); return }
    val t = rememberInfiniteTransition(label = "boton")
    val pulse by t.animateFloat(1f, 1.05f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    val ring by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800)), label = "r")
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("1. Enchufá el escáner en el auto", fontSize = 20.sp, color = C.Muted)
        Text("2. Poné contacto", fontSize = 20.sp, color = C.Muted)
        Text("3. Tocá el botón", fontSize = 20.sp, color = C.Muted)
        Spacer(Modifier.height(36.dp))
        Box(contentAlignment = Alignment.Center) {
            // onda que sale del botón
            Box(
                Modifier.size(300.dp).scale(1f + ring * 0.35f).clip(RoundedCornerShape(50))
                    .background(C.Accent.copy(alpha = (1f - ring) * 0.25f))
            )
            Box(
                Modifier.size(300.dp).scale(pulse).clip(RoundedCornerShape(50)).background(C.Accent)
                    .clickable(enabled = vm.busy == null) { vm.connectAuto() },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.DirectionsCar, null, tint = Color.White, modifier = Modifier.size(84.dp))
                    Text("Conectarse", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                    Text("al auto", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
        Spacer(Modifier.height(40.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Versión ${BuildConfig.VERSION_NAME}", color = C.Muted, fontSize = 12.sp)
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { vm.checkUpdate(manual = true) }) { Text("Buscar actualización") }
            TextButton(onClick = { vm.loadPaired(); vm.showDeviceList = true }) { Text("Elegir otro escáner") }
        }
    }
}

/** Lista de dispositivos Bluetooth: solo si no se encontró el escáner solo, o si se pide. */
@SuppressLint("MissingPermission")
@Composable
private fun DeviceList(vm: ScanViewModel) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Elegí el escáner", "Tiene que estar vinculado en el Bluetooth de la tablet (PIN 1234 o 0000).")
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { vm.showDeviceList = false }) { Text("Volver") }
        }
        OutlinedButton(onClick = { vm.loadPaired() }) { Text("Actualizar lista") }
        Spacer(Modifier.height(16.dp))
        if (vm.paired.isEmpty()) Text("No hay dispositivos vinculados.", color = C.Muted)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(280.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            gridItems(vm.paired, key = { it.address }) { d ->
                Card(
                    onClick = { vm.showDeviceList = false; vm.connect(d) },
                    colors = CardDefaults.cardColors(containerColor = C.Soft)
                ) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Bluetooth, null, tint = C.Accent)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(d.name ?: "Sin nombre", fontWeight = FontWeight.SemiBold)
                            Text(d.address, color = C.Muted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- esperando contacto

@Composable
private fun WaitingCarScreen(vm: ScanViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Hablando con el auto", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("El ELM ya está conectado. Falta que el auto despierte.", color = C.Muted)
        Spacer(Modifier.height(32.dp))
        IgnitionAnimation()
        Spacer(Modifier.height(28.dp))
        AnimatedContent(vm.waitSeconds, label = "seg") { s ->
            Text(if (s == 0) "Probando…" else "Esperando hace $s s (hasta 2 minutos)", color = C.Muted)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { vm.cancelConnect() }) { Text("Cancelar") }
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(vm.brandLogo != null, enter = scaleIn(spring(dampingRatio = 0.5f)) + fadeIn()) {
                vm.brandLogo?.let { lg ->
                    androidx.compose.foundation.Image(
                        lg, null,
                        modifier = Modifier.padding(end = 10.dp).height(30.dp)
                            .aspectRatio(lg.width.toFloat() / lg.height.coerceAtLeast(1))
                    )
                }
            }
            AnimatedContent(title, label = "titulo") { Text(it, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp) }
        }
        AnimatedVisibility(info?.matricula != null, enter = scaleIn(spring(dampingRatio = 0.5f)) + fadeIn()) {
            Text(
                info?.matricula ?: "", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, letterSpacing = 1.5.sp,
                modifier = Modifier.padding(top = 6.dp).border(2.dp, C.Ink, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp)
            )
        }
        Text(vm.vin?.let { "VIN $it" } ?: "VIN no informado", color = C.Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        AnimatedVisibility(vm.vin == null && !vm.analyzing) { LinkCarBox(vm) }
        val detail = listOfNotNull(info?.anio, info?.color?.lowercase()?.replaceFirstChar { it.uppercase() }, info?.km?.let { "%,d km".format(it).replace(',', '.') }, info?.combustible?.lowercase()?.replaceFirstChar { it.uppercase() })
        if (detail.isNotEmpty()) Text(detail.joinToString(" · "), color = C.Muted, fontSize = 13.sp)
        AnimatedVisibility(info?.estado != null, enter = expandVertically() + fadeIn()) {
            val rented = info?.estado?.contains("alquil", ignoreCase = true) == true
            Column(
                Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (rented) Color(0xFFFFF4EC) else Color(0xFFE9F8EF)).padding(12.dp)
            ) {
                Text(info?.estado ?: "", fontWeight = FontWeight.Bold, color = if (rented) C.Accent else C.Ok)
                info?.cliente?.let { Text(it, fontWeight = FontWeight.SemiBold) }
                val extra = listOfNotNull(info?.afectacion?.let { "Afectación $it" }, info?.devolucion?.let { "vuelve $it" })
                if (extra.isNotEmpty()) Text(extra.joinToString(" · "), color = C.Muted, fontSize = 13.sp)
            }
        }
        val h = if (wide) 170.dp else 120.dp
        Box(
            Modifier.fillMaxWidth().height(h).padding(vertical = 12.dp).clip(RoundedCornerShape(14.dp))
                .clickable(enabled = vm.busy == null) { vm.read() }
        ) {
            AnimatedContent(vm.carPhoto, label = "foto", transitionSpec = { fadeIn(tween(500)) togetherWith fadeOut(tween(200)) }) { photo ->
                if (photo != null) {
                    androidx.compose.foundation.Image(
                        photo, null, modifier = Modifier.fillMaxSize(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                    )
                } else {
                    CarSilhouette(Modifier.fillMaxSize(), driving = (vm.liveRaw[0x0D] ?: 0f) > 0f)
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                vm.analyzing, enter = fadeIn(tween(250)), exit = fadeOut(tween(400)),
                modifier = Modifier.matchParentSize()
            ) {
                BrandScanner(vm.brandLogo, vm.autoInfo?.marca ?: vm.brand, Modifier.fillMaxSize())
            }
        }
        if (!vm.analyzing) Text("Tocá el auto para analizarlo de nuevo", color = C.Muted, fontSize = 12.sp)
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
        TextButton(onClick = { vm.disconnectByUser() }) { Text("Desconectar") }
    }
}

/** El auto no dijo su VIN: buscarlo por matrícula para que el escaneo quede en su ficha. */
@Composable
private fun LinkCarBox(vm: ScanViewModel) {
    var q by remember { mutableStateOf("") }
    Column(
        Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFFFF4EC)).padding(12.dp)
    ) {
        Text("¿Qué auto es?", fontWeight = FontWeight.SemiBold)
        Text("No informó el chasis. Escribí la matrícula para vincular el escaneo.", color = C.Muted, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                q, { q = it.uppercase() }, singleLine = true, placeholder = { Text("ABC1234") },
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Characters)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { vm.searchPlate(q) }, enabled = q.length >= 3 && !vm.plateSearching) {
                Text(if (vm.plateSearching) "…" else "Buscar")
            }
        }
        vm.plateResults.forEach { r ->
            Row(
                Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.White)
                    .clickable { vm.linkCar(r) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(r.matricula, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp,
                    modifier = Modifier.border(2.dp, C.Ink, RoundedCornerShape(5.dp)).padding(horizontal = 8.dp))
                Spacer(Modifier.width(10.dp))
                Text(r.modelo, modifier = Modifier.weight(1f), maxLines = 1)
                Text("Vincular", color = C.Accent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun Tabs(vm: ScanViewModel) {
    Column {
        TabRow(selectedTabIndex = vm.tab, containerColor = Color.White, contentColor = C.Accent) {
            Tab(selected = vm.tab == 0, onClick = { vm.tab = 0 }, text = { Text("Fallas") })
            Tab(selected = vm.tab == 1, onClick = { vm.tab = 1 }, text = { Text("En vivo") })
            Tab(selected = vm.tab == 2, onClick = { vm.tab = 2; vm.openModulesTab() }, text = { Text("Airbag y módulos") })
        }
        Spacer(Modifier.height(20.dp))
        AnimatedContent(vm.tab, label = "tab", transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (slideInHorizontally(tween(260)) { dir * it / 6 } + fadeIn(tween(260))) togetherWith fadeOut(tween(120))
        }) { t ->
            when (t) {
                0 -> FaultsScreen(vm)
                1 -> LiveScreen(vm)
                else -> ModulesScreen(vm)
            }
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFFFFF4EC)),
                        contentAlignment = Alignment.Center
                    ) { Icon(pidIcon(p.code), null, tint = C.Accent, modifier = Modifier.size(18.dp)) }
                    Spacer(Modifier.width(8.dp))
                    Text(p.name, color = C.Muted, fontSize = 13.sp, maxLines = 1)
                }
                Spacer(Modifier.height(6.dp))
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

/** Ícono para cada dato en vivo. */
private fun pidIcon(code: Int): androidx.compose.ui.graphics.vector.ImageVector = when (code) {
    0x05, 0x0F, 0x46 -> Icons.Outlined.Thermostat
    0x5C -> Icons.Outlined.OilBarrel
    0x42 -> Icons.Outlined.Bolt
    0x04 -> Icons.Outlined.Equalizer
    0x11, 0x49 -> Icons.Outlined.Tune
    0x0B, 0x0A, 0x33 -> Icons.Outlined.Compress
    0x10 -> Icons.Outlined.Air
    0x0E -> Icons.Outlined.FlashOn
    0x06, 0x07 -> Icons.Outlined.Tune
    0x2F, 0x5E -> Icons.Outlined.LocalGasStation
    0x1F -> Icons.Outlined.Timer
    0x21 -> Icons.Outlined.WarningAmber
    0x31, 0xA6 -> Icons.Outlined.Timeline
    else -> Icons.Outlined.Speed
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

// ---------------------------------------------------------------- módulos

@Composable
private fun ModulesScreen(vm: ScanViewModel) {
    var toClear by remember { mutableStateOf<com.imjotag.rentscan.uds.UdsService.Module?>(null) }
    Column {
        Text(
            if (vm.modules.isEmpty()) "El airbag, ABS y carrocería tienen su propio módulo. La primera vez con un modelo hay que buscarlos (1 a 2 minutos)."
            else "${vm.modules.size} módulos de este modelo.",
            color = C.Muted
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { vm.discoverModules() }, enabled = vm.busy == null) {
                Text(if (vm.modules.isEmpty()) "Buscar módulos" else "Buscar de nuevo")
            }
            OutlinedButton(onClick = { vm.readAllModules() }, enabled = vm.modules.isNotEmpty() && vm.busy == null) { Text("Leer todos") }
        }
        vm.scanProgress?.let { p ->
            val anim by animateFloatAsState(p, tween(300), label = "scan")
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(progress = { anim }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), color = C.Accent, trackColor = C.Soft)
        }
        Spacer(Modifier.height(16.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(vm.modules, key = { it.requestId }) { m ->
                ModuleCard(vm, m, Modifier.animateItem()) { toClear = m }
            }
        }
    }
    toClear?.let { m ->
        val airbag = vm.moduleDtcs[m.requestId].orEmpty().any { Dtc.looksLikeAirbag(it.code) } ||
            m.label.contains("airbag", true) || m.label.contains("srs", true)
        AlertDialog(
            onDismissRequest = { toClear = null },
            title = { Text("Borrar fallas de ${m.label}") },
            text = {
                Text(
                    if (airbag) "Es el módulo de airbag. Si la falla es real, borrarla apaga la luz pero el airbag puede seguir sin funcionar. Borrar solo después de revisar la causa."
                    else "Si la causa sigue presente, la falla vuelve a aparecer."
                )
            },
            confirmButton = { Button(onClick = { toClear = null; vm.clearModule(m) }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { toClear = null }) { Text("Cancelar") } },
            containerColor = Color.White
        )
    }
}

@Composable
private fun ModuleCard(vm: ScanViewModel, m: com.imjotag.rentscan.uds.UdsService.Module, modifier: Modifier, onClear: () -> Unit) {
    val dtcs = vm.moduleDtcs[m.requestId]
    val err = vm.moduleErrors[m.requestId]
    val dot = when {
        err != null -> C.Muted
        dtcs == null -> C.Line
        dtcs.isEmpty() -> C.Ok
        else -> C.Bad
    }
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, C.Line, RoundedCornerShape(14.dp))) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(RoundedCornerShape(50)).background(dot))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.label, fontWeight = FontWeight.SemiBold)
                Text(
                    listOf(m.requestId, m.partNumber).filter { it.isNotBlank() }.joinToString(" · "),
                    color = C.Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace
                )
            }
            Text(
                when {
                    err != null -> "Sin acceso"
                    dtcs == null -> "Sin leer"
                    dtcs.isEmpty() -> "OK"
                    else -> "${dtcs.size} fallas"
                },
                color = if (!dtcs.isNullOrEmpty()) C.Bad else C.Muted, fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onClear, enabled = !dtcs.isNullOrEmpty() && vm.busy == null) { Text("Borrar") }
        }
        AnimatedVisibility(err != null || !dtcs.isNullOrEmpty()) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                err?.let { Text(it, color = C.Muted, fontSize = 13.sp) }
                dtcs?.forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(d.code, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, modifier = Modifier.width(120.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.description ?: "Sin descripción", color = if (d.description == null) C.Muted else C.Ink)
                            Text(
                                buildString {
                                    append(d.system)
                                    if (d.activeNow == true) append(" · presente ahora") else if (d.status != null) append(" · histórica")
                                },
                                color = C.Muted, fontSize = 12.sp
                            )
                        }
                    }
                }
            }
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
