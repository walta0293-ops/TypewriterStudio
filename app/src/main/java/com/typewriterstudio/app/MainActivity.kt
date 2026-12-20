package com.typewriterstudio.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.media.AudioManager
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.media.audiofx.PresetReverb
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.media.ToneGenerator
import android.os.Bundle
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.MetricAffectingSpan
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.pow
import kotlin.math.tan
import kotlin.random.Random

data class Note(val id: Long, val title: String, val body: String, val date: Long, val paper: Int, val font: Int = 0, val ink: Int = 0, val sign: Boolean = false)

/** intensity 0.1..1 | spread = cone angle in degrees | reach = cone length in % of page height */
data class Lamp(val on: Boolean = true, val intensity: Float = .8f, val spread: Float = 140f, val reach: Float = 220f)

private const val MAX_CHARS = 20000
private const val BELL_AT = 34

private class FontStyle(val ar: String, val en: String, var typeface: Typeface,
                        val remoteFile: String? = null, val urls: List<String> = emptyList(), var ready: Boolean = true, val group: Int = 0)

private class RemoteFont(val ar: String, val en: String, val file: String, val urls: List<String>, val fallback: Typeface, val group: Int = 0)

/** Kufi and Uthmani (Quranic naskh) styles. Files are looked up in assets/fonts first, then in the app's private
 *  storage, and are downloaded once from Google Fonts (SIL OFL) the first time the user taps them. */
private fun remoteFonts(): List<RemoteFont> {
    fun u(path: String) = listOf("https://raw.githubusercontent.com/google/fonts/main/ofl/$path", "https://cdn.jsdelivr.net/gh/google/fonts@main/ofl/$path")
    return listOf(
        RemoteFont("كوفي · ريم", "Kufi · Reem", "ReemKufi.ttf", u("reemkufi/ReemKufi%5Bwght%5D.ttf"), Typeface.create("sans-serif-condensed", Typeface.BOLD)),
        RemoteFont("كوفي · نوتو", "Kufi · Noto", "NotoKufiArabic.ttf", u("notokufiarabic/NotoKufiArabic%5Bwght%5D.ttf"), Typeface.create("sans-serif-medium", Typeface.NORMAL)),
        RemoteFont("عثماني · أميري قرآن", "Uthmani · Amiri Quran", "AmiriQuran.ttf", u("amiriquran/AmiriQuran-Regular.ttf"), Typeface.SERIF),
        RemoteFont("عثماني · شهرزاد", "Uthmani · Scheherazade", "ScheherazadeNew.ttf", u("scheherazadenew/ScheherazadeNew-Regular.ttf"), Typeface.SERIF)
    )
}

private val fontGroups = listOf(
    "كوفي وعثماني" to "KUFI & UTHMANI",
    "النسخ" to "NASKH",
    "الرقعة والثلث والديواني (أقرب المتاح مجاناً)" to "RUQAA · THULUTH · DIWANI (CLOSEST FREE)",
    "التعليق والنستعليق" to "TALIQ & NASTALIQ",
    "كوفي إضافي" to "MORE KUFI",
    "حرّة وحديثة" to "FREE & MODERN",
    "طباعية ورقمية" to "PRINT & DIGITAL"
)

/** More Arabic styles (all SIL OFL, from Google Fonts). Downloaded on demand like the ones above; groups = fontGroups. */
private fun moreRemoteFonts(): List<RemoteFont> {
    fun u(path: String) = listOf("https://raw.githubusercontent.com/google/fonts/main/ofl/$path", "https://cdn.jsdelivr.net/gh/google/fonts@main/ofl/$path")
    val serif = Typeface.SERIF
    val hand = Typeface.create("cursive", Typeface.NORMAL)
    val sans = Typeface.SANS_SERIF
    val bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    fun f(g: Int, ar: String, en: String, file: String, path: String, fb: Typeface) = RemoteFont(ar, en, file, u(path), fb, g)
    return listOf(
        f(1, "نسخ · نوتو", "Naskh · Noto", "NotoNaskhArabic.ttf", "notonaskharabic/NotoNaskhArabic%5Bwght%5D.ttf", serif),
        f(1, "نسخ · أميري", "Naskh · Amiri", "Amiri-Regular.ttf", "amiri/Amiri-Regular.ttf", serif),
        f(1, "نسخ · أميري عريض", "Naskh · Amiri Bold", "Amiri-Bold.ttf", "amiri/Amiri-Bold.ttf", serif),
        f(1, "نسخ · لطيف", "Naskh · Lateef", "Lateef-Regular.ttf", "lateef/Lateef-Regular.ttf", serif),
        f(1, "نسخ · هرمتان", "Naskh · Harmattan", "Harmattan-Regular.ttf", "harmattan/Harmattan-Regular.ttf", sans),
        f(1, "نسخ · مركزي", "Naskh · Markazi", "MarkaziText.ttf", "markazitext/MarkaziText%5Bwght%5D.ttf", serif),
        f(2, "رقعة · عارف", "Ruqaa · Aref", "ArefRuqaa-Regular.ttf", "arefruqaa/ArefRuqaa-Regular.ttf", hand),
        f(2, "ثلث (قريب) · ميرزا", "Thuluth-like · Mirza", "Mirza-Regular.ttf", "mirza/Mirza-Regular.ttf", serif),
        f(2, "ديواني (قريب) · كاتبة", "Diwani-like · Katibeh", "Katibeh-Regular.ttf", "katibeh/Katibeh-Regular.ttf", hand),
        f(2, "ديواني جلي (قريب) · رقّاص", "Jali Diwani-like · Rakkas", "Rakkas-Regular.ttf", "rakkas/Rakkas-Regular.ttf", bold),
        f(2, "طغراء وإجازة (قريب) · فايبز", "Tughra / Ijaza-like · Vibes", "Vibes-Regular.ttf", "vibes/Vibes-Regular.ttf", hand),
        f(3, "تعليق · نوتو نستعليق", "Taliq · Noto Nastaliq", "NotoNastaliqUrdu.ttf", "notonastaliqurdu/NotoNastaliqUrdu%5Bwght%5D.ttf", hand),
        f(3, "نستعليق · گلزار", "Nastaliq · Gulzar", "Gulzar-Regular.ttf", "gulzar/Gulzar-Regular.ttf", hand),
        f(4, "كوفي · كوفام", "Kufi · Kufam", "Kufam.ttf", "kufam/Kufam%5Bwght%5D.ttf", bold),
        f(4, "كوفي · ريم فن", "Kufi · Reem Fun", "ReemKufiFun.ttf", "reemkufifun/ReemKufiFun%5Bwght%5D.ttf", bold),
        f(4, "كوفي زخرفي · بلاكا", "Kufi deco · Blaka", "Blaka-Regular.ttf", "blaka/Blaka-Regular.ttf", bold),
        f(5, "حر · لاليزار", "Free · Lalezar", "Lalezar-Regular.ttf", "lalezar/Lalezar-Regular.ttf", bold),
        f(5, "حر · جمهورية", "Free · Jomhuria", "Jomhuria-Regular.ttf", "jomhuria/Jomhuria-Regular.ttf", bold),
        f(5, "حر · ليمونادا", "Free · Lemonada", "Lemonada.ttf", "lemonada/Lemonada%5Bwght%5D.ttf", sans),
        f(5, "حر · مرحى", "Free · Marhey", "Marhey.ttf", "marhey/Marhey%5Bwght%5D.ttf", sans),
        f(5, "حر · المسيري", "Free · El Messiri", "ElMessiri.ttf", "elmessiri/ElMessiri%5Bwght%5D.ttf", serif),
        f(6, "القاهرة", "Cairo", "Cairo.ttf", "cairo/Cairo%5Bslnt%2Cwght%5D.ttf", sans),
        f(6, "تجوّل", "Tajawal", "Tajawal-Regular.ttf", "tajawal/Tajawal-Regular.ttf", sans),
        f(6, "المراعي", "Almarai", "Almarai-Regular.ttf", "almarai/Almarai-Regular.ttf", sans),
        f(6, "تشانغا", "Changa", "Changa.ttf", "changa/Changa%5Bwght%5D.ttf", sans),
        f(6, "مدى", "Mada", "Mada.ttf", "mada/Mada%5Bwght%5D.ttf", sans),
        f(6, "نوتو سانس عربي", "Noto Sans Arabic", "NotoSansArabic.ttf", "notosansarabic/NotoSansArabic%5Bwdth%2Cwght%5D.ttf", sans),
        f(6, "آي بي إم بلكس", "IBM Plex Arabic", "IBMPlexSansArabic-Regular.ttf", "ibmplexsansarabic/IBMPlexSansArabic-Regular.ttf", sans),
        f(5, "حر · بالو", "Free · Baloo Bhaijaan", "BalooBhaijaan2.ttf", "baloobhaijaan2/BalooBhaijaan2%5Bwght%5D.ttf", bold),
        f(6, "الإسكندرية", "Alexandria", "Alexandria.ttf", "alexandria/Alexandria%5Bwght%5D.ttf", sans),
        f(6, "روبيك", "Rubik Arabic", "Rubik.ttf", "rubik/Rubik%5Bwght%5D.ttf", sans)
    )
}

private fun downloadFontFile(context: Context, name: String, urls: List<String>): Boolean {
    val dir = File(context.filesDir, "fonts").apply { mkdirs() }
    val tmp = File(dir, "$name.part"); val target = File(dir, name)
    for (u in urls) {
        try {
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = 10000; c.readTimeout = 30000; c.instanceFollowRedirects = true
            if (c.responseCode != 200) continue
            c.inputStream.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
            val head = ByteArray(4); tmp.inputStream().use { it.read(head) }
            val magic = String(head, Charsets.ISO_8859_1)
            val isFont = magic == "OTTO" || magic == "true" || (head[0] == 0.toByte() && head[1] == 1.toByte() && head[2] == 0.toByte() && head[3] == 0.toByte())
            if (tmp.length() > 20000 && isFont) { tmp.renameTo(target); return true }
        } catch (_: Exception) {}
    }
    tmp.delete()
    return false
}

/** The first 6 keep their old order so saved letters stay compatible. Extra fonts: drop .ttf/.otf into assets/fonts. */
private val arabicFontNames = mapOf(
    "dejavusansmono" to "آلة كاتبة عربية", "dejavusans" to "ديجافو سانس", "freeserif" to "نسخ كلاسيكي", "freemono" to "فري مونو",
    "amiri" to "أميري", "cairo" to "القاهرة", "tajawal" to "تجوّل", "almarai" to "المراعي", "arefruqaa" to "عارف رقعة",
    "lateef" to "لطيف", "harmattan" to "هرمتان", "reemkufi" to "ريم كوفي", "katibeh" to "كاتبة", "scheherazade" to "شهرزاد",
    "markazi" to "مركزي", "elmessiri" to "المسيري", "mada" to "مدى", "changa" to "تشانغا",
    "thuluth" to "ثلث", "thulth" to "ثلث", "naskh" to "نسخ", "nasakh" to "نسخ", "ruqaa" to "رقعة", "ruqah" to "رقعة", "riqa" to "رقعة",
    "diwani" to "ديواني", "jali" to "ديواني جلي", "taliq" to "تعليق", "nastaliq" to "نستعليق", "kufi" to "كوفي", "maghribi" to "مغربي",
    "andalusi" to "أندلسي", "muhaqqaq" to "محقق", "rayhani" to "ريحاني", "ijaza" to "إجازة", "tughra" to "طغراء", "tughrah" to "طغراء"
)

private fun buildFonts(context: Context): List<FontStyle> {
    if (arabicFace == null) arabicFace = try { Typeface.createFromAsset(context.assets, "fonts/DejaVuSans.ttf") } catch (_: Exception) { null }
    val sys = listOf(
        FontStyle("آلة كاتبة", "Typewriter", Typeface.MONOSPACE),
        FontStyle("كورير", "Courier", Typeface.create("serif-monospace", Typeface.NORMAL)),
        FontStyle("سيريف", "Serif", Typeface.SERIF),
        FontStyle("سانس", "Sans", Typeface.SANS_SERIF),
        FontStyle("خط يد", "Script", Typeface.create("cursive", Typeface.NORMAL)),
        FontStyle("عفوي", "Casual", Typeface.create("casual", Typeface.NORMAL)),
        FontStyle("آلة عريضة", "Typewriter Bold", Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)),
        FontStyle("سيريف مائل", "Serif Italic", Typeface.create(Typeface.SERIF, Typeface.ITALIC)),
        FontStyle("خفيف", "Light", Typeface.create("sans-serif-light", Typeface.NORMAL)),
        FontStyle("ضيّق", "Condensed", Typeface.create("sans-serif-condensed", Typeface.NORMAL)),
        FontStyle("متوسط", "Medium", Typeface.create("sans-serif-medium", Typeface.NORMAL)),
        FontStyle("أسود", "Black", Typeface.create("sans-serif-black", Typeface.NORMAL)),
        FontStyle("نحيف", "Thin", Typeface.create("sans-serif-thin", Typeface.NORMAL)),
        FontStyle("كابس صغيرة", "Small Caps", Typeface.create("sans-serif-smallcaps", Typeface.NORMAL)),
        FontStyle("كورير عريض", "Courier Bold", Typeface.create("serif-monospace", Typeface.BOLD)),
        FontStyle("سانس مائل", "Sans Italic", Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC))
    )
    val custom = try {
        context.assets.list("fonts").orEmpty()
            .filter { (it.endsWith(".ttf", true) || it.endsWith(".otf", true)) && (remoteFonts() + moreRemoteFonts()).none { r -> r.file.equals(it, true) } }.sorted()
            .mapNotNull { f ->
                try {
                    val raw = f.substringBeforeLast('.')
                    val nice = raw.substringBefore('[').replace('_', ' ').replace('-', ' ')
                    val key = raw.lowercase().filter { it.isLetter() }
                    var ar = arabicFontNames.filterKeys { key.startsWith(it) }.maxByOrNull { it.key.length }?.value ?: nice
                    if ("bold" in key) ar += " عريض"
                    if ("italic" in key) ar += " مائل"
                    FontStyle(ar, nice, Typeface.createFromAsset(context.assets, "fonts/$f"))
                } catch (_: Exception) { null }
            }
    } catch (_: Exception) { emptyList() }
    val remote = (remoteFonts() + moreRemoteFonts()).map { r ->
        val tf: Typeface? = try { Typeface.createFromAsset(context.assets, "fonts/${r.file}") } catch (_: Exception) {
            val f = File(context.filesDir, "fonts/${r.file}")
            if (f.exists()) {
                try { Typeface.createFromFile(f) } catch (_: Exception) { null }
            } else null
        }
        FontStyle(r.ar, r.en, tf ?: r.fallback, r.file, r.urls, tf != null, r.group)
    }
    return sys + remote + custom
}

