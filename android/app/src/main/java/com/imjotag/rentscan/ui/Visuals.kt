package com.imjotag.rentscan.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------- logo

/** Logo con un "radar" que gira mientras la app analiza el auto. */
@Composable
fun Logo(analyzing: Boolean, connected: Boolean) {
    val t = rememberInfiniteTransition(label = "logo")
    val sweep by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "sweep")
    val pulse by t.animateFloat(0.85f, 1.15f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
    val glow by animateFloatAsState(if (analyzing) 1f else 0f, tween(400), label = "glow")

    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(34.dp)) {
            val r = size.minDimension / 2
            // aro
            drawCircle(C.Line, r - 2.dp.toPx(), style = Stroke(3.dp.toPx()))
            if (glow > 0f) {
                rotate(sweep) {
                    drawArc(
                        Brush.sweepGradient(listOf(Color.Transparent, C.Accent.copy(alpha = glow))),
                        0f, 300f, false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round),
                        topLeft = Offset(2.dp.toPx(), 2.dp.toPx()),
                        size = Size(size.width - 4.dp.toPx(), size.height - 4.dp.toPx())
                    )
                }
            }
            // punto central: naranja conectado, gris sin conexión, late al analizar
            val dot = if (connected || analyzing) C.Accent else C.Muted
            drawCircle(dot, r * 0.32f * (if (analyzing) pulse else 1f))
        }
        Spacer(Modifier.width(10.dp))
        Text("Rent", fontWeight = FontWeight.Bold, fontSize = 22.sp, color = C.Ink)
        Text("Scan", fontWeight = FontWeight.Bold, fontSize = 22.sp, color = C.Accent)
    }
}

// ---------------------------------------------------------------- contacto

/**
 * Animación mientras se espera al auto: una llave que gira a contacto
 * y, al lado, el botón START que late (autos sin llave: tocar sin pisar el freno).
 */
@Composable
fun IgnitionAnimation(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "ign")
    // 0 -> gira la llave -> pausa -> vuelve
    val angle by t.animateFloat(
        initialValue = 0f, targetValue = 0f,
        animationSpec = infiniteRepeatable(keyframes {
            durationMillis = 2600
            0f at 0
            0f at 400
            70f at 1000 using FastOutSlowInEasing
            70f at 2000
            0f at 2500
        }), label = "key"
    )
    val press by t.animateFloat(
        initialValue = 1f, targetValue = 1f,
        animationSpec = infiniteRepeatable(keyframes {
            durationMillis = 2600
            1f at 0
            1f at 1300
            0.88f at 1450
            1f at 1650
        }), label = "press"
    )
    val ring by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, delayMillis = 1300)), label = "ring")

    Row(modifier, horizontalArrangement = Arrangement.spacedBy(40.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(150.dp)) {
                val c = center
                val r = size.minDimension / 2
                // tambor
                drawCircle(C.Soft, r)
                drawCircle(C.Line, r, style = Stroke(2.dp.toPx()))
                // marcas OFF / ACC / ON
                listOf(-90f to "", -55f to "", -20f to "").forEachIndexed { i, (a, _) ->
                    val rad = Math.toRadians(a.toDouble())
                    val p1 = Offset(c.x + (r - 6.dp.toPx()) * cos(rad).toFloat(), c.y + (r - 6.dp.toPx()) * sin(rad).toFloat())
                    val p2 = Offset(c.x + (r - 16.dp.toPx()) * cos(rad).toFloat(), c.y + (r - 16.dp.toPx()) * sin(rad).toFloat())
                    drawLine(if (i == 2) C.Accent else C.Muted, p1, p2, 3.dp.toPx(), StrokeCap.Round)
                }
                // llave
                rotate(angle) {
                    val w = 22.dp.toPx()
                    drawRoundRect(C.Ink, Offset(c.x - w / 2, c.y - r * 0.62f), Size(w, r * 1.24f), CornerRadius(8.dp.toPx()))
                    drawCircle(C.Soft, 5.dp.toPx(), Offset(c.x, c.y - r * 0.45f))
                }
                drawCircle(C.Accent, 7.dp.toPx(), c)
            }
            Spacer(Modifier.height(12.dp))
            Text("Girá la llave a contacto", fontWeight = FontWeight.SemiBold)
            Text("Sin arrancar el motor", color = C.Muted, fontSize = 13.sp)
        }
        Text("o", color = C.Muted, fontSize = 18.sp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(150.dp)) {
                val r = size.minDimension / 2 * 0.62f
                drawCircle(C.Accent.copy(alpha = (1f - ring) * 0.35f), r * (1f + ring * 0.55f))
                drawCircle(C.Ink, r * press)
                drawCircle(C.Accent, r * press, style = Stroke(4.dp.toPx()))
                // símbolo de encendido
                val s = r * 0.42f * press
                drawArc(
                    Color.White, -60f, 300f, false,
                    topLeft = Offset(center.x - s, center.y - s), size = Size(s * 2, s * 2),
                    style = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
                )
                drawLine(Color.White, Offset(center.x, center.y - s * 1.15f), Offset(center.x, center.y - s * 0.2f), 4.dp.toPx(), StrokeCap.Round)
            }
            Spacer(Modifier.height(12.dp))
            Text("Tocá START una vez", fontWeight = FontWeight.SemiBold)
            Text("Sin pisar el freno", color = C.Muted, fontSize = 13.sp)
        }
    }
}

