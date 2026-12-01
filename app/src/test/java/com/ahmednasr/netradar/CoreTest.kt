package com.ahmednasr.netradar
import org.junit.Assert.*
import org.junit.Test
class CoreTest{
 @Test fun counters(){assertEquals(50L,delta(100,150));assertNull(delta(100,99));assertNull(delta(-1,10));assertEquals(500L,speed(100,600,1000));assertNull(speed(1,2,0))}
 @Test fun budgets(){assertEquals(0L,remaining(5,9));assertEquals(30L,dailyBudget(100,10,3));assertEquals(0L,dailyBudget(100,10,0));assertEquals(10L,Bytes(5,5).total)}
 @Test fun rules(){assertTrue(Rule(all=true).denies(Link.OTHER,false,null,0));assertTrue(Rule(mobile=true).denies(Link.MOBILE,false,null,0));assertFalse(Rule(mobile=true).denies(Link.WIFI,false,null,0));assertTrue(Rule(wifi=true).denies(Link.WIFI,false,true,0));assertFalse(Rule(background=true).denies(Link.MOBILE,false,null,0));assertTrue(Rule(background=true).denies(Link.MOBILE,false,false,0));assertTrue(Rule(screenOff=true).denies(Link.WIFI,true,true,0));assertTrue(Rule(quota=100,autoBlock=true).denies(Link.MOBILE,false,true,100));assertFalse(Rule(quota=100,autoBlock=true).denies(Link.WIFI,false,true,100));assertFalse(Rule(quota=100,autoBlock=true).denies(Link.MOBILE,false,true,-1))}
 @Test fun parser(){val b=ByteArray(40);b[0]=0x45;b[9]=6;b[16]=1;b[17]=2;b[18]=3;b[19]=4;b[22]=1;b[23]=0xbb.toByte();assertEquals(Destination("1.2.3.4",443,6),destination(b,40));assertNull(destination(b,10));assertNull(destination(b,41));b[6]=1;assertNull(destination(b,40)?.port)}
}