private val fontSizes = listOf(14, 16, 18, 20, 24, 28, 32, 36)
private val paperColors = listOf(Color(0xFFF0E0BD), Color(0xFFE8D4AA), Color(0xFFE5E1D0), Color(0xFFD8DCC7), Color(0xFF3A3833), Color(0xFFE9D3C8))
private val inkColors = listOf(Color(0xFF33241B), Color(0xFF183C55), Color(0xFF6A2822), Color(0xFF1C1C1C), Color(0xFFB8862B), Color(0xFF4A2C6A), Color(0xFFF2E7CF))
private val timerPresets = listOf(0, 3, 5, 10, 30, 60)

private const val STAGE_BG = 0xFF181818

private fun Color.scale(f: Float) = Color((red * f).coerceIn(0f, 1f), (green * f).coerceIn(0f, 1f), (blue * f).coerceIn(0f, 1f), alpha)

/** Wide elliptical shoulders at the top, straight sides, like the sheet in the reference video. */
private val PaperShape = GenericShape { size, _ ->
    val rx = size.width * 0.12f
    val ry = minOf(size.width * 0.35f, size.height * 0.85f)
    moveTo(0f, ry)
    arcTo(Rect(0f, 0f, 2 * rx, 2 * ry), 180f, 90f, false)
    lineTo(size.width - rx, 0f)
    arcTo(Rect(size.width - 2 * rx, 0f, size.width, 2 * ry), 270f, 90f, false)
    lineTo(size.width, size.height)
    lineTo(0f, size.height)
    close()
}

private enum class Tool { Library, Look, Fonts, Run, Lamp, Settings }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent { TypewriterApp(this) }
    }
}

@Composable
fun TypewriterApp(context: Context) {
    val prefs = remember { context.getSharedPreferences("typewriter_studio", Context.MODE_PRIVATE) }
    val fonts = remember { buildFonts(context) }
    var arabic by remember { mutableStateOf(prefs.getBoolean("arabic", true)) }
    var tool by remember { mutableStateOf<Tool?>(null) }
    var expanded by remember { mutableStateOf(true) }
    var body by remember { mutableStateOf(prefs.getString("autosave_body", "") ?: "") }
    var paper by remember { mutableIntStateOf(prefs.getInt("paper", 0)) }
    var ink by remember { mutableIntStateOf(prefs.getInt("ink", 0)) }
    var font by remember { mutableIntStateOf(prefs.getInt("font", 0)) }
    var fsize by remember { mutableIntStateOf(run { val v = prefs.getInt("fsize", 18); if (v in 0..7) fontSizes[v] else v.coerceIn(10, 40) }) }
    var textShadow by remember { mutableFloatStateOf(prefs.getFloat("textShadow", 0f)) }
    var textStretch by remember { mutableFloatStateOf(prefs.getFloat("textStretch", 1f)) }
    var writeMode by remember { mutableIntStateOf(prefs.getInt("writeMode", 0)) }
    var power by remember { mutableFloatStateOf(prefs.getFloat("power", 1f)) }
    var jitter by remember { mutableFloatStateOf(prefs.getFloat("jitter", 0.5f)) }
    var lineGap by remember { mutableFloatStateOf(prefs.getFloat("lineGap", 1.55f)) }
    var runRaise by remember { mutableFloatStateOf(prefs.getFloat("runRaise", 0.14f)) }
    var bgOn by remember { mutableStateOf(prefs.getBoolean("bgOn", true)) }
    var draft by remember { mutableStateOf(prefs.getString("autosave_draft", "") ?: "") }
    var speed by remember { mutableFloatStateOf(prefs.getFloat("speed", 12f)) }
    var timerSec by remember { mutableIntStateOf(prefs.getInt("timerSec", 0)) }
    var clearFirst by remember { mutableStateOf(prefs.getBoolean("clearFirst", true)) }
    var sounds by remember { mutableStateOf(prefs.getBoolean("sounds", true)) }
    var musicStyle by remember { mutableIntStateOf(prefs.getInt("musicStyle", if (prefs.getBoolean("ambience", false)) 0 else -1)) }
    var bgStyle by remember { mutableIntStateOf(prefs.getInt("bgStyle", 0)) }
    var voiceOn by remember { mutableStateOf(prefs.getBoolean("voiceOn", false)) }
    var voiceRate by remember { mutableFloatStateOf(prefs.getFloat("voiceRate", 0.82f)) }
    var voicePitch by remember { mutableFloatStateOf(prefs.getFloat("voicePitch", 0.72f)) }
    var voiceEffect by remember { mutableIntStateOf(prefs.getInt("voiceEffect", 1)) }
    var exporting by remember { mutableStateOf(false) }
    var lamp by remember {
        mutableStateOf(Lamp(prefs.getBoolean("lampOn", true), prefs.getFloat("lampInt", .8f), prefs.getFloat("lampSpread2", 140f), prefs.getFloat("lampReach", 220f)))
    }
    var lastDeleted by remember { mutableStateOf<Note?>(null) }
    var notes by remember { mutableStateOf(loadNotes(prefs)) }
    var playing by remember { mutableStateOf(false) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }

    val scope = rememberCoroutineScope()
    LaunchedEffect(body, draft) { delay(600); prefs.edit().putString("autosave_body", body).putString("autosave_draft", draft).apply() }
    val ttsRef = remember { arrayOfNulls<TextToSpeech>(1) }
    DisposableEffect(Unit) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val ar = engine?.setLanguage(Locale("ar"))
                if (ar == TextToSpeech.LANG_MISSING_DATA || ar == TextToSpeech.LANG_NOT_SUPPORTED) engine?.language = Locale.getDefault()
            }
        }
        ttsRef[0] = engine
        onDispose { try { engine?.stop(); engine?.shutdown() } catch (_: Exception) {} }
    }
    val voicePlayerRef = remember { arrayOfNulls<MediaPlayer>(1) }
    fun playVoiceFile(file: File) {
        try {
            voicePlayerRef[0]?.release()
            val player = MediaPlayer()
            player.setDataSource(file.absolutePath)
            player.prepare()
            val pitchMul = when (voiceEffect) { 3 -> 0.72f; 4 -> 0.85f; 1 -> 0.92f; else -> 1f }
            try { player.playbackParams = player.playbackParams.setPitch(pitchMul) } catch (_: Exception) {}
            val preset = when (voiceEffect) {
                1 -> PresetReverb.PRESET_LARGEHALL
                2 -> PresetReverb.PRESET_LARGEROOM
                3 -> PresetReverb.PRESET_SMALLROOM
                4 -> PresetReverb.PRESET_PLATE
                else -> PresetReverb.PRESET_NONE
            }
            if (preset != PresetReverb.PRESET_NONE) {
                try { PresetReverb(0, player.audioSessionId).apply { this.preset = preset; enabled = true } } catch (_: Exception) {}
            }
            player.setOnCompletionListener { try { it.release() } catch (_: Exception) {} }
            voicePlayerRef[0] = player
            player.start()
        } catch (_: Exception) {}
    }
    fun speakText(text: String) {
        if (text.isBlank()) return
        try {
            val engine = ttsRef[0] ?: return
            engine.setSpeechRate(voiceRate.coerceIn(0.5f, 1.4f))
            engine.setPitch(voicePitch.coerceIn(0.4f, 1.4f))
            // prefer a male Arabic voice when the device offers one
            try {
                val male = engine.voices?.firstOrNull { v ->
                    v.locale.language == "ar" && (v.name.contains("male", true) || v.name.contains("-m-", true) || v.name.endsWith("m", true))
                }
                if (male != null) engine.voice = male
            } catch (_: Exception) {}
            if (voiceEffect == 0) {
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "typewriter-voice")
            } else {
                val file = File(context.cacheDir, "voice_fx.wav")
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { if (id == "typewriter-voice-fx") playVoiceFile(file) }
                    @Deprecated("deprecated") override fun onError(id: String?) {}
                })
                val ok = engine.synthesizeToFile(text, null, file, "typewriter-voice-fx")
                if (ok != TextToSpeech.SUCCESS) engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "typewriter-voice")
            }
        } catch (_: Exception) {}
    }
    DisposableEffect(musicStyle) {
        var player: MediaPlayer? = null
        val asset = when (musicStyle) { 0 -> "audio/sea_piano.ogg"; 1 -> "audio/oud_night.ogg"; 2 -> "audio/rain.ogg"; 3 -> "audio/strings_sad.ogg"; else -> null }
        if (asset != null) { try { val afd = context.assets.openFd(asset); player = MediaPlayer().apply { setDataSource(afd.fileDescriptor, afd.startOffset, afd.length); isLooping = true; setVolume(0.35f, 0.35f); prepare(); start() } } catch (_: Exception) {} }
        onDispose { try { player?.stop(); player?.release() } catch (_: Exception) {} }
    }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val direction = if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    val t: (String, String) -> String = { ar, en -> if (arabic) ar else en }
    val fontIdx = font.coerceIn(0, fonts.size - 1)
    var fontsTick by remember { mutableIntStateOf(0) }
    var downloadingFonts by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val activeTypeface = remember(fontsTick, fontIdx) { fonts[fontIdx].typeface }
    var signed by remember { mutableStateOf(false) }
    var sigStyle by remember { mutableIntStateOf(prefs.getInt("sigStyle", 0)) }
    var sigVersion by remember { mutableIntStateOf(0) }
    var showSigPad by remember { mutableStateOf(false) }
    var sigSize by remember { mutableFloatStateOf(prefs.getFloat("sigSize", 0.56f)) }
    var sigOpacity by remember { mutableFloatStateOf(prefs.getFloat("sigOpacity", 1f)) }
    var sigPos by remember { mutableIntStateOf(prefs.getInt("sigPos", 1)) }
    var sigAtEnd by remember { mutableStateOf(prefs.getBoolean("sigAtEnd", true)) }
    var sigName by remember { mutableStateOf(prefs.getString("sigName", "") ?: "") }
    val sigImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                val input = context.contentResolver.openInputStream(uri)
                val bmp = BitmapFactory.decodeStream(input)
                input?.close()
                if (bmp != null) {
                    val scaled = Bitmap.createScaledBitmap(bmp, 1200, (1200f * bmp.height / bmp.width).toInt().coerceIn(120, 900), true)
                    signatureFile(context).outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    sigVersion++; signed = true
                    Toast.makeText(context, t("حُفظت صورة توقيعك", "Signature image saved"), Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {}
        }
    }
    val sigBitmap = remember(sigVersion) { loadSignatureBitmap(context)?.asImageBitmap() }
    var immersive by remember { mutableStateOf(false) }

    fun selectFont(i: Int) {
        val fs = fonts[i]
        val file = fs.remoteFile
        if (file != null && !fs.ready) {
            if (i in downloadingFonts) return
            downloadingFonts = downloadingFonts + i
            Toast.makeText(context, t("جارٍ تنزيل الخط…", "Downloading font…"), Toast.LENGTH_SHORT).show()
            scope.launch {
                val ok = withContext(Dispatchers.IO) { downloadFontFile(context, file, fs.urls) }
                downloadingFonts = downloadingFonts - i
                if (ok) {
                    try { fs.typeface = Typeface.createFromFile(File(context.filesDir, "fonts/$file")); fs.ready = true } catch (_: Exception) {}
                }
                if (fs.ready) { fontsTick++; font = i; prefs.edit().putInt("font", i).apply() }
                else Toast.makeText(context, t("تعذّر تنزيل الخط، تحقق من الإنترنت وحاول مجدداً", "Could not download the font. Check your connection."), Toast.LENGTH_LONG).show()
            }
        } else { font = i; prefs.edit().putInt("font", i).apply() }
    }

    fun setLamp(l: Lamp) {
        lamp = l
        prefs.edit().putBoolean("lampOn", l.on).putFloat("lampInt", l.intensity).putFloat("lampSpread2", l.spread).putFloat("lampReach", l.reach).apply()
    }
    fun stopRun() { job?.cancel(); job = null; playing = false; countdown = null; try { ttsRef[0]?.stop() } catch (_: Exception) {}; try { voicePlayerRef[0]?.stop() } catch (_: Exception) {} }
    fun startRun() {
        if (draft.isBlank()) return
        job?.cancel()
        playing = true
        if (voiceOn) speakText(draft)
        immersive = true; tool = null
        focusManager.clearFocus()
        keyboard?.hide()
        job = scope.launch {
            try {
                if (timerSec > 0) {
                    for (s in timerSec downTo 1) { countdown = s; delay(1000) }
                    countdown = null
                }
                var acc = if (clearFirst) "" else body
                body = acc
                for ((ca, cb) in clusters(draft)) {
                    val ch = draft.substring(ca, cb)
                    if (acc.length + ch.length > MAX_CHARS) break
                    val prev = acc
                    acc += ch
                    body = acc
                    if (sounds) typeFeedback(prev, acc)
                    val base = 1000f / speed.coerceAtLeast(1f)
                    val extra = when (ch) { "\n" -> 2.5f; ".", "،", "!", "؟", "?", ":" -> 1.7f; " " -> 1.1f; else -> 1f }
                    delay((base * (0.75f + 0.5f * Random.nextFloat()) * extra).toLong().coerceAtLeast(5L))
                }
            } finally { playing = false; countdown = null }
        }
    }
    fun saveLetter() {
        stopRun()
        if (body.isBlank()) return
        val title = body.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.let { safeTake(it, 32) } ?: t("رسالة بلا عنوان", "Untitled letter")
        val n = Note(System.currentTimeMillis(), title, body, System.currentTimeMillis(), paper, font, ink, signed)
        notes = listOf(n) + notes
        saveNotes(prefs, notes)
        body = ""; signed = false
        Toast.makeText(context, t("حُفظت الرسالة في المكتبة", "Saved to library"), Toast.LENGTH_SHORT).show()
    }

    val activity = context as? Activity
    LaunchedEffect(immersive) {
        val win = activity?.window ?: return@LaunchedEffect
        val ctl = WindowCompat.getInsetsController(win, win.decorView)
        if (immersive) {
            ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(WindowInsetsCompat.Type.systemBars())
        } else ctl.show(WindowInsetsCompat.Type.systemBars())
    }
    BackHandler(enabled = immersive) { immersive = false }

    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF8A5735), onPrimary = Color.White, background = Color(STAGE_BG), surface = Color(0xFF1C1A18), onSurface = Color(0xFFF2E5CC))) {
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            Box(Modifier.fillMaxSize().background(Color(STAGE_BG))) {
            if (bgOn) {
                if (bgStyle == 0) {
                    Image(painterResource(R.drawable.bamboo_bg), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Color(0x40101010)))
                } else AnimatedBackground(bgStyle)
            }
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                AnimatedVisibility(visible = !immersive) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${body.length} / $MAX_CHARS", color = Color(0xFF8C8780), fontFamily = FontFamily.Monospace, fontSize = 14.sp, letterSpacing = 2.sp)
                        IconButton(onClick = { saveLetter() }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, t("حفظ", "Save"), tint = Color(0xFF9A958D))
                        }
                    }
                }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    BasicTextField(
                        value = body, readOnly = playing,
                        onValueChange = { if (it.length <= MAX_CHARS) { if (sounds) typeFeedback(body, it); body = it } },
                        modifier = Modifier.size(1.dp).alpha(0f).focusRequester(focusRequester)
                    )
                    if (tool == Tool.Library) {
                        LibraryScreen(notes, t,
                            onOpen = { n -> stopRun(); body = n.body; paper = n.paper; font = n.font; ink = n.ink; signed = n.sign; tool = null },
                            onDelete = { n -> notes = notes.filterNot { it.id == n.id }; saveNotes(prefs, notes); lastDeleted = n },
                            lastDeleted = lastDeleted,
                            onUndo = { n -> notes = (listOf(n) + notes).sortedByDescending { it.date }; saveNotes(prefs, notes); lastDeleted = null },
                            onExport = { n -> exportPdf(context, n, fonts.map { it.typeface }) },
                            onExportPng = { n -> exportPng(context, n, fonts.map { it.typeface }) },
                            onBackup = { backupNotes(context, notes) })
                    } else {
                        Stage(
                            body = body, arabic = arabic, typeface = activeTypeface, fsSp = (fsize.coerceIn(10, 40) * (if (immersive) 1.15f else 1f)).toInt(), immersive = immersive,
                            textShadow = textShadow, textStretch = textStretch, writeMode = writeMode, sigSize = sigSize, sigOpacity = sigOpacity, sigPos = sigPos, sigAtEnd = sigAtEnd,
                            ink = inkColors[ink.coerceIn(0, inkColors.size - 1)], power = power, jitter = jitter, lineMul = lineGap, runRaise = runRaise, paperColor = paperColors[paper.coerceIn(0, paperColors.size - 1)],
                            lamp = lamp, playing = playing, countdown = countdown, signed = signed, onSign = { signed = !signed }, sigBitmap = sigBitmap, sigStyle = sigStyle, sigVersion = sigVersion,
                            onTap = { if (immersive) immersive = false else if (!playing) { focusRequester.requestFocus(); keyboard?.show() } },
                            onLongPress = { setLamp(lamp.copy(on = !lamp.on)) }, t = t
                        )
                    }
                    if (immersive && !playing && countdown == null) {
                        Text(t("اضغط على الورقة للخروج", "Tap the page to exit"), color = Color(0x99F2E3C2), fontSize = 12.sp,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp))
                    }
                }
                AnimatedVisibility(visible = tool != null && tool != Tool.Library && !immersive) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
                        .background(Color(0xF01C1A18)).border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(24.dp))
                        .heightIn(max = 330.dp).verticalScroll(rememberScrollState()).padding(14.dp)) {
                        when (tool) {
                            Tool.Look -> LookPanel(paper, { paper = it; prefs.edit().putInt("paper", it).apply() }, ink, { ink = it; prefs.edit().putInt("ink", it).apply() },
                                power, { power = it; prefs.edit().putFloat("power", it).apply() },
                                jitter, { jitter = it; prefs.edit().putFloat("jitter", it).apply() },
                                bgOn, { bgOn = it; prefs.edit().putBoolean("bgOn", it).apply() },
                                runRaise, { runRaise = it; prefs.edit().putFloat("runRaise", it).apply() }, t, onTemplate = { tpl ->
                                    when (tpl) {
                                        0 -> { paper = 4; ink = 6; fsize = 28 }
                                        1 -> { paper = 0; ink = 0; fsize = 24 }
                                        2 -> { paper = 1; ink = 2; fsize = 24 }
                                        else -> { paper = 5; ink = 5; fsize = 28 }
                                    }
                                    prefs.edit().putInt("paper", paper).putInt("ink", ink).putInt("fsize", fsize).apply()
                                }, bgStyle, { bgStyle = it; bgOn = true; prefs.edit().putInt("bgStyle", it).putBoolean("bgOn", true).apply() }, sigStyle, { sigStyle = it; signed = true; prefs.edit().putInt("sigStyle", it).apply() }, { showSigPad = true },
                                writeMode, { writeMode = it; prefs.edit().putInt("writeMode", it).apply() },
                                sigSize, { sigSize = it; signed = true; prefs.edit().putFloat("sigSize", it).apply() },
                                sigOpacity, { sigOpacity = it; signed = true; prefs.edit().putFloat("sigOpacity", it).apply() },
                                sigPos, { sigPos = it; signed = true; prefs.edit().putInt("sigPos", it).apply() },
                                sigAtEnd, { sigAtEnd = it; prefs.edit().putBoolean("sigAtEnd", it).apply() })
                            Tool.Fonts -> FontsPanel(fonts, arabic, font, { selectFont(it) }, fontsTick, downloadingFonts, fsize, { fsize = it; prefs.edit().putInt("fsize", it).apply() },
                                lineGap, { lineGap = it; prefs.edit().putFloat("lineGap", it).apply() }, t, textShadow, { textShadow = it; prefs.edit().putFloat("textShadow", it).apply() }, textStretch, { textStretch = it; prefs.edit().putFloat("textStretch", it).apply() })
                            Tool.Run -> RunPanel(draft, { if (it.length <= MAX_CHARS) draft = it }, speed, { speed = it; prefs.edit().putFloat("speed", it).apply() },
                                timerSec, { timerSec = it; prefs.edit().putInt("timerSec", it).apply() },
                                clearFirst, { clearFirst = it; prefs.edit().putBoolean("clearFirst", it).apply() },
                                playing, countdown, onRun = { startRun() }, onStop = { stopRun() }, t = t, exporting = exporting,
                                onSpeak = { speakText(draft) },
                                onExportVideo = {
                                    if (!exporting && draft.isNotBlank()) { exporting = true; scope.launch { exportVideo(context, draft, activeTypeface, paperColors[paper.coerceIn(0, paperColors.size - 1)], inkColors[ink.coerceIn(0, inkColors.size - 1)], speed, signed, sigStyle, writeMode, textShadow, textStretch, sigSize, sigOpacity, sigPos); exporting = false } }
                                })
                            Tool.Lamp -> LampPanel(lamp, ::setLamp, arabic)
                            Tool.Settings -> SettingsPanel(sounds, { sounds = it; prefs.edit().putBoolean("sounds", it).apply() }, arabic, { arabic = it; prefs.edit().putBoolean("arabic", it).apply() }, t, musicStyle, { musicStyle = it; prefs.edit().putInt("musicStyle", it).apply() }, voiceOn, { voiceOn = it; prefs.edit().putBoolean("voiceOn", it).apply() }, voiceRate, { voiceRate = it; prefs.edit().putFloat("voiceRate", it).apply() }, voicePitch, { voicePitch = it; prefs.edit().putFloat("voicePitch", it).apply() }, voiceEffect, { voiceEffect = it; prefs.edit().putInt("voiceEffect", it).apply() })
                            else -> {}
                        }
                    }
                }
                AnimatedVisibility(visible = !immersive) { Toolbar(expanded, { expanded = !expanded; if (!expanded) tool = null }, tool,
                    onTool = { tl ->
                        if (tl == Tool.Library) notes = loadNotes(prefs)
                        tool = if (tool == tl) null else tl
                    },
                    lampOn = lamp.on, onLampToggle = { setLamp(lamp.copy(on = !lamp.on)) }) }
            }
            if (showSigPad) {
                SignaturePad(t = t,
                    onCancel = { showSigPad = false },
                    onResetDefault = {
                        try { signatureFile(context).delete() } catch (_: Exception) {}
                        sigVersion++; signed = true; showSigPad = false
                        Toast.makeText(context, t("عاد التوقيع الافتراضي", "Default signature restored"), Toast.LENGTH_SHORT).show()
                    },
                    onPickImage = { showSigPad = false; sigImagePicker.launch("image/*") },
                    sigName = sigName,
                    onSaveName = { name ->
                        if (saveSignatureFromName(context, name, activeTypeface)) {
                            sigName = name; prefs.edit().putString("sigName", name).apply()
                            sigVersion++; signed = true; showSigPad = false
                            Toast.makeText(context, t("حُفظ توقيعك", "Your signature was saved"), Toast.LENGTH_SHORT).show()
                        } else Toast.makeText(context, t("اكتب اسمك أولاً", "Write your name first"), Toast.LENGTH_SHORT).show()
                    },
                    onSave = { strokes, wPx, hPx ->
                        if (saveSignatureBitmap(context, strokes, wPx, hPx)) {
                            sigVersion++; signed = true; showSigPad = false
                            Toast.makeText(context, t("حُفظ توقيعك", "Your signature was saved"), Toast.LENGTH_SHORT).show()
                        } else Toast.makeText(context, t("ارسم توقيعك أولاً", "Draw your signature first"), Toast.LENGTH_SHORT).show()
                    })
            }
            }
        }
    }
}

