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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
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
import com.example.ui.theme.EspressoDark
import com.example.ui.theme.GoldenVip
import com.example.ui.theme.MilkTeaAmber
import com.example.ui.theme.WarmCream
import kotlin.math.PI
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

    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier) {
        val stageW = constraints.maxWidth.toFloat()
        val stageH = constraints.maxHeight.toFloat()
        // Scale proportionally to stage width (~2.7-3.0 on 1080p phones) so tables, guests & waiter match reference size
        val s = (stageW / 380f).coerceIn(1.5f, 3.8f)

        // 1. Ambient kettle steam + scaled tables, Burmese patrons, food plates, and silver-tray waiter
        Canvas(modifier = Modifier.matchParentSize()) {
            val kettleSpots = listOf(0.16f to 0.25f, 0.30f to 0.22f, 0.44f to 0.19f)
            kettleSpots.forEachIndexed { idx, (kx, ky) ->
                val phase = (steamPhase + idx * 0.33f) % 1f
                val baseX = size.width * kx
                val baseY = size.height * ky
                val drift = sin(phase * 2f * PI.toFloat()) * 4f * s
                drawCircle(
                    color = Color.White.copy(alpha = (1f - phase) * 0.24f),
                    radius = (5f + phase * 8f) * s,
                    center = Offset(baseX + drift, baseY - phase * 22f * s)
                )
            }

            tables.forEach { table ->
                val cx = size.width * table.normX
                val cy = size.height * table.normY
                drawShopTableAndGuests(
                    table = table,
                    cx = cx,
                    cy = cy,
                    s = s,
                    vipGlowPulse = pulse
                )
            }

            val wx = size.width * animWaiterX
            val wy = size.height * animWaiterY
            val walkBob = if (waiter.targetTableId != null) sin(steamPhase * 6f * PI.toFloat()) * 1.5f * s else 0f
            drawWaiter(
                x = wx,
                y = wy + walkBob,
                s = s,
                carryingDish = waiter.carryingDish
            )
        }

        // 2. Crisp Avatar Badges & Readable Burmese Name/Order Pills centered above each seated patron
        tables.forEach { table ->
            val seatOffsets = getSeatOffsets(table.maxSeats, s)
            table.seats.forEachIndexed { idx, customer ->
                if (customer != null && idx < seatOffsets.size) {
                    val (dx, dy) = seatOffsets[idx]
                    val px = (stageW * table.normX + dx).roundToInt()
                    val py = (stageH * table.normY + dy).roundToInt()
                    SeatedViewerOverlay(
                        customer = customer,
                        isVipTable = table.isVipTable,
                        modifier = Modifier.layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                            val maxX = (stageW.roundToInt() - placeable.width - 8).coerceAtLeast(8)
                            val targetX = (px - placeable.width / 2).coerceIn(8, maxX)
                            val targetY = (py - (44f * s).roundToInt() - placeable.height).coerceAtLeast(8)
                            layout(0, 0) {
                                placeable.placeRelative(targetX, targetY)
                            }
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
            val bubbleOffsetX = with(density) { 42.dp.toPx() }.roundToInt()
            Box(
                modifier = Modifier
                    .offset { IntOffset(wx - bubbleOffsetX, wy - (62f * s).roundToInt()) }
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
                    .offset { IntOffset(rx - (16f * s).roundToInt(), ry) }
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (reaction.isVip) GoldenVip.copy(alpha = 0.90f)
                        else Color.Black.copy(alpha = 0.48f)
                    )
                    .padding(horizontal = 7.dp, vertical = 2.dp)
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
                fontSize = 15.sp,
                modifier = Modifier.offset(y = 3.dp)
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .shadow(4.dp, CircleShape)
                .clip(CircleShape)
                .background(customer.avatarColor)
                .border(
                    width = if (customer.isVip || isVipTable) 2.2.dp else 1.6.dp,
                    color = if (customer.isVip || isVipTable) GoldenVip else WarmCream,
                    shape = CircleShape
                )
        ) {
            Text(
                text = customer.viewerName.take(1).uppercase(),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(top = 2.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (customer.isVip) Color(0xD83B2308) else Color(0xC8180D08)
                )
                .border(
                    width = 0.9.dp,
                    color = if (customer.isVip) GoldenVip.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.25f),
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

private fun getSeatOffsets(maxSeats: Int, s: Float): List<Pair<Float, Float>> {
    return if (maxSeats == 2) {
        listOf((-56f * s) to (4f * s), (56f * s) to (4f * s))
    } else {
        listOf((-60f * s) to (8f * s), (60f * s) to (8f * s), 0f to (-32f * s))
    }
}

private fun DrawScope.drawShopTableAndGuests(
    table: ShopTable,
    cx: Float,
    cy: Float,
    s: Float,
    vipGlowPulse: Float
) {
    // VIP golden floor aura
    if (table.isVipTable) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GoldenVip.copy(alpha = 0.38f + vipGlowPulse * 0.16f),
                    GoldenVip.copy(alpha = 0.10f),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = 78f * s
            ),
            radius = 78f * s,
            center = Offset(cx, cy)
        )
    }

    // Table shadow
    drawOval(
        color = Color.Black.copy(alpha = 0.34f),
        topLeft = Offset(cx - 42f * s, cy - 12f * s),
        size = Size(84f * s, 48f * s)
    )

    // Draw back seat first if 3-seat table (depth sorting)
    val seatOffsets = getSeatOffsets(table.maxSeats, s)
    if (table.maxSeats == 3) {
        val (dx, dy) = seatOffsets[2]
        drawStool(cx + dx, cy + dy + 10f * s, s)
        table.seats.getOrNull(2)?.let { guest ->
            drawBurmesePatron(cx + dx, cy + dy, s, guest.patronStyle, facingRight = true, isVip = guest.isVip)
        }
    }

    // Table pedestal / legs
    drawRect(
        color = Color(0xFF472919),
        topLeft = Offset(cx - 8f * s, cy + 4f * s),
        size = Size(16f * s, 26f * s)
    )
    drawOval(
        color = Color(0xFF331B0F),
        topLeft = Offset(cx - 20f * s, cy + 22f * s),
        size = Size(40f * s, 13f * s)
    )

    // Round wooden tabletop (traditional weathered seafoam-teal or VIP gold-trimmed teak)
    val topColor = if (table.isVipTable) Color(0xFF8C5A2B) else Color(0xFF6B998E)
    val rimColor = if (table.isVipTable) GoldenVip else Color(0xFF3E5E56)

    drawOval(
        color = rimColor,
        topLeft = Offset(cx - 40f * s, cy - 20f * s),
        size = Size(80f * s, 46f * s)
    )
    drawOval(
        color = topColor,
        topLeft = Offset(cx - 37f * s, cy - 22f * s),
        size = Size(74f * s, 40f * s)
    )
    drawOval(
        color = Color.White.copy(alpha = 0.18f),
        topLeft = Offset(cx - 31f * s, cy - 17f * s),
        size = Size(62f * s, 30f * s),
        style = Stroke(width = 1.2f * s)
    )

    // Traditional aluminum thermos / teapot in center of table
    drawRoundRect(
        color = Color(0xFFCFD8DC),
        topLeft = Offset(cx - 5.5f * s, cy - 18f * s),
        size = Size(11f * s, 15f * s),
        cornerRadius = CornerRadius(3f * s, 3f * s)
    )
    drawCircle(
        color = Color(0xFF78909C),
        radius = 3.5f * s,
        center = Offset(cx, cy - 19f * s)
    )

    // Draw ordered dishes on table
    table.seats.forEachIndexed { idx, guest ->
        if (guest != null && guest.orderDelivered) {
            val dishPos = when (idx) {
                0 -> Offset(cx - 20f * s, cy - 3f * s)
                1 -> Offset(cx + 20f * s, cy - 3f * s)
                else -> Offset(cx, cy + 8f * s)
            }
            drawDishOnTable(dishPos, s, guest.dish)
        }
    }

    // Draw left & right stools + guests
    for (idx in 0 until minOf(2, seatOffsets.size)) {
        val (dx, dy) = seatOffsets[idx]
        drawStool(cx + dx, cy + dy + 11f * s, s)
        table.seats.getOrNull(idx)?.let { guest ->
            drawBurmesePatron(
                x = cx + dx,
                y = cy + dy,
                s = s,
                style = guest.patronStyle,
                facingRight = idx == 0,
                isVip = guest.isVip
            )
        }
    }
}

private fun DrawScope.drawStool(x: Float, y: Float, s: Float) {
    drawOval(
        color = Color.Black.copy(alpha = 0.28f),
        topLeft = Offset(x - 13f * s, y + 6f * s),
        size = Size(26f * s, 11f * s)
    )
    drawLine(
        color = Color(0xFF5D3A24),
        start = Offset(x - 7f * s, y),
        end = Offset(x - 9f * s, y + 12f * s),
        strokeWidth = 3.2f * s,
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color(0xFF5D3A24),
        start = Offset(x + 7f * s, y),
        end = Offset(x + 9f * s, y + 12f * s),
        strokeWidth = 3.2f * s,
        cap = StrokeCap.Round
    )
    drawOval(
        color = Color(0xFFA66E43),
        topLeft = Offset(x - 13f * s, y - 5f * s),
        size = Size(26f * s, 11f * s)
    )
}

private fun DrawScope.drawBurmesePatron(
    x: Float,
    y: Float,
    s: Float,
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
            color = GoldenVip.copy(alpha = 0.28f),
            radius = 28f * s,
            center = Offset(x, y - 10f * s)
        )
    }

    // Longyi (lower body)
    drawRoundRect(
        color = longyiColor,
        topLeft = Offset(x - 13f * s, y - 4f * s),
        size = Size(26f * s, 21f * s),
        cornerRadius = CornerRadius(6f * s, 6f * s)
    )

    // Torso / Eingyi shirt
    drawRoundRect(
        color = shirtColor,
        topLeft = Offset(x - 12f * s, y - 24f * s),
        size = Size(24f * s, 22f * s),
        cornerRadius = CornerRadius(8f * s, 8f * s)
    )

    // Arm reaching toward table
    val armX = if (facingRight) x + 9f * s else x - 18f * s
    drawRoundRect(
        color = Color(0xFFD9A077),
        topLeft = Offset(armX, y - 14f * s),
        size = Size(10f * s, 6f * s),
        cornerRadius = CornerRadius(3f * s, 3f * s)
    )

    // Head
    drawCircle(
        color = Color(0xFFE0AC82),
        radius = 10f * s,
        center = Offset(x, y - 34f * s)
    )

    // Hair
    drawArc(
        color = hairColor,
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = true,
        topLeft = Offset(x - 10.5f * s, y - 45f * s),
        size = Size(21f * s, 16f * s)
    )
    if (style == PatronStyle.WOMAN_PURPLE || style == PatronStyle.WOMAN_RED) {
        drawCircle(
            color = hairColor,
            radius = 5.5f * s,
            center = Offset(if (facingRight) x - 8f * s else x + 8f * s, y - 39f * s)
        )
    }
}

private fun DrawScope.drawDishOnTable(pos: Offset, s: Float, dish: DishType) {
    drawOval(
        color = WarmCream,
        topLeft = Offset(pos.x - 10f * s, pos.y - 6f * s),
        size = Size(20f * s, 12f * s)
    )
    when (dish) {
        DishType.TEA, DishType.COFFEE -> {
            drawCircle(
                color = if (dish == DishType.TEA) Color(0xFFD98A3C) else Color(0xFF4A2C1D),
                radius = 4.6f * s,
                center = Offset(pos.x, pos.y - 1.5f * s)
            )
            drawCircle(
                color = Color.White,
                radius = 5f * s,
                center = Offset(pos.x, pos.y - 1.5f * s),
                style = Stroke(width = 1.3f * s)
            )
        }
        DishType.VIP_CAKE -> {
            drawRect(
                color = Color(0xFFFFD54F),
                topLeft = Offset(pos.x - 5f * s, pos.y - 6f * s),
                size = Size(10f * s, 7f * s)
            )
            drawCircle(
                color = Color(0xFFE53935),
                radius = 2.2f * s,
                center = Offset(pos.x, pos.y - 7f * s)
            )
        }
        else -> {
            drawOval(
                color = dish.accentColor,
                topLeft = Offset(pos.x - 6.8f * s, pos.y - 3.5f * s),
                size = Size(13.6f * s, 7.6f * s)
            )
        }
    }
}

private fun DrawScope.drawWaiter(
    x: Float,
    y: Float,
    s: Float,
    carryingDish: DishType?
) {
    // Shadow
    drawOval(
        color = Color.Black.copy(alpha = 0.30f),
        topLeft = Offset(x - 16f * s, y + 21f * s),
        size = Size(32f * s, 12f * s)
    )
    // Longyi
    drawRoundRect(
        color = Color(0xFF6B5344),
        topLeft = Offset(x - 11f * s, y - 2f * s),
        size = Size(22f * s, 25f * s),
        cornerRadius = CornerRadius(4f * s, 4f * s)
    )
    // White shirt
    drawRoundRect(
        color = Color(0xFFF6F4EE),
        topLeft = Offset(x - 12f * s, y - 25f * s),
        size = Size(24f * s, 23f * s),
        cornerRadius = CornerRadius(6f * s, 6f * s)
    )
    // Raised arm holding silver tray overhead
    drawLine(
        color = Color(0xFFE0AC82),
        start = Offset(x + 8f * s, y - 20f * s),
        end = Offset(x + 10f * s, y - 43f * s),
        strokeWidth = 4.2f * s,
        cap = StrokeCap.Round
    )
    // Head
    drawCircle(
        color = Color(0xFFD8A075),
        radius = 10f * s,
        center = Offset(x, y - 35f * s)
    )
    drawArc(
        color = Color(0xFF1F1916),
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = true,
        topLeft = Offset(x - 10f * s, y - 45f * s),
        size = Size(20f * s, 14f * s)
    )

    // Classic Burmese round silver tray balanced overhead
    val trayPath = Path().apply {
        addOval(
            Rect(
                left = x - 20f * s,
                top = y - 55f * s,
                right = x + 24f * s,
                bottom = y - 43f * s
            )
        )
    }
    drawPath(trayPath, color = Color(0xFFDCE3E8))
    drawPath(trayPath, color = Color(0xFF90A4AE), style = Stroke(width = 1.8f * s))

    if (carryingDish != null) {
        drawDishOnTable(Offset(x + 2f * s, y - 50f * s), s, carryingDish)
    }
}
