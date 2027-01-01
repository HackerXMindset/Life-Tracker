package com.lifetracker.app.food

import com.lifetracker.app.data.AiHealth
import com.lifetracker.app.data.AiProvider
import com.lifetracker.app.data.PhotoAiException
import java.awt.image.BufferedImage
import java.io.File
import java.io.IOException
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/** A Gemini-style answer holding [items] (name, grams, calories the "AI" guessed). */
fun geminiAnswer(name: String, vararg items: Triple<String, Int, Int>): String {
    val meal = JSONObject()
        .put("name", name)
        .put("serving_size_grams", items.sumOf { it.second })
        .put("calories", items.sumOf { it.third })
        .put("protein", 8).put("carbs", 40).put("fat", 4)
        .put("items", JSONArray(items.map { JSONObject().put("name", it.first).put("grams", it.second).put("calories", it.third) }))
    val part = JSONObject().put("text", meal.toString())
    val content = JSONObject().put("parts", JSONArray().put(part))
    return JSONObject().put("candidates", JSONArray().put(JSONObject().put("content", content).put("finishReason", "STOP"))).toString()
}

/** A store that "encrypts" by flipping bits, so the tests run without Windows. */
fun testStore(dir: File) = AiKeyStore(File(dir, "ai-keys.bin"), protect = ::flip, unprotect = ::flip)

private fun flip(bytes: ByteArray) = ByteArray(bytes.size) { (bytes[it].toInt() xor 0x5A).toByte() }

class FoodAiTest {
    private val dir = Files.createTempDirectory("foodai").toFile()

    @BeforeTest
    fun fresh() = AiHealth.clear()

    @AfterTest
    fun tidy() {
        AiHealth.clear()
        dir.deleteRecursively()
    }

    private fun setup(vararg keys: String, provider: AiProvider = AiProvider.GEMINI) =
        keys.fold(AiSetup(provider = provider, quick = mapOf(provider to "model-a"), strong = mapOf(provider to "model-a"))) { s, k -> s.withKey(provider, k)!! }

    private fun Request.key() = header("x-goog-api-key")

    private fun ai(store: AiKeyStore, send: (Request) -> Pair<Int, String>) = FoodAi(store, send) { 1_000_000L }

    @Test
    fun aQuestionIsAnsweredInWordsAndFallsBackToTheNextKey() = runBlocking {
        val store = testStore(dir)
        store.save(setup("first-key", "second-key"))
        val bodies = mutableListOf<String>()
        val part = JSONObject().put("text", " You studied 3 hours. ")
        val answer = JSONObject().put("candidates", JSONArray().put(JSONObject().put("content", JSONObject().put("parts", JSONArray().put(part))))).toString()
        val asked = ai(store) { request ->
            val buffer = okio.Buffer()
            request.body!!.writeTo(buffer)
            bodies.add(buffer.readUtf8())
            if (request.key() == "first-key") 429 to "{}" else 200 to answer
        }.ask("how long?")
        assertEquals("You studied 3 hours.", asked.text)
        assertEquals(2, bodies.size)
        // Words are wanted, not the JSON a meal is answered in.
        assertFalse("responseMimeType" in bodies.last())
    }

    private suspend fun FoodAi.describe(words: String = "2 rotis", jpeg: ByteArray? = null) =
        read(words, jpeg, label = false, strong = false, library = FoodAssets.library)

    @Test
    fun keysAreKeptAndNeverWrittenAsPlainText() {
        val store = testStore(dir)
        store.save(setup("secret-key-123456", "second-key-7890").copy(customBase = "https://example.test/v1"))
        val saved = store.load()
        assertEquals(listOf("secret-key-123456", "second-key-7890"), saved.keysOf(AiProvider.GEMINI))
        assertEquals("https://example.test/v1", saved.customBase)
        assertFalse("secret-key" in File(dir, "ai-keys.bin").readText(Charsets.ISO_8859_1))

        File(dir, "ai-keys.bin").writeText("not the right file")
        assertEquals(emptyList(), store.load().keysOf(AiProvider.GEMINI))
    }

    @Test
    fun aKeyWithSpacesOrLineBreaksIsRefused() {
        assertNull(AiSetup().withKey(AiProvider.GEMINI, "two words"))
        assertNull(AiSetup().withKey(AiProvider.GEMINI, "abc\ndef"))
        assertNull(AiSetup().withKey(AiProvider.GEMINI, "  "))
        assertEquals(listOf("abc"), AiSetup().withKey(AiProvider.GEMINI, " abc ")!!.keysOf(AiProvider.GEMINI))
    }