// ---------------------------------------------------------------- auto

/** Silueta lateral de un auto (se reemplaza por la foto del modelo cuando el panel la tenga). */
@Composable
fun CarSilhouette(modifier: Modifier = Modifier, driving: Boolean = false) {
    val t = rememberInfiniteTransition(label = "car")
    val wheel by t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "w")
    val bob by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "b")

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val y0 = h * 0.78f
        val lift = if (driving) bob * h * 0.01f else 0f
        val body = Path().apply {
            moveTo(w * 0.04f, y0 - lift)
            lineTo(w * 0.04f, h * 0.55f - lift)
            quadraticBezierTo(w * 0.06f, h * 0.45f, w * 0.20f, h * 0.43f - lift)
            lineTo(w * 0.33f, h * 0.40f - lift)
            quadraticBezierTo(w * 0.42f, h * 0.16f, w * 0.55f, h * 0.15f - lift)
            lineTo(w * 0.70f, h * 0.16f - lift)
            quadraticBezierTo(w * 0.80f, h * 0.20f, w * 0.86f, h * 0.40f - lift)
            quadraticBezierTo(w * 0.97f, h * 0.44f, w * 0.97f, h * 0.60f - lift)
            lineTo(w * 0.97f, y0 - lift)
            close()
        }
        drawPath(body, Brush.verticalGradient(listOf(Color(0xFFFFE3D1), Color(0xFFFFC9A6))))
        drawPath(body, C.Accent, style = Stroke(2.dp.toPx()))
        // ventanas
        val win = Path().apply {
            moveTo(w * 0.38f, h * 0.39f - lift)
            quadraticBezierTo(w * 0.45f, h * 0.21f, w * 0.55f, h * 0.20f - lift)
            lineTo(w * 0.69f, h * 0.21f - lift)
            quadraticBezierTo(w * 0.77f, h * 0.25f, w * 0.81f, h * 0.39f - lift)
            close()
        }
        drawPath(win, Color.White.copy(alpha = 0.85f))
        drawLine(C.Accent.copy(alpha = 0.6f), Offset(w * 0.60f, h * 0.21f - lift), Offset(w * 0.60f, h * 0.39f - lift), 2.dp.toPx())
        // ruedas
        val wr = h * 0.15f
        listOf(w * 0.24f, w * 0.78f).forEach { x ->
            val c = Offset(x, y0)
            drawCircle(C.Ink, wr, c)
            drawCircle(Color(0xFFD1D5DB), wr * 0.55f, c)
            rotate(if (driving) wheel else 0f, c) {
                repeat(5) { i ->
                    val a = Math.toRadians(i * 72.0)
                    drawLine(C.Ink, c, Offset(c.x + wr * 0.5f * cos(a).toFloat(), c.y + wr * 0.5f * sin(a).toFloat()), 2.dp.toPx())
                }
            }
        }
        // piso
        drawLine(C.Line, Offset(0f, y0 + wr), Offset(w, y0 + wr), 2.dp.toPx())
    }
}

