package com.tur4no.bluetoothradar

import android.Manifest
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.annotation.SuppressLint
import android.appwidget.AppWidgetManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.widget.Toast
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.draw.alpha
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
import android.content.SharedPreferences
import android.graphics.Typeface
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.VibrationEffect
import android.os.Vibrator
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothProfile
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import androidx.compose.runtime.State
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Media exponencial según el tiempo: las lecturas espaciadas (búsqueda clásica) pesan más, para no arrastrar un valor viejo. */
private fun smoothRssi(old: Seen?, rssi: Int, now: Long): Float {
    if (old == null || old.rssi <= NO_SIGNAL) return rssi.toFloat()
    val w = maxOf(0.4f, 1f - exp(-(now - old.last) / 3000f))
    // Un salto brusco suele ser un rebote: se recorta. Si la señal de verdad cambió, las lecturas siguientes lo confirman.
    return old.rssi + (rssi - old.rssi).coerceIn(-12f, 12f) * w
}

/** Dispositivo visto en el escaneo. [rssi] está suavizado (media exponencial). */
data class Seen(val address: String, val name: String?, val rssi: Float, val last: Long, val connectable: Boolean = false)

internal const val NO_SIGNAL = -127f // conectado del que todavía no hay ninguna lectura
private const val LOST_MS = 5_000L // sin lecturas durante este tiempo: el medidor muestra el spinner y sigue buscando
private const val SEARCH_MS = 12_000L // duración de una búsqueda manual

/** Estilo visual de la app: A Radar, B Claro, C Cálido, D Terminal, E Pop, F Cristal. */
class UiStyle(
    val id: String, val label: String, val note: String,
    val bg: Color, val card: Color, val fg: Color, val muted: Color,
    val accent: Color, val onAccent: Color, val border: Color, val radius: Dp, val dark: Boolean,
)

private val STYLES = listOf(
    UiStyle("a", "Radar", "Negro y técnico, con radar", Color(0xFF000000), Color(0xFF141414), Color(0xFFF8FAFC), Color(0xFFA1A1AA), Color(0xFF22C55E), Color(0xFF04130A), Color(0xFF2A2A2A), 14.dp, true),
    UiStyle("b", "Claro", "Limpio, con medidor de arco", Color(0xFFF0F9FF), Color(0xFFFFFFFF), Color(0xFF0F172A), Color(0xFF475569), Color(0xFF0369A1), Color(0xFFFFFFFF), Color(0xFFBAE6FD), 20.dp, false),
    UiStyle("c", "Cálido", "Frío, tibio, caliente", Color(0xFFFFF7ED), Color(0xFFFFFFFF), Color(0xFF1C1917), Color(0xFF57534E), Color(0xFFC2410C), Color(0xFFFFFFFF), Color(0xFFFED7AA), 24.dp, false),
    UiStyle("d", "Terminal", "Ámbar sobre negro, barra LED", Color(0xFF120C05), Color(0xFF1E1409), Color(0xFFFFE2A0), Color(0xFFA9884A), Color(0xFFFFB000), Color(0xFF120C05), Color(0xFF3B2A10), 2.dp, true),
    UiStyle("e", "Pop", "Amarillo y bordes gruesos", Color(0xFFFFD60A), Color(0xFFFFFFFF), Color(0xFF111111), Color(0xFF3F3F46), Color(0xFF2457FF), Color(0xFFFFFFFF), Color(0xFF111111), 8.dp, false),
    UiStyle("f", "Cristal", "Aurora con orbe luminoso", Color(0xFF071A2B), Color(0x1FFFFFFF), Color(0xFFF1F8FF), Color(0xFFA5BDD3), Color(0xFF2DD4BF), Color(0xFF04222E), Color(0x38FFFFFF), 22.dp, true),
).sortedBy { it.bg.luminance() } // el carrusel va del fondo más oscuro al más claro

/** Guarda la última ubicación conocida para que el widget pueda pedir el clima en segundo plano. */
@SuppressLint("MissingPermission") // se llama solo con los permisos concedidos
private fun saveLocation(ctx: Context, onStored: (Float, Float) -> Unit = { _, _ -> }) {
    if (ctx.getSharedPreferences("loc", 0).getBoolean("manual", false)) return // hay una ciudad escrita en Ajustes
    val lm = ctx.getSystemService(LocationManager::class.java)
    fun store(loc: Location) {
        ctx.getSharedPreferences("loc", 0).edit()
            .putFloat("lat", loc.latitude.toFloat()).putFloat("lon", loc.longitude.toFloat()).apply()
        Widgets.refresh(ctx)
        onStored(loc.latitude.toFloat(), loc.longitude.toFloat())
    }
    val providers = lm.getProviders(true)
    val last = providers.mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
    if (last != null) store(last)
    // Sin lectura reciente (teléfono recién iniciado): se pide una nueva.
    else if (Build.VERSION.SDK_INT >= 30)
        providers.firstOrNull { it != LocationManager.PASSIVE_PROVIDER }
            ?.let { lm.getCurrentLocation(it, null, ctx.mainExecutor) { loc -> loc?.let(::store) } }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { App() }
    }
}

private fun neededPermissions() =
    if (Build.VERSION.SDK_INT >= 31)
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_FINE_LOCATION)
    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

private const val BG = Manifest.permission.ACCESS_BACKGROUND_LOCATION


// ---------- Utilidades de señal ----------
private fun level(r: Float) = when { r > -55 -> 4; r > -70 -> 3; r > -82 -> 2; else -> 1 }
private fun fraction(r: Float) = ((r + 95f) / 50f).coerceIn(0f, 1f)
private fun normDeg(a: Float) = ((a % 360f) + 540f) % 360f - 180f
private fun dirText(d: Float?) = when {
    d == null -> "Gira despacio para ubicarlo"
    kotlin.math.abs(d) < 15 -> "Justo al frente"
    kotlin.math.abs(d) > 135 -> "Está detrás"
    d > 0 -> "Gira a la derecha"
    else -> "Gira a la izquierda"
}

