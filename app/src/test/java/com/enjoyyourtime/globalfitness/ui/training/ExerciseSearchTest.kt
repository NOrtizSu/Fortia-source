package com.enjoyyourtime.globalfitness.ui.training

import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.UiText
import com.enjoyyourtime.globalfitness.training.catalog.ExerciseAliases
import com.enjoyyourtime.globalfitness.training.catalog.ExerciseCatalog
import com.enjoyyourtime.globalfitness.training.data.TrainingRepository
import com.enjoyyourtime.globalfitness.training.model.Equipment
import com.enjoyyourtime.globalfitness.training.model.Muscle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The exercise search: the token matching of [TrainingFormat] and the search words of the built-in
 * exercises ([ExerciseAliases]), checked against the English and Spanish master texts and a query read
 * the way the exercise browser reads it (without connector words). The `full` haystacks are the browser's
 * own search text ([searchText]) of every built-in exercise; the plain ones are the name and the
 * exercise's search words alone.
 */
class ExerciseSearchTest {
    @Test
    fun stemsDropOneVerbOrPluralEndingKeepingEnoughOfTheWord() {
        assertEquals("camin", TrainingFormat.stem("caminar"))
        assertEquals("camin", TrainingFormat.stem("caminando"))
        assertEquals("corr", TrainingFormat.stem("corriendo"))
        assertEquals("walk", TrainingFormat.stem("walking"))
        assertEquals("row", TrainingFormat.stem("rows"))
        assertEquals("run", TrainingFormat.stem("runs"))
        assertEquals("sentadilla", TrainingFormat.stem("sentadillas"))
        assertEquals("flexion", TrainingFormat.stem("flexiones"))
        // Too little would be left: "and" would find "clean and press" (the search words find walking).
        assertEquals("andar", TrainingFormat.stem("andar"))
        assertEquals("bus", TrainingFormat.stem("bus"))
        assertEquals("ir", TrainingFormat.stem("ir"))
    }

    @Test
    fun aStemOnlyCountsAtTheStartOfAWord() {
        assertTrue(TrainingFormat.tokenMatches("caminar", "caminata"))
        assertTrue(TrainingFormat.tokenMatches("rows", "seated cable row"))
        assertTrue(TrainingFormat.tokenMatches("sentadillas", "sentadilla bulgara"))
        // As typed, a token still matches anywhere ("curl" in "hammer curl", "dilla" in "sentadilla").
        assertTrue(TrainingFormat.tokenMatches("dilla", "sentadilla"))
        // Its stem only at a word start: "picaminar" is not "caminar".
        assertFalse(TrainingFormat.tokenMatches("caminar", "picaminata"))
        assertFalse(TrainingFormat.tokenMatches("remos", "extremo"))
    }

    @Test
    fun oneAndTwoLetterTokensOnlyMatchTheStartOfAWord() {
        assertFalse(TrainingFormat.tokenMatches("a", "press de banca"))
        assertFalse(TrainingFormat.tokenMatches("ca", "press de banca"))
        assertFalse(TrainingFormat.tokenMatches("ar", "caminar"))
        assertTrue(TrainingFormat.tokenMatches("ca", "caminar"))
        assertTrue(TrainingFormat.tokenMatches("de", "press de banca"))
        assertTrue(TrainingFormat.tokenMatches("b", "press de banca"))
        // Across the Spanish catalog, a letter or two finds only names with a word starting with them, and
        // not most of the catalog (connector words aside: "de" and "en" are in half the names, and the
        // search leaves them out of a query).
        val words = Regex("[^\\p{L}\\p{N}]+")
        val content = spanish.mapValues { (_, text) -> text.split(words).filterNot { it in spanishConnectors }.joinToString(" ") }
        for (token in listOf("a", "e", "o", "s", "de", "la", "es", "ar", "on")) {
            val found = spanish.filterValues { TrainingFormat.tokenMatches(token, it) }
            for ((id, text) in found) assertTrue("$token in $id: $text", text.split(words).any { it.startsWith(token) })
            val real = content.filterValues { TrainingFormat.tokenMatches(token, it) }
            assertTrue("\"$token\" finds ${real.size} of ${spanish.size}", real.size < spanish.size / 2)
        }
    }

