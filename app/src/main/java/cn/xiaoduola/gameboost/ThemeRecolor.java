package cn.xiaoduola.gameboost;

import android.animation.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.*;

/** Mutates existing color properties; never screenshots, replaces or fades a card/shadow. */
final class ThemeRecolor {
    private interface Frame {void apply(float t);}
    private interface Binding {Frame target(ThemePalette next);}
    private final ArrayList<Binding> bindings=new ArrayList<>();
    private final ArrayList<Frame> frames=new ArrayList<>();
    private final ArrayList<FrostedPageLayout> frostedPages=new ArrayList<>();
    private final View root;
    private final ThemePalette base;
    private ThemePalette displayed,start,end;
    private ValueAnimator animator;
    private final java.util.function.Consumer<ThemePalette> presented;
    private final View.OnAttachStateChangeListener attachment=new View.OnAttachStateChangeListener(){@Override public void onViewAttachedToWindow(View view){}@Override public void onViewDetachedFromWindow(View view){stop();}};
    ThemeRecolor(View root,ThemePalette base){this(root,base,p->{});}
    ThemeRecolor(View root,ThemePalette base,java.util.function.Consumer<ThemePalette> presented){this.presented=presented;this.root=root;this.base=base;displayed=base;walk(root);root.addOnAttachStateChangeListener(attachment);}
    private ToIntFunction<ThemePalette> token(int value,boolean text){
        int rgb=value&0xFFFFFF,alpha=Color.alpha(value);
        int[] colors=text?new int[]{base.text,base.muted,base.accent,base.onAccent,base.secondary,base.line}:new int[]{base.surface,base.surfaceRaised,base.inset,base.bg,base.accent,base.secondary,base.line};
        for(int i=0;i<colors.length;i++)if(rgb==(colors[i]&0xFFFFFF)){
            final int index=i;
            return p->{int[] target=text?new int[]{p.text,p.muted,p.accent,p.onAccent,p.secondary,p.line}:new int[]{p.surface,p.surfaceRaised,p.inset,p.bg,p.accent,p.secondary,p.line};return ThemePalette.alpha(target[index],alpha/255f);};
        }
        return p->value;
    }
    private void color(IntSupplier read,IntConsumer write,ToIntFunction<ThemePalette> target){bindings.add(p->{int from=read.getAsInt(),to=target.applyAsInt(p);return from==to?t->{}:t->write.accept(ThemePalette.argb(from,to,t));});}
    private void walk(View view){
        if(view instanceof FrostedPageLayout page)frostedPages.add(page);
        if(view.getBackground() instanceof GradientDrawable d){
            int[] initial=d.getColors();if(initial==null&&d.getColor()!=null)initial=new int[]{d.getColor().getDefaultColor()};
            if(initial!=null){
                @SuppressWarnings("unchecked") ToIntFunction<ThemePalette>[] roles=new ToIntFunction[initial.length];for(int i=0;i<initial.length;i++)roles[i]=token(initial[i],false);
                bindings.add(p->{int[] source=d.getColors();if(source==null)source=new int[]{d.getColor().getDefaultColor()};final int[] from=source.clone();int[] to=new int[roles.length];for(int i=0;i<to.length;i++)to[i]=roles[i].applyAsInt(p);
                    if(d instanceof PaletteGradientDrawable material)to=material.colors(p);
                    if("theme_gradient_preview".equals(view.getTag())||String.valueOf(view.getTag()).startsWith("segment_")&&view.isSelected())to=p.primaryColors();final int[] target=to;if(Arrays.equals(from,target))return t->{};final int[] frame=new int[Math.max(from.length,target.length)];
                    return t->{for(int i=0;i<frame.length;i++)frame[i]=ThemePalette.argb(GradientColors.sample(from,i/(float)Math.max(1,frame.length-1)),GradientColors.sample(target,i/(float)Math.max(1,frame.length-1)),t);if(frame.length==1)d.setColor(frame[0]);else d.setColors(frame);};});
            }
            if(d instanceof SoftSurfaceDrawable material){
                bindings.add(p->{int from=android.os.Build.VERSION.SDK_INT>=28?view.getOutlineAmbientShadowColor():displayed.dark?0x122B5B97:0x2E4A6FA5,spot=android.os.Build.VERSION.SDK_INT>=28?view.getOutlineSpotShadowColor():displayed.dark?0x242B5B97:0x423B5998;int to=p.dark?0x122B5B97:0x2E4A6FA5,targetSpot=p.dark?0x242B5B97:0x423B5998;if(!p.defaultColors()){to=ThemePalette.alpha(p.accent,p.dark?.07f:.14f);targetSpot=ThemePalette.alpha(p.accent,p.dark?.14f:.22f);}int a=to,b=targetSpot,oldLine=material.edgeColor(),width=material.edgeWidth(),line=p.dark?ThemePalette.alpha(p.line,.45f):p.defaultColors()?0xFFE3E9F2:p.line;float elevation=view.getElevation()/view.getResources().getDisplayMetrics().density;return t->{int ambient=ThemePalette.argb(from,a,t),shadow=ThemePalette.argb(spot,b,t);if(android.os.Build.VERSION.SDK_INT>=28){view.setOutlineAmbientShadowColor(ambient);view.setOutlineSpotShadowColor(shadow);}material.shadow(elevation,ambient,shadow);if(width>0)d.setStroke(width,ThemePalette.argb(oldLine,line,t));};});
            }
        }
        if(view.getBackground() instanceof ColorDrawable d)color(d::getColor,d::setColor,token(d.getColor(),false));
        if("theme_swatches".equals(view.getTag()))return;
        if(view instanceof TextView word){ToIntFunction<ThemePalette> role=token(word.getCurrentTextColor(),true);color(word::getCurrentTextColor,word::setTextColor,role);}
        if(view instanceof IconView icon)color(icon::color,icon::setColor,token(icon.color(),true));
        if(view instanceof Switch control){bindings.add(p->{int from=displayed.accent,to=p.accent,muted=displayed.muted;return t->{int accent=ThemePalette.argb(from,to,t);control.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{accent,ThemePalette.argb(muted,p.muted,t)}));control.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{ThemePalette.alpha(accent,.35f),p.line}));};});}
        if(view instanceof ThemePreviewView preview)bindings.add(p->{preview.beginRecolor(p.options);return preview::recolor;});
        if(view instanceof ColorSeekBar)bindings.add(p->t->view.invalidate());
        if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)walk(group.getChildAt(i));
    }
    void to(ThemePalette next){
        stop();start=displayed;end=next;frames.clear();for(Binding binding:bindings)frames.add(binding.target(next));
        if(!UiMotion.enabled()||!root.isAttachedToWindow()){apply(1);return;}
        ValueAnimator value=ValueAnimator.ofFloat(0,1);animator=value;value.setDuration(280);value.setInterpolator(new android.view.animation.PathInterpolator(.2f,0,.2f,1));value.addUpdateListener(a->{if(!UiMotion.enabled()){apply(1);stop();}else apply((float)a.getAnimatedValue());});value.addListener(new AnimatorListenerAdapter(){@Override public void onAnimationEnd(Animator a){if(animator==a)animator=null;}});value.start();
    }
    private void apply(float t){for(Frame frame:frames)frame.apply(t);displayed=ThemePalette.interpolate(start,end,t);for(FrostedPageLayout page:frostedPages)page.presentPalette(displayed);presented.accept(displayed);root.invalidate();}
    private void stop(){ValueAnimator old=animator;animator=null;if(old!=null){old.removeAllListeners();old.removeAllUpdateListeners();old.cancel();}}
    void clear(){root.removeOnAttachStateChangeListener(attachment);stop();frames.clear();bindings.clear();frostedPages.clear();}
}
