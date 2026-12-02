package app.calorietraining

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal interface ProductServer {
    suspend fun health(): Boolean
    suspend fun byBarcode(code: String): ServerProduct?
    suspend fun search(query: String, limit: Int = 20): List<ServerProduct>
    suspend fun put(card: ServerProduct)
    suspend fun post(card: ServerProduct)
}

internal enum class ServerFailure { OFFLINE, UNAUTHORIZED, INVALID_DATA, OTHER }
internal class ProductServerException(val failure: ServerFailure) : IOException()

internal data class ServerProduct(
    val name: String,
    val kcal: Double,
    val barcode: String? = null,
    val brand: String = "",
    val protein: Double? = null,
    val fat: Double? = null,
    val carbs: Double? = null,
    val source: String = "phone"
) {
    fun toDraft(): FoodDraft {
        fun Double?.text(scale: Int) = this?.toBigDecimal()?.roundedNutrition(scale).orEmpty()
        return MyProduct(name = name, brand = brand, barcode = barcode, energy = kcal.text(0),
            macros = Macros(protein.text(1), fat.text(1), carbs.text(1)),
            source = if (source == "openfoodfacts") source else "manual").toDraft()
    }

    fun json() = JSONObject()
        .put("name", name)
        .put("brand", brand)
        .put("kcal", kcal)
        .put("protein", protein ?: JSONObject.NULL)
        .put("fat", fat ?: JSONObject.NULL)
        .put("carbs", carbs ?: JSONObject.NULL)
}

internal class HttpProductServer(address: String, key: String) : ProductServer {
    private val http = ServerHttpClient(address, key)

    override suspend fun health() = http.request("/health", authenticated = false) {
        JSONObject(it).run { getString("status") == "ok" && getBoolean("databaseAvailable") }
    } == true

    override suspend fun byBarcode(code: String): ServerProduct? {
        require(validBarcode(code))
        return http.request("/products/$code", allowMissing = true) { JSONObject(it).card() }
    }

    override suspend fun search(query: String, limit: Int): List<ServerProduct> {
        val term = URLEncoder.encode(query.trim(), "UTF-8")
        return requireNotNull(http.request("/products/search?q=$term&limit=$limit") {
            val rows = JSONArray(it)
            List(rows.length()) { index -> rows.getJSONObject(index).card() }
        })
    }

    override suspend fun put(card: ServerProduct) {
        val code = card.barcode?.takeIf(::validBarcode) ?: throw ProductServerException(ServerFailure.INVALID_DATA)
        http.request("/products/$code", method = "PUT", body = card.json().toString(), readBody = false) {}
    }

    override suspend fun post(card: ServerProduct) {
        http.request("/products", method = "POST", body = card.json().toString(), readBody = false) {}
    }
}

internal class ServerHttpClient(address: String, private val key: String, private val readTimeout: Int = 5_000) {
    private val base = address.trim().trimEnd('/')

    suspend fun <T> request(
        path: String,
        method: String = "GET",
        body: String? = null,
        authenticated: Boolean = true,
        allowMissing: Boolean = false,
        readBody: Boolean = true,
        parse: (String) -> T
    ): T? {
        val bytes = body?.toByteArray(Charsets.UTF_8)
        return exchange(path, method, authenticated, allowMissing, bytes?.size?.toLong(),
            "application/json; charset=utf-8", write = { it.write(requireNotNull(bytes)) }) { connection ->
            parse(if (readBody) connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } else "")
        }
    }

    suspend fun <T> getBinary(path: String, read: (InputStream) -> T): T? =
        exchange(path, "GET", allowMissing = true) { connection -> connection.inputStream.use(read) }

    suspend fun putBinary(path: String, length: Long, mediaType: String, write: (OutputStream) -> Unit) {
        exchange(path, "PUT", length = length, mediaType = mediaType, write = write) {}
    }

    private suspend fun <T> exchange(
        path: String,
        method: String,
        authenticated: Boolean = true,
        allowMissing: Boolean = false,
        length: Long? = null,
        mediaType: String? = null,
        write: (OutputStream) -> Unit = {},
        read: (HttpURLConnection) -> T
    ): T? = withContext(Dispatchers.IO) {
        try {
            val endpoint = URL(base)
            if ((endpoint.protocol != "http" && endpoint.protocol != "https") || endpoint.host.isBlank() ||
                endpoint.userInfo != null || endpoint.query != null || endpoint.ref != null) {
                throw ProductServerException(ServerFailure.OFFLINE)
            }
            fun exchange(connection: HttpURLConnection): T? {
                connection.connectTimeout = 3_000
                connection.readTimeout = readTimeout
                connection.instanceFollowRedirects = false
                connection.requestMethod = method
                if (authenticated) connection.setRequestProperty("X-Api-Key", key)
                if (length != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", mediaType)
                    connection.setFixedLengthStreamingMode(length)
                    connection.outputStream.use(write)
                }
                return when (connection.responseCode) {
                    in 200..299 -> read(connection)
                    404 -> if (allowMissing) null else throw ProductServerException(ServerFailure.OTHER)
                    401 -> throw ProductServerException(ServerFailure.UNAUTHORIZED)
                    400 -> throw ProductServerException(ServerFailure.INVALID_DATA)
                    else -> throw ProductServerException(ServerFailure.OTHER)
                }
            }
            val url = URL(base + path)
            if (method == "GET") url.withCancellableHttpConnection(::exchange)
            else url.withHttpConnection(::exchange)
        } catch (error: ProductServerException) {
            throw error
        } catch (_: IOException) {
            throw ProductServerException(ServerFailure.OFFLINE)
        } catch (_: IllegalArgumentException) {
            throw ProductServerException(ServerFailure.OFFLINE)
        } catch (_: JSONException) {
            throw ProductServerException(ServerFailure.OTHER)
        }
    }
}

private fun JSONObject.card(): ServerProduct {
    fun nutrient(key: String) = if (isNull(key)) null else getDouble(key).takeIf { it in 0.0..100.0 }
    val kcal = getDouble("kcal")
    if (kcal !in 0.0..900.0) throw ProductServerException(ServerFailure.OTHER)
    return ServerProduct(name = getString("name"), kcal = kcal,
        barcode = if (isNull("barcode")) null else getString("barcode"),
        brand = if (isNull("brand")) "" else getString("brand"), protein = nutrient("protein"),
        fat = nutrient("fat"), carbs = nutrient("carbs"), source = getString("source"))
}