    @Test
    fun connectorWordsAreLeftOutOfAQuery() {
        assertEquals(
            listOf("elevaciones", "laterales", "mancuernas"),
            TrainingFormat.searchTokens("Elevaciones laterales con mancuernas", spanishConnectors),
        )
        assertEquals(listOf("press", "banca", "barra"), TrainingFormat.searchTokens("press de banca con la barra", spanishConnectors))
        assertEquals(listOf("bench", "press", "barbell"), TrainingFormat.searchTokens("bench press with a barbell", englishConnectors))
        // A query made only of connectors is searched as typed.
        assertEquals(listOf("de"), TrainingFormat.searchTokens("de", spanishConnectors))
        assertEquals(listOf("en", "la"), TrainingFormat.searchTokens("en la", spanishConnectors))
        // "con" is left out, "concentrado" is not.
        assertEquals(listOf("curl", "concentrado"), TrainingFormat.searchTokens("curl concentrado", spanishConnectors))
        // The name has "al", the user types "de"; the name has no "con" at all.
        assertTrue("lat_pulldown_machine" in search(spanish, "jalón de pecho"))
        assertTrue("dumbbell_lateral_raise" in search(fullSpanish, "elevaciones laterales con mancuernas"))
        assertTrue("barbell_row" in search(fullSpanish, "remo con la barra"))
        assertTrue("barbell_bench_press" in search(fullEnglish, "bench press with a barbell"))
        assertTrue(spanishConnectors.containsAll(listOf("de", "con", "en", "el", "la", "al", "a")))
        assertTrue(englishConnectors.containsAll(listOf("the", "of", "with", "a")))
    }

    @Test
    fun theReverseFlyMachineIsFoundByItsEverydayNames() {
        val queries = listOf(
            "mariposa invertida", "mariposa inversa", "Mariposa Invertida", "peck deck inverso", "pec deck invertido",
            "pájaros en máquina", "aperturas inversas", "contractora inversa", "vuelos posteriores", "reverse fly",
        )
        for (query in queries) assertTrue(query, "reverse_pec_deck" in search(spanish, query))
        for (query in listOf("reverse fly", "reverse pec deck", "rear delt machine", "reverse butterfly", "reverse peck deck")) {
            assertTrue(query, "reverse_pec_deck" in search(english, query))
        }
        // The chest machine keeps its own names and is not the reverse one.
        for (query in listOf("mariposa", "contractora", "peck deck", "aperturas en máquina")) assertTrue(query, "pec_deck" in search(spanish, query))
        assertFalse("pec_deck" in search(spanish, "mariposa invertida"))
        assertFalse("reverse_pec_deck" in search(spanish, "contractora de pecho"))
    }

    @Test
    fun theFirstExercisesAreFoundByTheirEverydayGymNames() {
        val spanishNames = mapOf(
            "vuelos laterales" to "dumbbell_lateral_raise", "laterales en polea" to "cable_lateral_raise",
            "cristos" to "dumbbell_fly", "copa" to "dumbbell_overhead_extension", "predicador" to "ez_bar_preacher_curl",
            "banco scott" to "ez_bar_preacher_curl", "estocadas" to "bodyweight_lunge", "desplantes" to "dumbbell_lunge",
            "jalón de tríceps" to "cable_triceps_pushdown", "tríceps con cuerda" to "rope_triceps_pushdown",
            "polea al pecho" to "lat_pulldown_machine", "serrucho" to "dumbbell_row", "gravitron" to "assisted_pull_up_machine",
            "jaca" to "hack_squat_machine", "dominadas australianas" to "inverted_row", "la silla" to "wall_sit",
            "elevación de talones" to "standing_calf_raise_machine", "patada de burro" to "donkey_kick",
            "encogimientos" to "crunch", "encogimiento de hombros" to "barbell_shrug", "banco romano" to "back_extension",
            "remo al cuello" to "barbell_upright_row", "extensión de pierna" to "leg_extension_machine",
            "femoral tumbado" to "lying_leg_curl_machine", "curl de bíceps" to "dumbbell_curl", "martillo" to "hammer_curl",
            "fondos de tríceps" to "bench_dip", "sentadilla copa" to "dumbbell_goblet_squat", "peso muerto rumano con barra" to "barbell_romanian_deadlift",
            "press militar con mancuernas" to "dumbbell_shoulder_press", "puente" to "glute_bridge", "colgarse" to "dead_hang",
            "lagartijas diamante" to "diamond_push_up", "press francés" to "skull_crusher", "hip thrust" to "barbell_hip_thrust",
        )
        for ((query, id) in spanishNames) assertTrue("\"$query\" finds ${search(spanish, query)}", id in search(spanish, query))
        val englishNames = mapOf(
            "pushdown" to "cable_triceps_pushdown", "air squat" to "bodyweight_squat", "rdl" to "barbell_romanian_deadlift",
            "preacher curl" to "ez_bar_preacher_curl", "leg extensions" to "leg_extension_machine", "australian pull-up" to "inverted_row",
            "side raise" to "dumbbell_lateral_raise", "chest fly" to "dumbbell_fly", "shrugs" to "barbell_shrug",
            "hyperextension" to "back_extension", "lunges" to "bodyweight_lunge", "gravitron" to "assisted_dip_machine",
            "bent-over row" to "barbell_row", "wall squat" to "wall_sit", "hamstring curl" to "seated_leg_curl_machine",
        )
        for ((query, id) in englishNames) assertTrue("\"$query\" finds ${search(english, query)}", id in search(english, query))
    }

