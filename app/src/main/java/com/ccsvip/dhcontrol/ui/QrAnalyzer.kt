package com.ccsvip.dhcontrol.ui

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.nio.ByteBuffer

internal class QrAnalyzer(
    private val onFound: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX),
                DecodeHintType.CHARACTER_SET to "UTF-8",
            ),
        )
    }

    override fun analyze(image: ImageProxy) {
        try {
            val source = image.toLuminanceSource() ?: return
            val text = runCatching {
                reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
            }.getOrNull()
            reader.reset()
            if (!text.isNullOrBlank()) onFound(text)
        } finally {
            image.close()
        }
    }
}

private fun ImageProxy.toLuminanceSource(): PlanarYUVLuminanceSource? {
    val yPlane = planes.firstOrNull() ?: return null
    val packed = packYPlane(yPlane.buffer, yPlane.rowStride, yPlane.pixelStride, width, height)
    val (rotated, rotatedWidth, rotatedHeight) = rotateLuminance(packed, width, height, imageInfo.rotationDegrees)
    return PlanarYUVLuminanceSource(rotated, rotatedWidth, rotatedHeight, 0, 0, rotatedWidth, rotatedHeight, false)
}

private fun packYPlane(buffer: ByteBuffer, rowStride: Int, pixelStride: Int, width: Int, height: Int): ByteArray {
    val source = buffer.duplicate()
    source.rewind()
    val packed = ByteArray(width * height)
    if (pixelStride == 1 && rowStride == width && source.remaining() >= packed.size) {
        source.get(packed)
        return packed
    }
    val row = ByteArray(rowStride.coerceAtLeast(width * pixelStride))
    var dest = 0
    for (rowIndex in 0 until height) {
        val rowStart = rowIndex * rowStride
        if (rowStart >= source.limit()) break
        source.position(rowStart)
        val toRead = minOf(row.size, source.remaining())
        source.get(row, 0, toRead)
        if (pixelStride == 1) {
            System.arraycopy(row, 0, packed, dest, width)
            dest += width
        } else {
            var column = 0
            while (column < width) {
                packed[dest++] = row[column * pixelStride]
                column += 1
            }
        }
    }
    return packed
}

private fun rotateLuminance(data: ByteArray, width: Int, height: Int, rotation: Int): Triple<ByteArray, Int, Int> {
    return when ((rotation % 360 + 360) % 360) {
        90 -> {
            val out = ByteArray(width * height)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    out[x * height + (height - 1 - y)] = data[y * width + x]
                }
            }
            Triple(out, height, width)
        }
        180 -> {
            Triple(ByteArray(width * height) { data[data.lastIndex - it] }, width, height)
        }
        270 -> {
            val out = ByteArray(width * height)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    out[(width - 1 - x) * height + y] = data[y * width + x]
                }
            }
            Triple(out, height, width)
        }
        else -> Triple(data, width, height)
    }
}
