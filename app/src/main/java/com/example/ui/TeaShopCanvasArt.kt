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
            animation = tween(1900, easing = FastOutSlowInEasing),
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
        animationSpec = tween(durationMillis = 820, easing = FastOutSlowInEasing),
        label = "waiterX"
    )
    val animWaiterY by animateFloatAsState(
        targetValue = waiter.normY,
        animationSpec = tween(durationMillis = 820, easing = FastOutSlowInEasing),
        label = "waiterY"
    )

    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier) {
        val stageW = constraints.maxWidth.toFloat()
        val stageH = constraints.maxHeight.toFloat()
        val s = (stageW / 380f).coerceIn(1.5f, 3.8f)

        // 1. Ambient kettle steam + 8 golden-glowing painted tables, sculpted Burmese patrons & waiter
        Canvas(modifier = Modifier.matchParentSize()) {
            val kettleSpots = listOf(0.16f to 0.25f, 0.30f to 0.22f, 0.44f to 0.19f)
            kettleSpots.forEachIndexed { idx, (kx, ky) ->
                val phase = (steamPhase + idx * 0.33f) % 1f
                val baseX = size.width * kx
                val baseY = size.height * ky
                val drift = sin(phase * 2f * PI.toFloat()) * 4f * s
                drawCircle(
                    color = Color.White.copy(alpha = (1f - phase) * 0.22f),
                    radius = (5f + phase * 8f) * s,
                    center = Offset(baseX + drift, baseY - phase * 22f * s)
                )
            }

            // Sort tables back-to-front so front rows cleanly overlap behind rows if close
            tables.sortedBy { it.normY }.forEach { table ->
                val cx = size.width * table.normX
                val cy = size.height * table.normY
                drawShopTableAndGuests(
                    table = table,
                    cx = cx,
                    cy = cy,
                    s = s,
                    glowPulse = pulse
                )
            }

            val wx = size.width * animWaiterX
            val wy = size.height * animWaiterY
            val walkBob = if (waiter.targetTableId != null) sin(steamPhase * 6f * PI.toFloat()) * 1.6f * s else 0f
            drawWaiter(
                x = wx,
                y = wy + walkBob,
                s = s,
                carryingDish = waiter.carryingDish
            )
        }

        // 2. TikTok-style circular profile avatars + VIP golden crown + crisp white speech/order pill
        tables.forEach { table ->
            val seatOffsets = getSeatOffsets(s)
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
                            val maxX = (stageW.roundToInt() - placeable.width - 6).coerceAtLeast(6)
                            val targetX = (px - placeable.width / 2).coerceIn(6, maxX)
                            val targetY = (py - (40f * s).roundToInt() - placeable.height).coerceAtLeast(8)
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
            val bubbleOffsetX = with(density) { 46.dp.toPx() }.roundToInt()
            Box(
                modifier = Modifier
                    .offset { IntOffset(wx - bubbleOffsetX, wy - (62f * s).roundToInt()) }
                    .shadow(4.dp, RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp))
                    .background(WarmCream)
                    .border(1.4.dp, MilkTeaAmber, RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = bubble,
                    style = MaterialTheme.typography.labelSmall,
                    color = EspressoDark,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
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
                        if (reaction.isVip) GoldenVip.copy(alpha = 0.92f)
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
        // White speech pill above avatar like reference screenshot ("ကော်ဖီ")
        val pillText = if (!customer.orderDelivered) {
            "${customer.dish.emoji} ${customer.dish.burmeseName}"
        } else {
            customer.speechText ?: customer.dish.burmeseName
        }
        Box(
            modifier = Modifier
                .padding(bottom = 2.dp)
                .shadow(4.dp, RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .background(if (customer.isVip) Color(0xFFFFF4CC) else Color(0xF5FFFDF8))
                .border(
                    width = 1.dp,
                    color = if (customer.isVip) GoldenVip else Color(0x448D5B4C),
                    shape = RoundedCornerShape(10.dp)
                )
                .padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
            Text(
                text = pillText,
                color = EspressoDark,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(contentAlignment = Alignment.TopCenter) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(top = if (customer.isVip) 8.dp else 0.dp)
                    .size(32.dp)
                    .shadow(5.dp, CircleShape)
                    .clip(CircleShape)
                    .background(customer.avatarColor)
                    .border(
                        width = if (customer.isVip || isVipTable) 2.2.dp else 1.8.dp,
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
            if (customer.isVip) {
                Text(
                    text = "👑",
                    fontSize = 15.sp,
                    modifier = Modifier.offset(y = (-2).dp)
                )
            }
        }

        Text(
            text = customer.viewerName,
            color = if (customer.isVip) GoldenVip else WarmCream,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(top = 1.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xB8160B06))
                .padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}

private fun getSeatOffsets(s: Float): List<Pair<Float, Float>> {
    return listOf((-49f * s) to (2f * s), (49f * s) to (2f * s))
}

private fun DrawScope.drawShopTableAndGuests(
    table: ShopTable,
    cx: Float,
    cy: Float,
    s: Float,
    glowPulse: Float
) {
    val hasGuests = table.seats.any { it != null }

    // Warm golden ambient floor aura around active/VIP tables (matches reference screenshots!)
    if (table.isVipTable || hasGuests) {
        val alphaBoost = if (table.isVipTable) 0.48f else 0.30f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFD54F).copy(alpha = alphaBoost + glowPulse * 0.12f),
                    Color(0xFFFFB300).copy(alpha = alphaBoost * 0.45f),
                    Color.Transparent
                ),
                center = Offset(cx, cy + 4f * s),
                radius = 74f * s
            ),
            radius = 74f * s,
            center = Offset(cx, cy + 4f * s)
        )
    }

    // Soft cast shadow under table
    drawOval(
        color = Color.Black.copy(alpha = 0.34f),
        topLeft = Offset(cx - 34f * s, cy - 4f * s),
        size = Size(68f * s, 36f * s)
    )

    // Table pedestal + cross base legs (matching screenshot dark wood legs)
    drawRect(
        color = Color(0xFF4B2B18),
        topLeft = Offset(cx - 6f * s, cy + 5f * s),
        size = Size(12f * s, 21f * s)
    )
    drawLine(
        color = Color(0xFF3E2212),
        start = Offset(cx - 21f * s, cy + 16f * s),
        end = Offset(cx - 23f * s, cy + 31f * s),
        strokeWidth = 4.2f * s,
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color(0xFF3E2212),
        start = Offset(cx + 21f * s, cy + 16f * s),
        end = Offset(cx + 23f * s, cy + 31f * s),
        strokeWidth = 4.2f * s,
        cap = StrokeCap.Round
    )
    drawOval(
        color = Color(0xFF2F190C),
        topLeft = Offset(cx - 17f * s, cy + 21f * s),
        size = Size(34f * s, 10f * s)
    )

    // 3D Round wooden tabletop (weathered seafoam-teal or warm VIP gold-rimmed wood)
    val rimColor = if (table.isVipTable) Color(0xFFD49A2A) else Color(0xFF476961)
    val topBrush = if (table.isVipTable) {
        Brush.radialGradient(
            colors = listOf(Color(0xFFA86F38), Color(0xFF7D4B21)),
            center = Offset(cx - 8f * s, cy - 6f * s),
            radius = 38f * s
        )
    } else {
        Brush.radialGradient(
            colors = listOf(Color(0xFF8AB5AA), Color(0xFF5D897E)),
            center = Offset(cx - 8f * s, cy - 6f * s),
            radius = 38f * s
        )
    }

    drawOval(
        color = rimColor,
        topLeft = Offset(cx - 35f * s, cy - 15f * s),
        size = Size(70f * s, 39f * s)
    )
    drawOval(
        brush = topBrush,
        topLeft = Offset(cx - 33f * s, cy - 17f * s),
        size = Size(66f * s, 35f * s)
    )
    drawOval(
        color = Color.White.copy(alpha = 0.22f),
        topLeft = Offset(cx - 28f * s, cy - 13.5f * s),
        size = Size(56f * s, 27f * s),
        style = Stroke(width = 1.1f * s)
    )

    // Traditional aluminum thermos in center of table (with highlight & dark handle)
    drawRoundRect(
        color = Color(0xFF607D8B),
        topLeft = Offset(cx + 3f * s, cy - 23f * s),
        size = Size(4.5f * s, 10f * s),
        cornerRadius = CornerRadius(2f * s, 2f * s),
        style = Stroke(width = 1.5f * s)
    )
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFF90A4AE), Color(0xFFECEFF1), Color(0xFF78909C)),
            startX = cx - 5f * s,
            endX = cx + 5f * s
        ),
        topLeft = Offset(cx - 4.8f * s, cy - 26f * s),
        size = Size(9.6f * s, 16f * s),
        cornerRadius = CornerRadius(2.5f * s, 2.5f * s)
    )
    drawRoundRect(
        color = Color(0xFF546E7A),
        topLeft = Offset(cx - 3.6f * s, cy - 28.5f * s),
        size = Size(7.2f * s, 3.5f * s),
        cornerRadius = CornerRadius(1.5f * s, 1.5f * s)
    )

    // Draw plates & ordered dishes on the table (matching full abundant tabletops in screenshots)
    table.seats.forEachIndexed { idx, guest ->
        if (guest != null) {
            val dishPos = if (idx == 0) Offset(cx - 17f * s, cy - 2f * s) else Offset(cx + 17f * s, cy - 2f * s)
            if (guest.orderDelivered) {
                drawDishOnTable(dishPos, s, guest.dish)
                // Add small companion saucer/teacup near center
                drawDishOnTable(Offset(cx + (if (idx == 0) -6f else 6f) * s, cy + 7f * s), s * 0.72f, DishType.TEA)
            } else {
                // Waiting saucer while waiter walks over
                drawOval(
                    color = WarmCream.copy(alpha = 0.7f),
                    topLeft = Offset(dishPos.x - 6f * s, dishPos.y - 3.5f * s),
                    size = Size(12f * s, 7f * s)
                )
            }
        }
    }

    // Draw left & right wooden stools + sculpted Burmese patrons
    val seatOffsets = getSeatOffsets(s)
    for (idx in 0 until minOf(2, seatOffsets.size)) {
        val (dx, dy) = seatOffsets[idx]
        drawStool(cx + dx, cy + dy + 13f * s, s)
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
        topLeft = Offset(x - 12f * s, y + 7f * s),
        size = Size(24f * s, 10f * s)
    )
    // Four wooden stool legs + cross rung
    drawLine(
        color = Color(0xFF5D3A24),
        start = Offset(x - 7.5f * s, y),
        end = Offset(x - 9.5f * s, y + 13f * s),
        strokeWidth = 3f * s,
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color(0xFF5D3A24),
        start = Offset(x + 7.5f * s, y),
        end = Offset(x + 9.5f * s, y + 13f * s),
        strokeWidth = 3f * s,
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color(0xFF4A2D1B),
        start = Offset(x - 8.5f * s, y + 7.5f * s),
        end = Offset(x + 8.5f * s, y + 7.5f * s),
        strokeWidth = 2f * s,
        cap = StrokeCap.Round
    )
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(Color(0xFFB97E50), Color(0xFF8C5832))),
        topLeft = Offset(x - 12f * s, y - 4f * s),
        size = Size(24f * s, 8.5f * s),
        cornerRadius = CornerRadius(3f * s, 3f * s)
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
    val dir = if (facingRight) 1f else -1f
    val shirtHighlight = when (style) {
        PatronStyle.YOUNG_MAN -> Color(0xFF8AB0D2)
        PatronStyle.WOMAN_PURPLE -> Color(0xFFC396D4)
        PatronStyle.ELDER_MAN -> Color(0xFFF6EFE3)
        PatronStyle.WOMAN_RED -> Color(0xFFF2D69A)
    }
    val shirtShadow = when (style) {
        PatronStyle.YOUNG_MAN -> Color(0xFF5A7FA3)
        PatronStyle.WOMAN_PURPLE -> Color(0xFF9362A6)
        PatronStyle.ELDER_MAN -> Color(0xFFD5C8B4)
        PatronStyle.WOMAN_RED -> Color(0xFFCFA764)
    }
    val longyiTop = when (style) {
        PatronStyle.YOUNG_MAN -> Color(0xFF564B45)
        PatronStyle.WOMAN_PURPLE -> Color(0xFF7B4A8B)
        PatronStyle.ELDER_MAN -> Color(0xFF8C7158)
        PatronStyle.WOMAN_RED -> Color(0xFFC43D37)
    }
    val longyiBottom = when (style) {
        PatronStyle.YOUNG_MAN -> Color(0xFF342C28)
        PatronStyle.WOMAN_PURPLE -> Color(0xFF4D2859)
        PatronStyle.ELDER_MAN -> Color(0xFF614C39)
        PatronStyle.WOMAN_RED -> Color(0xFF8F221E)
    }
    val skinLight = Color(0xFFE5B389)
    val skinShade = Color(0xFFC68A60)
    val hairColor = if (style == PatronStyle.ELDER_MAN) Color(0xFFD6D8DC) else Color(0xFF221A17)

    if (isVip) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(GoldenVip.copy(alpha = 0.42f), Color.Transparent),
                center = Offset(x, y - 12f * s),
                radius = 30f * s
            ),
            radius = 30f * s,
            center = Offset(x, y - 12f * s)
        )
    }

    // Feet / sandals beneath stool
    drawOval(
        color = Color(0xFFC58C64),
        topLeft = Offset(x + dir * 8f * s - 5f * s, y + 17f * s),
        size = Size(10f * s, 5f * s)
    )
    drawOval(
        color = Color(0xFF3E2723),
        topLeft = Offset(x + dir * 8f * s - 5.5f * s, y + 19.5f * s),
        size = Size(11f * s, 4f * s)
    )

    // Lower draped Longyi over knees toward table (curved silhouette matching seated pose)
    val longyiPath = Path().apply {
        moveTo(x - dir * 11f * s, y - 3f * s)
        lineTo(x + dir * 12f * s, y - 2f * s)
        quadraticTo(x + dir * 18f * s, y + 4f * s, x + dir * 13f * s, y + 18f * s)
        lineTo(x + dir * 3f * s, y + 18f * s)
        lineTo(x - dir * 2f * s, y + 9f * s)
        lineTo(x - dir * 11f * s, y + 9f * s)
        close()
    }
    drawPath(
        path = longyiPath,
        brush = Brush.verticalGradient(
            colors = listOf(longyiTop, longyiBottom),
            startY = y - 3f * s,
            endY = y + 19f * s
        )
    )
    // Subtle longyi drape fold line
    drawLine(
        color = Color.Black.copy(alpha = 0.18f),
        start = Offset(x + dir * 3f * s, y + 1f * s),
        end = Offset(x + dir * 11f * s, y + 15f * s),
        strokeWidth = 1.4f * s
    )

    // Back arm subtle silhouette
    drawRoundRect(
        color = shirtShadow,
        topLeft = Offset(x - dir * 12f * s - 3f * s, y - 21f * s),
        size = Size(8f * s, 16f * s),
        cornerRadius = CornerRadius(4f * s, 4f * s)
    )

    // Torso / shirt sculpted shoulders
    val torsoPath = Path().apply {
        moveTo(x - 10f * s, y - 2f * s)
        lineTo(x - 11f * s, y - 19f * s)
        quadraticTo(x - 9f * s, y - 26f * s, x, y - 26f * s)
        quadraticTo(x + 9f * s, y - 26f * s, x + 11f * s, y - 19f * s)
        lineTo(x + 10f * s, y - 2f * s)
        close()
    }
    drawPath(
        path = torsoPath,
        brush = Brush.horizontalGradient(
            colors = if (facingRight) listOf(shirtShadow, shirtHighlight) else listOf(shirtHighlight, shirtShadow),
            startX = x - 11f * s,
            endX = x + 11f * s
        )
    )

    // Collar detail
    drawLine(
        color = Color.Black.copy(alpha = 0.16f),
        start = Offset(x - 3f * s, y - 25f * s),
        end = Offset(x + dir * 3f * s, y - 19f * s),
        strokeWidth = 1.3f * s
    )

    // Bent arm reaching naturally toward teacup/table
    drawLine(
        color = shirtHighlight,
        start = Offset(x + dir * 5f * s, y - 20f * s),
        end = Offset(x + dir * 10f * s, y - 11f * s),
        strokeWidth = 6.5f * s,
        cap = StrokeCap.Round
    )
    drawLine(
        color = skinLight,
        start = Offset(x + dir * 10f * s, y - 11f * s),
        end = Offset(x + dir * 19f * s, y - 13f * s),
        strokeWidth = 4.6f * s,
        cap = StrokeCap.Round
    )

    // Neck
    drawRect(
        color = skinShade,
        topLeft = Offset(x - 3.2f * s, y - 29f * s),
        size = Size(6.4f * s, 5f * s)
    )

    // Head with soft shading
    val headCy = y - 35.5f * s
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(skinLight, skinShade),
            center = Offset(x + dir * 2.5f * s, headCy - 1.5f * s),
            radius = 10.5f * s
        ),
        radius = 9.2f * s,
        center = Offset(x, headCy)
    )

    // Facial features (eyes & gentle smile facing the table)
    drawCircle(
        color = Color(0xFF2B1C14),
        radius = 1.15f * s,
        center = Offset(x + dir * 4.5f * s, headCy - 0.5f * s)
    )
    drawArc(
        color = Color(0xFF7A442E),
        startAngle = 20f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = Offset(x + dir * 3f * s - 2f * s, headCy + 2.2f * s),
        size = Size(4.5f * s, 2.5f * s),
        style = Stroke(width = 1.1f * s, cap = StrokeCap.Round)
    )

    // Hair & Traditional Burmese Women's Hair Bun (ဆံထုံး)
    drawArc(
        color = hairColor,
        startAngle = 175f,
        sweepAngle = 190f,
        useCenter = true,
        topLeft = Offset(x - 9.8f * s, headCy - 10.2f * s),
        size = Size(19.6f * s, 14f * s)
    )
    if (style == PatronStyle.WOMAN_PURPLE || style == PatronStyle.WOMAN_RED) {
        drawCircle(
            color = hairColor,
            radius = 5.2f * s,
            center = Offset(x - dir * 7.8f * s, headCy - 4.5f * s)
        )
        // Small white flower/clip accent in Burmese hair bun
        drawCircle(
            color = Color(0xFFFFF8E1),
            radius = 1.7f * s,
            center = Offset(x - dir * 6f * s, headCy - 6f * s)
        )
    }
}

