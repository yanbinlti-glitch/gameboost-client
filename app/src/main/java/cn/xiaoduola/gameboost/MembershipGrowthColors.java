package cn.xiaoduola.gameboost;

import android.graphics.Color;

/** Large growth text and meter use the badge palette, adapted to appearance. */
final class MembershipGrowthColors {
    static int resolve(ThemePalette palette,int level){
        if(level<1||level>6)return palette.muted;
        int color=MemberCenterArtwork.levelColor(level);
        if(!palette.options.keepIcons()){
            String style=palette.options.style();
            if("mono".equals(style))color=ThemePalette.mix(palette.muted,palette.text,(level-1)/5f*.72f);
            else{
                if(!palette.defaultColors()||palette.options.gradient()){
                    int theme=GradientColors.sample(palette.primaryColors(),.5f);
                    float amount="ambient".equals(style)?.24f:.16f;
                    color=ThemePalette.mix(color,theme,level==1?amount*.5f:amount);
                }
                if("soft".equals(style)){float[] hsv=new float[3];Color.colorToHSV(color,hsv);hsv[1]*=.55f;color=Color.HSVToColor(hsv);}
            }
        }
        // Keep the same hue family while making large text and meter visible on both card endpoints.
        for(int step=0;step<=32;step++){
            int candidate=ThemePalette.mix(color,palette.text,step/32f);
            if(contrast(candidate,palette.cardStart)>=3&&contrast(candidate,palette.cardEnd)>=3)return candidate;
        }
        return palette.text;
    }
    private static double contrast(int first,int second){double a=ThemePalette.luminance(first),b=ThemePalette.luminance(second);return (Math.max(a,b)+.05)/(Math.min(a,b)+.05);}
    private MembershipGrowthColors(){}
}
