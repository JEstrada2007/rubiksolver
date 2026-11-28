package com.puremathematica.rubiksolver

import android.app.Activity
import android.content.Intent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.json.JSONObject
import rubik.*
import kotlin.math.roundToInt

private val vivid = listOf(palette[0],Color(0xffef5350),Color(0xff42a5f5),Color(0xfffafafa),Color(0xffffeb3b),Color(0xff66bb6a),Color(0xffffa726))
private fun colors(m:RubikModel)=when(m.paletteName){"Brillante"->vivid;"Personalizada"->m.customColors;else->palette}
private val mainTabs=listOf("Inicio","Simulador","Resolución","Historial","Laboratorio")
private val icons=listOf("⌂","▧","▶","◷","∑")
private fun tabFor(page:String)=when(page){"Cubo físico","Scramble"->"Simulador";"Estadísticas"->"Historial";"Configuración"->"Inicio";else->page}
@Composable internal fun RubikApp(m:RubikModel){
    val ctx=LocalContext.current;val clipboard=LocalClipboardManager.current
    val haptic=LocalHapticFeedback.current
    val touch:()->Unit={if(m.haptics)haptic.performHapticFeedback(HapticFeedbackType.LongPress)}
    var elapsed by remember{mutableLongStateOf(0)}
    var resetView by rememberSaveable{mutableIntStateOf(0)}
    var turnMode by rememberSaveable{mutableStateOf(false)}
    var confirm by remember{mutableStateOf<String?>(null)}
    var deleteRecord by remember{mutableStateOf<String?>(null)}
    val jsonExporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->if(uri!=null)runCatching{ctx.contentResolver.openOutputStream(uri)?.use{it.write(m.pendingExport.toByteArray())}?:error("No se pudo escribir")}.onFailure(m::reportError);m.pendingExport=""}
    val csvExporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")){uri->if(uri!=null)runCatching{ctx.contentResolver.openOutputStream(uri)?.use{it.write(m.pendingExport.toByteArray())}?:error("No se pudo escribir")}.onFailure(m::reportError);m.pendingExport=""}
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null)runCatching{val data=ctx.contentResolver.openInputStream(uri)?.use{input->val out=java.io.ByteArrayOutputStream();val buf=ByteArray(4096);while(true){val n=input.read(buf);if(n<0)break;require(out.size()+n<=65536){"Archivo demasiado grande"};out.write(buf,0,n)};out.toString("UTF-8")}?:error("No se pudo leer");m.importState(data)}.onFailure(m::reportError)}
    fun paste(){val s=clipboard.getText()?.text?.trim().orEmpty();if(s.isEmpty()){m.reportError(IllegalArgumentException("Portapapeles vacío"));return};if(s.startsWith("{"))m.importState(s) else {m.editScramble(s);m.navigate("Scramble")}}
    LaunchedEffect(m.busy){if(m.busy){val t=android.os.SystemClock.elapsedRealtime();while(m.busy){elapsed=android.os.SystemClock.elapsedRealtime()-t;delay(100)}}}
    LaunchedEffect(m.playing,m.result,m.speed,m.page){while(m.playing&&m.page=="Resolución"){val r=m.result?:break;if(m.step>=r.htm){m.playing=false;break};delay((1100-900*m.speed).toLong());m.seek(m.step+1)}}
    val awake=m.keepAwake&&(m.page=="Resolución"||m.page=="Cubo físico")
    DisposableEffect(awake,ctx){val w=(ctx as? Activity)?.window;if(awake)w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);onDispose{w?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)}}
    BackHandler(m.ready&&m.page!="Inicio"){m.navigate("Inicio")}
    val cs=colors(m);val editable=m.ready&&!m.busy
    if(confirm!=null||deleteRecord!=null){AlertDialog(onDismissRequest={confirm=null;deleteRecord=null},title={Text("Confirmar acción")},text={Text(when(confirm){"reset"->"¿Reiniciar el cubo actual? Puedes deshacerlo.";"clear"->"¿Eliminar todos los registros, incluidos favoritos?";"blank"->"¿Borrar las pegatinas del borrador?";"current"->"¿Reemplazar el borrador por el cubo actual?";else->"¿Eliminar este registro?"})},confirmButton={TextButton(onClick={when(confirm){"reset"->m.reset();"clear"->m.clearHistory();"blank"->m.resetDraft(false);"current"->m.resetDraft(true);else->deleteRecord?.let(m::deleteHistory)};confirm=null;deleteRecord=null}){Text("Confirmar")}},dismissButton={TextButton(onClick={confirm=null;deleteRecord=null}){Text("Cancelar")}})}
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()){
        Surface(tonalElevation=2.dp){Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("RubikSolver",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text("${m.page} · D6B-32",style=MaterialTheme.typography.labelMedium)};TextButton(onClick={m.navigate("Configuración")},enabled=m.ready){Text("Ajustes")}}}
        if(!m.ready){Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){if(m.error.isEmpty()){CircularProgressIndicator();Text("Cargando motor…")}else{Text(m.error);Button(onClick=m::load){Text("Reintentar")}}}}
        else {
            if(m.error.isNotEmpty())Surface(color=MaterialTheme.colorScheme.errorContainer){Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){Text(m.error,Modifier.weight(1f),color=MaterialTheme.colorScheme.onErrorContainer);TextButton(onClick=m::clearError){Text("Cerrar")}}}
            if(m.busy&&m.page!="Resolución")TextButton(onClick={m.navigate("Resolución")}){Text("Resolución en curso · K${m.stage} →")}
            if(m.page=="Historial")HistoryScreen(m,Modifier.weight(1f),{m.pendingExport=m.exportHistory();jsonExporter.launch("rubik-historial.json")},{m.pendingExport=m.exportCsv();csvExporter.launch("rubik-historial.csv")},{confirm="clear"},{deleteRecord=it})
            else key(m.page){Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                when(m.page){
                    "Inicio"->{CubeView(m.state,m.visualTurn,m.speed,cs,resetView);Text(if(m.state==GOAL)"Cubo resuelto" else "Sesión actual",style=MaterialTheme.typography.titleMedium);Button(onClick={if(m.result!=null)m.navigate("Resolución")else m.solve()},enabled=m.ready,modifier=Modifier.fillMaxWidth()){Text(if(m.result!=null)"Continuar solución" else "Resolver cubo")};Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedButton(onClick={m.navigate("Cubo físico")},modifier=Modifier.weight(1f)){Text("Cubo físico")};OutlinedButton(onClick={m.navigate("Scramble")},modifier=Modifier.weight(1f)){Text("Scramble")}};Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedButton(onClick={paste()},enabled=editable,modifier=Modifier.weight(1f)){Text("Pegar")};OutlinedButton(onClick={confirm="reset"},enabled=editable,modifier=Modifier.weight(1f)){Text("Reiniciar")}};Text("Tu estado y borrador se guardan automáticamente. Sin conexión, sin actualizador.",style=MaterialTheme.typography.bodySmall)}
                    "Simulador"->{CubeView(m.state,m.visualTurn,m.speed,cs,resetView,turnMode,if(editable) ({i:Int->touch();m.move(i)}) else null);Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(if(turnMode)"Girar caras" else "Orbitar cámara",Modifier.weight(1f));Switch(checked=turnMode,onCheckedChange={turnMode=it});TextButton(onClick={resetView++}){Text("Vista 3D")}};Text(if(turnMode)"Arrastra alrededor del centro de una cara visible." else "Arrastra para observar otras caras.",style=MaterialTheme.typography.bodySmall);for(row in MOVE_NAMES.indices.chunked(3)){Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){for(i in row)OutlinedButton(onClick={touch();m.move(i)},enabled=editable,modifier=Modifier.weight(1f)){Text(MOVE_NAMES[i])}}};Row(horizontalArrangement=Arrangement.spacedBy(2.dp)){TextButton(onClick={touch();m.undo()},enabled=editable&&m.canUndo){Text("Deshacer")};TextButton(onClick={touch();m.redo()},enabled=editable&&m.canRedo){Text("Rehacer")};TextButton(onClick={confirm="reset"},enabled=editable){Text("Reiniciar")}};Button(onClick=m::solve,enabled=editable,modifier=Modifier.fillMaxWidth()){Text("Resolver")};Row{TextButton(onClick={m.navigate("Cubo físico")}){Text("Editar colores")};TextButton(onClick={m.navigate("Scramble")}){Text("Scramble")}}}
                    "Scramble"->{OutlinedTextField(value=m.scramble,onValueChange=m::editScramble,label={Text("R U F2 L'…")},modifier=Modifier.fillMaxWidth(),enabled=editable);Row{TextButton(onClick={m.editScramble(clipboard.getText()?.text.orEmpty())},enabled=editable){Text("Pegar movimientos")};TextButton(onClick={clipboard.setText(AnnotatedString(m.scramble))}){Text("Copiar")}};Button(onClick=m::applyScramble,enabled=editable&&m.scramble.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("Aplicar desde el cubo resuelto")};Text("Longitud: ${m.length}");Slider(value=m.length.toFloat(),onValueChange={m.updateLength(it.roundToInt())},valueRange=1f..100f);Button(onClick=m::randomScramble,enabled=editable){Text("Scramble aleatorio")};OutlinedButton(onClick=m::uniform,enabled=editable){Text("Estado uniforme")}}
                    "Cubo físico"->ManualEditor(m,cs,touch,{confirm="blank"},{confirm="current"})
                    "Resolución"->{CubeView(m.state,m.visualTurn,m.speed,cs,resetView);TextButton(onClick={resetView++}){Text("Restablecer vista")};if(m.busy){LinearProgressIndicator(Modifier.fillMaxWidth());Text("Calculando · K${m.stage} · ${elapsed/1000.0} s");Button(onClick=m::cancel){Text("Cancelar")}}else{val r=m.result;if(r==null)Button(onClick=m::solve,enabled=editable){Text("Resolver estado actual")}else{Text("Solución verificada",style=MaterialTheme.typography.titleLarge);Text("${r.htm} HTM · ${r.qtm} QTM · ${"%.3f".format(r.seconds)} s · ${r.nodes} nodos");val next=r.solution.getOrNull(m.step);Card(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally){Text(if(next==null)"¡Cubo resuelto!" else MOVE_NAMES[next],style=MaterialTheme.typography.headlineLarge);Text(if(next==null)"Fin de la solución" else moveInstruction(next))}};Text("Mantén el centro blanco arriba, el rojo al frente y el azul a la derecha al seguir la notación.",style=MaterialTheme.typography.bodySmall);if(r.htm>0){val strip=rememberScrollState();LaunchedEffect(m.step,strip.maxValue){if(strip.maxValue<Int.MAX_VALUE)strip.scrollTo(((m.step.toFloat()/r.htm)*strip.maxValue).roundToInt())};Row(Modifier.horizontalScroll(strip),horizontalArrangement=Arrangement.spacedBy(4.dp)){r.solution.forEachIndexed{i,v->FilterChip(selected=i==m.step,onClick={m.playing=false;m.seek(i)},label={Text(MOVE_NAMES[v])})}};Slider(value=m.step.toFloat(),onValueChange={m.playing=false;m.seek(it.roundToInt())},valueRange=0f..r.htm.toFloat())};Text("Paso ${m.step} de ${r.htm}");Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){TextButton(onClick={m.playing=false;m.seek(0)},enabled=m.step>0){Text("|◀")};TextButton(onClick={touch();m.playing=false;m.seek(m.step-1)},enabled=m.step>0){Text("◀")};Button(onClick={if(m.step==r.htm)m.seek(0);m.playing=!m.playing},enabled=r.htm>0){Text(if(m.playing)"Pausa" else "Play")};TextButton(onClick={touch();m.playing=false;m.seek(m.step+1)},enabled=m.step<r.htm){Text("▶")};TextButton(onClick={m.playing=false;m.seek(r.htm)},enabled=m.step<r.htm){Text("▶|")}};Text("Velocidad de reproducción");Slider(value=m.speed,onValueChange=m::updateSpeed);Row{TextButton(onClick={clipboard.setText(AnnotatedString(notation(r.solution)))}){Text("Copiar")};TextButton(onClick={ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,notation(r.solution)),"Compartir"))}){Text("Compartir")}};if(r.stages.isNotEmpty())Text(r.stages.mapIndexed{i,w->"K${i+1}: ${w.size}"}.joinToString(" · "))}}}
                    "Estadísticas"->{val rows=remember(m.history){m.history.map{JSONObject(it)}};Text("Resoluciones guardadas: ${rows.size}");if(rows.isNotEmpty()){val h=rows.map{it.getInt("htm")}.sorted();Text("Media HTM: ${"%.2f".format(h.average())}\nMediana: ${(h[(h.size-1)/2]+h[h.size/2])/2.0}\nMínimo: ${h.first()} · Máximo: ${h.last()}\nMedia QTM: ${rows.map{it.getInt("qtm")}.average()}\nTiempo medio: ${rows.map{it.getDouble("seconds")}.average()} s\nRespaldo: ${rows.count{it.optBoolean("baseline")}}")};Text("Datos locales · Inicialización: ${m.initMs} ms")}
                    "Laboratorio"->{Text("Orientaciones internas por posición; 35 coordenadas por identidad. La solución válida no es necesariamente óptima.");CubeView(m.state,m.visualTurn,m.speed,cs,resetView);val compact=remember(m.state){toCompact(m.state).joinToString(", ")};val expanded=remember(m.state){m.state.expanded().joinToString(", ")};val matrix=remember(m.state){Geometry.matrix(m.state).toList().chunked(9).joinToString("\n"){it.joinToString(" ")}};for((label,data) in listOf("35 coordenadas" to compact,"40 coordenadas" to expanded,"234 coordenadas" to matrix)){Text(label,style=MaterialTheme.typography.titleMedium);Text(data);TextButton(onClick={clipboard.setText(AnnotatedString(data))}){Text("Copiar")}};Row{TextButton(onClick={m.pendingExport=m.exportState();jsonExporter.launch("rubik-estado.json")}){Text("Exportar")};TextButton(onClick={importer.launch(arrayOf("application/json","text/plain"))},enabled=editable){Text("Importar")};TextButton(onClick={paste()},enabled=editable){Text("Pegar")}};Text("Marco del motor: blanco arriba, azul a la derecha. Marco original del documento: blanco abajo, azul a la izquierda. Se relacionan mediante un giro de 180° alrededor del eje frontal-posterior. Las coordenadas y notación internas permanecen intactas.")}
                    "Configuración"->Settings(m,cs)
                }
            }}
        }
        NavigationBar{mainTabs.forEachIndexed{i,p->NavigationBarItem(selected=tabFor(m.page)==p,onClick={m.navigate(p)},enabled=m.ready,icon={Text(icons[i],style=MaterialTheme.typography.titleLarge)},label={Text(listOf("Inicio","Cubo","Solución","Historial","Lab")[i])},alwaysShowLabel=true)}}
    }
}
@Composable private fun ManualEditor(m:RubikModel,cs:List<Color>,touch:()->Unit,clear:()->Unit,copyCurrent:()->Unit){
    val draft=m.draft;val check=remember(draft){checkDraft(draft)};val count=draft.count{it!=0}-6
    Text("Blanco arriba, rojo delante, azul a la derecha. La cara superior se ve con el rojo abajo; la inferior, con el rojo arriba.")
    Text("$count/48 pegatinas · centros fijos",style=MaterialTheme.typography.titleMedium)
    LinearProgressIndicator(progress={count/48f},modifier=Modifier.fillMaxWidth())
    for(row in listOf(listOf(-1,4,-1,-1),listOf(1,3,0,2),listOf(-1,5,-1,-1))){Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)){for(face in row){Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){if(face<0){Spacer(Modifier.height(16.dp));Spacer(Modifier.fillMaxWidth().aspectRatio(1f))}else{Text(faceNames[face].substringBefore(" ·"),style=MaterialTheme.typography.labelMedium);for(r in 0..2){Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(1.dp)){for(c in 0..2){val i=face*9+(if(face>=4)2-r else r)*3+c;val color=cs[draft[i]];Box(Modifier.weight(1f).aspectRatio(1f).background(color,RoundedCornerShape(3.dp)).border(if(i in check.invalid)2.dp else 1.dp,if(i in check.invalid)MaterialTheme.colorScheme.error else Color.DarkGray,RoundedCornerShape(3.dp)).semantics{contentDescription="${faceNames[face]}, fila ${r+1}, columna ${c+1}: ${colorNames[draft[i]]}"}.clickable(enabled=i%9!=4&&!m.busy){touch();m.paint(i)},contentAlignment=Alignment.Center){if(i%9==4)Text(faceNames[face].substringBefore(" ·"),color=if(color.luminance()>.45f)Color.Black else Color.White,style=MaterialTheme.typography.labelSmall)}}};if(r<2)Spacer(Modifier.height(1.dp))}}}}}}
    Text("Selecciona un color; 0 borra una pegatina.")
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){for(c in 0..6){val color=cs[c];Box(Modifier.weight(1f).height(44.dp).background(color,RoundedCornerShape(8.dp)).border(if(c==m.draftSelected)3.dp else 1.dp,if(c==m.draftSelected)MaterialTheme.colorScheme.primary else Color.Gray,RoundedCornerShape(8.dp)).semantics{contentDescription=colorNames[c]}.clickable{touch();m.selectDraft(c)},contentAlignment=Alignment.Center){Text(if(c==m.draftSelected)"✓" else if(c==0)"×" else "",color=if(color.luminance()>.45f)Color.Black else Color.White)}}}
    for(row in (1..6).chunked(3)){Row(Modifier.fillMaxWidth()){for(c in row){val n=draft.count{it==c};Text("${colorNames[c]} $n/9",Modifier.weight(1f),color=if(n>9)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,style=MaterialTheme.typography.labelMedium)}}}
    Text(check.message,color=if(check.valid)MaterialTheme.colorScheme.primary else if(check.invalid.isNotEmpty()||count==48)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onClick=m::submitDraft,enabled=check.valid&&!m.busy&&m.ready,modifier=Modifier.fillMaxWidth()){Text("Validar y continuar")}
    Row{TextButton(onClick=clear,enabled=!m.busy){Text("Limpiar")};TextButton(onClick=copyCurrent,enabled=!m.busy){Text("Usar cubo actual")}}
}
@Composable private fun HistoryScreen(m:RubikModel,modifier:Modifier,json:()->Unit,csv:()->Unit,clear:()->Unit,delete:(String)->Unit){
    var search by rememberSaveable{mutableStateOf("")};var favorites by rememberSaveable{mutableStateOf(false)}
    val rows=remember(m.history,search,favorites){m.history.map{it to JSONObject(it)}.filter{(_,j)->val q=search.trim();(!favorites||j.optBoolean("favorite"))&&(q.isEmpty()||listOf(j.optString("solution"),j.optInt("htm").toString(),java.text.DateFormat.getDateTimeInstance().format(java.util.Date(j.optLong("date")))).any{it.contains(q,true)})}}
    LazyColumn(modifier.fillMaxWidth(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        item{Text("${rows.size} de ${m.history.size} resoluciones",style=MaterialTheme.typography.titleMedium);OutlinedTextField(value=search,onValueChange={search=it},label={Text("Buscar solución, HTM o fecha")},modifier=Modifier.fillMaxWidth(),singleLine=true);Row(verticalAlignment=Alignment.CenterVertically){FilterChip(selected=favorites,onClick={favorites=!favorites},label={Text("Favoritos")});TextButton(onClick={m.navigate("Estadísticas")}){Text("Estadísticas")}};Row{TextButton(onClick=json,enabled=m.history.isNotEmpty()){Text("JSON")};TextButton(onClick=csv,enabled=m.history.isNotEmpty()){Text("CSV")};TextButton(onClick=clear,enabled=m.history.isNotEmpty()){Text("Eliminar todo")}}}
        if(rows.isEmpty())item{Text(if(m.history.isEmpty())"Todavía no hay resoluciones." else "No hay coincidencias.")}
        items(rows){(record,j)->Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){Text("${j.optInt("htm")} HTM · ${j.optInt("qtm")} QTM · ${"%.3f".format(j.optDouble("seconds"))} s",style=MaterialTheme.typography.titleMedium);Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(j.optLong("date"))),style=MaterialTheme.typography.bodySmall);Text(j.optString("solution"),maxLines=2);Row{TextButton(onClick={m.restore(record)},enabled=m.ready&&!m.busy){Text("Abrir")};TextButton(onClick={m.toggleFavorite(record)}){Text(if(j.optBoolean("favorite"))"★ Quitar" else "☆ Favorito")};TextButton(onClick={delete(record)}){Text("Eliminar")}}}}}
    }
}
@Composable private fun Settings(m:RubikModel,cs:List<Color>){
    var editing by remember{mutableIntStateOf(0)};var hex by remember{mutableStateOf("")}
    if(editing!=0){val valid=hex.matches(Regex("[0-9a-fA-F]{6}"));AlertDialog(onDismissRequest={editing=0},title={Text(colorNames[editing])},text={OutlinedTextField(value=hex,onValueChange={hex=it.take(6)},label={Text("RGB hexadecimal")},isError=!valid,singleLine=true)},confirmButton={TextButton(enabled=valid,onClick={m.setColor(editing,hex.toLong(16).toInt());editing=0}){Text("Guardar")}},dismissButton={TextButton(onClick={editing=0}){Text("Cancelar")}})}
    Text("Tema",style=MaterialTheme.typography.titleMedium);Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){for(t in listOf("Sistema","Claro","Oscuro"))FilterChip(selected=m.theme==t,onClick={m.updateTheme(t)},label={Text(t)})}
    Text("Paleta de pegatinas",style=MaterialTheme.typography.titleMedium);Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){for(t in listOf("Clásica","Brillante","Personalizada"))FilterChip(selected=m.paletteName==t,onClick={m.updatePalette(t)},label={Text(t)})}
    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){for(c in 1..6)Box(Modifier.weight(1f).height(44.dp).background(cs[c],RoundedCornerShape(6.dp)).semantics{contentDescription="Cambiar ${colorNames[c]}"}.clickable{editing=c;hex="%06X".format(cs[c].toArgb() and 0xffffff)})}
    Text("Pulsa un color para editar su RGB. Solo cambia la apariencia, nunca las identidades matemáticas.",style=MaterialTheme.typography.bodySmall)
    Text("Velocidad de reproducción");Slider(value=m.speed,onValueChange=m::updateSpeed)
    Toggle("Mantener pantalla encendida",m.keepAwake,m::updateKeepAwake);Toggle("Respuesta háptica",m.haptics,m::updateHaptics);Toggle("Guardar historial",m.historyEnabled,m::updateHistory)
    Text("RubikSolver v1.1.0 · Motor D6B-32 fijo · Sin Internet · Sin actualizaciones automáticas",style=MaterialTheme.typography.bodySmall)
}
@Composable private fun Toggle(label:String,checked:Boolean,change:(Boolean)->Unit){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f));Switch(checked=checked,onCheckedChange=change)}}
