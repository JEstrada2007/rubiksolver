package com.puremathematica.rubiksolver

import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import rubik.*
import rubik.Result
import kotlin.math.*
import kotlin.random.Random

internal val palette = listOf(Color(0xff303846),Color(0xffdc2929),Color(0xff1758d5),Color.White,Color(0xfff4d329),Color(0xff159447),Color(0xffff851b))
internal val colorNames = listOf("Vacío","Rojo","Azul","Blanco","Amarillo","Verde","Naranja")
data class VisualTurn(val previous: CubeState, val move: Int, val serial: Long)
internal val faceNames = listOf("R · derecha","L · izquierda","B · posterior","F · frontal","U · superior","D · inferior")
class MainActivity: ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { val model: RubikModel=viewModel(); val dark=when(model.theme){"Oscuro"->true;"Claro"->false;else->androidx.compose.foundation.isSystemInDarkTheme()};MaterialTheme(colorScheme=if(dark)darkColorScheme() else lightColorScheme()){Surface(Modifier.fillMaxSize()){RubikApp(model)}} } }
}
class RubikModel(app:Application):AndroidViewModel(app){
    private val prefs=app.getSharedPreferences("rubik",0)
    private var engine:Engine?=null
    private var job:Job?=null
    private var loadJob:Job?=null
    var pendingExport by mutableStateOf("")
    var ready by mutableStateOf(false);private set
    var busy by mutableStateOf(false);private set
    var error by mutableStateOf("");private set
    var stage by mutableIntStateOf(0);private set
    var state by mutableStateOf(GOAL);private set
    var visualTurn by mutableStateOf<VisualTurn?>(null);private set
    private var serial=0L
    private fun visual(previous:CubeState, move:Int?){visualTurn=move?.let{VisualTurn(previous,it,++serial)}}
    var origin by mutableStateOf(GOAL);private set
    var result by mutableStateOf<Result?>(null);private set
    var step by mutableIntStateOf(0);private set
    var playing by mutableStateOf(false)
    var page by mutableStateOf("Inicio")
        private set
    fun navigate(p:String){if(!ready)return;playing=false;page=p;persistSession()}
    var scramble by mutableStateOf(prefs.getString("scramble", "") ?: "")
        private set
    fun editScramble(v:String){scramble=v.take(4096);prefs.edit().putString("scramble",scramble).apply()}
    var theme by mutableStateOf(prefs.getString("theme","Sistema")?:"Sistema");private set
    var speed by mutableFloatStateOf(prefs.getFloat("speed",0.6f));private set
    var length by mutableIntStateOf(prefs.getInt("length",25));private set
    var historyEnabled by mutableStateOf(prefs.getBoolean("historyEnabled",true));private set
    var history by mutableStateOf(loadHistory());private set
    var initMs by mutableLongStateOf(0);private set
    private val undo=ArrayDeque<CubeState>();private val redo=ArrayDeque<CubeState>()
    var keepAwake by mutableStateOf(prefs.getBoolean("keepAwake",true)); private set
    var haptics by mutableStateOf(prefs.getBoolean("haptics",true)); private set
    var paletteName by mutableStateOf(prefs.getString("palette","Clásica")?:"Clásica"); private set
    var customColors by mutableStateOf(loadColors()); private set
    var draft by mutableStateOf(loadDraft()); private set
    var draftSelected by mutableIntStateOf(prefs.getInt("draftSelected",3).coerceIn(0,6)); private set
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set
    private fun stateArray(s:CubeState)=JSONArray(s.expanded().map{it.toInt()})
    private fun readState(a:JSONArray):CubeState {require(a.length()==40);return validate(CubeState(ByteArray(40){val v=a.getInt(it);require(v in 0..11);v.toByte()}))}
    private fun stackArray(s:ArrayDeque<CubeState>)=JSONArray(s.map{stateArray(it)})
    private fun readStack(a:JSONArray?,target:ArrayDeque<CubeState>){target.clear();if(a!=null)for(i in maxOf(0,a.length()-100) until a.length())target.addLast(readState(a.getJSONArray(i)))}
    private fun flags(){canUndo=undo.isNotEmpty();canRedo=redo.isNotEmpty()}
    private fun push(stack:ArrayDeque<CubeState>,s:CubeState){if(stack.size>=100)stack.removeFirst();stack.addLast(s)}
    private fun record(s:CubeState,r:Result)=JSONObject().put("date",System.currentTimeMillis()).put("state",stateArray(s)).put("solution",notation(r.solution)).put("htm",r.htm).put("qtm",r.qtm).put("seconds",r.seconds).put("nodes",r.nodes).put("baseline",r.usedBaseline).put("verified",r.verified)
    private fun persistSession(){flags();val j=JSONObject().put("state",stateArray(state)).put("origin",stateArray(origin)).put("step",step).put("page",page).put("undo",stackArray(undo)).put("redo",stackArray(redo));result?.let{r->j.put("result",record(origin,r).put("stages",JSONArray(r.stages.map{notation(it)})).put("orientationFallback",r.orientationFallback))};prefs.edit().putString("sessionV2",j.toString()).putString("scramble",scramble).apply()}
    private fun restoreSession(){val raw=prefs.getString("sessionV2",null)?:return;runCatching{val j=JSONObject(raw);val saved=readState(j.getJSONArray("state"));val start=readState(j.getJSONArray("origin"));val r=j.optJSONObject("result");if(r!=null){val w=parse(r.getString("solution"));require(engine!!.verify(start,w));val n=j.getInt("step");require(n in 0..w.size&&engine!!.applySequence(start,w.take(n))==saved);val stages=r.optJSONArray("stages");result=Result(w,r.getDouble("seconds"),if(stages==null)emptyList() else List(stages.length()){parse(stages.getString(it))},r.getInt("nodes"),r.optBoolean("baseline"),r.optBoolean("orientationFallback"),true);step=n;origin=start}else{origin=saved;result=null;step=0};state=saved;readStack(j.optJSONArray("undo"),undo);readStack(j.optJSONArray("redo"),redo);page=j.optString("page","Inicio").takeIf{it in listOf("Inicio","Simulador","Scramble","Cubo físico","Resolución","Historial","Estadísticas","Laboratorio","Configuración")}?:"Inicio";flags()}.onFailure{state=GOAL;origin=GOAL;result=null;step=0;undo.clear();redo.clear();flags();error="No se pudo restaurar la sesión anterior"}}
    private fun loadDraft():IntArray=runCatching{val a=JSONArray(prefs.getString("draft","[]"));IntArray(54){a.getInt(it).also{v->require(v in 0..6)}}.also{require((0..5).all{f->it[f*9+4]==Geometry.colors[f]})}}.getOrElse{blankFacelets()}
    private fun loadColors():List<Color> = runCatching{val a=JSONArray(prefs.getString("customColors","[]"));require(a.length()==6);listOf(palette[0])+List(6){Color(a.getLong(it).toInt())}}.getOrDefault(palette)
    fun setColor(id:Int,argb:Int){if(id !in 1..6)return;customColors=customColors.toMutableList().also{it[id]=Color(argb or 0xff000000.toInt())};prefs.edit().putString("customColors",JSONArray(customColors.drop(1).map{it.toArgb().toLong()}).toString()).apply();updatePalette("Personalizada")}
    fun updatePalette(v:String){paletteName=v;prefs.edit().putString("palette",v).apply()}
    fun updateKeepAwake(v:Boolean){keepAwake=v;prefs.edit().putBoolean("keepAwake",v).apply()}
    fun updateHaptics(v:Boolean){haptics=v;prefs.edit().putBoolean("haptics",v).apply()}
    fun selectDraft(v:Int){draftSelected=v;prefs.edit().putInt("draftSelected",v).apply()}
    private fun saveDraft(){prefs.edit().putString("draft",JSONArray(draft.toList()).toString()).apply()}
    fun paint(i:Int){if(!busy&&i in 0..53&&i%9!=4){draft=draft.copyOf().also{it[i]=draftSelected};saveDraft()}}
    fun resetDraft(fromCurrent:Boolean){if(!busy){draft=if(fromCurrent)Geometry.facelets(state) else blankFacelets();saveDraft()}}
    fun submitDraft(){if(!busy&&ready)runCatching{Geometry.fromFacelets(draft)}.onSuccess{loadState(it);navigate("Simulador")}.onFailure(::reportError)}
    fun toggleFavorite(record:String){history=history.map{if(it==record)JSONObject(it).let{j->j.put("favorite",!j.optBoolean("favorite")).toString()}else it};saveHistory()}
    fun exportCsv():String=historyCsv(history.map{JSONObject(it)}.map{j->listOf(j.optLong("date").toString(),j.optInt("htm").toString(),j.optInt("qtm").toString(),j.optDouble("seconds").toString(),j.optInt("nodes").toString(),j.optBoolean("verified").toString(),j.optBoolean("favorite").toString(),j.optString("solution"))})
    init { load() }
    private fun loadHistory():List<String> = runCatching { val a=JSONArray(prefs.getString("history","[]"));(0 until a.length()).map{a.getJSONObject(it).toString()} }.getOrDefault(emptyList())
    fun load(){if(loadJob?.isActive==true||ready)return;error="";loadJob=viewModelScope.launch{try{val start=System.nanoTime();engine=withContext(Dispatchers.IO){Engine(Tables(getApplication<Application>().assets.open("d6b32.bin").use{it.readBytes()}))};initMs=(System.nanoTime()-start)/1_000_000;restoreSession();ready=true}catch(e:Exception){error="Error al cargar recursos: ${e.message}"}}}
    private fun change(s:CubeState, move:Int?=null){if(s==state&&result==null)return;visual(state,move);push(undo,state);redo.clear();state=s;origin=s;result=null;step=0;playing=false;error="";persistSession()}
    fun loadState(s:CubeState){if(ready&&!busy)runCatching{validate(s);change(s)}.onFailure{error=it.message?:"Estado inválido"}}
    fun move(m:Int){if(!busy&&ready)change(engine!!.applyMove(state,m),m)}
    fun reset(){if(ready&&!busy){change(GOAL);editScramble("")}}
    fun undo(){if(ready&&!busy&&undo.isNotEmpty()){push(redo,state);visualTurn=null;state=undo.removeLast();origin=state;result=null;step=0;playing=false;persistSession()}}
    fun redo(){if(ready&&!busy&&redo.isNotEmpty()){push(undo,state);visualTurn=null;state=redo.removeLast();origin=state;result=null;step=0;playing=false;persistSession()}}
    fun applyScramble(){if(!busy&&ready)runCatching{change(engine!!.applySequence(GOAL,parse(scramble)));error="";navigate("Simulador")}.onFailure{error=it.message?:"Notación inválida"}}
    fun randomScramble(){var last=-1;val w=List(length){val f=(0..5).filter{it!=last}.random();last=f;f*3+Random.nextInt(3)};editScramble(notation(w));applyScramble()}
    fun uniform(){if(busy||!ready)return;val p=(1..12).shuffled();val q=(1..8).shuffled();val z=IntArray(35);for(i in 0..10)z[i]=p[i];for(i in 0..5)z[11+i]=q[i];for(i in 17..27)z[i]=Random.nextInt(2);for(i in 28..34)z[i]=Random.nextInt(3);editScramble("");change(fromCompact(z));navigate("Simulador")}
    fun solve(){if(!ready||busy)return;val input=state;origin=input;result=null;step=0;playing=false;busy=true;error="";stage=1;navigate("Resolución");job=viewModelScope.launch{try{val r=withContext(Dispatchers.Default){val context=coroutineContext;engine!!.solve(input,cancel={!context.isActive},stage={s->viewModelScope.launch{if(busy)stage=s}})};result=r;persistSession();if(historyEnabled){val record=JSONObject().put("date",System.currentTimeMillis()).put("state",JSONArray(input.expanded().map{it.toInt()})).put("solution",notation(r.solution)).put("htm",r.htm).put("qtm",r.qtm).put("seconds",r.seconds).put("nodes",r.nodes).put("baseline",r.usedBaseline).put("verified",r.verified);history=(listOf(record.toString())+history).take(500);saveHistory()}}catch(e:CancellationException){error="Resolución cancelada";throw e}catch(e:Cancelled){error="Resolución cancelada"}catch(e:Exception){error=e.message?:"Error de resolución"}finally{busy=false;stage=0}}}
    fun cancel(){job?.cancel()}
    fun seek(i:Int){if(busy||!ready)return;val r=result?:return;val dest=i.coerceIn(0,r.htm);if(dest==step)return;visual(state,when(dest){step+1->r.solution[step];step-1->inverse(r.solution[dest]);else->null});step=dest;state=engine!!.applySequence(origin,r.solution.take(step));persistSession()}
    fun restore(record:String){if(busy||!ready)return;runCatching{val j=JSONObject(record);val a=j.getJSONArray("state");val s=validate(CubeState(ByteArray(a.length()){val v=a.getInt(it);require(v in 0..11);v.toByte()}));val w=parse(j.getString("solution"));require(engine!!.verify(s,w));change(s);result=Result(w,j.getDouble("seconds"),emptyList(),j.getInt("nodes"),j.optBoolean("baseline"),false,true);navigate("Resolución")}.onFailure{error=it.message?:"Registro inválido"}}
    fun saveHistory(){prefs.edit().putString("history",JSONArray(history.map{JSONObject(it)}).toString()).apply()}
    fun clearHistory(){history=emptyList();saveHistory()}
    fun deleteHistory(record:String){history=history.filter{it!=record};saveHistory()}
    fun updateTheme(v:String){theme=v;prefs.edit().putString("theme",v).apply()}
    fun updateSpeed(v:Float){speed=v;prefs.edit().putFloat("speed",v).apply()}
    fun updateLength(v:Int){length=v;prefs.edit().putInt("length",v).apply()}
    fun updateHistory(v:Boolean){historyEnabled=v;prefs.edit().putBoolean("historyEnabled",v).apply()}
    fun clearError(){error=""}
    fun reportError(e:Throwable){error=e.message?:"Error"}
    fun importState(text:String){if(busy||!ready)return;runCatching{val j=JSONObject(text);val a=j.getJSONArray("state");require(a.length()==40);val b=ByteArray(40){val v=a.getInt(it);require(v in 0..11);v.toByte()};change(validate(CubeState(b)));navigate("Simulador")}.onFailure(::reportError)}
    fun exportState():String=JSONObject().put("format","RubikSolver-40-v1").put("state",JSONArray(state.expanded().map{it.toInt()})).toString()
    fun exportHistory():String=JSONArray(history.map{JSONObject(it)}).toString()
}
private data class P3(val x:Double,val y:Double,val z:Double){operator fun plus(v:P3)=P3(x+v.x,y+v.y,z+v.z);operator fun times(s:Double)=P3(x*s,y*s,z*s)}
private fun V.p()=P3(x.toDouble(),y.toDouble(),z.toDouble())
@Composable internal fun CubeView(state:CubeState,turn:VisualTurn?=null,speed:Float=0.6f,colors:List<Color> = palette,reset:Int=0,turnMode:Boolean=false,onMove:((Int)->Unit)?=null){
    var yaw by remember(reset){mutableFloatStateOf(-0.6f)}
    var pitch by remember(reset){mutableFloatStateOf(0.5f)}
    val currentMove by rememberUpdatedState(onMove)
    val anim=remember(turn){Animatable(if(turn==null)1f else 0f)}
    LaunchedEffect(turn){if(turn!=null)anim.animateTo(1f,tween(durationMillis=(650-500*speed).toInt()))}
    val fraction=anim.value.toDouble()
    val matrix=remember(state,turn,fraction>=1.0){Geometry.matrix(if(turn!=null&&fraction<1.0)turn.previous else state)}
    Canvas(Modifier.fillMaxWidth().height(235.dp).pointerInput(turnMode,reset,onMove!=null,turn){var start=Offset.Zero;var total=Offset.Zero;detectDragGestures(onDragStart={start=it;total=Offset.Zero},onDragEnd={if(turnMode&&currentMove!=null&&anim.value>=1f){faceGesture(XY(start.x.toDouble(),start.y.toDouble()),XY(total.x.toDouble(),total.y.toDouble()),size.width.toDouble(),size.height.toDouble(),yaw.toDouble(),pitch.toDouble())?.let{currentMove?.invoke(it)}}},onDragCancel={total=Offset.Zero}){change,drag->change.consume();if(turnMode)total+=drag else {yaw+=drag.x*.009f;pitch=(pitch+drag.y*.009f).coerceIn(-1.5f,1.5f)}}}){
        fun view(p:P3):P3{val x=p.x*cos(yaw.toDouble())-p.y*sin(yaw.toDouble());val y=p.x*sin(yaw.toDouble())+p.y*cos(yaw.toDouble());return P3(x,y*sin(pitch.toDouble())+p.z*cos(pitch.toDouble()),-y*cos(pitch.toDouble())+p.z*sin(pitch.toDouble()))}
        val scale=min(size.width,size.height)/5.4f
        fun screen(p:P3)=Offset(size.width/2+(p.x*scale).toFloat(),size.height/2-(p.y*scale).toFloat())
        val (axis,side)=when(turn?.move?.let{MOVE_NAMES[it][0]}){'R'->0 to 1;'L'->0 to -1;'U'->2 to 1;'D'->2 to -1;'F'->1 to -1;'B'->1 to 1;else->0 to 0}
        val theta=if(turn!=null&&fraction<1.0)-side*intArrayOf(1,-1,2)[turn.move%3]*PI/2*fraction else 0.0
        fun rot(p:P3):P3{val c=cos(theta);val s=sin(theta);return when(axis){0->P3(p.x,c*p.y-s*p.z,s*p.y+c*p.z);1->P3(c*p.x+s*p.z,p.y,-s*p.x+c*p.z);else->P3(c*p.x-s*p.y,s*p.x+c*p.y,p.z)}}
        data class Face(val depth:Double,val points:List<P3>,val color:Int)
        val faces=ArrayList<Face>()
        for(i in 0..25){val off=i*9;val p=P3(matrix[off].toDouble(),matrix[off+1].toDouble(),matrix[off+2].toDouble());val affected=theta!=0.0&&matrix[off+axis]==side
            for(j in 0..5){val color=matrix[off+3+j];if(color==0)continue;val d=Geometry.dirs[j].p();if(view(if(affected)rot(d) else d).z<=0)continue;val a=if(j<2)P3(0.0,1.0,0.0)else P3(1.0,0.0,0.0);val b=if(j>=4)P3(0.0,1.0,0.0)else P3(0.0,0.0,1.0);val c=p+d*.5;val pts=listOf(c+a*.46+b*.46,c+a*(-.46)+b*.46,c+a*(-.46)+b*(-.46),c+a*.46+b*(-.46)).map{view(if(affected)rot(it)else it)};faces.add(Face(view(if(affected)rot(c)else c).z,pts,color))}
        }
        for(f in faces.sortedBy{it.depth}){val pts=f.points.map{screen(it)};val path=Path().apply{moveTo(pts[0].x,pts[0].y);for(p in pts.drop(1))lineTo(p.x,p.y);close()};drawPath(path,colors[f.color]);drawPath(path,Color(0xff111827),style=Stroke(2f))}
    }
}
