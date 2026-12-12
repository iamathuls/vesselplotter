package com.athuls.vesselplotter

import android.annotation.SuppressLint
import android.os.Bundle
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val Navy = Color(0xFF0B2233)
private val Sea = Color(0xFF0E6070)
private val Pale = Color(0xFFF3F7F8)

data class ShipProfile(val name: String, val imo: String)
data class VesselData(
    val name: String, val imo: String, val category: String, val lat: Double?, val lon: Double?,
    val speed: Double?, val destination: String?, val eta: String?, val positionTs: String?,
    val imageUrl: String?, val departurePort: String?, val departureTime: String?, val nearby: String?, val attribution: String?
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { VesselPlotterApp() }
    }
}

@Composable
private fun VesselPlotterApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("vesselplotter", 0) }
    val ships = remember {
        mutableStateListOf<ShipProfile>().apply {
            val saved = runCatching { JSONArray(prefs.getString("ships", "[]")) }.getOrNull() ?: JSONArray()
            for (i in 0 until saved.length()) {
                val item = saved.optJSONObject(i) ?: continue
                add(ShipProfile(item.optString("name"), item.optString("imo")))
            }
        }
    }
    var selectedImo by remember { mutableStateOf(prefs.getString("selected_imo", null)) }
    var apiToken by remember { mutableStateOf(SecureTokenStore.get(context).orEmpty()) }
    var settingsStatus by remember { mutableStateOf<String?>(null) }
    var testingToken by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var addingShip by remember { mutableStateOf(false) }
    var data by remember { mutableStateOf<VesselData?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val selected = ships.firstOrNull { it.imo == selectedImo } ?: ships.firstOrNull()

    fun persist() {
        val array = JSONArray()
        ships.forEach { array.put(JSONObject().put("name", it.name).put("imo", it.imo)) }
        prefs.edit().putString("ships", array.toString()).putString("selected_imo", selectedImo).apply()
    }
    fun refresh() {
        val ship = selected ?: return
        if (apiToken.isBlank()) {
            error = "Add your Pelyr API key in Settings first."
            showSettings = true
            return
        }
        loading = true
        error = null
        scope.launch {
            try {
                data = withContext(Dispatchers.IO) { VesselApi.fetch(apiToken, ship.imo) }
            } catch (e: Exception) {
                error = e.message ?: "Unable to load vessel data."
            } finally { loading = false }
        }
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Sea, secondary = Navy, background = Pale, surface = Color.White)) {
        when {
            showSettings -> SettingsScreen(
                token = apiToken, status = settingsStatus, testing = testingToken,
                onSave = { value ->
                    apiToken = value.trim()
                    SecureTokenStore.save(context, apiToken)
                    settingsStatus = "Token saved securely on this device."
                },
                onRemove = {
                    SecureTokenStore.clear(context)
                    apiToken = ""
                    settingsStatus = "API token removed."
                    data = null
                },
                onTest = {
                    if (apiToken.isBlank()) settingsStatus = "Save a token first."
                    else if (selected == null) settingsStatus = "Add a vessel before testing."
                    else {
                        testingToken = true
                        settingsStatus = null
                        scope.launch {
                            settingsStatus = try {
                                withContext(Dispatchers.IO) { VesselApi.testToken(apiToken, selected.imo) }
                                "Connected successfully to Pelyr OPEN-AIS."
                            } catch (e: Exception) { e.message ?: "Connection test failed." }
                            finally { testingToken = false }
                        }
                    }
                },
                onBack = { showSettings = false }
            )
            ships.isEmpty() || addingShip -> ProfileScreen(
                title = if (ships.isEmpty()) "Create your fleet" else "Add a vessel",
                onSave = { name, imo ->
                    if (ships.none { it.imo == imo }) ships.add(ShipProfile(name, imo))
                    selectedImo = imo
                    persist()
                    addingShip = false
                    refresh()
                },
                onCancel = if (ships.isNotEmpty()) ({ addingShip = false }) else null
            )
            else -> {
                LaunchedEffect(selectedImo, apiToken) { refresh() }
                DashboardScreen(
                    ships, selected, data, loading, error,
                    onSelect = { selectedImo = it; prefs.edit().putString("selected_imo", it).apply(); data = null },
                    onAdd = { addingShip = true }, onSettings = { showSettings = true }, onRefresh = { refresh() },
                    onRemove = { imo -> ships.removeAll { it.imo == imo }; selectedImo = ships.firstOrNull()?.imo; persist(); data = null }
                )
            }
        }
    }
}

