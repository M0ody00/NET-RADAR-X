package com.ahmednasr.netradar
import kotlin.math.max
data class Bytes(val rx:Long=0,val tx:Long=0,val foreground:Long=0,val background:Long=0){
 val total get()=rx+tx
 val unknown get()=(total-foreground-background).coerceAtLeast(0)
 operator fun plus(b:Bytes)=Bytes(rx+b.rx,tx+b.tx,foreground+b.foreground,background+b.background)
}
data class AppUsage(val uid:Int,val name:String,val packages:List<String>,val system:Boolean,val bytes:Bytes)
data class Usage(val apps:List<AppUsage>,val device:Bytes?,val error:String?=null){
 val attributed get()=apps.fold(Bytes()){a,b->a+b.bytes}
 val residual get()=device?.let{(it.total-attributed.total).coerceAtLeast(0)}
}
enum class Link { MOBILE,WIFI,OTHER }
data class Rule(val all:Boolean=false,val mobile:Boolean=false,val wifi:Boolean=false,val screenOff:Boolean=false,val background:Boolean=false,val quota:Long=0,val autoBlock:Boolean=false){
 fun denies(link:Link,off:Boolean,foreground:Boolean?,used:Long)=all || (mobile&&link==Link.MOBILE)||(wifi&&link==Link.WIFI)||(screenOff&&off)||(background&&foreground==false)||(autoBlock&&link==Link.MOBILE&&quota>0&&used>=quota)
}
fun delta(before:Long,after:Long):Long?=if(before<0||after<before)null else after-before
fun speed(before:Long,after:Long,elapsed:Long):Long?=if(elapsed<=0)null else delta(before,after)?.let{(it.toDouble()*1000/elapsed).toLong()}
fun remaining(cap:Long,used:Long)=max(0L,cap.coerceAtLeast(0)-used.coerceAtLeast(0))
fun dailyBudget(cap:Long,used:Long,days:Int)=if(days<=0)0L else remaining(cap,used)/days
fun formatBytes(n:Long):String=when{
 n<0->"—";n>=1_000_000_000->String.format(java.util.Locale.US,"%.2f GB",n/1e9);n>=1_000_000->String.format(java.util.Locale.US,"%.1f MB",n/1e6);n>=1000->String.format(java.util.Locale.US,"%.1f KB",n/1e3);else->"$n B"
}
data class Destination(val address:String,val port:Int?,val protocol:Int)
fun destination(b:ByteArray,n:Int):Destination?{
 if(n<1||n>b.size)return null
 fun u(i:Int)=b[i].toInt() and 255
 val v=u(0) ushr 4
 val offset:Int;val proto:Int;val addr:String;val fragmented:Boolean
 if(v==4){
  if(n<20)return null
  offset=(u(0) and 15)*4;if(offset<20||offset>n)return null
  proto=u(9);addr=(16..19).joinToString("."){u(it).toString()}
  fragmented=((u(6) and 31)!=0||u(7)!=0)
 }else if(v==6){
  if(n<40)return null
  offset=40;proto=u(6);addr=(24..39 step 2).joinToString(":"){((u(it) shl 8) or u(it+1)).toString(16)}
  fragmented=false
 }else return null
 val port=if(!fragmented&&(proto==6||proto==17)&&n>=offset+4)(u(offset+2) shl 8) or u(offset+3) else null
 return Destination(addr,port,proto)
}
