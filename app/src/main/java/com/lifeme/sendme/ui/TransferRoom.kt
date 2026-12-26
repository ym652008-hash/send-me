package com.lifeme.sendme.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeme.sendme.BrandAccent
import com.lifeme.sendme.BrandPrimary

data class RoomPerson(val name: String, val avatar: ImageBitmap?)

@Composable
fun PersonChip(person: RoomPerson, mine: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(if (mine) BrandPrimary.copy(alpha = 0.15f) else BrandAccent.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            val av = person.avatar
            if (av != null) {
                Image(av, null, modifier = Modifier.size(58.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            } else {
                Text(
                    person.name.take(1).uppercase(),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (mine) BrandPrimary else BrandAccent
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            person.name,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
fun TransferRoom(
    modifier: Modifier = Modifier,
    sending: Boolean,
    active: Boolean,
    progress: Float,
    speedText: String,
    currentName: String,
    done: Boolean,
    summary: String,
    me: RoomPerson,
    peer: RoomPerson
) {
    val transition = rememberInfiniteTransition(label = "flow")
    val flow by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "particles"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 26.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (sending) {
                PersonChip(me, true)
                Spacer(Modifier.weight(1f))
                PersonChip(peer, false)
            } else {
                PersonChip(peer, false)
                Spacer(Modifier.weight(1f))
                PersonChip(me, true)
            }
        }

        Box(modifier = Modifier.fillMaxWidth().height(150.dp)) {
            Canvas(modifier = Modifier.fillMaxWidth().height(150.dp)) {
                val w = size.width
                val h = size.height
                val phoneW = w * 0.17f
                val phoneH = h * 0.56f
                val cy = h * 0.5f
                val leftX = w * 0.09f
                val rightX = w * 0.91f - phoneW
                val myX = if (sending) leftX else rightX
                val otherX = if (sending) rightX else leftX

                val lineY = cy + phoneH / 2 + 16f
                drawLine(
                    color = BrandPrimary.copy(alpha = 0.18f),
                    start = Offset(myX + phoneW / 2, lineY),
                    end = Offset(otherX + phoneW / 2, lineY),
                    strokeWidth = 4f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f))
                )

                fun phone(x: Float, tint: Color, filled: Boolean) {
                    if (filled) {
                        drawRoundRect(
                            color = tint.copy(alpha = 0.12f),
                            topLeft = Offset(x, cy - phoneH / 2),
                            size = Size(phoneW, phoneH),
                            cornerRadius = CornerRadius(phoneW * 0.24f, phoneW * 0.24f)
                        )
                    }
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(x, cy - phoneH / 2),
                        size = Size(phoneW, phoneH),
                        cornerRadius = CornerRadius(phoneW * 0.24f, phoneW * 0.24f),
                        style = Stroke(width = 5f)
                    )
                    drawRoundRect(
                        color = tint.copy(alpha = 0.55f),
                        topLeft = Offset(x + phoneW * 0.34f, cy - phoneH / 2 + phoneH * 0.10f),
                        size = Size(phoneW * 0.32f, phoneH * 0.03f),
                        cornerRadius = CornerRadius(5f, 5f)
                    )
                }

                phone(myX, BrandPrimary, true)
                phone(otherX, BrandAccent, false)

                if (done) {
                    val cx = w / 2
                    drawCircle(BrandAccent.copy(alpha = 0.14f), radius = 34f * pulse, center = Offset(cx, cy))
                    drawCircle(BrandAccent, radius = 24f, center = Offset(cx, cy))
                } else if (active) {
                    val fromX = if (sending) myX + phoneW else myX
                    val toX = if (sending) otherX else otherX + phoneW
                    for (i in 0 until 5) {
                        val t = (flow + i * 0.2f) % 1f
                        val x = fromX + (toX - fromX) * t
                        val y = cy + kotlin.math.sin((t * Math.PI).toDouble()).toFloat() * -18f + (i % 2) * 20f - 10f
                        val alpha = (1f - kotlin.math.abs(t - 0.5f) * 1.1f).coerceIn(0.25f, 1f)
                        drawRoundRect(
                            color = if (i % 2 == 0) BrandPrimary.copy(alpha = alpha) else BrandAccent.copy(alpha = alpha),
                            topLeft = Offset(x - 8f, y - 11f),
                            size = Size(16f, 22f),
                            cornerRadius = CornerRadius(5f, 5f)
                        )
                    }
                }
            }
        }

        Text(
            text = if (done) summary else currentName,
            fontSize = if (done) 19.sp else 14.sp,
            fontWeight = if (done) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)
        )
        if (!done) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${(progress.coerceIn(0f, 1f) * 100).toInt()}%",
                    fontSize = 25.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = BrandPrimary
                )
                Spacer(Modifier.size(12.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(BrandPrimary.copy(alpha = 0.10f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(speedText, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = BrandPrimary)
                }
            }
        }
    }
}
