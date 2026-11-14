package com.enjoyyourtime.globalfitness.domain

import com.enjoyyourtime.globalfitness.food.catalog.FoodSearch
import com.enjoyyourtime.globalfitness.food.model.FoodItem
import com.enjoyyourtime.globalfitness.food.model.FoodRef
import com.enjoyyourtime.globalfitness.food.model.FoodUnit
import com.enjoyyourtime.globalfitness.food.model.Nutrients
import com.enjoyyourtime.globalfitness.scale.ScaleRegistry
import com.enjoyyourtime.globalfitness.ui.training.TrainingFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The letters every search folds ([SearchFolding]): the food, exercise and scale searches agree. */
class SearchFoldingTest {
    private val normalizers: List<Pair<String, (String) -> String>> = listOf(
        "food" to FoodSearch::normalize,
        "exercise" to TrainingFormat::normalize,
        "scale" to ScaleRegistry::normalize,
    )

    private fun item(id: String, name: String) =
        FoodItem(FoodRef.Catalog(id), name, null, FoodUnit.G, Nutrients(kcal = 100.0), 100.0, emptyList(), null)

    @Test
    fun turkishDottedAndDotlessIAreOneLetter() {
        for ((what, n) in normalizers) {
            assertEquals(what, n("isirgan"), n("ISIRGAN"))
            assertEquals(what, n("isirgan"), n("ısırgan"))
            assertEquals(what, n("isirgan"), n("İSIRGAN"))
            assertEquals(what, "kayisi", n("Kayısı"))
            assertEquals(what, n("izgara"), n("Izgara"))
        }
    }

    @Test
    fun polishVietnameseGermanAndFrenchLettersAreTypedWithout() {
        for ((what, n) in normalizers) {
            assertEquals(what, n("zolty ser"), n("Żółty ser"))
            assertEquals(what, n("lodz"), n("Łódź"))
            assertEquals(what, n("dau phu"), n("Đậu phụ"))
            assertEquals(what, n("weissbrot"), n("Weißbrot"))
            assertEquals(what, n("oeuf"), n("Œuf"))
            assertEquals(what, n("boeuf"), n("bœuf"))
        }
        assertEquals("unchanged otherwise", "cafe con leche", SearchFolding.fold("cafe con leche"))
        assertEquals("ss", SearchFolding.fold("ß"))
    }

    @Test
    fun theFoodSearchFindsTurkishNamesTypedEitherWay() {
        val index = FoodSearch.index(listOf(item("grilled_fish", "Izgara balık"), item("apricot", "Kayısı"), item("nettle", "Isırgan otu")))
        assertEquals(listOf("grilled_fish"), FoodSearch.search(index, emptyMap(), "ızgara").map { it.foodId })
        assertEquals(listOf("grilled_fish"), FoodSearch.search(index, emptyMap(), "izgara balik").map { it.foodId })
        assertEquals(listOf("apricot"), FoodSearch.search(index, emptyMap(), "kayisi").map { it.foodId })
        assertEquals(listOf("nettle"), FoodSearch.search(index, emptyMap(), "ISIRGAN").map { it.foodId })
    }

    @Test
    fun theExerciseSearchFindsThemToo() {
        val haystack = TrainingFormat.normalize("Şınav · Göğüs")
        assertTrue(TrainingFormat.matches(TrainingFormat.searchTokens("sinav"), haystack))
        assertTrue(TrainingFormat.matches(TrainingFormat.searchTokens("ŞINAV gogus"), haystack))
        assertTrue(TrainingFormat.matches(TrainingFormat.searchTokens("wyciskanie lezac"), TrainingFormat.normalize("Wyciskanie leżąc")))
        assertTrue(TrainingFormat.matches(TrainingFormat.searchTokens("klimmzuge"), TrainingFormat.normalize("Klimmzüge")))
    }

    // ---- scripts whose marks are vowels: Devanagari ---------------------------------------------------

    @Test
    fun hindiWordsKeepTheirVowelsAndStayOneWord() {
        assertEquals("one word, every vowel sign kept", "पनीर", FoodSearch.normalize("पनीर"))
        assertEquals(3, FoodSearch.tier(FoodSearch.normalize("पनीर टिक्का"), FoodSearch.normalize("पन")))
        val index = FoodSearch.index(listOf(item("paneer", "पनीर"), item("pan", "पन"), item("tikka", "पनीर टिक्का")))
        assertEquals("the whole word first, then the names that start with it", listOf("pan", "paneer", "tikka"), FoodSearch.search(index, emptyMap(), "पन").map { it.foodId })
        assertEquals(listOf("paneer", "tikka"), FoodSearch.search(index, emptyMap(), "पनीर").map { it.foodId })
        for ((a, b) in listOf("ककड़ी" to "केकड़ा", "ब्रेड" to "ब्रैंडी", "टॉफ़ी" to "टोफ़ू", "जल" to "जेली", "पुलाव" to "प्लोव")) {
            for ((what, n) in normalizers) assertTrue("$what: $a and $b are different words", n(a) != n(b))
        }
    }

