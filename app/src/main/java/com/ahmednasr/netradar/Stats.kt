package com.ahmednasr.netradar
import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Process
import java.util.Calendar
@Suppress("DEPRECATION")
object Stats{
 fun permitted(c:Context)=c.getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,Process.myUid(),c.packageName)==AppOpsManager.MODE_ALLOWED
 fun start(days:Int)=Calendar.getInstance().apply{set(Calendar.HOUR_OF_DAY,0);set(Calendar.MINUTE,0);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0);add(Calendar.DAY_OF_YEAR,1-days.coerceAtLeast(1))}.timeInMillis
 fun query(c:Context,wifi:Boolean,from:Long,until:Long=System.currentTimeMillis()):Usage{
  if(!permitted(c))return Usage(emptyList(),null,"Usage access required")
  val m=c.getSystemService(NetworkStatsManager::class.java);val type=if(wifi)ConnectivityManager.TYPE_WIFI else ConnectivityManager.TYPE_MOBILE
  val totals=mutableMapOf<Int,Bytes>()
  return try{
   val s=m.querySummary(type,null,from,until)
   try{val b=NetworkStats.Bucket();while(s.hasNextBucket()&&s.getNextBucket(b)){
    if(b.tag!=NetworkStats.Bucket.TAG_NONE)continue
    val rx=b.rxBytes.coerceAtLeast(0);val tx=b.txBytes.coerceAtLeast(0)
    val x=Bytes(rx,tx,if(b.state==NetworkStats.Bucket.STATE_FOREGROUND)rx+tx else 0,if(b.state==NetworkStats.Bucket.STATE_DEFAULT)rx+tx else 0)
    totals[b.uid]=(totals[b.uid]?:Bytes())+x
   }}finally{s.close()}
   val pm=c.packageManager
   val apps=totals.map{(uid,b)->
    val pkgs=pm.getPackagesForUid(uid)?.toList().orEmpty().sorted()
    val names=pkgs.map{p->runCatching{pm.getApplicationLabel(pm.getApplicationInfo(p,0)).toString()}.getOrDefault(p)}
    val system=uid<10000||pkgs.any{p->runCatching{pm.getApplicationInfo(p,0).flags and ApplicationInfo.FLAG_SYSTEM !=0}.getOrDefault(false)}
    AppUsage(uid,if(names.isNotEmpty())names.joinToString(" / ") else when(uid){-4->"Hotspot / tethering";-5->"Removed apps";else->"System / UID $uid"},pkgs,system,b)
   }.sortedByDescending{it.bytes.total}
   val device=runCatching{val d=m.querySummaryForDevice(type,null,from,until);Bytes(d.rxBytes,d.txBytes)}.getOrNull()
   Usage(apps,device)
  }catch(e:Exception){Usage(emptyList(),null,e.message?:e.javaClass.simpleName)}
 }
 fun physicalLink(c:Context):Link{
  val cm=c.getSystemService(ConnectivityManager::class.java)
  val active=cm.getNetworkCapabilities(cm.activeNetwork)
  fun classify(n:NetworkCapabilities?):Link=when{n==null->Link.OTHER;n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)->Link.WIFI;n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)->Link.MOBILE;else->Link.OTHER}
  val direct=classify(active);if(direct!=Link.OTHER)return direct
  val links=cm.allNetworks.mapNotNull{cm.getNetworkCapabilities(it)}.filter{it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)&&it.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)&&!it.hasTransport(NetworkCapabilities.TRANSPORT_VPN)}.map{classify(it)}.filter{it!=Link.OTHER}.distinct()
  return links.singleOrNull()?:Link.OTHER
 }
 fun foreground(c:Context,from:Long):Map<String,Boolean>{
  if(!permitted(c))return emptyMap()
  return runCatching{
   val events=c.getSystemService(UsageStatsManager::class.java).queryEvents(from,System.currentTimeMillis())
   val m=mutableMapOf<String,Boolean>();val e=UsageEvents.Event()
   while(events.hasNextEvent()){events.getNextEvent(e);when(e.eventType){UsageEvents.Event.ACTIVITY_RESUMED->m[e.packageName]=true;UsageEvents.Event.ACTIVITY_PAUSED,UsageEvents.Event.ACTIVITY_STOPPED->m[e.packageName]=false}}
   m.toMap()
  }.getOrDefault(emptyMap())
 }
}