    @Test
    fun exercisesAreFoundByTheOtherNamesOfTheirMainMuscleAndEquipment() {
        fun findsAll(haystacks: Map<String, String>, query: String, vararg ids: String) {
            val found = search(haystacks, query)
            assertTrue("\"$query\" finds $found", found.containsAll(ids.toList()))
        }
        findsAll(fullSpanish, "espalda", "lat_pulldown_machine", "barbell_row", "pull_up", "barbell_shrug")
        findsAll(fullSpanish, "pantorrillas", "standing_calf_raise_machine", "seated_calf_raise_machine", "smith_calf_raise", "single_leg_calf_raise")
        findsAll(fullSpanish, "femoral", "lying_leg_curl_machine", "seated_leg_curl_machine", "nordic_curl")
        findsAll(fullSpanish, "pectoral", "barbell_bench_press", "pec_deck", "push_up")
        findsAll(fullSpanish, "brazos", "barbell_curl", "cable_triceps_pushdown")
        findsAll(fullSpanish, "abdomen", "crunch", "plank")
        findsAll(fullSpanish, "smith", "smith_squat", "smith_bench_press", "smith_hip_thrust")
        findsAll(fullSpanish, "sentadilla smith", "smith_squat")
        findsAll(fullSpanish, "pesa rusa", "kettlebell_deadlift", "kettlebell_press", "turkish_get_up")
        findsAll(fullSpanish, "goma", "band_row", "band_curl", "band_face_pull")
        findsAll(fullSpanish, "curl con liga", "band_curl")
        findsAll(fullSpanish, "sin material", "push_up", "bodyweight_squat")
        findsAll(fullEnglish, "back", "lat_pulldown_machine", "barbell_row", "pull_up")
        findsAll(fullEnglish, "calf", "standing_calf_raise_machine", "smith_calf_raise")
        findsAll(fullEnglish, "quadriceps", "leg_extension_machine")
        findsAll(fullEnglish, "kb", "kettlebell_deadlift", "kettlebell_swing")
        // Only the main muscles: the lateral raise also works the traps, and it is not a back exercise.
        assertFalse("dumbbell_lateral_raise" in search(fullSpanish, "espalda"))
        assertFalse("barbell_bench_press" in search(fullSpanish, "brazos"))
        // The words of one muscle or equipment do not find another's.
        assertFalse("lying_leg_curl_machine" in search(fullSpanish, "bíceps"))
        assertFalse("machine_chest_press" in search(fullSpanish, "pecho superior"))
        assertFalse("barbell_curl" in search(fullSpanish, "smith"))
        assertFalse("dumbbell_curl" in search(fullSpanish, "pesa rusa"))
    }

