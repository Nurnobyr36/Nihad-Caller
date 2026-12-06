package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object AppIcons {
    val Dialpad: ImageVector by lazy {
        vec("Dialpad") {
            circleDots(6f, 4f); circleDots(12f, 4f); circleDots(18f, 4f)
            circleDots(6f, 10f); circleDots(12f, 10f); circleDots(18f, 10f)
            circleDots(6f, 16f); circleDots(12f, 16f); circleDots(18f, 16f)
            circleDots(12f, 21f)
        }
    }

    val Contacts: ImageVector by lazy {
        vec("Contacts") {
            moveTo(20f, 0f); horizontalLineTo(4f); verticalLineTo(2f); horizontalLineTo(20f); close()
            moveTo(4f, 24f); horizontalLineTo(20f); verticalLineTo(22f); horizontalLineTo(4f); close()
            moveTo(20f, 4f); horizontalLineTo(4f); curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f); verticalLineTo(18f)
            curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f); horizontalLineTo(20f); curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f)
            verticalLineTo(6f); curveTo(22f, 4.9f, 21.1f, 4f, 20f, 4f); close()
            moveTo(12f, 6.75f); curveTo(13.24f, 6.75f, 14.25f, 7.76f, 14.25f, 9f)
            reflectiveCurveTo(13.24f, 11.25f, 12f, 11.25f); reflectiveCurveTo(9.75f, 10.24f, 9.75f, 9f)
            reflectiveCurveTo(10.76f, 6.75f, 12f, 6.75f); close()
            moveTo(17f, 17f); horizontalLineTo(7f); verticalLineTo(15.5f)
            curveTo(7f, 13.84f, 10.33f, 13f, 12f, 13f); reflectiveCurveTo(17f, 13.84f, 17f, 15.5f); close()
        }
    }

    val Forum: ImageVector by lazy {
        vec("Forum") {
            moveTo(21f, 6f); horizontalLineTo(19f); verticalLineTo(15f); horizontalLineTo(6f); verticalLineTo(17f)
            curveTo(6f, 17.55f, 6.45f, 18f, 7f, 18f); horizontalLineTo(18f); lineTo(22f, 22f); verticalLineTo(7f)
            curveTo(22f, 6.45f, 21.55f, 6f, 21f, 6f); close()
            moveTo(17f, 12f); verticalLineTo(3f); curveTo(17f, 2.45f, 16.55f, 2f, 16f, 2f)
            horizontalLineTo(3f); curveTo(2.45f, 2f, 2f, 2.45f, 2f, 3f); verticalLineTo(17f); lineTo(6f, 13f)
            horizontalLineTo(16f); curveTo(16.55f, 13f, 17f, 12.55f, 17f, 12f); close()
        }
    }

    val LockOpen: ImageVector by lazy {
        vec("LockOpen") {
            moveTo(12f, 17f); curveTo(13.1f, 17f, 14f, 16.1f, 14f, 15f); reflectiveCurveTo(13.1f, 13f, 12f, 13f)
            reflectiveCurveTo(10f, 13.9f, 10f, 15f); reflectiveCurveTo(10.9f, 17f, 12f, 17f); close()
            moveTo(18f, 8f); horizontalLineTo(17f); verticalLineTo(6f); curveTo(17f, 3.24f, 14.76f, 1f, 12f, 1f)
            reflectiveCurveTo(7f, 3.24f, 7f, 6f); horizontalLineTo(8.9f); curveTo(8.9f, 4.29f, 10.29f, 2.9f, 12f, 2.9f)
            reflectiveCurveTo(15.1f, 4.29f, 15.1f, 6f); verticalLineTo(8f); horizontalLineTo(6f)
            curveTo(4.9f, 8f, 4f, 8.9f, 4f, 10f); verticalLineTo(20f); curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f)
            horizontalLineTo(18f); curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f); verticalLineTo(10f)
            curveTo(20f, 8.9f, 19.1f, 8f, 18f, 8f); close()
            moveTo(18f, 20f); horizontalLineTo(6f); verticalLineTo(10f); horizontalLineTo(18f); close()
        }
    }

    val Mic: ImageVector by lazy {
        vec("Mic") {
            moveTo(12f, 14f); curveTo(13.66f, 14f, 15f, 12.66f, 15f, 11f); verticalLineTo(5f)
            curveTo(15f, 3.34f, 13.66f, 2f, 12f, 2f); reflectiveCurveTo(9f, 3.34f, 9f, 5f)
            verticalLineTo(11f); curveTo(9f, 12.66f, 10.34f, 14f, 12f, 14f); close()
            moveTo(17.3f, 11f); curveTo(17.3f, 14f, 14.76f, 16.1f, 12f, 16.1f); reflectiveCurveTo(6.7f, 14f, 6.7f, 11f)
            horizontalLineTo(5f); curveTo(5f, 14.41f, 7.72f, 17.23f, 11f, 17.72f); verticalLineTo(21f)
            horizontalLineTo(13f); verticalLineTo(17.72f); curveTo(16.28f, 17.24f, 19f, 14.42f, 19f, 11f); close()
        }
    }

    val MicOff: ImageVector by lazy {
        vec("MicOff") {
            moveTo(19f, 11f); horizontalLineTo(17.3f); curveTo(17.3f, 11.74f, 17.14f, 12.43f, 16.87f, 13.05f)
            lineTo(18.1f, 14.28f); curveTo(18.66f, 13.3f, 19f, 12.19f, 19f, 11f); close()
            moveTo(15f, 11f); lineTo(15f, 5f); curveTo(15f, 3.34f, 13.66f, 2f, 12f, 2f)
            curveTo(10.46f, 2f, 9.21f, 3.16f, 9.03f, 4.65f); lineTo(14.98f, 10.6f)
            curveTo(14.99f, 10.73f, 15f, 10.87f, 15f, 11f); close()
            moveTo(4.27f, 3f); lineTo(3f, 4.27f); lineTo(9f, 10.27f); verticalLineTo(11f)
            curveTo(9f, 12.66f, 10.34f, 14f, 12f, 14f); curveTo(12.23f, 14f, 12.45f, 13.97f, 12.66f, 13.92f)
            lineTo(14.32f, 15.58f); curveTo(13.61f, 15.9f, 12.82f, 16.1f, 12f, 16.1f)
            curveTo(9.24f, 16.1f, 6.7f, 14f, 6.7f, 11f); horizontalLineTo(5f)
            curveTo(5f, 14.41f, 7.72f, 17.23f, 11f, 17.72f); verticalLineTo(21f); horizontalLineTo(13f)
            verticalLineTo(17.72f); curveTo(13.9f, 17.58f, 14.77f, 17.27f, 15.54f, 16.82f)
            lineTo(19.73f, 21f); lineTo(21f, 19.73f); close()
        }
    }

    val CallEnd: ImageVector by lazy {
        vec("CallEnd") {
            moveTo(12f, 9f); curveTo(10.4f, 9f, 8.85f, 9.25f, 7.4f, 9.72f); verticalLineTo(12.82f)
            curveTo(7.4f, 13.21f, 7.17f, 13.56f, 6.84f, 13.72f); curveTo(5.86f, 14.21f, 4.97f, 14.84f, 4.18f, 15.57f)
            curveTo(4f, 15.75f, 3.75f, 15.85f, 3.48f, 15.85f); curveTo(3.2f, 15.85f, 2.95f, 15.74f, 2.77f, 15.56f)
            lineTo(0.29f, 13.08f); curveTo(0.11f, 12.9f, 0f, 12.65f, 0f, 12.37f)
            curveTo(0f, 12.09f, 0.11f, 11.84f, 0.29f, 11.66f); curveTo(3.34f, 8.78f, 7.46f, 7f, 12f, 7f)
            reflectiveCurveTo(20.66f, 8.78f, 23.71f, 11.66f); curveTo(23.89f, 11.84f, 24f, 12.09f, 24f, 12.37f)
            curveTo(24f, 12.65f, 23.89f, 12.9f, 23.71f, 13.08f); lineTo(21.23f, 15.56f)
            curveTo(21.05f, 15.74f, 20.8f, 15.85f, 20.52f, 15.85f); curveTo(20.25f, 15.85f, 20f, 15.74f, 19.82f, 15.57f)
            curveTo(19.03f, 14.84f, 18.14f, 14.21f, 17.16f, 13.72f); curveTo(16.83f, 13.56f, 16.6f, 13.21f, 16.6f, 12.82f)
            verticalLineTo(9.72f); curveTo(15.15f, 9.25f, 13.6f, 9f, 12f, 9f); close()
        }
    }

    val CallMade: ImageVector by lazy {
        vec("CallMade", autoMirror = true) {
            moveTo(9f, 5f); verticalLineTo(7f); horizontalLineTo(15.59f); lineTo(4f, 18.59f); lineTo(5.41f, 20f)
            lineTo(17f, 8.41f); verticalLineTo(15f); horizontalLineTo(19f); verticalLineTo(5f); close()
        }
    }

    val CallReceived: ImageVector by lazy {
        vec("CallReceived", autoMirror = true) {
            moveTo(20f, 5.41f); lineTo(18.59f, 4f); lineTo(7f, 15.59f); verticalLineTo(9f); horizontalLineTo(5f)
            verticalLineTo(19f); horizontalLineTo(15f); verticalLineTo(17f); horizontalLineTo(8.41f); close()
        }
    }

    val CallMissed: ImageVector by lazy {
        vec("CallMissed", autoMirror = true) {
            moveTo(19.59f, 7f); lineTo(12f, 14.59f); lineTo(6.41f, 9f); horizontalLineTo(11f); verticalLineTo(7f)
            horizontalLineTo(3f); verticalLineTo(15f); horizontalLineTo(5f); verticalLineTo(10.41f)
            lineTo(12f, 17.41f); lineTo(21f, 8.41f); close()
        }
    }

    val Backspace: ImageVector by lazy {
        vec("Backspace", autoMirror = true) {
            moveTo(22f, 3f); horizontalLineTo(7f); curveTo(6.31f, 3f, 5.77f, 3.35f, 5.41f, 3.88f)
            lineTo(0f, 12f); lineTo(5.41f, 20.11f); curveTo(5.77f, 20.64f, 6.31f, 21f, 7f, 21f)
            horizontalLineTo(22f); curveTo(23.1f, 21f, 24f, 20.1f, 24f, 19f); verticalLineTo(5f)
            curveTo(24f, 3.9f, 23.1f, 3f, 22f, 3f); close()
            moveTo(19f, 15.59f); lineTo(17.59f, 17f); lineTo(14f, 13.41f); lineTo(10.41f, 17f)
            lineTo(9f, 15.59f); lineTo(12.59f, 12f); lineTo(9f, 8.41f); lineTo(10.41f, 7f)
            lineTo(14f, 10.59f); lineTo(17.59f, 7f); lineTo(19f, 8.41f); lineTo(15.41f, 12f); close()
        }
    }

    val Message: ImageVector by lazy {
        vec("Message") {
            moveTo(20f, 2f); horizontalLineTo(4f); curveTo(2.9f, 2f, 2.01f, 2.9f, 2.01f, 4f); lineTo(2f, 22f)
            lineTo(6f, 18f); horizontalLineTo(20f); curveTo(21.1f, 18f, 22f, 17.1f, 22f, 16f); verticalLineTo(4f)
            curveTo(22f, 2.9f, 21.1f, 2f, 20f, 2f); close()
            moveTo(18f, 14f); horizontalLineTo(6f); verticalLineTo(12f); horizontalLineTo(18f); close()
            moveTo(18f, 11f); horizontalLineTo(6f); verticalLineTo(9f); horizontalLineTo(18f); close()
            moveTo(18f, 8f); horizontalLineTo(6f); verticalLineTo(6f); horizontalLineTo(18f); close()
        }
    }

    val AccountBalanceWallet: ImageVector by lazy {
        vec("AccountBalanceWallet") {
            moveTo(21f, 18f); verticalLineTo(19f); curveTo(21f, 20.1f, 20.1f, 21f, 19f, 21f)
            horizontalLineTo(5f); curveTo(3.89f, 21f, 3f, 20.1f, 3f, 19f); verticalLineTo(5f)
            curveTo(3f, 3.9f, 3.89f, 3f, 5f, 3f); horizontalLineTo(19f); curveTo(20.1f, 3f, 21f, 3.9f, 21f, 5f)
            verticalLineTo(6f); horizontalLineTo(12f); curveTo(10.89f, 6f, 10f, 6.9f, 10f, 8f)
            verticalLineTo(16f); curveTo(10f, 17.1f, 10.89f, 18f, 12f, 18f); horizontalLineTo(21f); close()
            moveTo(12f, 16f); horizontalLineTo(22f); verticalLineTo(8f); horizontalLineTo(12f); close()
            circleDots(16f, 12f, 1.5f)
        }
    }

    val Block: ImageVector by lazy {
        vec("Block") {
            moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveTo(6.48f, 22f, 12f, 22f)
            reflectiveCurveTo(22f, 17.52f, 22f, 12f); reflectiveCurveTo(17.52f, 2f, 12f, 2f); close()
            moveTo(4f, 12f); curveTo(4f, 7.58f, 7.58f, 4f, 12f, 4f); curveTo(13.85f, 4f, 15.55f, 4.63f, 16.9f, 5.69f)
            lineTo(5.69f, 16.9f); curveTo(4.63f, 15.55f, 4f, 13.85f, 4f, 12f); close()
            moveTo(12f, 20f); curveTo(10.15f, 20f, 8.45f, 19.37f, 7.1f, 18.31f); lineTo(18.31f, 7.1f)
            curveTo(19.37f, 8.45f, 20f, 10.15f, 20f, 12f); curveTo(20f, 16.42f, 16.42f, 20f, 12f, 20f); close()
        }
    }

    val ContentCopy: ImageVector by lazy {
        vec("ContentCopy") {
            moveTo(16f, 1f); horizontalLineTo(4f); curveTo(2.9f, 1f, 2f, 1.9f, 2f, 3f); verticalLineTo(17f)
            horizontalLineTo(4f); verticalLineTo(3f); horizontalLineTo(16f); close()
            moveTo(19f, 5f); horizontalLineTo(8f); curveTo(6.9f, 5f, 6f, 5.9f, 6f, 7f); verticalLineTo(21f)
            curveTo(6f, 22.1f, 6.9f, 23f, 8f, 23f); horizontalLineTo(19f); curveTo(20.1f, 23f, 21f, 22.1f, 21f, 21f)
            verticalLineTo(7f); curveTo(21f, 5.9f, 20.1f, 5f, 19f, 5f); close()
            moveTo(19f, 21f); horizontalLineTo(8f); verticalLineTo(7f); horizontalLineTo(19f); close()
        }
    }

    val ContentPaste: ImageVector by lazy {
        vec("ContentPaste") {
            moveTo(19f, 2f); horizontalLineTo(14.82f); curveTo(14.4f, 0.84f, 13.3f, 0f, 12f, 0f)
            reflectiveCurveTo(9.6f, 0.84f, 9.18f, 2f); horizontalLineTo(5f); curveTo(3.9f, 2f, 3f, 2.9f, 3f, 4f)
            verticalLineTo(20f); curveTo(3f, 21.1f, 3.9f, 22f, 5f, 22f); horizontalLineTo(19f)
            curveTo(20.1f, 22f, 21f, 21.1f, 21f, 20f); verticalLineTo(4f); curveTo(21f, 2.9f, 20.1f, 2f, 19f, 2f); close()
            moveTo(12f, 2f); curveTo(12.55f, 2f, 13f, 2.45f, 13f, 3f); reflectiveCurveTo(12.55f, 4f, 12f, 4f)
            reflectiveCurveTo(11f, 3.55f, 11f, 3f); reflectiveCurveTo(11.45f, 2f, 12f, 2f); close()
            moveTo(19f, 20f); horizontalLineTo(5f); verticalLineTo(4f); horizontalLineTo(7f); verticalLineTo(7f)
            horizontalLineTo(17f); verticalLineTo(4f); horizontalLineTo(19f); close()
        }
    }

    val FiberManualRecord: ImageVector by lazy {
        vec("FiberManualRecord") {
            circleDots(12f, 12f, 8f)
        }
    }

    val Language: ImageVector by lazy {
        vec("Language") {
            moveTo(11.99f, 2f); curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveTo(6.47f, 22f, 11.99f, 22f)
            curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f); reflectiveCurveTo(17.52f, 2f, 11.99f, 2f); close()
            moveTo(18.92f, 8f); horizontalLineTo(15.97f); curveTo(15.65f, 6.75f, 15.19f, 5.55f, 14.59f, 4.44f)
            curveTo(16.43f, 5.07f, 17.96f, 6.35f, 18.92f, 8f); close()
            moveTo(12f, 4.04f); curveTo(12.83f, 5.24f, 13.48f, 6.57f, 13.91f, 8f); horizontalLineTo(10.09f)
            curveTo(10.52f, 6.57f, 11.17f, 5.24f, 12f, 4.04f); close()
            moveTo(4.26f, 14f); curveTo(4.1f, 13.36f, 4f, 12.69f, 4f, 12f); reflectiveCurveTo(4.1f, 10.64f, 4.26f, 10f)
            horizontalLineTo(7.64f); curveTo(7.56f, 10.66f, 7.5f, 11.32f, 7.5f, 12f)
            reflectiveCurveTo(7.56f, 13.34f, 7.64f, 14f); close()
            moveTo(5.08f, 16f); horizontalLineTo(8.03f); curveTo(8.35f, 17.25f, 8.81f, 18.45f, 9.41f, 19.56f)
            curveTo(7.57f, 18.93f, 6.04f, 17.66f, 5.08f, 16f); close()
            moveTo(8.03f, 8f); horizontalLineTo(5.08f); curveTo(6.04f, 6.34f, 7.57f, 5.07f, 9.41f, 4.44f)
            curveTo(8.81f, 5.55f, 8.35f, 6.75f, 8.03f, 8f); close()
            moveTo(12f, 19.96f); curveTo(11.17f, 18.76f, 10.52f, 17.43f, 10.09f, 16f); horizontalLineTo(13.91f)
            curveTo(13.48f, 17.43f, 12.83f, 18.76f, 12f, 19.96f); close()
            moveTo(14.34f, 14f); horizontalLineTo(9.66f); curveTo(9.57f, 13.34f, 9.5f, 12.68f, 9.5f, 12f)
            reflectiveCurveTo(9.57f, 10.65f, 9.66f, 10f); horizontalLineTo(14.34f)
            curveTo(14.43f, 10.65f, 14.5f, 11.32f, 14.5f, 12f); reflectiveCurveTo(14.43f, 13.34f, 14.34f, 14f); close()
            moveTo(14.59f, 19.56f); curveTo(15.19f, 18.45f, 15.65f, 17.25f, 15.97f, 16f); horizontalLineTo(18.92f)
            curveTo(17.96f, 17.65f, 16.43f, 18.93f, 14.59f, 19.56f); close()
            moveTo(16.36f, 14f); curveTo(16.44f, 13.34f, 16.5f, 12.68f, 16.5f, 12f)
            reflectiveCurveTo(16.44f, 10.66f, 16.36f, 10f); horizontalLineTo(19.74f)
            curveTo(19.9f, 10.64f, 20f, 11.31f, 20f, 12f); reflectiveCurveTo(19.9f, 13.36f, 19.74f, 14f); close()
        }
    }

    val PersonAdd: ImageVector by lazy {
        vec("PersonAdd") {
            moveTo(15f, 12f); curveTo(17.21f, 12f, 19f, 10.21f, 19f, 8f); reflectiveCurveTo(17.21f, 4f, 15f, 4f)
            reflectiveCurveTo(11f, 5.79f, 11f, 8f); reflectiveCurveTo(12.79f, 12f, 15f, 12f); close()
            moveTo(6f, 10f); verticalLineTo(7f); horizontalLineTo(4f); verticalLineTo(10f); horizontalLineTo(1f)
            verticalLineTo(12f); horizontalLineTo(4f); verticalLineTo(15f); horizontalLineTo(6f); verticalLineTo(12f)
            horizontalLineTo(9f); verticalLineTo(10f); close()
            moveTo(15f, 14f); curveTo(12.33f, 14f, 7f, 15.34f, 7f, 18f); verticalLineTo(20f); horizontalLineTo(23f)
            verticalLineTo(18f); curveTo(23f, 15.34f, 17.67f, 14f, 15f, 14f); close()
        }
    }

    val PhoneInTalk: ImageVector by lazy {
        vec("PhoneInTalk") {
            moveTo(20f, 15.5f); curveTo(18.75f, 15.5f, 17.55f, 15.3f, 16.43f, 14.93f)
            curveTo(16.08f, 14.82f, 15.69f, 14.9f, 15.41f, 15.17f); lineTo(13.21f, 17.37f)
            curveTo(10.38f, 15.93f, 8.06f, 13.62f, 6.62f, 10.78f); lineTo(8.82f, 8.57f)
            curveTo(9.1f, 8.31f, 9.18f, 7.92f, 9.07f, 7.57f); curveTo(8.7f, 6.45f, 8.5f, 5.25f, 8.5f, 4f)
            curveTo(8.5f, 3.45f, 8.05f, 3f, 7.5f, 3f); horizontalLineTo(4f); curveTo(3.45f, 3f, 3f, 3.45f, 3f, 4f)
            curveTo(3f, 13.39f, 10.61f, 21f, 20f, 21f); curveTo(20.55f, 21f, 21f, 20.55f, 21f, 20f)
            verticalLineTo(16.5f); curveTo(21f, 15.95f, 20.55f, 15.5f, 20f, 15.5f); close()
            moveTo(19f, 12f); horizontalLineTo(21f); curveTo(21f, 7.03f, 16.97f, 3f, 12f, 3f)
            verticalLineTo(5f); curveTo(15.87f, 5f, 19f, 8.13f, 19f, 12f); close()
            moveTo(15f, 12f); horizontalLineTo(17f); curveTo(17f, 9.24f, 14.76f, 7f, 12f, 7f)
            verticalLineTo(9f); curveTo(13.66f, 9f, 15f, 10.34f, 15f, 12f); close()
        }
    }

    val SimCard: ImageVector by lazy {
        vec("SimCard") {
            moveTo(19.99f, 4f); curveTo(19.99f, 2.9f, 19.1f, 2f, 18f, 2f); horizontalLineTo(10f); lineTo(4f, 8f)
            verticalLineTo(20f); curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f); horizontalLineTo(18.01f)
            curveTo(19.11f, 22f, 20f, 21.1f, 20f, 20f); close()
            moveTo(9f, 19f); horizontalLineTo(7f); verticalLineTo(17f); horizontalLineTo(9f); close()
            moveTo(17f, 19f); horizontalLineTo(15f); verticalLineTo(17f); horizontalLineTo(17f); close()
            moveTo(9f, 15f); horizontalLineTo(7f); verticalLineTo(11f); horizontalLineTo(9f); close()
            moveTo(13f, 19f); horizontalLineTo(11f); verticalLineTo(15f); horizontalLineTo(13f); close()
            moveTo(13f, 13f); horizontalLineTo(11f); verticalLineTo(11f); horizontalLineTo(13f); close()
            moveTo(17f, 15f); horizontalLineTo(15f); verticalLineTo(11f); horizontalLineTo(17f); close()
        }
    }

    val SwapHoriz: ImageVector by lazy {
        vec("SwapHoriz") {
            moveTo(6.99f, 11f); lineTo(3f, 15f); lineTo(6.99f, 19f); verticalLineTo(16f); horizontalLineTo(14f)
            verticalLineTo(14f); horizontalLineTo(6.99f); close()
            moveTo(21f, 9f); lineTo(17.01f, 5f); verticalLineTo(8f); horizontalLineTo(10f); verticalLineTo(10f)
            horizontalLineTo(17.01f); verticalLineTo(13f); close()
        }
    }

    val AddComment: ImageVector by lazy {
        vec("AddComment") {
            moveTo(21.99f, 4f); curveTo(21.99f, 2.9f, 21.1f, 2f, 20f, 2f); horizontalLineTo(4f)
            curveTo(2.9f, 2f, 2f, 2.9f, 2f, 4f); verticalLineTo(16f); curveTo(2f, 17.1f, 2.9f, 18f, 4f, 18f)
            horizontalLineTo(18f); lineTo(22f, 22f); close()
            moveTo(17f, 11f); horizontalLineTo(13f); verticalLineTo(15f); horizontalLineTo(11f); verticalLineTo(11f)
            horizontalLineTo(7f); verticalLineTo(9f); horizontalLineTo(11f); verticalLineTo(5f); horizontalLineTo(13f)
            verticalLineTo(9f); horizontalLineTo(17f); close()
        }
    }

    val DeleteSweep: ImageVector by lazy {
        vec("DeleteSweep") {
            moveTo(15f, 16f); horizontalLineTo(19f); verticalLineTo(18f); horizontalLineTo(15f); close()
            moveTo(15f, 8f); horizontalLineTo(22f); verticalLineTo(10f); horizontalLineTo(15f); close()
            moveTo(15f, 12f); horizontalLineTo(21f); verticalLineTo(14f); horizontalLineTo(15f); close()
            moveTo(3f, 18f); curveTo(3f, 19.1f, 3.9f, 20f, 5f, 20f); horizontalLineTo(11f)
            curveTo(12.1f, 20f, 13f, 19.1f, 13f, 18f); verticalLineTo(8f); horizontalLineTo(3f); close()
            moveTo(14f, 5f); horizontalLineTo(11f); lineTo(10f, 4f); horizontalLineTo(6f); lineTo(5f, 5f)
            horizontalLineTo(2f); verticalLineTo(7f); horizontalLineTo(14f); close()
        }
    }

    val DoneAll: ImageVector by lazy {
        vec("DoneAll") {
            moveTo(18f, 7f); lineTo(16.59f, 5.59f); lineTo(10.25f, 11.93f); lineTo(11.66f, 13.34f); close()
            moveTo(22.24f, 5.59f); lineTo(11.66f, 16.17f); lineTo(7.48f, 12f); lineTo(6.07f, 13.41f)
            lineTo(11.66f, 19f); lineTo(23.66f, 7f); close()
            moveTo(0.41f, 13.41f); lineTo(6f, 19f); lineTo(7.41f, 17.59f); lineTo(1.83f, 12f); close()
        }
    }

    val ErrorOutline: ImageVector by lazy {
        vec("ErrorOutline") {
            moveTo(11f, 15f); horizontalLineTo(13f); verticalLineTo(17f); horizontalLineTo(11f); close()
            moveTo(11f, 7f); horizontalLineTo(13f); verticalLineTo(13f); horizontalLineTo(11f); close()
            moveTo(11.99f, 2f); curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveTo(6.47f, 22f, 11.99f, 22f)
            curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f); reflectiveCurveTo(17.52f, 2f, 11.99f, 2f); close()
            moveTo(12f, 20f); curveTo(7.58f, 20f, 4f, 16.42f, 4f, 12f); reflectiveCurveTo(7.58f, 4f, 12f, 4f)
            reflectiveCurveTo(20f, 7.58f, 20f, 12f); reflectiveCurveTo(16.42f, 20f, 12f, 20f); close()
        }
    }

    val Schedule: ImageVector by lazy {
        vec("Schedule") {
            moveTo(11.99f, 2f); curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveTo(6.47f, 22f, 11.99f, 22f)
            curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f); reflectiveCurveTo(17.52f, 2f, 11.99f, 2f); close()
            moveTo(12f, 20f); curveTo(7.58f, 20f, 4f, 16.42f, 4f, 12f); reflectiveCurveTo(7.58f, 4f, 12f, 4f)
            reflectiveCurveTo(20f, 7.58f, 20f, 12f); reflectiveCurveTo(16.42f, 20f, 12f, 20f); close()
            moveTo(12.5f, 7f); horizontalLineTo(11f); verticalLineTo(13f); lineTo(16.25f, 16.15f)
            lineTo(17f, 14.92f); lineTo(12.5f, 12.25f); close()
        }
    }

    val Speed: ImageVector by lazy {
        vec("Speed") {
            moveTo(20.38f, 8.57f); lineTo(18.74f, 10.21f); curveTo(19.0f, 10.89f, 19.16f, 11.62f, 19.2f, 12.39f)
            horizontalLineTo(21.2f); curveTo(21.15f, 10.97f, 20.86f, 9.67f, 20.38f, 8.57f); close()
            moveTo(12f, 4f); curveTo(7.03f, 4f, 3f, 8.03f, 3f, 13f); curveTo(3f, 15.48f, 4f, 17.73f, 5.62f, 19.36f)
            lineTo(7.04f, 17.94f); curveTo(5.78f, 16.68f, 5f, 14.93f, 5f, 13f); curveTo(5f, 9.13f, 8.13f, 6f, 12f, 6f)
            curveTo(13.93f, 6f, 15.68f, 6.78f, 16.95f, 8.05f); lineTo(18.36f, 6.64f)
            curveTo(16.73f, 5.01f, 14.48f, 4f, 12f, 4f); close()
            moveTo(10.59f, 15.41f); curveTo(11.37f, 16.19f, 12.63f, 16.19f, 13.41f, 15.41f)
            lineTo(17.66f, 8.34f); lineTo(10.59f, 12.59f); curveTo(9.81f, 13.37f, 9.81f, 14.63f, 10.59f, 15.41f); close()
        }
    }

    val EditNote: ImageVector by lazy {
        vec("EditNote", autoMirror = true) {
            moveTo(3f, 10f); horizontalLineTo(14f); verticalLineTo(12f); horizontalLineTo(3f); close()
            moveTo(3f, 6f); horizontalLineTo(14f); verticalLineTo(8f); horizontalLineTo(3f); close()
            moveTo(3f, 14f); horizontalLineTo(10f); verticalLineTo(16f); horizontalLineTo(3f); close()
            moveTo(17.7f, 13.3f); lineTo(19.1f, 14.7f); lineTo(14.1f, 19.7f); horizontalLineTo(12.7f)
            verticalLineTo(18.3f); close()
            moveTo(20.6f, 13.2f); lineTo(19.2f, 11.8f); curveTo(18.9f, 11.5f, 18.4f, 11.5f, 18.1f, 11.8f)
            lineTo(17.1f, 12.8f); lineTo(19.6f, 15.3f); lineTo(20.6f, 14.3f)
            curveTo(20.9f, 14f, 20.9f, 13.5f, 20.6f, 13.2f); close()
        }
    }

    val Fingerprint: ImageVector by lazy {
        vec("Fingerprint") {
            moveTo(12f, 2f); curveTo(7.58f, 2f, 4f, 5.58f, 4f, 10f); verticalLineTo(14f); horizontalLineTo(6f)
            verticalLineTo(10f); curveTo(6f, 6.69f, 8.69f, 4f, 12f, 4f); reflectiveCurveTo(18f, 6.69f, 18f, 10f)
            verticalLineTo(15f); horizontalLineTo(20f); verticalLineTo(10f); curveTo(20f, 5.58f, 16.42f, 2f, 12f, 2f); close()
            moveTo(12f, 6f); curveTo(9.79f, 6f, 8f, 7.79f, 8f, 10f); verticalLineTo(18f); horizontalLineTo(10f)
            verticalLineTo(10f); curveTo(10f, 8.9f, 10.9f, 8f, 12f, 8f); reflectiveCurveTo(14f, 8.9f, 14f, 10f)
            verticalLineTo(18f); horizontalLineTo(16f); verticalLineTo(10f); curveTo(16f, 7.79f, 14.21f, 6f, 12f, 6f); close()
            moveTo(11f, 11f); horizontalLineTo(13f); verticalLineTo(21f); horizontalLineTo(11f); close()
        }
    }

    val Pause: ImageVector by lazy {
        vec("Pause") {
            moveTo(6f, 19f); horizontalLineTo(10f); verticalLineTo(5f); horizontalLineTo(6f); close()
            moveTo(14f, 5f); verticalLineTo(19f); horizontalLineTo(18f); verticalLineTo(5f); close()
        }
    }

    val Shield: ImageVector by lazy {
        vec("Shield") {
            moveTo(12f, 1f); lineTo(3f, 5f); verticalLineTo(11f); curveTo(3f, 16.55f, 6.84f, 21.74f, 12f, 23f)
            curveTo(17.16f, 21.74f, 21f, 16.55f, 21f, 11f); verticalLineTo(5f); close()
        }
    }

    val Stop: ImageVector by lazy {
        vec("Stop") {
            moveTo(6f, 6f); horizontalLineTo(18f); verticalLineTo(18f); horizontalLineTo(6f); close()
        }
    }

    val CloudUpload: ImageVector by lazy {
        vec("CloudUpload") {
            moveTo(19.35f, 10.04f); curveTo(18.67f, 6.59f, 15.64f, 4f, 12f, 4f)
            curveTo(9.11f, 4f, 6.6f, 5.64f, 5.35f, 8.04f); curveTo(2.34f, 8.36f, 0f, 10.91f, 0f, 14f)
            curveTo(0f, 17.31f, 2.69f, 20f, 6f, 20f); horizontalLineTo(19f)
            curveTo(21.76f, 20f, 24f, 17.76f, 24f, 15f); curveTo(24f, 12.36f, 21.95f, 10.22f, 19.35f, 10.04f); close()
            moveTo(14f, 13f); verticalLineTo(17f); horizontalLineTo(10f); verticalLineTo(13f)
            horizontalLineTo(7f); lineTo(12f, 8f); lineTo(17f, 13f); close()
        }
    }

    val Palette: ImageVector by lazy {
        vec("Palette") {
            moveTo(12f, 3f); curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f); reflectiveCurveTo(7.03f, 21f, 12f, 21f)
            curveTo(12.83f, 21f, 13.5f, 20.33f, 13.5f, 19.5f); curveTo(13.5f, 19.11f, 13.35f, 18.76f, 13.11f, 18.49f)
            curveTo(12.88f, 18.23f, 12.73f, 17.88f, 12.73f, 17.49f); curveTo(12.73f, 16.66f, 13.4f, 15.99f, 14.23f, 15.99f)
            horizontalLineTo(16f); curveTo(18.76f, 15.99f, 21f, 13.75f, 21f, 10.99f)
            curveTo(21f, 6.57f, 16.97f, 3f, 12f, 3f); close()
            circleDots(6.5f, 11.5f, 1.5f); circleDots(9.5f, 7.5f, 1.5f)
            circleDots(14.5f, 7.5f, 1.5f); circleDots(17.5f, 11.5f, 1.5f)
        }
    }

    val PhoneAndroid: ImageVector by lazy {
        vec("PhoneAndroid") {
            moveTo(16f, 1f); horizontalLineTo(8f); curveTo(6.34f, 1f, 5f, 2.34f, 5f, 4f); verticalLineTo(20f)
            curveTo(5f, 21.66f, 6.34f, 23f, 8f, 23f); horizontalLineTo(16f); curveTo(17.66f, 23f, 19f, 21.66f, 19f, 20f)
            verticalLineTo(4f); curveTo(19f, 2.34f, 17.66f, 1f, 16f, 1f); close()
            moveTo(14f, 21f); horizontalLineTo(10f); verticalLineTo(20f); horizontalLineTo(14f); close()
            moveTo(17.25f, 18f); horizontalLineTo(6.75f); verticalLineTo(4f); horizontalLineTo(17.25f); close()
        }
    }

    val Restore: ImageVector by lazy {
        vec("Restore") {
            moveTo(13f, 3f); curveTo(8.03f, 3f, 4f, 7.03f, 4f, 12f); horizontalLineTo(1f); lineTo(4.89f, 15.89f)
            lineTo(4.96f, 16.03f); lineTo(9f, 12f); horizontalLineTo(6f); curveTo(6f, 8.13f, 9.13f, 5f, 13f, 5f)
            reflectiveCurveTo(20f, 8.13f, 20f, 12f); reflectiveCurveTo(16.87f, 19f, 13f, 19f)
            curveTo(11.07f, 19f, 9.32f, 18.21f, 8.06f, 16.94f); lineTo(6.64f, 18.36f)
            curveTo(8.27f, 19.99f, 10.51f, 21f, 13f, 21f); curveTo(17.97f, 21f, 22f, 16.97f, 22f, 12f)
            reflectiveCurveTo(17.97f, 3f, 13f, 3f); close()
            moveTo(12f, 8f); verticalLineTo(13f); lineTo(16.28f, 15.54f); lineTo(17f, 14.33f)
            lineTo(13.5f, 12.25f); verticalLineTo(8f); close()
        }
    }

    val Route: ImageVector by lazy {
        vec("Route") {
            moveTo(19f, 15.18f); verticalLineTo(7f); curveTo(19f, 4.79f, 17.21f, 3f, 15f, 3f)
            reflectiveCurveTo(11f, 4.79f, 11f, 7f); verticalLineTo(17f); curveTo(11f, 18.1f, 10.1f, 19f, 9f, 19f)
            reflectiveCurveTo(7f, 18.1f, 7f, 17f); verticalLineTo(8.82f); curveTo(8.16f, 8.4f, 9f, 7.3f, 9f, 6f)
            curveTo(9f, 4.34f, 7.66f, 3f, 6f, 3f); reflectiveCurveTo(3f, 4.34f, 3f, 6f)
            curveTo(3f, 7.3f, 3.84f, 8.4f, 5f, 8.82f); verticalLineTo(17f); curveTo(5f, 19.21f, 6.79f, 21f, 9f, 21f)
            reflectiveCurveTo(13f, 19.21f, 13f, 17f); verticalLineTo(7f); curveTo(13f, 5.9f, 13.9f, 5f, 15f, 5f)
            reflectiveCurveTo(17f, 5.9f, 17f, 7f); verticalLineTo(15.18f); curveTo(15.84f, 15.6f, 15f, 16.7f, 15f, 18f)
            curveTo(15f, 19.66f, 16.34f, 21f, 18f, 21f); reflectiveCurveTo(21f, 19.66f, 21f, 18f)
            curveTo(21f, 16.7f, 20.16f, 15.6f, 19f, 15.18f); close()
        }
    }

    val Security: ImageVector by lazy {
        vec("Security") {
            moveTo(12f, 1f); lineTo(3f, 5f); verticalLineTo(11f); curveTo(3f, 16.55f, 6.84f, 21.74f, 12f, 23f)
            curveTo(17.16f, 21.74f, 21f, 16.55f, 21f, 11f); verticalLineTo(5f); close()
            moveTo(12f, 11.99f); horizontalLineTo(19f); curveTo(18.47f, 16.11f, 15.72f, 19.78f, 12f, 20.93f)
            verticalLineTo(12f); horizontalLineTo(5f); verticalLineTo(6.3f); lineTo(12f, 3.19f); close()
        }
    }

    val SettingsVoice: ImageVector by lazy {
        vec("SettingsVoice") {
            moveTo(12f, 13f); curveTo(13.66f, 13f, 14.99f, 11.66f, 14.99f, 10f); lineTo(15f, 4f)
            curveTo(15f, 2.34f, 13.66f, 1f, 12f, 1f); reflectiveCurveTo(9f, 2.34f, 9f, 4f); verticalLineTo(10f)
            curveTo(9f, 11.66f, 10.34f, 13f, 12f, 13f); close()
            moveTo(17.3f, 10f); curveTo(17.3f, 13f, 14.76f, 15.1f, 12f, 15.1f); reflectiveCurveTo(6.7f, 13f, 6.7f, 10f)
            horizontalLineTo(5f); curveTo(5f, 13.41f, 7.72f, 16.23f, 11f, 16.72f); verticalLineTo(20f)
            horizontalLineTo(13f); verticalLineTo(16.72f); curveTo(16.28f, 16.23f, 19f, 13.41f, 19f, 10f); close()
            circleDots(8f, 22f, 1f); circleDots(12f, 22f, 1f); circleDots(16f, 22f, 1f)
        }
    }

    val SystemUpdate: ImageVector by lazy {
        vec("SystemUpdate") {
            moveTo(17f, 1.01f); lineTo(7f, 1f); curveTo(5.9f, 1f, 5f, 1.9f, 5f, 3f); verticalLineTo(21f)
            curveTo(5f, 22.1f, 5.9f, 23f, 7f, 23f); horizontalLineTo(17f); curveTo(18.1f, 23f, 19f, 22.1f, 19f, 21f)
            verticalLineTo(3f); curveTo(19f, 1.9f, 18.1f, 1.01f, 17f, 1.01f); close()
            moveTo(17f, 19f); horizontalLineTo(7f); verticalLineTo(5f); horizontalLineTo(17f); close()
            moveTo(16f, 13f); horizontalLineTo(13f); verticalLineTo(8f); horizontalLineTo(11f); verticalLineTo(13f)
            horizontalLineTo(8f); lineTo(12f, 17f); close()
        }
    }

    val VolumeUp: ImageVector by lazy {
        vec("VolumeUp", autoMirror = true) {
            moveTo(3f, 9f); verticalLineTo(15f); horizontalLineTo(7f); lineTo(12f, 20f); verticalLineTo(4f)
            lineTo(7f, 9f); close()
            moveTo(16.5f, 12f); curveTo(16.5f, 10.23f, 15.48f, 8.71f, 14f, 7.97f); verticalLineTo(16.02f)
            curveTo(15.48f, 15.29f, 16.5f, 13.77f, 16.5f, 12f); close()
            moveTo(14f, 3.23f); verticalLineTo(5.29f); curveTo(16.89f, 6.15f, 19f, 8.83f, 19f, 12f)
            reflectiveCurveTo(16.89f, 17.85f, 14f, 18.71f); verticalLineTo(20.77f)
            curveTo(18.01f, 19.86f, 21f, 16.28f, 21f, 12f); reflectiveCurveTo(18.01f, 4.14f, 14f, 3.23f); close()
        }
    }

    val BluetoothAudio: ImageVector by lazy {
        vec("BluetoothAudio") {
            moveTo(14.24f, 12.01f); lineTo(18.59f, 7.66f); lineTo(12.24f, 1.31f); verticalLineTo(9.07f)
            lineTo(7.92f, 4.75f); lineTo(6.51f, 6.17f); lineTo(11.34f, 11f); lineTo(6.51f, 15.83f)
            lineTo(7.92f, 17.25f); lineTo(12.24f, 12.93f); verticalLineTo(20.69f); lineTo(18.59f, 14.34f); close()
            moveTo(14.24f, 6.14f); lineTo(15.76f, 7.66f); lineTo(14.24f, 9.18f); close()
            moveTo(14.24f, 14.82f); lineTo(15.76f, 16.34f); lineTo(14.24f, 17.86f); close()
        }
    }

    val Hd: ImageVector by lazy {
        vec("Hd") {
            moveTo(19f, 3f); horizontalLineTo(5f); curveTo(3.89f, 3f, 3f, 3.9f, 3f, 5f); verticalLineTo(19f)
            curveTo(3f, 20.1f, 3.89f, 21f, 5f, 21f); horizontalLineTo(19f); curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f)
            verticalLineTo(5f); curveTo(21f, 3.9f, 20.1f, 3f, 19f, 3f); close()
            moveTo(11f, 15f); horizontalLineTo(9.5f); verticalLineTo(13f); horizontalLineTo(7.5f)
            verticalLineTo(15f); horizontalLineTo(6f); verticalLineTo(9f); horizontalLineTo(7.5f)
            verticalLineTo(11.5f); horizontalLineTo(9.5f); verticalLineTo(9f); horizontalLineTo(11f); close()
            moveTo(13f, 9f); horizontalLineTo(17f); curveTo(17.55f, 9f, 18f, 9.45f, 18f, 10f)
            verticalLineTo(14f); curveTo(18f, 14.55f, 17.55f, 15f, 17f, 15f); horizontalLineTo(13f); close()
            moveTo(14.5f, 13.5f); horizontalLineTo(16.5f); verticalLineTo(10.5f); horizontalLineTo(14.5f); close()
        }
    }

    val Visibility: ImageVector by lazy {
        vec("Visibility") {
            moveTo(12f, 4.5f); curveTo(7f, 4.5f, 2.73f, 7.61f, 1f, 12f); curveTo(2.73f, 16.39f, 7f, 19.5f, 12f, 19.5f)
            reflectiveCurveTo(21.27f, 16.39f, 23f, 12f); curveTo(21.27f, 7.61f, 17f, 4.5f, 12f, 4.5f); close()
            moveTo(12f, 17f); curveTo(9.24f, 17f, 7f, 14.76f, 7f, 12f); reflectiveCurveTo(9.24f, 7f, 12f, 7f)
            reflectiveCurveTo(17f, 9.24f, 17f, 12f); reflectiveCurveTo(14.76f, 17f, 12f, 17f); close()
            circleDots(12f, 12f, 3f)
        }
    }

    val VisibilityOff: ImageVector by lazy {
        vec("VisibilityOff") {
            moveTo(12f, 7f); curveTo(14.76f, 7f, 17f, 9.24f, 17f, 12f); curveTo(17f, 12.65f, 16.87f, 13.26f, 16.64f, 13.83f)
            lineTo(19.56f, 16.75f); curveTo(21.07f, 15.49f, 22.26f, 13.86f, 22.99f, 12f)
            curveTo(21.26f, 7.61f, 16.99f, 4.5f, 11.99f, 4.5f); curveTo(10.59f, 4.5f, 9.25f, 4.75f, 8.01f, 5.2f)
            lineTo(10.17f, 7.36f); curveTo(10.74f, 7.13f, 11.35f, 7f, 12f, 7f); close()
            moveTo(2f, 4.27f); lineTo(4.28f, 6.55f); lineTo(4.74f, 7.01f); curveTo(3.08f, 8.3f, 1.78f, 10.02f, 1f, 12f)
            curveTo(2.73f, 16.39f, 7f, 19.5f, 12f, 19.5f); curveTo(13.55f, 19.5f, 15.03f, 19.2f, 16.38f, 18.66f)
            lineTo(16.8f, 19.08f); lineTo(19.73f, 22f); lineTo(21f, 20.73f); lineTo(3.27f, 3f); close()
            moveTo(7.53f, 9.8f); lineTo(9.08f, 11.35f); curveTo(9.03f, 11.56f, 9f, 11.78f, 9f, 12f)
            curveTo(9f, 13.66f, 10.34f, 15f, 12f, 15f); curveTo(12.22f, 15f, 12.44f, 14.97f, 12.65f, 14.92f)
            lineTo(14.2f, 16.47f); curveTo(13.53f, 16.8f, 12.79f, 17f, 12f, 17f)
            curveTo(9.24f, 17f, 7f, 14.76f, 7f, 12f); curveTo(7f, 11.21f, 7.2f, 10.47f, 7.53f, 9.8f); close()
        }
    }

    private inline fun vec(
        name: String,
        autoMirror: Boolean = false,
        block: PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror
    ).apply {
        path(fill = SolidColor(Color.Black), pathBuilder = block)
    }.build()

    private fun PathBuilder.circleDots(cx: Float, cy: Float, r: Float = 2f) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, cx + r, cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, cx - r, cy)
        close()
    }
}
