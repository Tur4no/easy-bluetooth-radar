package com.tur4no.bluetoothradar

import android.content.SharedPreferences
import android.location.Geocoder
import kotlin.math.abs
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.net.Uri
import android.app.AlarmManager
import android.os.Handler
import android.os.SystemClock
import android.os.Looper
import android.provider.AlarmClock
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.format.DateFormat
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.TypefaceSpan
import androidx.core.text.util.LocalePreferences
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.roundToInt

private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
// La plantilla de la lista debe ser mutable: el sistema le añade la dirección del dispositivo tocado.
private const val FLAGS_TEMPLATE = PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
private const val ACT_LIST_OPEN = "list_open"
private const val ACT_LIST_CLOSE = "list_close"
private const val ACT_DEVICE = "device"
private const val ACT_SCAN_OPEN = "scan_open"
private const val ACT_REFRESH = "refresh"
private const val ACT_SCAN_CLOSE = "scan_close"
private const val ACT_PAIR = "pair"
private const val ACT_BELL = "bell"
private const val ACT_AUTO_CLOSE = "auto_close"
private const val IDLE_CLOSE_MS = 10_000L // un widget no detecta toques fuera de él: las listas se cierran solas tras este tiempo sin usarlas
private const val SCAN_MS = 8000L
private val PROFILES = intArrayOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET)

/** Aspecto de cada widget (colores). `bg` null = sin caja. */
class WStyle(
    val layout: Int,
    val bg: Int?,
    val time: String,
    val sub: String,
    val label: String,
    val on: String,
    val off: String,
    val timeSp: Float,
    val glass: Float = 1f, // proporción de la transparencia elegida que se aplica al fondo
)

private val STYLE_A = WStyle(R.layout.widget_card, R.drawable.widget_bg_a, "#D1FAE5", "#6EE7B7", "#6EE7B7", "#34D399", "#4B8F78", 76f)
private val STYLE_C = WStyle(R.layout.widget_card, R.drawable.widget_bg_c, "#1C1917", "#1C1917", "#1C1917", "#0F766E", "#78716C", 84f)
private val STYLE_D = WStyle(R.layout.widget_card, R.drawable.widget_bg_d, "#FFFFFF", "#E6EEF8", "#E6EEF8", "#7DD3FC", "#B4BCC8", 76f, glass = 1.6f)
private val STYLE_F = WStyle(R.layout.widget_card, R.drawable.widget_bg_f, "#FFFFFF", "#E6EEF8", "#E6EEF8", "#7DD3FC", "#B4BCC8", 76f, glass = 1.6f)
private val STYLE_E = WStyle(R.layout.widget_plain, null, "#FFFFFF", "#FFFFFF", "#FFFFFF", "#4ADE80", "#B4BCC8", 96f)
private val WSTYLES = listOf(STYLE_A, STYLE_E, STYLE_F, STYLE_D, STYLE_C)

/** Fuentes que ofrece Android sin añadir archivos: nombre en Ajustes y familia del sistema (misma lista para la app y los widgets). */
val FONT_NAMES = listOf("Predeterminada", "Ligera", "Con serifa", "Condensada", "Monoespaciada", "Gruesa", "Cursiva", "Informal", "Máquina")
val FONT_FAMILIES = listOf(
    "sans-serif", "sans-serif-light", "serif", "sans-serif-condensed", "monospace",
    "sans-serif-black", "cursive", "casual", "serif-monospace",
)

// El reloj (TextClock) solo cambia de fuente desde XML: hay un diseño por fuente (el 0 es el original).
private val CARD = intArrayOf(R.layout.widget_card, R.layout.widget_card_f1, R.layout.widget_card_f2, R.layout.widget_card_f3, R.layout.widget_card_f4,
    R.layout.widget_card_f5, R.layout.widget_card_f6, R.layout.widget_card_f7, R.layout.widget_card_f8)
private val PLAIN = intArrayOf(R.layout.widget_plain, R.layout.widget_plain_f1, R.layout.widget_plain_f2, R.layout.widget_plain_f3, R.layout.widget_plain_f4,
    R.layout.widget_plain_f5, R.layout.widget_plain_f6, R.layout.widget_plain_f7, R.layout.widget_plain_f8)

// Lista de emparejados/disponibles: un diseño por fuente, igual que el reloj.
private val LIST = intArrayOf(R.layout.widget_list, R.layout.widget_list_f1, R.layout.widget_list_f2, R.layout.widget_list_f3, R.layout.widget_list_f4,
    R.layout.widget_list_f5, R.layout.widget_list_f6, R.layout.widget_list_f7, R.layout.widget_list_f8)

private fun listPrefs(ctx: Context) = ctx.getSharedPreferences("widget", 0)
private fun listOpen(ctx: Context, id: Int) = listPrefs(ctx).getBoolean("list_$id", false)
private fun scanOpen(ctx: Context, id: Int) = listPrefs(ctx).getBoolean("scan_$id", false)
/** Sale de la vista "Disponibles" en todos los widgets. */
private fun closeScans(ctx: Context) =
    listPrefs(ctx).edit().apply { listPrefs(ctx).all.keys.filter { it.startsWith("scan_") }.forEach { remove(it) } }.apply()
/** Tono (0–360) del fondo del widget Cálido; siempre pastel para que el texto oscuro se lea. */
internal fun warmHue(ctx: Context) = listPrefs(ctx).getInt("warm", 30).coerceIn(0, 360)
/** Fondo del widget Color: tarjeta del tono elegido con textura de semitono. */
internal fun warmBitmap(hue: Int): android.graphics.Bitmap {
    val w = 600; val h = 340
    val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    val card = android.graphics.Path().apply { addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 52f, 52f, android.graphics.Path.Direction.CW) }
    c.clipPath(card)
    c.drawColor(warmColor(hue))
    p.color = 0x1A000000 // semitono: los puntos crecen hacia la esquina inferior derecha
    for (x in 12 until w step 24) for (y in 12 until h step 24) {
        val r = ((x.toFloat() / w + y.toFloat() / h) / 2 - 0.35f) * 10.4f
        if (r > 0.6f) c.drawCircle(x.toFloat(), y.toFloat(), r, p)
    }
    return bmp
}
internal fun warmColor(hue: Int) = Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.55f, 1f))
/** Cristal tiene dos diseños: Reflejo (false) y Facetas (true). */
internal fun glassAlt(ctx: Context) = listPrefs(ctx).getBoolean("glass_alt", false)
internal fun widgetAlpha(ctx: Context) = listPrefs(ctx).getInt("alpha", 70)
/** Emparejamiento experimental: conectar desde el widget con un método no oficial. Apagado, tocar un dispositivo abre los ajustes de Bluetooth del sistema. */
internal fun pairingExperimental(ctx: Context) = listPrefs(ctx).getBoolean("pair_exp", true)
/** Ubicación "todo el tiempo": sin ella Android esconde los resultados del escaneo cuando el widget busca con la app cerrada. */
internal fun bgLocation(ctx: Context) = android.os.Build.VERSION.SDK_INT < 29 ||
    ctx.checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
