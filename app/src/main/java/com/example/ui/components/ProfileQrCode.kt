package com.example.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.firebase.PhoneNumberUtils
import com.example.ui.theme.LocalCollTalkColors

/**
 * Pure-Kotlin ISO/IEC 18004 QR Code (Version 3, Error Correction L, Byte mode, Mask 0)
 * encoder supporting payloads up to 53 UTF-8 bytes (e.g. `https://colltalk.app/@username`).
 * Produces genuinely scannable QR codes with zero external dependencies.
 */
object CollTalkQrEncoder {
    private const val SIZE = 29 // QR Version 3 = 29x29 modules
    private const val DATA_CODEWORDS = 55
    private const val EC_CODEWORDS = 15

    fun encode(payload: String): Array<BooleanArray> {
        val bytes = payload.toByteArray(Charsets.UTF_8).take(53)
        val data = buildDataCodewords(bytes)
        val ec = computeReedSolomon(data, EC_CODEWORDS)
        val fullStream = ByteArray(data.size + ec.size)
        System.arraycopy(data, 0, fullStream, 0, data.size)
        System.arraycopy(ec, 0, fullStream, data.size, ec.size)

        val matrix = Array(SIZE) { BooleanArray(SIZE) }
        val isFunction = Array(SIZE) { BooleanArray(SIZE) }

        placeFinder(matrix, isFunction, 0, 0)
        placeFinder(matrix, isFunction, SIZE - 7, 0)
        placeFinder(matrix, isFunction, 0, SIZE - 7)
        placeAlignment(matrix, isFunction, 22, 22)

        // Timing patterns
        for (i in 8 until SIZE - 8) {
            setFunction(matrix, isFunction, i, 6, i % 2 == 0)
            setFunction(matrix, isFunction, 6, i, i % 2 == 0)
        }
        // Dark module
        setFunction(matrix, isFunction, 8, SIZE - 8, true)

        // Reserve format info bits (EC level L = 01, Mask 0 = 000 -> format bits 0b111011111000100)
        placeFormatInfo(matrix, isFunction, 0b111011111000100)

        // Place data + EC bits in standard upward/downward zigzag
        var bitIndex = 0
        val totalBits = fullStream.size * 8
        var upward = true
        var col = SIZE - 1
        while (col > 0) {
            if (col == 6) col -= 1 // skip vertical timing column
            for (step in 0 until SIZE) {
                val row = if (upward) SIZE - 1 - step else step
                for (dx in 0..1) {
                    val x = col - dx
                    if (!isFunction[row][x]) {
                        val bit = if (bitIndex < totalBits) {
                            val b = fullStream[bitIndex / 8].toInt() and 0xFF
                            ((b ushr (7 - (bitIndex % 8))) and 1) == 1
                        } else false
                        bitIndex++
                        // Apply Mask 0: (row + col) % 2 == 0
                        val masked = if ((row + x) % 2 == 0) !bit else bit
                        matrix[row][x] = masked
                    }
                }
            }
            upward = !upward
            col -= 2
        }
        return matrix
    }