/** Flecha que apunta hacia el equipo (d grados, 0 = arriba); atenuada mientras no hay rumbo. */
@Composable
private fun ArrowIcon(d: Float?, size: Dp, fill: Color, stroke: Color? = null) = Canvas(Modifier.size(size).alpha(if (d == null) 0.35f else 1f)) {
    rotate(d ?: 0f, center) {
        val s = this.size.minDimension
        val p = Path().apply { moveTo(s * .5f, s * .08f); lineTo(s * .86f, s * .82f); lineTo(s * .5f, s * .64f); lineTo(s * .14f, s * .82f); close() }
        drawPath(p, fill)
        if (stroke != null) drawPath(p, stroke, style = Stroke(s * .07f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

private fun words(r: Float) = listOf("Muy lejos", "Lejos", "Cerca", "Muy cerca")[level(r) - 1]
private fun temp(r: Float) = listOf("Helado", "Frío", "Tibio", "Caliente")[level(r) - 1]
private fun tempColor(r: Float) = when (level(r)) { 4 -> Color(0xFFC2410C); 3 -> Color(0xFFB45309); else -> Color(0xFF0F766E) }

// ---------- Iconos dibujados (sin emoji) ----------
@Composable
private fun GearIcon(color: Color) = Canvas(Modifier.size(24.dp)) {
    val r = size.minDimension / 2
    drawCircle(color, r * 0.55f, center, style = Stroke(r * 0.34f))
    repeat(8) { i ->
        rotate(i * 45f, center) {
            drawLine(color, Offset(center.x, center.y - r * 0.75f), Offset(center.x, center.y - r * 0.93f), r * 0.3f, StrokeCap.Butt)
        }
    }
}

@Composable
private fun BackIcon(color: Color) = Canvas(Modifier.size(24.dp)) {
    val w = 2.5.dp.toPx()
    drawLine(color, Offset(size.width * 0.65f, size.height * 0.2f), Offset(size.width * 0.3f, size.height * 0.5f), w, StrokeCap.Round)
    drawLine(color, Offset(size.width * 0.3f, size.height * 0.5f), Offset(size.width * 0.65f, size.height * 0.8f), w, StrokeCap.Round)
}

@Composable
private fun StarIcon(color: Color, filled: Boolean) = Canvas(Modifier.size(24.dp)) {
    val r = size.minDimension / 2
    val path = Path()
    for (i in 0 until 10) { // 5 puntas: radios alternos
        val a = Math.toRadians(-90.0 + i * 36.0)
        val rr = if (i % 2 == 0) r else r * 0.42f
        val p = Offset(center.x + (rr * cos(a)).toFloat(), center.y + (rr * sin(a)).toFloat())
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    path.close()
    if (filled) drawPath(path, color) else drawPath(path, color, style = Stroke(2.dp.toPx()))
}

@Composable
private fun IconButton(desc: String, onClick: () -> Unit, content: @Composable () -> Unit) =
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick).semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) { content() }

@Composable
private fun SignalBars(st: UiStyle, rssi: Float) = Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
    for (i in 1..4) Box(Modifier.width(4.dp).height((4 + i * 4).dp).clip(RoundedCornerShape(1.dp)).background(if (i <= level(rssi)) st.accent else st.border))
}

@Composable
private fun TopBar(st: UiStyle, title: String, onBack: (() -> Unit)?, onSettings: (() -> Unit)?, sub: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton("Volver", onBack) { BackIcon(st.fg) }
        Column(Modifier.weight(1f).padding(start = if (onBack == null) 4.dp else 0.dp)) {
            Text(title, color = st.fg, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            if (sub != null) Text(sub, color = st.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        if (onSettings != null) IconButton("Ajustes", onSettings) { GearIcon(st.fg) }
    }
}

@Composable
private fun FilledButton(st: UiStyle, text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    Box(
        modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(st.radius)).background(st.accent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = st.onAccent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }

// ---------- Raíz ----------
@Composable
fun App() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("ui", 0) }
    var styleId by remember { mutableStateOf(prefs.getString("style", "a")!!) }
    val st = STYLES.first { it.id == styleId }
    var fontIdx by remember { mutableIntStateOf(prefs.getInt("font", 0).coerceIn(0, FONT_FAMILIES.lastIndex)) }
    var settings by remember { mutableStateOf(false) }

    val view = LocalView.current
    SideEffect { // iconos de la barra de estado legibles sobre el fondo del estilo
        WindowInsetsControllerCompat((view.context as ComponentActivity).window, view).isAppearanceLightStatusBars = !st.dark
    }

    fun granted() = neededPermissions().all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    var ok by remember { mutableStateOf(granted()) }
    var seen by remember { mutableStateOf(prefs.getBoolean("welcome", false)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { ok = granted() }
    val scope = rememberCoroutineScope()
    var unnamed by remember { mutableStateOf<Pair<Float, Float>?>(null) } // posición sin nombre: se pide al usuario
    LaunchedEffect(ok) {
        if (ok) saveLocation(ctx) { lat, lon ->
            scope.launch {
                val geo = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { geocode(ctx, lat, lon) }
                if (geo != null && geo.first == null && typedPlace(ctx.getSharedPreferences("loc", 0), lat, lon) == null) unnamed = lat to lon
            }
        }
    }
    unnamed?.let { (lat, lon) ->
        CityDialog(st, { unnamed = null }) { name ->
            ctx.getSharedPreferences("loc", 0).edit().putString("typed", name).putFloat("typedLat", lat).putFloat("typedLon", lon).apply()
            Widgets.refresh(ctx)
            unnamed = null
        }
    }

    BackHandler(settings) { settings = false }
    // la campanita del widget abre la app con "perms" si falta el permiso de notificaciones
    var perms by remember { mutableStateOf((ctx as? android.app.Activity)?.intent?.getBooleanExtra("perms", false) == true) } // Permisos abierto desde Ajustes: al salir se vuelve ahí
    BackHandler(perms) { perms = false }
    val settingsScroll = androidx.compose.foundation.lazy.rememberLazyListState()
    ProvideTextStyle(TextStyle(fontFamily = FONTS[fontIdx])) {
    Column(Modifier.fillMaxSize().background(st.bg).safeDrawingPadding().padding(16.dp)) {
        when {
            !ok || !seen || perms -> Welcome(st, ok, { ask.launch(neededPermissions()) }, { ok = granted() }, if (perms) ({ perms = false }) else null) {
                perms = false; seen = true; prefs.edit().putBoolean("welcome", true).apply()
            }
            settings -> Settings(
                st, styleId, { styleId = it; prefs.edit().putString("style", it).apply() },
                fontIdx, { fontIdx = it; prefs.edit().putInt("font", it).apply() },
                { perms = true }, settingsScroll,
            ) { settings = false }
            else -> Tracker(st) { settings = true }
        }
    }
    }
}

/** Aparece solo cuando Android no da el nombre del lugar. Lo escrito queda en el teléfono. */
@Composable
private fun CityDialog(st: UiStyle, onClose: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    fun save() { if (name.isNotBlank()) onSave(name.trim()) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        containerColor = st.bg,
        title = { Text("¿En qué ciudad estás?", color = st.fg) },
        text = {
            BasicTextField(
                name, { name = it }, singleLine = true, textStyle = TextStyle(color = st.fg, fontSize = 16.sp), cursorBrush = SolidColor(st.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth().border(1.dp, st.border, RoundedCornerShape(st.radius)).padding(14.dp).semantics { contentDescription = "Nombre de la ciudad" },
            )
        },
        confirmButton = { FilledButton(st, "Guardar", ::save) },
        dismissButton = {
            Box(Modifier.heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClose).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Text("Ahora no", color = st.fg, fontSize = 16.sp)
            }
        },
    )
}

/** Sin restricciones de batería: con el ahorro activado Android corta internet a la app cerrada. */
private fun unrestricted(ctx: Context) = ctx.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)

/** Primera apertura (y desde Ajustes > Permisos): dice qué accesos hacen falta y deja darlos antes de entrar. */
@Composable
private fun Welcome(st: UiStyle, ok: Boolean, askMain: () -> Unit, onResume: () -> Unit, onBack: (() -> Unit)?, onEnter: () -> Unit) {
    val ctx = LocalContext.current
    var bg by remember { mutableStateOf(bgLocation(ctx)) }
    var net by remember { mutableStateOf(unrestricted(ctx)) }
    var notif by remember { mutableStateOf(notificationsOn(ctx)) }
    var denied by remember { mutableStateOf(false) }
    val askBg = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { bg = bgLocation(ctx) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) { // al volver de los ajustes del sistema se vuelve a mirar
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) {
            bg = bgLocation(ctx); unrestricted(ctx).let { if (it && !net) Widgets.refresh(ctx); net = it }; notif = notificationsOn(ctx); renderAll(ctx); onResume()
        } }
        owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
    }
    fun appSettings() = android.net.Uri.parse("package:${ctx.packageName}")
    var licenses by remember { mutableStateOf(false) }
    if (licenses) { Licenses(st) { licenses = false }; return }
    TopBar(st, "Permisos", onBack, null)
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Access(st, "Bluetooth y ubicación", "Buscar dispositivos cercanos y mostrar el clima.", ok) { denied = true; askMain() }
            if (!ok && denied) Text(
                "Si no aparece el pedido, toca aquí para abrir los ajustes de la app.", color = st.accent, fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth().clickable { ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appSettings())) }.padding(vertical = 12.dp),
            )
            Divider(st)
            Access(st, "Ubicación en segundo plano", "Opcional. Para que el widget se ubique solo y para usar el Bluetooth desde él.", bg, enabled = ok) {
                if (Build.VERSION.SDK_INT >= 29) askBg.launch(BG)
            }
            Divider(st)
            Access(st, "Datos en segundo plano", "Opcional. Para que el ahorro de batería no frene el clima del widget.", net) {
                ctx.startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, appSettings()))
            }
            Divider(st)
            Access(st, "Notificaciones", "Opcional. Para avisarte cuando un dispositivo se desconecta.", notif) {
                ctx.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName))
            }
            Spacer(Modifier.height(24.dp))
            if (ok) FilledButton(st, "Entrar", onEnter, Modifier.fillMaxWidth())
            Text(
                "Licencias", color = st.muted, fontSize = 14.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { licenses = true }.padding(vertical = 16.dp),
            )
        }
    }
}

@Composable
private fun Access(st: UiStyle, title: String, why: String, granted: Boolean, enabled: Boolean = true, onAllow: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = st.fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(why, color = st.muted, fontSize = 13.sp)
        }
        if (granted) Text("Listo", color = st.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        else FilledButton(st, "Permitir", onAllow, Modifier.alpha(if (enabled) 1f else 0.4f), enabled)
    }

