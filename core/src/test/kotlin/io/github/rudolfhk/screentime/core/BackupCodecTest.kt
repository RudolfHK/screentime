package io.github.rudolfhk.screentime.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupCodecTest {

    @Test
    fun `round trip`() {
        val b = BackupBundle(
            exportedAt = 123,
            appVersion = "1.0",
            trackingPeriods = listOf(BackupTrackingPeriod(1, null, true)),
            dataGaps = listOf(BackupGap(5, 6)),
            screenSessions = listOf(BackupScreenSession(10, 20, 11), BackupScreenSession(30, 40, null)),
            unlocks = listOf(11),
            appSessions = listOf(BackupAppSession("a.b", 12, 19)),
            notifications = listOf(BackupNotification("a.b", 15)),
            serviceSessions = listOf(BackupAppSession("music", 1, 50)),
            apps = listOf(BackupApp("a.b", "A \"quoted\" app", 4)),
            settings = BackupSettings(90, listOf("x")),
            groups = listOf(BackupGroup("Social", 2, 60, listOf("a.b", "c.d"))),
            categoryOverrides = listOf(BackupApp("a.b", "", 7)),
        )
        assertEquals(b, BackupCodec.decode(BackupCodec.encode(b)))
        // Streaming variants produce and accept the same format.
        val out = java.io.ByteArrayOutputStream()
        BackupCodec.encodeTo(b, out)
        assertEquals(BackupCodec.encode(b), out.toString(Charsets.UTF_8.name()))
        assertEquals(b, BackupCodec.decodeFrom(out.toByteArray().inputStream()))
    }

    @Test
    fun `rejects foreign and newer files`() {
        assertThrows(BackupFormatException::class.java) { BackupCodec.decode("{\"hello\":1}") }
        assertThrows(BackupFormatException::class.java) { BackupCodec.decode("not json") }
        val newer = BackupCodec.encode(BackupBundle(exportedAt = 0, schemaVersion = 99))
        assertThrows(BackupFormatException::class.java) { BackupCodec.decode(newer) }
    }

    @Test
    fun `drops corrupt rows and ignores unknown keys`() {
        val text = """
            {"format":"screentime-diagnostics-backup","schemaVersion":1,"exportedAt":1,"future":true,
             "screenSessions":[{"start":10,"end":5},{"start":1,"end":2}],
             "appSessions":[{"pkg":"","start":1,"end":2}]}
        """.trimIndent()
        val b = BackupCodec.decode(text)
        assertEquals(listOf(BackupScreenSession(1, 2, null)), b.screenSessions)
        assertEquals(0, b.appSessions.size)
    }

    @Test
    fun `csv escaping`() {
        assertEquals("a,\"b,c\",\"d\"\"e\"\r\n", Csv.row("a", "b,c", "d\"e"))
        assertEquals(",1\r\n", Csv.row(null, 1))
    }
}
