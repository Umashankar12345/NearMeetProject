package com.nearmeet.ui.components

import android.graphics.RectF
import android.view.Gravity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.nearmeet.models.Event
import com.nearmeet.ui.theme.BauhausBlack
import com.nearmeet.ui.theme.CoralSunset
import com.nearmeet.ui.theme.ElectricIndigo
import com.nearmeet.util.LatLng
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.math.cos
import org.maplibre.android.geometry.LatLng as MapLatLng

/**
 * Free OpenStreetMap vector tiles hosted by OpenFreeMap (https://openfreemap.org): no API key,
 * no account and no billing. The style ships its own "© OpenStreetMap" attribution, shown via the
 * map's (i) button. That credit is required, so don't hide it.
 */
private const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

private const val EVENTS_SOURCE = "events"
private const val EVENTS_LAYER = "events-circles"
private const val ME_SOURCE = "me"
private const val ME_LAYER = "me-circle"
private const val TAP_SLOP_PX = 24f

/** A MapView bound to the current lifecycle (MapLibre needs start/resume/pause/stop/destroy). */
@Composable
private fun rememberMapView(): MapView {
    val context = LocalContext.current
    val mapView = remember {
        MapLibre.getInstance(context.applicationContext)
        MapView(context).apply { onCreate(null) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer) // replays ON_START / ON_RESUME if already there
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }
    return mapView
}

private class LoadedMap(val map: MapLibreMap, val style: Style)

/** Loads the style once; [onReady] runs on the map before it's handed back. */
@Composable
private fun rememberLoadedMap(mapView: MapView, onReady: (MapLibreMap, Style) -> Unit): LoadedMap? {
    var loaded by remember(mapView) { mutableStateOf<LoadedMap?>(null) }
    val latestOnReady by rememberUpdatedState(onReady)
    LaunchedEffect(mapView) {
        mapView.getMapAsync { map ->
            map.setStyle(Style.Builder().fromUri(STYLE_URL)) { style ->
                latestOnReady(map, style)
                loaded = LoadedMap(map, style)
            }
        }
    }
    return loaded
}

private fun addUserLayer(style: Style) {
    style.addSource(GeoJsonSource(ME_SOURCE))
    // Soft halo so "you" can't be mistaken for an indigo meetup pin.
    style.addLayer(
        CircleLayer("$ME_LAYER-halo", ME_SOURCE).withProperties(
            PropertyFactory.circleRadius(18f),
            PropertyFactory.circleColor(android.graphics.Color.parseColor("#2563EB")),
            PropertyFactory.circleOpacity(0.18f),
        )
    )
    style.addLayer(
        CircleLayer(ME_LAYER, ME_SOURCE).withProperties(
            PropertyFactory.circleRadius(7f),
            PropertyFactory.circleColor(android.graphics.Color.parseColor("#2563EB")),
            PropertyFactory.circleStrokeColor(android.graphics.Color.WHITE),
            PropertyFactory.circleStrokeWidth(3f),
        )
    )
}

private fun setUserLocation(style: Style, user: LatLng?) {
    style.getSourceAs<GeoJsonSource>(ME_SOURCE)?.setGeoJson(
        FeatureCollection.fromFeatures(
            listOfNotNull(user?.let { Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)) })
        )
    )
}

private fun boundsAround(center: LatLng, radiusMeters: Double): LatLngBounds {
    val dLat = radiusMeters / 111_320.0
    val dLng = radiusMeters / (111_320.0 * cos(Math.toRadians(center.latitude)).coerceAtLeast(0.01))
    return LatLngBounds.Builder()
        .include(MapLatLng(center.latitude + dLat, center.longitude + dLng))
        .include(MapLatLng(center.latitude - dLat, center.longitude - dLng))
        .build()
}

/**
 * Map showing [events] as tappable pins (the selected one larger, in coral) and the user as a blue dot.
 *
 * The camera fits [fitRadiusMeters] around the user, or the single event when there is no user
 * location, and re-fits whenever [cameraKey] changes. [contentPadding] keeps fitted content clear of
 * overlays such as filter chips and bottom sheets.
 */
