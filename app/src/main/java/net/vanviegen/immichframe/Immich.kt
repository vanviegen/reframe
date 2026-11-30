package net.vanviegen.immichframe

import android.content.Context
import android.content.pm.PackageManager
import android.os.StatFs
import androidx.compose.ui.geometry.Rect
import coil.ImageLoader
import coil.disk.DiskCache
import kotlin.math.max
import kotlin.math.min
import coil.util.DebugLogger
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.OffsetDateTime

enum class Order(val label: String) { RANDOM("Random"), OLDEST("Oldest first"), NEWEST("Newest first") }

/** How a photo meets the screen. SMART crops to fill, unless that would cut away too much of the photo. */
enum class Framing(val label: String) { SMART("Smart"), FILL("Fill screen"), WHOLE("Whole photo") }

data class Settings(
    val server: String = "",
    val apiKey: String = "",
    val allPhotos: Boolean = false,
    val albums: Set<String> = emptySet(),
    val people: Set<String> = emptySet(),
    val order: Order = Order.RANDOM,
    val seconds: Int = 20,
    val fadeMs: Int = 1500,
    val kenBurns: Boolean = true,
    val pairs: Boolean = true,
    val showDate: Boolean = true,
    val showLocation: Boolean = true,
    val showAvatar: Boolean = false,
    val showCaption: Boolean = true,
    val showClock: Boolean = true,
    val showToday: Boolean = false,
    val showProgress: Boolean = false,
    val refreshHours: Int = 4,
    val schedule: Boolean = false,
    val startHour: Int = 7,
    val endHour: Int = 23,
    val days: Set<String> = (1..7).map { it.toString() }.toSet(),
    val framing: Framing = Framing.SMART,
    /** Share of free storage the photo cache may fill. */
    val cachePercent: Int = 80,
) {
    val configured get() = server.isNotBlank() && apiKey.isNotBlank() && (allPhotos || albums.isNotEmpty() || people.isNotEmpty())

    fun save(context: Context) = context.getSharedPreferences("settings", 0).edit()
        .putString("server", server).putString("apiKey", apiKey).putBoolean("allPhotos", allPhotos)
        .putStringSet("albums", albums).putStringSet("people", people).putString("order", order.name)
        .putInt("seconds", seconds).putInt("fadeMs", fadeMs).putBoolean("kenBurns", kenBurns)
        .putBoolean("pairs", pairs).putBoolean("showDate", showDate).putBoolean("showLocation", showLocation)
        .putBoolean("showAvatar", showAvatar).putBoolean("showCaption", showCaption)
        .putBoolean("showClock", showClock).putBoolean("showToday", showToday)
        .putBoolean("showProgress", showProgress).putInt("refreshHours", refreshHours)
        .putBoolean("schedule", schedule).putInt("startHour", startHour).putInt("endHour", endHour)
        .putStringSet("days", days).putString("framing", framing.name)
        .putInt("cachePercent", cachePercent).apply()

    /** Whether the slideshow should show at [t], rather than sleep, under the schedule. */
    fun awake(t: LocalDateTime) = !schedule || if (startHour < endHour) selected(t) && t.hour in startHour until endHour
        // A window past midnight belongs to the day it starts on.
        else (t.hour >= startHour && selected(t)) || (t.hour < endHour && selected(t.minusDays(1)))

    private fun selected(t: LocalDateTime) = t.dayOfWeek.value.toString() in days

    fun nextStart(t: LocalDateTime) = (0..7L).map { t.toLocalDate().plusDays(it).atTime(startHour, 0) }
        .firstOrNull { it > t && selected(it) }

    companion object {
        fun load(context: Context): Settings {
            val p = context.getSharedPreferences("settings", 0)
            val d = Settings()
            return Settings(
                p.getString("server", d.server)!!, p.getString("apiKey", d.apiKey)!!,
                p.getBoolean("allPhotos", d.allPhotos),
                p.getStringSet("albums", d.albums)!!, p.getStringSet("people", d.people)!!,
                Order.valueOf(p.getString("order", d.order.name)!!),
                p.getInt("seconds", d.seconds), p.getInt("fadeMs", d.fadeMs), p.getBoolean("kenBurns", d.kenBurns),
                p.getBoolean("pairs", d.pairs),
                p.getBoolean("showDate", d.showDate), p.getBoolean("showLocation", d.showLocation),
                p.getBoolean("showAvatar", d.showAvatar), p.getBoolean("showCaption", d.showCaption),
                p.getBoolean("showClock", d.showClock), p.getBoolean("showToday", d.showToday),
                p.getBoolean("showProgress", d.showProgress), p.getInt("refreshHours", d.refreshHours),
                p.getBoolean("schedule", d.schedule), p.getInt("startHour", d.startHour),
                p.getInt("endHour", d.endHour), p.getStringSet("days", d.days)!!,
                Framing.valueOf(p.getString("framing", d.framing.name)!!),
                // A phone has other uses for its storage; a photo frame (no telephony) has none.
                p.getInt("cachePercent", if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) 5 else d.cachePercent),
            )
        }
    }
}