/** Textos de las licencias de las fuentes incluidas (assets/licenses). */
@Composable
private fun Licenses(st: UiStyle, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val fonts = remember {
        listOf(
            "lato" to "Lato", "ptserif" to "PT Serif", "barlowcondensed" to "Barlow Condensed", "ibmplexmono" to "IBM Plex Mono",
            "archivoblack" to "Archivo Black", "pacifico" to "Pacifico", "patrickhand" to "Patrick Hand", "specialelite" to "Special Elite",
        ).map { (file, name) -> name to ctx.assets.open("licenses/$file.txt").bufferedReader().use { it.readText() } }
    }
    BackHandler(onBack = onBack)
    TopBar(st, "Licencias", onBack, null)
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
        items(fonts.size) { i ->
            val (name, text) = fonts[i]
            Text(name, color = st.fg, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
            Text(text, color = st.muted, fontSize = 12.sp)
        }
    }
}

// ---------- Ajustes ----------
/** Vista previa de cada widget: nombre, clase, color base (opaco), cuánto de la transparencia elegida recibe, y colores del texto. */
private class WidgetPreview(val name: String, val cls: Class<*>, val base: Color, val glass: Float, val time: Color, val sw: Color, val edge: Color, val sub: Color = time, val radius: Int = 18, val rings: Boolean = false, val warm: Boolean = false, val art: Int? = null)

private val PREVIEWS = listOf(
    WidgetPreview("Radar", WidgetA::class.java, Color(0xFF062A1E), 1f, Color(0xFFD1FAE5), Color(0xFF34D399), Color(0x6634D399), Color(0xFF6EE7B7), 14, true),
    WidgetPreview("Mínimo", WidgetE::class.java, Color.Transparent, 0f, Color.White, Color(0xFF4ADE80), Color.Transparent),
    WidgetPreview("Ondas", WidgetF::class.java, Color.Transparent, 1.6f, Color.White, Color(0xFF7DD3FC), Color.Transparent, Color(0xFFE6EEF8), 26, art = R.drawable.widget_bg_f),
    WidgetPreview("Cristal", WidgetD::class.java, Color.Transparent, 1.6f, Color.White, Color(0xFF7DD3FC), Color.Transparent, Color(0xFFE6EEF8), 26, art = R.drawable.widget_bg_d),
    WidgetPreview("Color", WidgetC::class.java, Color(0xFFFED7AA), 1f, Color(0xFF1C1917), Color(0xFF0F766E), Color.Transparent, warm = true),
)

// 0 = la del sistema; el resto son archivos incluidos (res/font), así se ven igual en cualquier teléfono aunque tenga otra letra de sistema.
private val FONTS by lazy {
    val res = intArrayOf(0, R.font.f1_ligera, R.font.f2_serifa, R.font.f3_condensada, R.font.f4_mono, R.font.f5_gruesa, R.font.f6_cursiva, R.font.f7_informal, R.font.f8_maquina)
    res.map { if (it == 0) FontFamily.Default else FontFamily(androidx.compose.ui.text.font.Font(it)) }
}

/** Contenedor de un tema de Ajustes: un título pequeño fuera y todo lo del tema dentro de una sola tarjeta. */
@Composable
private fun Group(st: UiStyle, title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title.uppercase(), color = st.muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp))
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp), content = content) // sin tarjeta: Aplicación y Widgets van en el mismo panel, separados por una línea
}

@Composable
private fun Heading(st: UiStyle, text: String) =
    Text(text, color = st.fg, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))

@Composable
private fun Divider(st: UiStyle) = Box(Modifier.fillMaxWidth().height(1.dp).background(st.border))

@Composable
private fun Dots(st: UiStyle, count: Int, current: Int) =
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until count) Box(
            Modifier.padding(3.dp).height(8.dp).width(if (i == current) 20.dp else 8.dp)
                .clip(CircleShape).background(if (i == current) st.accent else st.border)
        )
    }

@Composable
private fun Caption(st: UiStyle, text: String) =
    Text(text, color = st.fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))

