package cn.xiaoduola.gameboost;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

/** Store-only connection and access notices, using the shared floating-card material. */
final class ScStoreDialog extends MotionDialog {
    enum Mark { NONE, CHECKING, SUCCESS, FAILURE }
    record Action(String label, Runnable run) { }
    private final ScStorePage.Destination destination;
    ScStoreDialog(Activity host){this(host,ScStorePage.Destination.OFFICIAL);}
    ScStoreDialog(Activity host,ScStorePage.Destination destination){super(host);this.destination=destination;requestWindowFeature(Window.FEATURE_NO_TITLE);setCancelable(false);setCanceledOnTouchOutside(false);}

    void display(Mark mark,String title,String message,Action... actions){
        ThemePalette p=ThemePalette.current();
        LinearLayout column=new LinearLayout(getContext());column.setOrientation(LinearLayout.VERTICAL);column.setGravity(Gravity.CENTER_HORIZONTAL);column.setPadding(dp(22),dp(24),dp(22),dp(22));column.setTag("sc_store_notice");
        if(mark!=Mark.NONE){
            FrameLayout badge=new FrameLayout(getContext());badge.setBackground(GlassStyle.pill(getContext(),mark==Mark.FAILURE?p.secondary:p.accent));
            if(mark==Mark.CHECKING&&UiMotion.enabled()){
                ProgressBar progress=new ProgressBar(getContext());progress.setIndeterminateTintList(ColorStateList.valueOf(p.accent));badge.addView(progress,new FrameLayout.LayoutParams(dp(30),dp(30),Gravity.CENTER));
            }else if(mark==Mark.SUCCESS){
                FrameLayout center=new FrameLayout(getContext());center.setBackground(GlassStyle.primary(getContext()));center.addView(new IconView(getContext(),"check",p.onAccent),new FrameLayout.LayoutParams(dp(28),dp(28),Gravity.CENTER));badge.addView(center,new FrameLayout.LayoutParams(dp(46),dp(46),Gravity.CENTER));
            }else{
                badge.addView(text(mark==Mark.CHECKING?"…":"!",28,mark==Mark.FAILURE?p.secondary:p.accent,true),new FrameLayout.LayoutParams(-1,-1));
            }
            badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(dp(64),dp(64));size.bottomMargin=dp(16);column.addView(badge,size);
        }
        column.addView(text(title,20,p.text,true),new LinearLayout.LayoutParams(-1,-2));
        if(message!=null){
            TextView body=text(message,15,p.muted,false);LinearLayout.LayoutParams position=new LinearLayout.LayoutParams(-1,-2);position.topMargin=dp(14);
            if(mark==Mark.SUCCESS){body.setBackground(GlassStyle.inset(getContext(),16));body.setPadding(dp(12),dp(11),dp(12),dp(11));body.setTag("sc_store_connected_route");}
            column.addView(body,position);
        }
        if(mark==Mark.SUCCESS){TextView caption=text("正在进入 "+destination.name+"…",13,p.muted,false);LinearLayout.LayoutParams position=new LinearLayout.LayoutParams(-1,-2);position.topMargin=dp(14);column.addView(caption,position);}
        if(actions.length>0){
            LinearLayout buttons=new LinearLayout(getContext());buttons.setGravity(Gravity.CENTER_VERTICAL);
            boolean stacked=actions.length>2||getContext().getResources().getConfiguration().fontScale>1.3f;buttons.setOrientation(stacked?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
            for(int i=0;i<actions.length;i++){
                Action action=actions[i];boolean primary=i==actions.length-1;TextView button=text(action.label(),16,primary?p.onAccent:p.text,true);button.setMinHeight(dp(48));button.setPadding(dp(12),dp(10),dp(12),dp(10));button.setBackground(primary?GlassStyle.primary(getContext()):GlassStyle.inset(getContext(),24));button.setFocusable(true);button.setOnClickListener(v->action.run().run());UiMotion.bindPress(button);
                LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(stacked?-1:0,-2,stacked?0:1);if(i>0){if(stacked)size.topMargin=dp(10);else size.setMarginStart(dp(10));}buttons.addView(button,size);
            }
            LinearLayout.LayoutParams position=new LinearLayout.LayoutParams(-1,-2);position.topMargin=dp(24);column.addView(buttons,position);
        }
        ScrollView scroll=new ScrollView(getContext());scroll.setTag("popup_dialog_viewport");scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);scroll.setClipToOutline(true);scroll.setBackground(GlassStyle.surface(getContext(),28,GlassStyle.NORMAL));scroll.addView(column);setContentView(scroll);new PaletteWidgets().apply(scroll);
    }
    @Override public void show(){Window window=getWindow();window.setBackgroundDrawable(new ColorDrawable(ThemePalette.TRANSPARENT));window.setGravity(Gravity.CENTER);window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setDimAmount(.28f);resize();super.show();}
    void resize(){int screen=getContext().getResources().getConfiguration().screenWidthDp;getWindow().setLayout(dp(Math.max(1,Math.min(screen-40,360))),-2);}
    private TextView text(String value,int size,int color,boolean bold){TextView view=new TextView(getContext());view.setText(value);view.setTextSize(size);view.setTextColor(color);view.setGravity(Gravity.CENTER);view.setIncludeFontPadding(false);if(bold)view.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return view;}
    private int dp(int value){return Math.round(value*getContext().getResources().getDisplayMetrics().density);}
}