    @Test
    fun aSearchByNameIsNotWidenedByGeneralWords() {
        // "Una" tells exercises apart, so it is not a connector: the single-leg press is not every leg press.
        assertEquals(listOf("prensa", "una", "pierna"), TrainingFormat.searchTokens("prensa a una pierna", spanishConnectors))
        assertEquals(setOf("single_leg_press"), search(fullSpanish, "prensa a una pierna"))
        assertFalse("leg_press_machine" in search(fullEnglish, "single leg press"))
        // No "legs" / "piernas" on the leg muscles: a leg raise is not a calf raise, and "de pie" is inside "piernas".
        for (id in listOf("standing_calf_raise_machine", "seated_calf_raise_machine", "leg_extension_machine")) {
            assertFalse(id, id in search(fullEnglish, "leg raise"))
            assertFalse(id, id in search(fullSpanish, "elevación de piernas"))
        }
        assertTrue(search(fullEnglish, "leg raise").containsAll(listOf("hanging_leg_raise", "captains_chair_leg_raise")))
        assertTrue(search(fullSpanish, "elevación de piernas").containsAll(listOf("hanging_leg_raise", "captains_chair_leg_raise")))
        assertFalse("barbell_back_squat" in search(fullSpanish, "pie"))
        // No "dorsal ancho" on the lats: a wide grip is not every pulldown.
        assertFalse("close_grip_lat_pulldown" in search(fullSpanish, "jalón agarre ancho"))
        // No "cable machine" on the cables: a machine is not a cable.
        assertEquals(setOf("reverse_pec_deck"), search(fullEnglish, "rear delt machine"))
        assertFalse("cable_chest_press" in search(fullEnglish, "chest press machine"))
        assertTrue("machine_chest_press" in search(fullEnglish, "chest press machine"))
    }

    @Test
    fun theMuscleAndEquipmentWordsBarelyWidenASearchByAnExercisesNameOrSearchWords() {
        // Every exercise is found by its name and by each of its search phrases, and those searches (of
        // two words or more) find few exercises only because of the muscle and equipment search words,
        // which are there for a search by that very word ("espalda", "smith"). A general word among them
        // shows here: "piernas" on the four leg muscles added 130 results, "cable machine" on the cables 90.
        fun extra(inSpanish: Boolean): Int {
            val full = if (inSpanish) fullSpanish else fullEnglish
            val bare = if (inSpanish) bareSpanish else bareEnglish
            val connectors = if (inSpanish) spanishConnectors else englishConnectors
            val queries = LinkedHashSet<List<String>>()
            for ((id, phrases) in if (inSpanish) spanishPhrases else englishPhrases) {
                for (phrase in phrases) {
                    val tokens = TrainingFormat.searchTokens(phrase, connectors)
                    assertTrue("\"$phrase\" does not find $id", TrainingFormat.matches(tokens, full.getValue(id)))
                    if (tokens.size >= 2) queries += tokens
                }
            }
            return queries.sumOf { tokens ->
                full.count { (id, text) -> TrainingFormat.matches(tokens, text) && !TrainingFormat.matches(tokens, bare.getValue(id)) }
            }
        }
        val english = extra(inSpanish = false)
        val spanish = extra(inSpanish = true)
        assertTrue("English: $english results only through the muscle and equipment words (at most $EXTRA_ENGLISH)", english <= EXTRA_ENGLISH)
        assertTrue("Spanish: $spanish results only through the muscle and equipment words (at most $EXTRA_SPANISH)", spanish <= EXTRA_SPANISH)
    }

    @Test
    fun everyMuscleAndTheEquipmentWithOtherNamesHaveSearchWords() {
        val string = R.string::class.java
        val keys = mutableSetOf("search_connectors")
        for (m in Muscle.entries) {
            assertEquals(m.code, string.getField("musa_${m.code}").getInt(null), m.searchRes)
            keys += "musa_${m.code}"
        }
        for (e in Equipment.entries) {
            val res = e.searchRes ?: continue
            assertEquals(e.code, string.getField("eqa_${e.code}").getInt(null), res)
            keys += "eqa_${e.code}"
        }
        for (e in listOf(Equipment.CARDIO_MACHINE, Equipment.SPORT, Equipment.OTHER)) assertEquals(e.code, null, e.searchRes)
        // The master file has exactly these keys, with English and Spanish words.
        assertEquals(keys, wordEntries.keys)
        for ((key, texts) in wordEntries) {
            for (text in listOf(texts.first, texts.second)) {
                assertTrue("$key has an empty word: \"$text\"", text.split(',').all { it.isNotBlank() })
            }
        }
        // No muscle is searched by the name of another one.
        val labels = entries(TRAINING).toMap()
        for (m in Muscle.entries) {
            val (en, es) = wordEntries.getValue("musa_${m.code}")
            for (other in Muscle.entries - m) {
                val (otherEn, otherEs) = labels.getValue("muscle_${other.code}")
                assertFalse("${m.code} has ${other.code}", TrainingFormat.normalize(otherEn) in TrainingFormat.searchTokens(en))
                assertFalse("${m.code} has ${other.code}", TrainingFormat.normalize(otherEs) in TrainingFormat.searchTokens(es))
            }
        }
    }