/** Carrusel de estilos: el que queda centrado es el que se aplica, sin botón. */
@Composable
private fun StyleCarousel(st: UiStyle, onStyle: (String) -> Unit) {
    val pager = rememberPagerState(initialPage = STYLES.indexOfFirst { it.id == st.id }) { STYLES.size }
    val scope = rememberCoroutineScope()
    val apply by rememberUpdatedState(onStyle)
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { apply(STYLES[it].id) } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        HorizontalPager(pager, contentPadding = PaddingValues(horizontal = (maxWidth - 124.dp) / 2), pageSize = PageSize.Fixed(124.dp), pageSpacing = 12.dp) { i ->
            val s = STYLES[i]
            val on = pager.currentPage == i
            val shape = RoundedCornerShape(16.dp)
            Column(
                Modifier.size(124.dp, 132.dp).alpha(if (on) 1f else 0.5f).clip(shape).background(s.bg)
                    .border(2.dp, if (on) st.accent else Color.Transparent, shape)
                    .clickable(role = Role.RadioButton) { scope.launch { pager.animateScrollToPage(i) } }.padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    repeat(2) {
                        Box(Modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(7.dp)).background(s.card).border(1.dp, s.border, RoundedCornerShape(7.dp)))
                        Spacer(Modifier.height(6.dp))
                    }
                    Box(Modifier.fillMaxWidth(0.6f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(s.accent))
                }
                Text(s.label, color = s.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    Dots(st, STYLES.size, pager.currentPage)
    Caption(st, STYLES[pager.currentPage].label)
}

/** Fuentes en una tira de muestras: cada una enseña "Aa" con su propia letra; la elegida se marca con el color del tema. */
@Composable
private fun FontPicker(st: UiStyle, index: Int, onPick: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("Fuente", color = st.fg, fontSize = 16.sp)
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FONT_NAMES.forEachIndexed { i, name ->
                val on = i == index
                val shape = RoundedCornerShape(14.dp)
                Column(
                    Modifier.size(84.dp, 80.dp).clip(shape).background(if (on) st.accent.copy(alpha = .16f) else st.bg)
                        .border(if (on) 2.dp else 1.dp, if (on) st.accent else st.border, shape)
                        .selectable(on, role = Role.RadioButton) { onPick(i) }
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Aa", color = if (on) st.accent else st.fg, fontSize = 28.sp, fontFamily = FONTS[i], maxLines = 1)
                    Text(name, color = if (on) st.accent else st.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun LabeledRow(st: UiStyle, label: String, content: @Composable () -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = st.fg, fontSize = 16.sp, modifier = Modifier.weight(1f))
        content()
    }

/** Interruptor de Ajustes que guarda su valor en [sp] bajo [key]. */
@Composable
private fun PrefSwitch(st: UiStyle, sp: SharedPreferences, label: String, key: String, def: Boolean, onChange: () -> Unit = {}) {
    var on by remember { mutableStateOf(sp.getBoolean(key, def)) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(on, role = Role.Switch) { on = it; sp.edit().putBoolean(key, it).apply(); onChange() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = st.fg, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Knob(st, on)
    }
}

/** Vista de un widget dentro del carrusel; el fondo y la letra siguen a los ajustes de abajo. */
@Composable
private fun WidgetCard(p: WidgetPreview, on: Boolean, alpha: Int, font: Int, warm: Int, alt: Boolean) {
    val shape = RoundedCornerShape(p.radius.dp)
    Box(
        Modifier.size(230.dp, 128.dp).alpha(if (on) 1f else 0.6f).clip(shape)
            .background(p.base.copy(alpha = alpha / 100f * p.glass)).border(1.dp, p.edge, shape)
            .drawBehind { // anillos de radar
                if (p.rings) listOf(32.dp, 55.dp, 85.dp).forEach { drawCircle(p.sw.copy(alpha = 0.18f), it.toPx(), style = Stroke(1.dp.toPx())) }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (p.warm) { val bmp = remember(warm) { warmBitmap(warm).asImageBitmap() }; Image(bmp, null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds, alpha = alpha / 100f) }
        p.art?.let { Image(painterResource(if (alt && p.cls == WidgetD::class.java) R.drawable.widget_bg_d2 else it), null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds, alpha = (alpha / 100f * p.glass).coerceAtMost(1f)) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("5:54", color = p.time, fontSize = 40.sp, fontWeight = FontWeight.Bold, fontFamily = FONTS[font])
            Text("miércoles 9 de diciembre", color = p.sub, fontSize = 13.sp, fontFamily = FONTS[font])
            Spacer(Modifier.height(6.dp))
            // Esquinas inferiores del widget: Bluetooth (círculo de color) a la izquierda, lista (tres rayas) a la derecha.
            Row(Modifier.width(170.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(16.dp).clip(CircleShape).background(p.sw))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(3) { Box(Modifier.size(18.dp, 3.dp).clip(RoundedCornerShape(2.dp)).background(p.time)) }
                }
            }
        }
    }
}

/** Carrusel de widgets: el botón añade el que queda al centro. */
@Composable
private fun WidgetCarousel(st: UiStyle, alpha: Int, font: Int, warm: Int, alt: Boolean, onAlt: () -> Unit, onWarm: (Int) -> Unit, onWarmDone: () -> Unit, onAdd: (Class<*>) -> Unit) {
    val pager = rememberPagerState { PREVIEWS.size }
    // Fondo de pantalla de ejemplo detrás: así se nota la transparencia.
    val wallpaper = Brush.linearGradient(listOf(Color(0xFF4F7CAC), Color(0xFF14121F)))
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(wallpaper).padding(vertical = 10.dp)) {
        HorizontalPager(pager, contentPadding = PaddingValues(horizontal = (maxWidth - 230.dp) / 2), pageSize = PageSize.Fixed(230.dp), pageSpacing = 12.dp) {
            WidgetCard(PREVIEWS[it], pager.currentPage == it, alpha, font, warm, alt)
        }
    }
    Dots(st, PREVIEWS.size, pager.currentPage)
    val cur = PREVIEWS[pager.currentPage]
    Caption(st, if (cur.cls == WidgetD::class.java) "Cristal · " + (if (alt) "Facetas" else "Reflejo") else cur.name)
    FilledButton(st, "Añadir al inicio", { onAdd(PREVIEWS[pager.currentPage].cls) }, Modifier.fillMaxWidth())
    if (cur.cls == WidgetD::class.java) Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(alt, role = Role.Switch) { onAlt() }, verticalAlignment = Alignment.CenterVertically) {
        Text("Diseño alternativo", color = st.fg, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Knob(st, alt)
    }
    if (cur.warm) {
        Text("Color de fondo", color = st.fg, fontSize = 16.sp, modifier = Modifier.padding(top = 10.dp))
        Slider(
            warm.toFloat(), { onWarm(it.roundToInt()) }, valueRange = 0f..360f, onValueChangeFinished = onWarmDone,
            colors = SliderDefaults.colors(thumbColor = Color(warmColor(warm)), activeTrackColor = Color(warmColor(warm)), inactiveTrackColor = st.border),
        )
    }
}

@Composable
private fun Settings(st: UiStyle, current: String, onStyle: (String) -> Unit, font: Int, onFont: (Int) -> Unit, onPermissions: () -> Unit, scroll: androidx.compose.foundation.lazy.LazyListState, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val mgr = AppWidgetManager.getInstance(ctx)
    val search = remember { searchPrefs(ctx) }
    val wprefs = remember { ctx.getSharedPreferences("widget", 0) }
    var alpha by remember { mutableIntStateOf(widgetAlpha(ctx)) }
    var alt by remember { mutableStateOf(glassAlt(ctx)) }
    var warm by remember { mutableIntStateOf(warmHue(ctx)) }
    var wfont by remember { mutableIntStateOf(widgetFont(ctx)) }
    val loc = remember { ctx.getSharedPreferences("loc", 0) }
    val scope = rememberCoroutineScope()
    var city by remember { mutableStateOf(loc.getString("city", "") ?: "") }
    var cityMsg by remember { mutableStateOf(if (loc.getBoolean("manual", false)) "Clima de ${loc.getString("place", "")}" else "Se usa la ubicación del teléfono") }
    var btAcc by remember { mutableStateOf(wprefs.getBoolean("bt_access", true)) }
    var bgOk by remember { mutableStateOf(bgLocation(ctx)) }
    fun fine() = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    var fineOk by remember { mutableStateOf(fine()) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) { // al volver de la pantalla de permisos del sistema se vuelve a mirar
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) {
            val now = bgLocation(ctx)
            // permiso concedido desde la pantalla del sistema (Android 11+): se enciende la opción y se repinta el widget
            if (now && !bgOk) { btAcc = true; wprefs.edit().putBoolean("bt_access", true).apply() }
            bgOk = now; fineOk = fine(); renderAll(ctx)
            // con permiso de ubicación manda el GPS: se descarta la ciudad escrita
            if (fineOk && loc.getBoolean("manual", false)) { city = ""; scope.launch { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { setManualCity(ctx, "") }; saveLocation(ctx) } }
        } }
        owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val askBg = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { bgOk = bgLocation(ctx); if (bgOk) { btAcc = true; wprefs.edit().putBoolean("bt_access", true).apply(); renderAll(ctx) } }
    fun saveCity() { scope.launch { cityMsg = "Buscando…"; cityMsg = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { setManualCity(ctx, city.trim()) }
        if (city.isBlank() && ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) saveLocation(ctx) } }
    TopBar(st, "Ajustes", onBack, null)
    LazyColumn(Modifier.fillMaxWidth(), scroll, contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Group(st, "Aplicación") {
                Heading(st, "Apariencia")
                StyleCarousel(st, onStyle)
                FontPicker(st, font, onFont)
                Divider(st)
                Heading(st, "Búsqueda")
                PrefSwitch(st, search, "Ocultar sin nombre", "hide", false)
                PrefSwitch(st, search, "Vibrar al acercarte", "vibrate", false)
                PrefSwitch(st, search, "Sonido al acercarte", "sound", false)
            }
        }
        item { Spacer(Modifier.height(20.dp)); Divider(st) }
        item {
            Group(st, "Widgets") {
                Spacer(Modifier.height(6.dp))
                if (!mgr.isRequestPinAppWidgetSupported)
                    Text("Tu pantalla de inicio no permite añadir widgets desde aquí. Mantén pulsado el inicio y elígelos de la lista.", color = st.fg, fontSize = 14.sp)
                else WidgetCarousel(st, alpha, wfont, warm, alt, { alt = !alt; wprefs.edit().putBoolean("glass_alt", alt).apply(); renderAll(ctx) }, { warm = it }, { wprefs.edit().putInt("warm", warm).apply(); renderAll(ctx) }) { cls -> mgr.requestPinAppWidget(ComponentName(ctx, cls), null, null) }
                Spacer(Modifier.height(10.dp))
                Divider(st)
                Divider(st)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Transparencia", color = st.fg, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Text("$alpha %", color = st.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    alpha.toFloat(), { alpha = it.roundToInt() },
                    valueRange = 30f..100f,
                    onValueChangeFinished = { wprefs.edit().putInt("alpha", alpha).apply(); renderAll(ctx) },
                    colors = SliderDefaults.colors(thumbColor = st.accent, activeTrackColor = st.accent, inactiveTrackColor = st.border),
                )
                Divider(st)
                FontPicker(st, wfont) { wfont = it; wprefs.edit().putInt("font", it).apply(); renderAll(ctx) }
                Divider(st)
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(btAcc && bgOk, role = Role.Switch) {
                    if (!bgOk) askBg.launch(BG) // sin el permiso, tocar pide la ubicación "todo el tiempo"
                    else { btAcc = !btAcc; wprefs.edit().putBoolean("bt_access", btAcc).apply(); renderAll(ctx) }
                }, verticalAlignment = Alignment.CenterVertically) {
                    Text("Acceso a Bluetooth", color = st.fg, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Knob(st, btAcc && bgOk)
                }
                if (!bgOk) Text("Requiere permisos especiales: ubicación, permitir todo el tiempo.", color = st.muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
                Divider(st)
                if (btAcc && bgOk) {
                    PrefSwitch(st, wprefs, "Emparejamiento experimental", "pair_exp", true) { renderAll(ctx) }
                    var bells by remember { mutableStateOf(bellsOn(ctx)) }
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(bells, role = Role.Switch) {
                        bells = it; setBellsOn(ctx, it); renderAll(ctx)
                        if (it) { alertChannel(ctx); if (!notificationsOn(ctx)) onPermissions() }
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Text("Aviso de desconexión", color = st.fg, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        Knob(st, bells)
                    }
                    if (bells) Text("Toca la campanita de cada equipo en la lista del widget. Las notificaciones deben estar permitidas.", color = st.muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
                }
                if (!fineOk) { // solo sin permiso de ubicación hace falta escribir la ciudad
                    Text("Ubicación clima", color = st.fg, fontSize = 16.sp, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
                    BasicTextField(
                        city, { city = it }, singleLine = true, textStyle = TextStyle(color = st.fg, fontSize = 16.sp), cursorBrush = SolidColor(st.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { saveCity() }),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner -> Box(Modifier.fillMaxWidth().border(1.dp, st.border, RoundedCornerShape(10.dp)).padding(12.dp)) {
                            if (city.isEmpty()) Text("Dejar vacío para usar tu ubicación", color = st.muted, fontSize = 16.sp)
                            inner()
                        } },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Divider(st)
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onPermissions), verticalAlignment = Alignment.CenterVertically) {
                    Text("Permisos", color = st.fg, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Text("›", color = st.muted, fontSize = 22.sp)
                }
            }
        }
    }
}

private fun searchPrefs(ctx: Context) = ctx.getSharedPreferences("search", 0)

// ---------- Escaneo ----------
@SuppressLint("MissingPermission") // los permisos se comprueban en App() antes de llegar aquí
@Composable
private fun Tracker(st: UiStyle, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val adapter = remember { (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter }
    val devices = remember { mutableStateMapOf<String, Seen>() }
    var selected by remember { mutableStateOf<String?>(null) }
    // Ajustes de búsqueda: se leen al abrir esta pantalla (Ajustes la cierra mientras se cambian).
    val sp = remember { searchPrefs(ctx) }
    val hide = remember { sp.getBoolean("hide", false) }
    val vibrate = remember { sp.getBoolean("vibrate", false) }
    val sound = remember { sp.getBoolean("sound", false) }
    var favs by remember { mutableStateOf(sp.getStringSet("favs", emptySet())!!.toSet()) }
    fun toggleFav(address: String) {
        favs = if (address in favs) favs - address else favs + address
        sp.edit().putStringSet("favs", favs).apply()
    }

    var btOn by remember { mutableStateOf(adapter?.isEnabled == true) }
    var searching by remember { mutableStateOf(btOn) } // al abrir la app, o al encenderse el Bluetooth, busca una vez (12 s) sin tocar Buscar
    DisposableEffect(Unit) { // sigue el estado real: el botón de la app, los ajustes del sistema o el widget
        val rx = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                    BluetoothAdapter.STATE_ON -> { btOn = true; searching = true; renderAll(ctx, true) }
                    BluetoothAdapter.STATE_OFF -> { btOn = false; renderAll(ctx, false) }
                }
            }
        }
        ctx.registerReceiver(rx, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
        onDispose { ctx.unregisterReceiver(rx) }
    }

    @Suppress("DEPRECATION") // shortcut: enable()/disable() solo funcionan con targetSdk < 33, igual que en el widget
    fun setBluetooth(on: Boolean) {
        try { if (on) adapter?.enable() else adapter?.disable() }
        catch (e: SecurityException) { Toast.makeText(ctx, "Concede el permiso de Bluetooth", Toast.LENGTH_LONG).show() }
    }

    // La búsqueda es manual (botón Buscar, 12 s) o, mientras se sigue un equipo, continua. Fuera de eso la radio queda libre.
    LaunchedEffect(searching) { if (searching) { delay(SEARCH_MS); searching = false } }
    val tracking = selected != null

    // Con la app en segundo plano se pausa la búsqueda: si no, acapara la radio y los ajustes del sistema no encuentran nada.
    val owner = LocalLifecycleOwner.current
    var resumed by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) resumed = true else if (e == Lifecycle.Event.ON_PAUSE) resumed = false }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    val active = btOn && resumed && (searching || tracking)
    // Última lectura BLE del equipo seguido: mientras llegan, la búsqueda clásica se apaga para no quitarle antena.
    val lastBle = remember(selected) { longArrayOf(0L) }
    fun bleFresh() = System.currentTimeMillis() - lastBle[0] < LOST_MS
    // La búsqueda clásica da una lectura por ciclo (~10 s): al seguir un equipo se corta cada 4 s y el receptor la reinicia.
    LaunchedEffect(active, selected) {
        if (active && tracking) while (true) {
            delay(4000)
            try {
                // Cancelar la reinicia (lo hace el receptor); si quedó apagada por haber BLE y este se perdió, se arranca.
                if (bleFresh() || adapter?.isDiscovering == true) adapter?.cancelDiscovery() else adapter?.startDiscovery()
            } catch (e: SecurityException) { }
        }
    }
    DisposableEffect(active, selected) {
        val scanner = if (active) adapter?.bluetoothLeScanner else null
        val cb = object : ScanCallback() {
            override fun onScanResult(type: Int, r: ScanResult) {
                val old = devices[r.device.address]
                val now = System.currentTimeMillis()
                if (r.device.address == selected) lastBle[0] = now
                devices[r.device.address] = Seen(r.device.address, r.scanRecord?.deviceName ?: old?.name, smoothRssi(old, r.rssi, now), now, r.isConnectable || old?.connectable == true)
            }
        }
        scanner?.startScan(null, ScanSettings.Builder().setScanMode(if (tracking) ScanSettings.SCAN_MODE_LOW_LATENCY else ScanSettings.SCAN_MODE_BALANCED).build(), cb)
        // Auriculares, parlantes y la mayoría de equipos "clásicos" no emiten BLE: se buscan con la búsqueda
        // clásica, la misma que usan los ajustes del sistema, y se reinicia al terminar para mantener la señal viva.
        val classic = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action == BluetoothAdapter.ACTION_DISCOVERY_FINISHED) { if (tracking && !bleFresh()) adapter?.startDiscovery(); return }
                @Suppress("DEPRECATION")
                val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                val rssi = i.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
                if (rssi == Short.MIN_VALUE) return
                val old = devices[d.address]
                val now = System.currentTimeMillis()
                devices[d.address] = Seen(d.address, d.name ?: old?.name, smoothRssi(old, rssi.toInt(), now), now, old?.connectable == true)
            }
        }
        val on = active // btOn se lee al soltar el efecto, cuando ya puede haber cambiado
        if (on) {
            ctx.registerReceiver(classic, IntentFilter(BluetoothDevice.ACTION_FOUND).apply { addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED) })
            adapter?.startDiscovery()
        }
        onDispose {
            // Con el Bluetooth ya apagado, stopScan lanza IllegalStateException: no hay nada que detener.
            try { scanner?.stopScan(cb) } catch (e: IllegalStateException) { }
            if (on) { ctx.unregisterReceiver(classic); adapter?.cancelDiscovery() }
        }
    }

    if (adapter == null) {
        TopBar(st, "Easy Bluetooth Radar", null, onSettings)
        Text("Este dispositivo no tiene Bluetooth.", color = st.fg, fontSize = 16.sp, modifier = Modifier.padding(top = 16.dp))
        return
    }

    // Los equipos ya conectados no suelen anunciarse: se piden al sistema al buscar.
    var connected by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(searching, btOn) {
        if (!searching || !btOn) return@LaunchedEffect
        val found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { connectedSeen(ctx) }
        connected = found.map { it.address }.toSet()
        found.forEach { c ->
            val old = devices[c.address]
            devices[c.address] = old?.copy(name = old.name ?: c.name, connectable = old.connectable || c.connectable) ?: c
        }
    }

    // Conexión opcional (botón del radar): pide la señal cada medio segundo en vez de esperar a que el equipo se anuncie.
    // Con un equipo ya conectado se intenta sola, porque es la única forma de rastrearlo.
    var wantLink by remember(selected) { mutableStateOf(selected in connected && devices[selected]?.connectable == true) }
    var linked by remember(selected) { mutableStateOf(false) }
    LaunchedEffect(active, selected, wantLink) {
        linked = false
        val address = selected
        if (!active || !wantLink || address == null) return@LaunchedEffect
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS && state == BluetoothProfile.STATE_CONNECTED) linked = true
                else { linked = false; wantLink = false } // falló o se cortó: se vuelve al botón Conectar
            }
            override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) {
                val old = devices[address]
                if (status != BluetoothGatt.GATT_SUCCESS || old == null) return
                val now = System.currentTimeMillis()
                lastBle[0] = now // conectado ya no suele anunciarse: estas lecturas también apagan la búsqueda clásica
                devices[address] = old.copy(rssi = smoothRssi(old, rssi, now), last = now)
            }
        }
        var gatt: BluetoothGatt? = null
        try {
            gatt = adapter?.getRemoteDevice(address)?.connectGatt(ctx, false, callback, BluetoothDevice.TRANSPORT_LE)
            val start = System.currentTimeMillis()
            while (gatt != null) {
                delay(500)
                if (linked) gatt.readRemoteRssi() else if (System.currentTimeMillis() - start > 10_000) break
            }
            wantLink = false
        } catch (e: SecurityException) {
            wantLink = false
        } finally {
            try { gatt?.disconnect(); gatt?.close() } catch (e: SecurityException) { }
        }
    }

    BackHandler(selected != null) { selected = null }
    if (selected != null && btOn) Meter(st, devices[selected], vibrate, sound, wantLink, linked, { wantLink = !wantLink }) { selected = null }
    else DeviceList(
        st, if (btOn) devices.values.toList() else emptyList(), btOn, searching,
        { devices.clear(); searching = true }, favs, hide, ::toggleFav, ::setBluetooth, onSettings, if (btOn) connected else emptySet(),
    ) { selected = it }
}

