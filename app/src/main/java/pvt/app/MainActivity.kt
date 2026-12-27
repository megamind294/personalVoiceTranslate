package pvt.app

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.*
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.*
import org.json.JSONArray
import java.text.DateFormat
import java.util.Date
import pvt.app.Session as S

class MainActivity: ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        Piper.audioManager=applicationContext.getSystemService(android.media.AudioManager::class.java)
        Speech.init(this)
        if(!S.running) S.load(this)
        val controller=WindowCompat.getInsetsController(window,window.decorView)
        controller.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        setContent { App() }
    }

    private fun begin() {
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED ||
            !getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()) {
            S.warning="Enable microphone and notifications in Android app settings."
            return
        }
        startForegroundService(Intent(this,Interpreter::class.java))
    }

    @Composable fun App() {
        var dark by remember { mutableStateOf(true) }
        var page by remember { mutableIntStateOf(0) }
        var busy by remember { mutableStateOf(false) }
        val scope=rememberCoroutineScope()
        val permissions=rememberLauncherForActivityResult(RequestMultiplePermissions()){ begin() }
        val install=rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if(uri!=null && !S.running) {
                busy=true
                scope.launch {
                    try {
                        S.profile=withContext(Dispatchers.IO){Models(applicationContext).install(uri){S.state="Importing $it MB"}}
                        S.warning=""
                    } catch (_:Exception) { S.warning="Import failed. Check ZIP version and free space." }
                    finally { busy=false; S.state="Ready" }
                }
            }
        }
        var export by remember { mutableStateOf("") }
        val saveFile=rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->
            if(uri!=null) scope.launch(Dispatchers.IO) {
                runCatching { requireNotNull(contentResolver.openOutputStream(uri)).bufferedWriter().use{it.write(export)} }
                    .onFailure { S.warning="Export failed" }
                export=""
            }
        }
        LaunchedEffect(S.running) {
            if(S.running) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        MaterialTheme(colorScheme=if(dark) darkColorScheme(primary=Color(0xFF76E6CA),background=Color(0xFF0C131B),
            surfaceVariant=Color(0xFF192532)) else lightColorScheme(primary=Color(0xFF006B5A))) {
            Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
                Column(Modifier.safeDrawingPadding().padding(horizontal=16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(vertical=14.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text("Personal Voice Translate",fontSize=19.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                        Text("●  Offline",color=MaterialTheme.colorScheme.primary,fontSize=13.sp)
                    }
                    val status=when {
                        S.speaking -> "Speaking · wait for the mic"
                        S.paused -> "Paused"
                        S.interrupted && S.running -> "Audio interrupted"
                        S.mode=="Manual" && S.running && !S.holding -> "Hold to speak"
                        S.capturing -> "Mic on   /   ${S.state}"
                        else -> S.state
                    }
                    Text(status+if(S.queue>0)"  ·  ${S.queue} queued" else "",color=MaterialTheme.colorScheme.primary)
                    if(S.warning.isNotEmpty()) Text(S.warning+"  ×",color=MaterialTheme.colorScheme.error,
                        modifier=Modifier.clickable{S.warning=""}.padding(vertical=6.dp))
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical=10.dp),
                        verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        if(S.profile=="Missing" || page==1) {
                            Text("Voice models   ·   ${S.profile}",fontWeight=FontWeight.Bold)
                            Text("Import PVT-tiny.zip or PVT-base.zip. Allow 320 MB of free space.")
                            Button({install.launch(arrayOf("*/*"))},enabled=!S.running && !busy && !S.speaking){ Text("Import model bundle") }
                        }
                        when(page) {
                            0 -> {
                                val turn=S.latest
                                for(code in listOf("pl","en")) {
                                    val source=turn?.lang==code
                                    val txt=if(turn==null) "" else if(source) turn.source else turn.target
                                    Surface(Modifier.fillMaxWidth().rotate(if(code=="pl" && S.mode=="Tabletop") 180f else 0f),
                                        shape=MaterialTheme.shapes.extraLarge,color=MaterialTheme.colorScheme.surfaceVariant) {
                                        Column(Modifier.padding(20.dp).heightIn(min=108.dp)) {
                                            val title=if(code=="pl") "PL    Polski" else "EN    English"
                                            Text(title+if(turn==null) "" else if(source) "   ·   Original" else "   ·   Translation",
                                                fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary)
                                            Spacer(Modifier.height(12.dp))
                                            Text(txt.ifBlank { if(code=="pl") "Powiedz coś…" else "Say something…" },
                                                fontSize=23.sp,lineHeight=30.sp)
                                        }
                                    }
                                }
                                if(turn?.uncertain==true) Text("Low confidence · check both texts",color=MaterialTheme.colorScheme.error)
                                if(S.partial.isNotBlank()) Text(S.partial)
                                Wave()
                                if(!S.running) Text("Start with both speakers’ consent. Wait while the translation plays.")
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center) {
                                    if(S.running && S.mode=="Manual") {
                                        Surface(Modifier.pointerInput(Unit) {
                                            detectTapGestures(onPress={S.holding=true; try {tryAwaitRelease()} finally {S.holding=false}})
                                        },shape=CircleShape,color=MaterialTheme.colorScheme.primary){
                                            Text("Hold to talk",Modifier.padding(24.dp))
                                        }
                                    } else Button({
                                        if(S.running) { S.paused=!S.paused; if(S.paused) Speech.stop() }
                                        else permissions.launch(if(Build.VERSION.SDK_INT>=33)
                                            arrayOf(Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS)
                                            else arrayOf(Manifest.permission.RECORD_AUDIO))
                                    },enabled=!busy && S.profile!="Missing" && !S.speaking,modifier=Modifier.height(66.dp)){
                                        if(!S.running) {
                                            val color=MaterialTheme.colorScheme.onPrimary
                                            Canvas(Modifier.size(24.dp)) {
                                                drawLine(color,Offset(center.x,size.height*.17f),Offset(center.x,size.height*.51f),7.dp.toPx(),StrokeCap.Round)
                                                drawArc(color,0f,180f,false,Offset(size.width*.18f,size.height*.15f),androidx.compose.ui.geometry.Size(size.width*.64f,size.height*.64f),style=androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                                                drawLine(color,Offset(center.x,size.height*.79f),Offset(center.x,size.height*.98f),2.dp.toPx())
                                            }
                                            Spacer(Modifier.width(10.dp))
                                        }
                                        Text(if(!S.running)"Start microphone" else if(S.paused)"Resume" else "Pause",fontSize=18.sp)
                                    }
                                    if(S.running) TextButton({startService(Intent(this@MainActivity,Interpreter::class.java).setAction("stop"))}){Text("Stop")}
                                }
                                Row {
                                    TextButton({scope.launch {turn?.let{Speech.play(it)}}},enabled=turn!=null && !S.running && !S.speaking){Text("Replay")}
                                    if(S.speaking) TextButton({Speech.stop()}){Text("Skip voice")}
                                }
                                Adjust("Volume",S.volume,0f..1f){S.volume=it}
                                if(S.recent.size>1) {
                                    Text("Earlier this session",fontWeight=FontWeight.Bold)
                                    for(t in S.recent.drop(1)){
                                        Text(t.source)
                                        Text(t.target,color=MaterialTheme.colorScheme.primary)
                                        HorizontalDivider()
                                    }
                                }
                            }
                            1 -> {
                                Choice("Mode",S.mode,listOf("Auto","Tabletop","Long","Listen","Manual","Silent","Headphones"),!S.running){S.mode=it}
                                if(S.mode=="Listen") Choice("Translate into",S.target,listOf("en","pl")){S.target=it}
                                else Choice("Spoken language",S.language,listOf("auto","pl","en")){S.language=it}
                                Text("Headphones mode requests a connected headset for Piper. Android voices follow system routing.")
                                Adjust("Pause · "+if(S.pause==0f)"adaptive" else "%.1f s".format(S.pause),S.pause,0f..5f){S.pause=if(it<.3f)0f else it.coerceAtLeast(.5f)}
                                Adjust("Voice speed",S.speed,.6f..1.4f){S.speed=it}
                                Adjust("Pitch",S.pitch,.7f..1.3f){S.pitch=it}
                                for(code in listOf("pl","en")) {
                                    val options=listOf("Piper") + Speech.voices.filter{it.locale.language==code}.map{it.name}
                                    Choice("$code voice",Speech.selected[code]?:options.firstOrNull()?:"Install offline voice",options){Speech.selected[code]=it}
                                }
                                Toggle("Use one recognition thread",S.eco){S.eco=it}
                                Toggle("Dark theme",dark){dark=it}
                                Toggle("Save last 500 turns on device",S.save){S.save=it; S.persist(applicationContext)}
                                TextButton({requestedOrientation=if(requestedOrientation==ActivityInfo.SCREEN_ORIENTATION_LOCKED)
                                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else ActivityInfo.SCREEN_ORIENTATION_LOCKED}) {Text("Toggle rotation lock")}
                                TextButton({runCatching{startLockTask()}.onFailure{S.warning="Enable Android screen pinning first."}}){Text("Pin app")}
                                TextButton({Models(applicationContext).delete();S.profile="Missing"},enabled=!S.running && !busy && !S.speaking){Text("Delete models")}
                            }
                            2 -> {
                                var query by remember { mutableStateOf("") }
                                OutlinedTextField(query,{query=it},label={Text("Search history")})
                                Row {
                                    TextButton({export=JSONArray(S.history.map{it.json()}).toString(2);saveFile.launch("conversation.txt")}){Text("Export")}
                                    TextButton({S.history=emptyList();S.recent=emptyList();S.latest=null;S.persist(applicationContext)}){Text("Delete all")}
                                }
                                for(t in S.history.filter{it.source.contains(query,true)||it.target.contains(query,true)}) {
                                    Text("${DateFormat.getDateTimeInstance().format(Date(t.time))} · ${t.lang.uppercase()}")
                                    Text(t.source)
                                    Text(t.target,color=MaterialTheme.colorScheme.primary)
                                    Row {
                                        TextButton({scope.launch{Speech.play(t)}},enabled=!S.running && !S.speaking){Text("Replay")}
                                        TextButton({S.history=S.history-t;S.persist(applicationContext)}){Text("Delete")}
                                    }
                                    HorizontalDivider()
                                }
                            }
                            else -> {
                                var report by remember { mutableStateOf("") }
                                LaunchedEffect(Unit) { while(true) {report=S.diagnostics(applicationContext);delay(1500)} }
                                Text(report,lineHeight=26.sp)
                                Button({export=report+"\n\nasr_ms,mt_ms,segment_to_text_ms,queue,pss_mib\n"+S.summaries.joinToString("\n"); saveFile.launch("diagnostics.txt")}){Text("Export diagnostics")}
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                        listOf("Talk","Setup","History","Stats").forEachIndexed { index,name ->
                            TextButton({page=index}){Text(name,fontWeight=if(page==index)FontWeight.Bold else FontWeight.Normal,
                                color=if(page==index)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground)}
                        }
                    }
                }
            }
        }
    }
}

@Composable fun Wave() {
    val ink=MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(40.dp)) {
        S.levels.forEachIndexed { i,value ->
            val x=size.width*(i+.5f)/36
            val h=if(S.capturing && !S.speaking) 2+value*size.height*.45f else 2f
            drawLine(ink,Offset(x,center.y-h),Offset(x,center.y+h),4.dp.toPx(),StrokeCap.Round)
        }
    }
}
@Composable fun Adjust(label:String,value:Float,range:ClosedFloatingPointRange<Float>,change:(Float)->Unit) {
    Text(label)
    Slider(value,change,valueRange=range)
}
@Composable fun Toggle(label:String,value:Boolean,change:(Boolean)->Unit) {
    Row(verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f));Switch(value,change)}
}
@Composable fun Choice(label:String,value:String,options:List<String>,enabled:Boolean=true,change:(String)->Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({open=true},enabled=enabled && options.isNotEmpty()){Text("$label   ·   $value  ▾")}
        DropdownMenu(open,{open=false}) {
            options.forEach { item -> DropdownMenuItem({Text(item)},{change(item);open=false}) }
        }
    }
}
