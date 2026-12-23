package com.camshooter.mvp.vision

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlin.math.hypot
import kotlin.math.max

data class DetectedTarget(
    val playerId: String,
    val distFromCenterNorm: Float,
    val sizeNorm: Float,
    val timestampMs: Long
)

class TargetAnalyzer(
    private val mode: Mode,
    private val onTargetsUpdated: (List<DetectedTarget>) -> Unit = {},
    private val onRawQrScanned: (String) -> Unit = {}
) : ImageAnalysis.Analyzer {

    enum class Mode { GAME_TARGETS, LOBBY_QR }

    private val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
    )

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        val rotation = imageProxy.imageInfo.rotationDegrees
        val inputImage = InputImage.fromMediaImage(mediaImage, rotation)
        val rotW = if (rotation == 90 || rotation == 270) imageProxy.height.toFloat() else imageProxy.width.toFloat()
        val rotH = if (rotation == 90 || rotation == 270) imageProxy.width.toFloat() else imageProxy.height.toFloat()

        scanner.process(inputImage)
            .addOnSuccessListener { barcodes ->
                if (mode == Mode.LOBBY_QR) {
                    val found = barcodes.firstNotNullOfOrNull { it.rawValue }
                    if (found != null) onRawQrScanned(found)
                } else {
                    val now = System.currentTimeMillis()
                    val targets = barcodes.mapNotNull { barcode ->
                        val pid = QrGenerator.parseTargetId(barcode.rawValue) ?: return@mapNotNull null
                        val box = barcode.boundingBox ?: return@mapNotNull null

                        val left = box.left / rotW
                        val right = box.right / rotW
                        val top = box.top / rotH
                        val bottom = box.bottom / rotH

                        val closestX = 0.5f.coerceIn(left, right)
                        val closestY = 0.5f.coerceIn(top, bottom)
                        val dist = hypot(0.5f - closestX, 0.5f - closestY)
                        val size = max(right - left, bottom - top)

                        DetectedTarget(
                            playerId = pid,
                            distFromCenterNorm = dist,
                            sizeNorm = size,
                            timestampMs = now
                        )
                    }
                    onTargetsUpdated(targets)
                }
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    fun close() {
        scanner.close()
    }
}
