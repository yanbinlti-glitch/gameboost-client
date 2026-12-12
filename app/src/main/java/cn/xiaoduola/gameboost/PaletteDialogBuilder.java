package cn.xiaoduola.gameboost;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;

/** Keep platform dialog callbacks, inputs and lists; present them as a floating glass card. */
final class PaletteDialogBuilder extends AlertDialog.Builder {
    private static final String ACTIONS="palette_dialog_actions";
    PaletteDialogBuilder(Context context){super(new android.view.ContextThemeWrapper(context,ThemePalette.current().dark?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert));}
    @Override public AlertDialog create(){
        AlertDialog dialog=super.create();
        // Install and style before WindowManager adds the surface, including custom OnShow callers.
        dialog.create();style(dialog);
        dialog.setOnShowListener(d->style(dialog));return dialog;
    }
    static void style(AlertDialog dialog){
        Window window=dialog.getWindow();if(window==null)return;
        View decor=window.getDecorView();
        // Validation callers may install their own OnShowListener and invoke us again.
        if(decor.findViewWithTag(ACTIONS)!=null)return;
        window.setWindowAnimations(UiMotion.enabled()?R.style.GameBoost_DialogMotion:0);
        Context context=dialog.getContext();ThemePalette p=ThemePalette.current();
        int width=Math.min(dp(context,360),context.getResources().getDisplayMetrics().widthPixels-dp(context,40));
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams attributes=window.getAttributes();attributes.dimAmount=.28f;window.setAttributes(attributes);
        window.setLayout(width,ViewGroup.LayoutParams.WRAP_CONTENT);
        ViewGroup panel=(ViewGroup)find(dialog,"parentPanel");if(panel==null)return;
        panel.setBackground(GlassStyle.surface(context,28,GlassStyle.NORMAL));
        // AlertDialogLayout measures its sections at full width; inset each section itself.
        panel.setPadding(0,0,0,0);
        View top=find(dialog,"topPanel");if(top!=null)top.setPadding(dp(context,22),dp(context,22),dp(context,22),0);
        clearPadding(dialog,"title_template");
        TextView title=(TextView)find(dialog,"alertTitle");
        if(title!=null){title.setTextSize(20);title.setTypeface(title.getTypeface(),Typeface.BOLD);title.setTextColor(p.text);title.setIncludeFontPadding(false);title.setSingleLine(false);title.setMaxLines(Integer.MAX_VALUE);title.setEllipsize(null);title.setPadding(0,0,0,0);}
        for(String name:new String[]{"titleDividerNoCustom","titleDivider","textSpacerNoButtons","textSpacerNoTitle","scrollIndicatorUp","scrollIndicatorDown"}){View spacer=find(dialog,name);if(spacer!=null)spacer.setVisibility(View.GONE);}
        View content=find(dialog,"contentPanel");if(content!=null){content.setTag("popup_dialog_viewport");content.setPadding(dp(context,22),dp(context,14),dp(context,22),0);}
        View scroll=find(dialog,"scrollView");if(scroll!=null){scroll.setTag("popup_dialog_viewport");scroll.setPadding(0,0,0,0);scroll.setScrollIndicators(0);}
        TextView message=dialog.findViewById(android.R.id.message);
        if(message!=null){message.setTextSize(16);message.setTextColor(p.muted);message.setIncludeFontPadding(false);message.setPadding(0,0,0,0);message.setLineSpacing(dp(context,3),1);}
        View custom=find(dialog,"customPanel");if(custom!=null){custom.setTag("popup_dialog_viewport");custom.setPadding(dp(context,22),dp(context,14),dp(context,22),0);}
        ViewGroup oldActions=(ViewGroup)find(dialog,"buttonPanel");
        if(oldActions!=null){
            ArrayList<Button> buttons=new ArrayList<>();
            for(int which:new int[]{AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL,AlertDialog.BUTTON_POSITIVE}){
                Button button=dialog.getButton(which);
                if(button!=null&&button.getVisibility()==View.VISIBLE){
                    buttons.add(button);((ViewGroup)button.getParent()).removeView(button);
                    button.setBackgroundTintList(null);button.setBackground(which==AlertDialog.BUTTON_POSITIVE?GlassStyle.primary(context):GlassStyle.inset(context,24));
                    int ink=which==AlertDialog.BUTTON_POSITIVE?p.onAccent:p.text;
                    button.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_enabled},{}},new int[]{ink,ThemePalette.alpha(ink,.4f)}));
                    button.setAllCaps(false);button.setTextSize(16);button.setTypeface(button.getTypeface(),Typeface.BOLD);button.setLetterSpacing(0);button.setIncludeFontPadding(false);button.setGravity(Gravity.CENTER);
                    button.setMinWidth(0);button.setMinimumWidth(0);button.setMinHeight(dp(context,48));button.setMinimumHeight(dp(context,48));button.setPadding(dp(context,12),dp(context,10),dp(context,12),dp(context,10));
                    button.setElevation(0);button.setStateListAnimator(null);UiMotion.bindPress(button);
                }
            }
            int index=panel.indexOfChild(oldActions);panel.removeView(oldActions);
            LinearLayout actions=new LinearLayout(context);actions.setTag(ACTIONS);actions.setId(oldActions.getId());
            actions.setPadding(dp(context,22),dp(context,24),dp(context,22),dp(context,20));
            boolean stacked=buttons.size()>2;
            float available=(width-dp(context,44)-dp(context,10)*Math.max(0,buttons.size()-1))/(float)Math.max(1,buttons.size())-dp(context,24);
            for(Button button:buttons)stacked|=button.getPaint().measureText(button.getText().toString())>available;
            actions.setOrientation(stacked?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);actions.setGravity(Gravity.CENTER_VERTICAL);
            for(Button button:buttons){
                LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(stacked?-1:0,-2,stacked?0:1);
                if(actions.getChildCount()>0){if(stacked)params.topMargin=dp(context,10);else params.setMarginStart(dp(context,10));}actions.addView(button,params);
            }
            // AlertDialogLayout reserves this minimum before giving the remainder to its scroll viewport.
            actions.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
            actions.setMinimumHeight(actions.getMeasuredHeight());
            panel.addView(actions,index,new LinearLayout.LayoutParams(-1,-2));if(buttons.isEmpty())actions.setVisibility(View.GONE);
        }
        new PaletteWidgets().apply(decor);
        if(scroll instanceof ViewGroup viewport){viewport.setClipChildren(true);viewport.setClipToPadding(true);}
    }
    static void destructive(AlertDialog dialog){
        Button button=dialog.getButton(AlertDialog.BUTTON_POSITIVE);if(button==null)return;
        button.setBackground(GlassStyle.gradient(dialog.getContext(),24,new int[]{ThemePalette.ERROR,ThemePalette.ERROR},0,0));button.setTextColor(Color.WHITE);
    }
    // Framework alert section IDs have no public android.R constants; app resource shrinking cannot affect them.
    @android.annotation.SuppressLint("DiscouragedApi")
    private static View find(AlertDialog dialog,String name){int id=dialog.getContext().getResources().getIdentifier(name,"id","android");return id==0?null:dialog.findViewById(id);}
    private static void clearPadding(AlertDialog dialog,String name){View view=find(dialog,name);if(view!=null)view.setPadding(0,0,0,0);}
    private static int dp(Context context,float value){return Math.round(value*context.getResources().getDisplayMetrics().density);}
    @Override public AlertDialog show(){AlertDialog dialog=create();dialog.show();return dialog;}
}
