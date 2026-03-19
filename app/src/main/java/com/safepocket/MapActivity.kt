package com.safepocket

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.eq
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.literal
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleBlur
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.visibility
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * MapActivity: Decision-first risk map on top of MapLibre + OpenStreetMap.
 */
class MapActivity : AppCompatActivity() {

    private lateinit var mapView: MapView
    private var mapLibreMap: MapLibreMap? = null

    private lateinit var bottomNavigation: BottomNavigationView
    private lateinit var modeToggleGroup: MaterialButtonToggleGroup
    private lateinit var liveModeButton: MaterialButton
    private lateinit var historyModeButton: MaterialButton
    private lateinit var riskLevelText: TextView
    private lateinit var recentIncidentsText: TextView
    private lateinit var lastIncidentText: TextView
    private lateinit var aiInterpretationText: TextView
    private lateinit var highSensitivityButton: Button
    private lateinit var shareLocationButton: Button

    private var liveMode = true
    private var userLocation = LatLng(51.5074, -0.1278)

    private enum class RiskLevel { HIGH, MEDIUM, LOW }

    private data class IncidentPoint(
        val title: String,
        val lat: Double,
        val lng: Double,
        val minutesAgo: Int,
        val riskLevel: RiskLevel
    )

    private data class DecisionState(
        val riskLevel: RiskLevel,
        val recentIncidents: Int,
        val lastIncidentMinutes: Int
    )

    // London reference cluster for known demo points.
    private val londonIncidents = listOf(
        IncidentPoint("Snatch near Oxford Street", 51.5154, -0.1403, 2, RiskLevel.HIGH),
        IncidentPoint("Grab-and-run near Leicester Square", 51.5082, -0.1272, 6, RiskLevel.HIGH),
        IncidentPoint("Attempted robbery near King's Cross", 51.5308, -0.1211, 11, RiskLevel.HIGH),
        IncidentPoint("Suspicious chase near Piccadilly", 51.5099, -0.1344, 22, RiskLevel.MEDIUM),
        IncidentPoint("Phone theft near Waterloo", 51.5074, -0.1153, 31, RiskLevel.MEDIUM),
        IncidentPoint("Crowd rush alert near Covent Garden", 51.5051, -0.1240, 49, RiskLevel.MEDIUM),
        IncidentPoint("Low-risk patrol signal near Hyde Park", 51.5074, -0.1655, 120, RiskLevel.LOW),
        IncidentPoint("Low-risk report near South Kensington", 51.4942, -0.1761, 185, RiskLevel.LOW)
    )

    companion object {
        private const val STYLE_ASSET_PATH = "asset://safepocket_osm_style.json"

        private const val INCIDENT_SOURCE = "incident_source"
        private const val RECENT_HIGH_LAYER = "recent_high_layer"
        private const val RECENT_MEDIUM_LAYER = "recent_medium_layer"
        private const val RECENT_LOW_LAYER = "recent_low_layer"
        private const val HISTORY_HIGH_LAYER = "history_high_layer"
        private const val HISTORY_MEDIUM_LAYER = "history_medium_layer"
        private const val HISTORY_LOW_LAYER = "history_low_layer"
        private const val HISTORY_POINT_LAYER = "history_point_layer"

        private const val USER_SOURCE = "user_source"
        private const val USER_OUTER_LAYER = "user_outer_layer"
        private const val USER_INNER_LAYER = "user_inner_layer"

        private const val ALERT_SOURCE = "alert_source"
        private const val ALERT_RING_LAYER = "alert_ring_layer"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguageManager.applySavedLanguage(this)
        super.onCreate(savedInstanceState)

        MapLibre.getInstance(this)
        setContentView(R.layout.activity_map)

        mapView = findViewById(R.id.map)
        mapView.onCreate(savedInstanceState)

        bottomNavigation = findViewById(R.id.bottomNavigation)
        modeToggleGroup = findViewById(R.id.modeToggleGroup)
        liveModeButton = findViewById(R.id.liveModeButton)
        historyModeButton = findViewById(R.id.historyModeButton)
        riskLevelText = findViewById(R.id.mapRiskLevelText)
        recentIncidentsText = findViewById(R.id.mapRecentIncidentsText)
        lastIncidentText = findViewById(R.id.mapLastIncidentText)
        aiInterpretationText = findViewById(R.id.mapAiInterpretationText)
        highSensitivityButton = findViewById(R.id.enableHighSensitivityButton)
        shareLocationButton = findViewById(R.id.shareLocationButton)

        setupBottomNavigation()
        setupModeToggle()
        setupActionButtons()
        setupMap(savedInstanceState)
        fetchCurrentUserLocationAndRefresh()
    }

