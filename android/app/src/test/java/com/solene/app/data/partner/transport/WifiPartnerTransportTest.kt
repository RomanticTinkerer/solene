package com.solene.app.data.partner.transport

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.InetAddress

class WifiPartnerTransportTest {
    @Test
    fun serviceNameUsesLowercase12CharPrefix() {
        assertEquals("solene-0123456789ab", serviceNameFor("0123456789ABCDEF1234"))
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
        assertTrue(
            writeFrameAndReadAck(
                input = ByteArrayInputStream(byteArrayOf(WifiPartnerTransport.ACK_BYTE.toByte())),
                output = out,
                payload = payload
            )
        )
        assertArrayEquals(payload, readFrame(ByteArrayInputStream(out.toByteArray())))

        assertFalse(
            writeFrameAndReadAck(
                input = ByteArrayInputStream(byteArrayOf(0x00)),
                output = ByteArrayOutputStream(),
                payload = payload
            )
        )
    }
}
