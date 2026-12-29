package dev.clonni.app.local

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.clonni.app.R

@Composable
internal fun BrandBar(
    picking: Boolean, onBack: () -> Unit, onRefresh: () -> Unit, onHelp: () -> Unit, onPc: (() -> Unit)?,
) {
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp).heightIn(min = 68.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (picking) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver a mis copias") }
        } else {
            Image(painterResource(R.drawable.brand_mark), null, Modifier.size(34.dp))
        }
        Text(if (picking) "Nueva copia" else "clonni",
            Modifier.weight(1f).padding(start = 10.dp), fontSize = 20.sp, lineHeight = 24.sp,
            letterSpacing = (-0.6).sp, fontWeight = FontWeight.Bold)
        if (onPc != null) TextButton(onClick = onPc) { Text("PC") }
        IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, "Actualizar") }
        IconButton(onClick = onHelp) { Icon(Icons.Outlined.Info, "Cómo funciona") }
    }
}

@Composable
internal fun SummaryCard(total: Int, apps: Int, enabled: Boolean, onCreate: () -> Unit) {
    val background = Brush.linearGradient(listOf(Color(0xFF30247E), Color(0xFF5033CB), Color(0xFF7164F9)))
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(background)) {
        val showArt = maxWidth >= 300.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.35f
        if (showArt) {
            LayersArt(Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.43f).height(166.dp))
        }
        Column(Modifier.fillMaxWidth(if (showArt) 0.64f else 1f).padding(20.dp)) {
            Text(if (total > 0) "Mis copias" else "Tu primera copia",
                fontSize = 26.sp, lineHeight = 31.sp, letterSpacing = (-0.9).sp,
                color = Color.White, fontWeight = FontWeight.Bold)
            val summary = when {
                total == 0 -> "Empieza con una app instalada."
                total == 1 -> "1 copia de 1 aplicación"
                apps == 1 -> "$total copias de 1 aplicación"
                else -> "$total copias de $apps aplicaciones"
            }
            Text(summary, Modifier.padding(top = 4.dp), color = Color(0xFFE5E1FF),
                style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onCreate, enabled = enabled, shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF4126B3)),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
            ) {
                Icon(Icons.Rounded.Add, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("Nueva copia", fontWeight = FontWeight.Bold)
            }
        }
    }
}

// Tres planos con cantos desplazados, dibujados en una cuadrícula de 160 × 160.
@Composable
private fun LayersArt(modifier: Modifier) {
    Canvas(modifier) {
        val scale = size.minDimension / 160f
        withTransform({
            translate((size.width - 160 * scale) / 2, (size.height - 160 * scale) / 2)
            scale(scale, scale, Offset.Zero)
        }) {
            val center = Offset(86f, 83f)
            for (radius in listOf(69f, 88f, 109f)) {
                drawCircle(Color.White.copy(alpha = .11f), radius, center, style = Stroke(1f))
            }
            fun layer(y: Float, light: Long, dark: Long, edge: Long) {
                val face = Path().apply {
                    moveTo(61f, y - 25)
                    quadraticTo(70f, y - 30, 79f, y - 25)
                    lineTo(120f, y - 5)
                    quadraticTo(130f, y, 120f, y + 6)
                    lineTo(79f, y + 28)
                    quadraticTo(70f, y + 33, 61f, y + 28)
                    lineTo(20f, y + 6)
                    quadraticTo(10f, y, 20f, y - 5)
                    close()
                }
                withTransform({ translate(0f, 6f) }) { drawPath(face, Color(edge)) }
                drawPath(face, Brush.linearGradient(listOf(Color(light), Color(dark)),
                    Offset(45f, y - 25), Offset(83f, y + 34)))
                drawPath(face, Color.White.copy(alpha = .45f), style = Stroke(1.3f))
            }
            layer(102f, 0xFF48C9CC, 0xFF62F6DB, 0xFF259CB0)
            layer(79f, 0xFF8F88FF, 0xFFC4C8FF, 0xFF6962E6)
            layer(56f, 0xFFFFFFFF, 0xFFDEE6FF, 0xFFB5B8EC)
            val ink = Color(0xFF5743CE)
            for (dx in listOf(-11f, 11f)) {
                drawLine(ink, Offset(70f - dx, 52f), Offset(70f + dx, 63f), 5f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
            fun sparkle(x: Float, y: Float, r: Float) {
                val star = Path().apply {
                    moveTo(x, y - r)
                    quadraticTo(x, y, x + r, y)
                    quadraticTo(x, y, x, y + r)
                    quadraticTo(x, y, x - r, y)
                    quadraticTo(x, y, x, y - r)
                }
                drawPath(star, Color.White)
            }
            sparkle(125f, 27f, 10f)
            sparkle(14f, 127f, 7f)
            drawCircle(Color(0xFF7BFFE0), 3f, Offset(28f, 27f))
            drawCircle(Color(0xFFBAB3FF), 2.8f, Offset(134f, 114f))
        }
    }
}
