package cn.xiaoduola.gameboost;

/** A shared weighted ramp for drawables, previews and sliders, including Android 8. */
final class GradientColors {
    private GradientColors(){}
    static int[] ramp(int start,int end,int percent){
        int ratio=Math.max(0,Math.min(100,percent));
        if(ratio==0)return new int[]{end,end};
        if(ratio==100)return new int[]{start,start};
        if(ratio==50)return new int[]{start,end};
        int[] colors=new int[17];float middle=ratio/100f;
        for(int i=0;i<colors.length;i++){float x=i/(float)(colors.length-1);float amount=x<=middle?x/(2*middle):.5f+(x-middle)/(2*(1-middle));colors[i]=ThemePalette.mix(start,end,amount);}
        return colors;
    }
    static int sample(int[] colors,float position){float at=Math.max(0,Math.min(1,position))*(colors.length-1);int left=(int)at;return ThemePalette.mix(colors[left],colors[Math.min(left+1,colors.length-1)],at-left);}
}