// ---------------------------------------------------------------- reloj

/** Reloj de aguja animado (RPM, velocidad). */
@Composable
fun Gauge(label: String, value: Float?, max: Float, unit: String, text: String, modifier: Modifier = Modifier) {
    val v by animateFloatAsState((value ?: 0f).coerceIn(0f, max) / max, spring(stiffness = 120f), label = "g")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 14.dp.toPx()
            val tl = Offset(stroke, stroke)
            val sz = Size(size.width - stroke * 2, size.width - stroke * 2)
            drawArc(C.Soft, 135f, 270f, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(
                Brush.sweepGradient(listOf(C.Accent.copy(alpha = 0.5f), C.Accent, C.Bad)),
                135f, 270f * v, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text(unit, color = C.Muted, fontSize = 13.sp)
            Text(label, color = C.Muted, fontSize = 12.sp)
        }
    }
}

// ---------------------------------------------------------------- escáner de marca

/**
 * Se pone encima de la foto del auto mientras analiza: el logo de la marca
 * (o su nombre si no hay logo) con una línea de escaneo que sube y baja.
 */
@Composable
fun BrandScanner(
    logo: androidx.compose.ui.graphics.ImageBitmap?,
    brand: String?,
    modifier: Modifier = Modifier
) {
    val t = rememberInfiniteTransition(label = "scan")
    val y by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "y")
    val breathe by t.animateFloat(0.96f, 1.04f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "b")

    Box(modifier, contentAlignment = Alignment.Center) {
        // velo blanco para que resalte el logo
        Canvas(Modifier.matchParentSize()) {
            drawRect(Color.White.copy(alpha = 0.82f))
            // grilla suave
            val step = 18.dp.toPx()
            var x = 0f
            while (x < size.width) { drawLine(C.Accent.copy(alpha = 0.07f), Offset(x, 0f), Offset(x, size.height)); x += step }
            var yy = 0f
            while (yy < size.height) { drawLine(C.Accent.copy(alpha = 0.07f), Offset(0f, yy), Offset(size.width, yy)); yy += step }
        }
        if (logo != null) {
            androidx.compose.foundation.Image(
                logo, null,
                modifier = Modifier.fillMaxHeight(0.55f).aspectRatio(logo.width.toFloat() / logo.height.coerceAtLeast(1))
                    .graphicsLayerScale(breathe)
            )
        } else {
            Text(
                (brand ?: "Analizando").uppercase(), fontWeight = FontWeight.ExtraBold, fontSize = 26.sp,
                letterSpacing = 3.sp, color = C.Ink, modifier = Modifier.graphicsLayerScale(breathe)
            )
        }
        // línea de escaneo con estela
        Canvas(Modifier.matchParentSize()) {
            val ly = size.height * y
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.Transparent, C.Accent.copy(alpha = 0.22f)),
                    startY = ly - 60.dp.toPx(), endY = ly
                ),
                topLeft = Offset(0f, (ly - 60.dp.toPx()).coerceAtLeast(0f)),
                size = Size(size.width, (60.dp.toPx()).coerceAtMost(ly))
            )
            drawLine(C.Accent, Offset(0f, ly), Offset(size.width, ly), 3.dp.toPx())
            // esquinas tipo visor
            val c = 22.dp.toPx(); val w = 3.dp.toPx(); val m = 10.dp.toPx()
            listOf(
                Offset(m, m) to Pair(1f, 1f), Offset(size.width - m, m) to Pair(-1f, 1f),
                Offset(m, size.height - m) to Pair(1f, -1f), Offset(size.width - m, size.height - m) to Pair(-1f, -1f)
            ).forEach { (o, d) ->
                drawLine(C.Accent, o, Offset(o.x + c * d.first, o.y), w, StrokeCap.Round)
                drawLine(C.Accent, o, Offset(o.x, o.y + c * d.second), w, StrokeCap.Round)
            }
        }
        Text(
            "Escaneando", color = C.Accent, fontWeight = FontWeight.SemiBold, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
        )
    }
}

