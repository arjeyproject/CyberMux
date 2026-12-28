package com.cybermux.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight, zero-bloat vector icon set replacing the 40 MB material-icons-extended dependency.
 * All icons follow a consistent 24x24 rounded geometric stroke aesthetic.
 */
object CyberIcons {

    val Power: ImageVector by lazy {
        icon("Power") {
            strokePath {
                moveTo(12f, 3f)
                lineTo(12f, 11.5f)
            }
            strokePath {
                moveTo(7.05f, 6.05f)
                arcTo(7.5f, 7.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 16.95f, 6.05f)
            }
        }
    }

    val Bolt: ImageVector by lazy {
        icon("Bolt") {
            fillPath {
                moveTo(13.2f, 2.5f)
                lineTo(5.5f, 13.2f)
                horizontalLineTo(11.3f)
                lineTo(10.3f, 21.5f)
                lineTo(18.5f, 10.6f)
                horizontalLineTo(12.6f)
                close()
            }
        }
    }

    val Shield: ImageVector by lazy {
        icon("Shield") {
            strokePath {
                moveTo(12f, 2.5f)
                lineTo(19.5f, 5.8f)
                verticalLineTo(11.5f)
                curveTo(19.5f, 16.2f, 16.3f, 20.1f, 12f, 21.5f)
                curveTo(7.7f, 20.1f, 4.5f, 16.2f, 4.5f, 11.5f)
                verticalLineTo(5.8f)
                close()
            }
            strokePath {
                moveTo(9.2f, 12.1f)
                lineTo(11.2f, 14.1f)
                lineTo(15.2f, 9.8f)
            }
        }
    }

    val Hub: ImageVector by lazy {
        icon("Hub") {
            strokePath {
                moveTo(12f, 9f); lineTo(12f, 5f)
                moveTo(14.6f, 13.5f); lineTo(18f, 15.5f)
                moveTo(9.4f, 13.5f); lineTo(6f, 15.5f)
            }
            circleStroke(12f, 12f, 3f)
            circleFill(12f, 4f, 2f)
            circleFill(19f, 16.5f, 2f)
            circleFill(5f, 16.5f, 2f)
        }
    }

    val Globe: ImageVector by lazy {
        icon("Globe") {
            circleStroke(12f, 12f, 8.5f)
            strokePath {
                moveTo(3.8f, 12f); lineTo(20.2f, 12f)
                moveTo(12f, 3.5f)
                curveTo(14.8f, 6.2f, 15.8f, 9f, 15.8f, 12f)
                curveTo(15.8f, 15f, 14.8f, 17.8f, 12f, 20.5f)
                curveTo(9.2f, 17.8f, 8.2f, 15f, 8.2f, 12f)
                curveTo(8.2f, 9f, 9.2f, 6.2f, 12f, 3.5f)
            }
        }
    }

    val Radar: ImageVector by lazy {
        icon("Radar") {
            circleStroke(12f, 12f, 8.5f)
            circleStroke(12f, 12f, 4.5f)
            strokePath {
                moveTo(12f, 12f)
                lineTo(17.8f, 6.2f)
            }
            circleFill(12f, 12f, 1.5f)
        }
    }

    val Layers: ImageVector by lazy {
        icon("Layers") {
            strokePath {
                moveTo(12f, 3.5f)
                lineTo(20f, 8f)
                lineTo(12f, 12.5f)
                lineTo(4f, 8f)
                close()
                moveTo(4f, 12.5f)
                lineTo(12f, 17f)
                lineTo(20f, 12.5f)
                moveTo(4f, 16.5f)
                lineTo(12f, 21f)
                lineTo(20f, 16.5f)
            }
        }
    }

    val Speed: ImageVector by lazy {
        icon("Speed") {
            strokePath {
                moveTo(4.5f, 16.5f)
                arcTo(8.5f, 8.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 19.5f, 16.5f)
                moveTo(12f, 15f)
                lineTo(16.2f, 9.8f)
            }
            circleFill(12f, 15f, 1.7f)
        }
    }