/** Botones de Bluetooth y de emparejados del widget: los activa el usuario y además hace falta ese permiso. */
internal fun btAccess(ctx: Context) = listPrefs(ctx).getBoolean("bt_access", true) && bgLocation(ctx)
internal fun widgetFont(ctx: Context) = listPrefs(ctx).getInt("font", 0).coerceIn(0, FONT_FAMILIES.lastIndex)

/** Texto del widget: la fuente la pone cada diseño (los diseños widget_*_fN); aquí solo el tachado. */
private fun styled(ctx: Context, text: String, strike: Boolean = false): CharSequence =
    SpannableString(text).apply {
        if (strike) setSpan(StrikethroughSpan(), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    }

/** Fondo con el nivel de transparencia elegido (30–100 %): solo el fondo, nunca el texto ni los iconos. */
private fun RemoteViews.background(ctx: Context, res: Int, glass: Float) {
    if (res == R.drawable.widget_bg_c) setImageViewBitmap(R.id.bg, warmBitmap(warmHue(ctx)))
    else setImageViewResource(R.id.bg, if (res == R.drawable.widget_bg_d && glassAlt(ctx)) R.drawable.widget_bg_d2 else res)
    setInt(R.id.bg, "setImageAlpha", (255 * widgetAlpha(ctx) / 100f * glass).roundToInt().coerceAtMost(255))
}

/** Base de los cinco widgets de inicio: hora, fecha/clima alternando, icono de Bluetooth e icono de lista de emparejados. */
abstract class BaseWidget(private val style: WStyle) : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        thread {
            try { fetchWeather(ctx); renderAll(ctx) } finally { pending.finish() }
        }
    }

    // La fecha ya no se mueve sola (TextClock): se repinta al cambiar de día, de hora o de zona.
    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action in listOf(Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)) renderAll(ctx)
    }

    override fun onDeleted(ctx: Context, ids: IntArray) {
        listPrefs(ctx).edit().apply { ids.forEach { remove("list_$it"); remove("scan_$it") } }.apply()
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, newOptions: android.os.Bundle) = renderAll(ctx)

    internal fun draw(ctx: Context, on: Boolean) {
        val mgr = AppWidgetManager.getInstance(ctx)
        Scan.finishIfBonded(ctx) // el emparejamiento pudo terminar mientras no había nada que lo avisara
        for (id in mgr.getAppWidgetIds(ComponentName(ctx, this::class.java))) {
            if (btAccess(ctx) && listOpen(ctx, id)) {
                val scan = scanOpen(ctx, id)
                val cap = rowCapacity(ctx, mgr, id)
                val rows = rowsFor(ctx, id)
                // head: lo que no son filas (títulos, botones, textos); si no cambia, solo se actualizan las filas.
                val head = "${bellsOn(ctx)}${notificationsOn(ctx)}${ctx.getSharedPreferences("bells", 0).all.hashCode()}$on$scan${Scan.running}$cap${listPrefs(ctx).all.hashCode()}${rows == null}${rows?.isEmpty()}${(rows?.size ?: 0) > cap}"
                val sig = head + (rows ?: emptyList()).take(cap).joinToString { d ->
                    "${d.name}${d.connected}${if (d.connected) batteryLevel(ctx, d.address) else null}${d.rssi}${Scan.isNear(d.address)}${Scan.rssiOf(d.address)}${d.address == Scan.pairing}"
                }
                if (lastSig[id] == sig) continue
                lastSig[id] = sig
                if (lastHead[id] != head) {
                    if (lastHead[id] == null) rowState.remove(id) // vista recién puesta: todas las filas en su cara
                    lastHead[id] = head
                    mgr.updateAppWidget(id, buildList(ctx, style, id, on, scan, cap, rows))
                } else {
                    // Las filas son vistas fijas: solo la que cambió pasa de cara (con fundido); el resto no se toca.
                    mgr.partiallyUpdateAppWidget(id, RemoteViews(ctx.packageName, LIST[widgetFont(ctx)]).also { fillRows(it, ctx, style, id, on, scan, cap, rows) })
                }
            } else {
                lastSig.remove(id); lastHead.remove(id); rowState.remove(id)
                mgr.updateAppWidget(id, build(ctx, style, on, id))
            }
        }
    }
}

class WidgetA : BaseWidget(STYLE_A)
class WidgetC : BaseWidget(STYLE_C)
class WidgetD : BaseWidget(STYLE_D)
class WidgetE : BaseWidget(STYLE_E)
class WidgetF : BaseWidget(STYLE_F)

private val ALL = listOf(WidgetA(), WidgetC(), WidgetF(), WidgetD(), WidgetE())

object Widgets {
    /** Pide al sistema que redibuje los widgets y vuelva a consultar el clima. */
    fun refresh(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        for (w in ALL) {
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, w::class.java))
            if (ids.isEmpty()) continue
            ctx.sendBroadcast(
                Intent(ctx, w::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            )
        }
    }

    /** Clases de widget para el botón "Añadir" de la app: (nombre, clase). */
    val options = listOf(
        "Radar" to WidgetA::class.java,
        "Mínimo" to WidgetE::class.java,
        "Ondas" to WidgetF::class.java,
        "Cristal" to WidgetD::class.java,
        "Color" to WidgetC::class.java,
    )
}

private fun toast(ctx: Context, msg: String) =
    Handler(Looper.getMainLooper()).post { Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show() }

/** Receptor no exportado: solo los propios widgets pueden encender o apagar el Bluetooth. */
class BtToggleReceiver : BroadcastReceiver() {
    // shortcut: enable()/disable() están obsoletos y solo funcionan con targetSdk < 33; sin alternativa pública para apagar.
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    override fun onReceive(ctx: Context, intent: Intent) {
        val adapter = ctx.getSystemService(BluetoothManager::class.java).adapter ?: return
        val pending = goAsync()
        thread {
            try {
                val wasOn = adapter.isEnabled
                if (wasOn) adapter.disable() else adapter.enable()
                renderAll(ctx, !wasOn) // respuesta inmediata; abajo se corrige con el estado real
                Thread.sleep(2000)
                renderAll(ctx)
            } catch (e: SecurityException) {
                toast(ctx, "Abre la app y concede el permiso de Bluetooth")
            } finally {
                pending.finish()
            }
        }
    }
}

