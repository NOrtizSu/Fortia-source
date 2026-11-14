package com.enjoyyourtime.globalfitness.ui.food

import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.withIndex

/** How long typing must pause before the food search runs. */
const val SEARCH_DEBOUNCE_MS = 100L

/**
 * The queries to search: each one once typing pauses for [SEARCH_DEBOUNCE_MS]; the first one and a
 * blank one (the field cleared: the recent foods) at once.
 */
@OptIn(FlowPreview::class)
fun searchQueries(query: Flow<String>): Flow<String> = query.withIndex()
    .debounce { if (it.index == 0 || it.value.isBlank()) 0L else SEARCH_DEBOUNCE_MS }
    .map { it.value }
