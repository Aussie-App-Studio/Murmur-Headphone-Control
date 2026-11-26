package com.murmur.headphonecontrol.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Refined minimal geometric icon suite (zero external icon pack bloat).
 */
object MurmurIcons {

    val Headphones: ImageVector by lazy {
        strokeIcon("Headphones") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3.5f, 15.5f)
                lineTo(3.5f, 12f)
                curveTo(3.5f, 7.3f, 7.3f, 3.5f, 12f, 3.5f)
                curveTo(16.7f, 3.5f, 20.5f, 7.3f, 20.5f, 12f)
                lineTo(20.5f, 15.5f)
            }
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3.5f, 14f)
                horizontalLineTo(5.8f)
                curveTo(6.9f, 14f, 7.8f, 14.9f, 7.8f, 16f)
                verticalLineTo(18.5f)
                curveTo(7.8f, 19.6f, 6.9f, 20.5f, 5.8f, 20.5f)
                horizontalLineTo(5f)
                curveTo(4.2f, 20.5f, 3.5f, 19.8f, 3.5f, 19f)
                close()
                moveTo(20.5f, 14f)
                horizontalLineTo(18.2f)
                curveTo(17.1f, 14f, 16.2f, 14.9f, 16.2f, 16f)
                verticalLineTo(18.5f)
                curveTo(16.2f, 19.6f, 17.1f, 20.5f, 18.2f, 20.5f)
                horizontalLineTo(19f)
                curveTo(19.8f, 20.5f, 20.5f, 19.8f, 20.5f, 19f)
                close()
            }
        }
    }

    val Equalizer: ImageVector by lazy {
        strokeIcon("Equalizer") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
                moveTo(6f, 4f); lineTo(6f, 20f)
                moveTo(12f, 4f); lineTo(12f, 20f)
                moveTo(18f, 4f); lineTo(18f, 20f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(4f, 13.5f); horizontalLineTo(8f); verticalLineTo(16f); horizontalLineTo(4f); close()
                moveTo(10f, 7.5f); horizontalLineTo(14f); verticalLineTo(10f); horizontalLineTo(10f); close()
                moveTo(16f, 12f); horizontalLineTo(20f); verticalLineTo(14.5f); horizontalLineTo(16f); close()
            }
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 8.8f)
                curveTo(10.23f, 8.8f, 8.8f, 10.23f, 8.8f, 12f)
                curveTo(8.8f, 13.77f, 10.23f, 15.2f, 12f, 15.2f)
                curveTo(13.77f, 15.2f, 15.2f, 13.77f, 15.2f, 12f)
                curveTo(15.2f, 10.23f, 13.77f, 8.8f, 12f, 8.8f)
                close()
            }
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(19.4f, 15f); lineTo(20.9f, 12f); lineTo(19.4f, 9f)
                lineTo(17.2f, 8.4f); lineTo(16f, 6.4f); lineTo(16.6f, 4.2f)
                lineTo(13.6f, 2.7f); lineTo(12f, 4.4f); lineTo(10.4f, 2.7f)
                lineTo(7.4f, 4.2f); lineTo(8f, 6.4f); lineTo(6.8f, 8.4f)
                lineTo(4.6f, 9f); lineTo(3.1f, 12f); lineTo(4.6f, 15f)
                lineTo(6.8f, 15.6f); lineTo(8f, 17.6f); lineTo(7.4f, 19.8f)
                lineTo(10.4f, 21.3f); lineTo(12f, 19.6f); lineTo(13.6f, 21.3f)
                lineTo(16.6f, 19.8f); lineTo(16f, 17.6f); lineTo(17.2f, 15.6f); close()
            }
        }
    }

    val AncShield: ImageVector by lazy {
        strokeIcon("AncShield") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f)
                lineTo(19f, 6f)
                verticalLineTo(11.5f)
                curveTo(19f, 16.1f, 16f, 19.8f, 12f, 21f)
                curveTo(8f, 19.8f, 5f, 16.1f, 5f, 11.5f)
                verticalLineTo(6f)
                close()
            }
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round) {
                moveTo(9f, 12f); lineTo(15f, 12f)
            }
        }
    }

    val AmbientWaves: ImageVector by lazy {
        strokeIcon("AmbientWaves") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 12f); lineTo(12.01f, 12f)
                moveTo(8.5f, 8.5f); curveTo(6.6f, 10.4f, 6.6f, 13.6f, 8.5f, 15.5f)
                moveTo(15.5f, 8.5f); curveTo(17.4f, 10.4f, 17.4f, 13.6f, 15.5f, 15.5f)
                moveTo(5.6f, 5.6f); curveTo(2.1f, 9.1f, 2.1f, 14.9f, 5.6f, 18.4f)
                moveTo(18.4f, 5.6f); curveTo(21.9f, 9.1f, 21.9f, 14.9f, 18.4f, 18.4f)
            }
        }
    }

    val ModeOff: ImageVector by lazy {
        strokeIcon("ModeOff") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 4f)
                curveTo(16.4f, 4f, 20f, 7.6f, 20f, 12f)
                curveTo(20f, 16.4f, 16.4f, 20f, 12f, 20f)
                curveTo(7.6f, 20f, 4f, 16.4f, 4f, 12f)
                curveTo(4f, 7.6f, 7.6f, 4f, 12f, 4f)
                moveTo(6.5f, 6.5f); lineTo(17.5f, 17.5f)
            }
        }
    }

    val SpeakToChat: ImageVector by lazy {
        strokeIcon("SpeakToChat") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 18.5f)
                lineTo(3.5f, 20.5f)
                verticalLineTo(7f)
                curveTo(3.5f, 5.3f, 4.8f, 4f, 6.5f, 4f)
                horizontalLineTo(17.5f)
                curveTo(19.2f, 4f, 20.5f, 5.3f, 20.5f, 7f)
                verticalLineTo(15f)
                curveTo(20.5f, 16.7f, 19.2f, 18f, 17.5f, 18f)
                horizontalLineTo(7f)
                close()
            }
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round) {
                moveTo(9f, 10f); lineTo(9f, 12f)
                moveTo(12f, 8.5f); lineTo(12f, 13.5f)
                moveTo(15f, 10f); lineTo(15f, 12f)
            }
        }
    }

    val WearingSensor: ImageVector by lazy {
        strokeIcon("WearingSensor") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 5f)
                curveTo(9.2f, 5f, 7f, 7.2f, 7f, 10f)
                curveTo(7f, 12.8f, 9.2f, 15f, 12f, 15f)
                curveTo(14.8f, 15f, 17f, 12.8f, 17f, 10f)
                curveTo(17f, 7.2f, 14.8f, 5f, 12f, 5f)
                moveTo(5f, 20f)
                curveTo(5.8f, 17.4f, 8.6f, 16f, 12f, 16f)
                curveTo(15.4f, 16f, 18.2f, 17.4f, 19f, 20f)
            }
        }
    }

    val TouchPanel: ImageVector by lazy {
        strokeIcon("TouchPanel") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 11f); lineTo(12f, 20f)
                moveTo(8.5f, 11.5f); curveTo(8.5f, 9.6f, 10.1f, 8f, 12f, 8f)
                curveTo(13.9f, 8f, 15.5f, 9.6f, 15.5f, 11.5f)
                moveTo(5.5f, 11.5f); curveTo(5.5f, 7.9f, 8.4f, 5f, 12f, 5f)
                curveTo(15.6f, 5f, 18.5f, 7.9f, 18.5f, 11.5f)
            }
        }
    }

    val Sparkles: ImageVector by lazy {
        strokeIcon("Sparkles") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f); lineTo(14f, 10f); lineTo(21f, 12f); lineTo(14f, 14f); lineTo(12f, 21f)
                lineTo(10f, 14f); lineTo(3f, 12f); lineTo(10f, 10f); close()
            }
        }
    }

    val Phone: ImageVector by lazy {
        strokeIcon("Phone") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(8f, 3f); horizontalLineTo(16f); curveTo(17.1f, 3f, 18f, 3.9f, 18f, 5f)
                verticalLineTo(19f); curveTo(18f, 20.1f, 17.1f, 21f, 16f, 21f)
                horizontalLineTo(8f); curveTo(6.9f, 21f, 6f, 20.1f, 6f, 19f)
                verticalLineTo(5f); curveTo(6f, 3.9f, 6.9f, 3f, 8f, 3f); close()
                moveTo(11f, 17.5f); horizontalLineTo(13f)
            }
        }
    }

    val Laptop: ImageVector by lazy {
        strokeIcon("Laptop") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 6f); horizontalLineTo(19f); curveTo(19.8f, 6f, 20.5f, 6.7f, 20.5f, 7.5f)
                verticalLineTo(16f); horizontalLineTo(3.5f); verticalLineTo(7.5f)
                curveTo(3.5f, 6.7f, 4.2f, 6f, 5f, 6f); close()
                moveTo(2f, 18.5f); horizontalLineTo(22f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        strokeIcon("Lock") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 11f); horizontalLineTo(18f); curveTo(19f, 11f, 19.5f, 11.6f, 19.5f, 12.5f)
                verticalLineTo(19f); curveTo(19.5f, 20f, 19f, 20.5f, 18f, 20.5f)
                horizontalLineTo(6f); curveTo(5f, 20.5f, 4.5f, 20f, 4.5f, 19f)
                verticalLineTo(12.5f); curveTo(4.5f, 11.6f, 5f, 11f, 6f, 11f); close()
                moveTo(8.5f, 11f); verticalLineTo(7.5f)
                curveTo(8.5f, 5.5f, 10f, 4f, 12f, 4f)
                curveTo(14f, 4f, 15.5f, 5.5f, 15.5f, 7.5f); verticalLineTo(11f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9.5f, 6.5f); lineTo(15f, 12f); lineTo(9.5f, 17.5f)
            }
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("Check") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 12.5f); lineTo(9.5f, 17f); lineTo(19f, 7.5f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        strokeIcon("Plus") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }
    }

    val Power: ImageVector by lazy {
        strokeIcon("Power") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 3f); lineTo(12f, 11f)
                moveTo(17.5f, 6.2f); curveTo(20.2f, 9f, 20.2f, 13.8f, 17.4f, 16.8f)
                curveTo(14.4f, 19.9f, 9.6f, 19.9f, 6.6f, 16.8f)
                curveTo(3.8f, 13.8f, 3.8f, 9f, 6.5f, 6.2f)
            }
        }
    }

    val Bolt: ImageVector by lazy {
        strokeIcon("Bolt") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(13.2f, 2.5f); lineTo(5.5f, 13.2f); horizontalLineTo(11.3f)
                lineTo(10.5f, 21.5f); lineTo(18.5f, 10.6f); horizontalLineTo(12.6f); close()
            }
        }
    }

    val Sliders: ImageVector by lazy {
        strokeIcon("Sliders") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 7f); lineTo(20f, 7f)
                moveTo(4f, 12f); lineTo(20f, 12f)
                moveTo(4f, 17f); lineTo(20f, 17f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(8f, 5.2f); horizontalLineTo(10.5f); verticalLineTo(8.8f); horizontalLineTo(8f); close()
                moveTo(14f, 10.2f); horizontalLineTo(16.5f); verticalLineTo(13.8f); horizontalLineTo(14f); close()
                moveTo(7f, 15.2f); horizontalLineTo(9.5f); verticalLineTo(18.8f); horizontalLineTo(7f); close()
            }
        }
    }

    val ShieldCheck: ImageVector by lazy {
        strokeIcon("ShieldCheck") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f); lineTo(19f, 6f); verticalLineTo(11.5f)
                curveTo(19f, 16.2f, 16f, 19.8f, 12f, 21f)
                curveTo(8f, 19.8f, 5f, 16.2f, 5f, 11.5f); verticalLineTo(6f); close()
                moveTo(9f, 12f); lineTo(11.2f, 14.2f); lineTo(15.5f, 9.8f)
            }
        }
    }

    private fun strokeIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()
}