/** Receptor no exportado: abrir/cerrar la lista de emparejados de un widget y conectar o desconectar un dispositivo. */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val id = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (i.action == ACT_LIST_CLOSE) armClose(ctx, false) else if (i.action != ACT_AUTO_CLOSE) armClose(ctx, true)
        when (i.action) {
            ACT_AUTO_CLOSE -> {
                if (Scan.pairing != null) { armClose(ctx, true); return } // no cerrar a mitad de un emparejado
                val e = listPrefs(ctx).edit()
                listPrefs(ctx).all.keys.filter { it.startsWith("list_") || it.startsWith("scan_") }.forEach { e.remove(it) }
                e.apply()
                renderAll(ctx)
            }
            ACT_LIST_OPEN, ACT_LIST_CLOSE -> {
                if (i.action == ACT_LIST_OPEN) { Scan.reset(); staleDevices() }
                listPrefs(ctx).edit().putBoolean("list_$id", i.action == ACT_LIST_OPEN).remove("scan_$id").apply()
                renderAll(ctx)
                if (i.action == ACT_LIST_OPEN) thread { Scan.search(ctx) } // los emparejados que se encuentren pasan de gris a normal
            }
            ACT_REFRESH -> { staleDevices(); thread { Scan.search(ctx) } }
            ACT_SCAN_CLOSE -> {
                listPrefs(ctx).edit().remove("scan_$id").apply()
                renderAll(ctx)
            }
            ACT_SCAN_OPEN -> {
                listPrefs(ctx).edit().putBoolean("scan_$id", true).apply()
                renderAll(ctx) // si ya hay una búsqueda en curso, search() sale sin redibujar y la vista no cambiaba
                // Sin goAsync: retendría la cola de broadcasts del sistema y los toques siguientes (atrás, cerrar) esperarían a que termine.
                thread { Scan.search(ctx) }
            }
            ACT_PAIR -> {
                val address = i.getStringExtra("address") ?: return
                thread { Scan.pair(ctx, address) }
            }
            ACT_BELL -> {
                toggleBell(ctx, i.getStringExtra("address") ?: return)
                renderAll(ctx)
            }
            ACT_DEVICE -> {
                val address = i.getStringExtra("address") ?: return
                val connected = i.getBooleanExtra("connected", false)
                thread {
                    if (!setConnection(ctx, address, !connected))
                        toast(ctx, "No se pudo ${if (connected) "desconectar" else "conectar"}. Hazlo desde los ajustes de Bluetooth.")
                    Thread.sleep(2500) // la conexión tarda en reflejarse
                    staleDevices()
                    renderAll(ctx)
                }
            }
        }
    }
}

// ---------- Lista de emparejados (colección dentro del widget) ----------
/** [rssi] solo viene de la búsqueda de dispositivos nuevos. */
private class Dev(val name: String, val address: String, val connected: Boolean, val rssi: Int? = null)

/** Filas de la lista: disponibles en modo búsqueda; si no, emparejados con los conectados y encontrados primero. null = aún sin cargar. */
private fun rowsFor(ctx: Context, id: Int): List<Dev>? =
    if (scanOpen(ctx, id)) Scan.found() else cachedDevices(ctx)?.sortedBy { !(it.connected || Scan.isNear(it.address)) }

private val lastSig = HashMap<Int, String>()
private val lastHead = HashMap<Int, String>()

// Filas fijas (vistas que siguen vivas): cada una es un ViewFlipper con dos caras, 0 = sin señal y 1 = encontrado.
// Cambiar de cara lo anima el propio sistema, igual que fecha y clima, sin repintar nada más.
private const val MAX_ROWS = 5
private val FL = intArrayOf(R.id.fl0, R.id.fl1, R.id.fl2, R.id.fl3, R.id.fl4)
private val NA = intArrayOf(R.id.na0, R.id.na1, R.id.na2, R.id.na3, R.id.na4)
private val SA = intArrayOf(R.id.sa0, R.id.sa1, R.id.sa2, R.id.sa3, R.id.sa4)
private val NB = intArrayOf(R.id.nb0, R.id.nb1, R.id.nb2, R.id.nb3, R.id.nb4)
private val BB = intArrayOf(R.id.bb0, R.id.bb1, R.id.bb2, R.id.bb3, R.id.bb4)
private val SB = intArrayOf(R.id.sb0, R.id.sb1, R.id.sb2, R.id.sb3, R.id.sb4)
private val BL = intArrayOf(R.id.bl0, R.id.bl1, R.id.bl2, R.id.bl3, R.id.bl4)
private val rowState = HashMap<Int, IntArray>() // cara mostrada por fila: repetir la misma cara volvería a lanzar el fundido

/** Cuántas filas caben: alto del widget menos cabecera, márgenes y pie; la fila mide 36sp, crece con el tamaño de letra del sistema. */
private fun rowCapacity(ctx: Context, mgr: AppWidgetManager, id: Int): Int {
    val h = mgr.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
    return if (h <= 0) MAX_ROWS else ((h - 16 - 40) / (36 * ctx.resources.configuration.fontScale)).toInt().coerceIn(1, MAX_ROWS)
}

