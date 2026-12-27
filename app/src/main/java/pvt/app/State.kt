package pvt.app

import android.app.ActivityManager
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject

data class Turn(val lang: String, val source: String, val target: String,
                val uncertain: Boolean, val time: Long = System.currentTimeMillis()) {
    val to get() = if (lang == "pl") "en" else "pl"
    fun json() = JSONObject().put("language",lang).put("original",source)
        .put("translation",target).put("uncertain",uncertain).put("time",time)
}

object Session {
    var running by mutableStateOf(false)
    var paused by mutableStateOf(false)
    var interrupted by mutableStateOf(false)
    var speaking by mutableStateOf(false)
    var capturing by mutableStateOf(false)
    var mode by mutableStateOf("Auto")
    var target by mutableStateOf("en")
    var recent by mutableStateOf(listOf<Turn>())
    var language by mutableStateOf("auto")
    var pause by mutableFloatStateOf(0f)
    var speed by mutableFloatStateOf(1f)
    var pitch by mutableFloatStateOf(1f)
    var volume by mutableFloatStateOf(.85f)
    var eco by mutableStateOf(false)
    var save by mutableStateOf(false)
    var holding by mutableStateOf(false)
    var profile by mutableStateOf("Missing")
    var state by mutableStateOf("Ready")
    var warning by mutableStateOf("")
    var partial by mutableStateOf("")
    var latest by mutableStateOf<Turn?>(null)
    var levels by mutableStateOf(List(36){0f})
    var queue by mutableIntStateOf(0)
    var asr by mutableLongStateOf(-1)
    var mt by mutableLongStateOf(-1)
    var generation by mutableLongStateOf(-1)
    var voice by mutableLongStateOf(-1)
    var total by mutableLongStateOf(-1)
    var effects by mutableStateOf("Not started")
    var summaries by mutableStateOf(listOf<String>())
    var history by mutableStateOf(listOf<Turn>())
    fun load(c: Context) {
        val prefs = c.getSharedPreferences("private",0)
        save = prefs.getBoolean("save",false)
        val rows = JSONArray(prefs.getString("history","[]"))
        history = List(rows.length()) {
            val row=rows.getJSONObject(it)
            Turn(row.getString("language"),row.getString("original"),row.getString("translation"),
                row.getBoolean("uncertain"),row.getLong("time"))
        }
        profile = if (Models(c).root.exists()) "Installed" else "Missing"
    }
    fun persist(c: Context) {
        c.getSharedPreferences("private",0).edit().putBoolean("save",save)
            .putString("history",JSONArray(history.map { it.json() }).toString()).apply()
    }
    fun hot(c: Context) = Build.VERSION.SDK_INT >= 29 &&
        c.getSystemService(PowerManager::class.java).currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
    fun diagnostics(c: Context): String {
        val mem = ActivityManager.MemoryInfo()
        c.getSystemService(ActivityManager::class.java).getMemoryInfo(mem)
        val audio=c.getSystemService(AudioManager::class.java)
        fun ms(t:Long) = if (t<0) "—" else "$t ms"
        val thermal=if(Build.VERSION.SDK_INT>=29) c.getSystemService(PowerManager::class.java).currentThermalStatus.toString() else "Unavailable"
        return """
            ${Build.MODEL} · Android ${Build.VERSION.RELEASE}
            ${Build.SUPPORTED_ABIS.first()} · CPU inference
            RAM ${mem.availMem/1048576} / ${mem.totalMem/1048576} MiB available
            App PSS ${android.os.Debug.getPss()/1024} MiB
            Storage ${c.filesDir.usableSpace/1048576} MiB free
            Process CPU time ${Process.getElapsedCpuTime()} ms
            Thermal status $thermal
            Output ${audio.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)} Hz
            Output device types ${audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map{it.type}}
            $effects
            Model $profile · OPUS 1.9
            Queued $queue
            Recognition ${ms(asr)}
            Translation ${ms(mt)}
            Neural synthesis ${ms(generation)}
            TTS request to start ${ms(voice)}
            Segment end to output ${ms(total)}
        """.trimIndent()
    }
}