    val Cloud: ImageVector by lazy {
        icon("Cloud") {
            strokePath {
                moveTo(7f, 18.5f)
                horizontalLineTo(17.2f)
                arcTo(3.8f, 3.8f, 0f, isMoreThanHalf = false, isPositiveArc = false, 17.6f, 10.9f)
                arcTo(5.4f, 5.4f, 0f, isMoreThanHalf = false, isPositiveArc = false, 7.2f, 9.5f)
                arcTo(4.2f, 4.2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 7f, 18.5f)
                close()
            }
        }
    }

    val Upload: ImageVector by lazy {
        icon("Upload") {
            strokePath {
                moveTo(12f, 16f); lineTo(12f, 5f)
                moveTo(7.5f, 9.5f); lineTo(12f, 5f); lineTo(16.5f, 9.5f)
                moveTo(5f, 19.5f); lineTo(19f, 19.5f)
            }
        }
    }

    val Key: ImageVector by lazy {
        icon("Key") {
            circleStroke(8.2f, 12f, 3.5f)
            strokePath {
                moveTo(11.7f, 12f); lineTo(20.5f, 12f)
                moveTo(17.5f, 12f); lineTo(17.5f, 15.2f)
                moveTo(20f, 12f); lineTo(20f, 14.5f)
            }
        }
    }

    val Bug: ImageVector by lazy {
        icon("Bug") {
            strokePath {
                moveTo(9f, 9f); horizontalLineTo(15f)
                verticalLineTo(15f); arcTo(3f, 3f, 0f, false, true, 9f, 15f); close()
                moveTo(9.5f, 6.5f); lineTo(14.5f, 6.5f)
                moveTo(5f, 12f); lineTo(9f, 12f)
                moveTo(15f, 12f); lineTo(19f, 12f)
                moveTo(6f, 8.5f); lineTo(9f, 10f)
                moveTo(18f, 8.5f); lineTo(15f, 10f)
                moveTo(6f, 16.5f); lineTo(9f, 14.5f)
                moveTo(18f, 16.5f); lineTo(15f, 14.5f)
            }
        }
    }

    val HeartPulse: ImageVector by lazy {
        icon("HeartPulse") {
            strokePath {
                moveTo(3f, 12f); lineTo(7.2f, 12f); lineTo(9.6f, 6.5f)
                lineTo(13.6f, 17.5f); lineTo(16.2f, 12f); lineTo(21f, 12f)
            }
        }
    }

    val Sparkle: ImageVector by lazy {
        icon("Sparkle") {
            fillPath {
                moveTo(12f, 2.5f)
                lineTo(14.2f, 9.8f)
                lineTo(21.5f, 12f)
                lineTo(14.2f, 14.2f)
                lineTo(12f, 21.5f)
                lineTo(9.8f, 14.2f)
                lineTo(2.5f, 12f)
                lineTo(9.8f, 9.8f)
                close()
            }
        }
    }

    val Stop: ImageVector by lazy {
        icon("Stop") {
            fillPath {
                moveTo(6.5f, 6.5f)
                horizontalLineTo(17.5f)
                verticalLineTo(17.5f)
                horizontalLineTo(6.5f)
                close()
            }
        }
    }

    val Clipboard: ImageVector by lazy {
        icon("Clipboard") {
            strokePath {
                moveTo(9f, 4.5f); horizontalLineTo(15f); verticalLineTo(7f); horizontalLineTo(9f); close()
                moveTo(15f, 5.8f); horizontalLineTo(18f); verticalLineTo(20f); horizontalLineTo(6f); verticalLineTo(5.8f); horizontalLineTo(9f)
                moveTo(9f, 11.5f); horizontalLineTo(15f)
                moveTo(9f, 15.2f); horizontalLineTo(13.5f)
            }
        }
    }

    val FileOpen: ImageVector by lazy {
        icon("FileOpen") {
            strokePath {
                moveTo(6f, 3.5f); horizontalLineTo(14f); lineTo(18.5f, 8f); verticalLineTo(20.5f); horizontalLineTo(6f); close()
                moveTo(14f, 3.5f); verticalLineTo(8f); horizontalLineTo(18.5f)
                moveTo(9f, 13f); horizontalLineTo(15f)
                moveTo(9f, 16.5f); horizontalLineTo(13.5f)
            }
        }
    }

