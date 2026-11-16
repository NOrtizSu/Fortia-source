package com.enjoyyourtime.globalfitness.ui.components

/**
 * Which dialog of a devices section was open, by the ids of what it shows (a driver, a configured
 * device): what is saved across a recreated activity, as the objects themselves cannot be.
 */
data class DialogIds(
    val catalogOpen: Boolean = false,
    val binding: String? = null,
    val renaming: String? = null,
    val removing: String? = null,
) {
    /** As saved: four strings, "" for none. */
    fun toList(): List<String> = listOf(if (catalogOpen) OPEN else "", binding.orEmpty(), renaming.orEmpty(), removing.orEmpty())

    /** These ids less the ones whose dialog is open again (found). */
    fun without(binding: Boolean, renaming: Boolean, removing: Boolean): DialogIds = copy(
        binding = this.binding.takeUnless { binding },
        renaming = this.renaming.takeUnless { renaming },
        removing = this.removing.takeUnless { removing },
    )

    companion object {
        private const val OPEN = "1"

        fun fromList(saved: List<String>): DialogIds = DialogIds(
            catalogOpen = saved.getOrNull(0) == OPEN,
            binding = saved.getOrNull(1)?.ifEmpty { null },
            renaming = saved.getOrNull(2)?.ifEmpty { null },
            removing = saved.getOrNull(3)?.ifEmpty { null },
        )
    }
}