/** Interruptor de Bluetooth: pista de color + perilla blanca, mismo gesto que el del widget. */
@Composable
private fun BluetoothSwitch(st: UiStyle, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).drawBehind { drawLine(st.border, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) } // plana, igual que las filas de abajo
            .toggleable(on, role = Role.Switch, onValueChange = onChange).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Bluetooth", color = st.fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(if (on) "Encendido" else "Apagado", color = st.muted, fontSize = 13.sp)
        }
        Knob(st, on)
    }
}

/** Pista de color + perilla blanca de los interruptores. */
@Composable
private fun Knob(st: UiStyle, on: Boolean) {
    val knob by animateFloatAsState(if (on) 1f else 0f, tween(200, easing = FastOutSlowInEasing), label = "knob")
    Box(Modifier.size(52.dp, 30.dp).clip(RoundedCornerShape(15.dp)).background(if (on) st.accent else st.muted)) {
        Box(Modifier.padding(3.dp).offset(x = (22 * knob).dp).size(24.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
private fun SearchButton(
    st: UiStyle, searching: Boolean, enabled: Boolean, onClick: () -> Unit
) {
    val shape = RoundedCornerShape(st.radius)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(Color(0xFF0082FC)) // azul Bluetooth
            .clickable(enabled = enabled && !searching, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp)
            .alpha(if (enabled) 1f else 0.5f),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (searching) "Buscando…" else "Buscar",
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (searching) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = Color.White,
                    strokeWidth = 2.dp,
                )
            }
        }
    }
}

