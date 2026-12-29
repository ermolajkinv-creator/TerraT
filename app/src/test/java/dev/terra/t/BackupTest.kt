package dev.terra.t

import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    @Test fun roundTripOnlyPublicSettings() {
        val public = mapOf(
            "amoled" to true, "ghostDm" to false, "speed" to "1.25", "region" to "JP",
            "words" to "#футбол\nкошки 🐾", "badgeX" to .5f, "badgeY" to 0f
        )
        val privateValues = mapOf("tph.allow.fake" to true, "log" to "secret", "unknown" to "internal")
        val encoded = Backup.encode(public + privateValues)
        assertFalse(encoded.contains("secret"))
        assertFalse(encoded.contains("tph."))
        assertEquals(public, Backup.decode(encoded.byteInputStream()))
    }

    @Test fun rejectUntrustedSettingsAndWrongTypes() {
        for (pair in listOf(
            """"tph.enable.dex":true""", """"speed":1.25""", """"speed":"12.0"""",
            """"region":"ZZ"""", """"words":42""", """"badgeX":1.01""",
            """"badgeY":-1""", """"amoled":"true"""", """"log":"foreign""""
        )) {
            val text = """{"format":"TerraT/1","copy":true,$pair}"""
            assertThrows(Exception::class.java) { Backup.decode(text.byteInputStream()) }
        }
    }

    @Test fun rejectDamagedOrOversizedFiles() {
        val valid = Backup.encode(emptyMap<String, Any>())
        assertTrue(Backup.decode(valid.byteInputStream()).isEmpty())
        for (bad in listOf("{}", valid + "{}", valid + " ".repeat(65536),
            """{"format":"TerraT/1","words":"${"x".repeat(8193)}"}"""
        )) {
            assertThrows(Exception::class.java) { Backup.decode(bad.byteInputStream()) }
        }
    }
}
