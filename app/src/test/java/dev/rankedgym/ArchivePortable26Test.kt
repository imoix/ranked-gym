package dev.rankedgym

import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class ArchivePortable26Test {
    @Test fun oldWriterFixtureRemainsReadable() {
        val text=checkNotNull(javaClass.getResourceAsStream("/archive-v1.synthetic.b64")).bufferedReader().use { it.readText() }
        val fixture=Base64.getMimeDecoder().decode(text)
        assertEquals("RGYM01",fixture.copyOfRange(0,6).decodeToString())
        val data=ArchiveCodec.decrypt(fixture,"fixture-pass-26")
        assertTrue(data.sessions.isEmpty())
        assertTrue(data.settings.isEmpty())
    }

    @Test fun v2KeepsValuesAndRejectsWrongPasswordDamageUnknownVersion() {
        val time=1767268800000L
        val data=Archive(created=time,
            settings=mapOf("name" to "Synthetic","restSeconds" to "45","target:Bench press" to "35"),
            entries=listOf(Entry(id="synthetic-water",day="2026-01-01",water=330,stamped=time)))
        val pass="fixture-v2-only"
        val encoded=ArchiveCodec.encrypt(data,pass)
        assertEquals("RGYM02",encoded.copyOfRange(0,6).decodeToString())
        assertEquals(data,ArchiveCodec.decrypt(encoded,pass))
        assertTrue(runCatching { ArchiveCodec.decrypt(encoded,"fictional-password") }.isFailure)
        val damage=encoded.clone().also { it[it.lastIndex]=(it.last().toInt() xor 1).toByte() }
        assertTrue(runCatching { ArchiveCodec.decrypt(damage,pass) }.isFailure)
        val unknown=encoded.clone().also { it[5]='9'.code.toByte() }
        assertTrue(runCatching { ArchiveCodec.decrypt(unknown,pass) }.isFailure)
        assertTrue(runCatching { ArchiveCodec.decrypt(encoded.copyOf(49),pass) }.isFailure)
    }

    @Test fun onlyPortableSettingsAreWritten() {
        val safe=mapOf("kcal" to "2222","ready" to "true","restSeconds" to "80")
        val device=mapOf("restSession" to "ephemeral","restUntil" to "0","pinSalt" to "synthetic-pin-material",
            "autoFolderUri" to "content://not-real","healthAccess" to "true","providerToken" to "synthetic-token")
        val data=Archive(settings=safe+device)
        assertEquals(safe,portableSettings26(data.settings))
        assertEquals(safe,ArchiveCodec.decrypt(ArchiveCodec.encrypt(data,"fixture-pass-26"),"fixture-pass-26").settings)
    }
}