/** Per-letter (Latin) or per-word (Arabic) ink variation. CharacterStyle - not MetricAffectingSpan - so the text shaper
 *  never splits a run: Arabic letters keep joining. Arabic words get ONE span so their letters stay connected. */
private class InkSpan(private val k: Float, private val shift: Int, private val skew: Float) : CharacterStyle() {
    override fun updateDrawState(tp: TextPaint) {
        tp.alpha = (tp.alpha * k).toInt().coerceIn(40, 255)
        tp.baselineShift += shift
        tp.textSkewX += skew
    }
}

private fun isArabicCh(c: Char): Boolean {
    val x = c.code
    return x in 0x0600..0x06FF || x in 0x0750..0x077F || x in 0x08A0..0x08FF || x in 0xFB50..0xFDFF || x in 0xFE70..0xFEFF
}

/** Grapheme clusters (an emoji, a flag, a skin-tone / ZWJ sequence, a letter + its marks) as [start, end) pairs inside [from, to). */
private fun clusters(text: CharSequence, from: Int = 0, to: Int = text.length): List<Pair<Int, Int>> {
    val out = ArrayList<Pair<Int, Int>>()
    if (to <= from) return out
    try {
        val bi = android.icu.text.BreakIterator.getCharacterInstance()
        bi.setText(text.subSequence(from, to).toString())
        var a = bi.first(); var b = bi.next()
        while (b != android.icu.text.BreakIterator.DONE) { out.add((from + a) to (from + b)); a = b; b = bi.next() }
    } catch (_: Exception) {
        var k = from
        while (k < to) { val n = Character.charCount(Character.codePointAt(text, k)); out.add(k to minOf(k + n, to)); k += n }
    }
    return out
}

private fun isEmojiLike(text: CharSequence, a: Int, b: Int): Boolean {
    var k = a
    while (k < b) {
        val cp = Character.codePointAt(text, k)
        if (cp >= 0x10000 || cp in 0x2190..0x2BFF || cp == 0xFE0F || cp == 0x200D || cp == 0x20E3) return true
        k += Character.charCount(cp)
    }
    return false
}

/** Cut to at most n UTF-16 units without splitting an emoji / surrogate pair. */
private fun safeTake(s: String, n: Int): String {
    if (s.length <= n) return s
    var e = n
    if (e > 0 && Character.isHighSurrogate(s[e - 1])) e--
    return s.substring(0, e)
}

