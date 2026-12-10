package com.imjotag.rentscan.inicio

import android.net.Uri
import android.view.ViewGroup
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Accent = Color(0xFFF26B1D)
private val Ink = Color(0xFF1B1F24)
private val Muted = Color(0xFF6B7280)

@Composable
fun InicioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(primary = Accent, onPrimary = Color.White, background = Color.White, surface = Color.White),
        content = content
    )
}

@Composable
fun HomeScreen(act: MainActivity) {
    val cfg = act.config ?: Config.default
    var askPin by remember { mutableStateOf(false) }
    var showApps by remember { mutableStateOf(false) }

    // Al volver al inicio se esconde "Otras apps"
    LaunchedEffect(act.returns) { showApps = false }

    Box(Modifier.fillMaxSize().background(Color.White)) {
        HeroBackground()
        Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 18.dp)) {
            TopBar(act, onMore = { askPin = true })
            Spacer(Modifier.weight(1f))
            act.update?.let { UpdateCard(act, it) }
            Spacer(Modifier.height(14.dp))
            Tiles(cfg.tiles) { act.open(it) }
        }

        AnimatedVisibility(showApps, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            AppsScreen(act) { showApps = false }
        }
    }

    if (askPin) PinDialog(cfg.pin, onOk = { askPin = false; showApps = true }, onCancel = { askPin = false })
}

// ---------------------------------------------------------------- fondo

/** La imagen del auto en la ruta con un zoom lento, como si avanzara. */
@Composable
private fun HeroBackground() {
    val t = rememberInfiniteTransition(label = "hero")
    val zoom by t.animateFloat(1.0f, 1.12f, infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Reverse), label = "z")
    val pan by t.animateFloat(-12f, 12f, infiniteRepeatable(tween(11000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    Image(
        painterResource(R.drawable.hero), null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan * density }
    )
    // oscuro arriba (para leer la hora) y blanco abajo (para los botones)
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.45f),
                0.25f to Color.Transparent,
                0.55f to Color.Transparent,
                1f to Color.White.copy(alpha = 0.92f)
            )
        )
    )
}

// ---------------------------------------------------------------- barra superior

@Composable
private fun TopBar(act: MainActivity, onMore: () -> Unit) {
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            act.refreshBattery()
            delay(15_000)
        }
    }
    val hora = remember(now) { SimpleDateFormat("HH:mm", Locale("es", "UY")).format(now) }
    val fecha = remember(now) {
        SimpleDateFormat("EEEE d 'de' MMMM", Locale("es", "UY")).format(now).replaceFirstChar { it.uppercase() }
    }
    Row(verticalAlignment = Alignment.Top) {
        Column {
            AnimatedContent(hora, label = "hora", transitionSpec = {
                (slideInVertically { -it / 2 } + fadeIn()) togetherWith (slideOutVertically { it / 2 } + fadeOut())
            }) { Text(it, color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Bold, lineHeight = 66.sp) }
            Text(fecha, color = Color.White.copy(alpha = 0.9f), fontSize = 18.sp)
        }
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Rent", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                Text("Scan", color = Accent, fontWeight = FontWeight.Bold, fontSize = 22.sp)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (act.battery >= 0) {
                    Icon(
                        if (act.charging) Icons.Outlined.BatteryChargingFull else Icons.Outlined.BatteryStd, null,
                        tint = if (act.battery <= 20 && !act.charging) Color(0xFFFCA5A5) else Color.White
                    )
                    Text("${act.battery}%", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(14.dp))
                }
                IconButton(
                    onClick = onMore,
                    modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.18f))
                ) { Icon(Icons.Outlined.Apps, "Otras apps", tint = Color.White) }
            }
        }
    }
}

// ---------------------------------------------------------------- botones

@Composable
private fun Tiles(tiles: List<Tile>, onOpen: (Tile) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cols = when {
            maxWidth >= 1000.dp -> minOf(tiles.size, 4)
            maxWidth >= 600.dp -> minOf(tiles.size, 2).coerceAtLeast(1)
            else -> 1
        }
        val rows = tiles.chunked(cols)
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { t ->
                        TileCard(t, Modifier.weight(1f)) { onOpen(t) }
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private fun iconFor(t: Tile): ImageVector = when {
    t.tipo == "camara" -> Icons.Outlined.PhotoCamera
    t.id.contains("dan") || t.id.contains("foto") -> Icons.Outlined.CameraAlt
    t.id.contains("work") -> Icons.Outlined.Build
    t.tipo == "app" -> Icons.Outlined.Speed
    else -> Icons.Outlined.Language
}

@Composable
private fun TileCard(t: Tile, modifier: Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.5f), label = "press")

    Box(
        modifier
            .graphicsLayer { scaleX = press; scaleY = press }
            .aspectRatio(1.45f)
            .shadow(10.dp, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
    ) {
        TileMedia(t, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.72f))
            )
        )
        Box(
            Modifier.padding(14.dp).size(44.dp).clip(RoundedCornerShape(14.dp)).background(Accent),
            contentAlignment = Alignment.Center
        ) { Icon(iconFor(t), null, tint = Color.White) }
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(t.titulo, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            if (t.subtitulo.isNotBlank()) Text(t.subtitulo, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
        }
    }
}

