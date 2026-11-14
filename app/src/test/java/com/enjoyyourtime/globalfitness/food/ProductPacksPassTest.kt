package com.enjoyyourtime.globalfitness.food

import android.content.Context
import android.content.ContextWrapper
import com.enjoyyourtime.globalfitness.food.data.FoodRepository
import com.enjoyyourtime.globalfitness.food.data.MealPhotos
import com.enjoyyourtime.globalfitness.food.data.ProductPhotos
import com.enjoyyourtime.globalfitness.food.model.CustomFood
import com.enjoyyourtime.globalfitness.food.model.CustomFoodSource
import com.enjoyyourtime.globalfitness.food.model.FoodUnit
import com.enjoyyourtime.globalfitness.food.model.Nutrients
import com.enjoyyourtime.globalfitness.food.pack.PassGate
import com.enjoyyourtime.globalfitness.food.pack.PassKey
import com.enjoyyourtime.globalfitness.food.pack.ProductEmbeddings
import com.enjoyyourtime.globalfitness.food.pack.ProductPacks
import com.enjoyyourtime.globalfitness.food.recognition.EmbeddingSpec
import com.enjoyyourtime.globalfitness.food.recognition.FoodRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.sqrt

/** The product-photo embedding pass runs again only when the products, their photos or the model changed. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProductPacksPassTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun cancelScopes() = scopes.forEach { it.cancel() }

    private class Folders(private val root: File) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this

        override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }

        override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
    }

    private val context by lazy { Folders(folder.root) }
    private val embeddingsFile by lazy { File(folder.root, "product_embeddings.bin") }

    private fun product(id: String, image: String? = null) =
        CustomFood(id, "Product $id", null, "84100000000$id", FoodUnit.G, Nutrients(kcal = 100.0), null, CustomFoodSource.OFF, 0, 0, image = image)

    private fun v(x: Float) = floatArrayOf(x, sqrt(1 - x * x))

    private fun TestScope.packs(store: ProductEmbeddings, foods: List<CustomFood>): ProductPacks {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher).also { scopes += it }
        val db = FakeFoodStore().apply { foods.forEach { this.foods[it.id] = it } }
        val repository = FoodRepository(db, CoroutineScope(SupervisorJob() + dispatcher).also { scopes += it }, io = dispatcher)
        return ProductPacks(
            FoodRecognizer(context, scope),
            store,
            repository,
            ProductPhotos { File(context.filesDir, ProductPhotos.DIR) },
            MealPhotos(context),
            scope,
            io = dispatcher,
            embeddingSpec = { EmbeddingSpec(outputIndex = null, space = "s1") },
        )
    }

    private fun ProductEmbeddings.photos(id: String): List<String?> = stored("s1", id)?.confirmed?.map { it.photo }.orEmpty()

    @Test
    fun aSecondOpeningWithNothingChangedChecksNoFileAgain() = runTest {
        val store = ProductEmbeddings { embeddingsFile }
        val packs = packs(store, listOf(product("a")))
        packs.sync()
        advanceUntilIdle()
        // A vector whose meal photo is gone: a pass would drop it, so it stays only if no pass ran.
        store.addConfirmed("s1", "a", "meal_9.jpg", v(0.5f))
        packs.sync()
        advanceUntilIdle()
        assertEquals(listOf("meal_9.jpg"), store.photos("a"))
    }

    @Test
    fun aPassThatCouldNotFinishRunsAgainAtTheNextOpening() = runTest {
        val store = ProductEmbeddings { embeddingsFile }
        // The product's photo is not on the phone yet (downloading, or a backup restored without it).
        val packs = packs(store, listOf(product("a", image = "front_a.jpg")))
        packs.sync()
        advanceUntilIdle()
        store.addConfirmed("s1", "a", "meal_9.jpg", v(0.5f))
        packs.sync()
        advanceUntilIdle()
        assertEquals(emptyList<String?>(), store.photos("a"))
    }

    @Test
    fun theGateFollowsTheProductsTheirPhotosAndTheModel() {
        val gate = PassGate<PassKey>()
        val key = PassKey("s1", listOf("a" to null, "b" to "front_b.jpg"))
        assertTrue(gate.needed(key))
        gate.completed(key)
        assertFalse(gate.needed(PassKey("s1", listOf("a" to null, "b" to "front_b.jpg"))))
        // A new product, a new photo, a product deleted, another model.
        assertTrue(gate.needed(PassKey("s1", listOf("a" to null, "b" to "front_b.jpg", "c" to null))))
        assertTrue(gate.needed(PassKey("s1", listOf("a" to "front_a.jpg", "b" to "front_b.jpg"))))
        assertTrue(gate.needed(PassKey("s1", listOf("b" to "front_b.jpg"))))
        assertTrue(gate.needed(PassKey("s2", listOf("a" to null, "b" to "front_b.jpg"))))
    }
}
