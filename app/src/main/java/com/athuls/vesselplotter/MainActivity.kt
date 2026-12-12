package com.athuls.vesselplotter

import android.annotation.SuppressLint
import android.os.Bundle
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
    val imageUrl: String?, val departurePort: String?, val departureTime: String?, val nearby: String?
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
    var endpoint by remember { mutableStateOf(prefs.getString("api_url", "").orEmpty()) }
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
        if (endpoint.isBlank()) {
            error = "Connect the AIS service first. Add your Worker URL in Settings."
            return
        }
        loading = true
        error = null
        scope.launch {
            try {
                data = withContext(Dispatchers.IO) { VesselApi.fetch(endpoint, ship.imo) }
            } catch (e: Exception) {
                error = e.message ?: "Unable to load vessel data."
            } finally { loading = false }
        }
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Sea, secondary = Navy, background = Pale, surface = Color.White)) {
        when {
            showSettings -> SettingsScreen(endpoint, { endpoint = it; prefs.edit().putString("api_url", it.trim().trimEnd('/')).apply() }, { showSettings = false })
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
                LaunchedEffect(selectedImo, endpoint) { refresh() }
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
                        if (!data?.imageUrl.isNullOrBlank()) AsyncImage(model = data?.imageUrl, contentDescription = "Ship photograph", modifier = Modifier.fillMaxSize())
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
                Text(data.name + " is currently located " + place + ". Position reported " + report + ".", color = Navy, fontSize = 14.sp, lineHeight = 21.sp)
                Text("Position data may be delayed depending on AIS receiver coverage.", color = Color.Gray, fontSize = 11.sp)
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
        <style>html,body,#map{height:100%;margin:0;background:#d8e7e8}.leaflet-control-attribution{font-size:9px}</style></head>
        <body><div id="map"></div><script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
        <script>
        const map=L.map('map').setView([@LAT@,@LON@],6);
        L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:18,attribution:'© OpenStreetMap contributors'}).addTo(map);
        const ship=L.divIcon({className:'',html:'<div style="background:#0e6070;border:3px solid white;border-radius:50%;width:18px;height:18px;box-shadow:0 1px 8px #345"></div>',iconSize:[24,24],iconAnchor:[12,12]});
        L.marker([@LAT@,@LON@],{icon:ship}).addTo(map).bindPopup('@SHIP@');
        L.circle([@LAT@,@LON@],{radius:3000,color:'#0e6070',fillOpacity:.08}).addTo(map);
        </script></body></html>
        """.trimIndent().replace("@LAT@", lat.toString()).replace("@LON@", lon.toString()).replace("@SHIP@", shipName.replace("'", ""))
    }
    Card(shape = RoundedCornerShape(18.dp)) {
        AndroidView(factory = { ctx -> WebView(ctx).apply {
            webViewClient = WebViewClient()
            settings.javaScriptEnabled = true
            loadDataWithBaseURL("https://www.openstreetmap.org", html, "text/html", "UTF-8", null)
        } }, update = { it.loadDataWithBaseURL("https://www.openstreetmap.org", html, "text/html", "UTF-8", null) },
            modifier = Modifier.fillMaxWidth().height(250.dp))
    }
}

@Composable
private fun SettingsScreen(endpoint: String, onEndpoint: (String) -> Unit, onBack: () -> Unit) {
    var value by remember(endpoint) { mutableStateOf(endpoint) }
    Column(Modifier.fillMaxSize().background(Pale).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back") }
            Text("Settings", fontSize = 23.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(20.dp))
        Text("AIS service connection", fontWeight = FontWeight.Bold)
        Text("Paste your deployed VesselPlotter Worker URL. The AIS provider key stays on the server.", color = Color.Gray, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(value, { value = it }, label = { Text("Worker URL") }, placeholder = { Text("https://your-worker.workers.dev") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Spacer(Modifier.height(12.dp))
        Button(onClick = { onEndpoint(value.trim().trimEnd('/')); onBack() }, modifier = Modifier.fillMaxWidth()) { Text("Save connection") }
    }
}

private object VesselApi {
    private val client = OkHttpClient.Builder().callTimeout(java.time.Duration.ofSeconds(25)).build()
    fun fetch(base: String, imo: String): VesselData {
        val request = Request.Builder().url(base.trimEnd('/') + "/vessel/" + imo).get().build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException("AIS service returned HTTP " + response.code + ": " + body.take(180))
            val root = JSONObject(body)
            val v = root.getJSONObject("vessel")
            val departure = root.optJSONObject("departure")
            return VesselData(
                name = v.optString("name", "Unknown vessel"), imo = v.optString("imo", imo),
                category = v.optString("category", "Vessel"),
                lat = if (v.isNull("lat")) null else v.optDouble("lat"),
                lon = if (v.isNull("lon")) null else v.optDouble("lon"),
                speed = if (v.isNull("sog")) null else v.optDouble("sog"),
                destination = v.optString("destination").takeIf { it.isNotBlank() && it != "null" },
                eta = v.optString("eta").takeIf { it.isNotBlank() && it != "null" },
                positionTs = v.optString("positionTs").takeIf { it.isNotBlank() && it != "null" },
                imageUrl = root.optString("imageUrl").takeIf { it.startsWith("https://") },
                departurePort = departure?.optString("portName")?.takeIf { it.isNotBlank() },
                departureTime = departure?.optString("departedAt")?.takeIf { it.isNotBlank() && it != "null" },
                nearby = root.optString("nearby").takeIf { it.isNotBlank() && it != "null" }
            )
        }
    }
}

private fun formatDate(value: String): String = runCatching {
    Instant.parse(value).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd MMM · HH:mm"))
}.getOrDefault(value)

private fun timeAgo(value: String): String = runCatching {
    val mins = Duration.between(Instant.parse(value), Instant.now()).toMinutes().coerceAtLeast(0)
    when {
        mins < 1 -> "just now"
        mins < 60 -> mins.toString() + " minutes ago"
        mins < 1440 -> (mins / 60).toString() + " hours ago"
        else -> (mins / 1440).toString() + " days ago"
    }
}.getOrDefault(value)