private fun DrawScope.drawDishOnTable(pos: Offset, s: Float, dish: DishType) {
    // Cast plate shadow
    drawOval(
        color = Color.Black.copy(alpha = 0.20f),
        topLeft = Offset(pos.x - 9.5f * s, pos.y - 4.5f * s),
        size = Size(19f * s, 11.5f * s)
    )
    // Porcelain plate
    drawOval(
        color = WarmCream,
        topLeft = Offset(pos.x - 9.5f * s, pos.y - 5.8f * s),
        size = Size(19f * s, 11.5f * s)
    )
    when (dish) {
        DishType.TEA, DishType.COFFEE -> {
            drawCircle(
                color = if (dish == DishType.TEA) Color(0xFFD98A3C) else Color(0xFF4A2C1D),
                radius = 4.4f * s,
                center = Offset(pos.x, pos.y - 1.5f * s)
            )
            drawCircle(
                color = Color.White,
                radius = 4.9f * s,
                center = Offset(pos.x, pos.y - 1.5f * s),
                style = Stroke(width = 1.3f * s)
            )
        }
        DishType.VIP_CAKE -> {
            drawRoundRect(
                color = Color(0xFFFFD54F),
                topLeft = Offset(pos.x - 5.2f * s, pos.y - 6.2f * s),
                size = Size(10.4f * s, 7f * s),
                cornerRadius = CornerRadius(2f * s, 2f * s)
            )
            drawCircle(
                color = Color(0xFFE53935),
                radius = 2.2f * s,
                center = Offset(pos.x, pos.y - 7.2f * s)
            )
        }
        else -> {
            drawOval(
                color = dish.accentColor,
                topLeft = Offset(pos.x - 6.8f * s, pos.y - 3.6f * s),
                size = Size(13.6f * s, 7.5f * s)
            )
            drawCircle(
                color = Color(0xFF66BB6A),
                radius = 2f * s,
                center = Offset(pos.x + 2.5f * s, pos.y - 1.2f * s)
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
        topLeft = Offset(x - 15f * s, y + 21f * s),
        size = Size(30f * s, 11f * s)
    )
    // Ankles/slippers
    drawOval(
        color = Color(0xFF4E342E),
        topLeft = Offset(x - 8f * s, y + 21f * s),
        size = Size(7f * s, 4f * s)
    )
    drawOval(
        color = Color(0xFF4E342E),
        topLeft = Offset(x + 2f * s, y + 21f * s),
        size = Size(7f * s, 4f * s)
    )
    // Draped traditional grey-brown Longyi
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(Color(0xFF816859), Color(0xFF564236))),
        topLeft = Offset(x - 10f * s, y - 3f * s),
        size = Size(20f * s, 26f * s),
        cornerRadius = CornerRadius(4f * s, 4f * s)
    )
    // Crisp white waiter shirt
    drawRoundRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFFE6E2D8), Color(0xFFFFFFFF))),
        topLeft = Offset(x - 11.5f * s, y - 25f * s),
        size = Size(23f * s, 23f * s),
        cornerRadius = CornerRadius(6f * s, 6f * s)
    )
    // Left arm at side
    drawLine(
        color = Color(0xFFD8A075),
        start = Offset(x - 11f * s, y - 21f * s),
        end = Offset(x - 14f * s, y - 7f * s),
        strokeWidth = 4f * s,
        cap = StrokeCap.Round
    )
    // Raised arm balancing silver tray overhead
    drawLine(
        color = Color(0xFFE0AC82),
        start = Offset(x + 8f * s, y - 20f * s),
        end = Offset(x + 10f * s, y - 43f * s),
        strokeWidth = 4.2f * s,
        cap = StrokeCap.Round
    )
    // Head
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFE5B389), Color(0xFFC68A60)),
            center = Offset(x + 2f * s, y - 36f * s),
            radius = 10f * s
        ),
        radius = 9.5f * s,
        center = Offset(x, y - 35f * s)
    )
    drawCircle(color = Color(0xFF2B1C14), radius = 1f * s, center = Offset(x - 3f * s, y - 35.5f * s))
    drawCircle(color = Color(0xFF2B1C14), radius = 1f * s, center = Offset(x + 3f * s, y - 35.5f * s))
    drawArc(
        color = Color(0xFF1F1916),
        startAngle = 175f,
        sweepAngle = 190f,
        useCenter = true,
        topLeft = Offset(x - 9.8f * s, y - 45f * s),
        size = Size(19.6f * s, 13f * s)
    )

    // Classic Burmese round silver aluminum tray balanced overhead
    val trayPath = Path().apply {
        addOval(
            Rect(
                left = x - 21f * s,
                top = y - 55f * s,
                right = x + 25f * s,
                bottom = y - 43f * s
            )
        )
    }
    drawPath(
        trayPath,
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFFB0BEC5), Color(0xFFF5F7F8), Color(0xFF90A4AE)),
            startX = x - 21f * s,
            endX = x + 25f * s
        )
    )
    drawPath(trayPath, color = Color(0xFF607D8B), style = Stroke(width = 1.6f * s))

    if (carryingDish != null) {
        drawDishOnTable(Offset(x + 2f * s, y - 50f * s), s, carryingDish)
    }
}