private fun inkSpanned(text: CharSequence, jitter: Float, sizePx: Float): CharSequence {
    val maxShift = sizePx * 0.05f * jitter
    val sp = SpannableString(text)
    fun put(start: Int, end: Int, idx: Int, c: Char) {
        var h = idx * -1640531535 xor (c.code * 40503)
        h = h xor (h ushr 15); h *= 0x2c1b3c6d; h = h xor (h ushr 12)
        val r1 = (h and 0xFF) / 255f; val r2 = ((h shr 8) and 0xFF) / 255f; val r3 = ((h shr 16) and 0xFF) / 255f
        sp.setSpan(InkSpan(1f - 0.45f * jitter * r1, Math.round((r2 * 2f - 1f) * maxShift), (r3 * 2f - 1f) * 0.08f * jitter), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    var i = 0
    while (i < text.length) {
        if (text[i].isWhitespace()) { i++; continue }
        var e = i; var arabic = false
        while (e < text.length && !text[e].isWhitespace()) { if (isArabicCh(text[e])) arabic = true; e++ }
        if (arabic) put(i, e, i, text[i]) else for ((a, b) in clusters(text, i, e)) { if (!isEmojiLike(text, a, b)) put(a, b, a, text[a]) }
        i = e
    }
    return sp
}

/** Monospace fonts give every Arabic glyph the same fixed width, so the letters can't touch (broken joining).
 *  For those fonts the Arabic runs are drawn with a proportional Arabic font; Latin text keeps the typewriter face. */
private var arabicFace: Typeface? = null
private val monoCache = java.util.WeakHashMap<Typeface, Boolean>()

private fun isMonoTf(tf: Typeface): Boolean = monoCache.getOrPut(tf) {
    val p = Paint().apply { typeface = tf; textSize = 100f }
    val a = p.measureText("i"); val b = p.measureText("W")
    a > 0f && kotlin.math.abs(a - b) < 0.5f
}

private class ArabicFaceSpan(private val face: Typeface) : MetricAffectingSpan() {
    override fun updateMeasureState(tp: TextPaint) { tp.typeface = face }
    override fun updateDrawState(tp: TextPaint) { tp.typeface = face }
}

private fun applyArabicFace(text: CharSequence, tf: Typeface): CharSequence {
    val face = arabicFace ?: return text
    if (text.isEmpty() || !isMonoTf(tf) || text.none { isArabicCh(it) }) return text
    val sp = if (text is SpannableString) text else SpannableString(text)
    var i = 0
    while (i < sp.length) {
        if (!isArabicCh(sp[i])) { i++; continue }
        var j = i; var lastAr = i
        while (j < sp.length && !(sp[j] in 'a'..'z' || sp[j] in 'A'..'Z')) { if (isArabicCh(sp[j])) lastAr = j; j++ }
        sp.setSpan(ArabicFaceSpan(face), i, lastAr + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        i = lastAr + 1
    }
    return sp
}

private fun buildLayout(text: CharSequence, tf: Typeface, sizePx: Float, width: Int, color: Int, alpha: Float, jitter: Float = 0f, lineMul: Float = 1.55f, shadow: Float = 0f, stretch: Float = 1f): StaticLayout {
    val styled = applyArabicFace(if (jitter > 0.02f && text.isNotEmpty()) inkSpanned(text, jitter, sizePx) else text, tf)
    val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = tf; textSize = sizePx; this.color = color
        this.alpha = (255 * alpha).toInt().coerceIn(70, 255)
        textScaleX = stretch.coerceIn(0.7f, 1.8f)
        if (shadow > 0.01f) setShadowLayer(sizePx * 0.22f * shadow, sizePx * 0.06f * shadow, sizePx * 0.10f * shadow, 0xAA000000.toInt())
    }
    return StaticLayout.Builder.obtain(styled, 0, styled.length, p, width)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, lineMul).setIncludePad(false).build()
}

@Composable
private fun Stage(
    body: String, arabic: Boolean, typeface: Typeface, fsSp: Int, ink: Color, power: Float, jitter: Float, lineMul: Float, runRaise: Float, paperColor: Color,
    lamp: Lamp, playing: Boolean, countdown: Int?, signed: Boolean, onSign: () -> Unit, immersive: Boolean, onTap: () -> Unit, onLongPress: () -> Unit, t: (String, String) -> String, sigBitmap: ImageBitmap? = null, sigStyle: Int = 0, sigVersion: Int = 0, textShadow: Float = 0f, textStretch: Float = 1f, writeMode: Int = 0, sigSize: Float = 0.56f, sigOpacity: Float = 1f, sigPos: Int = 1, sigAtEnd: Boolean = true
) {
    val density = LocalDensity.current
    val tap by rememberUpdatedState(onTap)
    val long by rememberUpdatedState(onLongPress)
    val strike = remember { Animatable(0f) }
    val defaultSig = ImageBitmap.imageResource(R.drawable.signature)
    val sigBmp = sigBitmap ?: defaultSig
    val reveal = remember { Animatable(if (signed) 1f else 0f) }
    LaunchedEffect(signed, sigStyle, sigVersion, playing, sigAtEnd) {
        if (signed && !(sigAtEnd && playing)) {
            reveal.snapTo(0f)
            val dur = when (sigStyle) { 2 -> 650; 1 -> 1400; 3 -> 1100; else -> 1900 }
            val ease = if (sigStyle == 2) CubicBezierEasing(0.34f, 1.4f, 0.64f, 1f) else LinearOutSlowInEasing
            reveal.animateTo(1f, tween(dur, easing = ease))
        } else reveal.snapTo(0f)
    }
    LaunchedEffect(body.length) { strike.snapTo(1f); strike.animateTo(0f, tween(110)) }
    var recent by remember { mutableStateOf(false) }
    LaunchedEffect(body.length) { if (body.isNotEmpty()) { recent = true; delay(700); recent = false } }
    val blink by rememberInfiniteTransition(label = "blink").animateFloat(0.15f, 1f, infiniteRepeatable(tween(550), RepeatMode.Reverse), label = "b")

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat()
        val marginPx = with(density) { 28.dp.toPx() }
        val capHalf = with(density) { 62.dp.toPx() }
        val textW = (wPx - 2 * marginPx).toInt().coerceAtLeast(60)
        val sizePx = with(density) { fsSp.sp.toPx() }
        val inkArgb = ink.scale(0.7f).toArgb()
        val layout = remember(body, typeface, sizePx, textW, inkArgb, power, jitter, lineMul, textShadow, textStretch) { buildLayout(body, typeface, sizePx, textW, inkArgb, power, jitter, lineMul, textShadow, textStretch) }
        val hint = t("اضغط هنا وابدأ الكتابة…", "Tap here and start typing…")
        val hintLayout = remember(hint, typeface, sizePx, textW, inkArgb, lineMul) { buildLayout(hint, typeface, sizePx, textW, inkArgb, 0.55f, 0f, lineMul) }

        val last = layout.lineCount - 1
        val lineEmpty = layout.getLineStart(last) == layout.getLineEnd(last)
        val rtlLine = when {
            body.isEmpty() -> arabic
            lineEmpty && last > 0 -> layout.getParagraphDirection(last - 1) == Layout.DIR_RIGHT_TO_LEFT
            else -> layout.getParagraphDirection(last) == Layout.DIR_RIGHT_TO_LEFT
        }
        val lx = when {
            lineEmpty -> if (rtlLine) textW.toFloat() else 0f
            rtlLine -> layout.getLineLeft(last)
            else -> layout.getLineRight(last)
        }
        val nearEnd = body.isNotEmpty() && (if (rtlLine) lx < textW * 0.12f else lx > textW * 0.88f)
        val targetX = (marginPx + lx).coerceIn(capHalf, (wPx - capHalf).coerceAtLeast(capHalf))
        val cx = animateFloatAsState(targetX, tween(110), label = "cx")

        // page full -> the rail / carriage / type-bar slide to the middle of the screen; the text stays right above it
        val padPx = with(density) { 18.dp.toPx() }
        val sigGapPx = if (signed) wPx * sigSize * sigBmp.height / sigBmp.width + with(density) { 40.dp.toPx() } else 0f
        val fullPaperH = constraints.maxHeight.toFloat() - with(density) { (66 + (if (immersive) 0 else 46)).dp.toPx() }
        val pageFull = body.isNotEmpty() && layout.height > fullPaperH - padPx - sigGapPx - fullPaperH * 0.10f
        val lowerW by animateFloatAsState(if (pageFull && !immersive) 1f else 0.001f, tween(500), label = "lowerW")
        // run / recording mode: the rail stays at a fixed, slightly raised height (no jump in the middle of a recording)
        val raiseDp by animateDpAsState(if (immersive) with(density) { (constraints.maxHeight * runRaise).toDp() } else 0.dp, tween(500), label = "raise")
        val active = playing || recent
        val base = remember(paperColor) { lerp(Color(0xFF32302D), paperColor.scale(0.24f), 0.2f) }
        val lit = remember(paperColor) { lerp(paperColor.scale(0.74f), Color(0xFFC8A06A), 0.4f) }

        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().clip(PaperShape)
                .pointerInput(Unit) { detectTapGestures(onTap = { tap() }, onLongPress = { long() }) }) {
                // 1) dark warm sheet -> cone of light that reveals the paper colour -> dust -> text
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width; val h = size.height
                    drawRect(Brush.verticalGradient(0f to base.scale(0.9f), 0.35f to base, 1f to base.scale(0.95f)))
                    val ax = cx.value; val ay = h
                    if (lamp.on) {
                        val len = (h * lamp.reach / 260f).coerceAtLeast(60f)
                        val half = Math.toRadians(lamp.spread / 2.0).toFloat()
                        val k = (lamp.intensity / 0.8f).coerceIn(0.1f, 1.25f)
                        // brightness vs distance from the type-bar head, sampled from the video
                        val prof = listOf(0f to 1f, .25f to .82f, .4f to .55f, .5f to .37f, .65f to .22f, .8f to .10f, 1f to 0f)
                        // three slightly different cones stacked: crisp diagonal edge, soft falloff
                        for (c in 0 until 3) {
                            val f = 1f - c * 0.03f
                            val hw = len * tan(half * f).coerceAtMost(6f) / 1.3f
                            val p = Path().apply { moveTo(ax, ay); lineTo(ax - hw, ay - len); lineTo(ax + hw, ay - len); close() }
                            val stops = prof.map { (d, al) -> d to lit.copy(alpha = 1f - (1f - (al * k).coerceIn(0f, 1f)).pow(1f / 3f)) }.toTypedArray()
                            withTransform({ scale(1.3f, 1f, Offset(ax, ay)) }) {
                                drawPath(p, Brush.radialGradient(*stops, center = Offset(ax, ay), radius = len))
                            }
                        }
                        // overexposed spot right above the type-bar head
                        drawCircle(Brush.radialGradient(listOf(Color(0xFFF1D9A8).copy(alpha = .5f * k.coerceAtMost(1f)), Color.Transparent),
                            center = Offset(ax, ay), radius = len * .2f), len * .2f, Offset(ax, ay))
                    } else drawRect(paperColor.copy(alpha = 0.18f))
                    for (i in 0 until 60) {
                        val x = ((i * 7919) % 1000) / 1000f * w
                        val y = ((i * 104729) % 1000) / 1000f * h
                        drawCircle(Color(0x40000000), (0.5f + (i % 3) * 0.35f).dp.toPx(), Offset(x, y))
                        if (i % 9 == 0) drawCircle(Color(0x18FFFFFF), 0.7.dp.toPx(), Offset(w - x, y))
                    }
                    val shown = if (body.isEmpty()) hintLayout else layout
                    val sigW = w * sigSize.coerceIn(0.2f, 0.9f)
                    val sigH = sigW * sigBmp.height / sigBmp.width
                    val sigGap = if (signed) sigH + 40.dp.toPx() else 0f
                    val textTop = h - 34.dp.toPx() - sigGap - shown.height
                    drawIntoCanvas { c ->
                        val nc = c.nativeCanvas
                        nc.save()
                        nc.translate(marginPx, textTop)
                        shown.draw(nc)
                        nc.restore()
                    }
                    if (writeMode == 1 && body.isNotEmpty()) {
                        // a pen that writes: nib at the current writing point, body leaning back
                        val tipX = cx.value
                        val tipY = textTop + shown.getLineBottom(shown.lineCount - 1).toFloat()
                        withTransform({ rotate(-32f, Offset(tipX, tipY)) }) {
                            val pw = 17.dp.toPx(); val ph = 150.dp.toPx()
                            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF3A2A1C), Color(0xFF17110C))), Offset(tipX - pw / 2, tipY - ph), Size(pw, ph * 0.78f), CornerRadius(pw / 2))
                            drawRect(Color(0xFFE7C873), Offset(tipX - pw / 2, tipY - ph * 0.24f), Size(pw, 5.dp.toPx()))
                            val nib = Path().apply { moveTo(tipX - pw * 0.42f, tipY - ph * 0.22f); lineTo(tipX + pw * 0.42f, tipY - ph * 0.22f); lineTo(tipX, tipY); close() }
                            drawPath(nib, Brush.verticalGradient(listOf(Color(0xFFF0D6A0), Color(0xFFB8862B))))
                            drawLine(Color(0xFF6A4A1E), Offset(tipX, tipY - ph * 0.20f), Offset(tipX, tipY - 4f), strokeWidth = 2f)
                        }
                        drawCircle(ink.scale(0.8f), 3.dp.toPx(), Offset(tipX, tipY))
                    }
                    if (signed && !(sigAtEnd && playing)) {
                        val left = when (sigPos) { 0 -> marginPx; 2 -> w - marginPx - sigW; else -> (w - sigW) / 2f }
                        val top = h - 30.dp.toPx() - sigH
                        val r = reveal.value.coerceIn(0f, 1f)
                        fun drawSig(alpha: Float = 1f, dy: Float = 0f, tint: Color = ink.scale(0.8f)) {
                            drawImage(sigBmp, dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), (top + dy).toInt()),
                                dstSize = androidx.compose.ui.unit.IntSize(sigW.toInt(), sigH.toInt()),
                                alpha = (alpha * sigOpacity).coerceIn(0f, 1f),
                                colorFilter = ColorFilter.tint(tint), filterQuality = FilterQuality.High)
                        }
                        when (sigStyle) {
                            1 -> drawSig(alpha = r) // fade in
                            2 -> { // stamp: drops in oversized and settles
                                val sc = 1.55f - 0.55f * r
                                withTransform({ scale(sc, sc, Offset(left + sigW / 2f, top + sigH / 2f)) }) { drawSig(alpha = (r * 1.6f).coerceAtMost(1f)) }
                            }
                            3 -> drawSig(alpha = r, dy = (1f - r) * 46.dp.toPx()) // rises from below
                            4 -> { // golden glow while it writes itself
                                clipRect(left + sigW * (1f - r) - 2f, top - 12f, left + sigW + 2f, top + sigH + 12f) {
                                    drawSig(alpha = 0.35f, dy = -3f, tint = Color(0xFFE8C18D))
                                    drawSig(alpha = 0.35f, dy = 3f, tint = Color(0xFFE8C18D))
                                    drawSig(tint = Color(0xFFB8862B))
                                }
                            }
                            5 -> clipRect(left - 2f, top - 10f, left + sigW * r + 2f, top + sigH + 10f) { drawSig() } // writes left to right
                            else -> clipRect(left + sigW * (1f - r) - 2f, top - 10f, left + sigW + 2f, top + sigH + 10f) { drawSig() } // Erth Alhuroof: writes right to left
                        }
                    }
                }
                // 2) blinking red insertion mark
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(Color(0xFFD9412F).copy(alpha = blink), Offset(cx.value - 6.dp.toPx(), size.height - 8.dp.toPx()), Size(12.dp.toPx(), 2.dp.toPx()))
                }
                if (countdown != null) {
                    Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(28.dp)).background(Color(0xB3100D0A)).padding(horizontal = 44.dp, vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t("تبدأ الكتابة بعد", "Typing starts in"), color = Color(0xCCF2E3C2), fontSize = 14.sp)
                        Text("$countdown", color = Color(0xFFF2E3C2), fontSize = 84.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Light)
                    }
                }
            }
            // rail, carriage, LEDs and the type-bar head (hidden in pen mode)
            if (writeMode == 1) Spacer(Modifier.fillMaxWidth().height(66.dp))
            else Canvas(Modifier.fillMaxWidth().height(66.dp)) {
                val x = cx.value
                val tubeY = 44.dp.toPx(); val th = 16.dp.toPx()
                drawRect(Brush.verticalGradient(listOf(Color(0xFF08090A), Color(0xFF41464A), Color(0xFF0A0B0C)), startY = tubeY - th / 2, endY = tubeY + th / 2),
                    Offset(0f, tubeY - th / 2), Size(size.width, th))
                val capW = 14.dp.toPx(); val capH = 34.dp.toPx()
                drawRoundRect(Color(0xFF111314), Offset(0f, tubeY - capH / 2), Size(capW, capH), CornerRadius(4.dp.toPx()))
                drawRoundRect(Color(0xFF111314), Offset(size.width - capW, tubeY - capH / 2), Size(capW, capH), CornerRadius(4.dp.toPx()))
                val cw = 96.dp.toPx(); val ch = 38.dp.toPx(); val left = x - cw / 2; val top = 26.dp.toPx()
                drawRoundRect(Color(0x77000000), Offset(left, top + 5.dp.toPx()), Size(cw, ch), CornerRadius(ch / 2))
                drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF55504B), Color(0xFF2E2B29), Color(0xFF1C1A19)), startY = top, endY = top + ch),
                    Offset(left, top), Size(cw, ch), CornerRadius(ch / 2))
                drawRoundRect(Color(0x33FFFFFF), Offset(left, top), Size(cw, ch), CornerRadius(ch / 2), style = Stroke(1.dp.toPx()))
                val ledY = top + ch / 2 + 1.dp.toPx()
                val leds = listOf(
                    if (active) Color(0xFFFF8A1E) else Color(0xFF3CDB55),
                    Color(0xFFFF8A1E),
                    if (nearEnd) Color(0xFFE23B2E) else Color(0xFF1A1514)
                )
                leds.forEachIndexed { i, c ->
                    val lxp = left + 26.dp.toPx() + i * 12.dp.toPx()
                    val ledOn = i < 2 || nearEnd
                    if (ledOn) drawCircle(c.copy(alpha = .30f), 8.dp.toPx(), Offset(lxp, ledY))
                    drawCircle(c, 3.5.dp.toPx(), Offset(lxp, ledY))
                }
                val r = strike.value * 3.dp.toPx()
                val barW = 22.dp.toPx()
                drawRect(Color(0xFF26292D), Offset(x - barW / 2, r), Size(barW, 4.dp.toPx()))
                drawRect(Color(0xFF26292D), Offset(x - 3.dp.toPx(), r + 4.dp.toPx()), Size(6.dp.toPx(), 18.dp.toPx()))
                drawRect(Color(0x55FFFFFF), Offset(x - barW / 2, r), Size(barW, 1.dp.toPx()))
                drawRect(Color(0x55E7C873), Offset(x - 12.dp.toPx(), r + 21.dp.toPx()), Size(24.dp.toPx(), 4.dp.toPx()))
                drawRect(Color(0xFFE7C873), Offset(x - 8.dp.toPx(), r + 22.dp.toPx()), Size(16.dp.toPx(), 2.dp.toPx()))
            }
            if (!immersive) Box(Modifier.fillMaxWidth().padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
                Row(Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0x66000000))
                    .border(1.dp, if (signed) Color(0x99E8C18D) else Color(0x44FFFFFF), RoundedCornerShape(18.dp))
                    .clickable { onSign() }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (signed) Icons.Default.Close else Icons.Default.Edit, null, tint = Color(0xFFE8C18D), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (signed) t("إزالة التوقيع", "Remove signature") else t("توقيع", "Sign"), color = Color(0xFFEDE3CF), fontSize = 13.sp)
                }
            }
            // empty space under the rail when the page is full (tap still opens the keyboard)
            Spacer(Modifier.weight(lowerW.coerceAtLeast(0.001f)).fillMaxWidth()
                .pointerInput(Unit) { detectTapGestures(onTap = { tap() }, onLongPress = { long() }) })
            Spacer(Modifier.height(raiseDp).fillMaxWidth()
                .pointerInput(Unit) { detectTapGestures(onTap = { tap() }, onLongPress = { long() }) })
        }
    }
}

