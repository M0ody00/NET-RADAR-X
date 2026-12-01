package com.ahmednasr.netradar
import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
data class Sample(val at:Long,val rx:Long,val tx:Long,val seconds:Long,val screenOff:Boolean)
class Store(c:Context):SQLiteOpenHelper(c,"radar.db",null,2){
 override fun onCreate(db:SQLiteDatabase){
  db.execSQL("CREATE TABLE samples(at INTEGER PRIMARY KEY,rx INTEGER,tx INTEGER,seconds INTEGER,off INTEGER)")
  db.execSQL("CREATE TABLE alerts(id INTEGER PRIMARY KEY AUTOINCREMENT,at INTEGER,message TEXT)")
  db.execSQL("CREATE TABLE connections(id INTEGER PRIMARY KEY AUTOINCREMENT,at INTEGER,message TEXT)")
 }
 override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int){if(oldVersion<2)db.execSQL("CREATE TABLE IF NOT EXISTS connections(id INTEGER PRIMARY KEY AUTOINCREMENT,at INTEGER,message TEXT)")}
 fun append(s:Sample){writableDatabase.insertWithOnConflict("samples",null,ContentValues().apply{put("at",s.at);put("rx",s.rx);put("tx",s.tx);put("seconds",s.seconds);put("off",if(s.screenOff)1 else 0)},SQLiteDatabase.CONFLICT_REPLACE)}
 fun prune(){val cutoff=(System.currentTimeMillis()-30L*86400000).toString();listOf("samples","alerts","connections").forEach{writableDatabase.delete(it,"at<?",arrayOf(cutoff))}}
 fun recent(n:Int=60)=readableDatabase.rawQuery("SELECT at,rx,tx,seconds,off FROM samples ORDER BY at DESC LIMIT ?",arrayOf(n.coerceIn(1,600).toString())).use{c->buildList{while(c.moveToNext())add(Sample(c.getLong(0),c.getLong(1),c.getLong(2),c.getLong(3),c.getInt(4)==1))}.reversed()}
 fun offBytes(from:Long)=readableDatabase.rawQuery("SELECT COALESCE(SUM(rx+tx),0) FROM samples WHERE off=1 AND at>=?",arrayOf(from.toString())).use{if(it.moveToFirst())it.getLong(0)else 0L}
 private fun log(table:String,s:String){writableDatabase.insert(table,null,ContentValues().apply{put("at",System.currentTimeMillis());put("message",s)});writableDatabase.execSQL("DELETE FROM "+table+" WHERE id NOT IN (SELECT id FROM "+table+" ORDER BY id DESC LIMIT 1000)")}
 fun alert(s:String)=log("alerts",s)
 fun connection(s:String)=log("connections",s)
 private fun logs(table:String)=readableDatabase.rawQuery("SELECT at,message FROM "+table+" ORDER BY id DESC LIMIT 100",null).use{c->buildList{while(c.moveToNext())add(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(c.getLong(0)))+" · "+c.getString(1))}}
 fun alerts()=logs("alerts")
 fun connections()=logs("connections")
 fun clear(){listOf("samples","alerts","connections").forEach{writableDatabase.delete(it,null,null)}}
}
fun Context.prefs()=getSharedPreferences("radar",Context.MODE_PRIVATE)
fun Context.rule(p:String):Rule{val s=prefs();return Rule(s.getBoolean("all_"+p,false),s.getBoolean("mobile_"+p,false),s.getBoolean("wifi_"+p,false),s.getBoolean("off_"+p,false),s.getBoolean("bg_"+p,false),s.getLong("quota_"+p,0),s.getBoolean("auto_"+p,false))}
fun Context.setRule(p:String,r:Rule){prefs().edit().putBoolean("all_"+p,r.all).putBoolean("mobile_"+p,r.mobile).putBoolean("wifi_"+p,r.wifi).putBoolean("off_"+p,r.screenOff).putBoolean("bg_"+p,r.background).putLong("quota_"+p,r.quota).putBoolean("auto_"+p,r.autoBlock).apply()}