private fun fillRows(rv: RemoteViews, ctx: Context, s: WStyle, id: Int, on: Boolean, scan: Boolean, cap: Int, rows: List<Dev>?) {
    val exp = pairingExperimental(ctx)
    val st = rowState.getOrPut(id) { IntArray(MAX_ROWS) { -1 } }
    val shown = rows?.take(cap) ?: emptyList()
    rv.setTextViewText(R.id.empty, styled(ctx, when {
        rows == null -> ""
        !on -> "Bluetooth apagado"
        scan -> if (Scan.running) "Buscando equipos cercanos…" else "No se encontraron equipos nuevos"
        else -> "No hay dispositivos emparejados"
    }))
    rv.setViewVisibility(R.id.empty, if (shown.isEmpty()) View.VISIBLE else View.GONE)
    rv.setTextColor(R.id.more, Color.parseColor(s.sub))
    rv.setViewVisibility(R.id.more, if ((rows?.size ?: 0) > cap) View.VISIBLE else View.GONE)
    rv.setOnClickPendingIntent(R.id.more, activity(ctx, 100_000 + id, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
    for (i in 0 until MAX_ROWS) {
        val d = shown.getOrNull(i)
        if (d == null) { rv.setViewVisibility(FL[i], View.GONE); rv.setViewVisibility(BL[i], View.GONE); st[i] = -1; continue }
        rv.setViewVisibility(FL[i], View.VISIBLE)
        val bells = bellsOn(ctx) && !scan // en la búsqueda no hay nada que avisar
        rv.setViewVisibility(BL[i], if (bells) View.VISIBLE else View.GONE)
        if (bells) {
            val lit = hasBell(ctx, d.address)
            val tint = if (lit) Color.parseColor(s.on) else grey(s.time) // apagada: el mismo gris que los tachados
            rv.setInt(BL[i], "setColorFilter", tint or 0xFF000000.toInt()) // la transparencia va aparte: en el filtro se mezcla con el blanco del icono
            rv.setInt(BL[i], "setImageAlpha", Color.alpha(tint))
            rv.setContentDescription(BL[i], if (lit) "Aviso activado para ${d.name}" else "Aviso apagado para ${d.name}")
            rv.setOnClickPendingIntent(BL[i], if (!notificationsOn(ctx)) activity(ctx, 300_000 + id * 10 + i,
                Intent(ctx, MainActivity::class.java).putExtra("perms", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            else PendingIntent.getBroadcast(ctx, 0,
                Intent(ctx, WidgetActionReceiver::class.java).setData(Uri.parse("widget://$id/bell$i"))
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra("address", d.address).setAction(ACT_BELL), FLAGS))
        }
        // Emparejado que aún no se encontró (ni conectado ni visto en la búsqueda): cara gris y tachada.
        val lost = !scan && !d.connected && !Scan.isNear(d.address)
        val pairing = d.address == Scan.pairing
        val rssi = d.rssi ?: if (!lost && !d.connected && !scan) Scan.rssiOf(d.address) else null // emparejado cercano: señal de la búsqueda
        val battery = if (d.connected) batteryLevel(ctx, d.address) else null
        val status = when {
            battery != null -> if (rssi != null) "$battery% · $rssi dBm" else "$battery%"
            pairing -> "Emparejando…"
            rssi != null -> "$rssi dBm"
            d.connected -> "●" // conectado sin lectura de señal: solo un punto, tocarlo desconecta
            else -> "Conectar"
        }
        rv.setTextViewText(NA[i], styled(ctx, d.name, true)); rv.setTextColor(NA[i], grey(s.time))
        rv.setTextViewText(SA[i], styled(ctx, "Sin señal")); rv.setTextColor(SA[i], grey(s.sub))
        rv.setTextViewText(NB[i], styled(ctx, d.name)); rv.setTextColor(NB[i], Color.parseColor(s.time))
        rv.setViewVisibility(BB[i], if (rssi != null) View.VISIBLE else View.GONE)
        if (rssi != null) rv.setImageViewBitmap(BB[i], barsBitmap(rssi, Color.parseColor(s.on), Color.parseColor(s.sub)))
        rv.setTextViewText(SB[i], styled(ctx, status))
        rv.setTextColor(SB[i], if (d.connected || pairing) Color.parseColor(s.on) else Color.parseColor(s.sub))
        val want = if (lost) 0 else 1
        if (st[i] != want) { rv.setDisplayedChild(FL[i], want); st[i] = want }
        val click = Intent(ctx, WidgetActionReceiver::class.java).setData(Uri.parse("widget://$id/row$i"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra("address", d.address).putExtra("connected", d.connected)
        rv.setOnClickPendingIntent(FL[i],
            if (!on) null
            else if (scan) PendingIntent.getBroadcast(ctx, 0, click.setAction(ACT_PAIR), FLAGS)
            else if (exp) PendingIntent.getBroadcast(ctx, 0, click.setAction(ACT_DEVICE), FLAGS)
            // Una actividad se abre desde el toque del widget; un receptor no podría abrirla en segundo plano.
            else activity(ctx, 200_000 + id * 10 + i, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
    }
}

/** Gris apagado: el color del tema pero casi sin saturación y semitransparente. */
private fun grey(hex: String): Int {
    val hsv = FloatArray(3); Color.colorToHSV(Color.parseColor(hex), hsv)
    hsv[1] *= 0.15f; hsv[2] = hsv[2].coerceAtMost(0.7f)
    return Color.HSVToColor(0x99, hsv)
}

/** Cuatro barritas redondeadas que crecen; se llenan según la cercanía (rssi), el resto queda tenue. */
private val barsCache = HashMap<Triple<Int, Int, Int>, android.graphics.Bitmap>() // solo hay 4 niveles por tema: no se redibuja en cada refresco

private fun barsBitmap(rssi: Int, on: Int, off: Int): android.graphics.Bitmap {
    val level = when { rssi > -55 -> 4; rssi > -70 -> 3; rssi > -82 -> 2; else -> 1 }
    return synchronized(barsCache) { barsCache.getOrPut(Triple(level, on, off)) { drawBars(level, on, off) } }
}

private fun drawBars(level: Int, on: Int, off: Int): android.graphics.Bitmap {
    val bmp = android.graphics.Bitmap.createBitmap(88, 64, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    for (k in 0..3) {
        p.color = if (k < level) on else (off and 0x00FFFFFF) or 0x66000000
        val h = 16f + 16f * k
        c.drawRoundRect(k * 22f, 64f - h, k * 22f + 16f, 64f, 8f, 8f, p)
    }
    return bmp
}

private val rssiCache = HashMap<String, Pair<Long, Int?>>()

// Batería leída del propio equipo (servicio estándar 0x180F), para los que no se la informan a Android.
private val gattBattery = java.util.concurrent.ConcurrentHashMap<String, Int>()
private fun sig16(id: String) = java.util.UUID.fromString("0000$id-0000-1000-8000-00805f9b34fb")

/** shortcut: la señal de un equipo conectado solo se lee por GATT (equipos con Bluetooth LE); los solo-clásicos quedan sin barras. Se guarda 20 s. */
@SuppressLint("MissingPermission")
private fun connectedRssi(ctx: Context, address: String): Int? {
    synchronized(rssiCache) { rssiCache[address]?.let { if (System.currentTimeMillis() - it.first < 20_000) return it.second } }
    var rssi: Int? = null
    val latch = CountDownLatch(1)
    try {
        val dev = ctx.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(address)
        val gatt = dev.connectGatt(ctx, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) {
                if (state == BluetoothProfile.STATE_CONNECTED) g.readRemoteRssi() else latch.countDown()
            }
            override fun onReadRemoteRssi(g: BluetoothGatt, r: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) rssi = r
                if (!g.discoverServices()) latch.countDown()
            }
            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                val level = g.getService(sig16("180f"))?.getCharacteristic(sig16("2a19"))
                if (level == null || !g.readCharacteristic(level)) latch.countDown()
            }
            @Deprecated("Deprecated in Java") // la variante nueva es de Android 13; esta funciona en todos
            @Suppress("DEPRECATION")
            override fun onCharacteristicRead(g: BluetoothGatt, c: android.bluetooth.BluetoothGattCharacteristic, status: Int) {
                val value = c.value?.firstOrNull()?.toInt()
                if (status == BluetoothGatt.GATT_SUCCESS && value != null && value in 0..100) gattBattery[address] = value
                latch.countDown()
            }
        }, BluetoothDevice.TRANSPORT_LE)
        latch.await(4000, TimeUnit.MILLISECONDS) // señal y después batería
        gatt.disconnect(); gatt.close()
    } catch (e: Exception) { /* sin permiso o sin GATT: sin barras */ }
    synchronized(rssiCache) { rssiCache[address] = System.currentTimeMillis() to rssi }
    return rssi
}

@Volatile private var devCache: Pair<Long, List<Dev>>? = null

/** Consultar los perfiles de conexión tarda (hasta 2 s cada uno): nunca en el hilo principal. Se guarda y se redibuja al llegar. */
private fun cachedDevices(ctx: Context): List<Dev>? {
    val c = devCache
    if (c == null || SystemClock.elapsedRealtime() - c.first > 10_000) reloadDevices(ctx)
    return c?.second
}

@Volatile private var devLoading = false
private fun reloadDevices(ctx: Context) {
    if (devLoading) return
    devLoading = true
    val app = ctx.applicationContext
    thread {
        try { devCache = SystemClock.elapsedRealtime() to queryDevices(app) } finally { devLoading = false }
        renderAll(app)
    }
}

/** Marca la lista como vieja: se sigue mostrando y se vuelve a pedir en segundo plano. */
private fun staleDevices() { devCache = devCache?.let { 0L to it.second } }

@SuppressLint("MissingPermission")
private fun queryDevices(ctx: Context): List<Dev> = try {
    val adapter = ctx.getSystemService(BluetoothManager::class.java).adapter
    if (adapter == null) emptyList()
    else if (!adapter.isEnabled) savedPaired(ctx) // apagado el sistema no da la lista: se usa la última guardada
    else {
        val on = mutableSetOf<String>()
        for (p in PROFILES) withProxy(ctx, adapter, p) { proxy -> on += proxy.connectedDevices.map { it.address } }
        adapter.bondedDevices
            .map { val c = it.address in on || isLinked(it); Dev(it.name ?: it.address, it.address, c, if (c && it.type != BluetoothDevice.DEVICE_TYPE_CLASSIC) connectedRssi(ctx, it.address) else null) }
            .sortedWith(compareByDescending<Dev> { it.connected }.thenBy { it.name.lowercase() })
            .also { l -> listPrefs(ctx).edit().putString("paired", l.joinToString("\n") { it.address + "\t" + it.name }).apply() }
    }
} catch (e: SecurityException) {
    emptyList() // falta el permiso de Bluetooth: la app lo pide al abrirse
}

/** Emparejados conectados ahora, para la lista de la app. Tarda (perfiles y GATT): no llamar en el hilo principal. */
@SuppressLint("MissingPermission")
internal fun connectedSeen(ctx: Context): List<Seen> = try {
    val adapter = ctx.getSystemService(BluetoothManager::class.java).adapter
    queryDevices(ctx).filter { it.connected }.map {
        // Solo los que tienen Bluetooth LE pueden dar señal estando conectados.
        val le = adapter.getRemoteDevice(it.address).type != BluetoothDevice.DEVICE_TYPE_CLASSIC
        val rssi = it.rssi ?: if (le) connectedRssi(ctx, it.address) else null
        Seen(it.address, it.name, rssi?.toFloat() ?: NO_SIGNAL, if (rssi != null) System.currentTimeMillis() else 0L, le)
    }
} catch (e: SecurityException) {
    emptyList()
}

// Los relojes y pulseras se enlazan sin usar los perfiles de audio; solo este método oculto los delata.
// shortcut: si una versión de Android lo bloquea, quedan solo los conectados por audio.
private fun isLinked(device: BluetoothDevice) =
    runCatching { BluetoothDevice::class.java.getMethod("isConnected").invoke(device) as Boolean }.getOrDefault(false)

/** Batería que Android conoce (método oculto, como isConnected) o, si no, la leída del equipo. null si ninguno la da. */
internal fun batteryLevel(ctx: Context, address: String): Int? = runCatching {
    val device = ctx.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(address)
    (BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(device) as Int).takeIf { it in 0..100 }
}.getOrNull() ?: gattBattery[address]

/** Últimos emparejados vistos con el Bluetooth encendido, para mostrarlos con él apagado. */
private fun savedPaired(ctx: Context): List<Dev> =
    listPrefs(ctx).getString("paired", "")!!.lines().filter { it.contains("\t") }.map { val (a, n) = it.split("\t", limit = 2); Dev(n, a, false) }

/** Búsqueda y emparejado de dispositivos nuevos desde el widget; el estado vive en memoria mientras el proceso exista. */
private object Scan {
    private val seen = LinkedHashMap<String, Dev>()
    @Volatile var running = false
    @Volatile var pairing: String? = null

    private val near = HashMap<String, Long>() // direcciones vistas en la última búsqueda (emparejadas o no) y cuándo
    @Synchronized fun found() = seen.values.sortedByDescending { it.rssi }
    @Synchronized fun isNear(address: String) = address in near
    @Synchronized fun nearSince(address: String) = near[address] ?: 0L
    private val rssiNear = HashMap<String, Int>() // última señal mostrada de cada equipo visto
    private val round = HashSet<String>() // vistos en la búsqueda en curso
    @Synchronized fun rssiOf(address: String) = rssiNear[address]
    /** Al abrir la lista se parte de cero: todos en gris hasta que se encuentren. Al actualizar se conserva lo visto, para que no parpadee. */
    @Synchronized fun reset() { near.clear(); rssiNear.clear() }

    /** Marca un equipo como visto; la primera vez redibuja y, un segundo después, vuelve a redibujar para pasar del aviso "Encontrado" al aspecto normal. */
    private fun mark(app: Context, address: String, rssi: Int?) {
        var new: Boolean; var changed = false
        synchronized(this) {
            new = near.putIfAbsent(address, System.currentTimeMillis()) == null
            round += address
            val old = rssiNear[address]
            if (rssi != null && (old == null || kotlin.math.abs(rssi - old) >= 4)) { rssiNear[address] = rssi; changed = true } // solo cambios notables: no redibujar por cada lectura
        }
        if ((new || changed) && listPrefs(app).all.any { it.key.startsWith("list_") && it.value == true }) renderAll(app)
    }

    /** Busca [SCAN_MS] ms y va redibujando los widgets a medida que aparecen equipos. */
    @SuppressLint("MissingPermission")
    fun search(ctx: Context) {
        if (running) return
        val app = ctx.applicationContext
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        if (adapter == null || !adapter.isEnabled) { toast(app, "Enciende el Bluetooth para buscar"); return }
        synchronized(this) { if (running) return; running = true; seen.clear(); round.clear() }
        val rx = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                @Suppress("DEPRECATION")
                val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                mark(app, d.address, i.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt().takeIf { it != Short.MIN_VALUE.toInt() })
                val name = d.name
                if (name.isNullOrBlank() || d.bondState == BluetoothDevice.BOND_BONDED) return
                synchronized(this@Scan) { seen[d.address] = Dev(name, d.address, false, i.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()) }
                renderAll(app)
            }
        }
        app.registerReceiver(rx, IntentFilter(BluetoothDevice.ACTION_FOUND))
        // Los equipos solo-BLE (relojes, rastreadores) no responden a la búsqueda clásica.
        val le = object : ScanCallback() {
            override fun onScanResult(type: Int, r: ScanResult) {
                mark(app, r.device.address, r.rssi)
            }
        }
        val scanner = adapter.bluetoothLeScanner
        try {
            renderAll(app)
            scanner?.startScan(le)
            adapter.startDiscovery()
            Thread.sleep(SCAN_MS)
        } catch (e: SecurityException) {
            toast(app, "Abre la app y concede el permiso de Bluetooth")
        } finally {
            try { adapter.cancelDiscovery(); scanner?.stopScan(le) } catch (e: Exception) { }
            app.unregisterReceiver(rx)
            running = false
            // Lo que no apareció en esta búsqueda vuelve a gris.
            synchronized(this) { near.keys.retainAll(round); rssiNear.keys.retainAll(round) }
            renderAll(app)
        }
    }

    /** Pide emparejar y espera hasta 9 s el resultado; si Android pide confirmar y tarda más, [finishIfBonded] lo cierra después. */
    @SuppressLint("MissingPermission")
    fun pair(ctx: Context, address: String) {
        val app = ctx.applicationContext
        try {
            val device = app.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(address)
            pairing = address
            renderAll(app)
            if (!device.createBond()) throw IllegalStateException()
            repeat(18) {
                Thread.sleep(500)
                if (device.bondState == BluetoothDevice.BOND_BONDED) { finishIfBonded(app); renderAll(app); return }
                if (device.bondState == BluetoothDevice.BOND_NONE && it > 1) throw IllegalStateException()
            }
        } catch (e: Exception) { // SecurityException, IllegalArgumentException o rechazo del sistema
            pairing = null
            toast(app, "No se pudo emparejar. Prueba desde los ajustes de Bluetooth.")
            renderAll(app)
        }
    }

    /** Si el dispositivo que se estaba emparejando ya quedó emparejado, vuelve a la lista de emparejados. */
    @SuppressLint("MissingPermission")
    fun finishIfBonded(ctx: Context) {
        val address = pairing ?: return
        val device = try { ctx.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(address) } catch (e: Exception) { return }
        if (try { device.bondState } catch (e: SecurityException) { return } != BluetoothDevice.BOND_BONDED) return
        pairing = null
        staleDevices()
        closeScans(ctx)
    }
}

/** Abre el servicio del perfil (A2DP o manos libres), ejecuta [block] y lo cierra. */
private fun withProxy(ctx: Context, adapter: BluetoothAdapter, profile: Int, block: (BluetoothProfile) -> Unit) {
    var proxy: BluetoothProfile? = null
    val latch = CountDownLatch(1)
    val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(p: Int, pr: BluetoothProfile) { proxy = pr; latch.countDown() }
        override fun onServiceDisconnected(p: Int) {}
    }
    if (!adapter.getProfileProxy(ctx, listener, profile)) return
    latch.await(2, TimeUnit.SECONDS)
    proxy?.let { try { block(it) } finally { adapter.closeProfileProxy(profile, it) } }
}

/** shortcut: connect()/disconnect() no son API pública; puede fallar o dejar de existir en otra versión de Android. */
@SuppressLint("MissingPermission")
private fun setConnection(ctx: Context, address: String, connect: Boolean): Boolean {
    val adapter = ctx.getSystemService(BluetoothManager::class.java).adapter ?: return false
    val device = try { adapter.getRemoteDevice(address) } catch (e: IllegalArgumentException) { return false }
    var ok = false
    for (p in PROFILES) withProxy(ctx, adapter, p) { proxy ->
        try {
            val m = proxy.javaClass.getMethod(if (connect) "connect" else "disconnect", BluetoothDevice::class.java)
            if (m.invoke(proxy, device) == true) ok = true
        } catch (e: Exception) {
            // método bloqueado o inexistente: se prueba con el otro perfil
        }
    }
    return ok
}

/** (Re)programa el cierre automático de las listas; [on] false lo cancela. */
private fun armClose(ctx: Context, on: Boolean) {
    val pi = PendingIntent.getBroadcast(ctx, 0,
        Intent(ctx, WidgetActionReceiver::class.java).setAction(ACT_AUTO_CLOSE).setData(Uri.parse("widget://all/$ACT_AUTO_CLOSE")), FLAGS)
    val am = ctx.getSystemService(AlarmManager::class.java)
    if (on) am.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + IDLE_CLOSE_MS, pi) else am.cancel(pi)
}

private fun activity(ctx: Context, code: Int, i: Intent) =
    PendingIntent.getActivity(ctx, code, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS)

/** Un intent distinto por widget (dato propio), para que cada uno abra y cierre su lista por separado. */
private fun actionPi(ctx: Context, id: Int, action: String) = PendingIntent.getBroadcast(
    ctx, id,
    Intent(ctx, WidgetActionReceiver::class.java).setAction(action).setData(Uri.parse("widget://$id/$action"))
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
    FLAGS,
)

internal fun renderAll(ctx: Context, btOn: Boolean? = null) {
    val on = btOn ?: ctx.getSystemService(BluetoothManager::class.java).adapter?.isEnabled ?: false
    ALL.forEach { it.draw(ctx, on) }
}

/** "jueves 10 de diciembre" -> "Jueves 10 de Diciembre": mayúscula en día y mes, no en "de". */
private fun dateText(pattern: String) = java.text.SimpleDateFormat(pattern, Locale.getDefault()).format(java.util.Date())
    .split(" ").joinToString(" ") { w -> if (w.length > 2 && w[0].isLetter()) w.replaceFirstChar { it.titlecase(Locale.getDefault()) } else w }

private fun build(ctx: Context, s: WStyle, on: Boolean, id: Int): RemoteViews {
    // App de clima de Google, Samsung, Xiaomi o Motorola; si ninguna abre, AccuWeather web con la ubicación guardada.
    val loc = ctx.getSharedPreferences("loc", 0)
    val accu = WEATHER_APPS.firstNotNullOfOrNull { ctx.packageManager.getLaunchIntentForPackage(it) }
        ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://www.accuweather.com/es/search-locations?query=" +
            if (loc.contains("lat")) "${loc.getFloat("lat", 0f)},${loc.getFloat("lon", 0f)}" else Uri.encode(loc.getString("place", "") ?: "")))
    val layouts = if (s.layout == R.layout.widget_plain) PLAIN else CARD
    return RemoteViews(ctx.packageName, layouts[widgetFont(ctx)]).apply {
        // Patrón según el idioma del teléfono (en español: "miércoles, 9 de diciembre").
        val datePattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM").replace(",", "")
        setTextViewText(R.id.date, dateText(datePattern))
        setTextViewText(R.id.weather, styled(ctx, ctx.getSharedPreferences("loc", 0).getString("weather", "Sin datos")!!))

        s.bg?.let { background(ctx, it, s.glass) }
        setTextColor(R.id.time, Color.parseColor(s.time))
        setTextViewTextSize(R.id.time, TypedValue.COMPLEX_UNIT_SP, s.timeSp)
        setTextColor(R.id.date, Color.parseColor(s.sub))
        setTextColor(R.id.weather, Color.parseColor(s.sub))
        // Bluetooth encendido: símbolo de color; apagado: símbolo tachado.
        setInt(R.id.bt_on, "setColorFilter", Color.parseColor(s.on))
        setInt(R.id.bt_off, "setColorFilter", Color.parseColor(s.label))
        setViewVisibility(R.id.bt_on, if (on) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.bt_off, if (on) View.GONE else View.VISIBLE)
        setInt(R.id.list_btn, "setColorFilter", Color.parseColor(s.sub))
        // Sin acceso a Bluetooth se ocultan los dos botones (INVISIBLE deja el clima centrado). Se pone también VISIBLE:
        // el launcher reutiliza las vistas y no restablece solo lo que antes se ocultó.
        val vis = if (btAccess(ctx)) View.VISIBLE else View.INVISIBLE
        setViewVisibility(R.id.bt_toggle, vis)
        setViewVisibility(R.id.list_btn, vis)

        setOnClickPendingIntent(R.id.time, activity(ctx, 1, Intent(AlarmClock.ACTION_SHOW_ALARMS)))
        setOnClickPendingIntent(R.id.date, activity(ctx, 2, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)))
        setOnClickPendingIntent(R.id.weather, activity(ctx, 3, accu))
        setOnClickPendingIntent(R.id.bt_toggle, PendingIntent.getBroadcast(ctx, 5, Intent(ctx, BtToggleReceiver::class.java), FLAGS))
        setOnClickPendingIntent(R.id.list_btn, actionPi(ctx, id, ACT_LIST_OPEN))
    }
}