@Composable
private fun AnimatedBackground(style: Int) {
    val transition = rememberInfiniteTransition(label = "bg")
    val phase by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        val sky = when (style) {
            1 -> listOf(Color(0xFF2E3D4A), Color(0xFF5A6B74), Color(0xFF8A8D84))
            2 -> listOf(Color(0xFF0B1220), Color(0xFF16233A), Color(0xFF1E2E42))
            else -> listOf(Color(0xFF0A1020), Color(0xFF1A2440), Color(0xFF2A2A3A))
        }
        drawRect(Brush.verticalGradient(sky))
        if (style == 1) {
            // sea bands + moving foam lines + lone chair silhouette
            drawRect(Color(0xFF33454F), Offset(0f, h * 0.58f), Size(w, h * 0.42f))
            for (i in 0..5) {
                val y = h * (0.62f + i * 0.06f) + 8f * kotlin.math.sin((phase * 6.28f + i).toDouble()).toFloat()
                drawLine(Color(0x66E8F0F2), Offset(0f, y), Offset(w, y - 18f), strokeWidth = 3f)
            }
            drawRect(Color(0xFF101418), Offset(w * 0.44f, h * 0.80f), Size(w * 0.12f, h * 0.10f))
            drawCircle(Color(0xFF101418), w * 0.035f, Offset(w * 0.50f, h * 0.78f))
        } else if (style == 2) {
            drawCircle(Color(0xFFE8E4D8), w * 0.07f, Offset(w * 0.78f, h * 0.16f))
            for (i in 0 until 90) {
                val x = ((i * 97) % 100) / 100f * w
                val y = ((i * 57) / 100f + phase * 1.4f) % 1f * h
                drawLine(Color(0x88BCD2E8), Offset(x, y), Offset(x - 6f, y + 34f), strokeWidth = 2f)
            }
        } else {
            drawCircle(Color(0xFFF0EAD8), w * 0.09f, Offset(w * 0.76f, h * 0.18f))
            for (i in 0 until 70) {
                val x = ((i * 83) % 100) / 100f * w; val y = ((i * 41) % 55) / 100f * h
                drawCircle(Color(0xAAFFFFFF), 2f, Offset(x, y))
            }
            val road = Path().apply { moveTo(w * 0.42f, h); lineTo(w * 0.49f, h * 0.62f); lineTo(w * 0.54f, h * 0.62f); lineTo(w * 0.72f, h); close() }
            drawPath(road, Color(0xFF14161C))
            for (i in 0..4) {
                val yy = h * (0.66f + ((i / 5f + phase) % 1f) * 0.32f)
                drawLine(Color(0xFFE8C18D), Offset(w * 0.515f, yy), Offset(w * 0.525f, yy + 26f), strokeWidth = 5f)
            }
        }
        drawRect(Color(0x38000000))
    }
}

@Composable
private fun ToolIcon(icon: ImageVector, selected: Boolean, tint: Color = Color(0xFFEDE3CF), onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(if (selected) Color(0xFF8A5735) else Color.Transparent).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun Toolbar(expanded: Boolean, onExpand: () -> Unit, tool: Tool?, onTool: (Tool) -> Unit, lampOn: Boolean, onLampToggle: () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp).then(if (expanded) Modifier.fillMaxWidth() else Modifier)
                .height(54.dp).clip(RoundedCornerShape(27.dp)).background(Color(0xCC6B6252)).border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(27.dp)).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ToolIcon(if (expanded) Icons.Default.ChevronLeft else Icons.Default.ChevronRight, false, onClick = onExpand)
            if (expanded) {
                ToolIcon(Icons.Default.Inventory2, tool == Tool.Library) { onTool(Tool.Library) }
                ToolIcon(Icons.Default.LocalFlorist, tool == Tool.Look) { onTool(Tool.Look) }
                ToolIcon(Icons.Default.TextFields, tool == Tool.Fonts) { onTool(Tool.Fonts) }
                ToolIcon(Icons.Default.Keyboard, tool == Tool.Run) { onTool(Tool.Run) }
                ToolIcon(Icons.Default.Lightbulb, tool == Tool.Lamp) { onTool(Tool.Lamp) }
                ToolIcon(Icons.Default.Tune, tool == Tool.Settings) { onTool(Tool.Settings) }
                ToolIcon(Icons.Default.WbSunny, false, tint = if (lampOn) Color(0xFFFFD58A) else Color(0xFF9B9488), onClick = onLampToggle)
            }
        }
    }
}

@Composable
private fun PanelLabel(text: String) {
    Text(text, color = Color(0xFFC9A77D), fontSize = 11.sp, letterSpacing = 1.2.sp, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
}

@Composable
private fun Chip(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(if (selected) Brush.linearGradient(listOf(Color(0xFFA06A3B), Color(0xFF7A4A28))) else Brush.linearGradient(listOf(Color(0xFF35302B), Color(0xFF292521))))
        .border(1.dp, if (selected) Color(0xFFD2A16B) else Color(0x22FFFFFF), RoundedCornerShape(12.dp))
        .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.Center) { content() }
}

private val sliderColors @Composable get() = SliderDefaults.colors(
    thumbColor = Color(0xFFE8C18D), activeTrackColor = Color(0xFF8A5735), inactiveTrackColor = Color(0x33FFFFFF))