    val QrCode: ImageVector by lazy {
        icon("QrCode") {
            strokePath {
                moveTo(4f, 4f); horizontalLineTo(10f); verticalLineTo(10f); horizontalLineTo(4f); close()
                moveTo(14f, 4f); horizontalLineTo(20f); verticalLineTo(10f); horizontalLineTo(14f); close()
                moveTo(4f, 14f); horizontalLineTo(10f); verticalLineTo(20f); horizontalLineTo(4f); close()
                moveTo(14f, 14f); horizontalLineTo(16.5f); verticalLineTo(16.5f)
                moveTo(19.5f, 14f); verticalLineTo(19.5f); horizontalLineTo(14f)
            }
        }
    }

    val YouTubePlay: ImageVector by lazy {
        icon("YouTubePlay") {
            strokePath {
                moveTo(4f, 7.2f)
                curveTo(4f, 5.8f, 5.1f, 4.8f, 6.5f, 4.8f)
                horizontalLineTo(17.5f)
                curveTo(18.9f, 4.8f, 20f, 5.8f, 20f, 7.2f)
                verticalLineTo(16.8f)
                curveTo(20f, 18.2f, 18.9f, 19.2f, 17.5f, 19.2f)
                horizontalLineTo(6.5f)
                curveTo(5.1f, 19.2f, 4f, 18.2f, 4f, 16.8f)
                close()
            }
            fillPath {
                moveTo(10f, 8.8f)
                lineTo(15.8f, 12f)
                lineTo(10f, 15.2f)
                close()
            }
        }
    }

    val TelegramPlane: ImageVector by lazy {
        icon("TelegramPlane") {
            strokePath {
                moveTo(20.5f, 4.5f)
                lineTo(3.5f, 11.2f)
                lineTo(9.8f, 13.4f)
                lineTo(17.2f, 7.8f)
                lineTo(11.8f, 14.8f)
                lineTo(16.8f, 19.2f)
                close()
            }
        }
    }

    val Wifi: ImageVector by lazy {
        icon("Wifi") {
            strokePath {
                moveTo(3.5f, 9.5f); curveTo(8.2f, 5.5f, 15.8f, 5.5f, 20.5f, 9.5f)
                moveTo(6.8f, 13f); curveTo(9.8f, 10.4f, 14.2f, 10.4f, 17.2f, 13f)
                moveTo(10f, 16.3f); curveTo(11.2f, 15.3f, 12.8f, 15.3f, 14f, 16.3f)
            }
            circleFill(12f, 19f, 1.3f)
        }
    }

