package dev.rankedgym

import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LicenseIndexB03Test {
    private val assets = File("src/main/assets")

    @Test fun refusesUntrustedNoticePaths() {
        assertTrue(licenseNoticePathB03("credits/ATTRIBUTION.md"))
        assertTrue(licenseNoticePathB03("licenses/notices/" + "a".repeat(64) + ".txt"))
        for (path in listOf("licenses/index.json", "credits/../credits/ATTRIBUTION.md", "credits/ANY",
            "licenses/notices/../credits/ATTRIBUTION.md", "licenses\\notices\\a.txt",
            "/credits/ATTRIBUTION.md", "https://example.test/license.txt",
            "licenses/notices/" + "a".repeat(64) + ".txt/..")) {
            assertFalse(path, licenseNoticePathB03(path))
        }
    }

    @Test fun embeddedNoticeReferencesMatchExactBundledBytesAndUnknownIsVisible() {
        val registry = Json.decodeFromString<LicenseIndexB03>(
            File(assets, "licenses/index.json").readText(Charsets.UTF_8)
        )
        assertEquals(1, registry.format)
        assertEquals(registry.entries.size, registry.entries.map { it.key }.toSet().size)
        val platform = registry.entries.filter { it.kind == "RUNTIME" }
        assertTrue(platform.any { it.status == "ARCHIVE_TEXT" })
        assertTrue(platform.any { it.status == "POM_ONLY" })
        assertTrue(platform.any { it.status == "UPSTREAM_PARTIAL" })
        assertTrue(platform.any { it.status == "UPSTREAM_TEXT" })
        assertTrue(registry.entries.any { it.kind == "NATIVE" && it.status == "NATIVE_EXACT_SAMPLE" })
        assertTrue(registry.sampleNotices.isNotEmpty())
        val referenced = registry.entries.flatMap { it.notices }
        assertTrue(referenced.any { it.path == "rig/ATTRIBUTION.md" })
        assertTrue(referenced.any { it.path == "label21/tessdata/LICENSE" })
        assertTrue(referenced.any { it.path == "credits/manrope-OFL.txt" })
        for (notice in referenced.distinctBy { it.path }) {
            assertTrue(licenseNoticePathB03(notice.path))
            val file = File(assets, notice.path)
            assertTrue(notice.path, file.isFile)
            assertTrue(file.length() in 1..256 * 1024L)
            val hash = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).hex26()
            assertEquals(notice.path, notice.sha256, hash)
        }
    }
}
