package cn.xiaoduola.gameboost;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
/** Soft surfaces share an independent light/dark material matrix. */
final class GlassStyle {
    static final int NORMAL=0,SELECTED=1,VIP_SELECTED=2,GOLD_CARD=3,NOTICE=4,NAV=5,GAME_HEADER=6,NETWORK=7,PROFILE_TILE=8;
    private GlassStyle(){}
    static Drawable background(Context c){return new PaletteGradientDrawable(c,0,PaletteGradientDrawable.CANVAS);}
    static Drawable profileBackground(Context c){return background(c);}
    static Drawable surface(Context c,float radius,int variant){
        ThemePalette p=ThemePalette.current();boolean selected=variant==SELECTED||variant==VIP_SELECTED;
        if(variant==GOLD_CARD)return memberSurface(c,2,radius);
        int border=selected?ThemePalette.alpha(p.accent,p.dark?.5f:.55f):p.dark?ThemePalette.alpha(p.line,.45f):p.defaultColors()?0xFFE3E9F2:p.line;
        PaletteGradientDrawable material=new PaletteGradientDrawable(c,radius,selected?PaletteGradientDrawable.SELECTED:PaletteGradientDrawable.CARD);material.setStroke(Math.max(1,Math.round((selected?1:p.dark?.65f:.75f)*c.getResources().getDisplayMetrics().density)),border);return material;
    }
    static Drawable primary(Context c){ThemePalette p=ThemePalette.current();return gradient(c,100,p.primaryColors(),0,0);}
    static Drawable inset(Context c,float radius){return new PaletteGradientDrawable(c,radius,PaletteGradientDrawable.INSET);}
    static Drawable boostHeader(Context c){return surface(c,26,NORMAL);}
    static Drawable boostRoute(Context c){return new PaletteGradientDrawable(c,16,PaletteGradientDrawable.ROUTE);}
    static Drawable boostMetric(Context c){ThemePalette p=ThemePalette.current();PaletteGradientDrawable material=new PaletteGradientDrawable(c,12,PaletteGradientDrawable.METRIC);material.setStroke(Math.max(1,Math.round((p.dark?.5f:.75f)*c.getResources().getDisplayMetrics().density)),p.defaultColors()?(p.dark?0xFF2A374B:0xFFE5ECF6):p.line);return material;}
    static int[] boostColors(boolean ready){ThemePalette p=ThemePalette.current();if(ready)return new int[]{0xFF16B18D,0xFF38D9B5};return p.primaryColors();}
    static Drawable boostButton(Context c,boolean ready){int[] colors=boostColors(ready);return ThemePalette.current().dark?gradient(c,21,colors,0,0):new SoftSurfaceDrawable(c,21,colors,false);}
    static void softShadow(android.view.View view,float elevation){
        boolean dark=ThemePalette.current().dark;
        view.setElevation(SoftUi.dp(view.getContext(),elevation));
        int ambient=dark?0x122B5B97:0x2E4A6FA5,spot=dark?0x242B5B97:0x423B5998;
        if(!ThemePalette.current().defaultColors()){ambient=ThemePalette.alpha(ThemePalette.current().accent,dark?.07f:.14f);spot=ThemePalette.alpha(ThemePalette.current().accent,dark?.14f:.22f);}
        if(android.os.Build.VERSION.SDK_INT>=28){view.setOutlineAmbientShadowColor(ambient);view.setOutlineSpotShadowColor(spot);}
        if(view.getBackground() instanceof SoftSurfaceDrawable material)material.shadow(elevation,ambient,spot);
    }
    static void buttonShadow(android.view.View view,boolean ready){
        if(ThemePalette.current().dark){softShadow(view,3);if(android.os.Build.VERSION.SDK_INT>=28){view.setOutlineAmbientShadowColor(ready?0x1822C59B:ThemePalette.current().defaultColors()?0x183B8BFF:ThemePalette.alpha(ThemePalette.current().accent,.09f));view.setOutlineSpotShadowColor(ready?0x3534D399:ThemePalette.current().defaultColors()?0x353B8BFF:ThemePalette.alpha(ThemePalette.current().accent,.20f));}return;}
        int spot=ready?0x8810B981:ThemePalette.current().defaultColors()?0x882B7BFF:ThemePalette.alpha(ThemePalette.current().accent,.53f);
        view.setElevation(SoftUi.dp(view.getContext(),10));
        if(android.os.Build.VERSION.SDK_INT>=28){view.setOutlineAmbientShadowColor(0x2E4A6FA5);view.setOutlineSpotShadowColor(spot);}
        if(view.getBackground() instanceof SoftSurfaceDrawable material)material.shadow(10,0x2E4A6FA5,spot);
    }
    static Drawable memberSurface(Context c,int tier,float radius){ThemePalette p=ThemePalette.current();if(tier<1)return surface(c,radius,NORMAL);if(p.dark){int brand=tier==2?0xFFD8B070:0xFF79AFFF;return darkSurface(c,radius,new int[]{ThemePalette.mix(p.surface,brand,.06f),ThemePalette.mix(p.surfaceRaised,brand,.10f)},ThemePalette.alpha(brand,.24f),.65f);}if(tier==2)return gradient(c,radius,new int[]{0xFFFAEBCB,0xFFE9CDA4,0xFFD6B48B},0,0);return gradient(c,radius,new int[]{0xFFEAF1FC,0xFFCDDBEF},0,0);}
    static Drawable memberCard(Context c,int tier){return memberSurface(c,tier,20);}
    static int memberInk(int tier){return tier==2?(ThemePalette.current().dark?0xFFF3D395:0xFF805324):tier==1?(ThemePalette.current().dark?0xFFBCD6FA:0xFF32517E):ThemePalette.current().text;}
    static Drawable pill(Context c,int color){int base=ThemePalette.mix(ThemePalette.current().surface,color,ThemePalette.current().dark?.20f:.11f);return gradient(c,100,new int[]{base,base},0,0);}
    static Drawable gradient(Context c,float radius,int[] colors,int border,float stroke){
        ThemePalette p=ThemePalette.current();boolean neutral=p.dark;for(int color:colors)neutral&=color==p.surface||color==p.surfaceRaised||color==0xFF1C2432||color==0xFFFFFFFF;
        if(neutral){PaletteGradientDrawable material=new PaletteGradientDrawable(c,radius,PaletteGradientDrawable.CARD);material.setStroke(Math.max(1,Math.round((stroke==0?.65f:stroke)*c.getResources().getDisplayMetrics().density)),border==0?ThemePalette.alpha(p.line,.45f):border);return material;}
        boolean white=!p.dark;for(int color:colors)white&=color==p.surface;
        GradientDrawable d=white?new PaletteGradientDrawable(c,radius,PaletteGradientDrawable.CARD):new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,colors);
        float density=c.getResources().getDisplayMetrics().density;d.setCornerRadius(radius*density);
        if(white){border=p.defaultColors()?0xFFE3E9F2:p.line;stroke=.75f;}
        if(stroke>0)d.setStroke(Math.max(1,Math.round(stroke*density)),border);return d;
    }
    private static GradientDrawable darkSurface(Context c,float radius,int[] colors,int border,float stroke){
        SoftSurfaceDrawable material=new SoftSurfaceDrawable(c,radius,colors,false);material.setOrientation(GradientDrawable.Orientation.TL_BR);
        if(stroke>0)material.setStroke(Math.max(1,Math.round(stroke*c.getResources().getDisplayMetrics().density)),border);return material;
    }
    /** Only in-app artwork follows appearance; the installed launcher icon stays unchanged. */
    static Drawable brandIcon(Context c){
        ThemePalette p=ThemePalette.current();if(!p.dark)return c.getDrawable(R.mipmap.ic_launcher_home).mutate();
        GradientDrawable base=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{p.surface,p.surfaceRaised});
        return new android.graphics.drawable.AdaptiveIconDrawable(base,c.getDrawable(R.drawable.ic_launcher_home_foreground).mutate());
    }
}