    @Test
    fun scriptsWithoutSpacesStillMatchAnywhere() {
        assertTrue(TrainingFormat.tokenMatches("走", "快走"))
        assertTrue(TrainingFormat.tokenMatches("步行", "快走 步行"))
        assertTrue(TrainingFormat.tokenMatches("ラン", "ランニング"))
        assertEquals("ランニング", TrainingFormat.stem("ランニング"))
    }

    @Test
    fun walkingIsFoundByTheWordsPeopleUseForIt() {
        for (query in listOf("caminar", "Caminar", "andar", "paseo", "caminata", "caminando", "pasear")) {
            assertTrue("$query in Spanish", "outdoor_walk" in search(spanish, query))
        }
        for (query in listOf("caminar", "andar")) {
            val found = search(spanish, query)
            assertTrue("$query: $found", found.containsAll(listOf("outdoor_walk", "treadmill_walk")))
        }
        assertTrue("incline_treadmill_walk" in search(spanish, "caminar inclinado"))
        assertTrue("incline_treadmill_walk" in search(spanish, "cinta cuesta"))
        assertTrue("nordic_walking" in search(spanish, "caminar bastones"))
        for (query in listOf("walk", "walking", "Walks", "stroll")) {
            assertTrue("$query in English", "outdoor_walk" in search(english, query))
        }
        assertTrue(search(english, "treadmill walk").containsAll(listOf("treadmill_walk", "incline_treadmill_walk")))
        assertTrue("incline_treadmill_walk" in search(english, "12-3-30"))
        // Walking is not found by every word that merely contains part of it.
        assertFalse("outdoor_walk" in search(spanish, "camion"))
    }

    @Test
    fun searchWordsFindTheOtherNamesOfAnExercise() {
        assertTrue("pec_deck" in search(spanish, "contractor"))
        assertTrue("rowing_machine" in search(english, "erg"))
        assertTrue("jump_rope" in search(spanish, "comba"))
        assertTrue("foam_roll_quads" in search(spanish, "rodillo"))
    }

