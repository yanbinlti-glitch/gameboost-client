package cn.xiaoduola.gameboost;

import android.content.Context;

/** Keeps neutral material identity and shadow while its weighted color ramp changes. */
final class PaletteGradientDrawable extends SoftSurfaceDrawable {
    static final int CANVAS=0,CARD=1,INSET=2,SELECTED=3,ROUTE=4,METRIC=5;
    private final int role;
    PaletteGradientDrawable(Context context,float radius,int role){
        super(context,radius,colors(ThemePalette.current(),role),!ThemePalette.current().dark&&role==CARD);this.role=role;
        if(role!=CARD&&!(role==SELECTED&&ThemePalette.current().dark))shadow(0,0,0);
        if(ThemePalette.current().dark&&!ThemePalette.current().options.gradient()&&(role==CARD||role==SELECTED))setOrientation(Orientation.TL_BR);
    }
    int[] colors(ThemePalette p){return colors(p,role);}
    private static int[] colors(ThemePalette p,int role){
        if(role==CANVAS)return p.canvasColors();
        if(role==CARD)return p.cardColors();
        if(role==INSET)return p.wellColors();
        if(role==METRIC){if(p.defaultColors()&&!p.options.gradient()){int color=p.dark?0xFF1E2736:0xFFF1F5FA;return new int[]{color,color};}return p.wellColors();}
        if(role==ROUTE&&!p.options.gradient()){int color=p.defaultColors()?(p.dark?0xFF222E40:0xFFEBF3FF):ThemePalette.mix(p.surface,p.accent,"ambient".equals(p.options.style())?.16f:.10f);return new int[]{color,color};}
        int[] colors=p.cardColors(),primary=p.primaryColors();for(int i=0;i<colors.length;i++){float position=i/(float)Math.max(1,colors.length-1);float amount=role==SELECTED?(p.dark?.12f+.02f*position:.07f):"ambient".equals(p.options.style())?.16f:.10f;colors[i]=ThemePalette.mix(colors[i],GradientColors.sample(primary,position),amount);}return colors;
    }
}