    @Test
    fun hindiNuktaAndChandrabinduAreTypedEitherWay() {
        for ((what, n) in normalizers) {
            assertEquals(what, n("सब्जी"), n("सब्ज़ी"))
            assertEquals(what, n("बड़ा"), n("बडा"))
            assertEquals(what, n("चांद"), n("चाँद"))
            assertTrue("$what: the virama stays", n("पक्का") != n("पकका"))
        }
    }

    // ---- Arabic -------------------------------------------------------------------------------------

    @Test
    fun arabicTaMarbutaAlifMaqsuraTatweelAndHarakat() {
        for ((what, n) in normalizers) {
            assertEquals(what, n("قهوه"), n("قهوة"))
            assertEquals(what, n("مستشفي"), n("مستشفى"))
            assertEquals(what, n("قهوه"), n("قهـــوة"))
            assertEquals("$what: harakat dropped", n("خبز"), n("خُبْز"))
            assertEquals("$what: hamza forms as before", n("ارز"), n("أرز"))
        }
    }

    // ---- the other scripts read as before -----------------------------------------------------------

    @Test
    fun latinCyrillicTurkishVietnameseKanaKoreanAndChineseAsBefore() {
        assertEquals("creme brulee", FoodSearch.normalize("Crème brûlée"))
        assertEquals("иогурт с черникои", FoodSearch.normalize("Йогурт с черникой"))
        assertEquals("ёлка as елка", FoodSearch.normalize("елка"), FoodSearch.normalize("Ёлка"))
        assertEquals("kayisi", FoodSearch.normalize("Kayısı"))
        assertEquals("pho bo", FoodSearch.normalize("Phở bò"))
        assertEquals(FoodSearch.normalize("ピザ"), FoodSearch.normalize("ぴざ"))
        assertTrue("パン is not ハン", FoodSearch.normalize("パン") != FoodSearch.normalize("ハン"))
        assertTrue("now in the exercise search too", TrainingFormat.normalize("パン") != TrainingFormat.normalize("ハン"))
        assertTrue(FoodSearch.normalize("김치").startsWith(FoodSearch.normalize("기")))
        assertEquals("米饭", FoodSearch.normalize("米饭"))
        assertEquals("zero-width and soft hyphens join, not split", "icecream", FoodSearch.normalize("ice­cream"))
    }

    @Test
    fun everySearchReadsHiraganaAsKatakanaAndKeepsTheVoicingMarks() {
        for ((what, n) in normalizers) {
            assertEquals(what, n("ソリ引き"), n("そり引き"))
            assertEquals(what, n("ピザ"), n("ぴざ"))
            assertTrue("$what: パン is not ハン", n("パン") != n("ハン"))
            assertTrue("$what: ぱん is not はん", n("ぱん") != n("はん"))
        }
        val katakanaName = TrainingFormat.normalize("ソリ引き · 全身")
        assertTrue("a hiragana query finds a katakana name", TrainingFormat.matches(TrainingFormat.searchTokens("そり"), katakanaName))
        val hiraganaName = TrainingFormat.normalize("うでたてふせ")
        assertTrue("a katakana query finds a hiragana name", TrainingFormat.matches(TrainingFormat.searchTokens("ウデタテ"), hiraganaName))
        assertTrue(com.enjoyyourtime.globalfitness.ui.food.savedMealMatches("おにぎり", "オニギリ"))
    }

    @Test
    fun theSavedMealsFilterReadsTextTheSameWay() {
        assertTrue(com.enjoyyourtime.globalfitness.ui.food.savedMealMatches("Desayuno de Kayısı", "kayisi"))
        assertTrue(com.enjoyyourtime.globalfitness.ui.food.savedMealMatches("पनीर टिक्का", "पनीर"))
        assertTrue(com.enjoyyourtime.globalfitness.ui.food.savedMealMatches("Café con leche", "CAFE"))
    }

    /** The Python mirror (tools/food-db/test_fooddb.py) lists the dropped marks as ranges: they must be this rule. */
    @Test
    fun theDroppedMarksAreThePythonMirrorsRanges() {
        val ranges = listOf(
            0x0300..0x074A, 0x08D3..0x08FF, 0x0951..0x0954, 0x1AB0..0x1AC0, 0x1CD0..0x20F0, 0x2DE0..0x302D,
            0xA66F..0xA69F, 0xFB1E..0x102E0, 0x1133B..0x1133B, 0x1D167..0x1D244, 0xE0100..0xE01EF,
        )
        val nuktas = setOf(0x093C, 0x09BC, 0x0A3C, 0x0ABC, 0x0B3C, 0x0C3C, 0x0CBC)
        var marks = 0
        for (cp in 0..0x10FFFF) {
            if (Character.getType(cp) != Character.NON_SPACING_MARK.toInt()) continue
            marks++
            val python = cp in nuktas || ranges.any { cp in it }
            assertEquals("U+%04X %s".format(cp, Character.getName(cp)), python, SearchFolding.dropsMark(cp))
        }
        assertTrue(marks > 1000)
    }
}