    @Test
    fun theExercisesAndSportsOf18AreFoundByTheWordsPeopleUse() {
        fun findsAll(haystacks: Map<String, String>, query: String, vararg ids: String) {
            val found = search(haystacks, query)
            assertTrue("\"$query\" finds $found", found.containsAll(ids.toList()))
        }
        findsAll(spanish, "muscle up", "bar_muscle_up", "ring_muscle_up")
        findsAll(spanish, "pino", "wall_handstand", "handstand", "wall_handstand_push_up")
        findsAll(spanish, "calistenia", "front_lever", "back_lever", "tuck_planche", "human_flag")
        findsAll(spanish, "pesa rusa", "kettlebell_halo", "american_kettlebell_swing", "kettlebell_overhead_carry")
        findsAll(spanish, "halterofilia", "push_jerk", "clean_and_jerk", "squat_snatch", "snatch_pull")
        // "Arrancada" in Spain, "arranque" in much of Latin America.
        findsAll(
            spanish, "arranque",
            "power_snatch", "hang_power_snatch", "squat_snatch", "snatch_balance", "snatch_pull", "dumbbell_snatch", "kettlebell_snatch",
        )
        findsAll(spanish, "barra hexagonal", "trap_bar_deadlift")
        findsAll(spanish, "strongman", "yoke_carry", "log_press", "atlas_stone", "tyre_flip", "sandbag_to_shoulder")
        findsAll(spanish, "neumático", "tyre_flip")
        findsAll(spanish, "trx", "suspension_row", "suspension_chest_press", "suspension_pike", "suspension_fallout")
        findsAll(spanish, "pelota suiza", "swiss_ball_crunch", "swiss_ball_pass", "stir_the_pot")
        findsAll(spanish, "fitball", "swiss_ball_crunch", "swiss_ball_hamstring_curl")
        findsAll(spanish, "bosu", "bosu_squat", "bosu_push_up", "bosu_balance")
        findsAll(spanish, "pilates", "pilates", "pilates_hundred", "pilates_teaser", "pilates_shoulder_bridge")
        findsAll(spanish, "saco", "heavy_bag", "bag_kicks", "knee_strikes")
        findsAll(spanish, "boxeo", "shadow_boxing", "heavy_bag", "speed_bag", "pad_work", "shadow_hooks", "shadow_uppercuts")
        findsAll(spanish, "manoplas", "pad_work")
        findsAll(spanish, "esquiar", "alpine_skiing", "cross_country_skiing")
        findsAll(spanish, "ping pong", "table_tennis")
        findsAll(spanish, "patines", "inline_skating", "ice_skating")
        findsAll(spanish, "piragua", "kayaking")
        findsAll(spanish, "nadar en el mar", "open_water_swimming")
        findsAll(english, "muscle up", "bar_muscle_up", "ring_muscle_up")
        findsAll(english, "hex bar", "trap_bar_deadlift")
        findsAll(english, "stability ball", "swiss_ball_crunch", "swiss_ball_pike")
        findsAll(english, "punching bag", "heavy_bag")
        findsAll(english, "ping pong", "table_tennis")
        findsAll(english, "rollerblade", "inline_skating")
        findsAll(english, "skiing", "alpine_skiing", "cross_country_skiing")
        // No false friends: padel is not paddling, the rowing machine is not rowing on the water by name alone.
        assertFalse("kayaking" in search(spanish, "pádel"))
        assertFalse("padel" in search(spanish, "piragua"))
        assertFalse("rowing_machine" in search(spanish, "remo en el agua"))
        assertFalse("plank" in search(spanish, "planche"))
        // "Gancho" is the hook; the uppercut is not found by it.
        assertTrue("shadow_hooks" in search(spanish, "gancho"))
        assertFalse("shadow_uppercuts" in search(spanish, "gancho"))
    }

    @Test
    fun everySearchWordStringBelongsToABuiltInExerciseAndIsNamedAfterIt() {
        val ids = ExerciseCatalog.all.map { it.id }.toSet()
        assertEquals(emptySet<String>(), ExerciseAliases.ids - ids)
        val string = R.string::class.java
        for (id in ExerciseAliases.ids) {
            val field = runCatching { string.getField("exa_$id") }.getOrNull()
            assertNotNull("missing string exa_$id", field)
            assertEquals("exa_$id is not the search words of $id", field!!.getInt(null), ExerciseAliases[id])
        }
        // The master file has exactly these keys, each once, with English and Spanish words.
        val keys = aliasEntries.map { it.first }
        assertEquals("repeated: ${keys.groupingBy { it }.eachCount().filterValues { it > 1 }.keys}", keys.size, keys.toSet().size)
        assertEquals(ExerciseAliases.ids.map { "exa_$it" }.toSet(), keys.toSet())
        for ((key, texts) in aliasEntries) {
            for (text in listOf(texts.first, texts.second)) {
                assertTrue("$key has an empty word: \"$text\"", text.split(',').all { it.isNotBlank() })
            }
        }
        // The first new exercises' words are there.
        for (id in listOf("outdoor_walk", "treadmill_walk", "incline_treadmill_walk", "jump_rope", "foam_roll_quads")) {
            assertNotNull(id, ExerciseAliases[id])
        }
    }

    // ---- the catalog as the browser searches it, from the master texts -------------------------------

    /** id -> normalized name and search words, in English and Spanish. */
    private val english: Map<String, String>
    private val spanish: Map<String, String>

    /** The whole text the browser searches ([searchText]): with the equipment, the muscles and their search words. */
    private val fullEnglish: Map<String, String>
    private val fullSpanish: Map<String, String>

    /** That text without the muscle and equipment search words (`musa_`, `eqa_`). */
    private val bareEnglish: Map<String, String>
    private val bareSpanish: Map<String, String>

    /** id -> the exercise's name and each of its search phrases. */
    private val englishPhrases: Map<String, List<String>>
    private val spanishPhrases: Map<String, List<String>>
    private val aliasEntries: List<Pair<String, Pair<String, String>>> = entries(ALIASES)
    private val wordEntries: Map<String, Pair<String, String>> = entries(WORDS).toMap()
    private val englishConnectors = TrainingFormat.connectors(wordEntries.getValue("search_connectors").first)
    private val spanishConnectors = TrainingFormat.connectors(wordEntries.getValue("search_connectors").second)