@Composable
private fun DeviceList(
    st: UiStyle, all: List<Seen>, btOn: Boolean, searching: Boolean, onSearch: () -> Unit, favs: Set<String>, hideUnnamed: Boolean,
    onFav: (String) -> Unit, onToggle: (Boolean) -> Unit, onSettings: () -> Unit, connected: Set<String>, onPick: (String) -> Unit,
) {
    val green = Color(if (st.dark) 0xFF22C55E else if (st.id == "e") 0xFF14532D else 0xFF15803D)
    // Los favoritos se muestran aunque no tengan nombre.
    val list = all.filter { !hideUnnamed || !it.name.isNullOrBlank() || it.address in favs }
        .sortedWith(compareByDescending<Seen> { it.address in connected }.thenByDescending { it.address in favs }.thenByDescending { it.rssi })
    TopBar(st, "Easy Bluetooth Radar", null, onSettings)
    Spacer(Modifier.height(12.dp))
    BluetoothSwitch(st, btOn, onToggle)
    Spacer(Modifier.height(8.dp))
    SearchButton(st, searching, btOn, onSearch)
    if (!btOn) Text("Enciende el Bluetooth para buscar dispositivos cercanos.", color = st.muted, fontSize = 15.sp, modifier = Modifier.padding(top = 16.dp))
    else if (list.isEmpty()) Text(if (searching) "Buscando dispositivos…" else "Toca Buscar para ver los dispositivos cercanos.", color = st.muted, fontSize = 15.sp, modifier = Modifier.padding(top = 16.dp))
    LazyColumn(modifier = Modifier.padding(top = 12.dp)) {
        items(list, key = { it.address }) { d ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).drawBehind { drawLine(st.border, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) } // fila plana con una línea fina debajo
                    .clickable(role = Role.Button) { onPick(d.address) }.padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    val on = d.address in connected
                    Text(d.name ?: "Sin nombre", color = if (on) green else st.fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    if (on) Text(batteryLevel(LocalContext.current, d.address)?.let { "Conectado · batería $it%" } ?: "Conectado", color = green, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(d.address, color = st.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
                if (d.rssi <= NO_SIGNAL) {
                    Text("Sin señal", color = st.muted, fontSize = 14.sp)
                } else if (st.id == "c") {
                    Text(temp(d.rssi), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(tempColor(d.rssi)).padding(horizontal = 12.dp, vertical = 5.dp))
                } else {
                    Text("${d.rssi.roundToInt()} dBm", color = st.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    SignalBars(st, d.rssi)
                }
                val fav = d.address in favs
                IconButton(if (fav) "Quitar de favoritos" else "Marcar como favorito", { onFav(d.address) }) { StarIcon(if (fav) st.accent else st.muted, fav) }
            }
        }
    }
}

// ---------- Medidor ----------
@Composable
private fun Meter(st: UiStyle, d: Seen?, vibrate: Boolean, sound: Boolean, wantLink: Boolean, linked: Boolean, onLink: () -> Unit, onBack: () -> Unit) {
    // El reloj de 1 s vive aquí: así la lista no se redibuja cada segundo, solo el medidor.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    if (d == null) { // no debería ocurrir (se elige de la lista), pero no se deja la pantalla vacía
        TopBar(st, "Buscando…", onBack, null)
        SearchDots(st, true)
        return
    }
    if (d.rssi <= NO_SIGNAL) { // conectado sin lectura: no se dibuja un medidor con un número inventado
        TopBar(st, d.name ?: "Sin nombre", onBack, null, d.address)
        Text(if (d.connectable) "Conectado, todavía sin señal." else "Conectado por Bluetooth clásico: el teléfono no informa su señal.",
            color = st.muted, fontSize = 16.sp, modifier = Modifier.padding(vertical = 24.dp))
        if (d.connectable) LinkButton(st, wantLink, linked, onLink)
        return
    }
    val lost = now - d.last > LOST_MS
    val rssi by rememberUpdatedState(d.rssi)
    var ref by remember { mutableFloatStateOf(d.rssi) }
    LaunchedEffect(Unit) { while (true) { delay(3000); ref = rssi } }

    // Aviso al acercarte: un pulso (vibración y/o pitido) cada vez más rápido cuanto más fuerte es la señal.
    val ctx = LocalContext.current
    LaunchedEffect(vibrate, sound) {
        if (!vibrate && !sound) return@LaunchedEffect
        val vibrator = ctx.getSystemService(Vibrator::class.java)
        val tone = if (sound) ToneGenerator(AudioManager.STREAM_MUSIC, 70) else null
        try {
            while (true) {
                if (vibrate) vibrator?.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
                tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 60)
                delay((1300 - 1150 * fraction(rssi)).toLong())
            }
        } finally { tone?.release() }
    }

    val trend = when {
        lost -> "Buscando…"
        d.rssi - ref > 3 -> "Más cerca"
        d.rssi - ref < -3 -> "Más lejos"
        else -> "Sin cambios"
    }
    // Estimación orientativa: potencia a 1 m = -59 dBm, exponente de pérdida = 2.5.
    val meters = 10.0.pow((-59 - d.rssi) / 25.0)
    val f by animateFloatAsState(fraction(d.rssi), tween(600, easing = FastOutSlowInEasing), label = "signal")

    // Dirección: la señal se anota por rumbo del móvil (12 sectores de 30°); el punto va hacia el rumbo donde fue más fuerte.
    val heading by rememberHeading()
    val buckets = remember { FloatArray(12) { Float.NaN } }
    val stamps = remember { LongArray(12) }
    var bearing by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(d.last) {
        val i = (heading / 30f).toInt().coerceIn(0, 11)
        buckets[i] = if (buckets[i].isNaN()) d.rssi else 0.5f * buckets[i] + 0.5f * d.rssi
        stamps[i] = d.last
        val live = (0 until 12).filter { !buckets[it].isNaN() && d.last - stamps[it] < 20_000 }
        // Cada rumbo pierde 0,5 dB por segundo sin lecturas: un pico viejo deja de mandar sobre lo que se mide ahora.
        fun level(k: Int) = buckets[k] - (d.last - stamps[k]) / 2000f
        val best = live.maxOfOrNull { level(it) } ?: 0f
        val worst = live.minOfOrNull { level(it) } ?: 0f
        // Centro ponderado del área barrida: un sector 6 dB más débil pesa poco más de un tercio, así un rebote aislado no manda.
        bearing = if (live.size >= 3 && best - worst >= 4f) {
            var sx = 0.0; var sy = 0.0
            for (k in live) {
                val w = exp(((level(k) - best) / 6f).toDouble()); val a = Math.toRadians(k * 30.0 + 15)
                sx += w * sin(a); sy += w * cos(a)
            }
            ((Math.toDegrees(atan2(sx, sy)) + 360) % 360).toFloat()
        } else null
    }
    val rel = bearing?.let { it - heading }
    val dir = rel?.let(::normDeg) // -180..180, 0 = delante; lo usan las demás apariencias

    Column(Modifier.fillMaxSize()) {
    TopBar(st, d.name ?: "Sin nombre", onBack, null, d.address)
    Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        // Con la señal perdida se conserva la última lectura, atenuada.
        Column(Modifier.alpha(if (lost) 0.4f else 1f), horizontalAlignment = Alignment.CenterHorizontally) {
            when (st.id) {
                "a" -> RadarMeter(st, d.rssi, f, rel)
                "b" -> GaugeMeter(st, d.rssi, f, dir)
                "c" -> ThermoMeter(st, d.rssi, f, dir)
                "d" -> LedMeter(st, d.rssi, f, dir)
                "e" -> BlocksMeter(st, d.rssi, f, dir)
                else -> OrbMeter(st, d.rssi, f, dir)
            }
        }
        Text(trend, color = st.accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 20.dp).clip(RoundedCornerShape(50)).background(st.accent.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 6.dp))
        Text("Distancia aproximada: ${"%.1f".format(meters)} m", color = st.muted, fontSize = 15.sp, modifier = Modifier.padding(top = 12.dp))
        SearchDots(st, lost)
        if (st.id == "a" && rel == null) Text("Gira despacio con el móvil para ubicarlo.", color = st.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    }
    if (d.connectable || wantLink) LinkButton(st, wantLink, linked, onLink)
    Text("Distancia orientativa: la señal varía con paredes y cuerpos.",color = st.muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/** Botón fino de solo borde. Se ve de 32dp; la zona táctil es de 48dp. */
@Composable
private fun LinkButton(st: UiStyle, wantLink: Boolean, linked: Boolean, onClick: () -> Unit) {
    val pop = st.id == "e" // borde grueso negro sobre blanco: el azul sobre amarillo no contrasta
    val color = if (pop || wantLink) st.fg else st.accent
    val border = if (pop) st.border else if (wantLink) st.muted.copy(alpha = 0.6f) else st.accent
    val shape = RoundedCornerShape(if (st.id == "d" || pop) st.radius else 50.dp)
    Box(Modifier.fillMaxWidth().height(48.dp).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(32.dp).clip(shape).background(if (pop) st.card else Color.Transparent)
            .border(if (pop) 3.dp else 1.dp, border, shape), contentAlignment = Alignment.Center) {
            Text(if (linked) "Desconectar" else if (wantLink) "Conectando…" else "Conectar", color = color, fontSize = 13.sp,
                fontWeight = FontWeight.Medium, fontFamily = if (st.id == "d") FontFamily.Monospace else null)
        }
    }
}

/** Rumbo del móvil en grados (0 = norte). Si está casi plano mide hacia donde apunta su parte superior; si está de pie, hacia donde mira la cámara trasera. */
@Composable
private fun rememberHeading(): State<Float> {
    val ctx = LocalContext.current
    val h = remember { mutableFloatStateOf(0f) }
    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(SensorManager::class.java)
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val m = FloatArray(9); val r = FloatArray(9); val o = FloatArray(3)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(m, e.values)
                val flat = kotlin.math.abs(m[8]) > 0.7f
                if (flat) SensorManager.getOrientation(m, o)
                else { SensorManager.remapCoordinateSystem(m, SensorManager.AXIS_X, SensorManager.AXIS_Z, r); SensorManager.getOrientation(r, o) }
                h.floatValue = (Math.toDegrees(o[0].toDouble()).toFloat() + 360f) % 360f
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(l) }
    }
    return h
}

