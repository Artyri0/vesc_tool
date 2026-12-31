package com.openmi.ride.location

import com.openmi.ride.vesc.VescValues
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

class RideLogTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun savesGpsAndStationaryEscSeparatelyAndExportsTheSameBytes() = runBlocking {
        val log = RideLog.start(files.root, this) { throw it }
        log.telemetry(VescValues())
        repeat(25) {
            log.telemetry(VescValues(timestampMs = 5000L + it, vIn = 37.4f,
                speedKmh = 0f, currentIn = -2f, tempMos = 31.25f))
        }
        log.location(RidePoint(8000, 51.0, 1.0, 3.6f, 7.2f, 37.4f, -2f, -74.8f,
            31.25f, 0f, 0f, 0f))
        log.finish().join()
        val dir = RideLog.sessions(files.root).single()
        val gps = dir.resolve(RideLog.ROUTE).readLines()
        val esc = dir.resolve(RideLog.TELEMETRY).readLines()
        assertEquals(2, gps.size)
        assertTrue(gps.last().endsWith(";2.000;51.0000000;1.0000000;1.000;8000"))
        assertEquals(26, esc.size)
        assertTrue(esc.last().startsWith("5024;37.4;-2.0;"))
        assertEquals(esc.first().split(';').size, esc.last().split(';').size)
        val bytes = ByteArrayOutputStream()
        RideLog.export(dir, bytes)
        ZipInputStream(bytes.toByteArray().inputStream()).use { input ->
            for (name in listOf(RideLog.ROUTE, RideLog.TELEMETRY)) {
                assertEquals(name, input.nextEntry.name)
                assertArrayEquals(dir.resolve(name).readBytes(), input.readBytes())
            }
            assertNull(input.nextEntry)
        }
    }

    @Test fun noGpsDoesNotDiscardControllerSamples() = runBlocking {
        val log = RideLog.start(files.root, this) { throw it }
        log.telemetry(VescValues(timestampMs = 1L, vIn = 41f))
        log.finish().join()
        assertEquals(1, log.folder.resolve(RideLog.ROUTE).readLines().size)
        assertEquals(2, log.folder.resolve(RideLog.TELEMETRY).readLines().size)
    }

    @Test fun cannotClaimSuccessWhenStorageUnavailable() = runBlocking {
        var error: Throwable? = null
        val root = File(files.root, "file").apply { writeText("occupied") }
        val log = RideLog.start(root, this) { error = it }
        log.finish().join()
        assertNotNull(error)
        assertTrue(RideLog.sessions(root).isEmpty())
    }
}
