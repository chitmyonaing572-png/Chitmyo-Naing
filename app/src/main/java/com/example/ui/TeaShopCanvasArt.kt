package com.example.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DishType
import com.example.model.FloatingReaction
import com.example.model.PatronStyle
import com.example.model.SeatedCustomer
import com.example.model.ShopTable
import com.example.model.WaiterState
import com.example.ui.theme.CounterTeal
import com.example.ui.theme.EspressoDark
import com.example.ui.theme.GoldenVip
import com.example.ui.theme.MilkTeaAmber
import com.example.ui.theme.TeakWood
import com.example.ui.theme.WarmCream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun TeaShopFloorLayer(
    tables: List<ShopTable>,
    waiter: WaiterState,
    floatingReactions: List<FloatingReaction>,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "shop_ambient")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val steamPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "steam"
    )

    val animWaiterX by animateFloatAsState(
        targetValue = waiter.normX,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "waiterX"
    )
    val animWaiterY by animateFloatAsState(
        targetValue = waiter.normY,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "waiterY"
    )

    BoxWithConstraints(modifier = modifier) {
        val stageW = constraints.maxWidth.toFloat()
        val stageH = constraints.maxHeight.toFloat()

        // 1. Ambient animated steam rising over the 3 counter kettles + VIP floor glow
        Canvas(modifier = Modifier.matchParentSize()) {
            // Subtle kettle steam wisps over counter
            val kettleSpots = listOf(0.16f to 0.25f, 0.30f to 0.22f, 0.44f to 0.19f)
            kettleSpots.forEachIndexed { idx, (kx, ky) ->
                val phase = (steamPhase + idx * 0.33f) % 1f
                val baseX = size.width * kx
                val baseY = size.height * ky
                val drift = sin(phase * 2f * PI.toFloat()) * 10f
                drawCircle(
                    color = Color.White.copy(alpha = (1f - phase) * 0.22f),
                    radius = (12f + phase * 18f),
                    center = Offset(baseX + drift, baseY - phase * 48f)
                )
            }

            // Draw tables, stools, food plates, and seated customers
            tables.forEach { table ->
                val cx = size.width * table.normX
                val cy = size.height * table.normY
                drawShopTableAndGuests(
                    table = table,
                    cx = cx,
                    cy = cy,
                    vipGlowPulse = pulse
                )
            }

            // Draw animated silver-tray waiter
            val wx = size.width * animWaiterX
            val wy = size.height * animWaiterY
            val walkBob = if (waiter.targetTableId != null) sin(steamPhase * 6f * PI.toFloat()) * 3f else 0f
            drawWaiter(
                x = wx,
                y = wy + walkBob,
                carryingDish = waiter.carryingDish
            )
        }

        // 2. Crisp Jetpack Compose Avatar Badges & Readable Burmese Name/Order Overlays above each seated patron
        tables.forEach { table ->
            val seatOffsets = getSeatOffsets(table.maxSeats)
            table.seats.forEachIndexed { idx, customer ->
                if (customer != null && idx < seatOffsets.size) {
                    val (dx, dy) = seatOffsets[idx]
                    val px = (stageW * table.normX + dx).roundToInt()
                    val py = (stageH * table.normY + dy).roundToInt()
                    SeatedViewerOverlay(
                        customer = customer,
                        isVipTable = table.isVipTable,
                        modifier = Modifier.offset {
                            IntOffset(px - 68, py - 108)
                        }
                    )
                }
            }
        }

        // 3. Waiter speech bubble
        val bubble = waiter.statusBubble
        if (!bubble.isNullOrEmpty()) {
            val wx = (stageW * animWaiterX).roundToInt()
            val wy = (stageH * animWaiterY).roundToInt()
            Box(
                modifier = Modifier
                    .offset { IntOffset(wx - 70, wy - 96) }
                    .shadow(4.dp, RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp))
                    .background(WarmCream)
                    .border(1.5.dp, MilkTeaAmber, RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = bubble,
                    style = MaterialTheme.typography.labelSmall,
                    color = EspressoDark,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }

        // 4. Floating Live Reactions (Hearts, Roses, VIP Crowns)
        floatingReactions.forEach { reaction ->
            val rx = (stageW * reaction.normX).roundToInt()
            val ry = (stageH * (0.76f - (steamPhase * 0.24f))).roundToInt()
            Box(
                modifier = Modifier
                    .offset { IntOffset(rx - 30, ry) }
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (reaction.isVip) GoldenVip.copy(alpha = 0.88f)
                        else Color.Black.copy(alpha = 0.45f)
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (reaction.label != null) "${reaction.emoji} ${reaction.label}" else reaction.emoji,
                    color = if (reaction.isVip) EspressoDark else WarmCream,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SeatedViewerOverlay(
    customer: SeatedCustomer,
    isVipTable: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        if (customer.isVip) {
            Text(
                text = "👑",
                fontSize = 13.sp,
                modifier = Modifier.offset(y = 3.dp)
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(28.dp)
                .shadow(4.dp, CircleShape)
                .clip(CircleShape)
                .background(customer.avatarColor)
                .border(
                    width = if (customer.isVip || isVipTable) 2.dp else 1.5.dp,
                    color = if (customer.isVip || isVipTable) GoldenVip else WarmCream,
                    shape = CircleShape
                )
        ) {
            Text(
                text = customer.viewerName.take(1).uppercase(),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(top = 2.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (customer.isVip) Color(0xCC3B2308) else Color(0xB8180D08)
                )
                .border(
                    width = 0.8.dp,
                    color = if (customer.isVip) GoldenVip.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = customer.viewerName,
                color = if (customer.isVip) GoldenVip else WarmCream,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${customer.dish.emoji} ${customer.dish.burmeseName}",
                color = if (customer.orderDelivered) Color(0xFFFFE5B4) else Color(0xFFFFB74D),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

private fun getSeatOffsets(maxSeats: Int): List<Pair<Float, Float>> {
    return if (maxSeats == 2) {
        listOf(-78f to 4f, 78f to 4f)
    } else {
        listOf(-82f to 10f, 82f to 10f, 0f to -46f)
    }
}

private fun DrawScope.drawShopTableAndGuests(
    table: ShopTable,
    cx: Float,
    cy: Float,
    vipGlowPulse: Float
) {
    // VIP golden floor aura
    if (table.isVipTable) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GoldenVip.copy(alpha = 0.36f + vipGlowPulse * 0.16f),
                    GoldenVip.copy(alpha = 0.08f),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = 128f
            ),
            radius = 128f,
            center = Offset(cx, cy)
        )
    }

    // Table shadow
    drawOval(
        color = Color.Black.copy(alpha = 0.34f),
        topLeft = Offset(cx - 56f, cy - 18f),
        size = Size(112f, 64f)
    )

    // Draw back seat first if 3-seat table (depth sorting)
    val seatOffsets = getSeatOffsets(table.maxSeats)
    if (table.maxSeats == 3) {
        val (dx, dy) = seatOffsets[2]
        drawStool(cx + dx, cy + dy)
        table.seats.getOrNull(2)?.let { guest ->
            drawBurmesePatron(cx + dx, cy + dy, guest.patronStyle, facingRight = true, isVip = guest.isVip)
        }
    }

    // Table pedestal / legs
    drawRect(
        color = Color(0xFF472919),
        topLeft = Offset(cx - 10f, cy + 4f),
        size = Size(20f, 34f)
    )
    drawOval(
        color = Color(0xFF331B0F),
        topLeft = Offset(cx - 26f, cy + 28f),
        size = Size(52f, 16f)
    )

    // Round wooden tabletop (traditional weathered seafoam-teal or VIP gold-trimmed teak)
    val topColor = if (table.isVipTable) Color(0xFF8C5A2B) else Color(0xFF6B998E)
    val rimColor = if (table.isVipTable) GoldenVip else Color(0xFF3E5E56)

    drawOval(
        color = rimColor,
        topLeft = Offset(cx - 54f, cy - 26f),
        size = Size(108f, 62f)
    )
    drawOval(
        color = topColor,
        topLeft = Offset(cx - 50f, cy - 28f),
        size = Size(100f, 54f)
    )
    drawOval(
        color = Color.White.copy(alpha = 0.16f),
        topLeft = Offset(cx - 42f, cy - 22f),
        size = Size(84f, 40f),
        style = Stroke(width = 1.5f)
    )

    // Traditional aluminum thermos / teapot in center of table
    drawRoundRect(
        color = Color(0xFFCFD8DC),
        topLeft = Offset(cx - 7f, cy - 22f),
        size = Size(14f, 18f),
        cornerRadius = CornerRadius(4f, 4f)
    )
    drawCircle(
        color = Color(0xFF78909C),
        radius = 4.5f,
        center = Offset(cx, cy - 23f)
    )

    // Draw ordered dishes on table
    table.seats.forEachIndexed { idx, guest ->
        if (guest != null && guest.orderDelivered) {
            val dishPos = when (idx) {
                0 -> Offset(cx - 26f, cy - 4f)
                1 -> Offset(cx + 26f, cy - 4f)
                else -> Offset(cx, cy + 10f)
            }
            drawDishOnTable(dishPos, guest.dish)
        }
    }

    // Draw left & right stools + guests
    for (idx in 0 until minOf(2, seatOffsets.size)) {
        val (dx, dy) = seatOffsets[idx]
        drawStool(cx + dx, cy + dy + 12f)
        table.seats.getOrNull(idx)?.let { guest ->
            drawBurmesePatron(
                x = cx + dx,
                y = cy + dy,
                style = guest.patronStyle,
                facingRight = idx == 0,
                isVip = guest.isVip
            )
        }
    }
}

private fun DrawScope.drawStool(x: Float, y: Float) {
    drawOval(
        color = Color.Black.copy(alpha = 0.25f),
        topLeft = Offset(x - 16f, y + 6f),
        size = Size(32f, 14f)
    )
    drawLine(
        color = Color(0xFF5D3A24),
        start = Offset(x - 8f, y),
        end = Offset(x - 10f, y + 14f),
        strokeWidth = 4f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color(0xFF5D3A24),
        start = Offset(x + 8f, y),
        end = Offset(x + 10f, y + 14f),
        strokeWidth = 4f,
        cap = StrokeCap.Round
    )
    drawOval(
        color = Color(0xFFA66E43),
        topLeft = Offset(x - 15f, y - 6f),
        size = Size(30f, 13f)
    )
}

private fun DrawScope.drawBurmesePatron(
    x: Float,
    y: Float,
    style: PatronStyle,
    facingRight: Boolean,
    isVip: Boolean
) {
    val shirtColor = when (style) {
        PatronStyle.YOUNG_MAN -> Color(0xFF5E88B0)
        PatronStyle.WOMAN_PURPLE -> Color(0xFF9C69B0)
        PatronStyle.ELDER_MAN -> Color(0xFFECE2D0)
        PatronStyle.WOMAN_RED -> Color(0xFFE7C27D)
    }
    val longyiColor = when (style) {
        PatronStyle.YOUNG_MAN -> Color(0xFF4B3D36)
        PatronStyle.WOMAN_PURPLE -> Color(0xFF5B3166)
        PatronStyle.ELDER_MAN -> Color(0xFF7B634E)
        PatronStyle.WOMAN_RED -> Color(0xFFB33939)
    }
    val hairColor = if (style == PatronStyle.ELDER_MAN) Color(0xFFDADADA) else Color(0xFF231B18)

    if (isVip) {
        drawCircle(
            color = GoldenVip.copy(alpha = 0.25f),
            radius = 30f,
            center = Offset(x, y - 10f)
        )
    }

    // Longyi (lower body)
    drawRoundRect(
        color = longyiColor,
        topLeft = Offset(x - 13f, y - 4f),
        size = Size(26f, 20f),
        cornerRadius = CornerRadius(6f, 6f)
    )

    // Torso / Eingyi shirt
    drawRoundRect(
        color = shirtColor,
        topLeft = Offset(x - 12f, y - 24f),
        size = Size(24f, 22f),
        cornerRadius = CornerRadius(8f, 8f)
    )

    // Arm reaching toward table
    val armX = if (facingRight) x + 10f else x - 18f
    drawRoundRect(
        color = Color(0xFFD9A077),
        topLeft = Offset(armX, y - 14f),
        size = Size(10f, 6f),
        cornerRadius = CornerRadius(3f, 3f)
    )

    // Head
    drawCircle(
        color = Color(0xFFE0AC82),
        radius = 10f,
        center = Offset(x, y - 34f)
    )

    // Hair
    drawArc(
        color = hairColor,
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = true,
        topLeft = Offset(x - 10.5f, y - 45f),
        size = Size(21f, 16f)
    )
    if (style == PatronStyle.WOMAN_PURPLE || style == PatronStyle.WOMAN_RED) {
        drawCircle(
            color = hairColor,
            radius = 5.5f,
            center = Offset(if (facingRight) x - 8f else x + 8f, y - 39f)
        )
    }
}

private fun DrawScope.drawDishOnTable(pos: Offset, dish: DishType) {
    // Saucer / Plate
    drawOval(
        color = WarmCream,
        topLeft = Offset(pos.x - 12f, pos.y - 7f),
        size = Size(24f, 14f)
    )
    when (dish) {
        DishType.TEA, DishType.COFFEE -> {
            drawCircle(
                color = if (dish == DishType.TEA) Color(0xFFD98A3C) else Color(0xFF4A2C1D),
                radius = 5.5f,
                center = Offset(pos.x, pos.y - 2f)
            )
            drawCircle(
                color = Color.White,
                radius = 6f,
                center = Offset(pos.x, pos.y - 2f),
                style = Stroke(width = 1.6f)
            )
        }
        DishType.VIP_CAKE -> {
            drawRect(
                color = Color(0xFFFFD54F),
                topLeft = Offset(pos.x - 6f, pos.y - 7f),
                size = Size(12f, 8f)
            )
            drawCircle(
                color = Color(0xFFE53935),
                radius = 2.5f,
                center = Offset(pos.x, pos.y - 8f)
            )
        }
        else -> {
            drawOval(
                color = dish.accentColor,
                topLeft = Offset(pos.x - 8f, pos.y - 4f),
                size = Size(16f, 9f)
            )
        }
    }
}

private fun DrawScope.drawWaiter(
    x: Float,
    y: Float,
    carryingDish: DishType?
) {
    // Shadow
    drawOval(
        color = Color.Black.copy(alpha = 0.28f),
        topLeft = Offset(x - 16f, y + 20f),
        size = Size(32f, 12f)
    )
    // Longyi
    drawRoundRect(
        color = Color(0xFF6B5344),
        topLeft = Offset(x - 10f, y - 2f),
        size = Size(20f, 24f),
        cornerRadius = CornerRadius(4f, 4f)
    )
    // White shirt
    drawRoundRect(
        color = Color(0xFFF6F4EE),
        topLeft = Offset(x - 11f, y - 24f),
        size = Size(22f, 22f),
        cornerRadius = CornerRadius(6f, 6f)
    )
    // Raised arm holding silver tray overhead
    drawLine(
        color = Color(0xFFE0AC82),
        start = Offset(x + 8f, y - 20f),
        end = Offset(x + 10f, y - 42f),
        strokeWidth = 4.5f,
        cap = StrokeCap.Round
    )
    // Head
    drawCircle(
        color = Color(0xFFD8A075),
        radius = 9.5f,
        center = Offset(x, y - 34f)
    )
    drawArc(
        color = Color(0xFF1F1916),
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = true,
        topLeft = Offset(x - 9.5f, y - 44f),
        size = Size(19f, 13f)
    )

    // Classic Burmese round silver tray balanced overhead
    val trayPath = Path().apply {
        addOval(
            androidx.compose.ui.geometry.Rect(
                left = x - 20f,
                top = y - 54f,
                right = x + 24f,
                bottom = y - 42f
            )
        )
    }
    drawPath(trayPath, color = Color(0xFFDCE3E8))
    drawPath(trayPath, color = Color(0xFF90A4AE), style = Stroke(width = 2f))

    if (carryingDish != null) {
        drawDishOnTable(Offset(x + 2f, y - 49f), carryingDish)
    }
}
