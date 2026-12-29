package dev.terra.t

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class TphTest {
    private val manifest = """{"id":"test.id","name":"Demo","description":"Example","author":"TerraT","version":"1","target_version":"31.*"}"""
    private val rule = """[{"class":"dev.terra.t.Greeting","method":"text","type":"replace","value":"string:Hi"}]"""

    private fun archive(m: String = manifest, h: String = rule, extra: String? = null): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun add(key: String, data: String) {
                zip.putNextEntry(ZipEntry(key))
                zip.write(data.toByteArray())
                zip.closeEntry()
            }
            add("manifest.json", m)
            add("hooks.json", h)
            if (extra != null) add(extra, "x")
        }
        return out.toByteArray()
    }

    private fun rejects(bytes: ByteArray) {
        assertTrue(runCatching { Tph.parse(bytes) }.isFailure)
    }

    @Test fun demoArchive() {
        val demo = listOf("../sample_plugins", "sample_plugins").map { File(it, "hello_terrat.tph") }
            .first { it.isFile }
        val a = Tph.parse(demo.readBytes())
        assertEquals("hello_terrat", a.info.id)
        assertTrue(a.matches("99.0.1"))
        assertFalse(a.info.enabled)
        assertFalse(a.info.hasDex)
        assertEquals("dev.terra.t.Greeting", a.rules.single().owner)
        assertTrue(a.rules.single().value.toString().startsWith("Привет"))
    }

    @Test fun versionBoundaries() {
        val plugin = Tph.parse(archive())
        assertTrue(plugin.matches("31.2.0"))
        assertFalse(plugin.matches("310.2.0"))
        assertEquals(64, plugin.info.sha256.length)
        assertEquals("Hi", plugin.rules.single().value)
    }

    @Test fun onlySafeNamesAndLimitedBytes() {
        rejects(archive(m = manifest.replace("test.id", "../any")))
        rejects(archive(extra = "../patch.dex"))
        rejects(archive(extra = "patch.dex"))
        rejects(archive(extra = "/manifest.json"))
        rejects(archive(h = " ".repeat(70000) + rule))
        rejects(ByteArray(Tph.MAX_BYTES + 1))
    }

    @Test fun ruleShapeAndTargets() {
        rejects(archive(h = rule.replace("string:Hi", "int:42")))
        rejects(archive(h = rule.replace("Greeting", "Other")))
        rejects(archive(h = rule.replace("replace", "typo")))
        rejects(archive(h = "[]"))
        val block = rule.replace("\"value\":\"string:Hi\"", "\"block\":true")
        assertEquals("", Tph.parse(archive(h = block)).rules.single().value)
        rejects(archive(h = block.replace("replace", "after")))
    }

    @Test fun typedRules() {
        val ad = """[{"class":"com.ss.android.ugc.aweme.feed.model.Aweme","method":"isAd","type":"before","value":"boolean:true"}]"""
        assertEquals(true, Tph.parse(archive(h = ad)).rules.single().value)
        val count = ad.replace("isAd", "getAwemeType").replace("before","after").replace("boolean:true","int:0")
        assertEquals(0, Tph.parse(archive(h = count)).rules.single().value)
        rejects(archive(h = count.replace("int:0", "int:NaN")))
    }
}