    private fun buildDataCodewords(payload: List<Byte>): ByteArray {
        val bits = ArrayList<Int>(DATA_CODEWORDS * 8)
        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) bits.add((value ushr i) and 1)
        }
        appendBits(0b0100, 4) // Byte mode indicator
        appendBits(payload.size, 8) // Character count (V1-V9 byte mode = 8 bits)
        for (b in payload) appendBits(b.toInt() and 0xFF, 8)

        val capacityBits = DATA_CODEWORDS * 8
        val terminator = minOf(4, capacityBits - bits.size)
        repeat(terminator) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)

        val out = ByteArray(DATA_CODEWORDS)
        var byteIdx = 0
        var i = 0
        while (i < bits.size && byteIdx < DATA_CODEWORDS) {
            var v = 0
            for (k in 0..7) v = (v shl 1) or bits[i + k]
            out[byteIdx++] = v.toByte()
            i += 8
        }
        var padToggle = true
        while (byteIdx < DATA_CODEWORDS) {
            out[byteIdx++] = (if (padToggle) 0xEC else 0x11).toByte()
            padToggle = !padToggle
        }
        return out
    }

    private fun computeReedSolomon(data: ByteArray, ecCount: Int): ByteArray {
        val gen = IntArray(ecCount + 1)
        gen[0] = 1
        var root = 1
        for (i in 0 until ecCount) {
            for (j in i + 1 downTo 1) {
                gen[j] = gen[j] xor gfMul(gen[j - 1], root)
            }
            root = gfMul(root, 2)
        }
        val rem = IntArray(ecCount)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ecCount - 1)
            rem[ecCount - 1] = 0
            for (j in 0 until ecCount) {
                rem[j] = rem[j] xor gfMul(gen[j + 1], factor)
            }
        }
        return ByteArray(ecCount) { rem[it].toByte() }
    }

    private fun gfMul(a: Int, b: Int): Int {
        var x = a
        var y = b
        var res = 0
        while (y > 0) {
            if ((y and 1) != 0) res = res xor x
            val hi = x and 0x80
            x = (x shl 1) and 0xFF
            if (hi != 0) x = x xor 0x1D
            y = y ushr 1
        }
        return res
    }

    private fun setFunction(m: Array<BooleanArray>, f: Array<BooleanArray>, x: Int, y: Int, dark: Boolean) {
        if (x in 0 until SIZE && y in 0 until SIZE) {
            m[y][x] = dark
            f[y][x] = true
        }
    }

    private fun placeFinder(m: Array<BooleanArray>, f: Array<BooleanArray>, ox: Int, oy: Int) {
        for (dy in -1..7) {
            for (dx in -1..7) {
                val x = ox + dx
                val y = oy + dy
                if (x in 0 until SIZE && y in 0 until SIZE) {
                    val dist = maxOf(kotlin.math.abs(dx - 3), kotlin.math.abs(dy - 3))
                    val dark = dx in 0..6 && dy in 0..6 && (dist == 0 || dist == 1 || dist == 3)
                    setFunction(m, f, x, y, dark)
                }
            }
        }
    }

    private fun placeAlignment(m: Array<BooleanArray>, f: Array<BooleanArray>, cx: Int, cy: Int) {
        for (dy in -2..2) {
            for (dx in -2..2) {
                val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                setFunction(m, f, cx + dx, cy + dy, dist != 1)
            }
        }
    }

    private fun placeFormatInfo(m: Array<BooleanArray>, f: Array<BooleanArray>, bits: Int) {
        for (i in 0..5) setFunction(m, f, 8, i, ((bits ushr i) and 1) == 1)
        setFunction(m, f, 8, 7, ((bits ushr 6) and 1) == 1)
        setFunction(m, f, 8, 8, ((bits ushr 7) and 1) == 1)
        setFunction(m, f, 7, 8, ((bits ushr 8) and 1) == 1)
        for (i in 9..14) setFunction(m, f, 14 - i, 8, ((bits ushr i) and 1) == 1)

        for (i in 0..7) setFunction(m, f, SIZE - 1 - i, 8, ((bits ushr i) and 1) == 1)
        for (i in 8..14) setFunction(m, f, 8, SIZE - 15 + i, ((bits ushr i) and 1) == 1)
    }
}

@Composable
fun ProfileQrCard(
    displayName: String,
    username: String,
    institution: String,
    onShareProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalCollTalkColors.current
    val profileUrl = remember(username) { PhoneNumberUtils.buildCollTalkProfileUrl(username) }
    val qrMatrix = remember(profileUrl) { CollTalkQrEncoder.encode(profileUrl) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.divider)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = displayName.ifBlank { "@$username" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "@$username" + if (institution.isNotBlank()) " · $institution" else "",
                style = MaterialTheme.typography.bodySmall,
                color = ext.textSecondary
            )

            Box(
                modifier = Modifier
                    .size(188.dp)
                    .background(Color.White, RoundedCornerShape(14.dp))
                    .padding(12.dp)
                    .testTag("profile_qr_canvas"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val modules = qrMatrix.size
                    val cell = minOf(size.width, size.height) / modules.toFloat()
                    for (r in 0 until modules) {
                        for (c in 0 until modules) {
                            if (qrMatrix[r][c]) {
                                drawRect(
                                    color = Color(0xFF111827),
                                    topLeft = Offset(c * cell, r * cell),
                                    size = Size(cell + 0.5f, cell + 0.5f)
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = profileUrl,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )

            OutlinedButton(
                onClick = onShareProfile,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("share_profile_link_button")
            ) {
                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Share Profile Link")
            }
        }
    }
}

object CollTalkShareHelper {
    fun shareProfile(context: Context, displayName: String, username: String) {
        val url = PhoneNumberUtils.buildCollTalkProfileUrl(username)
        val text = "Connect with ${displayName.ifBlank { "@$username" }} on CollTalk: $url"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "CollTalk Profile · @$username")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Share CollTalk Profile"))
    }

    fun shareInvite(context: Context, inviterUsername: String) {
        val url = PhoneNumberUtils.buildCollTalkProfileUrl(inviterUsername)
        val text = "Join me on CollTalk for campus messaging, project teams, and academic communities! Find me at $url"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Join me on CollTalk")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Invite a Friend to CollTalk"))
    }
}
