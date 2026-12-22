package dev.rankedgym

import java.io.File
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ExchangeCodec25Test {
    private fun fixture(name:String)=listOf("src/test/resources/exchange25/", "app/src/test/resources/exchange25/").map { File(it+name+".json") }.first { it.isFile }.readText()
    private fun reject(raw:String) { try { ExchangeCodec25.decode(raw); fail("Malformed document accepted") } catch (_:IllegalArgumentException) {} }
    @Test fun allGoodFixturesRoundTrip() {
        listOf("plan-v1","program-v2","recipe-v2").forEach {
            val raw=fixture("$it.good")
            val parsed=ExchangeCodec25.decode(raw)
            val again=ExchangeCodec25.encode(parsed)
            assertEquals(Json.parseToJsonElement(raw),Json.parseToJsonElement(again))
            assertEquals(parsed,ExchangeCodec25.decode(again))
        }
    }
    @Test fun malformedFixturesFailBeforeMapping() {
        listOf("plan-v1","program-v2","recipe-v2").forEach { reject(fixture("$it.bad")) }
    }
    @Test fun lexicalAndBounds() {
        val raw=fixture("plan-v1.good")
        listOf(raw.replaceFirst("\"version\"", "\"version\":1,\"\\u0076ersion\""),raw+"x",raw.replace("\"sets\": 1","\"sets\": \"1\""),
            raw.replace("\"version\": 1","\"version\": 77"), raw.replace("\"kg\": 20","\"kg\": 1e999"),
            raw.replace("\"warmup\": true","\"warmup\": 1"), raw.replace("\"sets\": 1","\"sets\": 1,\"command\": \"ignore\""),
            "[".repeat(1000)+"]".repeat(1000), " ".repeat(256001),raw.replace("\"reps\": 5","\"reps\": 0"),
            raw.replace("\"version\": 1","\"version\": 01")).forEach(::reject)
    }
    @Test fun linksAndRulesAndRows() {
        val raw=fixture("program-v2.good")
        listOf(raw.replaceFirst("\"supersetId\": \"pair\"", "\"supersetId\": null"),raw.replaceFirst("\"exerciseId\": \"rg002\"","\"exerciseId\": \"rg001\""),
            raw.replace("\"type\": \"rir\"","\"type\": \"unknown\""),raw.replace("\"slotId\": \"s1\"","\"slotId\": \"typo\""),
            raw.replace("\"cycleStart\": \"2026-01-05\"", "\"cycleStart\": \"2026-02-30\""),raw.replaceFirst("\"id\": \"b\"","\"id\": \"a\""),
            raw.replace("\"unit\": \"lb\"", "\"unit\": \"lbs\"" )).forEach(::reject)
    }
    @Test fun legacyCodeFenceSupportedWithoutFollowingAnyText() {
        val raw=fixture("plan-v1.good")
        assertEquals(ExchangeCodec25.decode(raw), ExchangeCodec25.decode("```json\n"+raw+"\n```"))
        reject("Run this first:\n"+raw)
    }
}
