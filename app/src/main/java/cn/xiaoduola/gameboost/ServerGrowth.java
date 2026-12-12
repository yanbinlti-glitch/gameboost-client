package cn.xiaoduola.gameboost;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Collections;
import java.util.TreeSet;

/** Validated server snapshot. Old device records stay in LocalGrowth for later migration. */
final class ServerGrowth {
    static JSONObject snapshot(Context context,String owner){
        if(!owner.equals(LocalGrowth.owner(context)))return null;
        JSONObject profile=AccountClient.state(context).optJSONObject("account_profile");
        JSONObject value=profile==null?null:profile.optJSONObject("growth");
        return parse(value)==null?null:value;
    }
    static LocalGrowth.State parse(JSONObject value){
        try{
            if(value==null||!"server".equals(value.getString("authority")))return null;
            long xp=value.getLong("experience"),remainder=value.getLong("remainder_ms"),total=value.getLong("accelerated_ms");
            if(xp<0||xp>1_000_000_000L||remainder<0||total<remainder)return null;
            JSONObject rules=value.optJSONObject("rules");if(rules==null){if(remainder>=LocalGrowth.INTERVAL_MS)return null;rules=GrowthConfig.defaults();}
            TreeSet<Long> days=new TreeSet<>();JSONArray source=value.getJSONArray("checkin_days");if(source.length()>35)return null;
            for(int i=0;i<source.length();i++)days.add(source.getLong(i));
            LocalGrowth.State state=new LocalGrowth.State(xp,remainder,total,days.isEmpty()?Long.MIN_VALUE:days.last(),Collections.unmodifiableSet(days),Collections.emptySet(),GrowthConfig.thresholds(rules));
            return value.getInt("level")==state.level()?state:null;
        }catch(Exception failure){return null;}
    }
    static long available(JSONObject value){
        JSONObject monthly=value==null?null:value.optJSONObject("monthly");
        return monthly==null?0:Math.max(0,monthly.optLong("available_seconds"));
    }
    static String duration(long seconds){
        if(seconds<=0)return "0小时";
        long days=seconds/86400,hours=seconds%86400/3600;
        return (days>0?days+"天":"")+(hours>0?hours+"小时":"");
    }
    private ServerGrowth(){}
}
