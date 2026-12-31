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

val blue = Color(0xFF0967E4)
val muted: Color
    @Composable get() = if (ink.luminance() > .5f) Color(0xFFB5C9E4) else Color(0xFF51627C)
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
        Label(title, 35, bold = true, mod = Modifier.padding(start = 6.dp))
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
fun DeliveryCard(row: Parcel?, moving: Boolean, tap: (() -> Unit)? = null) {
    val night = ink.luminance() > .5f
    val palette =
        if (night) listOf(Color(0xFF203D64), Color(0xFF152B48))
        else listOf(Color(0xFFE0EFFF), Color(0xFFD1E7FE))
    Column(
        Modifier.fillMaxWidth()
            .shadow(3.dp, shape(26), spotColor = Color(0xFF6096CC))
            .clip(shape(26))
            .background(Brush.linearGradient(palette))
            .then(if (tap == null) Modifier else Modifier.clickable(onClick = tap))
            .padding(top = 19.dp, bottom = 19.dp)
    ) {
        Column(
            Modifier.padding(horizontal = 22.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Label("📦 EKART LOGISTICS", 18, MaterialTheme.colorScheme.primary, true)
            Label(row?.id ?: "Track a parcel", 22, bold = true)
        }
        Art(row?.latest, moving)
        val title = row?.cardTitle() ?: "Ready to track"
        Text(
            title,
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            color = ink,
            fontSize = 26.sp,
            lineHeight = 31.sp,
            fontWeight = FontWeight.Bold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
fun Tile(row: Parcel, p: Prefs, time: Long, busy: String, tap: (() -> Unit)? = null) {
    val e = row.latest
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DeliveryCard(row, e != null && !row.stopped(p), tap)
        Panel(tap = tap) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(
                    row.name.ifBlank { "Shipment details" },
                    16,
                    bold = true,
                    mod = Modifier.weight(1f),
                )
                Label(
                    row.state(p, time, busy),
                    12,
                    ink,
                    true,
                    Modifier.background(soft, shape(14)).padding(7.dp),
                )
            }
            if (e != null && e.headline != row.cardTitle()) Label(e.headline, 15)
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
