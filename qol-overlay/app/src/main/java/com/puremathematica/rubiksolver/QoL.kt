package com.puremathematica.rubiksolver

import rubik.*
import kotlin.math.*

internal fun blankFacelets()=IntArray(54){if(it%9==4)Geometry.colors[it/9] else 0}
internal data class DraftCheck(val message:String,val valid:Boolean,val invalid:Set<Int> = emptySet())
internal fun checkDraft(f:IntArray):DraftCheck {
    if(f.size!=54||f.any{it !in 0..6})return DraftCheck("Datos inválidos",false)
    val excess=(1..6).filter{c->f.count{it==c}>9}
    if(excess.isNotEmpty())return DraftCheck("Hay colores con más de nueve pegatinas",false,f.indices.filter{f[it] in excess}.toSet())
    val known=Geometry.positions.map{p-> (0..5).filter{d->p.dot(Geometry.dirs[d])==1}.map{Geometry.colors[it]}.sorted()}.toSet()
    val seen=mutableMapOf<List<Int>,List<Int>>()
    val bad=mutableSetOf<Int>()
    for(p in Geometry.positions){
        val ids=(0..5).filter{d->p.dot(Geometry.dirs[d])==1}.map{d->d*9+(0..8).first{Geometry.facePosition(d,it/3,it%3)==p}}
        val colors=ids.map{f[it]}.filter{it!=0}
        if(known.none{it.size==ids.size&&colors.distinct().size==colors.size&&it.containsAll(colors)})bad.addAll(ids)
        if(colors.size==ids.size){val key=colors.sorted();val prior=seen.put(key,ids);if(prior!=null){bad.addAll(prior);bad.addAll(ids)}}
    }
    if(bad.isNotEmpty())return DraftCheck("Pieza imposible o repetida (marcada)",false,bad)
    if(f.any{it==0})return DraftCheck("Faltan ${f.count{it==0}} pegatinas",false)
    return runCatching{Geometry.fromFacelets(f);DraftCheck("Cubo válido",true)}.getOrElse{DraftCheck(it.message?:"Configuración imposible",false)}
}
internal fun historyCsv(rows:List<List<String>>):String {
    fun quote(s:String)="\""+s.replace("\"","\"\"")+"\""
    return "fecha_unix_ms,htm,qtm,segundos,nodos,verificada,favorito,solucion\r\n"+rows.joinToString("\r\n"){r->r.joinToString(",",transform=::quote)}+"\r\n"
}
internal fun moveInstruction(move:Int):String {
    val face=when(MOVE_NAMES[move][0]){'R'->"derecha";'L'->"izquierda";'U'->"superior";'D'->"inferior";'F'->"frontal";else->"posterior"}
    val how=when(move%3){0->"90° en sentido horario";1->"90° en sentido antihorario";else->"180°"}
    return "Gira la cara $face $how, mirándola de frente."
}
internal data class XY(val x:Double,val y:Double){operator fun minus(o:XY)=XY(x-o.x,y-o.y);fun cross(o:XY)=x*o.y-y*o.x;fun norm()=hypot(x,y)}
private data class XYZ(val x:Double,val y:Double,val z:Double){operator fun plus(o:XYZ)=XYZ(x+o.x,y+o.y,z+o.z);operator fun times(s:Double)=XYZ(x*s,y*s,z*s)}
internal fun faceGesture(start:XY,drag:XY,width:Double,height:Double,yaw:Double,pitch:Double):Int? {
    val scale=min(width,height)/5.4
    if(scale<=0||drag.norm()<scale*.28)return null
    fun view(p:XYZ):XYZ{val x=p.x*cos(yaw)-p.y*sin(yaw);val y=p.x*sin(yaw)+p.y*cos(yaw);return XYZ(x,y*sin(pitch)+p.z*cos(pitch),-y*cos(pitch)+p.z*sin(pitch))}
    fun screen(p:XYZ):XY{val v=view(p);return XY(width/2+v.x*scale,height/2-v.y*scale)}
    for(j in 0..5){val d=Geometry.dirs[j].let{XYZ(it.x.toDouble(),it.y.toDouble(),it.z.toDouble())};if(view(d).z<=.08)continue
        val a=if(j<2)XYZ(0.0,1.0,0.0) else XYZ(1.0,0.0,0.0);val b=if(j>=4)XYZ(0.0,1.0,0.0) else XYZ(0.0,0.0,1.0);val c=d*1.5
        val polygon=listOf(c+a*1.5+b*1.5,c+a*(-1.5)+b*1.5,c+a*(-1.5)+b*(-1.5),c+a*1.5+b*(-1.5)).map(::screen)
        val crosses=polygon.indices.map{i->(polygon[(i+1)%4]-polygon[i]).cross(start-polygon[i])}
        if(!(crosses.all{it>=0}||crosses.all{it<=0}))continue
        val radial=start-screen(c);if(radial.norm()<scale*.20)return null
        val cross=radial.cross(drag);if(abs(cross)<.25*radial.norm()*drag.norm())return null
        return MOVE_NAMES.indexOf("RLBFUD"[j].toString())+if(cross>0)0 else 1
    };return null
}
