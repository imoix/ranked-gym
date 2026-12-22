package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class ArchiveTest {
    @Test
    fun blockRestore() {
        val plan = parsePlan(samplePlan)
        val raw = planJson(plan)
        val light = plan.deload()
        val block = TrainingBlock(raw, 20000, listOf(raw, planJson(light)), true)
        val archive =
            Archive(
                settings = mapOf("plan" to raw, "block" to block.encode(), "missChoice" to "move")
            )
        val restored = ArchiveCodec.decode(ArchiveCodec.encode(archive))
        assertEquals(block, readBlock(restored.settings["block"], ExerciseBook()))
        assertEquals(light, block.resolve(plan, 20007, ExerciseBook()))
        assertEquals(plan, block.resolve(plan, 20014, ExerciseBook()))
        assertEquals(plan, block.copy(repeating = false).resolve(plan, 20014, ExerciseBook()))
        assertNull(readBlock(null, ExerciseBook()))
        assertTrue(
            runCatching {
                readBlock(
                    block.copy(weeks = listOf(raw.replace("Push", "Pull"))).encode(),
                    ExerciseBook(),
                )
            }
                .isFailure
        )
    }

    @Test
    fun cycleArchive() {
        val rules =
            mapOf(
                "rg001" to GrowthRule(false, 2.5, percentages = listOf(70, 80, 60), start = 20000),
                "rg002" to GrowthRule(false, 1.0, reserve = 2),
            )
        val archive = Archive(settings = mapOf("growth" to encodeRules(rules)))
        assertEquals(
            rules,
            decodeRules(ArchiveCodec.decode(ArchiveCodec.encode(archive)).settings["growth"]),
        )
        assertEquals(
            GrowthRule(true, 2.5),
            decodeRules("""{"rg001":{"doubleMode":true,"step":2.5}}""")["rg001"],
        )
        assertFalse(GrowthRule(false, 2.5, percentages = listOf(101)).valid())
        assertFalse(GrowthRule(true, 2.5, reserve = 2).valid())
    }

    @Test
    fun individualProgression() {
        val rules =
            mapOf("rg001" to GrowthRule(true, 1.25, 6, 9), "rg002" to GrowthRule(false, 5.0))
        val snapshot = Archive(settings = mapOf("growth" to encodeRules(rules)))
        val loaded = ArchiveCodec.decode(ArchiveCodec.encode(snapshot))
        assertEquals(rules, decodeRules(loaded.settings["growth"]))
        assertTrue(decodeRules(null).isEmpty())
        assertTrue(
            runCatching { decodeRules(encodeRules(mapOf("rg001" to GrowthRule(true, 0.0, 8, 8)))) }
                .isFailure
        )
    }

    @Test
    fun personalLibrary() {
        val own = PersonalMove("My press", Muscle.CHEST, "D")
        val book =
            ExerciseBook(custom = listOf(own), stars = setOf(own.id), hidden = setOf("rg001"))
        val m = book.visible().first()
        assertEquals(own.id, m.id)
        assertTrue(m.paired)
        assertFalse(book.visible().any { it.id == "rg001" })
        assertEquals(
            m.name,
            parsePlan(samplePlan.replace("Bench press", "My press"), book)
                .single()
                .items
                .single()
                .name,
        )
        val row =
            effort.copy(movementId = m.id, name = m.name, muscle = m.muscle, arms = Arms.ALTERNATE)
        val snapshot =
            archive.copy(sets = listOf(row), settings = mapOf("library" to book.encode()))
        assertEquals(snapshot, ArchiveCodec.decode(ArchiveCodec.encode(snapshot)))
        assertTrue(runCatching { book.copy(custom = listOf(own, own)).checkValid() }.isFailure)
        assertTrue(
            runCatching { book.copy(custom = listOf(own.copy(name = "Bench press"))).checkValid() }
                .isFailure
        )
        assertEquals(m, row.movement())
        val prior = row.copy(movementId = null)
        val state =
            State(
                listOf(
                    session,
                    session.copy(id = "trash", deletedAt = 3),
                    Session(id = "live", title = "x"),
                ),
                listOf(prior, row.copy(session = "trash"), row.copy(session = "live")),
                emptyList(),
            )
        assertEquals(listOf(prior), state.progress(m).single().second)
        assertTrue(state.progress(exercise("Bench press")!!).isEmpty())
    }

    @Test
    fun temporarySwap() {
        val book = ExerciseBook().swap("day", "rg001", "rg002")
        assertEquals("rg002", book.forDay("day", catalogue.first()).id)
        assertEquals(
            "Жим гантелей на наклонной",
            book
                .repeatNames(
                    "day",
                    listOf(effort.copy(name = catalogue.first().name, movementId = "rg001")),
                )
                .single(),
        )
        assertEquals("rg001", book.forDay("other", catalogue.first()).id)
        assertTrue(runCatching { book.swap("day", "rg001", "rg014").checkValid() }.isFailure)
    }

    @Test
    fun library() {
        assertEquals(200, catalogue.size)
        assertEquals(200, catalogue.distinctBy { it.id }.size)
        catalogue.forEach { m ->
            assertEquals(m, exercise(m.en))
            assertEquals(m, exercise(m.name))
            assertEquals(m, byCode[m.id])
        }
        assertTrue(exercise("Bench press")!!.matches("лежа"))
        assertTrue(exercise("Hammer curl")!!.paired)
        assertFalse(exercise("Dumbbell lunges")!!.paired)
    }

    @Test
    fun alpha03Migration() {
        val raw =
            """{"sessions":[{"id":"s","title":"Push","started":1}],"sets":[{"id":"a","session":"s","name":"Подъём гантелей на бицепс","muscle":"BICEPS","kg":12.5,"reps":8,"rpe":8,"warmup":true,"note":"test","restSec":45},{"id":"b","session":"s","name":"Планка","muscle":"ABS","kg":0,"reps":12}]}"""
        val sets = ArchiveCodec.decode(raw.encodeToByteArray()).sets
        assertEquals(SetKind.WARMUP, sets.first().kind)
        assertEquals("rg014", sets.first().movementId)
        assertNull(sets.first().arms)
        assertNull(sets.first().estimate())
        assertEquals(45L, sets.first().restSec)
        assertNull(sets.last().movementId)
        assertEquals(12, sets.last().repCount())
    }

    @Test
    fun notesAndPlans() {
        val parsed = Metrics.parse("Seated dumbbell curl\n10x8").sets.single()
        val item = exercise(parsed.name)!!
        val plan = parsePlan(samplePlan.replace("Bench press", item.en))
        assertEquals(item.name, plan.single().items.single().name)
        assertEquals("rg092", item.id)
    }

    @Test
    fun newSets() {
        val curl = exercise("Dumbbell curl")!!
        val row =
            effort.copy(
                name = curl.name,
                movementId = curl.id,
                muscle = curl.muscle,
                kg = 10.0,
                reps = 6,
                kind = SetKind.TOP,
                arms = Arms.ALTERNATE,
            )
        assertEquals(12.0, row.estimate()!!, 0.001)
        assertNull(row.copy(kind = SetKind.DROP).estimate())
        assertEquals(0, row.copy(kind = SetKind.HOLD).repCount())
        val saved = archive.copy(sets = listOf(row))
        assertEquals(saved, ArchiveCodec.decode(ArchiveCodec.encode(saved)))
        assertTrue(
            runCatching { saved.copy(sets = listOf(row.copy(movementId = "bad"))).validate() }
                .isFailure
        )
    }

    private val session = Session(title = "Ноги", started = 1000, ended = 2000)
    private val effort =
        Effort(session = session.id, name = "Присед", muscle = Muscle.QUADS, kg = 70.5, reps = 8)
    private val archive =
        Archive(
            sessions = listOf(session),
            sets = listOf(effort),
            entries = listOf(Entry(water = 250)),
            settings = mapOf("en" to "false", "goal" to "2", "name" to "Я"),
        )

    @Test
    fun oldAndNewJournal() {
        val legacy =
            """{"sessions":[{"id":"s","title":"Push","started":1}],"sets":[{"session":"s","name":"press","muscle":"CHEST","kg":60,"reps":10,"rir":2}]}"""
        val old = ArchiveCodec.decode(legacy.encodeToByteArray())
        assertNull(old.sets.single().rpe)
        assertEquals(2, old.sets.single().rir)
        val newer =
            archive.copy(
                sessions = listOf(session.copy(note = "day")),
                sets = listOf(effort.copy(rpe = 8, note = "lift", restSec = 100)),
                settings = mapOf("useRpe" to "true"),
            )
        assertEquals(newer, ArchiveCodec.decode(ArchiveCodec.encode(newer)))
        assertTrue(
            runCatching { archive.copy(sets = listOf(effort.copy(rir = 2, rpe = 8))).validate() }
                .isFailure
        )
    }

    private val password = "сохранить 123"

    @Test
    fun roundTripAndFailures() {
        val bytes = ArchiveCodec.encrypt(archive, password)
        assertEquals(archive, ArchiveCodec.decrypt(bytes, password))
        assertTrue(runCatching { ArchiveCodec.decrypt(bytes, "wrong password") }.isFailure)
        bytes[bytes.lastIndex] = (bytes.last() + 1).toByte()
        assertTrue(runCatching { ArchiveCodec.decrypt(bytes, password) }.isFailure)
        assertTrue(runCatching { ArchiveCodec.decrypt(bytes.copyOf(18), password) }.isFailure)
    }

    @Test
    fun badLinksAndSettings() {
        for (invalid in
            listOf(
                archive.copy(sessions = emptyList()),
                archive.copy(sets = listOf(effort, effort)),
                archive.copy(settings = mapOf("goal" to "17")),
                archive.copy(sets = listOf(effort.copy(reps = -1))),
                archive.copy(sessions = listOf(session.copy(ended = null), Session(title = "B"))),
            )) {
            assertTrue(runCatching { invalid.validate() }.isFailure)
        }
    }

    @Test
    fun timerAndProfileArePortable() {
        archive
            .copy(
                settings =
                    mapOf(
                        "restSeconds" to "120",
                        "restUntil" to "1888888888888",
                        "pausedRest" to "0",
                        "en" to "true",
                        "plan" to samplePlan,
                        "target:Bench press" to "120",
                    )
            )
            .validate()
    }

    @Test
    fun trashExcludesHistory() {
        val trash = session.copy(deletedAt = now())
        val state = State(listOf(trash), listOf(effort), emptyList())
        assertTrue(state.history.isEmpty())
        assertTrue(state.trash.single() == trash)
        assertEquals(0, state.xp)
        assertTrue(state.weekly(session.started.day()).isEmpty())
    }

    @Test
    fun sameWorkoutIgnoresIds() {
        assertTrue(matchingSets(listOf(effort), listOf(effort.copy(id = uid(), session = uid()))))
        assertFalse(matchingSets(listOf(effort), listOf(effort.copy(kg = 75.0))))
    }
}
