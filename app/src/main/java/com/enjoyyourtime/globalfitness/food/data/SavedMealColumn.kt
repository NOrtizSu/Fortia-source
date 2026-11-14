package com.enjoyyourtime.globalfitness.food.data

import com.enjoyyourtime.globalfitness.food.model.FoodUnit
import com.enjoyyourtime.globalfitness.food.model.Nutrient
import com.enjoyyourtime.globalfitness.food.model.Nutrients
import com.enjoyyourtime.globalfitness.food.model.PortionKey
import com.enjoyyourtime.globalfitness.food.model.SavedMealItem

/**
 * The foods of a saved meal as stored in food.db's `saved_meals.items` column: a first line `v1`, then
 * one line per food of tab-separated `key=value` fields (`food`, `custom`, `name`, `amount`, `unit`,
 * `pk`, `pc`, `n.<nutrient code>` for each known value, `adj` as in [AdjustmentsColumn], `edited=1`).
 * Values escape `\`, tab and line breaks; numbers are in plain dot notation. Unknown keys are ignored
 * (a later version may add some to a `v1` line).
 *
 * A value this version cannot read whole (another format, a line without a name or a positive amount,
 * no food at all) decodes as null: that row is never loaded as a meal to edit nor uploaded, and stays
 * on disk as it is for the version that wrote it.
 */
object SavedMealColumn {
    private const val VERSION = "v1"

    fun encode(items: List<SavedMealItem>): String = buildString {
        append(VERSION)
        for (item in items) {
            append('\n')
            val fields = buildList {
                item.foodId?.let { add("food" to it) }
                item.customFoodId?.let { add("custom" to it) }
                add("name" to item.name)
                add("amount" to item.amount.toString())
                add("unit" to item.unit.code)
                item.portionKey?.let { add("pk" to it.code) }
                item.portionCount?.let { add("pc" to it.toString()) }
                for (n in Nutrient.entries) item.nutrients[n]?.let { add("n.${n.code}" to it.toString()) }
                AdjustmentsColumn.encode(item.adjustments)?.let { add("adj" to it) }
                if (item.valuesEdited) add("edited" to "1")
            }
            fields.joinTo(this, "\t") { (k, v) -> "$k=${escape(v)}" }
        }
    }

    /** The foods, or null when the value cannot be read whole (see the class comment). */
    fun decode(text: String?): List<SavedMealItem>? {
        if (text.isNullOrBlank()) return null
        val lines = text.split('\n')
        if (lines.first().trim() != VERSION || lines.size < 2) return null
        val items = lines.drop(1).map { line ->
            val f = HashMap<String, String>()
            for (part in line.split('\t')) {
                val eq = part.indexOf('=')
                if (eq > 0) f[part.substring(0, eq)] = unescape(part.substring(eq + 1))
            }
            val name = f["name"]?.takeIf { it.isNotBlank() } ?: return null
            val amount = f["amount"]?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return null
            SavedMealItem(
                foodId = f["food"]?.takeIf { it.isNotEmpty() },
                customFoodId = f["custom"]?.takeIf { it.isNotEmpty() },
                name = name,
                amount = amount,
                unit = FoodUnit.fromCode(f["unit"]),
                portionKey = PortionKey.fromCode(f["pk"]),
                portionCount = f["pc"]?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 },
                nutrients = Nutrients.of { n -> f["n.${n.code}"]?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 } },
                adjustments = AdjustmentsColumn.decode(f["adj"]),
                valuesEdited = f["edited"] == "1",
            )
        }
        return items
    }

    private fun escape(v: String): String = buildString {
        for (c in v) {
            when (c) {
                '\\' -> append("\\\\")
                '\t' -> append("\\t")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(c)
            }
        }
    }

    private fun unescape(v: String): String {
        if ('\\' !in v) return v
        val out = StringBuilder(v.length)
        var i = 0
        while (i < v.length) {
            val c = v[i]
            if (c == '\\' && i + 1 < v.length) {
                when (v[i + 1]) {
                    't' -> out.append('\t')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    else -> out.append(v[i + 1])
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }
}