    @Test
    fun caloriesComeFromTheFoodDatabaseWhenTheFoodIsInIt() = runBlocking {
        val store = testStore(dir).apply { save(setup("key-one")) }
        var sent: Request? = null
        val got = ai(store) { sent = it; 200 to geminiAnswer("2 rotis", Triple("Roti", 80, 240)) }.describe()
        assertTrue(got.food.fromDatabase)
        assertTrue(got.food.items.single().fromDb)
        assertEquals("model-a", got.model)
        assertEquals("key-one", sent!!.key())
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models/model-a:generateContent", sent!!.url.toString())
        assertFalse("key-one" in sent!!.url.toString())
    }

    @Test
    fun aUsedUpKeyMovesOnAndRestsAfterwards() = runBlocking {
        val store = testStore(dir).apply { save(setup("key-one", "key-two")) }
        val asked = mutableListOf<String>()
        val ai = ai(store) {
            asked += it.key()!!
            if (it.key() == "key-one") 429 to "{}" else 200 to geminiAnswer("Roti", Triple("Roti", 40, 120))
        }
        ai.describe()
        ai.describe()
        assertEquals(listOf("key-one", "key-two", "key-two"), asked)
    }

    @Test
    fun aRefusedKeyIsSaidAndThenRests() = runBlocking {
        val store = testStore(dir).apply { save(setup("key-one")) }
        var calls = 0
        val ai = ai(store) { calls++; 403 to "{}" }
        val first = assertFailsWith<PhotoAiException> { ai.describe() }
        assertTrue("did not accept the key" in first.message!!, first.message)
        val second = assertFailsWith<PhotoAiException> { ai.describe() }
        assertTrue("resting" in second.message!!, second.message)
        assertEquals(1, calls)

        // Saving the keys again gives them a fresh go.
        ai.save(setup("key-one"))
        assertFailsWith<PhotoAiException> { ai.describe() }
        assertEquals(2, calls)
    }

    @Test
    fun noKeyNoInternetAndNoPhotoSupportAreSaidPlainly() = runBlocking {
        val store = testStore(dir)
        var calls = 0
        val offline = ai(store) { calls++; throw IOException("down") }
        assertTrue("key first" in assertFailsWith<PhotoAiException> { offline.describe() }.message!!)

        store.save(setup("key-one"))
        assertTrue("internet" in assertFailsWith<PhotoAiException> { offline.describe() }.message!!)

        store.save(setup("key-one", provider = AiProvider.DEEPSEEK))
        val photo = assertFailsWith<PhotoAiException> { offline.describe("", ByteArray(3)) }
        assertTrue("cannot read photos" in photo.message!!, photo.message)
        assertEquals(1, calls)
    }

    @Test
    fun aTestSaysWhetherEachModelAnswers() = runBlocking {
        val store = testStore(dir).apply { save(setup("key-one").copy(strong = mapOf(AiProvider.GEMINI to "model-b"))) }
        val ai = ai(store) { if ("model-a" in it.url.toString()) 200 to "{}" else 404 to "{}" }
        val check = ai.test(AiProvider.GEMINI)
        assertFalse(check.ok)
        assertTrue("model-a: works." in check.message, check.message)
        assertTrue("does not know the model model-b" in check.message, check.message)
    }

    @Test
    fun aBigPhotoIsMadeSmaller() {
        val file = File(dir, "plate.png")
        ImageIO.write(BufferedImage(3200, 800, BufferedImage.TYPE_INT_ARGB), "png", file)
        val small = ImageIO.read(FoodPhoto.jpeg(file).inputStream())
        assertEquals(1600, small.width)
        assertEquals(400, small.height)

        File(dir, "notes.txt").writeText("hello")
        assertFailsWith<PhotoAiException> { FoodPhoto.jpeg(File(dir, "notes.txt")) }
    }

    @Test
    fun windowsEncryptsAndOpensTheKeys() {
        // Only Windows has DPAPI; the release checks run on Windows.
        if (!System.getProperty("os.name").startsWith("Windows")) return
        val store = AiKeyStore(File(dir, "real.bin"))
        store.save(setup("secret-key-123456"))
        assertEquals(listOf("secret-key-123456"), store.load().keysOf(AiProvider.GEMINI))
        assertFalse("secret-key" in File(dir, "real.bin").readText(Charsets.ISO_8859_1))
    }
}