    override fun onStart() {
        super.onStart()
        mapView.onStart()
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
        bottomNavigation.selectedItemId = R.id.nav_map
        refreshDecisionMap()
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
    }

    override fun onStop() {
        super.onStop()
        mapView.onStop()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        mapView.onLowMemory()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        mapView.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        super.onDestroy()
        mapView.onDestroy()
    }

    private fun setupMap(savedInstanceState: Bundle?) {
        mapView.getMapAsync { map ->
            mapLibreMap = map
            map.uiSettings.isCompassEnabled = true
            map.uiSettings.isLogoEnabled = false
            map.uiSettings.isAttributionEnabled = true
            map.setMinZoomPreference(10.0)
            map.setMaxZoomPreference(19.0)

            map.setStyle(Style.Builder().fromUri(STYLE_ASSET_PATH)) {
                map.cameraPosition = CameraPosition.Builder()
                    .target(userLocation)
                    .zoom(13.8)
                    .build()
                refreshDecisionMap()
            }

            map.addOnCameraIdleListener { refreshDecisionMap() }
        }
    }

    private fun setupModeToggle() {
        modeToggleGroup.check(R.id.liveModeButton)
        modeToggleGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) {
                return@addOnButtonCheckedListener
            }
            liveMode = checkedId == R.id.liveModeButton
            refreshDecisionMap()
        }
        liveModeButton.text = getString(R.string.map_live_mode)
        historyModeButton.text = getString(R.string.map_history_mode)
    }

    private fun setupActionButtons() {
        highSensitivityButton.setOnClickListener {
            val prefs = getSharedPreferences(AlertPreferences.PREFS_NAME, MODE_PRIVATE)
            prefs.edit().putInt("sensitivity", 90).apply()
            Toast.makeText(this, getString(R.string.map_high_sensitivity_enabled), Toast.LENGTH_SHORT).show()
        }

        shareLocationButton.setOnClickListener {
            val currentRisk = riskLevelText.text.toString()
            val shareText = getString(
                R.string.map_share_location_template,
                userLocation.latitude,
                userLocation.longitude,
                currentRisk,
                "https://maps.google.com/?q=${userLocation.latitude},${userLocation.longitude}"
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            startActivity(Intent.createChooser(shareIntent, getString(R.string.map_share_location_chooser)))
        }
    }

    private fun setupBottomNavigation() {
        bottomNavigation.setOnItemSelectedListener { menuItem ->
            when (menuItem.itemId) {
                R.id.nav_home -> {
                    startActivity(Intent(this, MainActivity::class.java))
                    true
                }

                R.id.nav_map -> true
                R.id.nav_settings -> {
                    startActivity(Intent(this, SettingsActivity::class.java))
                    true
                }

                else -> false
            }
        }
    }

    private fun refreshDecisionMap() {
        val map = mapLibreMap ?: return
        val style = map.style ?: return

        val visibleIncidents = generateScenarioIncidents()
            .filter { incident -> !liveMode || incident.minutesAgo <= 120 }
            .sortedBy { it.minutesAgo }

        renderRiskLayers(style, visibleIncidents, map.cameraPosition.zoom)

        val decisionState = deriveDecisionState(visibleIncidents)
        renderUserPulse(style)
        renderActiveAlertRing(style, visibleIncidents, decisionState)
        updateDecisionCard(decisionState)
    }

    private fun renderRiskLayers(style: Style, visibleIncidents: List<IncidentPoint>, zoom: Double) {
        val features = visibleIncidents.map { incidentToFeature(it) }
        upsertSource(style, INCIDENT_SOURCE, features)

        addOrUpdateRiskLayer(
            style,
            RECENT_HIGH_LAYER,
            INCIDENT_SOURCE,
            RiskLevel.HIGH,
            maxMinutes = 20,
            color = "#E5484D",
            radius = 34f,
            opacity = 0.54f
        )
        addOrUpdateRiskLayer(
            style,
            RECENT_MEDIUM_LAYER,
            INCIDENT_SOURCE,
            RiskLevel.MEDIUM,
            maxMinutes = 20,
            color = "#FF9B1A",
            radius = 30f,
            opacity = 0.48f
        )
        addOrUpdateRiskLayer(
            style,
            RECENT_LOW_LAYER,
            INCIDENT_SOURCE,
            RiskLevel.LOW,
            maxMinutes = 20,
            color = "#36A45D",
            radius = 26f,
            opacity = 0.42f
        )

        addOrUpdateRiskLayer(
            style,
            HISTORY_HIGH_LAYER,
            INCIDENT_SOURCE,
            RiskLevel.HIGH,
            minMinutes = 21,
            color = "#E5484D",
            radius = 26f,
            opacity = 0.18f
        )
        addOrUpdateRiskLayer(
            style,
            HISTORY_MEDIUM_LAYER,
            INCIDENT_SOURCE,
            RiskLevel.MEDIUM,
            minMinutes = 21,
            color = "#FF9B1A",
            radius = 22f,
            opacity = 0.14f
        )
        addOrUpdateRiskLayer(
            style,
            HISTORY_LOW_LAYER,
            INCIDENT_SOURCE,
            RiskLevel.LOW,
            minMinutes = 21,
            color = "#36A45D",
            radius = 20f,
            opacity = 0.12f
        )

        val historyPoints = (style.getLayer(HISTORY_POINT_LAYER) as? CircleLayer)
            ?: CircleLayer(HISTORY_POINT_LAYER, INCIDENT_SOURCE).also { style.addLayer(it) }
        historyPoints.setFilter(eq(get("is_history"), literal(true)))
        historyPoints.setProperties(
            circleColor("#FFF5F6FA"),
            circleRadius(5.4f),
            circleOpacity(if (liveMode) 0f else 0.86f),
            circleStrokeColor("#3B4255"),
            circleStrokeWidth(1.2f),
            circleStrokeOpacity(if (liveMode) 0f else 0.72f),
            visibility(if (!liveMode || zoom >= 15.0) Property.VISIBLE else Property.NONE)
        )
    }

    private fun addOrUpdateRiskLayer(
        style: Style,
        layerId: String,
        sourceId: String,
        riskLevel: RiskLevel,
        color: String,
        radius: Float,
        opacity: Float,
        minMinutes: Int = 0,
        maxMinutes: Int = Int.MAX_VALUE
    ) {
        val layer = (style.getLayer(layerId) as? CircleLayer)
            ?: CircleLayer(layerId, sourceId).also { style.addLayer(it) }

        layer.setFilter(
            org.maplibre.android.style.expressions.Expression.all(
                eq(get("risk"), literal(riskLevel.name)),
                org.maplibre.android.style.expressions.Expression.gte(get("minutes"), literal(minMinutes)),
                org.maplibre.android.style.expressions.Expression.lte(get("minutes"), literal(maxMinutes))
            )
        )
        layer.setProperties(
            circleColor(color),
            circleRadius(radius),
            circleBlur(0.72f),
            circleOpacity(opacity)
        )
    }

    private fun renderUserPulse(style: Style) {
        val userFeature = Feature.fromGeometry(Point.fromLngLat(userLocation.longitude, userLocation.latitude))
        upsertSource(style, USER_SOURCE, listOf(userFeature))

        val outer = (style.getLayer(USER_OUTER_LAYER) as? CircleLayer)
            ?: CircleLayer(USER_OUTER_LAYER, USER_SOURCE).also { style.addLayer(it) }
        outer.setProperties(
            circleColor("#0C57F7"),
            circleRadius(24f),
            circleOpacity(0.20f),
            circleBlur(0.42f)
        )

        val inner = (style.getLayer(USER_INNER_LAYER) as? CircleLayer)
            ?: CircleLayer(USER_INNER_LAYER, USER_SOURCE).also { style.addLayer(it) }
        inner.setProperties(
            circleColor("#0C57F7"),
            circleRadius(7f),
            circleOpacity(0.88f),
            circleStrokeColor("#FFFFFF"),
            circleStrokeWidth(2f),
            circleStrokeOpacity(0.9f)
        )
    }

    private fun renderActiveAlertRing(
        style: Style,
        visibleIncidents: List<IncidentPoint>,
        decisionState: DecisionState
    ) {
        val alertIncident = if (decisionState.riskLevel == RiskLevel.HIGH && decisionState.lastIncidentMinutes <= 15) {
            nearestHighIncident(visibleIncidents)
        } else {
            null
        }

        val features = if (alertIncident == null) {
            emptyList()
        } else {
            listOf(Feature.fromGeometry(Point.fromLngLat(alertIncident.lng, alertIncident.lat)))
        }
        upsertSource(style, ALERT_SOURCE, features)

        val ring = (style.getLayer(ALERT_RING_LAYER) as? CircleLayer)
            ?: CircleLayer(ALERT_RING_LAYER, ALERT_SOURCE).also { style.addLayer(it) }
        ring.setProperties(
            circleColor("#00000000"),
            circleRadius(42f),
            circleOpacity(0.92f),
            circleStrokeColor("#E5484D"),
            circleStrokeWidth(3.1f),
            circleStrokeOpacity(0.9f)
        )
    }

    private fun incidentToFeature(incident: IncidentPoint): Feature {
        return Feature.fromGeometry(Point.fromLngLat(incident.lng, incident.lat)).apply {
            addStringProperty("risk", incident.riskLevel.name)
            addNumberProperty("minutes", incident.minutesAgo)
            addBooleanProperty("is_history", incident.minutesAgo > 20)
        }
    }

    private fun upsertSource(style: Style, sourceId: String, features: List<Feature>) {
        val source = style.getSource(sourceId) as? GeoJsonSource
        val collection = FeatureCollection.fromFeatures(features)
        if (source == null) {
            style.addSource(GeoJsonSource(sourceId, collection))
        } else {
            source.setGeoJson(collection)
        }
    }

    private fun generateScenarioIncidents(): List<IncidentPoint> {
        val hasNearbyDemoData = londonIncidents.any {
            distanceMeters(userLocation.latitude, userLocation.longitude, it.lat, it.lng) <= 50_000
        }
        if (hasNearbyDemoData) {
            return londonIncidents
        }

        // If user is far from London, place synthetic incidents around user so the decision map remains useful.
        val lat = userLocation.latitude
        val lng = userLocation.longitude
        return listOf(
            IncidentPoint("Recent snatch report", lat + 0.009, lng - 0.011, 3, RiskLevel.HIGH),
            IncidentPoint("Grab attempt", lat + 0.004, lng - 0.004, 8, RiskLevel.HIGH),
            IncidentPoint("Suspicious chase", lat + 0.001, lng + 0.007, 14, RiskLevel.MEDIUM),
            IncidentPoint("Phone theft report", lat - 0.005, lng - 0.003, 27, RiskLevel.MEDIUM),
            IncidentPoint("Crowd disturbance", lat - 0.008, lng + 0.009, 46, RiskLevel.MEDIUM),
            IncidentPoint("Low-risk patrol", lat + 0.013, lng + 0.012, 120, RiskLevel.LOW)
        )
    }

    private fun deriveDecisionState(incidentPoints: List<IncidentPoint>): DecisionState {
        var weightedScore = 0f
        var recentCount = 0
        var nearestRecentMinutes = Int.MAX_VALUE

        incidentPoints.forEach { incident ->
            val distanceMeters = distanceMeters(
                userLocation.latitude,
                userLocation.longitude,
                incident.lat,
                incident.lng
            )

            val distanceWeight = when {
                distanceMeters <= 300 -> 1.0f
                distanceMeters <= 800 -> 0.82f
                distanceMeters <= 1800 -> 0.56f
                else -> 0.28f
            }
            val ageWeight = when {
                incident.minutesAgo <= 5 -> 1.0f
                incident.minutesAgo <= 20 -> 0.72f
                incident.minutesAgo <= 60 -> 0.45f
                else -> 0.22f
            }
            val riskWeight = when (incident.riskLevel) {
                RiskLevel.HIGH -> 1.4f
                RiskLevel.MEDIUM -> 0.9f
                RiskLevel.LOW -> 0.45f
            }

            weightedScore += riskWeight * distanceWeight * ageWeight

            if (incident.minutesAgo <= 20 && distanceMeters <= 2500) {
                recentCount += 1
            }
            nearestRecentMinutes = minOf(nearestRecentMinutes, incident.minutesAgo)
        }

        val level = when {
            weightedScore >= 2.5f -> RiskLevel.HIGH
            weightedScore >= 1.2f -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }

        val lastIncident = if (nearestRecentMinutes == Int.MAX_VALUE) 999 else nearestRecentMinutes
        return DecisionState(level, recentCount, lastIncident)
    }

    private fun nearestHighIncident(incidentPoints: List<IncidentPoint>): IncidentPoint? {
        return incidentPoints
            .filter { it.riskLevel == RiskLevel.HIGH }
            .minByOrNull {
                distanceMeters(userLocation.latitude, userLocation.longitude, it.lat, it.lng)
            }
    }

    private fun updateDecisionCard(state: DecisionState) {
        val levelLabel = when (state.riskLevel) {
            RiskLevel.HIGH -> getString(R.string.map_risk_level_high)
            RiskLevel.MEDIUM -> getString(R.string.map_risk_level_medium)
            RiskLevel.LOW -> getString(R.string.map_risk_level_low)
        }

        val levelColor = when (state.riskLevel) {
            RiskLevel.HIGH -> ContextCompat.getColor(this, R.color.oneui_chip_high)
            RiskLevel.MEDIUM -> ContextCompat.getColor(this, R.color.oneui_chip_medium)
            RiskLevel.LOW -> ContextCompat.getColor(this, R.color.oneui_chip_low)
        }

        riskLevelText.text = getString(R.string.map_risk_level_format, levelLabel)
        riskLevelText.setTextColor(levelColor)
        recentIncidentsText.text = getString(R.string.map_recent_incidents_format, state.recentIncidents)
        lastIncidentText.text = if (state.lastIncidentMinutes >= 999) {
            getString(R.string.map_last_incident_none)
        } else {
            getString(R.string.map_last_incident_format, state.lastIncidentMinutes)
        }

        aiInterpretationText.text = AiSafetyInterpreter.summarizeMapDecision(
            riskLevel = state.riskLevel.name,
            recentIncidents = state.recentIncidents,
            lastIncidentMinutes = state.lastIncidentMinutes.coerceAtMost(240)
        )
    }

    private fun fetchCurrentUserLocationAndRefresh() {
        val hasFine = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFine && !hasCoarse) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                1402
            )
            refreshDecisionMap()
            return
        }

        val priority = if (hasFine) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }

        val cancellationToken = CancellationTokenSource()
        LocationServices.getFusedLocationProviderClient(this)
            .getCurrentLocation(priority, cancellationToken.token)
            .addOnSuccessListener { location: Location? ->
                if (location != null) {
                    userLocation = LatLng(location.latitude, location.longitude)
                    mapLibreMap?.cameraPosition = CameraPosition.Builder()
                        .target(userLocation)
                        .zoom(13.8)
                        .build()
                }
                refreshDecisionMap()
            }
            .addOnFailureListener {
                refreshDecisionMap()
            }
    }

    private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val radius = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2.0)
        val c = 2 * asin(sqrt(a))
        return radius * c
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1402) {
            fetchCurrentUserLocationAndRefresh()
        }
    }
}
