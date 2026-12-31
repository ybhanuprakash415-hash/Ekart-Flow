package flow.ekart

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

val blue = Color(0xFF246DE0)
val muted = Color(0xFF78818F)
val tint = Color(0xFFDFEBFF)
val motion = compositionLocalOf { true }
val cardColor
    @Composable get() = MaterialTheme.colorScheme.surface
val ink
    @Composable get() = MaterialTheme.colorScheme.onSurface
val soft
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant

fun shape(r: Int) = RoundedCornerShape(r.dp)

@Composable
fun Label(
    s: String,
    size: Int = 15,
    color: Color = ink,
    bold: Boolean = false,
    mod: Modifier = Modifier,
) {
    Text(
        s,
        mod,
        color,
        fontSize = size.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        lineHeight = (size + 5).sp,
    )
}

@Composable
fun Heading(title: String, sub: String = "") {
    Spacer(Modifier.height(20.dp))
    Column {
        Label(title, 34, bold = true)
        if (sub.isNotBlank()) Label(sub, 15, muted)
    }
    Spacer(Modifier.height(2.dp))
}

@Composable
fun Panel(
    mod: Modifier = Modifier,
    colors: List<Color> = listOf(cardColor, cardColor),
    tap: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        mod.fillMaxWidth()
            .shadow(2.dp, shape(25))
            .clip(shape(25))
            .background(Brush.linearGradient(colors))
            .then(if (tap == null) Modifier else Modifier.clickable(onClick = tap))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
fun Action(title: String, primary: Boolean = false, enabled: Boolean = true, press: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down && motion.current) .96f else 1f, tween(200))
    Button(
        press,
        Modifier.fillMaxWidth().heightIn(min = 53.dp).scale(scale),
        enabled,
        shape = shape(22),
        interactionSource = source,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = if (primary) blue else cardColor,
                contentColor = if (primary) Color.White else ink,
            ),
    ) {
        if (title.startsWith("🔄 Checking")) FloatIcon("🔄", 17)
        Text(
            if (title.startsWith("🔄 Checking")) " Checking…" else title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun phase(ms: Int = 1800): Float {
    if (!motion.current) return 0f
    val v by
        rememberInfiniteTransition()
            .animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing)))
    return v
}

@Composable
fun FloatIcon(icon: String, size: Int = 60) {
    val x = phase()
    val wave = kotlin.math.sin(x * 6.283f)
    Label(
        icon,
        size,
        mod =
            Modifier.graphicsLayer {
                translationY = -wave * 4.dp.toPx()
                rotationZ =
                    when (icon) {
                        "⚙️",
                        "🔄" -> 360 * x
                        "🔔",
                        "⏱️" -> wave * 12
                        else -> 0f
                    }
            },
    )
}

@Composable
fun Art(e: Event?) {
    val icon = e?.icon ?: "📦"
    val x = phase(2400)
    val wave = kotlin.math.sin(x * 6.283f)
    BoxWithConstraints(Modifier.fillMaxWidth().height(126.dp)) {
        val w = maxWidth
        Label("☁️", 33, mod = Modifier.offset(w * .09f + 8.dp * wave, 7.dp))
        Label("☁️", 24, mod = Modifier.offset(w * .75f - 10.dp * wave, 2.dp))
        Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(15.dp)) {
            for (i in -1..24) drawRoundRect(
                blue.copy(.35f),
                androidx.compose.ui.geometry.Offset((i + x) * 24.dp.toPx(), 0f),
                androidx.compose.ui.geometry.Size(13.dp.toPx(), 3.dp.toPx()),
                androidx.compose.ui.geometry.CornerRadius(5f),
            )
        }
        val moving = icon == "🚚" || icon == "🛵"
        Box(
            Modifier.align(Alignment.BottomCenter)
                .offset(
                    if (moving) w * .17f * wave else 0.dp,
                    (-13).dp - 3.dp * kotlin.math.sin(18.85f * x),
                )
        ) {
            Label(icon, 74)
            if (icon == "🚚") {
                Row(
                    Modifier.align(Alignment.BottomCenter).offset(y = (-9).dp),
                    horizontalArrangement = Arrangement.spacedBy(30.dp),
                ) {
                    repeat(2) {
                        Canvas(Modifier.size(13.dp).rotate(-x * 1080)) {
                            drawCircle(Color(0xFF26313F))
                            drawCircle(Color(0xFFC6D1DF), size.width * .32f)
                            drawLine(
                                Color(0xFF526071),
                                androidx.compose.ui.geometry.Offset(center.x, 2f),
                                androidx.compose.ui.geometry.Offset(center.x, size.height - 2f),
                                2f,
                            )
                        }
                    }
                }
            }
            if (icon == "🏡") {
                Label("🎉", 29, mod = Modifier.offset(62.dp, 8.dp * wave))
                Label("✅", 23, mod = Modifier.offset((-8).dp, 6.dp))
            }
            if (icon == "🏭") Label("📦", 26, mod = Modifier.offset(68.dp + 22.dp * wave, 52.dp))
        }
    }
}

