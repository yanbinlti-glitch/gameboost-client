package cn.xiaoduola.gameboost;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import java.util.concurrent.CopyOnWriteArrayList;

/** Independent appearance and brand axes. Every native surface reads this matrix. */
final class ThemePalette {
    static final int TRANSPARENT=0, RGB_MASK=0x00FFFFFF;
    static final int ERROR=0xFFE34D63, WARNING=0xFFC48A26;
    static final int GOLD_SURFACE=0xFF1A150E,GOLD_EDGE=0xFFE5C07B;
    static final int SILVER_SURFACE=0xFF142238,SILVER_EDGE=0xFFA8C7EC;
    static final int GAME_COC=0xFFE5A735,GAME_CR=0xFF4487F5,GAME_BS=0xFF9B6DE4;
    static final String SYSTEM="system",LIGHT="light",DARK="dark";
    static final ThemePalette DEFAULT=new ThemePalette("default","小哆啦默认","蓝绿薄荷",GAME_CR,false);
    static final ThemePalette COC=new ThemePalette("coc","部落冲突","金色圣水",GAME_COC,false);
    static final ThemePalette CR=new ThemePalette("cr","皇室战争","皇家蓝金",GAME_CR,false);
    static final ThemePalette BS=new ThemePalette("bs","荒野乱斗","紫色霓虹",GAME_BS,false);
    static final ThemePalette[] ALL={DEFAULT,COC,CR,BS};
    private static final ThemePalette[] NIGHT={new ThemePalette(DEFAULT,true),new ThemePalette(COC,true),new ThemePalette(CR,true),new ThemePalette(BS,true)};
    final String id,name,subtitle;
    final boolean dark;
    final AppearanceSettings.Values options;
    final int bg,surface,surfaceRaised,inset,accent,secondary,brand,text,muted,line,onAccent;
    final int bgStart,bgEnd,cardStart,cardEnd,wellStart,wellEnd;
    private static volatile ThemePalette active=DEFAULT;
    private static volatile long revision;
    private static String publishedAppearance=SYSTEM;
    interface Listener {void changed();}
    private static final CopyOnWriteArrayList<Listener> listeners=new CopyOnWriteArrayList<>();
    private ThemePalette(ThemePalette p,boolean dark){this(p.id,p.name,p.subtitle,p.brand,dark);}
    private ThemePalette(String id,String name,String subtitle,int brand,boolean dark){this(id,name,subtitle,brand,dark,AppearanceSettings.DEFAULT);}
    private ThemePalette(String id,String name,String subtitle,int source,boolean dark,AppearanceSettings.Values options){
        this.id=id;this.name=options.seed()!=0?"自定义主题":name;this.subtitle=subtitle;this.dark=dark;this.options=options;
        boolean original=options.seed()==0&&"vivid".equals(options.style());
        int seed=options.seed()!=0?options.seed():dark?0xFF3B8BFF:0xFF2B7BFF;
        int canvas=dark?0xFF0D1117:0xFFEEF2F7,card=dark?0xFF171E29:0xFFFFFFFF;
        int raised=dark?0xFF222E40:card,well=dark?0xFF1E2736:0xFFF0F3F8;
        int ink=dark?0xFFF1F5FA:0xFF111827,secondaryInk=dark?0xFF9AA9BD:0xFF6B7280,edge=dark?0xFF29374C:0xFFE5EAF1;
        if((options.seed()!=0||options.gradient())&&!"mono".equals(options.style())){
            int tint=options.gradient()?mix(seed,options.gradientEnd(),1-options.gradientRatio()/100f):seed;
            canvas=mix(dark?canvas:0xFFF2F1EF,tint,dark?.045f:.045f);card=mix(card,tint,dark?.03f:.012f);raised=dark?mix(raised,tint,.04f):card;well=mix(well,tint,dark?.07f:.035f);edge=mix(edge,tint,.07f);
        }
        switch(options.style()){
            case "ambient" -> {
                canvas=mix(canvas,seed,dark?.18f:.14f);card=mix(card,seed,dark?.095f:.045f);
                raised=dark?mix(raised,seed,.14f):card;well=mix(well,seed,dark?.20f:.15f);edge=mix(edge,seed,.18f);
            }
            case "soft" -> {
                float[] hsv=new float[3];Color.colorToHSV(seed,hsv);hsv[1]*=.44f;hsv[2]=dark?.90f:.64f;seed=Color.HSVToColor(hsv);
                canvas=dark?0xFF11151C:0xFFF1F3F6;card=dark?0xFF1B222C:0xFFFFFFFF;
                if(options.seed()!=0||options.gradient()){int tint=options.gradient()?mix(seed,options.gradientEnd(),1-options.gradientRatio()/100f):seed;canvas=mix(canvas,tint,.035f);card=mix(card,tint,.012f);}
                raised=dark?0xFF252D39:card;well=dark?0xFF252D37:0xFFEEF0F3;edge=dark?0xFF343E4D:0xFFE1E5EB;
            }
            case "mono" -> {
                seed=dark?0xFFE0E0E0:0xFF404040;canvas=dark?0xFF101010:0xFFF0F0F0;
                card=dark?0xFF1C1C1C:0xFFFFFFFF;raised=dark?0xFF262626:card;well=dark?0xFF2A2A2A:0xFFE9E9E9;
                ink=dark?0xFFF4F4F4:0xFF171717;secondaryInk=dark?0xFFA8A8A8:0xFF707070;edge=dark?0xFF363636:0xFFDEDEDE;
            }
            default -> {if(dark&&luminance(seed)<.13)seed=mix(seed,0xFFF1F5FA,.38f);}
        }
        bg=canvas;surface=card;surfaceRaised=raised;inset=well;text=ink;muted=secondaryInk;line=edge;
        accent=original?seed:readable(seed,card,4.5);
        int end=original?(dark?0xFF34D399:0xFF22C59B):switch(options.style()){
            case "mono" -> dark?0xFFB8B8B8:0xFF686868;
            case "soft" -> mix(accent,muted,.18f);
            case "ambient" -> mix(accent,seed,.30f);
            default -> mix(accent,dark?0xFF73E0CA:0xFF22C59B,.35f);
        };
        onAccent=original?0xFFFFFFFF:contrast(accent,0xFFFFFFFF)>=contrast(accent,0xFF111111)?0xFFFFFFFF:0xFF111111;
        if(options.gradient()){
            end=options.gradientEnd();
            if("mono".equals(options.style()))end=dark?0xFFB8B8B8:0xFF686868;
            else if("soft".equals(options.style())){float[] hsv=new float[3];Color.colorToHSV(end,hsv);hsv[1]*=.44f;hsv[2]=dark?.90f:.64f;end=Color.HSVToColor(hsv);}
            end=readable(end,onAccent,4.5);
        }
        secondary=options.gradient()?end:original?end:readable(end,onAccent,4.5);brand=original?source:accent;
        if(options.gradient()){
            int first=options.seed()!=0?options.seed():dark?0xFF3B8BFF:0xFF2B7BFF;
            ThemePalette left=new ThemePalette(id,name,subtitle,source,dark,new AppearanceSettings.Values(first,options.style(),options.fixed(),options.fade(),options.font(),options.percent(),false,options.gradientEnd(),options.gradientRatio(),options.keepIcons()));
            ThemePalette right=new ThemePalette(id,name,subtitle,source,dark,new AppearanceSettings.Values(options.gradientEnd(),options.style(),options.fixed(),options.fade(),options.font(),options.percent(),false,options.gradientEnd(),options.gradientRatio(),options.keepIcons()));
            bgStart=left.bg;bgEnd=right.bg;cardStart=left.surface;cardEnd=dark?right.surfaceRaised:right.surface;wellStart=left.inset;wellEnd=right.inset;
        }else{bgStart=bgEnd=bg;cardStart=surface;cardEnd=dark?surfaceRaised:surface;wellStart=wellEnd=inset;}

    }
    int[] primaryColors(){return options.gradient()?GradientColors.ramp(accent,secondary,options.gradientRatio()):new int[]{accent,accent};}
    int[] canvasColors(){return options.gradient()?GradientColors.ramp(bgStart,bgEnd,options.gradientRatio()):new int[]{bg,bg};}
    int[] cardColors(){return options.gradient()?GradientColors.ramp(cardStart,cardEnd,options.gradientRatio()):new int[]{surface,dark?surfaceRaised:surface};}
    int[] wellColors(){return options.gradient()?GradientColors.ramp(wellStart,wellEnd,options.gradientRatio()):new int[]{inset,inset};}
    private ThemePalette(ThemePalette a,ThemePalette b,float t){id=b.id;name=b.name;subtitle=b.subtitle;dark=b.dark;AppearanceSettings.Values v=b.options;options=new AppearanceSettings.Values(v.seed(),v.style(),v.fixed(),v.fade(),v.font(),v.percent(),t<1?a.options.gradient()||v.gradient():v.gradient(),v.gradientEnd(),Math.round(a.options.gradientRatio()*(1-t)+v.gradientRatio()*t),v.keepIcons());
        bg=argb(a.bg,b.bg,t);surface=argb(a.surface,b.surface,t);surfaceRaised=argb(a.surfaceRaised,b.surfaceRaised,t);inset=argb(a.inset,b.inset,t);accent=argb(a.accent,b.accent,t);secondary=argb(a.secondary,b.secondary,t);brand=argb(a.brand,b.brand,t);text=argb(a.text,b.text,t);muted=argb(a.muted,b.muted,t);line=argb(a.line,b.line,t);onAccent=argb(a.onAccent,b.onAccent,t);bgStart=argb(a.bgStart,b.bgStart,t);bgEnd=argb(a.bgEnd,b.bgEnd,t);cardStart=argb(a.cardStart,b.cardStart,t);cardEnd=argb(a.cardEnd,b.cardEnd,t);wellStart=argb(a.wellStart,b.wellStart,t);wellEnd=argb(a.wellEnd,b.wellEnd,t);
    }
    static ThemePalette interpolate(ThemePalette a,ThemePalette b,float t){return new ThemePalette(a,b,t);}
    private static final android.animation.ArgbEvaluator COLOR_EVALUATOR=new android.animation.ArgbEvaluator();
    static int argb(int a,int b,float t){return (Integer)COLOR_EVALUATOR.evaluate(t,a,b);}
    boolean defaultColors(){return options.seed()==0&&"vivid".equals(options.style());}
    private static double contrast(int first,int second){double a=luminance(first),b=luminance(second);return (Math.max(a,b)+.05)/(Math.min(a,b)+.05);}
    private static int readable(int color,int background,double minimum){if(contrast(color,background)>=minimum)return color;int target=luminance(background)>.4?0xFF111111:0xFFF4F4F4;for(int i=1;i<=28;i++){int toned=mix(color,target,i/28f);if(contrast(toned,background)>=minimum)return toned;}return target;}
    static ThemePalette preview(boolean dark,AppearanceSettings.Values options){return new ThemePalette("default","自定义主题","",GAME_CR,dark,options);}
    static ThemePalette current(){return active;}
    static long revision(){return revision;}
    static ThemePalette find(String id){for(ThemePalette p:ALL)if(p.id.equals(id))return p;return DEFAULT;}
    static ThemePalette matrix(String id,boolean dark){int i=0;for(int n=0;n<ALL.length;n++)if(ALL[n].id.equals(id))i=n;return dark?NIGHT[i]:ALL[i];}
    static boolean followsGame(Context c){return c.getSharedPreferences("theme_palette",0).getBoolean("follow_game",false);}
    static String manual(Context c){return c.getSharedPreferences("theme_palette",0).getString("manual","default");}
    static String appearance(Context c){String v=c.getSharedPreferences("theme_palette",0).getString("appearance",SYSTEM);return LIGHT.equals(v)||DARK.equals(v)?v:SYSTEM;}
    static void appearance(Context c,String mode){c.getSharedPreferences("theme_palette",0).edit().putString("appearance",LIGHT.equals(mode)||DARK.equals(mode)?mode:SYSTEM).apply();reload(c);}
    static void initialize(Context c){reload(c);}
    static void select(Context c,String id,boolean follow){c.getSharedPreferences("theme_palette",0).edit().putString("manual",find(id).id).putBoolean("follow_game",follow).apply();reload(c);}
    static final String CHANGED="cn.xiaoduola.gameboost.PALETTE_CHANGED";
    private static boolean storeProcess(Context c){if(android.os.Build.VERSION.SDK_INT>=28){String process=android.app.Application.getProcessName();return process!=null&&process.endsWith(":sc_store");}android.app.ActivityManager manager=c.getSystemService(android.app.ActivityManager.class);if(manager!=null&&manager.getRunningAppProcesses()!=null)for(android.app.ActivityManager.RunningAppProcessInfo p:manager.getRunningAppProcesses())if(p.pid==android.os.Process.myPid())return p.processName.endsWith(":sc_store");return false;}
    static void reload(Context c){
        if(storeProcess(c))try{android.os.Bundle snapshot=c.getContentResolver().call(android.net.Uri.parse("content://"+c.getPackageName()+".theme"),"palette",null,null);if(snapshot!=null){publish(c,configured(snapshot.getString("id"),snapshot.getBoolean("dark"),AppearanceSettings.from(snapshot.getBundle("custom"))),false,snapshot.getString("appearance",SYSTEM));return;}}catch(RuntimeException ignored){}
        android.content.SharedPreferences selected=c.getSharedPreferences("prototype",0);String game=selected.getString("game_id",null);if(game==null)game=GameCatalog.ALL[Math.max(0,Math.min(GameCatalog.ALL.length-1,selected.getInt("game",0)))].id;
        String mode=appearance(c);boolean dark=DARK.equals(mode)||SYSTEM.equals(mode)&&(c.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        publish(c,configured(followsGame(c)?game:manual(c),dark,AppearanceSettings.read(c)),true);
    }
    private static ThemePalette configured(String id,boolean dark,AppearanceSettings.Values options){ThemePalette base=matrix(id,dark);return options.equals(AppearanceSettings.DEFAULT)?base:new ThemePalette(base.id,base.name,base.subtitle,base.brand,dark,options);}
    private static void publish(Context c,ThemePalette next,boolean broadcast){publish(c,next,broadcast,appearance(c));}
    private static void publish(Context c,ThemePalette next,boolean broadcast,String appearance){if((next==active||next.id.equals(active.id)&&next.dark==active.dark&&next.options.equals(active.options))&&appearance.equals(publishedAppearance))return;publishedAppearance=appearance;active=next;revision++;
        for(Listener listener:listeners)listener.changed();
        if(broadcast)c.sendBroadcast(new android.content.Intent(CHANGED).setPackage(c.getPackageName()),c.getPackageName()+".permission.THEME_UPDATE");
    }
    static void listen(Listener l){listeners.addIfAbsent(l);}
    static void remove(Listener l){listeners.remove(l);}
    static int alpha(int color,float alpha){return (Math.round(255*Math.max(0,Math.min(1,alpha)))<<24)|(color&RGB_MASK);}
    static int mix(int a,int b,float fraction){float f=Math.max(0,Math.min(1,fraction));return Color.rgb(Math.round(Color.red(a)*(1-f)+Color.red(b)*f),Math.round(Color.green(a)*(1-f)+Color.green(b)*f),Math.round(Color.blue(a)*(1-f)+Color.blue(b)*f));}
    static double luminance(int color){double r=linear(Color.red(color)/255d),g=linear(Color.green(color)/255d),b=linear(Color.blue(color)/255d);return .2126*r+.7152*g+.0722*b;}
    private static double linear(double v){return v<=.04045?v/12.92:Math.pow((v+.055)/1.055,2.4);}
    private final java.util.concurrent.ConcurrentHashMap<Integer,Integer> tones=new java.util.concurrent.ConcurrentHashMap<>();
    static int tonal(int source){ThemePalette p=active;return p.tones.computeIfAbsent(source,p::resolve);}
    private int resolve(int source){
        int a=Color.alpha(source);if(a==0)return TRANSPARENT;
        float[] hsv=new float[3];Color.colorToHSV(source,hsv);int rgb;
        if((hsv[0]<18||hsv[0]>340)&&hsv[1]>.38f&&hsv[2]>.5f)rgb=ERROR;
        else if(hsv[2]>.83f&&hsv[1]<.18f)rgb=text;
        else if(hsv[1]<.24f)rgb=hsv[2]>.43f?muted:mix(bg,surface,Math.min(1,hsv[2]*2));
        else if(hsv[0]>65&&hsv[0]<190&&hsv[2]>.56f)rgb=secondary;
        else if(hsv[0]>=18&&hsv[0]<=65&&hsv[2]>.55f)rgb=brand;
        else if(hsv[2]>.75f)rgb=mix(accent,text,.30f);
        else rgb=mix(surface,hsv[2]>.4f?accent:bg,hsv[2]>.4f?.10f:.18f);
        return alpha(rgb,a/255f);
    }

    // Centralized artwork and alpha tokens imported from the native view system.
    static final int C_00173B3D=0x00173B3D;
    static final int C_0041B2C1=0x0041B2C1;
    static final int C_0047EAC2=0x0047EAC2;
    static final int C_004EF4CE=0x004EF4CE;
    static final int C_0050E8C1=0x0050E8C1;
    static final int C_0056FFD5=0x0056FFD5;
    static final int C_00FFFFFF=0x00FFFFFF;
    static final int C_0642E3AB=0x0642E3AB;
    static final int C_0850EFC3=0x0850EFC3;
    static final int C_10223D62=0x10223D62;
    static final int C_1050F0C6=0x1050F0C6;
    static final int C_1250EFC3=0x1250EFC3;
    static final int C_12FFFFFF=0x12FFFFFF;
    static final int C_144BE3B0=0x144BE3B0;
    static final int C_163A8170=0x163A8170;
    static final int C_163B929E=0x163B929E;
    static final int C_16A2D8CF=0x16A2D8CF;
    static final int C_2042E3AB=0x2042E3AB;
    static final int C_2052E2BC=0x2052E2BC;
    static final int C_20FFB300=0x20FFB300;
    static final int C_20FFFFFF=0x20FFFFFF;
    static final int C_223A8170=0x223A8170;
    static final int C_2250DCB6=0x2250DCB6;
    static final int C_244BE3B0=0x244BE3B0;
    static final int C_24FF5A5F=0x24FF5A5F;
    static final int C_2547EAC2=0x2547EAC2;
    static final int C_2555FFD2=0x2555FFD2;
    static final int C_2750F0C6=0x2750F0C6;
    static final int C_283A849B=0x283A849B;
    static final int C_2850EFC3=0x2850EFC3;
    static final int C_30000000=0x30000000;
    static final int C_30457FA8=0x30457FA8;
    static final int C_3050E8C1=0x3050E8C1;
    static final int C_3056FFD5=0x3056FFD5;
    static final int C_3350E8C1=0x3350E8C1;
    static final int C_347EA5B9=0x347EA5B9;
    static final int C_353FBEBA=0x353FBEBA;
    static final int C_38429E99=0x38429E99;
    static final int C_384BE3B0=0x384BE3B0;
    static final int C_3A64C4C8=0x3A64C4C8;
    static final int C_3D296681=0x3D296681;
    static final int C_3FB4FFDF=0x3FB4FFDF;
    static final int C_4050E8C1=0x4050E8C1;
    static final int C_4542E3AB=0x4542E3AB;
    static final int C_4554F6CA=0x4554F6CA;
    static final int C_4569CBD1=0x4569CBD1;
    static final int C_4850E8C1=0x4850E8C1;
    static final int C_4FFFFFFF=0x4FFFFFFF;
    static final int C_5041B2C1=0x5041B2C1;
    static final int C_5060CFD1=0x5060CFD1;
    static final int C_554BE3B0=0x554BE3B0;
    static final int C_55FFB300=0x55FFB300;
    static final int C_60435669=0x60435669;
    static final int C_66FF5A5F=0x66FF5A5F;
    static final int C_686F471A=0x686F471A;
    static final int C_698BA3B9=0x698BA3B9;
    static final int C_70429E99=0x70429E99;
    static final int C_7255CAC7=0x7255CAC7;
    static final int C_764EF4CE=0x764EF4CE;
    static final int C_802E668F=0x802E668F;
    static final int C_80D4AF37=0x80D4AF37;
    static final int C_8574DDDE=0x8574DDDE;
    static final int C_880F1720=0x880F1720;
    static final int C_8A000000=0x8A000000;
    static final int C_8CC4D0DB=0x8CC4D0DB;
    static final int C_9276DAC8=0x9276DAC8;
    static final int C_9943F4CB=0x9943F4CB;
    static final int C_99FFF3BF=0x99FFF3BF;
    static final int C_9AF5E5A7=0x9AF5E5A7;
    static final int C_9FBFE9F0=0x9FBFE9F0;
    static final int C_A358CFC9=0xA358CFC9;
    static final int C_AAABFFE9=0xAAABFFE9;
    static final int C_B4DDFFF7=0xB4DDFFF7;
    static final int C_B650F8CB=0xB650F8CB;
    static final int C_B656FFD5=0xB656FFD5;
    static final int C_BA4E657A=0xBA4E657A;
    static final int C_BB70B9D2=0xBB70B9D2;
    static final int C_C657BDAC=0xC657BDAC;
    static final int C_C7CDF6F6=0xC7CDF6F6;
    static final int C_CF42E3AB=0xCF42E3AB;
    static final int C_E60D1B26=0xE60D1B26;
    static final int C_F0F2DE9C=0xF0F2DE9C;
    static final int C_F21D2E41=0xF21D2E41;
    static final int C_FF0D1B26=0xFF0D1B26;
    static final int C_FF101A33=0xFF101A33;
    static final int C_FF101C33=0xFF101C33;
    static final int C_FF12283E=0xFF12283E;
    static final int C_FF13BEA3=0xFF13BEA3;
    static final int C_FF142237=0xFF142237;
    static final int C_FF16423F=0xFF16423F;
    static final int C_FF173C3B=0xFF173C3B;
    static final int C_FF183C43=0xFF183C43;
    static final int C_FF1A3257=0xFF1A3257;
    static final int C_FF1C3B60=0xFF1C3B60;
    static final int C_FF1D3446=0xFF1D3446;
    static final int C_FF1E3441=0xFF1E3441;
    static final int C_FF23445E=0xFF23445E;
    static final int C_FF24566B=0xFF24566B;
    static final int C_FF245A55=0xFF245A55;
    static final int C_FF24D9BC=0xFF24D9BC;
    static final int C_FF263A57=0xFF263A57;
    static final int C_FF28D6B7=0xFF28D6B7;
    static final int C_FF294C70=0xFF294C70;
    static final int C_FF2B465F=0xFF2B465F;
    static final int C_FF304A61=0xFF304A61;
    static final int C_FF30597D=0xFF30597D;
    static final int C_FF334659=0xFF334659;
    static final int C_FF386F65=0xFF386F65;
    static final int C_FF3D7896=0xFF3D7896;
    static final int C_FF43D5B1=0xFF43D5B1;
    static final int C_FF4487F5=0xFF4487F5;
    static final int C_FF459CAA=0xFF459CAA;
    static final int C_FF4BE9BF=0xFF4BE9BF;
    static final int C_FF4F91AF=0xFF4F91AF;
    static final int C_FF50DCB6=0xFF50DCB6;
    static final int C_FF53667A=0xFF53667A;
    static final int C_FF536A80=0xFF536A80;
    static final int C_FF58FFD0=0xFF58FFD0;
    static final int C_FF59EBC6=0xFF59EBC6;
    static final int C_FF60DDCC=0xFF60DDCC;
    static final int C_FF67788A=0xFF67788A;
    static final int C_FF67EDDC=0xFF67EDDC;
    static final int C_FF75E5CB=0xFF75E5CB;
    static final int C_FF8099B3=0xFF8099B3;
    static final int C_FF80FFDF=0xFF80FFDF;
    static final int C_FF81C4CB=0xFF81C4CB;
    static final int C_FF8AA3BC=0xFF8AA3BC;
    static final int C_FF8D9FB9=0xFF8D9FB9;
    static final int C_FF96B5C9=0xFF96B5C9;
    static final int C_FF97A6B5=0xFF97A6B5;
    static final int C_FF97ACBF=0xFF97ACBF;
    static final int C_FF9AACBC=0xFF9AACBC;
    static final int C_FF9B6DE4=0xFF9B6DE4;
    static final int C_FFA8E4DF=0xFFA8E4DF;
    static final int C_FFAAB9C8=0xFFAAB9C8;
    static final int C_FFAFBCC9=0xFFAFBCC9;
    static final int C_FFB68130=0xFFB68130;
    static final int C_FFB8C6D5=0xFFB8C6D5;
    static final int C_FFBCC7D3=0xFFBCC7D3;
    static final int C_FFC0FFE8=0xFFC0FFE8;
    static final int C_FFE2E9F0=0xFFE2E9F0;
    static final int C_FFE4B960=0xFFE4B960;
    static final int C_FFE5A735=0xFFE5A735;
    static final int C_FFEDD184=0xFFEDD184;
    static final int C_FFF17D86=0xFFF17D86;
    static final int C_FFF3F9FE=0xFFF3F9FE;
    static final int C_FFF5C451=0xFFF5C451;
    static final int C_FFFF7A7F=0xFFFF7A7F;
    static final int C_FFFF9292=0xFFFF9292;
    static final int C_FFFFF0AD=0xFFFFF0AD;
    static final int C_FFFFFFFF=0xFFFFFFFF;
}
