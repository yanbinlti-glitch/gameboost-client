package cn.xiaoduola.gameboost;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;

/** Public bootstrap with account-isolated unread state; no credentials in diagnostics. */
final class MessageHub {
    private static JSONObject cached=new JSONObject();
    private static String owner="";
    static synchronized JSONObject snapshot(Context c){
        String current=AccountClient.email(c);
        if(!owner.equals(current)||cached.length()==0){cached=AccountCache.read(c,current,"bootstrap");owner=current;cached.remove("_received_elapsed_ms");}
        try{return new JSONObject(cached.toString());}catch(Exception ignored){return new JSONObject();}
    }
    static JSONObject fetch(Context c)throws Exception{
        String account=AccountClient.email(c);
        JSONObject result=AccountClient.call(c,"/api/customer/bootstrap",null);
        if(result.optJSONArray("announcements")==null)throw new java.io.IOException("公告响应不完整，请稍后重试");
        result.put("_received_elapsed_ms",android.os.SystemClock.elapsedRealtime());
        synchronized(MessageHub.class){if(account.equals(AccountClient.email(c))){cached=result;owner=account;try{JSONObject saved=new JSONObject(result.toString());saved.remove("_received_elapsed_ms");AccountCache.write(c,account,"bootstrap",saved);}catch(Exception ignored){}}}
        return result;
    }
    static JSONArray announcements(Context c){
        JSONObject data=snapshot(c);JSONArray source=data.optJSONArray("announcements");if(source==null)return new JSONArray();
        double now=data.optDouble("server_time",Double.NaN);if(Double.isFinite(now)&&data.has("_received_elapsed_ms"))now+=Math.max(0,android.os.SystemClock.elapsedRealtime()-data.optLong("_received_elapsed_ms"))/1000d;else now=System.currentTimeMillis()/1000d;
        java.util.ArrayList<JSONObject> rows=new java.util.ArrayList<>();
        for(int i=0;i<source.length();i++){JSONObject a=source.optJSONObject(i);if(a!=null&&a.optInt("enabled",1)==1&&a.optDouble("starts_at",Double.NEGATIVE_INFINITY)<=now&&a.optDouble("ends_at",Double.POSITIVE_INFINITY)>now)rows.add(a);}
        rows.sort((a,b)->{int pin=Integer.compare(b.optInt("pinned"),a.optInt("pinned"));if(pin!=0)return pin;int time=Double.compare(b.optDouble("starts_at",b.optDouble("created_at")),a.optDouble("starts_at",a.optDouble("created_at")));return time!=0?time:Long.compare(b.optLong("id"),a.optLong("id"));});
        return new JSONArray(rows);
    }
    static String readKey(JSONObject a){return "read_"+a.optLong("id")+"_"+a.optDouble("updated_at");}
    static JSONArray announcements(Context c,String category){
        JSONArray all=announcements(c);if(!"system".equals(category)&&!"update".equals(category))return all;
        boolean updates="update".equals(category);JSONArray filtered=new JSONArray();for(int i=0;i<all.length();i++){JSONObject a=all.optJSONObject(i);if(a!=null&&updates=="update".equals(a.optString("kind")))filtered.put(a);}return filtered;
    }
    static int announcementUnread(Context c){return announcementUnread(c,null);}
    static int announcementUnread(Context c,String category){int n=0;JSONArray rows=announcements(c,category);for(int i=0;i<rows.length();i++){JSONObject a=rows.optJSONObject(i);if(a!=null&&!c.getSharedPreferences("message_hub",0).getBoolean(readKey(a),false))n++;}return n;}
    static int unread(Context c){return announcementUnread(c,"system")+snapshot(c).optInt("support_unread");}
    static void read(Context c,JSONArray rows){android.content.SharedPreferences.Editor e=c.getSharedPreferences("message_hub",0).edit();for(int i=0;i<rows.length();i++){JSONObject a=rows.optJSONObject(i);if(a!=null)e.putBoolean(readKey(a),true);}e.apply();}
    static boolean newer(JSONObject release){return release!=null&&release.optLong("version_code")>BuildConfig.VERSION_CODE;}
    static long nowMillis(Context c){JSONObject data=snapshot(c);double server=data.optDouble("server_time",Double.NaN);return Double.isFinite(server)&&data.has("_received_elapsed_ms")?(long)(server*1000)+Math.max(0,android.os.SystemClock.elapsedRealtime()-data.optLong("_received_elapsed_ms")):System.currentTimeMillis();}
    static boolean updatePopup(Context c,JSONObject r){
        if(!newer(r))return false;if(r.optBoolean("force_update"))return true;if(r.optInt("popup",1)!=1)return false;
        android.content.SharedPreferences p=c.getSharedPreferences("app_updates",0);String code=String.valueOf(r.optLong("version_code"));
        if(p.getLong("later_"+code,0)>nowMillis(c))return false;
        return !"once".equals(r.optString("frequency","always"))||!p.getBoolean("shown_"+code,false);
    }
    static void updateShown(Context c,JSONObject r){c.getSharedPreferences("app_updates",0).edit().putBoolean("shown_"+r.optLong("version_code"),true).apply();}
    static void updateLater(Context c,JSONObject r){c.getSharedPreferences("app_updates",0).edit().putLong("later_"+r.optLong("version_code"),nowMillis(c)+86400000L).apply();}
    static JSONObject popup(Context c){JSONArray rows=announcements(c);for(int i=0;i<rows.length();i++){JSONObject a=rows.optJSONObject(i);if(a!=null&&a.optInt("popup")==1&&("always".equals(a.optString("frequency"))||!c.getSharedPreferences("message_hub",0).getBoolean("closed_"+a.optLong("id"),false)))return a;}return null;}
    static String relative(double at){long seconds=Math.max(0,System.currentTimeMillis()/1000-(long)at);if(at<=0)return "";if(seconds<60)return "刚刚";if(seconds<3600)return seconds/60+"分钟前";if(seconds<86400)return seconds/3600+"小时前";return new java.text.SimpleDateFormat("MM-dd",java.util.Locale.CHINA).format(new java.util.Date((long)(at*1000)));}
    static String diagnostic(Context c){
        android.content.SharedPreferences p=c.getSharedPreferences("prototype",0);
        GameCatalog.Game game=GameCatalog.find(p.getString("game_id","coc"));
        return "【连接诊断】\nApp："+BuildConfig.VERSION_NAME+" ("+BuildConfig.VERSION_CODE+")\nAndroid："+android.os.Build.VERSION.RELEASE+" / API "+android.os.Build.VERSION.SDK_INT+
            "\n机型："+android.os.Build.MANUFACTURER+" "+android.os.Build.MODEL+"\n游戏："+(game==null?"未选择":game.name)+
            "\n路线："+p.getString("forwarding_route_name","未选择")+"\n连接："+TunnelService.status().phase+"\n出口："+ProbeRunner.status().exit+"\n采样："+ProbeRunner.status().metrics.state;
    }
}