@Composable
fun Tile(row: Parcel, p: Prefs, time: Long, busy: String, tap: (() -> Unit)? = null) {
    val e = row.latest
    Panel(colors = listOf(cardColor, soft), tap = tap) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("📦 EKART LOGISTICS", 12, blue, true, Modifier.weight(1f))
            val badge = row.state(p, time, busy)
            val badgeColor =
                when {
                    badge.endsWith("LIVE") -> Color(0xFF218E72)
                    badge.endsWith("OFFLINE") -> Color(0xFFD64545)
                    badge.endsWith("CHECKING") -> blue
                    else -> ink
                }
            Label(
                badge,
                11,
                badgeColor,
                true,
                Modifier.background(cardColor, shape(14)).padding(7.dp),
            )
        }
        if (row.name.isNotBlank()) Label(row.name, 19, bold = true)
        Label(row.id, 16, bold = true)
        Art(e)
        AnimatedContent(
            e?.headline ?: "Awaiting verification",
            transitionSpec = {
                fadeIn(tween(250)) + slideInVertically { it / 3 } togetherWith fadeOut(tween(200))
            },
        ) { status ->
            Label(status, 25, bold = true)
        }
        if (e != null) Label(listOfNotNull(e.city, stamp(e.date)).joinToString(" • "), 13)
        if (row.error.isNotEmpty()) Label(row.error, 14, Color(0xFFD64545))
        val stage = row.progressStage()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("📦", "🏭", "🚚", "🛵", "🏡").forEachIndexed { i, s ->
                Label(s, 23, mod = Modifier.alpha(if (e != null && i <= stage) 1f else .36f))
            }
        }
        val progress by animateFloatAsState(stage / 4f, tween(if (motion.current) 350 else 0))
        if (row.id == busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = blue)
        else
            LinearProgressIndicator(
                { progress },
                Modifier.fillMaxWidth(),
                color = blue,
                trackColor = muted.copy(.2f),
            )
        row.deliveryText(time)?.let { Label(it, 14, bold = true) }
        Label("Last live sync • ${stamp(row.success)}", 12, muted)
    }
}

@Composable
fun Setting(
    icon: String,
    title: String,
    sub: String,
    checked: Boolean? = null,
    action: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = action).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            Modifier.size(43.dp)
                .background(
                    listOf(tint, Color(0xFFFFEBCD), Color(0xFFE4F6EE), Color(0xFFF1E6FF))[
                        icon.last().code % 4],
                    shape(15),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Label(icon, 23)
        }
        Column(Modifier.weight(1f)) {
            Label(title, 15, bold = true)
            Label(sub, 12, muted)
        }
        if (checked == null) Label("›", 24, muted)
        else
            Switch(
                checked,
                null,
                colors =
                    SwitchDefaults.colors(
                        checkedTrackColor = blue,
                        checkedThumbColor = Color.White,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = muted,
                        uncheckedBorderColor = Color.Transparent,
                    ),
            )
    }
    HorizontalDivider(color = muted.copy(.12f))
}
