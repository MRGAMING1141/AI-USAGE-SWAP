package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.model.ConnectionStatus
import com.example.domain.model.ProviderType
import com.example.ui.theme.LocalExtendedColors

@Composable
fun SwitchEmblemCanvas(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
) {
    val extended = LocalExtendedColors.current
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val bgTop = Color(0xFF111620)
    val bgBottom = Color(0xFF1D2737)
    val geminiColor = extended.geminiAccent
    val claudeColor = extended.claudeAccent

    Canvas(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
    ) {
        val w = this.size.width
        val h = this.size.height

        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(bgTop, bgBottom),
                start = Offset.Zero,
                end = Offset(w, h),
            ),
            cornerRadius = CornerRadius(w * 0.28f, h * 0.28f),
        )

        // Subtle architectural border highlight
        drawRoundRect(
            color = surfaceColor.copy(alpha = 0.22f),
            style = Stroke(width = w * 0.025f),
            cornerRadius = CornerRadius(w * 0.28f, h * 0.28f),
        )

        // Upper Gemini right-pointing relay chevron
        val upperPath = Path().apply {
            moveTo(w * 0.22f, h * 0.41f)
            lineTo(w * 0.54f, h * 0.41f)
            lineTo(w * 0.54f, h * 0.31f)
            lineTo(w * 0.78f, h * 0.46f)
            lineTo(w * 0.54f, h * 0.60f)
            lineTo(w * 0.54f, h * 0.50f)
            lineTo(w * 0.22f, h * 0.50f)
            close()
        }
        drawPath(upperPath, color = geminiColor)

        // Lower Claude left-pointing relay chevron
        val lowerPath = Path().apply {
            moveTo(w * 0.78f, h * 0.59f)
            lineTo(w * 0.46f, h * 0.59f)
            lineTo(w * 0.46f, h * 0.69f)
            lineTo(w * 0.22f, h * 0.54f)
            lineTo(w * 0.46f, h * 0.40f)
            lineTo(w * 0.46f, h * 0.50f)
            lineTo(w * 0.78f, h * 0.50f)
            close()
        }
        drawPath(lowerPath, color = claudeColor)

        // Center diamond relay core
        val corePath = Path().apply {
            moveTo(w * 0.50f, h * 0.42f)
            lineTo(w * 0.58f, h * 0.50f)
            lineTo(w * 0.50f, h * 0.58f)
            lineTo(w * 0.42f, h * 0.50f)
            close()
        }
        drawPath(corePath, color = Color(0xFFFAF9F6))
    }
}

@Composable
fun SwitchHeroArtBanner(modifier: Modifier = Modifier) {
    val extended = LocalExtendedColors.current
    val gemini = extended.geminiAccent
    val claude = extended.claudeAccent

    Canvas(
        modifier = modifier.clip(RoundedCornerShape(24.dp))
    ) {
        val w = size.width
        val h = size.height

        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF10151E), Color(0xFF192230)),
                start = Offset(0f, 0f),
                end = Offset(w, h),
            )
        )

        // Fine architectural grid lines
        val step = (w / 14f).coerceAtLeast(24f)
        var x = step
        while (x < w) {
            drawLine(
                color = Color.White.copy(alpha = 0.045f),
                start = Offset(x, 0f),
                end = Offset(x, h),
                strokeWidth = 1f,
            )
            x += step
        }
        var y = step
        while (y < h) {
            drawLine(
                color = Color.White.copy(alpha = 0.045f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f,
            )
            y += step
        }

        val centerX = w * 0.50f
        val centerY = h * 0.50f

        // Incoming Gemini cobalt stream
        val geminiStream = Path().apply {
            moveTo(0f, h * 0.28f)
            cubicTo(w * 0.24f, h * 0.28f, w * 0.34f, centerY, centerX, centerY)
        }
        drawPath(
            path = geminiStream,
            color = gemini.copy(alpha = 0.28f),
            style = Stroke(width = 16f, cap = StrokeCap.Round),
        )
        drawPath(
            path = geminiStream,
            color = gemini,
            style = Stroke(width = 4.5f, cap = StrokeCap.Round),
        )

        // Incoming Claude terracotta stream
        val claudeStream = Path().apply {
            moveTo(0f, h * 0.72f)
            cubicTo(w * 0.24f, h * 0.72f, w * 0.34f, centerY, centerX, centerY)
        }
        drawPath(
            path = claudeStream,
            color = claude.copy(alpha = 0.28f),
            style = Stroke(width = 16f, cap = StrokeCap.Round),
        )
        drawPath(
            path = claudeStream,
            color = claude,
            style = Stroke(width = 4.5f, cap = StrokeCap.Round),
        )

        // Unified output continuity beam
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFFFAF9F6), gemini.copy(alpha = 0.7f)),
                startX = centerX,
                endX = w,
            ),
            start = Offset(centerX, centerY),
            end = Offset(w, centerY),
            strokeWidth = 5f,
            cap = StrokeCap.Round,
        )

        // Central matte relay prism
        val prismSize = minOf(w, h) * 0.34f
        drawRoundRect(
            color = Color(0xFF141A24),
            topLeft = Offset(centerX - prismSize / 2f, centerY - prismSize / 2f),
            size = Size(prismSize, prismSize),
            cornerRadius = CornerRadius(prismSize * 0.26f, prismSize * 0.26f),
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.25f),
            topLeft = Offset(centerX - prismSize / 2f, centerY - prismSize / 2f),
            size = Size(prismSize, prismSize),
            cornerRadius = CornerRadius(prismSize * 0.26f, prismSize * 0.26f),
            style = Stroke(width = 2.5f),
        )

        // Inner diamond spark
        val spark = prismSize * 0.24f
        val diamond = Path().apply {
            moveTo(centerX, centerY - spark)
            lineTo(centerX + spark, centerY)
            lineTo(centerX, centerY + spark)
            lineTo(centerX - spark, centerY)
            close()
        }
        drawPath(diamond, color = Color(0xFFFAF9F6))
    }
}

@Composable
fun ProviderPillBadge(
    providerType: ProviderType,
    label: String = providerType.shortName,
    modifier: Modifier = Modifier,
) {
    val extended = LocalExtendedColors.current
    val accent = when (providerType) {
        ProviderType.GEMINI -> extended.geminiAccent
        ProviderType.CLAUDE_API -> extended.claudeAccent
        ProviderType.CHATGPT -> extended.chatgptAccent
    }
    val container = when (providerType) {
        ProviderType.GEMINI -> extended.geminiContainer
        ProviderType.CLAUDE_API -> extended.claudeContainer
        ProviderType.CHATGPT -> extended.chatgptContainer
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun StatusPillBadge(
    status: ConnectionStatus,
    modifier: Modifier = Modifier,
) {
    val extended = LocalExtendedColors.current
    val color = when (status) {
        ConnectionStatus.CONNECTED -> extended.success
        ConnectionStatus.DEGRADED, ConnectionStatus.COOLDOWN -> extended.warning
        ConnectionStatus.ERROR -> extended.danger
        ConnectionStatus.UNTESTED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(50))
            .background(color.copy(alpha = 0.10f))
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