/** Vista de emparejados, dentro del mismo widget; la X vuelve al reloj. */
private fun buildList(ctx: Context, s: WStyle, id: Int, on: Boolean, scan: Boolean, cap: Int, rows: List<Dev>?): RemoteViews =
    RemoteViews(ctx.packageName, LIST[widgetFont(ctx)]).apply {
        // el widget Mínimo no tiene caja: la lista necesita fondo
        if (s.bg != null) background(ctx, s.bg, s.glass) else background(ctx, R.drawable.widget_bg_e, 0.8f)
        setTextColor(R.id.title, Color.parseColor(s.time))
        setTextColor(R.id.empty, Color.parseColor(s.sub))
        val exp = pairingExperimental(ctx)
        setTextViewText(R.id.title, styled(ctx, if (scan) "Disponibles" else "Emparejados").let { t ->
            if (on) t else SpannableString("$t  Apagado").apply { // etiqueta junto al título: la lista sigue visible pero sin acciones
                setSpan(ForegroundColorSpan(Color.parseColor("#F2B36B")), t.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(RelativeSizeSpan(.75f), t.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        })
        setInt(R.id.close, "setColorFilter", Color.parseColor(s.sub))
        setInt(R.id.back, "setColorFilter", Color.parseColor(s.sub))
        setInt(R.id.add, "setColorFilter", Color.parseColor(s.on))
        setViewVisibility(R.id.back, if (scan) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.add, if (scan) View.GONE else View.VISIBLE)
        setViewVisibility(R.id.refresh, if (!on) View.GONE else View.VISIBLE)
        setInt(R.id.refresh, "setColorFilter", Color.parseColor(s.sub))
        setInt(R.id.refresh, "setImageAlpha", if (Scan.running) 90 else 255) // mientras busca queda tenue
        setOnClickPendingIntent(R.id.refresh, actionPi(ctx, id, ACT_REFRESH))
        setOnClickPendingIntent(R.id.close, actionPi(ctx, id, ACT_LIST_CLOSE))
        setOnClickPendingIntent(R.id.back, actionPi(ctx, id, ACT_SCAN_CLOSE))
        // Con el modo experimental apagado, el + abre el emparejado del sistema en vez de buscar dentro del widget.
        setInt(R.id.add, "setImageAlpha", if (on) 255 else 70)
        setOnClickPendingIntent(
            R.id.add,
            if (!on) null
            else if (exp) actionPi(ctx, id, ACT_SCAN_OPEN)
            else activity(ctx, 100_000 + id, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)),
        )
        fillRows(this, ctx, s, id, on, scan, cap, rows)
    }

/** Con "ubicación todo el tiempo" el widget se ubica solo; si no, o si falla, queda la última que guardó la app. */
@SuppressLint("MissingPermission") // bgLocation y el catch de SecurityException lo cubren
private fun updateLocation(ctx: Context, prefs: SharedPreferences) {
    if (prefs.getBoolean("manual", false) || !bgLocation(ctx)) return
    try {
        val lm = ctx.getSystemService(android.location.LocationManager::class.java)
        val providers = lm.getProviders(true)
        var found: android.location.Location? = null
        // shortcut: antes de Android 11 solo se usa la última lectura del teléfono; pedir una nueva allí si hiciera falta.
        if (android.os.Build.VERSION.SDK_INT >= 30) listOf("fused", "network").firstOrNull { it in providers }?.let { provider ->
            val done = java.util.concurrent.CountDownLatch(1)
            val cancel = android.os.CancellationSignal()
            lm.getCurrentLocation(provider, cancel, { it.run() }) { found = it; done.countDown() }
            if (!done.await(4, java.util.concurrent.TimeUnit.SECONDS)) cancel.cancel()
        }
        val loc = found ?: providers.mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time } ?: return
        prefs.edit().putFloat("lat", loc.latitude.toFloat()).putFloat("lon", loc.longitude.toFloat()).apply()
    } catch (e: SecurityException) { // permiso de ubicación quitado: se usa la guardada
    }
}

/** Consulta Open-Meteo (sin clave) con la última ubicación guardada por la app y deja el texto en preferencias. */
private fun fetchWeather(ctx: Context) {
    val prefs = ctx.getSharedPreferences("loc", 0)
    updateLocation(ctx, prefs)
    if(!prefs.contains("lat")) {
        prefs.edit().putString("weather", "Sin ubicación").apply()
        return
    }
    try {
        val lat = prefs.getFloat("lat", 0f)
        val lon = prefs.getFloat("lon", 0f)
        // La unidad depende del país donde estás (no del idioma del teléfono, que puede estar en inglés de EE. UU. estando en otro país).
        val manual = prefs.getBoolean("manual", false) // ciudad escrita en Ajustes: se conserva su nombre
        val geo = if (manual) null else geocode(ctx, lat, lon)
        val place = if (manual) prefs.getString("place", null)
        else geo?.first ?: typedPlace(prefs, lat, lon) ?: if (geo == null) prefs.getString("place", null) else null
        val country = if (manual) prefs.getString("cc", null) else geo?.second ?: prefs.getString("cc", null)
        val f = if (country != null) country in FAHRENHEIT_COUNTRIES
        else LocalePreferences.getTemperatureUnit() == LocalePreferences.TemperatureUnit.FAHRENHEIT
        val url = URL(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,is_day" +
                if (f) "&temperature_unit=fahrenheit" else ""
        )
        val conn = (url.openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000 }
        val cur = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).getJSONObject("current")
        val text = "${icon(cur.getInt("weather_code"), cur.optInt("is_day", 1) == 1)} ${cur.getDouble("temperature_2m").roundToInt()}°${if (f) "F" else "C"}" +
            (place?.let { " · $it" } ?: "")
        prefs.edit().putString("weather", text).putString("place", place).putString("cc", country).apply()
    } catch (e: Exception) {
        // sin red: se queda el último clima guardado
    }
}

