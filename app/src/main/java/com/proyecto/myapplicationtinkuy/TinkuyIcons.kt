package com.proyecto.myapplicationtinkuy

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal enum class AppIcon {
    Home, Search, Cart, Profile, Heart, Bell, Back, ChevronRight, Close, Delete, Package, Eye, EyeOff, Photo,
    Clipboard, Check, Tool, Truck, PackageCheck, Clock, Calendar, Sunrise, Sun, Moon
}

@Composable
// Dibuja el icono solicitado y agrega su descripción accesible cuando corresponde.
internal fun TinkuyIcon(
    icon: AppIcon,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    contentDescription: String? = null
) {
    val path = remember(icon) { icon.outline() }
    val semantics = if (contentDescription == null) Modifier else {
        Modifier.semantics { this.contentDescription = contentDescription }
    }

    Canvas(modifier.then(semantics).size(24.dp)) {
        val edge = size.minDimension
        val unit = edge / 24f
        val left = (size.width - edge) / 2f
        val top = (size.height - edge) / 2f
        withTransform({
            translate(left, top)
            scale(unit, unit, pivot = Offset.Zero)
        }) {
            drawPath(path, tint, style = Stroke(width = 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

// Selecciona el dibujo lineal del icono solicitado.
private fun AppIcon.outline(): Path = Path().apply {
    when (this@outline) {
        AppIcon.Home -> {
            moveTo(3f, 10.5f)
            lineTo(12f, 3f)
            lineTo(21f, 10.5f)
            lineTo(21f, 20f)
            lineTo(15f, 20f)
            lineTo(15f, 14f)
            lineTo(9f, 14f)
            lineTo(9f, 20f)
            lineTo(3f, 20f)
            close()
        }
        AppIcon.Search -> {
            addOval(Rect(3f, 3f, 16f, 16f))
            moveTo(14.2f, 14.2f)
            lineTo(20.5f, 20.5f)
        }
        AppIcon.Cart -> {
            moveTo(2.5f, 3.5f)
            lineTo(5.5f, 3.5f)
            lineTo(8.2f, 14.2f)
            quadraticBezierTo(8.4f, 15f, 9.4f, 15f)
            lineTo(18.7f, 15f)
            quadraticBezierTo(19.6f, 15f, 19.8f, 14.2f)
            lineTo(21.5f, 7f)
            lineTo(6.4f, 7f)
            addOval(Rect(8f, 18.2f, 11.3f, 21.5f))
            addOval(Rect(16.4f, 18.2f, 19.7f, 21.5f))
        }
        AppIcon.Profile -> {
            addOval(Rect(8f, 3f, 16f, 11f))
            moveTo(4f, 21f)
            lineTo(4f, 19f)
            cubicTo(4f, 15.8f, 6.7f, 14f, 12f, 14f)
            cubicTo(17.3f, 14f, 20f, 15.8f, 20f, 19f)
            lineTo(20f, 21f)
            close()
        }
        AppIcon.Heart -> {
            moveTo(12f, 20.5f)
            lineTo(4.2f, 12.9f)
            cubicTo(0.4f, 9.1f, 3.1f, 3.8f, 7.2f, 3.8f)
            cubicTo(9.1f, 3.8f, 10.8f, 4.8f, 12f, 6.2f)
            cubicTo(13.2f, 4.8f, 14.9f, 3.8f, 16.8f, 3.8f)
            cubicTo(20.9f, 3.8f, 23.6f, 9.1f, 19.8f, 12.9f)
            close()
        }
        AppIcon.Bell -> {
            moveTo(5.8f, 9f)
            cubicTo(5.8f, 5.6f, 8.6f, 3f, 12f, 3f)
            cubicTo(15.4f, 3f, 18.2f, 5.6f, 18.2f, 9f)
            lineTo(18.2f, 13f)
            quadraticBezierTo(18.2f, 15.1f, 20.5f, 17f)
            lineTo(3.5f, 17f)
            quadraticBezierTo(5.8f, 15.1f, 5.8f, 13f)
            close()
            moveTo(9.5f, 20f)
            quadraticBezierTo(12f, 22.5f, 14.5f, 20f)
        }
        AppIcon.Back -> {
            moveTo(19.5f, 12f)
            lineTo(4.5f, 12f)
            moveTo(11f, 5.5f)
            lineTo(4.5f, 12f)
            lineTo(11f, 18.5f)
        }
        AppIcon.ChevronRight -> {
            moveTo(9f, 5.5f)
            lineTo(15.5f, 12f)
            lineTo(9f, 18.5f)
        }
        AppIcon.Close -> {
            moveTo(6f, 6f)
            lineTo(18f, 18f)
            moveTo(18f, 6f)
            lineTo(6f, 18f)
        }
        AppIcon.Delete -> {
            moveTo(4f, 7f)
            lineTo(20f, 7f)
            moveTo(9f, 7f)
            lineTo(9f, 4f)
            lineTo(15f, 4f)
            lineTo(15f, 7f)
            moveTo(6f, 7f)
            lineTo(7f, 20f)
            quadraticTo(7.2f, 21f, 8.3f, 21f)
            lineTo(15.7f, 21f)
            quadraticTo(16.8f, 21f, 17f, 20f)
            lineTo(18f, 7f)
            moveTo(10f, 10f)
            lineTo(10f, 18f)
            moveTo(14f, 10f)
            lineTo(14f, 18f)
        }
        AppIcon.Eye, AppIcon.EyeOff -> {
            moveTo(2f, 12f)
            quadraticTo(12f, 0f, 22f, 12f)
            quadraticTo(12f, 24f, 2f, 12f)
            close()
            addOval(Rect(9f, 9f, 15f, 15f))
            if (this@outline == AppIcon.EyeOff) {
                moveTo(3f, 3f)
                lineTo(21f, 21f)
            }
        }
        AppIcon.Photo -> {
            addRect(Rect(3f, 4f, 21f, 20f))
            addOval(Rect(6f, 7f, 10f, 11f))
            moveTo(4f, 17f)
            lineTo(10f, 12f)
            lineTo(14f, 15f)
            lineTo(18f, 11f)
            lineTo(21f, 14f)
        }
        AppIcon.Clipboard -> {
            moveTo(9f, 5f)
            lineTo(7f, 5f)
            quadraticTo(5f, 5f, 5f, 7f)
            lineTo(5f, 19f)
            quadraticTo(5f, 21f, 7f, 21f)
            lineTo(17f, 21f)
            quadraticTo(19f, 21f, 19f, 19f)
            lineTo(19f, 7f)
            quadraticTo(19f, 5f, 17f, 5f)
            lineTo(15f, 5f)
            addRoundRect(RoundRect(Rect(9f, 3f, 15f, 7f), CornerRadius(1f)))
            moveTo(9f, 12f)
            lineTo(15f, 12f)
            moveTo(9f, 16f)
            lineTo(15f, 16f)
        }
        AppIcon.Check -> {
            moveTo(5f, 12f)
            lineTo(10f, 17f)
            lineTo(19f, 7f)
        }
        AppIcon.Clock -> {
            addOval(Rect(3f, 3f, 21f, 21f))
            moveTo(12f, 7f)
            lineTo(12f, 12f)
            lineTo(16f, 14f)
        }
        AppIcon.Calendar -> {
            addRoundRect(RoundRect(Rect(3f, 5f, 21f, 21f), CornerRadius(2f)))
            moveTo(3f, 10f)
            lineTo(21f, 10f)
            moveTo(8f, 3f)
            lineTo(8f, 7f)
            moveTo(16f, 3f)
            lineTo(16f, 7f)
        }
        AppIcon.Sunrise -> {
            moveTo(3f, 17f)
            lineTo(21f, 17f)
            moveTo(7f, 17f)
            cubicTo(7f, 10.3f, 17f, 10.3f, 17f, 17f)
            moveTo(12f, 6f)
            lineTo(12f, 9f)
            moveTo(5f, 10f)
            lineTo(7f, 12f)
            moveTo(19f, 10f)
            lineTo(17f, 12f)
            moveTo(6f, 20f)
            lineTo(18f, 20f)
        }
        AppIcon.Sun -> {
            addOval(Rect(7f, 7f, 17f, 17f))
            moveTo(12f, 2.5f)
            lineTo(12f, 4.5f)
            moveTo(12f, 19.5f)
            lineTo(12f, 21.5f)
            moveTo(2.5f, 12f)
            lineTo(4.5f, 12f)
            moveTo(19.5f, 12f)
            lineTo(21.5f, 12f)
            moveTo(5f, 5f)
            lineTo(6.5f, 6.5f)
            moveTo(17.5f, 17.5f)
            lineTo(19f, 19f)
            moveTo(5f, 19f)
            lineTo(6.5f, 17.5f)
            moveTo(17.5f, 6.5f)
            lineTo(19f, 5f)
        }
        AppIcon.Moon -> {
            moveTo(20.5f, 15.5f)
            cubicTo(17f, 22.5f, 7f, 22f, 4f, 15f)
            cubicTo(1.5f, 9.5f, 5f, 4.5f, 10f, 3f)
            cubicTo(8f, 9f, 13f, 16f, 20.5f, 15.5f)
            close()
        }
        AppIcon.Tool -> {
            moveTo(21f, 5f)
            lineTo(17f, 9f)
            lineTo(14f, 6f)
            lineTo(18f, 2f)
            cubicTo(13f, 1f, 9f, 5f, 11f, 10f)
            lineTo(3f, 18f)
            quadraticTo(1.5f, 20f, 3.5f, 21.5f)
            quadraticTo(5f, 22.5f, 6.5f, 21f)
            lineTo(14f, 13.5f)
            cubicTo(19f, 15f, 23f, 10f, 21f, 5f)
        }
        AppIcon.Truck -> {
            moveTo(4.5f, 17f)
            lineTo(2f, 17f)
            lineTo(2f, 6f)
            lineTo(14f, 6f)
            lineTo(14f, 17f)
            moveTo(8.5f, 17f)
            lineTo(16f, 17f)
            moveTo(14f, 9f)
            lineTo(19f, 9f)
            lineTo(22f, 13f)
            lineTo(22f, 17f)
            lineTo(20f, 17f)
            addOval(Rect(4.5f, 15f, 8.5f, 19f))
            addOval(Rect(16f, 15f, 20f, 19f))
        }
        AppIcon.PackageCheck -> {
            addRoundRect(RoundRect(Rect(3.5f, 7f, 20.5f, 21f), CornerRadius(2f)))
            moveTo(3.5f, 7f)
            lineTo(6.5f, 3f)
            lineTo(17.5f, 3f)
            lineTo(20.5f, 7f)
            moveTo(8.5f, 14f)
            lineTo(11f, 16.5f)
            lineTo(15.5f, 12f)
        }
        AppIcon.Package -> {
            moveTo(12f, 2.7f)
            lineTo(20.7f, 7.2f)
            lineTo(20.7f, 16.8f)
            lineTo(12f, 21.3f)
            lineTo(3.3f, 16.8f)
            lineTo(3.3f, 7.2f)
            close()
            moveTo(3.3f, 7.2f)
            lineTo(12f, 11.7f)
            lineTo(20.7f, 7.2f)
            moveTo(12f, 11.7f)
            lineTo(12f, 21.3f)
            moveTo(7.7f, 5f)
            lineTo(16.3f, 9.5f)
        }
    }
}