    val SignalCellular: ImageVector by lazy {
        icon("SignalCellular") {
            strokePath {
                moveTo(5f, 19f); lineTo(5f, 15f)
                moveTo(9.5f, 19f); lineTo(9.5f, 12f)
                moveTo(14f, 19f); lineTo(14f, 8.5f)
                moveTo(18.5f, 19f); lineTo(18.5f, 5f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") {
            strokePath {
                moveTo(9.5f, 6.5f)
                lineTo(15f, 12f)
                lineTo(9.5f, 17.5f)
            }
        }
    }

    val OpenExternal: ImageVector by lazy {
        icon("OpenExternal") {
            strokePath {
                moveTo(14f, 4.5f); horizontalLineTo(19.5f); verticalLineTo(10f)
                moveTo(11.5f, 12.5f); lineTo(19.5f, 4.5f)
                moveTo(18f, 14f); verticalLineTo(19f); horizontalLineTo(5f); verticalLineTo(6f); horizontalLineTo(10f)
            }
        }
    }

    val StarOutline: ImageVector by lazy {
        icon("StarOutline") {
            strokePath {
                moveTo(12f, 3.2f)
                lineTo(14.7f, 8.7f)
                lineTo(20.8f, 9.6f)
                lineTo(16.4f, 13.8f)
                lineTo(17.4f, 19.9f)
                lineTo(12f, 17f)
                lineTo(6.6f, 19.9f)
                lineTo(7.6f, 13.8f)
                lineTo(3.2f, 9.6f)
                lineTo(9.3f, 8.7f)
                close()
            }
        }
    }

    val AdminShield: ImageVector by lazy {
        icon("AdminShield") {
            strokePath {
                moveTo(12f, 3f); lineTo(19f, 6f); verticalLineTo(11.5f)
                curveTo(19f, 16f, 16f, 19.5f, 12f, 21f)
                curveTo(8f, 19.5f, 5f, 16f, 5f, 11.5f); verticalLineTo(6f); close()
            }
            circleStroke(12f, 11.5f, 2.2f)
        }
    }

    val Logout: ImageVector by lazy {
        icon("Logout") {
            strokePath {
                moveTo(10f, 4.5f); horizontalLineTo(5.5f); verticalLineTo(19.5f); horizontalLineTo(10f)
                moveTo(15f, 8f); lineTo(19.5f, 12f); lineTo(15f, 16f)
                moveTo(10.5f, 12f); lineTo(19.2f, 12f)
            }
        }
    }

    val Tune: ImageVector by lazy {
        icon("Tune") {
            strokePath {
                moveTo(4f, 7f); horizontalLineTo(11f)
                moveTo(15f, 7f); horizontalLineTo(20f)
                moveTo(4f, 12f); horizontalLineTo(7f)
                moveTo(11f, 12f); horizontalLineTo(20f)
                moveTo(4f, 17f); horizontalLineTo(14f)
                moveTo(18f, 17f); horizontalLineTo(20f)
            }
            circleStroke(13f, 7f, 1.8f)
            circleStroke(9f, 12f, 1.8f)
            circleStroke(16f, 17f, 1.8f)
        }
    }

    val Copy: ImageVector by lazy {
        icon("Copy") {
            strokePath {
                moveTo(9f, 9f); horizontalLineTo(19f); verticalLineTo(19f); horizontalLineTo(9f); close()
                moveTo(15f, 9f); verticalLineTo(5f); horizontalLineTo(5f); verticalLineTo(15f); horizontalLineTo(9f)
            }
        }
    }

    val Menu: ImageVector by lazy {
        icon("Menu") {
            strokePath {
                moveTo(4f, 6.5f); horizontalLineTo(20f)
                moveTo(4f, 12f); horizontalLineTo(16.5f)
                moveTo(4f, 17.5f); horizontalLineTo(20f)
            }
        }
    }

    val Profiles: ImageVector by lazy {
        icon("Profiles") {
            strokePath {
                moveTo(4.5f, 6f); horizontalLineTo(19.5f); verticalLineTo(11f); horizontalLineTo(4.5f); close()
                moveTo(4.5f, 14f); horizontalLineTo(19.5f); verticalLineTo(19f); horizontalLineTo(4.5f); close()
            }
            circleFill(8f, 8.5f, 1.1f)
            circleFill(8f, 16.5f, 1.1f)
        }
    }

    val Dns: ImageVector by lazy {
        icon("Dns") {
            strokePath {
                moveTo(4f, 5.5f); horizontalLineTo(20f); verticalLineTo(10.5f); horizontalLineTo(4f); close()
                moveTo(4f, 13.5f); horizontalLineTo(20f); verticalLineTo(18.5f); horizontalLineTo(4f); close()
                moveTo(11.5f, 8f); horizontalLineTo(17f)
                moveTo(11.5f, 16f); horizontalLineTo(17f)
            }
            circleFill(7.5f, 8f, 1.1f)
            circleFill(7.5f, 16f, 1.1f)
        }
    }

    val Help: ImageVector by lazy {
        icon("Help") {
            circleStroke(12f, 12f, 8.5f)
            strokePath {
                moveTo(9.5f, 9.3f)
                curveTo(9.5f, 7.8f, 10.6f, 6.8f, 12.1f, 6.8f)
                curveTo(13.6f, 6.8f, 14.6f, 7.7f, 14.6f, 9.1f)
                curveTo(14.6f, 10.4f, 13.7f, 11.1f, 12.5f, 11.8f)
                curveTo(12f, 12.1f, 12f, 12.6f, 12f, 13.4f)
            }
            circleFill(12f, 16.6f, 1.1f)
        }
    }

    val Info: ImageVector by lazy {
        icon("Info") {
            circleStroke(12f, 12f, 8.5f)
            strokePath {
                moveTo(12f, 11f); verticalLineTo(16.5f)
            }
            circleFill(12f, 7.8f, 1.1f)
        }
    }

    val Share: ImageVector by lazy {
        icon("Share") {
            strokePath {
                moveTo(8.5f, 10.8f); lineTo(15.5f, 6.8f)
                moveTo(8.5f, 13.2f); lineTo(15.5f, 17.2f)
            }
            circleStroke(6.2f, 12f, 2.3f)
            circleStroke(17.6f, 5.8f, 2.3f)
            circleStroke(17.6f, 18.2f, 2.3f)
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            strokePath {
                moveTo(12f, 4.5f); verticalLineTo(15.5f)
                moveTo(7.5f, 11.5f); lineTo(12f, 16f); lineTo(16.5f, 11.5f)
                moveTo(5f, 19.5f); horizontalLineTo(19f)
            }
        }
    }

    val Palette: ImageVector by lazy {
        icon("Palette") {
            strokePath {
                moveTo(12f, 3.5f)
                arcTo(8.5f, 8.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 20.5f, 12f)
                curveTo(20.5f, 14.1f, 19f, 15.2f, 17.1f, 15.2f)
                horizontalLineTo(15.2f)
                curveTo(14.1f, 15.2f, 13.4f, 16f, 13.4f, 17f)
                curveTo(13.4f, 18.6f, 14.5f, 20.5f, 12f, 20.5f)
            }
            circleFill(8.2f, 10.5f, 1.1f)
            circleFill(11.5f, 7.5f, 1.1f)
            circleFill(15.5f, 9.2f, 1.1f)
        }
    }

    val Language: ImageVector by lazy {
        icon("Language") {
            circleStroke(12f, 12f, 8.5f)
            strokePath {
                moveTo(3.8f, 9.2f); horizontalLineTo(20.2f)
                moveTo(3.8f, 14.8f); horizontalLineTo(20.2f)
                moveTo(12f, 3.5f)
                curveTo(14.6f, 6.2f, 15.5f, 9f, 15.5f, 12f)
                curveTo(15.5f, 15f, 14.6f, 17.8f, 12f, 20.5f)
                curveTo(9.4f, 17.8f, 8.5f, 15f, 8.5f, 12f)
                curveTo(8.5f, 9f, 9.4f, 6.2f, 12f, 3.5f)
            }
        }
    }

    val CheckCircle: ImageVector by lazy {
        icon("CheckCircle") {
            circleStroke(12f, 12f, 8.5f)
            strokePath {
                moveTo(8.4f, 12.2f); lineTo(10.9f, 14.7f); lineTo(15.8f, 9.6f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            strokePath {
                moveTo(6.5f, 11f)
                horizontalLineTo(17.5f)
                verticalLineTo(19.5f)
                horizontalLineTo(6.5f)
                close()
                moveTo(8.5f, 11f)
                verticalLineTo(8f)
                arcTo(3.5f, 3.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 15.5f, 8f)
                verticalLineTo(11f)
            }
            circleFill(12f, 15.2f, 1.3f)
        }
    }

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()

    private fun ImageVector.Builder.strokePath(block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block
        )
    }

    private fun ImageVector.Builder.fillPath(block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) {
        path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.NonZero,
            pathBuilder = block
        )
    }

    private fun ImageVector.Builder.circleStroke(cx: Float, cy: Float, r: Float) {
        strokePath {
            moveTo(cx + r, cy)
            arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = false, cx - r, cy)
            arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = false, cx + r, cy)
        }
    }

    private fun ImageVector.Builder.circleFill(cx: Float, cy: Float, r: Float) {
        fillPath {
            moveTo(cx + r, cy)
            arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = false, cx - r, cy)
            arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = false, cx + r, cy)
        }
    }
}
