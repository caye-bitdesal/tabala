package com.bitdesal.tabala.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object TabalaIcons {
    val Calendar: ImageVector by lazy {
        strokeIcon("Calendar") {
            // Outer rounded box
            moveTo(4f, 6f)
            lineTo(20f, 6f)
            lineTo(20f, 20f)
            lineTo(4f, 20f)
            close()
            // Top divider + rings
            moveTo(4f, 10f)
            lineTo(20f, 10f)
            moveTo(8f, 3f)
            lineTo(8f, 7f)
            moveTo(16f, 3f)
            lineTo(16f, 7f)
        }
    }

    val Contracts: ImageVector by lazy {
        strokeIcon("Contracts") {
            // Briefcase body
            moveTo(3f, 8f)
            lineTo(21f, 8f)
            lineTo(21f, 19f)
            lineTo(3f, 19f)
            close()
            // Handle
            moveTo(9f, 8f)
            lineTo(9f, 5f)
            lineTo(15f, 5f)
            lineTo(15f, 8f)
            // Clasp line
            moveTo(3f, 13f)
            lineTo(21f, 13f)
        }
    }

    val Members: ImageVector by lazy {
        strokeIcon("Members") {
            // Primary person head
            moveTo(9f, 6f)
            arcTo(3f, 3f, 0f, true, true, 8.99f, 6f)
            close()
            // Primary shoulders
            moveTo(3f, 19f)
            curveTo(3f, 15.8f, 5.7f, 14f, 9f, 14f)
            curveTo(12.3f, 14f, 15f, 15.8f, 15f, 19f)
            // Secondary head
            moveTo(16f, 7f)
            arcTo(2.5f, 2.5f, 0f, true, true, 15.99f, 7f)
            close()
            // Secondary shoulders
            moveTo(16.5f, 14.3f)
            curveTo(19f, 14.7f, 21f, 16.3f, 21f, 19f)
        }
    }

    val OrgChart: ImageVector by lazy {
        strokeIcon("OrgChart") {
            // Top node
            moveTo(9f, 3f)
            lineTo(15f, 3f)
            lineTo(15f, 8f)
            lineTo(9f, 8f)
            close()
            // Connectors
            moveTo(12f, 8f)
            lineTo(12f, 12f)
            moveTo(6f, 12f)
            lineTo(18f, 12f)
            moveTo(6f, 12f)
            lineTo(6f, 16f)
            moveTo(18f, 12f)
            lineTo(18f, 16f)
            // Left leaf
            moveTo(3f, 16f)
            lineTo(9f, 16f)
            lineTo(9f, 20f)
            lineTo(3f, 20f)
            close()
            // Right leaf
            moveTo(15f, 16f)
            lineTo(21f, 16f)
            lineTo(21f, 20f)
            lineTo(15f, 20f)
            close()
        }
    }

    val Inventory: ImageVector by lazy {
        strokeIcon("Inventory") {
            // Box cube
            moveTo(4f, 7.5f)
            lineTo(12f, 3.5f)
            lineTo(20f, 7.5f)
            lineTo(20f, 16.5f)
            lineTo(12f, 20.5f)
            lineTo(4f, 16.5f)
            close()
            moveTo(4f, 7.5f)
            lineTo(12f, 11.5f)
            lineTo(20f, 7.5f)
            moveTo(12f, 11.5f)
            lineTo(12f, 20.5f)
        }
    }

    val Figures: ImageVector by lazy {
        strokeIcon("Figures") {
            // Stacked muixeranga tower silhouette (3 tiers)
            moveTo(9f, 4f)
            lineTo(15f, 4f)
            lineTo(15f, 8f)
            lineTo(9f, 8f)
            close()
            moveTo(6.5f, 10f)
            lineTo(17.5f, 10f)
            lineTo(17.5f, 14f)
            lineTo(6.5f, 14f)
            close()
            moveTo(4f, 16f)
            lineTo(20f, 16f)
            lineTo(20f, 20f)
            lineTo(4f, 20f)
            close()
        }
    }

    val Documents: ImageVector by lazy {
        strokeIcon("Documents") {
            moveTo(6f, 3f)
            lineTo(14f, 3f)
            lineTo(19f, 8f)
            lineTo(19f, 21f)
            lineTo(6f, 21f)
            close()
            moveTo(14f, 3f)
            lineTo(14f, 8f)
            lineTo(19f, 8f)
            moveTo(9f, 13f)
            lineTo(16f, 13f)
            moveTo(9f, 17f)
            lineTo(14f, 17f)
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            // Center gear ring
            moveTo(12f, 9f)
            arcTo(3f, 3f, 0f, true, true, 11.99f, 9f)
            close()
            // Outer octagonal ring
            moveTo(12f, 4f)
            lineTo(14.5f, 4.7f)
            lineTo(16.8f, 6.2f)
            lineTo(18.5f, 8.5f)
            lineTo(19.5f, 12f)
            lineTo(18.5f, 15.5f)
            lineTo(16.8f, 17.8f)
            lineTo(14.5f, 19.3f)
            lineTo(12f, 20f)
            lineTo(9.5f, 19.3f)
            lineTo(7.2f, 17.8f)
            lineTo(5.5f, 15.5f)
            lineTo(4.5f, 12f)
            lineTo(5.5f, 8.5f)
            lineTo(7.2f, 6.2f)
            lineTo(9.5f, 4.7f)
            close()
        }
    }

    val Menu: ImageVector by lazy {
        strokeIcon("Menu") {
            moveTo(4f, 6f)
            lineTo(20f, 6f)
            moveTo(4f, 12f)
            lineTo(20f, 12f)
            moveTo(4f, 18f)
            lineTo(20f, 18f)
        }
    }

    val Add: ImageVector by lazy {
        strokeIcon("Add") {
            moveTo(12f, 5f)
            lineTo(12f, 19f)
            moveTo(5f, 12f)
            lineTo(19f, 12f)
        }
    }

    val Close: ImageVector by lazy {
        strokeIcon("Close") {
            moveTo(6f, 6f)
            lineTo(18f, 18f)
            moveTo(18f, 6f)
            lineTo(6f, 18f)
        }
    }

    val ChevronDown: ImageVector by lazy {
        strokeIcon("ChevronDown") {
            moveTo(6f, 9f)
            lineTo(12f, 15f)
            lineTo(18f, 9f)
        }
    }

    val ChevronLeft: ImageVector by lazy {
        strokeIcon("ChevronLeft") {
            moveTo(15f, 6f)
            lineTo(9f, 12f)
            lineTo(15f, 18f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            moveTo(9f, 6f)
            lineTo(15f, 12f)
            lineTo(9f, 18f)
        }
    }

    val Person: ImageVector by lazy {
        strokeIcon("Person") {
            moveTo(12f, 5f)
            arcTo(3.5f, 3.5f, 0f, true, true, 11.99f, 5f)
            close()
            moveTo(5f, 19f)
            curveTo(5f, 15.5f, 8f, 13.5f, 12f, 13.5f)
            curveTo(16f, 13.5f, 19f, 15.5f, 19f, 19f)
        }
    }

    val Devices: ImageVector by lazy {
        strokeIcon("Devices") {
            moveTo(4f, 5f)
            lineTo(20f, 5f)
            lineTo(20f, 16f)
            lineTo(4f, 16f)
            close()
            moveTo(2f, 19f)
            lineTo(22f, 19f)
        }
    }

    val Logout: ImageVector by lazy {
        strokeIcon("Logout") {
            moveTo(10f, 4f)
            lineTo(5f, 4f)
            lineTo(5f, 20f)
            lineTo(10f, 20f)
            moveTo(15f, 8f)
            lineTo(20f, 12f)
            lineTo(15f, 16f)
            moveTo(20f, 12f)
            lineTo(9f, 12f)
        }
    }

    val Warning: ImageVector by lazy {
        strokeIcon("Warning") {
            moveTo(12f, 3f)
            lineTo(21f, 19f)
            lineTo(3f, 19f)
            close()
            moveTo(12f, 9f)
            lineTo(12f, 13.5f)
            moveTo(12f, 16.5f)
            lineTo(12f, 17f)
        }
    }

    val Refresh: ImageVector by lazy {
        strokeIcon("Refresh") {
            moveTo(19f, 12f)
            arcTo(7f, 7f, 0f, true, true, 16.8f, 6.9f)
            moveTo(19f, 4f)
            lineTo(19f, 9f)
            lineTo(14f, 9f)
        }
    }

    val Download: ImageVector by lazy {
        strokeIcon("Download") {
            moveTo(12f, 4f)
            lineTo(12f, 15f)
            moveTo(7.5f, 10.5f)
            lineTo(12f, 15f)
            lineTo(16.5f, 10.5f)
            moveTo(4f, 19f)
            lineTo(20f, 19f)
        }
    }

    private inline fun strokeIcon(
        name: String,
        crossinline block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathFillType = PathFillType.NonZero,
        ) {
            block()
        }
    }.build()
}