@Composable
private fun LookPanel(paper: Int, onPaper: (Int) -> Unit, ink: Int, onInk: (Int) -> Unit, power: Float, onPower: (Float) -> Unit,
                      jitter: Float, onJitter: (Float) -> Unit, bgOn: Boolean, onBg: (Boolean) -> Unit,
                      runRaise: Float, onRunRaise: (Float) -> Unit, t: (String, String) -> String, onTemplate: (Int) -> Unit = {}, bgStyle: Int = 0, onBgStyle: (Int) -> Unit = {}, sigStyle: Int = 0, onSigStyle: (Int) -> Unit = {}, onDrawSignature: () -> Unit = {},
                      writeMode: Int = 0, onWriteMode: (Int) -> Unit = {}, sigSize: Float = 0.56f, onSigSize: (Float) -> Unit = {},
                      sigOpacity: Float = 1f, onSigOpacity: (Float) -> Unit = {}, sigPos: Int = 1, onSigPos: (Int) -> Unit = {},
                      sigAtEnd: Boolean = true, onSigAtEnd: (Boolean) -> Unit = {}) {
    PanelLabel(t("أسلوب الكتابة", "WRITING STYLE"))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(writeMode == 0, { onWriteMode(0) }) { Text(t("آلة كاتبة", "Typewriter"), color = Color(0xFFF1E2C8), fontSize = 13.sp) }
        Chip(writeMode == 1, { onWriteMode(1) }) { Text(t("قلم يكتب", "Writing pen"), color = Color(0xFFF1E2C8), fontSize = 13.sp) }
    }
    PanelLabel(t("قوالب جاهزة", "READY TEMPLATES"))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(t("بحر ليلي", "Night sea"), t("رسالة كلاسيكية", "Classic letter"), t("حنين قديم", "Old nostalgia"), t("وردي حالم", "Dreamy rose")).forEachIndexed { i, name ->
            Chip(false, { onTemplate(i) }) { Text(name, color = Color(0xFFF1E2C8), fontSize = 13.sp) }
        }
    }
    PanelLabel(t("خلفية متحركة", "ANIMATED BACKGROUND"))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(t("بامبو", "Bamboo"), t("بحر وكرسي", "Sea"), t("مطر ليلي", "Night rain"), t("طريق وقمر", "Road & moon")).forEachIndexed { i, name ->
            Chip(bgStyle == i, { onBgStyle(i) }) { Text(name, color = Color(0xFFF1E2C8), fontSize = 13.sp) }
        }
    }
    PanelLabel(t("التوقيع — نمط الظهور", "SIGNATURE — APPEARANCE"))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(t("كتابة من اليمين", "Right-to-left writing"), t("تلاشي تدريجي", "Fade in"), t("ختم نازل", "Stamp drop"), t("صعود من الأسفل", "Rise up"), t("توهج ذهبي", "Golden glow"), t("كتابة من اليسار", "Left-to-right writing")).forEachIndexed { i, name ->
            Chip(sigStyle == i, { onSigStyle(i) }) { Text(name, color = Color(0xFFF1E2C8), fontSize = 13.sp) }
        }
    }
    Spacer(Modifier.height(8.dp))
    Chip(false, onDrawSignature) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Edit, null, tint = Color(0xFFE8C18D), modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(t("توقيعك: ارسم أو صورة أو اكتب اسمك", "Your signature: draw, image or name"), color = Color(0xFFF1E2C8), fontSize = 13.sp)
        }
    }
    PanelLabel(t("حجم التوقيع  ", "SIGNATURE SIZE  ") + "${Math.round(sigSize * 100)}%")
    Slider(value = sigSize, onValueChange = onSigSize, valueRange = 0.25f..0.9f, colors = sliderColors)
    PanelLabel(t("شفافية التوقيع  ", "SIGNATURE OPACITY  ") + "${Math.round(sigOpacity * 100)}%")
    Slider(value = sigOpacity, onValueChange = onSigOpacity, valueRange = 0.2f..1f, colors = sliderColors)
    PanelLabel(t("موضع التوقيع", "SIGNATURE POSITION"))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(t("يسار", "Left"), t("وسط", "Center"), t("يمين", "Right")).forEachIndexed { i, name ->
            Chip(sigPos == i, { onSigPos(i) }) { Text(name, color = Color(0xFFF1E2C8), fontSize = 13.sp) }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t("يظهر التوقيع في آخر النص بعد انتهاء الكتابة", "Signature appears at the end, after typing finishes"), color = Color(0xFFD9C7A8), fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(checked = sigAtEnd, onCheckedChange = onSigAtEnd, colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFFF0D6B2), checkedTrackColor = Color(0xFF8A5735)))
    }
    PanelLabel(t("خامة الورق", "PAPER"))
    val names = listOf(t("عاجي", "Ivory"), t("قديم", "Aged"), t("قطني", "Cotton"), t("أخضر", "Sage"), t("ليلي", "Night"), t("وردي", "Rose"))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        paperColors.forEachIndexed { i, c ->
            Column(Modifier.weight(1f).clickable { onPaper(i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(9.dp)).background(c)
                    .border(if (paper == i) 3.dp else 1.dp, if (paper == i) Color(0xFFD2A16B) else Color(0xFF80664B), RoundedCornerShape(9.dp)))
                Text(names[i], color = Color(0xFFE3D0B1), fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
    PanelLabel(t("لون الحبر", "INK"))
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        inkColors.forEachIndexed { i, c ->
            Box(Modifier.size(38.dp).clip(CircleShape).background(c)
                .border(if (ink == i) 3.dp else 1.dp, if (ink == i) Color(0xFFE8C18D) else Color(0xFF80664B), CircleShape).clickable { onInk(i) })
        }
    }
    PanelLabel(t("قوة الحبر", "INK STRENGTH"))
    Slider(value = power, onValueChange = onPower, valueRange = 0.45f..1f, colors = sliderColors)
    PanelLabel(t("عدم انتظام الحبر", "INK IRREGULARITY"))
    Slider(value = jitter, onValueChange = onJitter, valueRange = 0f..1f, colors = sliderColors)
    PanelLabel(t("ارتفاع المؤشر (السكة) في وضع التنفيذ  ", "CURSOR HEIGHT IN RUN MODE  ") + "${Math.round(runRaise * 100)}%")
    Slider(value = runRaise, onValueChange = onRunRaise, valueRange = 0f..0.45f, colors = sliderColors)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t("خلفية مموهة (أوراق البامبو)", "Blurred bamboo background"), color = Color(0xFFD9C7A8), fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(checked = bgOn, onCheckedChange = onBg, colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFFF0D6B2), checkedTrackColor = Color(0xFF8A5735)))
    }
}

@Composable
@Suppress("UNUSED_PARAMETER")
private fun FontsPanel(fonts: List<FontStyle>, arabic: Boolean, font: Int, onFont: (Int) -> Unit, tick: Int, downloading: Set<Int>, fsize: Int, onFsize: (Int) -> Unit, lineGap: Float, onLineGap: (Float) -> Unit, t: (String, String) -> String, textShadow: Float = 0f, onTextShadow: (Float) -> Unit = {}, textStretch: Float = 1f, onTextStretch: (Float) -> Unit = {}) {
    fontGroups.forEachIndexed { g, (gAr, gEn) ->
        val ids = fonts.indices.filter { fonts[it].remoteFile != null && fonts[it].group == g }
        if (ids.isEmpty()) return@forEachIndexed
        PanelLabel(t(gAr, gEn))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ids.forEach { i ->
                val fs = fonts[i]
                Chip(font == i && fs.ready, { onFont(i) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!fs.ready) {
                            if (i in downloading) CircularProgressIndicator(Modifier.size(14.dp), color = Color(0xFFE8C18D), strokeWidth = 2.dp)
                            else Icon(Icons.Default.Download, null, tint = Color(0xFFE8C18D), modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(if (arabic) fs.ar else fs.en, color = Color(0xFFF1E2C8), fontFamily = FontFamily(fs.typeface), fontSize = 15.sp); Text(if (arabic) "أبجد هوز" else "Abc 123", color = Color(0xFFC9A77D), fontFamily = FontFamily(fs.typeface), fontSize = 12.sp) }
                    }
                }
            }
        }
    }
    Text(t("اضغط على خط فيه سهم تنزيل لتحميله مرة واحدة (يحتاج إنترنت)", "Tap a font with a download arrow to fetch it once (needs internet)"),
        color = Color(0xFF8C8780), fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
    PanelLabel(t("نمط الخط", "TYPEFACE"))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(fonts.size) { i ->
            Chip(font == i, { onFont(i) }) {
                Text(if (arabic) fonts[i].ar else fonts[i].en, color = Color(0xFFF1E2C8), fontFamily = FontFamily(fonts[i].typeface), fontSize = 15.sp)
            }
        }
    }
    PanelLabel(t("حجم الخط  ", "FONT SIZE  ") + "$fsize")
    Slider(value = fsize.toFloat(), onValueChange = { onFsize(Math.round(it).coerceIn(10, 40)) }, valueRange = 10f..40f, steps = 29, colors = sliderColors)
    PanelLabel(t("ظل الخط  ", "FONT SHADOW  ") + "${Math.round(textShadow * 100)}%")
    Slider(value = textShadow, onValueChange = onTextShadow, valueRange = 0f..1f, colors = sliderColors)
    PanelLabel(t("تمدد الخط  ", "FONT STRETCH  ") + String.format(java.util.Locale.US, "%.2f", textStretch))
    Slider(value = textStretch, onValueChange = onTextStretch, valueRange = 0.7f..1.8f, colors = sliderColors)
    PanelLabel(t("تباعد الأسطر  ", "LINE SPACING  ") + String.format(java.util.Locale.US, "%.2f", lineGap))
    Slider(value = lineGap, onValueChange = { onLineGap((Math.round(it * 20f) / 20f)) }, valueRange = 0.9f..3f, colors = sliderColors)
    Text(t("الثلث والديواني والمحقق والريحاني والإجازة والطغراء والمغربي لا تتوفر لها خطوط مجانية جاهزة: ضع ملف ‎.ttf/.otf‎ لديك في assets/fonts وسيظهر هنا", "True Thuluth, Diwani, Muhaqqaq, Rayhani, Ijaza, Tughra and Maghribi have no free ready fonts: put your own .ttf/.otf in assets/fonts"),
        color = Color(0xFF8C8780), fontSize = 10.sp, modifier = Modifier.padding(top = 10.dp))
}

@Composable
private fun RunPanel(
    draft: String, onDraft: (String) -> Unit, speed: Float, onSpeed: (Float) -> Unit, timerSec: Int, onTimer: (Int) -> Unit,
    clearFirst: Boolean, onClearFirst: (Boolean) -> Unit, playing: Boolean, countdown: Int?, onRun: () -> Unit, onStop: () -> Unit, t: (String, String) -> String, onExportVideo: () -> Unit = {}, exporting: Boolean = false, onSpeak: () -> Unit = {}
) {
    PanelLabel(t("نص للتنفيذ", "TEXT TO TYPE"))
    BasicTextField(value = draft, onValueChange = onDraft, maxLines = 5,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp, max = 120.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2A2623)).padding(10.dp),
        textStyle = TextStyle(color = Color(0xFFF1E2C8), fontSize = 14.sp), cursorBrush = SolidColor(Color(0xFFE8C18D)),
        decorationBox = { inner -> if (draft.isEmpty()) Text(t("اكتب النص هنا ثم اضغط تنفيذ…", "Write here, then press Run…"), color = Color(0xFF9B7B59), fontSize = 14.sp); inner() })
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t("السرعة", "SPEED"), color = Color(0xFFB99A78), fontSize = 11.sp)
        Slider(value = speed, onValueChange = { onSpeed(Math.round(it).toFloat().coerceIn(1f, 60f)) }, valueRange = 1f..60f, steps = 58, modifier = Modifier.weight(1f).padding(horizontal = 8.dp), colors = sliderColors)
        Text(t("${speed.toInt()} حرف/ث", "${speed.toInt()} cps"), color = Color(0xFFB99A78), fontSize = 11.sp)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Timer, null, tint = Color(0xFFC9A77D), modifier = Modifier.size(16.dp))
        Text(t("  مؤقت التنفيذ", "  START TIMER"), color = Color(0xFFC9A77D), fontSize = 11.sp, modifier = Modifier.weight(1f))
        Text(if (timerSec == 0) t("بدون", "Off") else t("$timerSec ث", "${timerSec}s"), color = Color(0xFFE8C18D), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        timerPresets.forEach { s ->
            Chip(timerSec == s, { onTimer(s) }) { Text(if (s == 0) t("بدون", "Off") else if (s == 60) t("د", "1m") else "$s", color = Color(0xFFF1E2C8), fontSize = 13.sp) }
        }
    }
    Slider(value = timerSec.toFloat(), onValueChange = { onTimer(it.toInt()) }, valueRange = 0f..120f, colors = sliderColors)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t("مسح الصفحة قبل التنفيذ", "Clear page before typing"), color = Color(0xFFD9C7A8), fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(checked = clearFirst, onCheckedChange = onClearFirst, colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFFF0D6B2), checkedTrackColor = Color(0xFF8A5735)))
    }
    Button(onClick = { if (playing) onStop() else onRun() }, enabled = playing || draft.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (playing) Color(0xFF7A3A2B) else Color(0xFF8A5735)), shape = RoundedCornerShape(14.dp)) {
        Icon(if (playing) Icons.Default.Stop else if (timerSec > 0) Icons.Default.Timer else Icons.Default.PlayArrow, null, Modifier.size(20.dp))
        Spacer(Modifier.width(7.dp))
        Text(when {
            countdown != null -> t("إلغاء ($countdown)", "Cancel ($countdown)")
            playing -> t("إيقاف", "Stop")
            timerSec > 0 -> t("تنفيذ بعد $timerSec ث", "Run in ${timerSec}s")
            else -> t("تنفيذ", "Run")
        })
    }
    ExportButtons(draft, exporting, onExportVideo, t)
    Button(onClick = onSpeak, enabled = draft.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5C4A2E)), shape = RoundedCornerShape(14.dp)) {
        Icon(Icons.Default.RecordVoiceOver, null, Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp)); Text(t("استمع للتعليق الصوتي", "Listen to voiceover"), fontSize = 13.sp)
    }
}

@Composable
private fun ExportButtons(draft: String, exporting: Boolean, onExportVideo: () -> Unit, t: (String, String) -> String) {
    val clipboard = LocalClipboardManager.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Button(onClick = onExportVideo, enabled = draft.isNotBlank() && !exporting, modifier = Modifier.weight(1f),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3E5A4C)), shape = RoundedCornerShape(14.dp)) {
            if (exporting) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            else Icon(Icons.Default.Movie, null, Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp)); Text(t("تصدير فيديو", "Export video"), fontSize = 13.sp)
        }
        Button(onClick = { clipboard.setText(AnnotatedString(captionFor(draft))) }, enabled = draft.isNotBlank(), modifier = Modifier.weight(1f),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4A3B5C)), shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp)); Text(t("نسخ الوصف", "Copy caption"), fontSize = 13.sp)
        }
    }
}

@Composable
private fun LampControl(label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit, modifier: Modifier) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color(0xFFBDB6AA), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            Text(value, color = Color(0xFFBDB6AA), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
        }
        Slider(value = v, onValueChange = onChange, valueRange = range, steps = steps, colors = SliderDefaults.colors(
            thumbColor = Color(0xFFE9E4DA), activeTrackColor = Color(0x55FFFFFF), inactiveTrackColor = Color(0x33FFFFFF),
            activeTickColor = Color(0x99FFFFFF), inactiveTickColor = Color(0x66FFFFFF)))
    }
}