/** Tres puntos que se encienden en ciclo mientras llegan lecturas; si se pierde la señal, un spinner mientras sigue buscando. */
@Composable
private fun SearchDots(st: UiStyle, lost: Boolean) {
    Box(Modifier.padding(top = 14.dp).height(24.dp), contentAlignment = Alignment.Center) {
        if (lost) CircularProgressIndicator(Modifier.size(20.dp), color = st.accent, strokeWidth = 2.dp)
        else {
            val t by rememberInfiniteTransition(label = "dots").animateFloat(
                0f, 3f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "t",
            )
            // Cada apariencia dibuja los puntos a su manera: Cálido frío→caliente, Terminal LED cuadrado, Pop bloques con borde, Cristal con halo.
            val shape = when (st.id) { "d" -> RoundedCornerShape(1.dp); "e" -> RoundedCornerShape(3.dp); else -> CircleShape }
            val cols = when (st.id) {
                "c" -> listOf(Color(0xFF0F766E), Color(0xFFFDBA74), Color(0xFFEA580C))
                "d" -> listOf(st.accent, st.accent, Color(0xFFFF6A3D))
                "e" -> listOf(Color(0xFF2457FF), Color(0xFF00C2A8), Color(0xFFFF9F1C))
                else -> List(3) { st.accent }
            }
            val sz = when (st.id) { "e" -> 14.dp; "c" -> 12.dp; "d" -> 10.dp; "f" -> 9.dp; else -> 8.dp }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                repeat(3) { i ->
                    val phase = ((t - i) % 3f + 3f) % 3f // 0 = punto recién encendido
                    val a = 1f - 0.75f * phase / 3f
                    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                        if (st.id == "f") Box(Modifier.size(22.dp).clip(CircleShape).background(cols[i].copy(alpha = 0.25f * a)))
                        var m = Modifier.size(sz).clip(shape).background(cols[i].copy(alpha = a))
                        if (st.id == "e" || st.id == "c") m = m.border(2.dp, st.fg.copy(alpha = a), shape)
                        Box(m)
                    }
                }
            }
        }
    }
}

@Composable
private fun RadarMeter(st: UiStyle, rssi: Float, f: Float, bearing: Float?) {
    val spin by rememberInfiniteTransition(label = "sweep").animateFloat(
        0f, 360f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart), label = "angle",
    )
    val grid = Color(0xFF26324A)
    Canvas(Modifier.size(280.dp).clip(CircleShape).background(Color(0xFF0F1B30)).border(1.dp, st.border, CircleShape)) {
        val r = size.minDimension / 2
        for (i in 1..3) drawCircle(grid, r * i / 3f, center, style = Stroke(1.dp.toPx()))
        drawLine(grid, Offset(center.x, 0f), Offset(center.x, size.height), 1.dp.toPx())
        drawLine(grid, Offset(0f, center.y), Offset(size.width, center.y), 1.dp.toPx())
        rotate(spin, center) {
            drawCircle(Brush.sweepGradient(0.8f to Color.Transparent, 1f to st.accent.copy(alpha = 0.4f), center = center), r, center)
        }
        drawCircle(Color.White, 6.dp.toPx(), center)
        val dist = (1 - f) * r * 0.85f + 14.dp.toPx()
        val ang = Math.toRadians((bearing ?: 38f).toDouble()).toFloat() // 0° = delante del móvil
        val p = Offset(center.x + dist * sin(ang), center.y - dist * cos(ang))
        val al = if (bearing == null) 0.4f else 1f
        drawCircle(st.accent.copy(alpha = 0.25f * al), 15.dp.toPx(), p)
        drawCircle(st.accent.copy(alpha = al), 8.dp.toPx(), p)
    }
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 16.dp)) {
        Text("${rssi.roundToInt()}", color = st.fg, fontSize = 56.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text(" dBm", color = st.muted, fontSize = 18.sp, modifier = Modifier.padding(bottom = 10.dp))
    }
}

