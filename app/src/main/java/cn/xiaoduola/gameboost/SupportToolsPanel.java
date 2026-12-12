package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;

/** More tools share the emoji tray's height, timing and reduced-motion behavior. */
@android.annotation.SuppressLint("ViewConstructor") // Programmatic tool grid requires its action callbacks.
final class SupportToolsPanel extends LinearLayout {
    private final LinearLayout grid;private final Runnable photo,camera,file,diagnostic;private int columns;private boolean open;private float reveal;private ValueAnimator motion;
    SupportToolsPanel(Context c,Runnable photo,Runnable camera,Runnable file,Runnable diagnostic){super(c);this.photo=photo;this.camera=camera;this.file=file;this.diagnostic=diagnostic;setTag("support_tools_panel");setOrientation(VERTICAL);setBackgroundColor(ThemePalette.current().surface);setVisibility(GONE);setClipChildren(true);
        View line=new View(c);line.setBackgroundColor(ThemePalette.current().line);addView(line,new LayoutParams(-1,dp(1)));
        ScrollView scroll=new ScrollView(c);scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(false);scroll.setTag("support_tools_scroll");grid=new LinearLayout(c);grid.setOrientation(VERTICAL);grid.setPadding(dp(14),dp(14),dp(14),dp(14));scroll.addView(grid,new ScrollView.LayoutParams(-1,-2));addView(scroll,new LayoutParams(-1,0,1));rebuild(4);
    }
    private int dp(float value){return SoftUi.dp(getContext(),value);}
    boolean isOpen(){return open;}
    void setOpen(boolean value,boolean animate){open=value;stopMotion();if(value)setVisibility(VISIBLE);float target=value?1:0;
        if(!animate||!UiMotion.enabled()){reveal=target;setVisibility(value?VISIBLE:GONE);requestLayout();return;}
        motion=ValueAnimator.ofFloat(reveal,target);motion.setDuration(200);motion.setInterpolator(new DecelerateInterpolator());motion.addUpdateListener(a->{reveal=(float)a.getAnimatedValue();if(!open&&reveal==0)setVisibility(GONE);requestLayout();});motion.start();
    }
    void stopMotion(){if(motion!=null){motion.cancel();motion=null;}}
    @Override protected void onDetachedFromWindow(){stopMotion();super.onDetachedFromWindow();}
    @Override protected void onMeasure(int widthSpec,int heightSpec){int minimum=getResources().getConfiguration().fontScale>1.3f?120:76;int next=Math.max(1,Math.min(4,(MeasureSpec.getSize(widthSpec)-dp(28))/dp(minimum)));if(next!=columns)rebuild(next);
        int page=getRootView().getHeight();if(page<=0)page=getResources().getDisplayMetrics().heightPixels;int target=Math.min(dp(260),Math.round(page*.4f));if(MeasureSpec.getMode(heightSpec)!=MeasureSpec.UNSPECIFIED)target=Math.min(target,MeasureSpec.getSize(heightSpec)/2);super.onMeasure(widthSpec,MeasureSpec.makeMeasureSpec(Math.round(target*reveal),MeasureSpec.EXACTLY));
    }
    private void rebuild(int count){columns=count;grid.removeAllViews();String[] titles={"照片","拍摄","文件","发送诊断"},tags={"support_photo","support_camera","support_attach","support_diagnostic"};int[] icons={SupportComposerIcon.PHOTO,SupportComposerIcon.CAMERA,SupportComposerIcon.FILE,SupportComposerIcon.DIAGNOSTIC};Runnable[] actions={photo,camera,file,diagnostic};
        for(int start=0;start<4;start+=count){LinearLayout row=new LinearLayout(getContext());row.setGravity(Gravity.TOP);for(int col=0;col<count;col++){int index=start+col;if(index>=4){row.addView(new View(getContext()),new LayoutParams(0,dp(104),1));continue;}
            LinearLayout cell=new LinearLayout(getContext());cell.setTag(tags[index]);cell.setOrientation(VERTICAL);cell.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);cell.setPadding(dp(4),dp(10),dp(4),dp(12));cell.setMinimumHeight(dp(104));cell.setContentDescription(titles[index]);cell.setFocusable(true);cell.setOnClickListener(v->actions[index].run());UiMotion.bindPress(cell);
            android.widget.FrameLayout icon=new android.widget.FrameLayout(getContext());icon.setBackground(GlassStyle.surface(getContext(),18,GlassStyle.NORMAL));GlassStyle.softShadow(icon,2);android.widget.FrameLayout.LayoutParams mark=new android.widget.FrameLayout.LayoutParams(dp(32),dp(32),Gravity.CENTER);icon.addView(new SupportComposerIcon(getContext(),icons[index]),mark);cell.addView(icon,new LayoutParams(dp(58),dp(58)));
            TextView title=new TextView(getContext());title.setText(titles[index]);title.setTextSize(13);title.setTextColor(ThemePalette.current().muted);title.setIncludeFontPadding(false);title.setGravity(Gravity.CENTER);title.setPadding(0,dp(9),0,0);title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);cell.addView(title,new LayoutParams(-1,-2));row.addView(cell,new LayoutParams(0,-2,1));}
            grid.addView(row,new LayoutParams(-1,-2));
        }
    }
}