data class Album(val id: String, val name: String, val count: Int, val thumbId: String?)
data class Person(val id: String, val name: String)
/** [aspect] is width over height as shown (EXIF rotation applied), null where Immich doesn't know the size. */
data class Photo(val id: String, val date: LocalDateTime?, val location: String, val caption: String, val ownerId: String, val aspect: Float?)
data class User(val id: String, val name: String)

/** Normalizes user input like "photos.example.com/" into "https://photos.example.com". */
fun normalizeServer(s: String): String {
    var u = s.trim().trimEnd('/').removeSuffix("/api")
    if (u.isNotEmpty() && !u.contains("://")) u = "https://$u"
    return u
}

class Immich(server: String, private val apiKey: String) {
    val base = normalizeServer(server)

    private fun call(path: String, body: JSONObject? = null): String {
        val req = Request.Builder().url("$base/api$path").header("x-api-key", apiKey)
        if (body != null) req.post(body.toString().toRequestBody("application/json".toMediaType()))
        http.newCall(req.build()).execute().use { r ->
            if (!r.isSuccessful) {
                // Immich explains refusals, e.g. "Missing required permission: asset.view".
                val message = runCatching { JSONObject(r.body!!.string()).getString("message") }.getOrNull()
                throw Exception("Server answered ${r.code} for $path" + (message?.let { ": $it" } ?: ""))
            }
            return r.body!!.string()
        }
    }

    private inline fun <T> JSONArray.map(f: (JSONObject) -> T) = (0 until length()).map { f(getJSONObject(it)) }

    fun me() = JSONObject(call("/users/me")).let { User(it.getString("id"), it.getString("name")) }

    fun user(id: String) = JSONObject(call("/users/$id")).let { User(id, it.getString("name")) }

    fun albums() = JSONArray(call("/albums")).map {
        Album(it.getString("id"), it.getString("albumName"), it.optInt("assetCount"),
            it.optString("albumThumbnailAssetId").takeIf { id -> id.isNotEmpty() && id != "null" })
    }.sortedBy { it.name.lowercase() }

    fun people() = JSONObject(call("/people?size=1000&withHidden=false")).getJSONArray("people")
        .map { Person(it.getString("id"), it.getString("name").trim()) }.filter { it.name.isNotEmpty() }

    /** All photos matching any of the selected sources, ordered as configured. */
    fun photos(s: Settings, onProgress: (Int) -> Unit): List<Photo> {
        val filters = if (s.allPhotos) listOf(JSONObject()) else
            s.albums.map { JSONObject().put("albumIds", JSONArray(listOf(it))) } +
            s.people.map { JSONObject().put("personIds", JSONArray(listOf(it))) }
        val all = LinkedHashMap<String, Photo>()
        for (f in filters) {
            var page: String? = "1"
            while (page != null) {
                f.put("type", "IMAGE").put("withExif", true).put("size", 1000).put("page", page.toInt())
                val assets = JSONObject(call("/search/metadata", f)).getJSONObject("assets")
                for (a in assets.getJSONArray("items").map { it }) {
                    // Immich sets a thumbhash once it made the previews; without one there's nothing to show
                    // (still being processed, or a broken upload such as an empty file).
                    if (a.isNull("thumbhash")) continue
                    all.getOrPut(a.getString("id")) { photo(a) }
                }
                onProgress(all.size)
                page = assets.optString("nextPage").takeIf { it.isNotEmpty() && it != "null" }
            }
        }
        val list = all.values.toList()
        return when (s.order) {
            Order.RANDOM -> list.shuffled()
            Order.OLDEST -> list.sortedBy { it.date }
            Order.NEWEST -> list.sortedByDescending { it.date }
        }
    }

