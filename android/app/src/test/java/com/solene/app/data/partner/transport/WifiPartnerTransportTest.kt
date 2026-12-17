package com.solene.app.data.partner.transport

import com.solene.app.data.partner.PartnerCrypto
import com.solene.app.data.partner.PushOutcome
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.InetAddress

class WifiPartnerTransportTest {
    @Test
    fun serviceNameRotatesPerHourAndMatchesOnBothPhones() {
        val a = PartnerCrypto.newKeyPair()
        val b = PartnerCrypto.newKeyPair()
        val c = PartnerCrypto.newKeyPair()
        val keyAB = PartnerCrypto.sharedKey(a.private, b.public)
        val keyBA = PartnerCrypto.sharedKey(b.private, a.public)
        val keyAC = PartnerCrypto.sharedKey(a.private, c.public)

        val name = serviceNameFor(keyAB, 490_000L)
        assertTrue(name.matches(Regex("solene-[0-9a-f]{12}")))
        assertEquals(name, serviceNameFor(keyBA, 490_000L))
        assertNotEquals(name, serviceNameFor(keyAB, 490_001L))
        assertNotEquals(name, serviceNameFor(keyAC, 490_000L))
    }

    @Test
    fun isAllowedLocalAddressAcceptsOnlyLocalAddresses() {
        assertTrue(isAllowedLocalAddress(InetAddress.getByName("192.168.1.42")))
        assertTrue(isAllowedLocalAddress(InetAddress.getByName("10.0.0.5")))
        assertTrue(isAllowedLocalAddress(InetAddress.getByName("172.16.4.9")))
        assertTrue(isAllowedLocalAddress(InetAddress.getByName("169.254.10.2")))
        assertTrue(isAllowedLocalAddress(InetAddress.getByName("127.0.0.1")))
        assertTrue(isAllowedLocalAddress(InetAddress.getByName("fe80::1")))
        assertTrue(isAllowedLocalAddress(InetAddress.getByName("::1")))

        assertFalse(isAllowedLocalAddress(InetAddress.getByName("8.8.8.8")))
        assertFalse(isAllowedLocalAddress(InetAddress.getByName("1.1.1.1")))
        assertFalse(isAllowedLocalAddress(InetAddress.getByName("224.0.0.251")))
        assertFalse(isAllowedLocalAddress(InetAddress.getByName("2001:4860:4860::8888")))
    }

    @Test
    fun selectAllowedAddressesFiltersPublicAndPrefersIpv4() {
        val publicIp = InetAddress.getByName("8.8.8.8")
        val linkLocalV6 = InetAddress.getByName("fe80::1")
        val siteLocalV4 = InetAddress.getByName("192.168.1.20")

        val selected = selectAllowedAddresses(listOf(publicIp, linkLocalV6, siteLocalV4))
        assertEquals(listOf(siteLocalV4, linkLocalV6), selected)
    }

    @Test
    fun readFrameEnforces8KbCapAndRejectsNegativeLength() {
        val valid = byteArrayOf(1, 2, 3, 4)
        val validOut = ByteArrayOutputStream().also { out ->
            DataOutputStream(out).apply {
                writeInt(valid.size)
                write(valid)
                flush()
            }
        }
        assertArrayEquals(valid, readFrame(ByteArrayInputStream(validOut.toByteArray())))

        val oversizedOut = ByteArrayOutputStream().also { out ->
            DataOutputStream(out).apply {
                writeInt(WifiPartnerTransport.MAX_PAYLOAD_BYTES + 1)
                flush()
            }
        }
        assertNull(readFrame(ByteArrayInputStream(oversizedOut.toByteArray())))

        val negativeOut = ByteArrayOutputStream().also { out ->
            DataOutputStream(out).apply {
                writeInt(-5)
                flush()
            }
        }
        assertNull(readFrame(ByteArrayInputStream(negativeOut.toByteArray())))
    }

    @Test
    fun writeFrameAndReadAckRequiresAckByte() {
        val payload = "hello".encodeToByteArray()
        val out = ByteArrayOutputStream()
        assertEquals(
            PushOutcome.SENT,
            writeFrameAndReadAck(
                input = ByteArrayInputStream(byteArrayOf(WifiPartnerTransport.ACK_BYTE.toByte())),
                output = out,
                payload = payload
            )
        )
        assertArrayEquals(payload, readFrame(ByteArrayInputStream(out.toByteArray())))

        assertEquals(
            PushOutcome.REJECTED,
            writeFrameAndReadAck(
                input = ByteArrayInputStream(byteArrayOf(WifiPartnerTransport.REJECT_BYTE.toByte())),
                output = ByteArrayOutputStream(),
                payload = payload
            )
        )

        assertEquals(
            PushOutcome.FAILED,
            writeFrameAndReadAck(
                input = ByteArrayInputStream(byteArrayOf(0x00)),
                output = ByteArrayOutputStream(),
                payload = payload
            )
        )
    }

    @Test
    fun ownListenerIsSkippedSoAPushDoesNotLandOnThisPhone() {
        val self = InetAddress.getByName("192.168.1.20")
        val peer = InetAddress.getByName("192.168.1.21")
        val locals = setOf("192.168.1.20")
        assertTrue(isOwnEndpoint(4321, listOf(self), 4321, locals))
        assertTrue(isOwnEndpoint(4321, listOf(InetAddress.getByName("127.0.0.1")), 4321, emptySet()))
        assertFalse(isOwnEndpoint(4321, listOf(peer), 4321, locals))
        assertFalse(isOwnEndpoint(4322, listOf(self), 4321, locals))
        assertFalse(isOwnEndpoint(4321, emptyList(), 4321, locals))
    }

    @Test
    fun readFrameReturnsNullWhenTheStreamEndsEarly() {
        assertNull(readFrame(ByteArrayInputStream(byteArrayOf(0, 0))))
        assertNull(readFrame(ByteArrayInputStream(byteArrayOf(0, 0, 0, 4, 1, 2))))
        val empty = ByteArrayOutputStream().also { DataOutputStream(it).writeInt(0) }
        assertArrayEquals(ByteArray(0), readFrame(ByteArrayInputStream(empty.toByteArray())))
    }
}
