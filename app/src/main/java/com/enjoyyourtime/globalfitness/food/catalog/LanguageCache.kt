package com.enjoyyourtime.globalfitness.food.catalog

/**
 * One value built for the current language ([language]: the language now; [languageOf]: the one a
 * value was built in). [get] returns the kept value while the language is the same, else builds it
 * again. A build is kept and returned only if the language is still the one it was built in when it
 * ends: one overtaken by a change of language (or finishing after a newer build) is dropped and the
 * value is built, or taken, for the language now. Pure Kotlin.
 */
class LanguageCache<T : Any>(private val language: () -> String, private val languageOf: (T) -> String) {
    @Volatile
    private var value: T? = null

    suspend fun get(build: suspend (language: String) -> T): T {
        while (true) {
            val now = language()
            value?.takeIf { languageOf(it) == now }?.let { return it }
            val built = build(now)
            synchronized(this) {
                if (language() == now) {
                    value = built
                    return built
                }
            }
        }
    }
}
