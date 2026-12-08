package com.solene.app.data.partner.transport

import com.solene.app.data.partner.PartnerCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class BluetoothPartnerTransportTest {

    @Test
    fun `serviceUuid rotates per hour and matches on both phones`() {
        val a = PartnerCrypto.newKeyPair()
        val b = PartnerCrypto.newKeyPair()
        val c = PartnerCrypto.newKeyPair()
        val keyAB = PartnerCrypto.sharedKey(a.private, b.public)
        val keyBA = PartnerCrypto.sharedKey(b.private, a.public)
        val keyAC = PartnerCrypto.sharedKey(a.private, c.public)

        assertEquals(serviceUuid(keyAB, 490_000L), serviceUuid(keyBA, 490_000L))
        assertNotEquals(serviceUuid(keyAB, 490_000L), serviceUuid(keyAB, 490_001L))
        assertNotEquals(serviceUuid(keyAB, 490_000L), serviceUuid(keyAC, 490_000L))
    }

    @Test
    fun `frame reassembles across arbitrary chunk splits`() {
        val payload = ByteArray(300) { (it * 7).toByte() }
        val framed = framePayload(payload)
        val buffer = FrameBuffer()

        var offset = 0
        var lastStep: FrameBuffer.Step = FrameBuffer.Step.NeedMore
        val chunkSizes = listOf(2, 3, 20, 64, 512)
        var idx = 0
        while (offset < framed.size) {
            val end = minOf(offset + chunkSizes[idx % chunkSizes.size], framed.size)
            lastStep = buffer.append(framed.copyOfRange(offset, end))
            offset = end
            idx++
            if (offset < framed.size) {
                assertEquals(FrameBuffer.Step.NeedMore, lastStep)
            }
        }

        assertTrue(lastStep is FrameBuffer.Step.Complete)
        assertArrayEquals(payload, (lastStep as FrameBuffer.Step.Complete).payload)
    }

    @Test
    fun `frame rejects oversized, negative length, empty, and trailing byte inputs`() {
        val oversizedHeader = ByteBuffer.allocate(4).putInt(MAX_PAYLOAD_BYTES + 1).array()
        assertEquals(FrameBuffer.Step.Invalid, FrameBuffer().append(oversizedHeader))

        val negativeHeader = ByteBuffer.allocate(4).putInt(-5).array()
        assertEquals(FrameBuffer.Step.Invalid, FrameBuffer().append(negativeHeader))

        assertEquals(FrameBuffer.Step.Invalid, FrameBuffer().append(ByteArray(0)))

        val trailing = ByteBuffer.allocate(8).putInt(2).put(byteArrayOf(1, 2, 3, 4)).array()
        assertEquals(FrameBuffer.Step.Invalid, FrameBuffer().append(trailing))
    }
}
