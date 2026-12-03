package com.nearmeet.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.nearmeet.R
import com.nearmeet.ui.theme.ElectricIndigo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.nearmeet.firebase.FirebaseRepository
import com.nearmeet.models.Event
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** In-memory cache of decoded cover photos, keyed by event id + photo version. */
private object CoverCache {
    private val cache = object : LruCache<String, ImageBitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.asAndroidBitmap().byteCount
    }
    /** Remembers events with no stored photo so we don't keep re-asking Firestore. */
    private val missing = HashSet<String>()

    fun get(key: String): ImageBitmap? = cache.get(key)

    suspend fun load(key: String, eventId: String): ImageBitmap? {
        cache.get(key)?.let { return it }
        if (key in missing) return null
        val bytes = FirebaseRepository.getEventImage(eventId)
        if (bytes == null) {
            missing += key
            return null
        }
        val bitmap = withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } ?: return null
        cache.put(key, bitmap)
        return bitmap
    }
}

/**
 * The event's cover photo. Without one (or while it loads) it shows [CoverPlaceholder]: a soft
 * brand tint with the NearMeet logo as a watermark. Returns whether the real photo is showing,
 * so callers can add photo-only touches (e.g. a dark scrim for text).
 */
@Composable
fun EventCoverImage(
    event: Event,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
): Boolean {
    val key = "${event._id}@${event.imageVersion}"
    val bitmap by produceState(initialValue = if (event.hasImage) CoverCache.get(key) else null, key, event.hasImage) {
        if (event.hasImage && value == null) value = runCatching { CoverCache.load(key, event._id) }.getOrNull()
    }
    val photo = bitmap.takeIf { event.hasImage }
    if (photo != null) {
        Image(bitmap = photo, contentDescription = event.title, contentScale = contentScale, modifier = modifier)
    } else {
        CoverPlaceholder(modifier)
    }
    return photo != null
}

/** Meetup without a photo: a light brand-tinted surface with the logo watermark in the middle. */
@Composable
fun CoverPlaceholder(modifier: Modifier = Modifier) {
    BoxWithConstraints(
        modifier = modifier.background(
            ElectricIndigo.copy(alpha = 0.10f).compositeOver(MaterialTheme.colorScheme.surface)
        ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(R.drawable.logo_watermark),
            contentDescription = null,
            tint = ElectricIndigo.copy(alpha = 0.22f),
            // Scales with the cover: ~40% of its height, never huge.
            modifier = Modifier.height((maxHeight * 0.4f).coerceIn(32.dp, 120.dp))
                .aspectRatio(500f / 560f)
        )
    }
}

/** Preview of freshly picked (not yet uploaded) photo bytes. */
@Composable
fun ImageBytesPreview(bytes: ByteArray, modifier: Modifier = Modifier) {
    val bitmap = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
    bitmap?.let { Image(bitmap = it, contentDescription = "Cover photo", contentScale = ContentScale.Crop, modifier = modifier) }
}