    private fun photo(a: JSONObject): Photo {
        val exif = a.optJSONObject("exifInfo") ?: JSONObject()
        fun str(k: String) = exif.optString(k).takeIf { it.isNotBlank() && it != "null" }
        // localDateTime is the wall-clock time where the photo was taken, encoded as if it were UTC.
        val date = runCatching { OffsetDateTime.parse(a.getString("localDateTime")).toLocalDateTime() }.getOrNull()
        val location = listOfNotNull(str("city"), str("country")).distinct().joinToString(", ")
        val w = exif.optDouble("exifImageWidth").toFloat()
        val h = exif.optDouble("exifImageHeight").toFloat()
        // EXIF orientations 5 to 8 turn the image a quarter.
        val aspect = (if (str("orientation") in listOf("5", "6", "7", "8")) h / w else w / h).takeIf { it.isFinite() && it > 0 }
        return Photo(a.getString("id"), date, location, str("description") ?: "", a.getString("ownerId"), aspect)
    }

    /** The area holding all faces Immich found in an asset, in fractions of the image; null without faces. */
    fun faces(assetId: String): Rect? = JSONArray(call("/faces?id=$assetId")).map {
        val w = it.getDouble("imageWidth").toFloat()
        val h = it.getDouble("imageHeight").toFloat()
        Rect(it.getInt("boundingBoxX1") / w, it.getInt("boundingBoxY1") / h, it.getInt("boundingBoxX2") / w, it.getInt("boundingBoxY2") / h)
    }.reduceOrNull { a, b -> Rect(min(a.left, b.left), min(a.top, b.top), max(a.right, b.right), max(a.bottom, b.bottom)) }

    /** Fetches a thumbnail, to find out up front whether the key may see images at all. */
    fun probeThumbnail(assetId: String) { call("/assets/$assetId/thumbnail?size=thumbnail") }

    fun thumbUrl(assetId: String) = "$base/api/assets/$assetId/thumbnail?size=thumbnail"
    fun previewUrl(assetId: String) = "$base/api/assets/$assetId/thumbnail?size=preview"
    fun personUrl(id: String) = "$base/api/people/$id/thumbnail"
    fun avatarUrl(userId: String) = "$base/api/users/$userId/profile-image"

    companion object {
        val http = OkHttpClient()
        private var loader: ImageLoader? = null
        private var loaderKey = ""

        /** A Coil image loader that authenticates against Immich with the given key, caching up to [cachePercent] of [cacheRoom]. */
        fun imageLoader(context: Context, apiKey: String, cachePercent: Int): ImageLoader {
            val app = context.applicationContext
            if (loader == null || loaderKey != "$apiKey $cachePercent") {
                loaderKey = "$apiKey $cachePercent"
                loader = ImageLoader.Builder(app).okHttpClient(
                    http.newBuilder().addInterceptor { it.proceed(it.request().newBuilder().header("x-api-key", apiKey).build()) }.build()
                ).diskCache {
                    DiskCache.Builder().directory(cacheDir(app)).maxSizeBytes(max(10L shl 20, cacheRoom(app) / 100 * cachePercent)).build()
                }.crossfade(true).logger(DebugLogger()).build()
            }
            return loader!!
        }

        /** Room the photo cache has: free storage plus what it takes already. */
        fun cacheRoom(context: Context) =
            StatFs(context.cacheDir.path).availableBytes + cacheDir(context).walk().filter { it.isFile }.sumOf { it.length() }

        // Coil's default directory.
        private fun cacheDir(context: Context) = context.cacheDir.resolve("image_cache")
    }
}