@Composable
private fun GaugeMeter(st: UiStyle, rssi: Float, f: Float, dir: Float?) {
    Box(Modifier.size(300.dp, 170.dp), contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 22.dp.toPx()
            val box = Size(size.width - sw, (size.width - sw))
            val tl = Offset(sw / 2, sw / 2)
            drawArc(st.border, 180f, 180f, false, tl, box, style = Stroke(sw, cap = StrokeCap.Round))
            if (f > 0f) drawArc(st.accent, 180f, 180f * f, false, tl, box, style = Stroke(sw, cap = StrokeCap.Round))
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${rssi.roundToInt()}", color = st.fg, fontSize = 52.sp, fontWeight = FontWeight.ExtraBold)
            Text(" dBm", color = st.muted, fontSize = 16.sp, modifier = Modifier.padding(bottom = 8.dp))
        }
    }
    Text(words(rssi), color = st.accent, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
    // Regla de rumbo: el triángulo se desliza hacia el lado donde está el equipo.
    Canvas(Modifier.padding(top = 20.dp).size(260.dp, 26.dp)) {
        val y = 18.dp.toPx()
        drawLine(st.border, Offset(0f, y), Offset(size.width, y), 4.dp.toPx(), StrokeCap.Round)
        for (k in 0..2) drawLine(st.border, Offset(size.width * k / 2f, y - 7.dp.toPx()), Offset(size.width * k / 2f, y + 7.dp.toPx()), 2.dp.toPx())
        if (dir != null) {
            val x = size.width * (dir.coerceIn(-90f, 90f) / 180f + 0.5f)
            drawPath(Path().apply { moveTo(x - 8.dp.toPx(), 0f); lineTo(x + 8.dp.toPx(), 0f); lineTo(x, 12.dp.toPx()); close() }, st.accent)
        }
    }
    Row(Modifier.width(260.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        for (t in listOf("Izq.", "Frente", "Der.")) Text(t, color = st.muted, fontSize = 11.sp)
    }
    Text(dirText(dir), color = st.muted, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
}

/** Terminal: número ámbar y barra de 24 segmentos; los últimos 5 se vuelven naranja al estar encima. */
@Composable
private fun LedMeter(st: UiStyle, rssi: Float, f: Float, dir: Float?) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text("${rssi.roundToInt()}", color = st.accent, fontSize = 58.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text(" dBm", color = st.muted, fontSize = 16.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(bottom = 10.dp))
    }
    val on = (f * 24).roundToInt()
    Row(Modifier.fillMaxWidth().padding(top = 16.dp).height(42.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(24) { i ->
            Box(Modifier.weight(1f).fillMaxHeight().background(if (i < on) (if (i >= 19) Color(0xFFFF6A3D) else st.accent) else Color(0xFF2A1D0B)))
        }
    }
    Text("> ${words(rssi).lowercase()}", color = st.fg, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 16.dp))
    val at = dir?.let { ((it.coerceIn(-90f, 90f) + 90f) / 180f * 16).roundToInt() }
    Text((0..16).joinToString(" ") { if (it == at) "▼" else if (it == 8) "|" else "·" }, color = st.accent, fontSize = 13.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 14.dp))
    Text(if (dir == null) "> rumbo: gira despacio" else "> rumbo ${"%+d".format(dir.roundToInt())}° ${if (dir >= 0) "der" else "izq"}", color = st.muted, fontSize = 14.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 6.dp))
}

/** Pop: número gigante y cinco bloques de color que se encienden al acercarte. */
@Composable
private fun BlocksMeter(st: UiStyle, rssi: Float, f: Float, dir: Float?) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text("${rssi.roundToInt()}", color = st.fg, fontSize = 84.sp, fontWeight = FontWeight.ExtraBold)
        Text(" dBm", color = st.fg, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(bottom = 14.dp))
    }
    val on = (f * 5).roundToInt().coerceAtLeast(1)
    val colors = listOf(0xFF2457FF, 0xFF00C2A8, 0xFF9BE564, 0xFFFF9F1C, 0xFFFF3D71).map(::Color)
    val shape = RoundedCornerShape(8.dp)
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        colors.forEachIndexed { i, c ->
            Box(Modifier.weight(1f).height(76.dp).clip(shape).background(if (i < on) c else Color.White).border(3.dp, st.fg, shape))
        }
    }
    Text(words(rssi), color = st.bg, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.padding(top = 16.dp).clip(shape).background(st.fg).padding(horizontal = 14.dp, vertical = 4.dp))
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(88.dp).clip(shape).background(Color.White).border(3.dp, st.fg, shape), contentAlignment = Alignment.Center) { ArrowIcon(dir, 52.dp, st.accent, st.fg) }
        Box(Modifier.weight(1f).height(88.dp).clip(shape).background(Color.White).border(3.dp, st.fg, shape).padding(10.dp), contentAlignment = Alignment.CenterStart) {
            Text(dirText(dir), color = st.fg, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

/** Cristal: orbe que crece y brilla al acercarte, con tres ondas que salen de él. */
@Composable
private fun OrbMeter(st: UiStyle, rssi: Float, f: Float, dir: Float?) {
    val t by rememberInfiniteTransition(label = "ripple").animateFloat(
        0f, 1f, infiniteRepeatable(tween(3000, easing = LinearEasing), RepeatMode.Restart), label = "t",
    )
    Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = (40f + f * 85f).dp.toPx()
            val edge = size.minDimension / 2
            for (k in 0..2) {
                val p = (t + k / 3f) % 1f
                drawCircle(Color.White.copy(alpha = 0.5f * (1 - p)), r + p * (edge - r), center, style = Stroke(1.5.dp.toPx()))
            }
            drawCircle(Color(0xFFF472B6).copy(alpha = 0.18f * f), r * 1.15f, center)
            drawCircle(st.accent.copy(alpha = 0.3f), r * 1.1f, center)
            if (dir != null) { // punto de luz que orbita hacia el lado del equipo
                val a = Math.toRadians(dir.toDouble()).toFloat(); val rr = r + 14.dp.toPx()
                val p = Offset(center.x + rr * sin(a), center.y - rr * cos(a))
                drawCircle(Color.White.copy(alpha = 0.35f), 16.dp.toPx(), p); drawCircle(Color.White, 7.dp.toPx(), p)
            }
            drawCircle(
                Brush.radialGradient(listOf(Color(0xFFB8FFF4), st.accent, Color(0xFF0E7490)), Offset(center.x - r * 0.3f, center.y - r * 0.35f), r * 1.4f),
                r, center,
            )
        }
        Text("${rssi.roundToInt()}", color = st.onAccent, fontSize = (20f + f * 18f).sp, fontWeight = FontWeight.ExtraBold)
    }
    Text(words(rssi), color = st.fg, fontSize = 24.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(st.card).border(1.dp, st.border, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 6.dp))
    Text(dirText(dir), color = st.muted, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
}

@Composable
private fun ThermoMeter(st: UiStyle, rssi: Float, f: Float, dir: Float?) {
    val ink = Color(0xFF1C1917)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Canvas(Modifier.size(64.dp, 300.dp)) {
            val w = size.width
            val tube = Brush.verticalGradient(listOf(Color(0xFFEA580C), Color(0xFFFDBA74), Color(0xFF7DD3C0), Color(0xFF0F766E)))
            drawRoundRect(tube, cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2))
            drawRoundRect(ink, style = Stroke(3.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2))
            val knobR = 22.dp.toPx()
            val y = knobR + 6.dp.toPx() + (1 - f) * (size.height - 2 * (knobR + 6.dp.toPx()))
            drawCircle(Color.White, knobR, Offset(w / 2, y))
            drawCircle(ink, knobR, Offset(w / 2, y), style = Stroke(4.dp.toPx()))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(88.dp).clip(CircleShape).background(Color.White).border(3.dp, ink, CircleShape), contentAlignment = Alignment.Center) { ArrowIcon(dir, 50.dp, st.accent, ink) }
            Text(temp(rssi), color = tempColor(rssi), fontSize = 36.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
            Text("${rssi.roundToInt()} dBm", color = st.muted, fontSize = 20.sp)
            Text(dirText(dir), color = st.muted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.width(120.dp).padding(top = 6.dp))
        }
    }
}