/** Ciudad escrita por el usuario (Open-Meteo, sin clave; solo se envía el nombre). Vacía = vuelve a usar la ubicación del teléfono. Devuelve el mensaje a mostrar. */
internal fun setManualCity(ctx: Context, name: String): String {
    val prefs = ctx.getSharedPreferences("loc", 0)
    if (name.isBlank()) { prefs.edit().remove("manual").remove("city").apply(); Widgets.refresh(ctx); return "Se usa la ubicación del teléfono" }
    return try {
        val url = URL("https://geocoding-api.open-meteo.com/v1/search?count=1&language=${Locale.getDefault().language}&name=${Uri.encode(name)}")
        val conn = (url.openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000 }
        val r = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optJSONArray("results")?.optJSONObject(0)
            ?: return "No se encontró esa ciudad"
        prefs.edit().putBoolean("manual", true).putString("city", name).putString("place", r.optString("name"))
            .putString("cc", r.optString("country_code").takeIf { it.isNotBlank() })
            .putFloat("lat", r.getDouble("latitude").toFloat()).putFloat("lon", r.getDouble("longitude").toFloat()).apply()
        Widgets.refresh(ctx)
        "Clima de ${r.optString("name")}"
    } catch (e: Exception) { "Sin conexión" }
}

/** Países que usan Fahrenheit (códigos ISO). */
private val WEATHER_APPS = listOf("com.google.android.apps.weather", "com.sec.android.daemonapp", "com.miui.weather2", "com.motorola.weather")
private val FAHRENHEIT_COUNTRIES = setOf("US", "BS", "BZ", "KY", "PW", "LR", "PR", "GU", "VI", "AS", "MP", "FM", "MH")

