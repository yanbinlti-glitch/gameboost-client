package cn.xiaoduola.gameboost;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.widget.TextView;
import java.util.*;

/** Font selection is presentation-only; numeric readouts retain their monospace alignment. */
final class UiTypography {
    record Face(String id,String name,Typeface type){}
    private static final Face DEFAULT_FACE=new Face("default","默认",Typeface.DEFAULT);
    private static volatile List<Face> faces;
    static List<Face> faces(){
        if(faces!=null)return faces;
        synchronized(UiTypography.class){if(faces!=null)return faces;ArrayList<Face> result=new ArrayList<>();
            result.add(DEFAULT_FACE);
            for(String family:new String[]{"sans-serif","sans-serif-condensed","serif","monospace","casual","cursive","sans-serif-smallcaps"})result.add(new Face(family,family,Typeface.create(family,Typeface.NORMAL)));
            if(android.os.Build.VERSION.SDK_INT>=29){
                TreeMap<String,Face> system=new TreeMap<>();
                for(android.graphics.fonts.Font font:android.graphics.fonts.SystemFonts.getAvailableFonts()){
                    java.io.File file=font.getFile();if(file==null)continue;String name=file.getName().replaceFirst("\\.(ttf|otf|ttc)$","");
                    // Include readable text families once; don't present hundreds of script/weight duplicates.
                    if(name.contains("Emoji")||name.contains("Symbols")||name.contains("Dingbats"))continue;
                    String family=name.replaceFirst("[-_](Regular|Medium|Bold|Italic|Light|Thin|Black|SemiBold|BoldItalic).*","");
                    if(system.containsKey(family))continue;
                    try{system.put(family,new Face(file.getPath()+"#"+font.getTtcIndex(),family,null));}catch(RuntimeException ignored){}
                }
                result.addAll(system.values());
            }
            faces=Collections.unmodifiableList(result);return faces;
        }
    }
    private static final java.util.concurrent.ConcurrentHashMap<String,Typeface> loaded=new java.util.concurrent.ConcurrentHashMap<>();
    static Face face(String id){if("default".equals(id))return DEFAULT_FACE;for(Face f:faces())if(f.id.equals(id))return f;return faces().get(0);}
    static Typeface type(Face f){if(f.type!=null)return f.type;return loaded.computeIfAbsent(f.id,id->{try{int at=id.lastIndexOf('#');return new Typeface.Builder(new java.io.File(id.substring(0,at))).setTtcIndex(Integer.parseInt(id.substring(at+1))).build();}catch(RuntimeException unavailable){return Typeface.DEFAULT;}});}
    static Context wrap(Context base){int percent=ThemePalette.current().options.percent();if(percent==0)return base;Configuration config=new Configuration(base.getResources().getConfiguration());config.fontScale=percent/100f;return base.createConfigurationContext(config);}
    private record Original(Typeface type,float pixels,float scale){}
    private static final WeakHashMap<TextView,Original> originals=new WeakHashMap<>();
    static void apply(TextView text){
        AppearanceSettings.Values options=ThemePalette.current().options;
        if("typeface_preview".equals(text.getTag()))return;
        if("default".equals(options.font())&&options.percent()==0&&!originals.containsKey(text))return;
        Original base=originals.computeIfAbsent(text,t->new Original(t.getTypeface(),t.getTextSize(),t.getResources().getConfiguration().fontScale));
        float scale=options.percent()==0?text.getContext().getApplicationContext().getResources().getConfiguration().fontScale:options.percent()/100f;
        if(Math.abs(scale-base.scale)>.001f)text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,base.pixels*scale/Math.max(.1f,base.scale));
        else if(Math.abs(text.getTextSize()-base.pixels)>.01f)text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,base.pixels);
        Typeface old=base.type;boolean numeric=old!=null&&(old.equals(Typeface.MONOSPACE)||old.equals(Typeface.create("monospace",old.getStyle())));
        if(!numeric)text.setTypeface("default".equals(options.font())?base.type:type(face(options.font())),text.getTypeface()==null?Typeface.NORMAL:text.getTypeface().getStyle());
    }
    private UiTypography(){}
}
