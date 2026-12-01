package com.ahmednasr.netradar
import android.app.*
import android.content.*
import android.graphics.PixelFormat
import android.net.TrafficStats
import android.net.VpnService
import android.os.*
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import kotlinx.coroutines.*
import java.io.FileInputStream
object Notices{
 fun make(c:Context,channel:String,title:String,body:String,ongoing:Boolean):Notification{
  val nm=c.getSystemService(NotificationManager::class.java);nm.createNotificationChannel(NotificationChannel(channel,channel,if(ongoing)NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_DEFAULT))
  val pi=PendingIntent.getActivity(c,0,Intent(c,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  return Notification.Builder(c,channel).setSmallIcon(R.drawable.ic_radar).setContentTitle(title).setContentText(body).setContentIntent(pi).setOngoing(ongoing).setOnlyAlertOnce(ongoing).build()
 }
}
class MonitorService:Service(){
 companion object{@Volatile var active=false}
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
 private var job:Job?=null;private var floating:TextView?=null
 override fun onBind(intent:Intent?)=null
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
  if(intent?.action=="STOP"){prefs().edit().putBoolean("monitor",false).apply();stopSelf();return START_NOT_STICKY}
  startForeground(10,Notices.make(this,"Monitor","NET RADAR X","Monitoring traffic",true));active=true
  prefs().edit().putBoolean("monitor",true).apply()
  if(job?.isActive!=true)job=scope.launch{observe()}
  return START_STICKY
 }
 private fun overlay(text:String){
  val wm=getSystemService(WindowManager::class.java)
  if(!prefs().getBoolean("overlay",false)||!Settings.canDrawOverlays(this)){floating?.let{runCatching{wm.removeView(it)}};floating=null;return}
  if(floating==null){val v=TextView(this).apply{setTextColor(android.graphics.Color.WHITE);setBackgroundColor(0xCC101114.toInt());setPadding(18,10,18,10);textSize=12f}
   val lp=WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT).apply{gravity=Gravity.TOP or Gravity.END;y=80}
   runCatching{wm.addView(v,lp);floating=v}
  };floating?.text=text
 }
 private suspend fun observe(){
  val store=Store(this);val nm=getSystemService(NotificationManager::class.java);val power=getSystemService(PowerManager::class.java)
  var rx=TrafficStats.getTotalRxBytes();var tx=TrafficStats.getTotalTxBytes();var time=SystemClock.elapsedRealtime();var off=!power.isInteractive
  var tick=0;var previous=emptyMap<Int,Long>();var day=0L;val warned=mutableSetOf<Int>();var lastAlert=0L
  fun alert(s:String){store.alert(s);runCatching{nm.notify(12,Notices.make(this,"Alerts","Data Detective",s,false))}}
  try{while(currentCoroutineContext().isActive){
   delay(5000);val r=TrafficStats.getTotalRxBytes();val t=TrafficStats.getTotalTxBytes();val now=SystemClock.elapsedRealtime();val offNow=!power.isInteractive
   val dr=delta(rx,r);val dt=delta(tx,t);val sec=((now-time)/1000).coerceAtLeast(1)
   if(dr!=null&&dt!=null){
    store.append(Sample(System.currentTimeMillis(),dr,dt,sec,off&&offNow))
    val label="↓ "+formatBytes(dr/sec)+"/s  ↑ "+formatBytes(dt/sec)+"/s"
    runCatching{nm.notify(10,Notices.make(this,"Monitor","NET RADAR X",label,true))}
    withContext(Dispatchers.Main){overlay(label)}
    if(dr+dt>=prefs().getLong("spike",20_000_000)&&now-lastAlert>=120000){alert("Traffic spike: "+formatBytes(dr+dt)+" / "+sec+"s"+if(off&&offNow)" · screen off" else "");lastAlert=now}
   }
   rx=r;tx=t;time=now;off=offNow;tick++
   if(tick%12==0&&Stats.permitted(this)){
    val start=Stats.start(1);if(start!=day){day=start;warned.clear();previous=emptyMap()}
    val u=Stats.query(this,false,start)
    if(u.error==null){
     u.apps.forEach{a->
      val d=previous[a.uid]?.let{delta(it,a.bytes.background)}
      if(d!=null&&d>=prefs().getLong("spike",20_000_000)&&now-lastAlert>=120000){alert(a.name+": background usage +"+formatBytes(d));lastAlert=now}
      val limit=a.packages.map{rule(it).quota}.filter{it>0}.minOrNull()?:0L
      if(limit>0&&a.bytes.total>=limit&&warned.add(a.uid))alert(a.name+": daily mobile limit reached")
     };previous=u.apps.associate{it.uid to it.bytes.background}
    }
   }
   if(tick%720==0)store.prune()
  }}finally{store.close()}
 }
 override fun onDestroy(){active=false;scope.cancel();floating?.let{runCatching{getSystemService(WindowManager::class.java).removeView(it)}};floating=null;super.onDestroy()}
}
class BootReceiver:BroadcastReceiver(){
 override fun onReceive(c:Context,i:Intent){if(i.action==Intent.ACTION_BOOT_COMPLETED&&c.prefs().getBoolean("monitor",false))runCatching{c.startForegroundService(Intent(c,MonitorService::class.java))}}
}
/** Selective deny-only VPN; unselected applications bypass it. No forwarding, no payload inspection. */
class BlockVpn:VpnService(){
 companion object{@Volatile var active=false;@Volatile var blockedNow=emptySet<String>();@Volatile var problem:String?=null;@Volatile var link=Link.OTHER}
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
 private var loop:Job?=null;private var reader:Job?=null;private var tun:ParcelFileDescriptor?=null
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
  if(intent?.action=="STOP"){stopSelf();return START_NOT_STICKY}
  startForeground(20,Notices.make(this,"Firewall","NET RADAR X Firewall","Conditional local blocking",true));active=true;problem=null
  if(loop?.isActive!=true)loop=scope.launch{rulesLoop()}
  return START_NOT_STICKY
 }
 private suspend fun rulesLoop(){
  val pm=packageManager;val power=getSystemService(PowerManager::class.java)
  var packages=emptyList<String>();var used=emptyMap<String,Long>();var fg=emptyMap<String,Boolean>();var tick=0
  try{while(currentCoroutineContext().isActive){
   if(tick%20==0){packages=pm.getInstalledApplications(0).map{it.packageName}.filter{it!=packageName};val u=Stats.query(this,false,Stats.start(1));used=if(u.error==null)u.apps.flatMap{a->a.packages.map{it to a.bytes.total}}.toMap()else emptyMap()}
   val now=System.currentTimeMillis();fg=fg+Stats.foreground(this,if(tick==0)now-86400000 else now-6000)
   link=Stats.physicalLink(this)
   val wanted=packages.filter{p->rule(p).denies(link,!power.isInteractive,if(!power.isInteractive)false else fg[p],used[p]?:-1L)}.toSet()
   if(wanted!=blockedNow||(wanted.isNotEmpty()&&tun==null))replace(wanted)
   tick++;delay(3000)
  }}catch(e:CancellationException){throw e}catch(e:Exception){problem=e.message;stopSelf()}
 }
 private fun replace(wanted:Set<String>){
  closeTun();if(wanted.isEmpty())return
  val b=Builder().setSession("NET RADAR X · deny only").addAddress("10.84.0.1",32).addRoute("0.0.0.0",0).addAddress("fd84::1",128).addRoute("::",0).addDnsServer("10.84.0.2").setMtu(1500).setBlocking(true)
  val valid=wanted.filter{p->runCatching{b.addAllowedApplication(p);true}.getOrDefault(false)}.toSet()
  if(valid.isEmpty())return
  val fd=b.establish()?:error("VPN permission not granted")
  tun=fd;blockedNow=valid
  reader=scope.launch{
   val store=Store(this@BlockVpn);val last=mutableMapOf<String,Long>()
   try{FileInputStream(fd.fileDescriptor).use{stream->val buf=ByteArray(32768);while(isActive){
    val n=stream.read(buf);if(n<0)break
    val d=destination(buf,n)?:continue
    val key=d.address+":"+(d.port?.toString()?:"?")+" proto "+d.protocol
    val now=SystemClock.elapsedRealtime()
    if(prefs().getBoolean("connections",false)&&(last[key]==null||now-(last[key]?:0)>60000)){store.connection("Blocked attempt · "+key);last[key]=now;if(last.size>512)last.clear()}
   }}}catch(_:Exception){}finally{store.close();if(tun===fd){blockedNow=emptySet();tun=null;runCatching{fd.close()}}}
  }
 }
 private fun closeTun(){val fd=tun;tun=null;blockedNow=emptySet();reader?.cancel();runCatching{fd?.close()}}
 override fun onRevoke(){closeTun();stopSelf();super.onRevoke()}
 override fun onDestroy(){active=false;loop?.cancel();closeTun();scope.cancel();super.onDestroy()}
}
