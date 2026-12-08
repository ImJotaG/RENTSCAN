package com.imjotag.rentscan.ui

import android.annotation.SuppressLint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import android.content.Intent
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imjotag.rentscan.BuildConfig
import com.imjotag.rentscan.obd.Dtc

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
            AnimatedContent(
                targetState = vm.connected,
                transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) },
                label = "pantalla"
            ) { connected ->
                Box(Modifier.fillMaxSize().padding(24.dp)) {
                    when {
                        vm.showLog -> LogScreen(vm)
                        connected -> FaultsScreen(vm)
                        else -> DevicesScreen(vm)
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
            Text("Rent", fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text("Scan", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = C.Accent)
            Spacer(Modifier.width(16.dp))
            Box(
                Modifier.size(10.dp).clip(RoundedCornerShape(50))
                    .background(if (vm.connected) C.Ok else C.Line)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (vm.connected) "${vm.protocol}  ${vm.voltage}" else "Sin conexión",
                color = C.Muted, fontSize = 13.sp, maxLines = 1
            )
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
                LinearProgressIndicator(Modifier.fillMaxWidth())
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
    Column {
        Title("Elegí el ELM327", "Tiene que estar vinculado en el Bluetooth de la tablet (PIN 1234 o 0000). Contacto puesto.")
        OutlinedButton(onClick = { vm.loadPaired() }) { Text("Actualizar lista") }
        Spacer(Modifier.height(16.dp))
        if (vm.paired.isEmpty()) Text("No hay dispositivos vinculados.", color = C.Muted)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.paired, key = { it.address }) { d ->
                Card(
                    onClick = { vm.connect(d) },
                    modifier = Modifier.fillMaxWidth().animateItem(),
                    colors = CardDefaults.cardColors(containerColor = C.Soft)
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Bluetooth, null, tint = C.Accent)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(d.name ?: "Sin nombre", fontWeight = FontWeight.Medium)
                            Text(d.address, color = C.Muted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Versión ${BuildConfig.VERSION_NAME}", color = C.Muted, fontSize = 12.sp)
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { vm.checkUpdate(manual = true) }) { Text("Buscar actualización") }
        }
    }
}

// ---------------------------------------------------------------- fallas

@Composable
private fun FaultsScreen(vm: ScanViewModel) {
    var confirm by remember { mutableStateOf(false) }
    Column {
        Title("Fallas de motor", "Guardadas, pendientes y permanentes.")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { vm.read() }) { Text("Leer fallas") }
            OutlinedButton(onClick = { confirm = true }, enabled = vm.dtcs.isNotEmpty()) { Text("Borrar fallas") }
            TextButton(onClick = { vm.disconnect() }) { Text("Desconectar") }
        }
        Spacer(Modifier.height(16.dp))
        if (vm.readOnce && vm.dtcs.isEmpty()) {
            Text("Sin fallas de motor", color = C.Ok, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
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
    val color = when (d.kind) {
        Dtc.Kind.PENDIENTE -> C.Warn
        else -> C.Bad
    }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .border(1.dp, C.Line, RoundedCornerShape(10.dp)).padding(14.dp),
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