/** Video del botón. Si ya está en la tablet se muestra al instante; si no, la imagen quieta hasta que baje. */
@Composable
private fun TileMedia(t: Tile, modifier: Modifier) {
    val ctx = LocalContext.current
    var file by remember(t.video) { mutableStateOf(Config.cachedVideo(ctx, t.video)) }
    LaunchedEffect(t.video) { if (file == null) file = t.video?.let { Config.localVideo(ctx, it) } }
    val f = file
    if (f != null) {
        LoopVideo(f, modifier)
    } else {
        Image(painterResource(R.drawable.hero), null, contentScale = ContentScale.Crop, modifier = modifier)
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun LoopVideo(f: File, modifier: Modifier) {
    val ctx = LocalContext.current
    val player = remember(f) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(f)))
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(
        factory = {
            PlayerView(it).apply {
                useController = false
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                setKeepContentOnPlayerReset(true)
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                this.player = player
            }
        },
        modifier = modifier
    )
}

// ---------------------------------------------------------------- actualización

@Composable
private fun UpdateCard(act: MainActivity, r: Updater.Release) {
    var progress by remember { mutableStateOf<Float?>(null) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Nueva versión del inicio ${r.name}", fontWeight = FontWeight.SemiBold, color = Ink)
            progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) }
        }
        Button(onClick = { progress = 0f; act.installUpdate({ progress = it }) { progress = null } }, enabled = progress == null) {
            Text("Actualizar")
        }
    }
}

// ---------------------------------------------------------------- PIN y otras apps

@Composable
private fun PinDialog(pin: String, onOk: () -> Unit, onCancel: () -> Unit) {
    var value by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(wrong) {
        if (wrong) {
            repeat(3) { shake.animateTo(14f, tween(50)); shake.animateTo(-14f, tween(50)) }
            shake.animateTo(0f, tween(50))
            wrong = false
        }
    }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = Color.White,
        title = { Text("Otras apps y ajustes") },
        text = {
            Column(Modifier.graphicsLayer { translationX = shake.value }) {
                Text("Ingresá el PIN del taller.", color = Muted)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value, { if (it.length <= 8) value = it }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
            }
        },
        confirmButton = {
            Button(onClick = { if (value == pin) onOk() else { wrong = true; value = "" } }) { Text("Entrar") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancelar") } }
    )
}

@Composable
private fun AppsScreen(act: MainActivity, onClose: () -> Unit) {
    val apps = remember { act.installedApps() }
    val tiles = act.config?.tiles ?: emptyList()
    var picking by remember { mutableStateOf<Tile?>(null) }   // botón al que se le está eligiendo app

    Column(Modifier.fillMaxSize().background(Color.White).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                picking?.let { "Elegí la app para \"${it.titulo}\"" } ?: "Otras apps",
                fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink
            )
            Spacer(Modifier.weight(1f))
            if (picking != null) {
                TextButton(onClick = { act.chooseApp(picking!!.id, null); picking = null }) { Text("Usar lo del panel") }
                Spacer(Modifier.width(10.dp))
                OutlinedButton(onClick = { picking = null }) { Text("Cancelar") }
            } else {
                OutlinedButton(onClick = { act.openAndroidSettings() }) { Text("Ajustes de Android") }
                Spacer(Modifier.width(10.dp))
                Button(onClick = onClose) { Text("Volver al inicio") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Versión del inicio ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 12.sp)
            TextButton(onClick = { act.checkUpdateNow() }) { Text("Buscar actualización") }
        }
        Spacer(Modifier.height(16.dp))

        if (picking == null) {
            Text("Botones del inicio", fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                tiles.forEach { t ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color(0xFFFFF4EC))
                            .clickable { picking = t }.padding(14.dp)
                    ) {
                        Text(t.titulo, fontWeight = FontWeight.Bold, color = Ink)
                        Text(
                            when (t.tipo) {
                                "app" -> act.appLabel(t.destino)
                                "camara" -> "Cámara"
                                else -> t.destino.ifBlank { "Sin link" }
                            },
                            color = Muted, fontSize = 12.sp, maxLines = 1
                        )
                        Text("Cambiar app", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("Todas las apps", fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.height(8.dp))
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(apps, key = { it.second }) { (label, pkg) ->
                Column(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFFF6F7F9))
                        .clickable {
                            val p = picking
                            if (p != null) { act.chooseApp(p.id, pkg); picking = null } else act.openApp(pkg)
                        }.padding(14.dp)
                ) {
                    Text(label, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 2)
                    Text(pkg, color = Muted, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}
