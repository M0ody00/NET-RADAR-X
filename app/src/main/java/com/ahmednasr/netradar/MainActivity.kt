package com.ahmednasr.netradar

import android.Manifest
import android.content.Intent
import android.net.TrafficStats
import android.net.VpnService
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import java.text.DateFormat
import java.util.Date

class MainActivity:ComponentActivity(){
 private val consent=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){r->if(r.resultCode==RESULT_OK)startForegroundService(Intent(this,BlockVpn::class.java))}
 private val notifications=registerForActivityResult(ActivityResultContracts.RequestPermission()){}
 private fun firewall(){val i=VpnService.prepare(this);if(i==null)startForegroundService(Intent(this,BlockVpn::class.java))else consent.launch(i)}
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{Radar()}}
 @Composable private fun Radar(){
  val p=remember{prefs()}
  var theme by remember{mutableStateOf(p.getString("theme","Black")?:"Black")}
  var ar by remember{mutableStateOf(p.getBoolean("arabic",true))}
  fun tr(a:String,e:String)=if(ar)a else e
  val dark=theme!="White";val accent=if(theme=="Glass")Color(0xFFB69CFF)else if(dark)Color.White else Color(0xFF111111)
  val colors=if(dark)darkColorScheme(primary=accent,onPrimary=Color.Black,background=Color(0xFF090A0C),surface=Color(0xFF16171B),surfaceVariant=Color(0xFF24262C))else lightColorScheme(primary=accent,onPrimary=Color.White,background=Color.White,surface=Color(0xFFF4F4F5),surfaceVariant=Color(0xFFE8E8EA))
  var tab by remember{mutableIntStateOf(0)}
  var wifi by remember{mutableStateOf(false)}
  var days by remember{mutableIntStateOf(1)}
  var filter by remember{mutableIntStateOf(0)}
  var search by remember{mutableStateOf("")}
  var usage by remember{mutableStateOf(Usage(emptyList(),null,"Loading"))}
  var allowed by remember{mutableStateOf(Stats.permitted(this))}
  var selected by remember{mutableStateOf<String?>(null)}
  var policy by remember{mutableStateOf(Rule())}
  var limit by remember{mutableStateOf("")}
  var rxSpeed by remember{mutableLongStateOf(-1)};var txSpeed by remember{mutableLongStateOf(-1)}
  var samples by remember{mutableStateOf(emptyList<Sample>())}
  var alerts by remember{mutableStateOf(emptyList<String>())}
  var connections by remember{mutableStateOf(emptyList<String>())}
  var off by remember{mutableLongStateOf(0)}
  var running by remember{mutableStateOf(false)};var vpnActive by remember{mutableStateOf(false)}
  var blocked by remember{mutableStateOf(emptySet<String>())};var vpnError by remember{mutableStateOf<String?>(null)}
  var net by remember{mutableStateOf(Link.OTHER)}
  var quota by remember{mutableStateOf(p.getString("quota","30")?:"30")}
  var renewal by remember{mutableStateOf(p.getString("renewal","15")?:"15")}
  var cycleStart by remember{mutableStateOf(p.getString("cycleStart","1")?:"1")}
  var cycleBytes by remember{mutableLongStateOf(-1)}
  var spike by remember{mutableStateOf((p.getLong("spike",20_000_000)/1_000_000).toString())}
  var overlay by remember{mutableStateOf(p.getBoolean("overlay",false))}
  var logConnections by remember{mutableStateOf(p.getBoolean("connections",false))}
  var refresh by remember{mutableIntStateOf(0)}
  var installed by remember{mutableStateOf(emptyList<Pair<String,String>>())}
  val store=remember{Store(this)};DisposableEffect(Unit){onDispose{store.close()}}
  LaunchedEffect(Unit){installed=withContext(Dispatchers.IO){packageManager.getInstalledApplications(0).filter{it.packageName!=packageName}.map{packageManager.getApplicationLabel(it).toString() to it.packageName}.sortedBy{it.first.lowercase()}}}
  LaunchedEffect(wifi,days,refresh,cycleStart){while(isActive){
   allowed=Stats.permitted(this@MainActivity)
   usage=withContext(Dispatchers.IO){Stats.query(this@MainActivity,wifi,Stats.start(days))}
   val cycle=cycleStart.toIntOrNull()?.coerceIn(1,366)?:1
   cycleBytes=withContext(Dispatchers.IO){val v=Stats.query(this@MainActivity,false,Stats.start(cycle));if(v.error!=null)-1 else v.device?.total?:v.attributed.total}
   delay(15000)
  }}
  LaunchedEffect(Unit){var rx=TrafficStats.getTotalRxBytes();var tx=TrafficStats.getTotalTxBytes();var t=SystemClock.elapsedRealtime();var ticks=0
   while(isActive){delay(1000);val r=TrafficStats.getTotalRxBytes();val s=TrafficStats.getTotalTxBytes();val n=SystemClock.elapsedRealtime()
    rxSpeed=speed(rx,r,n-t)?:-1;txSpeed=speed(tx,s,n-t)?:-1;rx=r;tx=s;t=n
    running=MonitorService.active;vpnActive=BlockVpn.active;blocked=BlockVpn.blockedNow;vpnError=BlockVpn.problem;net=Stats.physicalLink(this@MainActivity)
    if(ticks++%5==0){val snapshot=withContext(Dispatchers.IO){listOf(store.recent(),store.alerts(),store.connections())};@Suppress("UNCHECKED_CAST") val ss=snapshot[0] as List<Sample>;samples=ss;alerts=snapshot[1].map{it.toString()};connections=snapshot[2].map{it.toString()};off=withContext(Dispatchers.IO){store.offBytes(Stats.start(1))}}
   }
  }
  fun choose(pkg:String){selected=pkg;policy=rule(pkg);limit=if(policy.quota>0)(policy.quota/1_000_000).toString()else "";tab=2}
  fun save(r:Rule){selected?.let{setRule(it,r);policy=r}}
  CompositionLocalProvider(LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr){MaterialTheme(colorScheme=colors){
   Scaffold(containerColor=colors.background,bottomBar={NavigationBar{listOf(tr("الرئيسية","Home"),tr("التطبيقات","Apps"),tr("التحكم","Control"),tr("السجل","History"),tr("الإعدادات","Settings")).forEachIndexed{idx,label->NavigationBarItem(selected=tab==idx,onClick={tab=idx;selected=null},icon={Text(listOf("◉","▦","◇","≋","⚙")[idx],fontSize=22.sp)},label={Text(label,fontSize=10.sp)})}}}){padding->
    LazyColumn(Modifier.fillMaxSize().padding(padding),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
     item{Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("NET RADAR X",fontSize=25.sp,fontWeight=FontWeight.Bold);Text("ULTIMATE DATA INTELLIGENCE",fontSize=10.sp,color=colors.onSurfaceVariant)};Text(if(running)tr("نشط","Active")else tr("متوقف","Stopped"),fontSize=12.sp)}}
     if(!allowed)item{Panel{Text(tr("منح إذن إحصائيات الاستخدام مطلوب","Usage access is required"),fontWeight=FontWeight.Bold);Button(onClick={startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))}){Text(tr("فتح الصلاحيات","Grant access"))};TextButton(onClick={refresh++}){Text(tr("تحديث","Refresh"))}}}
     if(tab==0||tab==1){item{Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(!wifi,{wifi=false},{Text(tr("بيانات الهاتف","Mobile"))});FilterChip(wifi,{wifi=true},{Text("Wi-Fi")})};Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf(1,7,30).forEach{d->FilterChip(days==d,{days=d},{Text(if(d==1)tr("اليوم","Today")else d.toString()+" "+tr("يوم","days"))})}};usage.error?.let{Text(it,color=colors.error)}}}
     if(tab==0){
      item{Panel{Text(tr("إجمالي الاستهلاك","Total usage"));Text(if(usage.error!=null)"—"else formatBytes(usage.device?.total?:usage.attributed.total),fontSize=38.sp,fontWeight=FontWeight.Bold);Text(if(usage.device==null)tr("مجموع التطبيقات المتاحة فقط","Accessible apps only")else tr("عداد النظام للشبكة المحددة","System total for selected network"),fontSize=12.sp);Text("↓ "+formatBytes(usage.device?.rx?:usage.attributed.rx)+"   ↑ "+formatBytes(usage.device?.tx?:usage.attributed.tx));Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){Column(Modifier.weight(1f)){Text(tr("أثناء الاستخدام","Foreground"));Text(formatBytes(usage.attributed.foreground),fontWeight=FontWeight.Bold)};Column(Modifier.weight(1f)){Text(tr("الخلفية","Background"));Text(formatBytes(usage.attributed.background),fontWeight=FontWeight.Bold)}};Text(tr("غير مصنف","Unclassified")+": "+formatBytes(usage.attributed.unknown)+" · "+tr("غير منسوب","Unattributed")+": "+formatBytes(usage.residual?:-1),fontSize=12.sp)}}
      item{Panel{Text(tr("السرعة المباشرة — كل الشبكات","Live speed — all interfaces"));Text("↓ "+formatBytes(rxSpeed)+"/s   ↑ "+formatBytes(txSpeed)+"/s",fontSize=23.sp,fontWeight=FontWeight.Bold);Graph(samples,accent,if(theme=="Glass")Color(0xFFF5A4CC)else colors.onSurfaceVariant);Text(tr("الشبكة النشطة","Active link")+": "+net.name);Text(tr("استهلاك الشاشة المغلقة اليوم (تقديري)","Screen-off today (estimate)")+": "+formatBytes(off));Button(onClick={if(running){p.edit().putBoolean("monitor",false).apply();stopService(Intent(this@MainActivity,MonitorService::class.java))}else{if(Build.VERSION.SDK_INT>=33)notifications.launch(Manifest.permission.POST_NOTIFICATIONS);startForegroundService(Intent(this@MainActivity,MonitorService::class.java))}},modifier=Modifier.fillMaxWidth()){Text(if(running)tr("إيقاف المراقبة","Stop monitoring")else tr("بدء المراقبة","Start monitoring"))}}}
      item{Panel{Text(tr("مدير الباقة — تقديري","Plan manager — estimate"));val cap=((quota.toDoubleOrNull()?:0.0).coerceIn(0.0,10000.0)*1e9).toLong();val left=renewal.toIntOrNull()?.coerceAtLeast(0)?:0;Text(tr("المستهلك","Used")+": "+formatBytes(cycleBytes));if(cycleBytes>=0){Text(tr("المتبقي","Remaining")+": "+formatBytes(remaining(cap,cycleBytes)));Text(tr("ميزانية اليوم","Daily budget")+": "+formatBytes(dailyBudget(cap,cycleBytes,left)));LinearProgressIndicator(progress={if(cap>0)(cycleBytes.toDouble()/cap).toFloat().coerceIn(0f,1f)else 0f},modifier=Modifier.fillMaxWidth())};TextButton(onClick={tab=4}){Text(tr("إعداد الباقة","Plan settings"))}}}
      item{Text(tr("أكثر التطبيقات استهلاكاً","Top consumers"),fontSize=20.sp,fontWeight=FontWeight.Bold)}
      items(usage.apps.take(5),key={it.uid}){a->AppRow(a,usage.apps.firstOrNull()?.bytes?.total?:1,0){a.packages.firstOrNull()?.let{choose(it)}}}
     }
     if(tab==1){
      item{OutlinedTextField(search,{search=it},label={Text(tr("بحث عن تطبيق أو UID","Search app or UID"))},modifier=Modifier.fillMaxWidth());Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf(tr("الكل","All"),tr("الخلفية","Background"),tr("النظام","System")).forEachIndexed{i,s->FilterChip(filter==i,{filter=i},{Text(s)})}}}
      val rows=usage.apps.filter{(filter!=2||it.system)&&(filter!=1||it.bytes.background>0)&&(it.name.contains(search,true)||it.uid.toString().contains(search)||it.packages.any{pname->pname.contains(search,true)})}.sortedByDescending{if(filter==1)it.bytes.background else it.bytes.total}
      items(rows,key={it.uid}){a->AppRow(a,rows.firstOrNull()?.let{if(filter==1)it.bytes.background else it.bytes.total}?:1,filter){a.packages.firstOrNull()?.let{choose(it)}}}
     }
     if(tab==2){
      item{Panel{Text(tr("جدار الحماية المحلي","Local firewall"),fontSize=22.sp,fontWeight=FontWeight.Bold);Text(if(vpnActive)tr("محرك القواعد نشط · المحظور الآن: ","Rules running · blocked now: ")+blocked.size else tr("متوقف — لا يوجد حظر مؤكد","Stopped — no confirmed block"));vpnError?.let{Text(it,color=colors.error)};Text(tr("الحظر حسب الشبكة النشطة وحالة الشاشة وتقدير نشاط التطبيق. قد يتأخر التطبيق أو تفشل بعض الحالات؛ لا يعمل مع VPN آخر.","Rules use active link, screen state and estimated app activity. Changes may lag or be unavailable; cannot coexist with another VPN."),fontSize=12.sp);Button(onClick={if(vpnActive)stopService(Intent(this@MainActivity,BlockVpn::class.java))else firewall()},modifier=Modifier.fillMaxWidth()){Text(if(vpnActive)tr("إيقاف الحماية","Stop firewall")else tr("تفعيل الحماية","Activate firewall"))};OutlinedButton(onClick={installed.forEach{setRule(it.second,Rule())};selected=null;policy=Rule()},modifier=Modifier.fillMaxWidth()){Text(tr("إلغاء كل قواعد الحظر","Clear all rules"))}}}
      if(selected!=null){
       val pkg=selected!!;val a=usage.apps.firstOrNull{pkg in it.packages}
       item{Panel{Text(installed.firstOrNull{it.second==pkg}?.first?:pkg,fontSize=22.sp,fontWeight=FontWeight.Bold);Text(pkg,fontSize=11.sp);if(a!=null){Text(formatBytes(a.bytes.total),fontSize=28.sp,fontWeight=FontWeight.Bold);Text("↓ "+formatBytes(a.bytes.rx)+"  ↑ "+formatBytes(a.bytes.tx));Text("FG "+formatBytes(a.bytes.foreground)+" · BG "+formatBytes(a.bytes.background)+" · UID "+a.uid);if(a.packages.size>1)Text(tr("UID مشترك؛ الأرقام لمجموعة التطبيقات","Shared UID: usage belongs to the group"),fontSize=12.sp)};Text(if(pkg in blocked)tr("محظور الآن","Blocked now")else tr("غير محظور الآن","Not currently blocked"));Toggle(tr("حظر كل الإنترنت","Block all traffic"),policy.all){save(policy.copy(all=it))};Toggle(tr("حظر بيانات الهاتف","Block mobile data"),policy.mobile){save(policy.copy(mobile=it))};Toggle(tr("حظر Wi-Fi","Block Wi-Fi"),policy.wifi){save(policy.copy(wifi=it))};Toggle(tr("حظر أثناء إغلاق الشاشة","Block when screen off"),policy.screenOff){save(policy.copy(screenOff=it))};Toggle(tr("حظر الخلفية (تقريبي)","Block background (approx.)"),policy.background){save(policy.copy(background=it))};OutlinedTextField(limit,{limit=it;save(policy.copy(quota=(it.toLongOrNull()?:0L).coerceIn(0,1000000)*1_000_000))},label={Text(tr("حد الداتا اليومي MB","Daily mobile limit MB"))},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth());Toggle(tr("حظر تلقائي عند تجاوز الحد","Auto block at limit"),policy.autoBlock){save(policy.copy(autoBlock=it))};OutlinedButton(onClick={save(Rule());limit=""}){Text(tr("إعادة ضبط القواعد","Reset rules"))};TextButton(onClick={selected=null}){Text(tr("كل التطبيقات","All apps"))}}}
      }else{
       item{OutlinedTextField(search,{search=it},label={Text(tr("بحث عن تطبيق","Find app"))},modifier=Modifier.fillMaxWidth())}
       items(installed.filter{it.first.contains(search,true)||it.second.contains(search,true)},key={it.second}){e->Panel{Row(Modifier.fillMaxWidth().clickable{choose(e.second)},verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(e.first,fontWeight=FontWeight.Medium);Text(e.second,fontSize=11.sp)};Text(if(e.second in blocked)tr("محظور","Blocked")else "›")}}}
      }
     }
     if(tab==3){
      item{Text("Data Detective",fontSize=24.sp,fontWeight=FontWeight.Bold);Text(tr("التنبيهات المحلية","Local alerts"));if(alerts.isEmpty())Text(tr("لا توجد تنبيهات","No alerts"))}
      items(alerts){a->Panel{Text(a)}}
      item{Text(tr("محاولات الاتصال المحظورة","Blocked connection attempts"),fontWeight=FontWeight.Bold);Text(tr("عناوين IP والمنافذ المتاحة فقط؛ لا يسجل الاتصالات المسموح بها، ولا يحدد التطبيق دائماً.","Available IP/port only; no allowed traffic logging or reliable app attribution."),fontSize=12.sp);if(connections.isEmpty())Text(tr("لا يوجد سجل","No entries"))}
      items(connections){a->Panel{Text(a)}}
      item{Text(tr("آخر عينات حركة الشبكة","Recent traffic samples"),fontWeight=FontWeight.Bold)}
      items(samples.takeLast(40).reversed(),key={it.at}){s->Panel{Text(DateFormat.getDateTimeInstance().format(Date(s.at)));Text("↓ "+formatBytes(s.rx)+"  ↑ "+formatBytes(s.tx)+" · "+s.seconds+"s"+if(s.screenOff)" · Screen off"else "")}}
     }
     if(tab==4){
      item{Panel{Text(tr("المظهر واللغة","Appearance & language"));Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf("Black","White","Glass").forEach{s->FilterChip(theme==s,{theme=s;p.edit().putString("theme",s).apply()},{Text(s)})}};Toggle("العربية",ar){ar=it;p.edit().putBoolean("arabic",it).apply()}}}
      item{Panel{Text(tr("الباقة","Plan"));OutlinedTextField(quota,{quota=it;p.edit().putString("quota",it).apply()},label={Text("GB")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal));OutlinedTextField(cycleStart,{cycleStart=it;p.edit().putString("cycleStart",it).apply()},label={Text(tr("أيام منذ بداية الدورة","Days since cycle start"))},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number));OutlinedTextField(renewal,{renewal=it;p.edit().putString("renewal",it).apply()},label={Text(tr("أيام حتى التجديد","Days until renewal"))},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number));OutlinedTextField(spike,{spike=it;p.edit().putLong("spike",(it.toLongOrNull()?:20).coerceIn(1,10000)*1_000_000).apply()},label={Text(tr("حد تنبيه الارتفاع MB","Spike alert threshold MB"))},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))}}
      item{Panel{Text(tr("المراقبة والخصوصية","Monitoring & privacy"));Toggle(tr("العداد العائم","Floating speed meter"),overlay){overlay=it;p.edit().putBoolean("overlay",it).apply();if(it&&!Settings.canDrawOverlays(this@MainActivity))startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+packageName)))};Toggle(tr("تسجيل محاولات الاتصال المحظورة","Log blocked attempts"),logConnections){logConnections=it;p.edit().putBoolean("connections",it).apply()};TextButton(onClick={startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))}){Text(tr("إعدادات البطارية","Battery settings"))};Text(tr("محلي فقط. لا خوادم أو إعلانات. الاحتفاظ بالسجل 30 يوماً. عدادات UID قد تتأخر.","Local only. No servers or ads. History retained 30 days. UID counters may lag."),fontSize=12.sp);var confirm by remember{mutableStateOf(false)};OutlinedButton(onClick={confirm=true}){Text(tr("مسح السجل","Clear history"))};if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(tr("مسح السجل؟","Clear history?"))},confirmButton={TextButton(onClick={store.clear();samples=emptyList();alerts=emptyList();connections=emptyList();confirm=false}){Text(tr("مسح","Clear"))}},dismissButton={TextButton(onClick={confirm=false}){Text(tr("إلغاء","Cancel"))}})}}
      item{Panel{Text("NET RADAR X · Ultimate");Text("Founder & Owner: Ahmed Nasr — Beni Suef, Egypt",fontSize=12.sp)}}
     }
    }
   }
  }}
 }
}
@Composable private fun Toggle(label:String,value:Boolean,onChange:(Boolean)->Unit){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f));Switch(checked=value,onCheckedChange=onChange)}}
@Composable private fun Panel(content:@Composable ColumnScope.()->Unit){Card(shape=RoundedCornerShape(20.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)}}
@Composable private fun AppRow(a:AppUsage,max:Long,filter:Int,onClick:()->Unit){val value=if(filter==1)a.bytes.background else a.bytes.total;Panel{Column(Modifier.fillMaxWidth().clickable(onClick=onClick),verticalArrangement=Arrangement.spacedBy(6.dp)){Row{Text(a.name,Modifier.weight(1f),fontWeight=FontWeight.Medium);Text(formatBytes(value),fontWeight=FontWeight.Bold)};LinearProgressIndicator(progress={(value.toDouble()/max.coerceAtLeast(1)).toFloat().coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth());Text("FG "+formatBytes(a.bytes.foreground)+" · BG "+formatBytes(a.bytes.background)+" · UID "+a.uid,fontSize=11.sp)}}}
@Composable private fun Graph(samples:List<Sample>,rx:Color,tx:Color){
 val data=samples.takeLast(60)
 Canvas(Modifier.fillMaxWidth().height(140.dp)){
  for(i in 1..3){val y=size.height*i/4;drawLine(rx.copy(alpha=.12f),Offset(0f,y),Offset(size.width,y))}
  if(data.size>1){val max=data.maxOf{maxOf(it.rx,it.tx)/it.seconds.coerceAtLeast(1)}.coerceAtLeast(1);val h=size.height
   fun y(value:Long,seconds:Long):Float=h*(1f-(value.toDouble()/seconds.coerceAtLeast(1)/max).toFloat())
   for(i in 1 until data.size){val a=data[i-1];val b=data[i];val x1=size.width*(i-1)/(data.size-1);val x2=size.width*i/(data.size-1);drawLine(rx,Offset(x1,y(a.rx,a.seconds)),Offset(x2,y(b.rx,b.seconds)),3f);drawLine(tx,Offset(x1,y(a.tx,a.seconds)),Offset(x2,y(b.tx,b.seconds)),2f)}
  }
 }
}
