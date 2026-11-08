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
import com.enjoyyourtime.globalfitness.food.pack.ProductEmbeddings
import com.enjoyyourtime.globalfitness.food.pack.ProductPacks
import com.enjoyyourtime.globalfitness.food.recognition.EmbeddingSpec
import com.enjoyyourtime.globalfitness.food.recognition.FoodRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.sqrt

/** A deleted meal photo leaves nothing behind in "products you already scanned" (ProductPacks, MealPhotos). */
@OptIn(ExperimentalCoroutinesApi::class)
class ProductPacksTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun cancelScopes() = scopes.forEach { it.cancel() }

    /** The app's private folders inside the test's own; nothing else of Android is used. */
    private class Folders(private val root: File) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this

        override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }

        override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
    }

    private val context by lazy { Folders(folder.root) }
    private val embeddingsFile by lazy { File(folder.root, "product_embeddings.bin") }
    private val mealDir by lazy { File(context.filesDir, MealPhotos.DIR).apply { mkdirs() } }

    private fun product(id: String) =
        CustomFood(id, "Product $id", null, "84100000000$id", FoodUnit.G, Nutrients(kcal = 100.0), null, CustomFoodSource.OFF, 0, 0)

    private fun v(x: Float) = floatArrayOf(x, sqrt(1 - x * x))

    /** The packs of a food log holding [foods], loaded when [logScheduler] runs (the test's own by default). */
    private fun TestScope.packs(store: ProductEmbeddings, foods: List<CustomFood>, logScheduler: TestCoroutineScheduler = testScheduler): ProductPacks {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher).also { scopes += it }
        val logDispatcher = StandardTestDispatcher(logScheduler)
        val db = FakeFoodStore().apply { foods.forEach { this.foods[it.id] = it } }
        val repository = FoodRepository(db, CoroutineScope(SupervisorJob() + logDispatcher).also { scopes += it }, io = logDispatcher)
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

    @Test
    fun aDeletedPhotoIsForgottenOnceTheLogIsLoadedAndAfterTheProductsDeletedMeanwhile() = runTest {
        ProductEmbeddings { embeddingsFile }.apply {
            addConfirmed("s1", "a", "meal_1.jpg", v(0.2f))
            addConfirmed("s1", "a", "meal_2.jpg", v(0.3f))
            // x was deleted while the app was closed.
            addConfirmed("s1", "x", "meal_3.jpg", v(0.4f))
        }
        val store = ProductEmbeddings { embeddingsFile }
        val logScheduler = TestCoroutineScheduler()
        packs(store, listOf(product("a")), logScheduler).forgetPhotos(listOf("meal_1.jpg"))
        advanceUntilIdle()
        // The food log is not loaded yet: its products are not known, nothing is touched.
        assertFalse(store.loaded)
        assertEquals(listOf("meal_1.jpg", "meal_2.jpg"), ProductEmbeddings { embeddingsFile }.stored("s1", "a")!!.confirmed.map { it.photo })
        logScheduler.advanceUntilIdle()
        advanceUntilIdle()
        val after = ProductEmbeddings { embeddingsFile }
        assertEquals(listOf("meal_2.jpg"), after.stored("s1", "a")!!.confirmed.map { it.photo })
        assertNull("the product deleted meanwhile went first", after.stored("s1", "x"))
    }

    @Test
    fun onAFreshInstallForgettingAPhotoWritesNothing() = runTest {
        packs(ProductEmbeddings { embeddingsFile }, listOf(product("a"))).forgetPhotos(listOf("meal_1.jpg"))
        advanceUntilIdle()
        assertFalse(embeddingsFile.exists())
    }

    @Test
    fun aSyncDropsTheUsersPhotosWhoseFileIsGone() = runTest {
        File(mealDir, "meal_1.jpg").writeBytes(byteArrayOf(1))
        ProductEmbeddings { embeddingsFile }.apply {
            addConfirmed("s1", "a", "meal_1.jpg", v(0.2f))
            // An earlier version kept this one after its photo went with its entry.
            addConfirmed("s1", "a", "meal_2.jpg", v(0.3f))
            // Kept without a name: nothing tells it is gone.
            addConfirmed("s1", "a", null, v(0.4f))
        }
        packs(ProductEmbeddings { embeddingsFile }, listOf(product("a"))).sync()
        advanceUntilIdle()
        assertEquals(listOf("meal_1.jpg", null), ProductEmbeddings { embeddingsFile }.stored("s1", "a")!!.confirmed.map { it.photo })
    }

    @Test
    fun theSweepOfUnusedMealPhotosSaysWhichItDeleted() {
        val now = System.currentTimeMillis()
        fun photo(name: String, at: Long) = File(mealDir, name).apply {
            writeBytes(byteArrayOf(1))
            setLastModified(at)
        }
        photo("meal_used.jpg", now - 2 * HOUR)
        photo("meal_gone.jpg", now - 2 * HOUR)
        // Being logged right now: inside the grace period.
        photo("meal_new.jpg", now)
        assertEquals(listOf("meal_gone.jpg"), MealPhotos(context).deleteUnused(setOf("meal_used.jpg"), graceMs = HOUR))
        assertEquals(setOf("meal_used.jpg", "meal_new.jpg"), mealDir.list()!!.toSet())
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