/** Localidad y país con el buscador de Android. null si falló (p. ej. sin red); nombre null si el teléfono no sabe darlo. */
@Suppress("DEPRECATION") // la variante nueva es de Android 13; esta ya se llama fuera del hilo principal
internal fun geocode(ctx: Context, lat: Float, lon: Float): Pair<String?, String?>? = try {
    val a = if (Geocoder.isPresent()) Geocoder(ctx).getFromLocation(lat.toDouble(), lon.toDouble(), 1)?.firstOrNull() else null
    (a?.locality ?: a?.subAdminArea ?: a?.adminArea) to a?.countryCode
} catch (e: Exception) {
    null
}

/** Nombre que escribió el usuario donde Android no dio ninguno; vale a unos 20 km de donde lo escribió. */
internal fun typedPlace(prefs: SharedPreferences, lat: Float, lon: Float): String? = prefs.getString("typed", null)
    ?.takeIf { abs(lat - prefs.getFloat("typedLat", 0f)) < 0.2f && abs(lon - prefs.getFloat("typedLon", 0f)) < 0.2f }

private fun icon(code: Int, day: Boolean = true) = when (code) {
    0 -> if (day) "☀️" else "🌙"
    1, 2 -> if (day) "🌤️" else "☁️"
    3 -> "☁️"
    45, 48 -> "🌫️"
    in 51..67 -> "🌧️"
    in 80..82 -> if (day) "🌦️" else "🌧️" // chaparrones; 🌦️ lleva sol, de noche no
    in 71..77, 85, 86 -> "❄️"
    in 95..99 -> "⛈️"
    else -> "🌡️"
}
