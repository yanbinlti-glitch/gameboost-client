package cn.xiaoduola.gameboost;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

/** Local presentation preferences only. No account or connection state. */
final class AppearanceSettings {
    static final String STORE="theme_custom";
    record Values(int seed,String style,boolean fixed,boolean fade,String font,int percent,boolean gradient,int gradientEnd,int gradientRatio,boolean keepIcons){
        Values(int seed,String style,boolean fixed,boolean fade,String font,int percent,boolean gradient,int gradientEnd,int gradientRatio){this(seed,style,fixed,fade,font,percent,gradient,gradientEnd,gradientRatio,false);}
        Values(int seed,String style,boolean fixed,boolean fade,String font,int percent,boolean gradient,int gradientEnd){this(seed,style,fixed,fade,font,percent,gradient,gradientEnd,50);}
        Values(int seed,String style,boolean fixed,boolean fade,String font,int percent){this(seed,style,fixed,fade,font,percent,false,0xFF22C59B);}
        Bundle bundle(){Bundle b=new Bundle();b.putInt("seed",seed);b.putString("style",style);b.putBoolean("fixed",fixed);b.putBoolean("fade",fade);b.putString("font",font);b.putInt("percent",percent);b.putBoolean("gradient",gradient);b.putInt("gradient_end",gradientEnd);b.putInt("gradient_ratio",gradientRatio);b.putBoolean("keep_icons",keepIcons);return b;}
    }
    static final Values DEFAULT=new Values(0,"vivid",false,false,"default",0);
    static Values read(Context c){SharedPreferences p=c.getSharedPreferences(STORE,0);if(p.contains("black")||p.contains("glass"))p.edit().remove("black").remove("glass").apply();return sanitize(new Values(p.getInt("seed",0),p.getString("style","vivid"),p.getBoolean("fixed",false),p.getBoolean("fade",false),p.getString("font","default"),p.getInt("percent",0),p.getBoolean("gradient",false),p.getInt("gradient_end",0xFF22C59B),p.getInt("gradient_ratio",50),p.getBoolean("keep_icons",false)));}
    static Values from(Bundle b){if(b==null)return DEFAULT;return sanitize(new Values(b.getInt("seed"),b.getString("style","vivid"),b.getBoolean("fixed"),b.getBoolean("fade"),b.getString("font","default"),b.getInt("percent"),b.getBoolean("gradient",false),b.getInt("gradient_end",0xFF22C59B),b.getInt("gradient_ratio",50),b.getBoolean("keep_icons",false)));}
    private static Values sanitize(Values v){String style=java.util.Arrays.asList("vivid","ambient","soft","mono").contains(v.style)?v.style:"vivid";return new Values(v.seed==0?0:0xFF000000|(v.seed&0xFFFFFF),style,v.fixed,v.fade,v.font==null?"default":v.font,v.percent==0?0:Math.max(80,Math.min(150,v.percent)),v.gradient,0xFF000000|(v.gradientEnd&0xFFFFFF),Math.max(0,Math.min(100,v.gradientRatio)),v.keepIcons);}
    static void put(Context c,String key,Object value){SharedPreferences.Editor edit=c.getSharedPreferences(STORE,0).edit();if(value instanceof Integer n)edit.putInt(key,n);else if(value instanceof Boolean b)edit.putBoolean(key,b);else if(value instanceof String s)edit.putString(key,s);else throw new IllegalArgumentException("Unsupported appearance value");edit.apply();if("seed".equals(key))c.getSharedPreferences("theme_palette",0).edit().putBoolean("follow_game",false).apply();ThemePalette.reload(c);}
    static void reset(Context c){c.getSharedPreferences(STORE,0).edit().clear().apply();c.getSharedPreferences("theme_palette",0).edit().putString("appearance",ThemePalette.SYSTEM).putString("manual","default").putBoolean("follow_game",false).apply();ThemePalette.reload(c);}
    static java.util.List<Integer> colors(Context c){java.util.ArrayList<Integer> colors=new java.util.ArrayList<>();for(ThemeSwatches.Swatch item:ThemeSwatches.read(c))if(!item.gradient()&&!colors.contains(item.start())){colors.add(item.start());if(colors.size()==8)break;}return colors;}
    static void rememberColor(Context c,int color){ThemeSwatches.save(c,null,color,color,50,false);}
    static void selectColors(Context c,int start,int end,int ratio,boolean gradient,String preset){c.getSharedPreferences(STORE,0).edit().putInt("seed",0xFF000000|(start&0xFFFFFF)).putInt("gradient_end",0xFF000000|(end&0xFFFFFF)).putInt("gradient_ratio",Math.max(0,Math.min(100,ratio))).putBoolean("gradient",gradient).putString("selected_swatch",preset==null?"":preset).apply();c.getSharedPreferences("theme_palette",0).edit().putBoolean("follow_game",false).apply();ThemePalette.reload(c);}
    private AppearanceSettings(){}
}