@Composable
fun EventMap(
    events: List<Event>,
    userLocation: LatLng?,
    selectedId: String?,
    modifier: Modifier = Modifier,
    onSelect: (Event) -> Unit = {},
    fitRadiusMeters: Double = 2_000.0,
    cameraKey: Any? = null,
    interactive: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val mapView = rememberMapView()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val latestEvents by rememberUpdatedState(events)
    val latestOnSelect by rememberUpdatedState(onSelect)

    val loaded = rememberLoadedMap(mapView) { map, style ->
        map.uiSettings.apply {
            setAllGesturesEnabled(interactive)
            isRotateGesturesEnabled = false
            isTiltGesturesEnabled = false
            isCompassEnabled = false
            // Keep the required attribution visible above any bottom overlay.
            with(density) {
                val top = contentPadding.calculateTopPadding().roundToPx()
                setLogoGravity(Gravity.TOP or Gravity.START)
                setLogoMargins(12.dp.roundToPx(), top + 4.dp.roundToPx(), 0, 0)
                setAttributionGravity(Gravity.TOP or Gravity.END)
                setAttributionMargins(0, top, 8.dp.roundToPx(), 0)
            }
        }
        // "You" goes underneath, so a meetup right where you stand stays tappable.
        addUserLayer(style)
        style.addSource(GeoJsonSource(EVENTS_SOURCE))
        style.addLayer(
            CircleLayer(EVENTS_LAYER, EVENTS_SOURCE).withProperties(
                PropertyFactory.circleRadius(
                    Expression.switchCase(Expression.toBool(Expression.get("selected")), Expression.literal(11f), Expression.literal(8f))
                ),
                PropertyFactory.circleColor(
                    Expression.switchCase(
                        Expression.toBool(Expression.get("selected")),
                        Expression.color(CoralSunset.toArgb()),
                        Expression.color(ElectricIndigo.toArgb())
                    )
                ),
                PropertyFactory.circleStrokeColor(BauhausBlack.toArgb()),
                PropertyFactory.circleStrokeWidth(2.5f),
            )
        )

        if (interactive) {
            map.addOnMapClickListener { point ->
                val p = map.projection.toScreenLocation(point)
                val hit = map.queryRenderedFeatures(
                    RectF(p.x - TAP_SLOP_PX, p.y - TAP_SLOP_PX, p.x + TAP_SLOP_PX, p.y + TAP_SLOP_PX),
                    EVENTS_LAYER
                ).firstOrNull()?.getStringProperty("id")
                val event = latestEvents.firstOrNull { it._id == hit }
                if (event != null) latestOnSelect(event)
                event != null
            }
        }
    }

    // Pins
    LaunchedEffect(loaded, events, selectedId) {
        val style = loaded?.style ?: return@LaunchedEffect
        val features = events.map { e ->
            Feature.fromGeometry(Point.fromLngLat(e.longitude, e.latitude)).apply {
                addStringProperty("id", e._id)
                addBooleanProperty("selected", e._id == selectedId)
            }
        }
        // Draw the selected pin last so it sits on top.
        style.getSourceAs<GeoJsonSource>(EVENTS_SOURCE)
            ?.setGeoJson(FeatureCollection.fromFeatures(features.sortedBy { it.getBooleanProperty("selected") }))
    }

    LaunchedEffect(loaded, userLocation) {
        loaded?.style?.let { setUserLocation(it, userLocation) }
    }

    // Camera
    var firstFit by remember { mutableStateOf(true) }
    LaunchedEffect(loaded, cameraKey, userLocation == null) {
        val map = loaded?.map ?: return@LaunchedEffect
        val update = when {
            userLocation != null -> with(density) {
                CameraUpdateFactory.newLatLngBounds(
                    boundsAround(userLocation, fitRadiusMeters),
                    contentPadding.calculateStartPadding(layoutDirection).roundToPx(),
                    contentPadding.calculateTopPadding().roundToPx(),
                    contentPadding.calculateEndPadding(layoutDirection).roundToPx(),
                    contentPadding.calculateBottomPadding().roundToPx(),
                )
            }
            events.size == 1 -> CameraUpdateFactory.newLatLngZoom(MapLatLng(events[0].latitude, events[0].longitude), 15.0)
            else -> return@LaunchedEffect
        }
        if (firstFit) map.moveCamera(update) else map.easeCamera(update, 500)
        firstFit = false
    }

    AndroidView(factory = { mapView }, modifier = modifier)
}

/**
 * Drag the map so the pin in the middle sits on the meetup spot. [onCenterChanged] fires each time
 * the map stops moving.
 */
@Composable
fun LocationPickerMap(
    initial: LatLng?,
    userLocation: LatLng?,
    onCenterChanged: (LatLng) -> Unit,
    modifier: Modifier = Modifier,
    attributionTopInset: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val mapView = rememberMapView()
    val latestOnCenter by rememberUpdatedState(onCenterChanged)
    val density = LocalDensity.current

    val loaded = rememberLoadedMap(mapView) { map, style ->
        map.uiSettings.apply {
            isRotateGesturesEnabled = false
            isTiltGesturesEnabled = false
            isCompassEnabled = false
            // The picker has a header on top and a sheet at the bottom; keep the credit visible below the header.
            with(density) {
                setLogoGravity(Gravity.TOP or Gravity.START)
                setLogoMargins(12.dp.roundToPx(), attributionTopInset.roundToPx(), 0, 0)
                setAttributionGravity(Gravity.TOP or Gravity.END)
                setAttributionMargins(0, attributionTopInset.roundToPx(), 8.dp.roundToPx(), 0)
            }
        }
        val start = initial ?: userLocation
        map.cameraPosition = CameraPosition.Builder()
            .target(start?.let { MapLatLng(it.latitude, it.longitude) } ?: MapLatLng(20.0, 0.0))
            .zoom(if (start != null) 15.5 else 1.5)
            .build()
        addUserLayer(style)
        map.addOnCameraIdleListener {
            map.cameraPosition.target?.let { latestOnCenter(LatLng(it.latitude, it.longitude)) }
        }
    }

    LaunchedEffect(loaded, userLocation) {
        loaded?.style?.let { setUserLocation(it, userLocation) }
    }

    Box(modifier) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        // The pin's tip marks the map centre.
        Icon(
            Icons.Default.Place,
            contentDescription = "Meetup spot",
            tint = CoralSunset,
            modifier = Modifier
                .align(Alignment.Center)
                .size(44.dp)
                .offset(y = (-22).dp)
        )
    }
}
