package com.lifetracker.app.food

import com.lifetracker.app.data.OpenFoodFactsRead
import com.lifetracker.app.data.PackagedFood
import com.lifetracker.app.data.PackagedHit
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Something to tell the person about a look-up that did not work. */
class OnlineFoodException(message: String) : IOException(message)

/**
 * Looks packaged food up on Open Food Facts (free, no key, no account). Only the number or words you typed are sent, and only when
 * you press the button. [fetch] answers a web address with its status and text.
 */
class OnlineFood(private val fetch: (String) -> Pair<Int, String> = ::get) {
    /** The food for a barcode, or null when Open Food Facts does not know it or has no numbers for it. */
    suspend fun lookup(code: String): PackagedFood? = withContext(Dispatchers.IO) {
        val digits = OpenFoodFactsRead.cleanCode(code)
        if (digits.length < 6) throw OnlineFoodException("That does not look like a barcode number.")
        val (status, body) = ask(OpenFoodFactsRead.productUrl(digits))
        if (status == 404) return@withContext null
        check(status)
        OpenFoodFactsRead.parse(body)
    }

    /** Packaged foods whose name matches [words], Indian ones first. */
    suspend fun search(words: String): List<PackagedHit> = withContext(Dispatchers.IO) {
        val q = words.trim()
        if (q.length < 3) throw OnlineFoodException("Type at least three letters.")
        val india = find(q, india = true)
        if (india.size >= 8) india else (india + find(q, india = false)).distinctBy { it.code }.take(25)
    }

    private fun find(words: String, india: Boolean): List<PackagedHit> {
        val (status, body) = ask(OpenFoodFactsRead.searchUrl(words, india))
        check(status)
        return OpenFoodFactsRead.parseSearch(body)
    }

    private fun ask(url: String): Pair<Int, String> = try {
        fetch(url)
    } catch (e: IOException) {
        throw OnlineFoodException("Could not reach Open Food Facts. Check the internet and try again.")
    }

    private fun check(status: Int) {
        if (status !in 200..299) throw OnlineFoodException("Open Food Facts had a problem (error $status). Try again in a minute.")
    }
}

private val client by lazy {
    HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build()
}

private fun get(url: String): Pair<Int, String> {
    val request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20))
        .header("User-Agent", "Kairos/1.0 (Windows; personal use)").build()
    val response = client.send(request, HttpResponse.BodyHandlers.ofString())
    return response.statusCode() to response.body()
}
