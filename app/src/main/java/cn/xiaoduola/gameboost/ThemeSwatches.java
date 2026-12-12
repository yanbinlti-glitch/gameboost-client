package cn.xiaoduola.gameboost;

import android.content.Context;
import org.json.*;
import java.util.*;

/** Only user-created presentation presets live here; built-in swatches cannot be removed. */
final class ThemeSwatches {
    static final int LIMIT=64;
    record Swatch(String id,int start,int end,int ratio,boolean gradient){}
    private ThemeSwatches(){}
    static List<Swatch> read(Context context){
        var prefs=context.getSharedPreferences(AppearanceSettings.STORE,0);ArrayList<Swatch> result=new ArrayList<>();
        if(!prefs.contains("swatches")){
            for(String hex:prefs.getString("custom_colors","").split(","))if(hex.matches("[0-9a-fA-F]{6}")){int color=(int)(0xFF000000L|Long.parseLong(hex,16));String id=String.format(Locale.ROOT,"solid_%06X",color&0xFFFFFF);if(result.stream().noneMatch(s->s.id.equals(id)))result.add(new Swatch(id,color,color,50,false));if(result.size()==8)break;}
            return result;
        }
        try{JSONArray array=new JSONArray(prefs.getString("swatches","[]"));for(int i=0;i<array.length()&&result.size()<LIMIT;i++){
            JSONObject item=array.optJSONObject(i);if(item==null)continue;String id=item.optString("id","");if(!id.matches("[A-Za-z0-9_-]{1,64}")||result.stream().anyMatch(s->s.id.equals(id)))continue;
            result.add(new Swatch(id,opaque(item.getInt("start")),opaque(item.getInt("end")),Math.max(0,Math.min(100,item.optInt("ratio",50))),item.optBoolean("gradient",false)));
        }}catch(JSONException ignored){}return result;
    }
    static Swatch save(Context context,String editing,int start,int end,int ratio,boolean gradient){
        List<Swatch> list=read(context);String id=editing;
        if(id==null||list.stream().noneMatch(s->s.id.equals(editing))){Swatch duplicate=null;for(Swatch item:list)if(item.start==opaque(start)&&item.gradient==gradient&&(!gradient||item.end==opaque(end)&&item.ratio==ratio)){duplicate=item;break;}id=duplicate==null?UUID.randomUUID().toString():duplicate.id;}
        String selectedId=id;list.removeIf(s->s.id.equals(selectedId));if(list.size()>=LIMIT)throw new IllegalStateException("自定义色块已满，请先删除不用的色块");Swatch result=new Swatch(id,opaque(start),opaque(end),Math.max(0,Math.min(100,ratio)),gradient);list.add(0,result);write(context,list);return result;
    }
    static void delete(Context context,String id){List<Swatch> list=read(context);if(list.removeIf(s->s.id.equals(id))){write(context,list);var prefs=context.getSharedPreferences(AppearanceSettings.STORE,0);if(id.equals(prefs.getString("selected_swatch","")))prefs.edit().remove("selected_swatch").apply();}}
    private static int opaque(int value){return 0xFF000000|(value&0xFFFFFF);}
    private static void write(Context context,List<Swatch> list){JSONArray array=new JSONArray();try{for(Swatch item:list){JSONObject value=new JSONObject();value.put("id",item.id);value.put("start",item.start);value.put("end",item.end);value.put("ratio",item.ratio);value.put("gradient",item.gradient);array.put(value);}}catch(JSONException invalid){throw new IllegalArgumentException(invalid);}context.getSharedPreferences(AppearanceSettings.STORE,0).edit().putString("swatches",array.toString()).remove("custom_colors").apply();}
    static void select(Context context,Swatch swatch){AppearanceSettings.Values current=AppearanceSettings.read(context);AppearanceSettings.selectColors(context,swatch.start,swatch.gradient?swatch.end:current.gradientEnd(),swatch.gradient?swatch.ratio:current.gradientRatio(),swatch.gradient,swatch.id);}
    static String selected(Context context){return context.getSharedPreferences(AppearanceSettings.STORE,0).getString("selected_swatch","");}
}
