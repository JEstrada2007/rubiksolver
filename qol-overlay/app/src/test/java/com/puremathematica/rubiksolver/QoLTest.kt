package com.puremathematica.rubiksolver
import org.junit.Test
import org.junit.Assert.*
import rubik.*
class QoLTest {
    @Test fun blankAndSolved(){val f=blankFacelets();assertEquals(48,f.count{it==0});assertFalse(checkDraft(f).valid);assertTrue(checkDraft(Geometry.facelets(GOAL)).valid)}
    @Test fun allTurns(){for(m in ALL){val s=Geometry.fromMatrix(Geometry.rotateMatrix(Geometry.matrix(GOAL),m));assertTrue(checkDraft(Geometry.facelets(s)).valid)}}
    @Test fun badColors(){val f=blankFacelets();f[0]=1;f[1]=1;f[2]=1;f[3]=1;f[5]=1;f[6]=1;f[7]=1;f[8]=1;f[9]=1;assertFalse(checkDraft(f).valid);assertTrue(checkDraft(f).invalid.isNotEmpty())}
    @Test fun csvAndDirections(){assertTrue(historyCsv(listOf(listOf("a,b","x\"y"))).contains("\"a,b\",\"x\"\"y\""));assertTrue(moveInstruction(1).contains("antihorario"));assertTrue(moveInstruction(2).contains("180°"))}
    @Test fun gestures(){assertNull(faceGesture(XY(0.0,0.0),XY(20.0,20.0),300.0,240.0,0.0,0.0));assertEquals(6,faceGesture(XY(185.0,120.0),XY(0.0,30.0),300.0,240.0,0.0,0.0));assertEquals(7,faceGesture(XY(185.0,120.0),XY(0.0,-30.0),300.0,240.0,0.0,0.0))}
}