@Composable
private fun LampPanel(lamp: Lamp, onLamp: (Lamp) -> Unit, arabic: Boolean) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val level = when { lamp.intensity < .4f -> if (arabic) "منخفض" else "Low"; lamp.intensity < .75f -> if (arabic) "متوسط" else "Medium"; else -> if (arabic) "عالٍ" else "High" }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LampControl("LIGHT", level, lamp.intensity, 0.1f..1f, 8, { onLamp(lamp.copy(on = true, intensity = it)) }, Modifier.weight(1f))
            LampControl("SPREAD", "${lamp.spread.toInt()}°", lamp.spread, 40f..170f, 12, { onLamp(lamp.copy(on = true, spread = it)) }, Modifier.weight(1f))
            LampControl("REACH", "${lamp.reach.toInt()}%", lamp.reach, 60f..400f, 16, { onLamp(lamp.copy(on = true, reach = it)) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SettingsPanel(sounds: Boolean, onSounds: (Boolean) -> Unit, arabic: Boolean, onArabic: (Boolean) -> Unit, t: (String, String) -> String, musicStyle: Int = -1, onMusicStyle: (Int) -> Unit = {}, voiceOn: Boolean = false, onVoiceOn: (Boolean) -> Unit = {}, voiceRate: Float = 0.82f, onVoiceRate: (Float) -> Unit = {}, voicePitch: Float = 0.72f, onVoicePitch: (Float) -> Unit = {}, voiceEffect: Int = 1, onVoiceEffect: (Int) -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t("أصوات المفاتيح", "KEY SOUNDS"), color = Color(0xFFE9D6B7), fontWeight = FontWeight.Medium)
            Text(t("نقرة وجرس عند الهامش ونغمة لسطر جديد", "Click, margin bell and return tone"), color = Color(0xFFB99A78), fontSize = 11.sp)
        }
        Switch(checked = sounds, onCheckedChange = onSounds, colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFFF0D6B2), checkedTrackColor = Color(0xFF8A5735)))
    }
    PanelLabel(t("الموسيقى الخلفية", "BACKGROUND MUSIC"))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(t("بدون", "Off"), t("بيانو وبحر", "Piano & sea"), t("عود ليلي", "Night oud"), t("مطر", "Rain"), t("وتريات حزينة", "Sad strings")).forEachIndexed { i, name ->
            Chip(musicStyle == i - 1, { onMusicStyle(i - 1) }) { Text(name, color = Color(0xFFF1E2C8), fontSize = 13.sp) }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t("تعليق صوتي عند التنفيذ", "VOICEOVER ON RUN"), color = Color(0xFFE9D6B7), fontWeight = FontWeight.Medium)
            Text(t("يقرأ النص بصوت عربي عميق وبطيء", "Reads the text in a deep, slow Arabic voice"), color = Color(0xFFB99A78), fontSize = 11.sp)
        }
        Switch(checked = voiceOn, onCheckedChange = onVoiceOn, colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFFF0D6B2), checkedTrackColor = Color(0xFF8A5735)))
    }
    PanelLabel(t("سرعة الصوت", "VOICE SPEED"))
    Slider(value = voiceRate, onValueChange = onVoiceRate, valueRange = 0.5f..1.4f, colors = sliderColors)
    PanelLabel(t("عمق الصوت الذكوري", "MALE VOICE DEPTH"))
    Slider(value = voicePitch, onValueChange = onVoicePitch, valueRange = 0.4f..1.4f, colors = sliderColors)
    PanelLabel(t("مؤثرات الصوت", "VOICE EFFECTS"))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(t("بدون", "None"), t("صدى", "Echo"), t("قاعة واسعة", "Hall"), t("عميق جداً", "Very deep"), t("سينمائي", "Cinematic")).forEachIndexed { i, name ->
            Chip(voiceEffect == i, { onVoiceEffect(i) }) { Text(name, color = Color(0xFFF1E2C8), fontSize = 13.sp) }
        }
    }
    PanelLabel(t("اللغة", "LANGUAGE"))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(arabic, { onArabic(true) }) { Text("العربية", color = Color(0xFFF1E2C8)) }
        Chip(!arabic, { onArabic(false) }) { Text("English", color = Color(0xFFF1E2C8)) }
    }
    Text("TYPEWRITER STUDIO  •  VERSION 2.0.0", color = Color(0xFF9B7B59), fontSize = 9.sp, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 14.dp))
}

private fun typeFeedback(old: String, new: String) {
    if (new.length <= old.length) return
    val tone = when {
        new.endsWith("\n") -> ToneGenerator.TONE_PROP_ACK
        new.substringAfterLast('\n').length % BELL_AT == 0 -> ToneGenerator.TONE_PROP_PROMPT
        else -> { typeClick(); return }
    }
    try { ToneGenerator(AudioManager.STREAM_SYSTEM, 40).startTone(tone, 120) } catch (_: Exception) {}
}

private fun typeClick() {
    try { ToneGenerator(AudioManager.STREAM_SYSTEM, 22).startTone(ToneGenerator.TONE_PROP_BEEP, 18) } catch (_: Exception) {}
}


private fun signatureFile(context: Context): File = File(context.filesDir, "signature_custom.png")

/** The user's own drawn signature if saved, otherwise the built-in Erth Alhuroof signature. */
private fun loadSignatureBitmap(context: Context): Bitmap? {
    return try {
        val f = signatureFile(context)
        if (f.exists() && f.length() > 0) BitmapFactory.decodeFile(f.absolutePath)
            ?: BitmapFactory.decodeResource(context.resources, R.drawable.signature)
        else BitmapFactory.decodeResource(context.resources, R.drawable.signature)
    } catch (_: Exception) { null }
}

private fun saveSignatureBitmap(context: Context, strokes: List<List<Offset>>, widthPx: Float, heightPx: Float): Boolean {
    if (strokes.all { it.size < 2 } || widthPx <= 0f || heightPx <= 0f) return false
    return try {
        val outW = 1200; val outH = 420
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val cv = AndroidCanvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK; style = Paint.Style.STROKE
            strokeWidth = 11f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        val sx = outW / widthPx; val sy = outH / heightPx
        for (stroke in strokes) {
            if (stroke.size < 2) continue
            val path = android.graphics.Path()
            path.moveTo(stroke[0].x * sx, stroke[0].y * sy)
            for (i in 1 until stroke.size) path.lineTo(stroke[i].x * sx, stroke[i].y * sy)
            cv.drawPath(path, paint)
        }
        signatureFile(context).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        true
    } catch (_: Exception) { false }
}

private fun saveSignatureFromName(context: Context, name: String, tf: Typeface): Boolean {
    val clean = name.trim()
    if (clean.isEmpty()) return false
    return try {
        val bmp = Bitmap.createBitmap(1200, 420, Bitmap.Config.ARGB_8888)
        val cv = AndroidCanvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK; typeface = tf; textAlign = Paint.Align.CENTER
        }
        var size = 240f
        paint.textSize = size
        while (paint.measureText(clean) > 1050f && size > 60f) { size -= 10f; paint.textSize = size }
        val fm = paint.fontMetrics
        cv.drawText(clean, 600f, 200f - (fm.ascent + fm.descent) / 2f, paint)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 8f; strokeCap = Paint.Cap.ROUND }
        val path = android.graphics.Path()
        path.moveTo(330f, 330f); path.cubicTo(500f, 285f, 700f, 375f, 870f, 325f)
        cv.drawPath(path, line)
        signatureFile(context).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        true
    } catch (_: Exception) { false }
}

@Composable
private fun SignaturePad(t: (String, String) -> String, onCancel: () -> Unit, onResetDefault: () -> Unit,
                         onSave: (List<List<Offset>>, Float, Float) -> Unit,
                         onPickImage: () -> Unit = {}, sigName: String = "", onSaveName: (String) -> Unit = {}) {
    var nameText by remember { mutableStateOf(sigName) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var padW by remember { mutableFloatStateOf(1f) }
    var padH by remember { mutableFloatStateOf(1f) }
    Box(Modifier.fillMaxSize().background(Color(0xE612100E)).padding(18.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF211D1A))
            .border(1.dp, Color(0x55E8C18D), RoundedCornerShape(24.dp)).padding(18.dp)) {
            Text(t("ارسم توقيعك بإصبعك", "Draw your signature"), color = Color(0xFFF1E2C8), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(t("سيظهر توقيعك أسفل الورقة، ويمكنك ضبط حجمه وموضعه وطريقة ظهوره من لوحة المظهر.", "It will appear at the foot of the page; adjust its size, position and appearance in the Look panel."),
                color = Color(0xFFB99A78), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
            Box(Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFFF0E0BD))
                .onSizeChanged { padW = it.width.toFloat(); padH = it.height.toFloat() }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { current = listOf(it) },
                        onDrag = { change, _ -> change.consume(); current = current + change.position },
                        onDragEnd = { if (current.size > 1) strokes.add(current); current = emptyList() },
                        onDragCancel = { current = emptyList() }
                    )
                }) {
                Canvas(Modifier.fillMaxSize()) {
                    val all = if (current.isEmpty()) strokes else strokes + listOf(current)
                    for (stroke in all) {
                        for (i in 1 until stroke.size) {
                            drawLine(Color(0xFF33241B), stroke[i - 1], stroke[i], strokeWidth = 5f, cap = StrokeCap.Round)
                        }
                    }
                }
                if (strokes.isEmpty() && current.isEmpty()) {
                    Text(t("وقّع هنا…", "Sign here…"), color = Color(0xFF9B7B59), fontSize = 16.sp,
                        modifier = Modifier.align(Alignment.Center))
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(false, { onSave(strokes.toList(), padW, padH) }) { Text(t("حفظ التوقيع", "Save"), color = Color(0xFFF1E2C8), fontSize = 13.sp) }
                Chip(false, { strokes.clear(); current = emptyList() }) { Text(t("مسح", "Clear"), color = Color(0xFFF1E2C8), fontSize = 13.sp) }
                Chip(false, onCancel) { Text(t("إلغاء", "Cancel"), color = Color(0xFFF1E2C8), fontSize = 13.sp) }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicTextField(value = nameText, onValueChange = { nameText = it }, singleLine = true,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2A2623)).padding(horizontal = 12.dp, vertical = 12.dp),
                    textStyle = TextStyle(color = Color(0xFFF1E2C8), fontSize = 15.sp), cursorBrush = SolidColor(Color(0xFFE8C18D)),
                    decorationBox = { inner -> if (nameText.isEmpty()) Text(t("أو اكتب اسمك ليصبح توقيعاً…", "Or write your name as a signature…"), color = Color(0xFF9B7B59), fontSize = 13.sp); inner() })
                Chip(false, { onSaveName(nameText) }) { Text(t("اعتماد", "Use"), color = Color(0xFFF1E2C8), fontSize = 13.sp) }
            }
            Spacer(Modifier.height(10.dp))
            Chip(false, onPickImage) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Image, null, tint = Color(0xFFE8C18D), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(t("اختر صورة توقيع من جهازك", "Pick a signature image"), color = Color(0xFFF1E2C8), fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onResetDefault) {
                Text(t("استعادة التوقيع الافتراضي", "Restore the default signature"), color = Color(0xFFE8C18D), fontSize = 13.sp)
            }
        }
    }
}

private fun exportPdf(context: Context, n: Note, typefaces: List<Typeface>) {
    try {
        val w = 595; val h = 842; val m = 50
        val doc = PdfDocument()
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = typefaces[n.font.coerceIn(0, typefaces.size - 1)]; textSize = fontSizes[1].toFloat(); color = inkColors[n.ink.coerceIn(0, inkColors.size - 1)].toArgb()
        }
        val full = applyArabicFace(n.title + "\n\n" + n.body, paint.typeface)
        val layout = StaticLayout.Builder.obtain(full, 0, full.length, paint, w - 2 * m).setLineSpacing(4f, 1f).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        val pageH = h - 2 * m
        val sigBmp = if (n.sign) loadSignatureBitmap(context) else null
        val sigW = 230f
        val sigH = sigBmp?.let { sigW * it.height / it.width } ?: 0f
        val sigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true; colorFilter = PorterDuffColorFilter(inkColors[n.ink.coerceIn(0, inkColors.size - 1)].toArgb(), PorterDuff.Mode.SRC_IN) }
        var sigPending = sigBmp != null
        fun drawSig(cv: android.graphics.Canvas, y: Float) { cv.drawBitmap(sigBmp!!, null, RectF((w - sigW) / 2f, y, (w + sigW) / 2f, y + sigH), sigPaint) }
        var line = 0; var pageNo = 1
        while (line < layout.lineCount || pageNo == 1) {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo).create())
            val c = page.canvas
            c.drawColor(paperColors[n.paper.coerceIn(0, paperColors.size - 1)].toArgb())
            val top = layout.getLineTop(line)
            var end = line
            while (end < layout.lineCount && layout.getLineBottom(end) - top <= pageH) end++
            if (end == line) end = line + 1
            c.save(); c.translate(m.toFloat(), m.toFloat() - top); c.clipRect(0f, top.toFloat(), (w - 2 * m).toFloat(), layout.getLineBottom(end - 1).toFloat()); layout.draw(c); c.restore()
            if (end >= layout.lineCount && sigPending) {
                val y = m + (layout.getLineBottom(end - 1) - top) + 28f
                if (y + sigH <= h - m) { drawSig(c, y); sigPending = false }
            }
            doc.finishPage(page)
            line = end; pageNo++
            if (line >= layout.lineCount) break
        }
        if (sigPending) {
            val pg = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo).create())
            pg.canvas.drawColor(paperColors[n.paper.coerceIn(0, paperColors.size - 1)].toArgb())
            drawSig(pg.canvas, m.toFloat())
            doc.finishPage(pg)
        }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "letter_${n.id}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {}
}