private fun Modifier.graphicsLayerScale(s: Float) = this.then(
    Modifier.graphicsLayer(scaleX = s, scaleY = s)
)

// ---------------------------------------------------------------- desenchufar

/**
 * Un ELM327 saliendo del conector OBD del auto, en loop:
 * enchufado (luz titilando) -> se desliza hacia afuera -> vuelve.
 */
@Composable
fun UnplugAnimation(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "unplug")
    val out by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 2400
            0f at 0
            0f at 700
            1f at 1500 using FastOutSlowInEasing
            1f at 2100
            0f at 2400
        }), label = "out"
    )
    val led by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(260), RepeatMode.Reverse), label = "led")

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val cy = h * 0.5f
        // tablero del auto (bloque gris a la derecha) con el conector OBD
        drawRoundRect(Color(0xFFE5E7EB), Offset(w * 0.62f, h * 0.08f), Size(w * 0.36f, h * 0.84f), CornerRadius(18.dp.toPx()))
        val portW = w * 0.05f
        val portH = h * 0.36f
        val portX = w * 0.62f
        val port = Path().apply {
            moveTo(portX, cy - portH / 2)
            lineTo(portX + portW, cy - portH / 2 + portH * 0.08f)
            lineTo(portX + portW, cy + portH / 2 - portH * 0.08f)
            lineTo(portX, cy + portH / 2)
            close()
        }
        drawPath(port, C.Ink)
        repeat(8) { i ->
            val py = cy - portH * 0.36f + i * portH * 0.72f / 7
            drawCircle(Color(0xFFD1D5DB), 2.2.dp.toPx(), Offset(portX + portW * 0.55f, py))
        }
        // el ELM327: cuerpo + ficha, se aleja a la izquierda
        val travel = w * 0.30f * out
        val bodyW = w * 0.34f
        val bodyH = h * 0.46f
        val plugW = w * 0.05f
        val bodyX = portX - plugW - bodyW - travel
        drawRoundRect(
            C.Ink, Offset(bodyX + bodyW, cy - portH * 0.42f), Size(plugW, portH * 0.84f),
            CornerRadius(3.dp.toPx())
        )
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0xFF374151), C.Ink)),
            Offset(bodyX, cy - bodyH / 2), Size(bodyW, bodyH), CornerRadius(14.dp.toPx())
        )
        // etiqueta y luz
        drawRoundRect(C.Accent, Offset(bodyX + bodyW * 0.12f, cy - bodyH * 0.12f), Size(bodyW * 0.5f, bodyH * 0.24f), CornerRadius(4.dp.toPx()))
        val ledColor = if (out < 0.5f) Color(0xFF22C55E) else C.Bad
        drawCircle(ledColor.copy(alpha = if (out < 0.5f) led else 1f), 6.dp.toPx(), Offset(bodyX + bodyW * 0.8f, cy - bodyH * 0.25f))
        // flecha que indica tirar
        val ax = bodyX - w * 0.04f
        val alpha = (1f - out).coerceIn(0.2f, 1f)
        drawLine(C.Accent.copy(alpha = alpha), Offset(ax, cy), Offset(ax - w * 0.14f, cy), 5.dp.toPx(), StrokeCap.Round)
        drawLine(C.Accent.copy(alpha = alpha), Offset(ax - w * 0.14f, cy), Offset(ax - w * 0.09f, cy - h * 0.08f), 5.dp.toPx(), StrokeCap.Round)
        drawLine(C.Accent.copy(alpha = alpha), Offset(ax - w * 0.14f, cy), Offset(ax - w * 0.09f, cy + h * 0.08f), 5.dp.toPx(), StrokeCap.Round)
    }
}
