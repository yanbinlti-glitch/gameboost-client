package cn.xiaoduola.gameboost;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.WeakHashMap;

/** Also theme platform-owned checkboxes, switches, cursors and progress indicators. */
final class PaletteWidgets {
    private final WeakHashMap<View,Boolean> applied=new WeakHashMap<>();
    void apply(View view){
        if(view instanceof android.webkit.WebView)return;
        if(view instanceof ViewGroup group){boolean viewport="popup_notes_viewport".equals(view.getTag())||"popup_dialog_viewport".equals(view.getTag());group.setClipChildren(viewport);group.setClipToPadding(viewport);}
        if(view.getBackground() instanceof SoftSurfaceDrawable material&&!material.explicitlyStyled){if(material.whiteCard)GlassStyle.softShadow(view,6);else if(material.darkCard)GlassStyle.softShadow(view,3);}
        if(!applied.containsKey(view)){
            applied.put(view,true);ThemePalette p=ThemePalette.current();
            if(view instanceof TextView text)UiTypography.apply(text);
            ColorStateList states=new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{p.accent,p.muted});
            if(view instanceof Switch control){control.setThumbTintList(states);control.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{ThemePalette.alpha(p.accent,.35f),p.line}));}
            else if(view instanceof CompoundButton control)control.setButtonTintList(states);
            if(view instanceof ProgressBar progress&&!"popup_download_progress".equals(progress.getTag())&&!"membership_growth_progress".equals(progress.getTag())&&!String.valueOf(progress.getTag()).startsWith("color_slider_")){progress.setProgressTintList(ColorStateList.valueOf(p.accent));progress.setIndeterminateTintList(ColorStateList.valueOf(p.accent));progress.setProgressBackgroundTintList(ColorStateList.valueOf(p.line));}
            if(view instanceof EditText input){input.setHighlightColor(ThemePalette.alpha(p.accent,.28f));if(android.os.Build.VERSION.SDK_INT>=29){GradientDrawable cursor=new GradientDrawable();cursor.setColor(p.accent);cursor.setSize(Math.max(1,Math.round(2*view.getResources().getDisplayMetrics().density)),Math.round(input.getTextSize()*1.2f));input.setTextCursorDrawable(cursor);}}
        }
        if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)apply(group.getChildAt(i));
    }
}