@Composable
fun LibraryScreen(notes: List<Note>, t: (String, String) -> String, onOpen: (Note) -> Unit, onDelete: (Note) -> Unit,
                  lastDeleted: Note?, onUndo: (Note) -> Unit, onExport: (Note) -> Unit, onExportPng: (Note) -> Unit = {}, onBackup: () -> Unit = {}) {
    var query by remember { mutableStateOf("") }
    val shown = if (query.isBlank()) notes else notes.filter { it.title.contains(query, true) || it.body.contains(query, true) }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Text(t("صندوق الرسائل", "YOUR LETTER BOX"), color = Color(0xFFE9D6B7), fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
        Text(t("${notes.size} رسالة محفوظة", "${notes.size} saved letters"), color = Color(0xFFB99A78), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 15.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicTextField(value = query, onValueChange = { query = it }, singleLine = true,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2A2623)).padding(horizontal = 12.dp, vertical = 10.dp),
                textStyle = TextStyle(color = Color(0xFFF1E2C8), fontSize = 14.sp), cursorBrush = SolidColor(Color(0xFFE8C18D)),
                decorationBox = { inner -> if (query.isEmpty()) Text(t("ابحث في رسائلك…", "Search letters…"), color = Color(0xFF9B7B59), fontSize = 14.sp); inner() })
            IconButton(onClick = onBackup) { Icon(Icons.Default.Backup, t("نسخ احتياطي", "Backup"), tint = Color(0xFFD6B99A)) }
        }
        Spacer(Modifier.height(10.dp))
        lastDeleted?.let { d ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF3A2F27)).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t("تم حذف الرسالة", "Letter deleted"), color = Color(0xFFF1E2C8), modifier = Modifier.weight(1f))
                TextButton(onClick = { onUndo(d) }) { Text(t("تراجع", "UNDO"), color = Color(0xFFE8C18D), fontWeight = FontWeight.Bold) }
            }
        }
        if (notes.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.MarkunreadMailbox, null, tint = Color(0xFF987653), modifier = Modifier.size(52.dp))
                    Text(t("صندوقك ما زال فارغاً", "Your letter box is empty"), color = Color(0xFFE5D2B3), modifier = Modifier.padding(top = 12.dp))
                    Text(t("اكتب رسالة ثم اضغط السهم أعلى الشاشة لحفظها.", "Write a letter, then tap the arrow on top to save it."), color = Color(0xFFB99A78), fontSize = 12.sp)
                }
            }
        } else LazyColumn(verticalArrangement = Arrangement.spacedBy(11.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            items(shown, key = { it.id }) { note ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF211E1B)).clickable { onOpen(note) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(6.dp)).background(paperColors[note.paper.coerceIn(0, paperColors.size - 1)]), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Description, null, tint = Color(0xFF765238), modifier = Modifier.size(24.dp))
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(note.title, color = Color(0xFFF1E2C8), fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(note.body.replace('\n', ' '), color = Color(0xFFCAB394), fontSize = 11.sp, maxLines = 2)
                        Text(SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.getDefault()).format(Date(note.date)), color = Color(0xFFAE8D69), fontSize = 9.sp)
                    }
                    IconButton(onClick = { onExportPng(note) }) { Icon(Icons.Default.Image, null, tint = Color(0xFFD6B99A)) }
                    IconButton(onClick = { onExport(note) }) { Icon(Icons.Default.PictureAsPdf, null, tint = Color(0xFFD6B99A)) }
                    IconButton(onClick = { onDelete(note) }) { Icon(Icons.Default.DeleteOutline, null, tint = Color(0xFFD6B99A)) }
                }
            }
        }
    }
}

private fun captionFor(text: String): String {
    val first = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: ""
    return first + "\n\nهل لامستك هذه الكلمات؟\n\n#إرث_الحروف #خواطر #شعر #حزين #اقتباسات #كلمات_مؤثرة #اكسبلور #fyp"
}

private fun shareFile(context: Context, file: File, mime: String) {
    try {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {}
}

private fun exportPng(context: Context, n: Note, typefaces: List<Typeface>) {
    try {
        val w = 1080; val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        c.drawColor(paperColors[n.paper.coerceIn(0, paperColors.size - 1)].toArgb())
        val tf = typefaces[n.font.coerceIn(0, typefaces.size - 1)]
        val layout = buildLayout(n.body, tf, 54f, w - 160, inkColors[n.ink.coerceIn(0, inkColors.size - 1)].toArgb(), 1f, 0.35f, 1.7f)
        c.save(); c.translate(80f, 150f); layout.draw(c); c.restore()
        if (n.sign) {
            val sb = loadSignatureBitmap(context)
            if (sb != null) {
                val sw = 460f; val sh = sw * sb.height / sb.width
                val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true; colorFilter = PorterDuffColorFilter(inkColors[n.ink.coerceIn(0, inkColors.size - 1)].toArgb(), PorterDuff.Mode.SRC_IN) }
                c.drawBitmap(sb, null, RectF((w - sw) / 2f, h - 210f - sh, (w + sw) / 2f, h - 210f), sp)
            }
        }
        val brand = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 40f; color = inkColors[n.ink.coerceIn(0, inkColors.size - 1)].toArgb(); alpha = 170; textAlign = Paint.Align.CENTER }
        c.drawText("إرث الحروف", w / 2f, h - 80f, brand)
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "letter-" + n.id + ".png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shareFile(context, file, "image/png")
    } catch (_: Exception) {}
}

private fun backupNotes(context: Context, notes: List<Note>) {
    try {
        val arr = JSONArray()
        notes.forEach { n -> arr.put(JSONObject().put("id", n.id).put("title", n.title).put("body", n.body).put("date", n.date).put("paper", n.paper).put("font", n.font).put("ink", n.ink).put("sign", n.sign)) }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "typewriter-backup.json")
        file.writeText(arr.toString(2))
        shareFile(context, file, "application/json")
    } catch (_: Exception) {}
}

/** Renders the typing animation to a vertical MP4 (720x1280, H.264, no audio) and opens the share sheet. */
private suspend fun exportVideo(context: Context, text: String, tf: Typeface, paper: Color, ink: Color, speed: Float, signed: Boolean = false, sigStyle: Int = 0, writeMode: Int = 0, shadow: Float = 0f, stretch: Float = 1f, sigSize: Float = 0.56f, sigOpacity: Float = 1f, sigPos: Int = 1) {
    withContext(Dispatchers.IO) {
        var codec: MediaCodec? = null; var muxer: MediaMuxer? = null
        try {
            val w = 720; val h = 1280; val fps = 24
            val chars = clusters(text).size.coerceAtLeast(1)
            val seconds = (chars / speed.coerceIn(1f, 60f)).coerceIn(4f, 40f)
            val typingFrames = (seconds * fps).toInt()
            val holdFrames = if (signed) fps * 2 else fps / 2
            val frames = typingFrames + holdFrames
            val sigBmp = if (signed) loadSignatureBitmap(context) else null
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, "typewriter-" + System.currentTimeMillis() + ".mp4")
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var track = -1; var muxerStarted = false
            val info = MediaCodec.BufferInfo()
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(w * h)
            fun drain(end: Boolean) {
                while (true) {
                    val idx = codec.dequeueOutputBuffer(info, if (end) 10000 else 0)
                    if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        track = muxer.addTrack(codec.outputFormat); muxer.start(); muxerStarted = true
                    } else if (idx >= 0) {
                        val buf = codec.getOutputBuffer(idx)
                        if (buf != null && info.size > 0 && muxerStarted && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            buf.position(info.offset); buf.limit(info.offset + info.size)
                            muxer.writeSampleData(track, buf, info)
                        }
                        codec.releaseOutputBuffer(idx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    } else break
                }
            }
            for (f in 0 until frames) {
                val shown = (chars * (f + 1) / typingFrames).coerceIn(0, chars)
                val endIdx = if (shown == 0) 0 else clusters(text)[shown - 1].second
                val c = AndroidCanvas(bmp)
                c.drawColor(0xFF181818.toInt())
                val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = paper.toArgb() }
                c.drawRoundRect(RectF(36f, 90f, w - 36f, h - 90f), 36f, 36f, paperPaint)
                val layout = buildLayout(text.substring(0, endIdx), tf, 40f, w - 170, ink.toArgb(), 1f, 0.35f, 1.7f, shadow, stretch)
                c.save(); c.translate(85f, 190f); layout.draw(c); c.restore()
                // blinking typing cursor at the current writing point
                if (f < typingFrames && (f * 2 / fps) % 2 == 0) {
                    val lastLine = layout.lineCount - 1
                    val lineEmpty = layout.getLineStart(lastLine) == layout.getLineEnd(lastLine)
                    val rtl = if (endIdx == 0) text.firstOrNull()?.let { isArabicCh(it) } ?: true
                        else layout.getParagraphDirection(lastLine) == Layout.DIR_RIGHT_TO_LEFT
                    val lx = when {
                        lineEmpty -> if (rtl) layout.width.toFloat() else 0f
                        rtl -> layout.getLineLeft(lastLine)
                        else -> layout.getLineRight(lastLine)
                    }
                    val cursorX = 85f + lx + if (rtl) -9f else 9f
                    val cursorTop = 190f + layout.getLineTop(lastLine) + 6f
                    val cursorBottom = 190f + layout.getLineBottom(lastLine) - 6f
                    val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD9412F.toInt() }
                    c.drawRoundRect(RectF(cursorX - 3f, cursorTop, cursorX + 3f, cursorBottom), 3f, 3f, cursorPaint)
                    if (writeMode == 1) {
                        // pen nib at the writing point, body leaning back
                        c.save(); c.rotate(-32f, cursorX, cursorBottom)
                        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF241A12.toInt() }
                        c.drawRoundRect(RectF(cursorX - 13f, cursorBottom - 230f, cursorX + 13f, cursorBottom - 52f), 13f, 13f, bodyPaint)
                        val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE7C873.toInt() }
                        c.drawRect(RectF(cursorX - 13f, cursorBottom - 62f, cursorX + 13f, cursorBottom - 52f), goldPaint)
                        val nib = android.graphics.Path().apply { moveTo(cursorX - 11f, cursorBottom - 52f); lineTo(cursorX + 11f, cursorBottom - 52f); lineTo(cursorX, cursorBottom); close() }
                        c.drawPath(nib, goldPaint)
                        c.restore()
                    }
                }
                // signature appears after typing finishes, in the chosen style (no plain brand text)
                if (sigBmp != null && f >= typingFrames) {
                    val r = ((f - typingFrames + 1).toFloat() / holdFrames).coerceIn(0f, 1f)
                    val sigW = w * sigSize.coerceIn(0.25f, 0.9f); val sigH = sigW * sigBmp.height / sigBmp.width
                    val left = when (sigPos) { 0 -> 60f; 2 -> w - 60f - sigW; else -> (w - sigW) / 2f }
                    val top = h - 150f - sigH
                    fun drawSig(alpha: Float = 1f, dy: Float = 0f, tint: Int = ink.toArgb(), scale: Float = 1f) {
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            isFilterBitmap = true
                            this.alpha = (255 * (alpha * sigOpacity).coerceIn(0f, 1f)).toInt()
                            colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
                        }
                        c.save()
                        if (scale != 1f) c.scale(scale, scale, left + sigW / 2f, top + sigH / 2f)
                        c.drawBitmap(sigBmp, null, RectF(left, top + dy, left + sigW, top + dy + sigH), paint)
                        c.restore()
                    }
                    when (sigStyle) {
                        1 -> drawSig(alpha = r)
                        2 -> drawSig(alpha = (r * 1.6f).coerceAtMost(1f), scale = 1.55f - 0.55f * r)
                        3 -> drawSig(alpha = r, dy = (1f - r) * 60f)
                        4 -> {
                            c.save(); c.clipRect(left + sigW * (1f - r) - 2f, top - 12f, left + sigW + 2f, top + sigH + 12f)
                            drawSig(alpha = 0.35f, dy = -3f, tint = 0xFFE8C18D.toInt())
                            drawSig(alpha = 0.35f, dy = 3f, tint = 0xFFE8C18D.toInt())
                            drawSig(tint = 0xFFB8862B.toInt())
                            c.restore()
                        }
                        5 -> { c.save(); c.clipRect(left - 2f, top - 10f, left + sigW * r + 2f, top + sigH + 10f); drawSig(); c.restore() }
                        else -> { c.save(); c.clipRect(left + sigW * (1f - r) - 2f, top - 10f, left + sigW + 2f, top + sigH + 10f); drawSig(); c.restore() }
                    }
                }
                bmp.getPixels(pixels, 0, w, 0, 0, w, h)
                val inIdx = codec.dequeueInputBuffer(10000)
                if (inIdx >= 0) {
                    val image = codec.getInputImage(inIdx)
                    if (image != null) {
                        val yPlane = image.planes[0]; val uPlane = image.planes[1]; val vPlane = image.planes[2]
                        for (y in 0 until h) {
                            for (x in 0 until w) {
                                val px = pixels[y * w + x]
                                val r = (px shr 16) and 0xFF; val g = (px shr 8) and 0xFF; val b = px and 0xFF
                                val yy = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                                yPlane.buffer.put(y * yPlane.rowStride + x * yPlane.pixelStride, yy.coerceIn(0, 255).toByte())
                                if (y % 2 == 0 && x % 2 == 0) {
                                    val uu = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                                    val vv = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                                    val pos = (y / 2) * uPlane.rowStride + (x / 2) * uPlane.pixelStride
                                    uPlane.buffer.put(pos, uu.coerceIn(0, 255).toByte())
                                    vPlane.buffer.put((y / 2) * vPlane.rowStride + (x / 2) * vPlane.pixelStride, vv.coerceIn(0, 255).toByte())
                                }
                            }
                        }
                    }
                    codec.queueInputBuffer(inIdx, 0, w * h * 3 / 2, f * 1_000_000L / fps, 0)
                }
                drain(false)
            }
            val inIdx = codec.dequeueInputBuffer(10000)
            if (inIdx >= 0) codec.queueInputBuffer(inIdx, 0, 0, frames * 1_000_000L / fps, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            drain(true)
            try { codec.stop() } catch (_: Exception) {}
            try { if (muxerStarted) muxer.stop() } catch (_: Exception) {}
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "تم تصدير الفيديو", Toast.LENGTH_SHORT).show()
                shareFile(context, file, "video/mp4")
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) { Toast.makeText(context, "تعذّر تصدير الفيديو: " + (e.message ?: ""), Toast.LENGTH_LONG).show() }
        } finally {
            try { codec?.release() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
        }
    }
}

private fun loadNotes(prefs: android.content.SharedPreferences): List<Note> {
    return try {
        val arr = JSONArray(prefs.getString("notes", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Note(o.getLong("id"), o.getString("title"), o.getString("body"), o.getLong("date"), o.optInt("paper", 0), o.optInt("font", 0), o.optInt("ink", 0), o.optBoolean("sign", false))
        }.sortedByDescending { it.date }
    } catch (_: Exception) { emptyList() }
}

private fun saveNotes(prefs: android.content.SharedPreferences, notes: List<Note>) {
    val arr = JSONArray()
    notes.forEach { n ->
        arr.put(JSONObject().put("id", n.id).put("title", n.title).put("body", n.body).put("date", n.date).put("paper", n.paper).put("font", n.font).put("ink", n.ink).put("sign", n.sign))
    }
    prefs.edit().putString("notes", arr.toString()).apply()
}