@Composable
private fun ProfileScreen(title: String, onSave: (String, String) -> Unit, onCancel: (() -> Unit)?) {
    var name by remember { mutableStateOf("") }
    var imo by remember { mutableStateOf("") }
    var validation by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().background(Pale).padding(24.dp), verticalArrangement = Arrangement.Center) {
        Icon(Icons.Default.DirectionsBoat, null, tint = Sea, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(18.dp))
        Text(title, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Navy)
        Text("Save the ships you want to follow. You can add more vessels later.", color = Color.Gray)
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(name, { name = it }, label = { Text("Ship name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(imo, { imo = it.filter(Char::isDigit).take(7) }, label = { Text("IMO number") }, supportingText = { Text("7 digits, e.g. 9876543") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        validation?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(18.dp))
        Button(onClick = {
            when {
                name.isBlank() -> validation = "Enter the ship name."
                imo.length != 7 -> validation = "IMO number must contain 7 digits."
                else -> onSave(name.trim(), imo)
            }
        }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Save vessel") }
        if (onCancel != null) TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Cancel") }
    }
}

@Composable
private fun DashboardScreen(
    ships: List<ShipProfile>, selected: ShipProfile?, data: VesselData?, loading: Boolean, error: String?,
    onSelect: (String) -> Unit, onAdd: () -> Unit, onSettings: () -> Unit, onRefresh: () -> Unit, onRemove: (String) -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Pale)) {
        Row(Modifier.fillMaxWidth().background(Navy).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("VESSELPLOTTER", color = Color.White, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text("YOUR FLEET", color = Color(0xFF9DBAC5), fontSize = 10.sp, letterSpacing = 2.sp)
            }
            IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "Refresh", tint = Color.White) }
            IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings", tint = Color.White) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tracked vessels", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = onAdd) { Icon(Icons.Default.Add, null); Text("Add ship") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ships.forEach { ship -> FilterChip(selected = ship.imo == selected?.imo, onClick = { onSelect(ship.imo) }, label = { Text(ship.name, maxLines = 1) }) }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (error != null) Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF1E8))) {
                Text(error, Modifier.padding(14.dp), color = Color(0xFF8A3C13))
            }
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Navy)) {
                Column {
                    Box(Modifier.fillMaxWidth().height(190.dp).background(Brush.linearGradient(listOf(Color(0xFF16475B), Navy)))) {
                        if (!data?.imageUrl.isNullOrBlank()) AsyncImage(model = data?.imageUrl, contentDescription = "Ship photograph", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.DirectionsBoat, null, tint = Color(0xFFB9D6DF), modifier = Modifier.size(72.dp))
                            Text("VESSEL IMAGE", color = Color(0xFFB9D6DF), letterSpacing = 2.sp, fontSize = 11.sp)
                        }
                        Text("AIS VESSEL", Modifier.align(Alignment.TopStart).padding(14.dp).background(Color(0xAA0B2233), RoundedCornerShape(6.dp)).padding(horizontal = 9.dp, vertical = 5.dp), color = Color.White, fontSize = 10.sp)
                    }
                    Column(Modifier.padding(18.dp)) {
                        Text(data?.name?.takeIf { it.isNotBlank() } ?: selected?.name.orEmpty(), color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                        Text("IMO " + (selected?.imo ?: "") + "  •  " + (data?.category ?: "Vessel"), color = Color(0xFFB9D0D8), fontSize = 12.sp)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatPill("SPEED", data?.speed?.let { "%.1f kn".format(it) } ?: "—")
                            StatPill("STATUS", if (data?.lat != null) "Located" else "No signal")
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PortCard("LAST DEPARTURE", data?.departurePort ?: "Not available", data?.departureTime?.let(::formatDate) ?: "No departure data", Modifier.weight(1f))
                PortCard("NEXT PORT / ETA", data?.destination ?: "Not reported", data?.eta?.let(::formatDate) ?: "ETA unavailable", Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Vessel position", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                if (data?.positionTs != null) Text("AIS FIX", color = Sea, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            if (data?.lat != null && data.lon != null) {
                VesselMap(data.lat, data.lon, data.name)
                val report = data.positionTs?.let(::timeAgo) ?: "report time unavailable"
                val place = data.nearby?.let { "near " + it } ?: ("at " + "%.4f".format(data.lat) + ", " + "%.4f".format(data.lon))
                Text(data.name + " was last reported " + place + " " + report + ".", color = Navy, fontSize = 14.sp, lineHeight = 21.sp)
                Text("Position data may be delayed depending on AIS receiver coverage.", color = Color.Gray, fontSize = 11.sp)
                data.attribution?.let { Text(it, color = Color.Gray, fontSize = 10.sp) }
            } else Card { Text("No AIS position is available for this vessel yet. Check again later.", Modifier.padding(18.dp), color = Color.Gray) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { menu = true }) { Text("Manage vessel") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Remove from fleet") }, onClick = { menu = false; selected?.let { onRemove(it.imo) } })
                }
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String) {
    Column(Modifier.background(Color(0xFF17394A), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(label, color = Color(0xFF9DBAC5), fontSize = 9.sp, letterSpacing = 1.sp)
        Text(value, color = Color.White, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PortCard(title: String, port: String, time: String, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(title, color = Sea, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
            Spacer(Modifier.height(8.dp))
            Text(port, color = Navy, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2)
            Spacer(Modifier.height(5.dp))
            Text(time, color = Color.Gray, fontSize = 11.sp)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun VesselMap(lat: Double, lon: Double, shipName: String) {
    val html = remember(lat, lon, shipName) {
        """
        <!doctype html><html><head><meta name="viewport" content="width=device-width, initial-scale=1.0">
        <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"/>
        <style>html,body,#map{width:100%;height:100%;margin:0;padding:0;background:#d8e7e8}.leaflet-control-attribution{font-size:9px}</style></head>
        <body><div id="map"></div><script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
        <script>
        const lat=@LAT@, lon=@LON@;
        const map=L.map('map',{zoomControl:true,scrollWheelZoom:false}).setView([lat,lon],6);
        L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:18,attribution:'© OpenStreetMap contributors'}).addTo(map);
        const ship=L.divIcon({className:'',html:'<div style="background:#0e6070;border:3px solid white;border-radius:50%;width:18px;height:18px;box-shadow:0 1px 8px #345"></div>',iconSize:[24,24],iconAnchor:[12,12]});
        L.marker([lat,lon],{icon:ship}).addTo(map).bindPopup(@SHIP@).openPopup();
        L.circle([lat,lon],{radius:3000,color:'#0e6070',fillOpacity:.08}).addTo(map);
        setTimeout(()=>map.invalidateSize(),300);
        </script></body></html>
        """.trimIndent().replace("@LAT@", lat.toString()).replace("@LON@", lon.toString())
            .replace("@SHIP@", JSONObject.quote(shipName))
    }
    Card(shape = RoundedCornerShape(18.dp)) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    tag = html
                    setBackgroundColor(android.graphics.Color.rgb(216, 231, 232))
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String?) {
                            view.evaluateJavascript("setTimeout(function(){if(window.map){map.invalidateSize();}},300);", null)
                        }
                    }
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    loadDataWithBaseURL("https://www.openstreetmap.org", html, "text/html", "UTF-8", null)
                }
            },
            update = { view ->
                if (view.tag != html) {
                    view.tag = html
                    view.loadDataWithBaseURL("https://www.openstreetmap.org", html, "text/html", "UTF-8", null)
                }
            },
            modifier = Modifier.fillMaxWidth().height(280.dp)
        )
    }
}
@Composable
private fun SettingsScreen(
    token: String, status: String?, testing: Boolean,
    onSave: (String) -> Unit, onRemove: () -> Unit, onTest: () -> Unit, onBack: () -> Unit
) {
    var value by remember(token) { mutableStateOf(token) }
    var visible by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Pale).verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back") }
            Text("Settings", fontSize = 23.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(20.dp))
        Text("Pelyr OPEN-AIS connection", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text("Enter your Pelyr HTTPS API key. It is encrypted on this device and sent directly to Pelyr. It is never uploaded to VesselPlotter or GitHub.", color = Color.Gray, fontSize = 13.sp, lineHeight = 19.sp)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = value, onValueChange = { value = it },
            label = { Text("Pelyr API key") }, placeholder = { Text("Paste Pelyr key (pk_…)") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = { IconButton(onClick = { visible = !visible }) {
                Icon(if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (visible) "Hide token" else "Show token")
            } }
        )
        Spacer(Modifier.height(12.dp))
        Button(onClick = { onSave(value) }, enabled = value.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Save token") }
        OutlinedButton(onClick = onTest, enabled = token.isNotBlank() && !testing, modifier = Modifier.fillMaxWidth()) {
            if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Test connection")
        }
        if (token.isNotBlank()) TextButton(onClick = { value = ""; onRemove() }, modifier = Modifier.align(Alignment.End)) {
            Text("Remove saved token", color = MaterialTheme.colorScheme.error)
        }
        status?.let { Text(it, color = if (it.contains("successfully") || it.contains("saved")) Sea else MaterialTheme.colorScheme.error, fontSize = 13.sp) }
        Spacer(Modifier.height(18.dp))
        Text("Create an HTTPS-capable API key in the Pelyr dashboard: dashboard.pelyr.com", color = Color.Gray, fontSize = 12.sp)
    }
}

private object VesselApi {
    private const val API = "https://api.pelyr.com"
    private const val CACHE_MS = 60_000L
    private const val MIN_REQUEST_INTERVAL_MS = 35_000L
    private val client = OkHttpClient.Builder().callTimeout(Duration.ofSeconds(30)).build()
    private val cache = mutableMapOf<String, Pair<Long, VesselData>>()
    private var lastRequestAt = 0L
    private var sourcesFetchedAt = 0L
    private var sourceAttributions: Map<String, String> = emptyMap()
    private var activeTokenForSources = ""

    @Synchronized
    private fun search(token: String, imo: String): JSONObject {
        val now = System.currentTimeMillis()
        val waitMs = MIN_REQUEST_INTERVAL_MS - (now - lastRequestAt)
        if (waitMs > 0) {
            throw IllegalStateException("Pelyr free-tier limit: please wait \${(waitMs + 999) / 1000} seconds before the next AIS request.")
        }
        lastRequestAt = now
        val url = okhttp3.HttpUrl.Builder().scheme("https").host("api.pelyr.com")
            .addPathSegments("v1/vessels/search").addQueryParameter("imo", imo).build()
        val req = Request.Builder().url(url).header("Authorization", "Bearer " + token.trim())
            .header("Accept", "application/json").get().build()
        client.newCall(req).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException(when (response.code) {
                401 -> "Invalid or revoked Pelyr API key. Check Settings."
                403 -> "Pelyr denied this request. Check that your key has HTTPS access and that the endpoint is included in your plan."
                404 -> "No AIS data was found for this vessel."
                429 -> "Pelyr rate limit reached. Wait before refreshing."
                else -> "Pelyr returned HTTP \${response.code}: \${body.take(160)}"
            })
            return JSONObject(body)
        }
    }

    fun testToken(token: String, imo: String) { fetch(token, imo) }

    @Synchronized
    fun fetch(token: String, imo: String): VesselData {
        val cacheKey = token.trim().hashCode().toString() + ":" + imo
        val now = System.currentTimeMillis()
        cache[cacheKey]?.let { (savedAt, value) -> if (now - savedAt < CACHE_MS) return value }
        activeTokenForSources = token.trim()
        val root = search(token, imo)
        val results = root.optJSONArray("results")
            ?: throw IllegalStateException("Pelyr returned an unexpected search response.")
        if (results.length() == 0) throw IllegalStateException("Pelyr has no vessel record for IMO $imo.")
        val vessel = (0 until results.length()).mapNotNull { results.optJSONObject(it) }
            .firstOrNull { it.optJSONObject("registry")?.optString("imo") == imo }
            ?: results.optJSONObject(0)
            ?: throw IllegalStateException("Pelyr returned no usable vessel record.")
        val registry = vessel.optJSONObject("registry") ?: JSONObject()
        val static = vessel.optJSONObject("static") ?: JSONObject()
        val position = vessel.optJSONObject("position")
        val lat = position?.let { number(it, "lat") }
        val lon = position?.let { number(it, "lon") }
        val name = registry.optString("name").takeIf { it.isNotBlank() && it != "null" }
            ?: static.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: "Unknown vessel"
        val typeCode = registry.optInt("type", static.optInt("type", -1))
        val type = when (typeCode) {
            30 -> "Fishing"
            in 70..79 -> "Cargo"
            in 60..69 -> "Passenger"
            in 80..89 -> "Tanker"
            else -> if (typeCode >= 0) "Vessel (type $typeCode)" else "Vessel"
        }
        val destination = static.optString("dest").takeIf { it.isNotBlank() && it != "null" }
        val eta = static.optString("eta").takeIf { it.isNotBlank() && it != "null" }
        val positionTime = position?.optString("ts")?.takeIf { it.isNotBlank() && it != "null" }
        val licenseIds = listOfNotNull(position?.optString("license"), static.optString("license"), registry.optString("license"))
            .filter { it.isNotBlank() && it != "null" }
        val data = VesselData(
            name, registry.optString("imo").takeIf { it.isNotBlank() && it != "null" } ?: imo,
            type, lat, lon, position?.let { number(it, "sog") }, destination, eta,
            positionTime, shipImage(name, imo), null, null, reversePlace(lat, lon), resolveAttribution(licenseIds)
        )
        cache[cacheKey] = now to data
        return data
    }

    private fun number(o: JSONObject, key: String): Double? =
        if (o.isNull(key)) null else o.optString(key).toDoubleOrNull()

    @Synchronized
    private fun resolveAttribution(licenseIds: List<String>): String? {
        if (licenseIds.isEmpty()) return null
        val now = System.currentTimeMillis()
        if (sourceAttributions.isEmpty() || now - sourcesFetchedAt > 24L * 60L * 60L * 1000L) {
            runCatching {
                val request = Request.Builder().url("$API/v1/sources")
                    .header("Authorization", "Bearer $activeTokenForSources").header("Accept", "application/json").get().build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val array = JSONObject(response.body?.string().orEmpty()).optJSONArray("sources") ?: JSONArray()
                        val map = mutableMapOf<String, String>()
                        for (i in 0 until array.length()) {
                            val source = array.optJSONObject(i) ?: continue
                            val line = source.optString("attribution")
                            if (line.isNotBlank() && line != "null") map[source.optString("id")] = line
                        }
                        sourceAttributions = map
                        sourcesFetchedAt = now
                    }
                }
            }
        }
        return licenseIds.distinct().mapNotNull { sourceAttributions[it] }.distinct()
            .takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    private fun shipImage(name: String, imo: String): String? = runCatching {
        val queries = listOf("\\"$name\\" ship", "\\"$name\\" vessel", "$imo ship")
        for (query in queries) {
            val url = okhttp3.HttpUrl.Builder().scheme("https").host("commons.wikimedia.org").addPathSegments("w/api.php")
                .addQueryParameter("action", "query").addQueryParameter("generator", "search")
                .addQueryParameter("gsrsearch", query).addQueryParameter("gsrnamespace", "6")
                .addQueryParameter("gsrlimit", "10").addQueryParameter("prop", "imageinfo")
                .addQueryParameter("iiprop", "url").addQueryParameter("iiurlwidth", "1200")
                .addQueryParameter("format", "json").build()
            val req = Request.Builder().url(url)
                .header("User-Agent", "VesselPlotter/1.0 (Android ship tracking app)").header("Accept", "application/json").build()
            val found = client.newCall(req).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val pages = JSONObject(response.body?.string().orEmpty()).optJSONObject("query")?.optJSONObject("pages")
                    ?: return@use null
                val candidates = pages.keys().asSequence().mapNotNull { pages.optJSONObject(it) }.mapNotNull { page ->
                    val title = page.optString("title")
                    val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: return@mapNotNull null
                    val imageUrl = info.optString("thumburl").takeIf { it.startsWith("https://") }
                        ?: info.optString("url").takeIf { it.startsWith("https://") } ?: return@mapNotNull null
                    title to imageUrl
                }.toList()
                val unwanted = listOf("logo", "flag", "map", "icon", "symbol", "diagram", "coat of arms")
                candidates.firstOrNull { (title, _) -> unwanted.none { title.contains(it, ignoreCase = true) } }?.second
                    ?: candidates.firstOrNull()?.second
            }
            if (!found.isNullOrBlank()) return@runCatching found
        }
        null
    }.getOrNull()

    private fun reversePlace(lat: Double?, lon: Double?): String? {
        if (lat == null || lon == null) return null
        return runCatching {
            val url = okhttp3.HttpUrl.Builder().scheme("https").host("nominatim.openstreetmap.org").addPathSegment("reverse")
                .addQueryParameter("format", "jsonv2").addQueryParameter("lat", lat.toString())
                .addQueryParameter("lon", lon.toString()).addQueryParameter("zoom", "5").build()
            val req = Request.Builder().url(url).header("User-Agent", "VesselPlotter/1.0").build()
            client.newCall(req).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val root = JSONObject(response.body?.string().orEmpty())
                val address = root.optJSONObject("address") ?: return@use null
                listOf("island", "sea", "ocean", "state", "country").firstNotNullOfOrNull { key ->
                    address.optString(key).takeIf { it.isNotBlank() && it != "null" }
                } ?: root.optString("name").takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }
}
private fun parseAisTime(value: String): Instant = runCatching { Instant.parse(value) }.getOrElse {
    java.time.LocalDateTime.parse(value, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        .atZone(ZoneId.of("UTC")).toInstant()
}

private fun formatDate(value: String): String = runCatching {
    parseAisTime(value).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd MMM · HH:mm"))
}.getOrDefault(value)

private fun timeAgo(value: String): String = runCatching {
    val mins = Duration.between(parseAisTime(value), Instant.now()).toMinutes().coerceAtLeast(0)
    when {
        mins < 1 -> "just now"
        mins < 60 -> mins.toString() + " minutes ago"
        mins < 1440 -> (mins / 60).toString() + " hours ago"
        else -> (mins / 1440).toString() + " days ago"
    }
}.getOrDefault(value)


private object SecureTokenStore {
    private const val PREFS = "vesselplotter_secure"
    private const val TOKEN_KEY = "pelyr_token"
    private const val KEY_ALIAS = "vesselplotter_pelyr_token_key"

    fun get(context: Context): String? {
        val encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(TOKEN_KEY, null) ?: return null
        return runCatching {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getKey(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
        }.getOrNull()
    }

    fun save(context: Context, token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getKey())
        val bytes = cipher.iv + cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(TOKEN_KEY, Base64.encodeToString(bytes, Base64.NO_WRAP)).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(TOKEN_KEY).apply()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(KEY_ALIAS) } }
    }

    private fun getKey(): java.security.Key {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        store.getKey(KEY_ALIAS, null)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }
}