    init {
        val names = NAMES.flatMap(::entries).toMap()
        val aliases = aliasEntries.toMap()
        val ids = ExerciseCatalog.all.map { it.id }
        fun haystack(id: String, pick: (Pair<String, String>) -> String): String {
            val name = names["ex_$id"] ?: throw AssertionError("no name for $id")
            return TrainingFormat.normalize(listOfNotNull(pick(name), aliases["exa_$id"]?.let(pick)).joinToString(" "))
        }
        english = ids.associateWith { haystack(it) { p -> p.first } }
        spanish = ids.associateWith { haystack(it) { p -> p.second } }
        // The browser's own text of each exercise, its string resources read from the master files.
        val texts = names + aliases + wordEntries + entries(TRAINING) + entries(SPORTS) + entries(INFO)
        val keys = R.string::class.java.fields.associate { it.getInt(null) to it.name }
        val exercises = TrainingRepository.buildExercises(ExerciseCatalog.all, emptyList(), emptyMap())
        fun full(words: Boolean, pick: (Pair<String, String>) -> String): Map<String, String> {
            val text = { res: Int ->
                val key = keys.getValue(res)
                if (!words && (key.startsWith("musa_") || key.startsWith("eqa_"))) "" else pick(texts.getValue(key))
            }
            return exercises.mapValues { (_, e) -> e.searchText(text((e.name as UiText.Res).id), text) }
        }
        fullEnglish = full(words = true) { p -> p.first }
        fullSpanish = full(words = true) { p -> p.second }
        bareEnglish = full(words = false) { p -> p.first }
        bareSpanish = full(words = false) { p -> p.second }
        fun phrases(id: String, pick: (Pair<String, String>) -> String): List<String> =
            listOf(pick(names.getValue("ex_$id"))) + aliases["exa_$id"]?.let(pick)?.split(',')?.map { it.trim() }.orEmpty()
        englishPhrases = ids.associateWith { phrases(it) { p -> p.first } }
        spanishPhrases = ids.associateWith { phrases(it) { p -> p.second } }
    }

    /** The exercises a query finds: Spanish connectors are left out of a Spanish search, English ones of an English one. */
    private fun search(haystacks: Map<String, String>, query: String): Set<String> {
        val connectors = if (haystacks === spanish || haystacks === fullSpanish || haystacks === bareSpanish) spanishConnectors else englishConnectors
        val tokens = TrainingFormat.searchTokens(query, connectors)
        return haystacks.filterValues { TrainingFormat.matches(tokens, it) }.keys
    }

    /** key -> (English, Spanish) of a master file, found from the working directory (the module) upwards. */
    private fun entries(master: String): List<Pair<String, Pair<String, String>>> {
        val file = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
            .map { File(it, master) }
            .firstOrNull { it.isFile }
        assertNotNull("$master not found above ${System.getProperty("user.dir")}", file)
        return file!!.readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { line ->
                val (key, value) = line.split(" = ", limit = 2)
                val parts = value.split(" ||| ")
                assertEquals("$key needs exactly one English and one Spanish text", 2, parts.size)
                key.trim() to (parts[0].trim() to parts[1].trim())
            }
    }

    private companion object {
        val NAMES = listOf("tools/i18n/src/master/97_exercises.txt", "tools/i18n/src/master/97_sports.txt")
        const val SPORTS = "tools/i18n/src/master/97_sports.txt"
        const val ALIASES = "tools/i18n/src/master/97_exercise_aliases.txt"
        const val WORDS = "tools/i18n/src/master/97_search_words.txt"
        const val TRAINING = "tools/i18n/src/master/96_training.txt"
        const val INFO = "tools/i18n/src/master/99_exercise_info.txt"

        /**
         * How many results the names and search phrases of the whole catalog may get, in one language, only
         * because of the muscle and equipment search words (144 in English and 188 in Spanish when written:
         * the free weights being "free" in both, and in Spanish the Smith machine being a "máquina" and a
         * "barra guiada", kept because that is what people type). Adding a word that raises them is a
         * choice to make, not to slip in.
         */
        const val EXTRA_ENGLISH = 165
        const val EXTRA_SPANISH = 215
    }
}
