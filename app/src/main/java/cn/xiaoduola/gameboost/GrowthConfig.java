package cn.xiaoduola.gameboost;

import android.content.Context;
import org.json.JSONObject;
import org.json.JSONArray;
import java.util.ArrayList;
import java.util.List;

/** Immutable server rule snapshots; local-only records retain the original rules. */
final class GrowthConfig {
    static JSONObject defaults(){try{return new JSONObject("{\"thresholds\":[0,200,1500,4500,10800,28800],\"monthly_hours\":[1,12,24,36,48,50],\"bonus_hours\":[0,0,24,60,108,156],\"checkin_xp\":5,\"usage_minutes\":15,\"usage_xp\":5,\"vip_day_xp\":2,\"svip_day_xp\":4}");}catch(Exception impossible){throw new IllegalStateException(impossible);}}
    static List<Integer> thresholds(JSONObject rules)throws Exception{
        for(String key:new String[]{"monthly_hours","bonus_hours"}){JSONArray amounts=rules.getJSONArray(key);if(amounts.length()!=6)throw new IllegalArgumentException("时长规则无效");for(int i=0;i<6;i++)if(amounts.getLong(i)<0||amounts.getLong(i)>744)throw new IllegalArgumentException("时长规则无效");}
        for(String key:new String[]{"checkin_xp","usage_minutes","usage_xp","vip_day_xp","svip_day_xp"}){int value=rules.getInt(key);if(value<(key.equals("usage_minutes")?1:0)||value>(key.equals("usage_minutes")?1440:1000))throw new IllegalArgumentException("经验规则无效");}
        JSONArray source=rules.getJSONArray("thresholds");if(source.length()!=6)throw new IllegalArgumentException("等级规则无效");List<Integer> result=new ArrayList<>();
        for(int i=0;i<6;i++){int value=source.getInt(i);if(value<0||value>1_000_000_000||i==0&&value!=0||i>0&&value<=result.get(i-1))throw new IllegalArgumentException("等级规则无效");result.add(value);}return java.util.Collections.unmodifiableList(result);
    }
    static JSONObject current(Context context){
        JSONObject server=ServerGrowth.snapshot(context,LocalGrowth.owner(context));JSONObject value=server==null?null:server.optJSONObject("rules");return value==null?defaults():value;
    }
    static void refresh(ClientActivity host,Runnable render){
        String owner=LocalGrowth.owner(host);if(owner.isEmpty())return;
        host.asyncQuietly(()->AccountClient.profileForAccount(host,owner),value->{if(owner.equals(LocalGrowth.owner(host)))render.run();});
    }
    private GrowthConfig(){}
}
