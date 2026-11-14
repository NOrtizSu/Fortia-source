package com.enjoyyourtime.globalfitness.domain

import java.text.Normalizer

/**
 * How every search (foods, exercises, scales, saved meals) reads text before comparing it, so the
 * searches cannot drift. Pure Kotlin.
 *
 * [plain]: canonical decomposition (NFD), then
 * - a nonspacing mark (General_Category Mn) is dropped when its script (Character.UnicodeScript) is one
 *   whose marks are optional diacritics that users leave out: Latin, Greek, Cyrillic, Armenian, Arabic
 *   (harakat), Hebrew, Syriac, and the script-neutral combining marks (Inherited, Common: é, ñ, й, ё,
 *   Vietnamese tones, the hamza of أ). The kana voicing marks (Inherited) stay: パ is not ハ.
 * - a mark of any other script stays part of its word: in Devanagari, Bengali, Thai and the other
 *   abugidas the marks are the vowels (पनीर is not पन र), and so do the spacing marks (Mc: ा ि ी ो).
 * - the nukta goes (ज़ as ज, ड़ as ड, फ़ as फ): Hindi users often type the letter without it, and the
 *   precomposed नुक्ता letters decompose to it.
 * - format characters (Cf: zero-width joiners, soft hyphen) and the Arabic tatweel (ـ) go: they lengthen
 *   or shape a word without changing it.
 * - then lower case, and the letters of [fold] replaced.
 */
object SearchFolding {
    /**
     * A letter searched as another, as users type them interchangeably: Turkish dotless ı as i (I, İ, ı
     * and i are then one letter), Polish ł as l, Vietnamese đ as d, German ß as ss, French œ as oe,
     * Arabic final ة as ه and ى as ي, Devanagari chandrabindu ँ as anusvara ं, Japanese hiragana as katakana
     * (users type either kana for the same word). None merges two foods or exercises of the catalog in
     * their language. Null when [c] stays as it is.
     */
    fun fold(c: Char): String? = when (c) {
        'ı' -> "i"
        'ł' -> "l"
        'đ' -> "d"
        'ß' -> "ss"
        'œ' -> "oe"
        'ة' -> "ه"
        'ى' -> "ي"
        'ँ' -> "ं"
        in HIRAGANA -> (c + KATAKANA_OFFSET).toString()
        else -> null
    }

    /** The hiragana letters ぁ to ゖ, searched as their katakana (0x60 further: ァ to ヶ): ぴざ finds ピザ, そり finds ソリ. */
    private val HIRAGANA = 'ぁ'..'ゖ'
    private const val KATAKANA_OFFSET = 0x60

    /** [s] (lower case, marks already handled) with every letter of [fold] replaced. */
    fun fold(s: String): String {
        if (s.none { fold(it) != null }) return s
        val out = StringBuilder(s.length + 4)
        for (c in s) out.append(fold(c) ?: c)
        return out.toString()
    }

    /** [s] as the searches compare it (see the class): marks, nukta, format characters, case, folded letters. */
    fun plain(s: String): String {
        val nfd = Normalizer.normalize(s, Normalizer.Form.NFD)
        val out = StringBuilder(nfd.length)
        var i = 0
        while (i < nfd.length) {
            val cp = nfd.codePointAt(i)
            i += Character.charCount(cp)
            if (!drops(cp)) out.appendCodePoint(cp)
        }
        return fold(out.toString().lowercase())
    }

    /** A mark (Mn, Mc, Me) that [plain] kept is part of the word it is in, never a word separator. */
    fun isMark(c: Char): Boolean = when (Character.getType(c).toByte()) {
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
        else -> false
    }

    /** Whether [plain] removes code point [cp]. */
    fun drops(cp: Int): Boolean = when (Character.getType(cp).toByte()) {
        Character.NON_SPACING_MARK -> dropsMark(cp)
        Character.FORMAT -> true
        else -> cp == TATWEEL
    }

    /** A nonspacing mark that [plain] removes: a nukta, or an optional diacritic (see the class). */
    fun dropsMark(cp: Int): Boolean =
        cp in NUKTAS || (cp != VOICED && cp != SEMI_VOICED && Character.UnicodeScript.of(cp) in OPTIONAL_MARK_SCRIPTS)

    private val OPTIONAL_MARK_SCRIPTS = setOf(
        Character.UnicodeScript.INHERITED, Character.UnicodeScript.COMMON, Character.UnicodeScript.LATIN,
        Character.UnicodeScript.GREEK, Character.UnicodeScript.CYRILLIC, Character.UnicodeScript.ARMENIAN,
        Character.UnicodeScript.ARABIC, Character.UnicodeScript.HEBREW, Character.UnicodeScript.SYRIAC,
    )

    /** The nukta of Devanagari, Bengali, Gurmukhi, Gujarati, Oriya, Telugu and Kannada. */
    private val NUKTAS = setOf(0x093C, 0x09BC, 0x0A3C, 0x0ABC, 0x0B3C, 0x0C3C, 0x0CBC)

    /** The kana voicing marks: ぴ is ひ + U+309A once decomposed. */
    private const val VOICED = 0x3099
    private const val SEMI_VOICED = 0x309A
    private const val TATWEEL = 0x0640
}
