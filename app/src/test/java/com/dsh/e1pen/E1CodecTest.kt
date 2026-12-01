package com.dsh.e1pen

import com.dsh.e1pen.protocol.E1Commands
import com.dsh.e1pen.protocol.E1Event
import com.dsh.e1pen.protocol.E1Parser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class E1CodecTest {

    @Test
    fun getStateFrame() {
        assertArrayEquals(byteArrayOf(0x01, 0x03, 0x00), E1Commands.getState())
    }

    @Test
    fun recordStartFrame() {
        assertArrayEquals(
            byteArrayOf(0x01, 0x14, 0x00, 0x01, 0x02, 0x00, 0x00, 0x00, 0x00),
            E1Commands.recordStart(2)
        )
    }

    @Test
    fun recordPauseFrame() {
        assertArrayEquals(
            byteArrayOf(0x01, 0x15, 0x00, 0x44, 0x33, 0x22, 0x11),
            E1Commands.recordPause(0x11223344)
        )
    }

    @Test
    fun settingsFrame() {
        assertArrayEquals(
            byteArrayOf(0x01, 0x20, 0x00, 0x02, 0x01, 0x02, 0x05),
            E1Commands.settings(1, 2, 5)
        )
    }

    @Test
    fun handshakeLayout() {
        val f = E1Commands.handshake(0, "Pixel 7", "user-1")
        assertEquals(3 + 3 + 80 + 16, f.size)
        assertEquals(0x01, f[0].toInt())
        assertEquals(0x01, f[1].toInt())
        assertEquals(0x00, f[2].toInt())
        assertEquals(0x02, f[3].toInt())
        assertEquals(0x03, f[4].toInt())
        assertEquals(0x00, f[5].toInt())
        assertEquals('P'.code.toByte(), f[6])
        assertEquals(16, E1Commands.accountBytes("user-1").size)
    }

    @Test
    fun parseStateCnf() {
        val frame = byteArrayOf(0x01, 0x03, 0x00, 0x04, 0x03, 0x02, 0x01, 0x01, 0x00, 0x03)
        val ev = E1Parser.parse(frame) as E1Event.StateCnf
        assertEquals(0x01020304, ev.state)
        assertTrue(ev.uDisk)
        assertFalse(ev.privacy)
        assertEquals(3, ev.keyState)
    }

    @Test
    fun parseRecordStartInd() {
        val frame = ByteArray(13)
        frame[0] = 0x01
        frame[1] = 0x14
        frame[3] = 7
        frame[7] = 2
        val start = 1_700_000_000
        frame[8] = (start and 0xFF).toByte()
        frame[9] = ((start ushr 8) and 0xFF).toByte()
        frame[10] = ((start ushr 16) and 0xFF).toByte()
        frame[11] = ((start ushr 24) and 0xFF).toByte()
        frame[12] = 1
        val ev = E1Parser.parse(frame) as E1Event.RecordStartInd
        assertEquals(7, ev.sessionId)
        assertEquals(2, ev.scene)
        assertEquals(start.toLong(), ev.start)
    }

    @Test
    fun parseLevelPacket() {
        val frame = ByteArray(24)
        frame[0] = 0x05
        frame[1] = 7
        frame[5] = 0x60
        frame[9] = 10
        frame[10] = 40
        frame[11] = 90
        frame[12] = 45
        for (i in 0 until 10) frame[14 + i] = i.toByte()
        val p = E1Parser.parseLevel(frame)!!
        assertEquals(7, p.sessionId)
        assertEquals(160, p.offset)
        assertEquals(10, p.size)
        assertEquals(40, p.db)
        assertEquals(90, p.dbMax)
        assertEquals(45, p.degrees)
        assertEquals(9, p.amps.last())
    }
}
