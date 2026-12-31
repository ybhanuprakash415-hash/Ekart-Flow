package flow.ekart

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.dp
import kotlin.math.sin

// 320 x 120 artboard. Wheels remain grounded as the body moves on its suspension.
@Composable
fun Art(event: Event?, moving: Boolean = true) {
    val drive = moving && motion.current && event?.icon !in listOf("🏡", "⚠️", "↩️")
    val clock =
        if (drive)
            rememberInfiniteTransition(label = "Drive")
                .animateFloat(
                    0f,
                    1f,
                    infiniteRepeatable(tween(4800, easing = LinearEasing)),
                    label = "Road",
                )
        else null
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(320f / 120f)) {
            val t = clock?.value ?: 0f
            val wave = sin(6.283185f * t)
            scale(size.width / 320f, size.height / 120f, Offset.Zero) {
                cloud(17f + wave * 6, 42f, 1f)
                cloud(252f - wave * 6, 21f, 1.08f)
                for (i in -1..17) {
                    drawRoundRect(
                        Color(0xFF60A9F7),
                        Offset(i * 21f - (t * 10 % 1f) * 21, 108f),
                        Size(14f, 3.5f),
                        CornerRadius(2f),
                    )
                }
                translate(91f + wave * 9, 0f) {
                    drawOval(Color(0x252B659F), Offset(-11f, 106f), Size(159f, 6f))
                    translate(0f, sin(t * 37.6991f) * 1.1f) {
                        drawRoundRect(
                            Color(0xFF23395C),
                            Offset(0f, 85f),
                            Size(146f, 14f),
                            CornerRadius(5f),
                        )
                        drawRoundRect(
                            Brush.linearGradient(
                                listOf(Color(0xFFFFB22C), Color(0xFFFF8C00)),
                                Offset.Zero,
                                Offset(84f, 89f),
                            ),
                            Offset(0f, 25f),
                            Size(96f, 65f),
                            CornerRadius(7f),
                        )
                        drawRoundRect(
                            Color(0x55FFDC67),
                            Offset(3f, 27f),
                            Size(89f, 2f),
                            CornerRadius(2f),
                        )
                        val cab =
                            Path().apply {
                                moveTo(96f, 99f)
                                lineTo(96f, 46f)
                                quadraticTo(96f, 40f, 102f, 40f)
                                lineTo(120f, 40f)
                                quadraticTo(125f, 40f, 128f, 45f)
                                lineTo(144f, 69f)
                                quadraticTo(146f, 72f, 146f, 78f)
                                lineTo(146f, 93f)
                                quadraticTo(146f, 99f, 140f, 99f)
                                close()
                            }
                        drawPath(
                            cab,
                            Brush.verticalGradient(
                                listOf(Color(0xFF268DFF), Color(0xFF0059E9)),
                                40f,
                                99f,
                            ),
                        )
                        val glass =
                            Path().apply {
                                moveTo(105f, 51f)
                                quadraticTo(105f, 48f, 108f, 48f)
                                lineTo(119f, 48f)
                                quadraticTo(121f, 48f, 123f, 51f)
                                lineTo(132f, 65f)
                                quadraticTo(134f, 68f, 130f, 68f)
                                lineTo(108f, 68f)
                                quadraticTo(105f, 68f, 105f, 65f)
                                close()
                            }
                        drawPath(glass, Color(0xFFE5F4FF))
                        drawRoundRect(
                            Color(0xFF0853D3),
                            Offset(97f, 90f),
                            Size(48f, 7f),
                            CornerRadius(3f),
                        )
                        fun stripe(x: Float, y: Float, right: Float) =
                            drawLine(
                                Color.White,
                                Offset(x, y),
                                Offset(right, y),
                                5.6f,
                                StrokeCap.Round,
                            )
                        stripe(28f, 46f, 57f)
                        stripe(19f, 56f, 51f)
                        stripe(26f, 66f, 47f)
                        drawLine(Color.White, Offset(42f, 46f), Offset(42f, 66f), 5f)
                    }
                    for (cx in listOf(32f, 116f)) {
                        val center = Offset(cx, 97f)
                        drawCircle(Color(0xFF102447), 15f, center)
                        drawCircle(Color(0xFFDCEBFF), 7.5f, center)
                        rotate(t * 720f, center) {
                            drawCircle(Color(0xFFACC9EF), 1.6f, Offset(cx + 4f, 97f))
                        }
                    }
                }
            }
        }
        if (event != null && event.icon != "🚚") {
            Label(event.icon, 24, mod = Modifier.align(Alignment.TopEnd).padding(end = 8.dp))
        }
    }
}

private fun DrawScope.cloud(x: Float, y: Float, f: Float) {
    translate(x, y) {
        scale(f, f, Offset.Zero) {
            val fill = Brush.verticalGradient(listOf(Color.White, Color(0xFFEFF7FF)), 0f, 30f)
            drawRoundRect(Color(0x150D62AA), Offset(1f, 17f), Size(51f, 15f), CornerRadius(9f))
            drawCircle(fill, 10f, Offset(11f, 20f))
            drawCircle(fill, 15f, Offset(27f, 15f))
            drawCircle(fill, 9f, Offset(43f, 21f))
            drawRoundRect(fill, Offset(6f, 17f), Size(41f, 13f), CornerRadius(6f))
        }
    }
}
