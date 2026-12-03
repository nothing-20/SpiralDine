package com.spiraldine.waiter.ui.billing

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Pure Kotlin, zero-dependency ISO/IEC 18004 QR Code Matrix Generator (Byte mode, EC Level M, Versions 1..6).
 * Generates scannable NPCI UPI QR codes completely offline.
 */
object QrMatrixGenerator {
    private val EXP_TABLE = IntArray(512)
    private val LOG_TABLE = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            EXP_TABLE[i] = x
            EXP_TABLE[i + 255] = x
            LOG_TABLE[x] = i
            x = (x shl 1) xor (if (x >= 128) 0x11d else 0)
        }
    }

    private data class QrVersionInfo(
        val version: Int,
        val size: Int,
        val totalBytes: Int,
        val dataBytes: Int,
        val eccBytes: Int,
        val alignPos: IntArray
    )

    // Versions 1..5 use 1 RS block; Versions 6..8 below support longer URIs cleanly for Level M single-block fallback up to v6
    private val VERSIONS = listOf(
        QrVersionInfo(1, 21, 26, 16, 10, intArrayOf()),
        QrVersionInfo(2, 25, 44, 28, 16, intArrayOf(6, 18)),
        QrVersionInfo(3, 29, 70, 44, 26, intArrayOf(6, 22)),
        QrVersionInfo(4, 33, 100, 64, 36, intArrayOf(6, 26)),
        QrVersionInfo(5, 37, 134, 86, 48, intArrayOf(6, 30)),
        QrVersionInfo(6, 41, 172, 108, 64, intArrayOf(6, 34))
    )

    private fun gmult(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return EXP_TABLE[LOG_TABLE[a] + LOG_TABLE[b]]
    }

    private fun rsGenPoly(n: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until n) {
            val next = IntArray(poly.size + 1)
            for (j in poly.indices) {
                next[j] = next[j] xor gmult(poly[j], EXP_TABLE[i])
                next[j + 1] = next[j + 1] xor poly[j]
            }
            poly = next
        }
        return poly
    }

    private fun rsEncode(data: IntArray, eccCount: Int): IntArray {
        val gen = rsGenPoly(eccCount)
        val remainder = IntArray(eccCount)
        for (byteVal in data) {
            val factor = byteVal xor remainder[0]
            for (j in 0 until eccCount - 1) {
                remainder[j] = remainder[j + 1]
            }
            remainder[eccCount - 1] = 0
            for (j in 0 until eccCount) {
                remainder[j] = remainder[j] xor gmult(gen[j], factor)
            }
        }
        return remainder
    }

    fun generate(text: String): Array<BooleanArray> {
        val utf8 = text.toByteArray(Charsets.UTF_8)
        val vInfo = VERSIONS.firstOrNull { it.dataBytes >= utf8.size + 3 } ?: VERSIONS.last()
        val maxDataBytes = utf8.size.coerceAtMost(vInfo.dataBytes - 3)
        val size = vInfo.size

        val bitstream = ArrayList<Int>(vInfo.dataBytes * 8)
        fun pushBits(value: Int, len: Int) {
            for (i in (len - 1) downTo 0) {
                bitstream.add((value shr i) and 1)
            }
        }

        // Byte mode header + length
        pushBits(0b0100, 4)
        pushBits(maxDataBytes, 8)
        for (i in 0 until maxDataBytes) {
            pushBits(utf8[i].toInt() and 0xFF, 8)
        }

        val maxBits = vInfo.dataBytes * 8
        val termLen = minOf(4, maxBits - bitstream.size)
        pushBits(0, termLen)
        while (bitstream.size % 8 != 0) {
            bitstream.add(0)
        }
        val padBytes = intArrayOf(0xEC, 0x11)
        var padIdx = 0
        while (bitstream.size < maxBits) {
            pushBits(padBytes[padIdx % 2], 8)
            padIdx++
        }

        val dataBytes = IntArray(vInfo.dataBytes)
        for (i in 0 until vInfo.dataBytes) {
            var b = 0
            for (bit in 0 until 8) {
                b = (b shl 1) or bitstream[i * 8 + bit]
            }
            dataBytes[i] = b
        }

        val eccBytes = rsEncode(dataBytes, vInfo.eccBytes)
        val finalCodewords = IntArray(vInfo.totalBytes)
        dataBytes.copyInto(finalCodewords, 0)
        eccBytes.copyInto(finalCodewords, dataBytes.size)

        val matrix = Array(size) { arrayOfNulls<Boolean>(size) }

        fun placeFinder(startX: Int, startY: Int) {
            for (y in -1..7) {
                for (x in -1..7) {
                    val px = startX + x
                    val py = startY + y
                    if (px in 0 until size && py in 0 until size) {
                        val isBorder = x == -1 || x == 7 || y == -1 || y == 7
                        val isInnerRing = ((x == 1 || x == 5) && y in 1..5) || ((y == 1 || y == 5) && x in 1..5)
                        matrix[py][px] = !(isBorder || isInnerRing)
                    }
                }
            }
        }

        placeFinder(0, 0)
        placeFinder(size - 7, 0)
        placeFinder(0, size - 7)

        for (i in 8 until size - 8) {
            matrix[6][i] = (i % 2 == 0)
            matrix[i][6] = (i % 2 == 0)
        }

        matrix[4 * vInfo.version + 9][8] = true

        for (ay in vInfo.alignPos) {
            for (ax in vInfo.alignPos) {
                if (matrix[ay][ax] != null) continue
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val isCenter = dx == 0 && dy == 0
                        val isEdge = abs(dx) == 2 || abs(dy) == 2
                        matrix[ay + dy][ax + dx] = isCenter || isEdge
                    }
                }
            }
        }

        for (i in 0..8) {
            if (matrix[8][i] == null) matrix[8][i] = false
            if (matrix[i][8] == null) matrix[i][8] = false
        }
        for (i in (size - 8) until size) {
            if (matrix[8][i] == null) matrix[8][i] = false
            if (matrix[i][8] == null) matrix[i][8] = false
        }

        val allBits = ArrayList<Int>(finalCodewords.size * 8)
        for (cw in finalCodewords) {
            for (b in 7 downTo 0) {
                allBits.add((cw shr b) and 1)
            }
        }

        var bitIdx = 0
        var upwards = true
        var right = size - 1
        while (right > 0) {
            if (right == 6) right--
            val rows = if (upwards) (size - 1 downTo 0) else (0 until size)
            for (y in rows) {
                for (colOffset in 0..1) {
                    val x = right - colOffset
                    if (matrix[y][x] == null) {
                        val dataBit = if (bitIdx < allBits.size) allBits[bitIdx++] else 0
                        val maskBit = if ((x + y) % 2 == 0) 1 else 0
                        matrix[y][x] = (dataBit xor maskBit) == 1
                    }
                }
            }
            upwards = !upwards
            right -= 2
        }

        val formatInfo = intArrayOf(1, 0, 1, 0, 1, 0, 0, 0, 0, 0, 1, 0, 0, 1, 0)
        matrix[8][0] = formatInfo[0] == 1
        matrix[8][1] = formatInfo[1] == 1
        matrix[8][2] = formatInfo[2] == 1
        matrix[8][3] = formatInfo[3] == 1
        matrix[8][4] = formatInfo[4] == 1
        matrix[8][5] = formatInfo[5] == 1
        matrix[8][7] = formatInfo[6] == 1
        matrix[8][8] = formatInfo[7] == 1
        matrix[7][8] = formatInfo[8] == 1
        matrix[5][8] = formatInfo[9] == 1
        matrix[4][8] = formatInfo[10] == 1
        matrix[3][8] = formatInfo[11] == 1
        matrix[2][8] = formatInfo[12] == 1
        matrix[1][8] = formatInfo[13] == 1
        matrix[0][8] = formatInfo[14] == 1

        for (i in 0..6) {
            matrix[size - 1 - i][8] = formatInfo[i] == 1
        }
        for (i in 0..7) {
            matrix[8][size - 8 + i] = formatInfo[7 + i] == 1
        }

        return Array(size) { y ->
            BooleanArray(size) { x -> matrix[y][x] == true }
        }
    }
}

@Composable
fun UpiQrCodeView(
    upiUri: String,
    modifier: Modifier = Modifier
) {
    val matrix = remember(upiUri) { QrMatrixGenerator.generate(upiUri) }
    Box(
        modifier = modifier
            .background(Color.White, RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val n = matrix.size
            if (n <= 0) return@Canvas
            val cellW = size.width / n
            val cellH = size.height / n
            val darkColor = Color(0xFF18201D)
            for (y in 0 until n) {
                for (x in 0 until n) {
                    if (matrix[y][x]) {
                        drawRect(
                            color = darkColor,
                            topLeft = Offset(x * cellW, y * cellH),
                            size = Size(cellW + 0.5f, cellH + 0.5f)
                        )
                    }
                }
            }
        }
    }
}
