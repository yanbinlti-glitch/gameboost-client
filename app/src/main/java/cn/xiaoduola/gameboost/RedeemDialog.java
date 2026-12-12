package cn.xiaoduola.gameboost;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.Locale;
import org.json.JSONObject;

/** A one-time membership request; activation codes never enter saved View state. */
final class RedeemDialog {
    static String normalize(String value){return value.replaceAll("[\\s-]","").toUpperCase(Locale.ROOT);}
    private static int dp(Activity a,float n){return Math.round(a.getResources().getDisplayMetrics().density*n);}
    private static TextView text(Activity a,String value,int size,int color){TextView t=new TextView(a);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);t.setLineSpacing(dp(a,3),1);return t;}
    static MotionDialog show(Activity a,Runnable refreshed){
        if(!AccountClient.logged(a)){a.startActivity(new android.content.Intent(a,AccountActivity.class));return null;}
        return new Session(a,refreshed).show();
    }
    private static final class Session {
        final Activity host;final Runnable refreshed;final String owner;final MotionDialog dialog;
        final Handler main=new Handler(Looper.getMainLooper());
        EditText input;TextView submit,status;FrameLayout viewport;MotionDialog feedback;
        boolean busy,redeemed;volatile boolean closed;
        android.app.Application.ActivityLifecycleCallbacks cleanup;
        Session(Activity host,Runnable refreshed){
            this.host=host;this.refreshed=refreshed;owner=AccountClient.email(host);
            dialog=new MotionDialog(host){@Override int windowAnimationStyle(){return R.style.GameBoost_RedeemCardMotion;}};
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        }
        MotionDialog show(){
            ThemePalette p=ThemePalette.current();
            LinearLayout body=new LinearLayout(host);body.setTag("redeem_content");body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(host,20),dp(host,10),dp(host,20),dp(host,20));
            View handle=new View(host);handle.setTag("redeem_handle");GradientDrawable grip=new GradientDrawable();grip.setColor(p.line);grip.setCornerRadius(dp(host,2));handle.setBackground(grip);handle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams gripLayout=new LinearLayout.LayoutParams(dp(host,36),dp(host,3));gripLayout.gravity=Gravity.CENTER_HORIZONTAL;gripLayout.bottomMargin=dp(host,16);body.addView(handle,gripLayout);
            TextView title=text(host,"卡密 / 激活码兑换",18,p.text);title.setTag("redeem_title");title.setGravity(Gravity.CENTER);title.setTypeface(null,Typeface.BOLD);
            LinearLayout.LayoutParams titleLayout=new LinearLayout.LayoutParams(-1,-2);titleLayout.bottomMargin=dp(host,18);body.addView(title,titleLayout);
            input=new EditText(host);input.setTag("redeem_input");input.setSingleLine();input.setSaveEnabled(false);input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);input.setTextSize(15);input.setTextColor(p.text);input.setHintTextColor(p.muted);input.setHint("XXXX-XXXX-XXXX-XXXX");input.setTypeface(Typeface.MONOSPACE);input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);input.setPadding(dp(host,14),dp(host,12),dp(host,14),dp(host,12));input.setBackground(GlassStyle.surface(host,12,GlassStyle.SELECTED));input.setMinHeight(dp(host,52));body.addView(input,new LinearLayout.LayoutParams(-1,-2));
            input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.AllCaps(),(source,start,end,dest,dstart,dend)->{
                String raw=source.subSequence(start,end).toString(),clean=raw.replaceAll("[\\s-]","");return raw.equals(clean)?null:clean;
            },new android.text.InputFilter.LengthFilter(100)});
            status=text(host,"",13,ThemePalette.ERROR);status.setTag("redeem_status");status.setVisibility(View.GONE);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);LinearLayout.LayoutParams statusLayout=new LinearLayout.LayoutParams(-1,-2);statusLayout.topMargin=dp(host,10);body.addView(status,statusLayout);
            LinearLayout actions=new LinearLayout(host);actions.setTag("redeem_actions");actions.setOrientation(LinearLayout.VERTICAL);
            submit=text(host,"立即兑换",16,p.onAccent);submit.setTag("redeem_submit");submit.setGravity(Gravity.CENTER);submit.setTypeface(null,Typeface.BOLD);submit.setMinHeight(dp(host,48));submit.setPadding(dp(host,12),dp(host,10),dp(host,12),dp(host,10));int[] colors=p.options.gradient()?p.primaryColors():new int[]{p.accent,p.secondary};submit.setBackground(p.dark?GlassStyle.gradient(host,24,colors,0,0):new SoftSurfaceDrawable(host,24,colors,false));GlassStyle.softShadow(submit,p.dark?3:5);submit.setOnClickListener(v->redeem());UiMotion.bindPress(submit);actions.addView(submit,new LinearLayout.LayoutParams(-1,-2));LinearLayout.LayoutParams actionLayout=new LinearLayout.LayoutParams(-1,-2);actionLayout.topMargin=dp(host,16);body.addView(actions,actionLayout);
            input.setOnEditorActionListener((v,action,event)->{if(action==android.view.inputmethod.EditorInfo.IME_ACTION_DONE){submit.performClick();return true;}return false;});
            ScrollView scroll=new ElasticScrollView(host);scroll.setTag("redeem_scroll");scroll.setVerticalScrollBarEnabled(false);scroll.addView(body);
            FrameLayout card=new FrameLayout(host);card.setTag("redeem_card");card.setBackground(GlassStyle.surface(host,26,GlassStyle.NORMAL));card.setClipToOutline(true);GlassStyle.softShadow(card,p.dark?3:6);card.addView(scroll,new FrameLayout.LayoutParams(-1,-2));
            viewport=new FrameLayout(host);viewport.setTag("redeem_viewport");viewport.setPadding(dp(host,6),dp(host,8),dp(host,6),dp(host,12));viewport.setClipToPadding(false);viewport.addView(card,new FrameLayout.LayoutParams(-1,-2));
            viewport.setFocusableInTouchMode(true);viewport.requestFocus();dialog.setContentView(viewport);
            cleanup=new android.app.Application.ActivityLifecycleCallbacks(){
                public void onActivityCreated(Activity a,android.os.Bundle state){}public void onActivityStarted(Activity a){}public void onActivityResumed(Activity a){}public void onActivityPaused(Activity a){}public void onActivityStopped(Activity a){}public void onActivitySaveInstanceState(Activity a,android.os.Bundle state){}
                public void onActivityDestroyed(Activity a){if(a==host)dialog.dismissImmediately();}
            };
            host.getApplication().registerActivityLifecycleCallbacks(cleanup);
            dialog.setOnDismissListener(d->{closed=true;input.setText("");if(feedback!=null)feedback.dismissImmediately();host.getApplication().unregisterActivityLifecycleCallbacks(cleanup);});
            if(dialog.getWindow()!=null){Window window=dialog.getWindow();WindowManager.LayoutParams params=window.getAttributes();params.gravity=Gravity.BOTTOM;params.width=Math.max(1,Math.min(host.getResources().getDisplayMetrics().widthPixels-dp(host,12),dp(host,416)));params.height=WindowManager.LayoutParams.WRAP_CONTENT;
                if(android.os.Build.VERSION.SDK_INT>=30){window.setDecorFitsSystemWindows(true);params.setFitInsetsTypes(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());params.setFitInsetsSides(WindowInsets.Side.all());}
                window.setAttributes(params);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);window.setBackgroundDrawableResource(android.R.color.transparent);}
            dialog.setCanceledOnTouchOutside(true);dialog.show();return dialog;
        }
        boolean current(){return !closed&&!host.isFinishing()&&!host.isDestroyed()&&dialog.isShowing()&&owner.equals(AccountClient.email(host));}
        void redeem(){
            if(busy||redeemed||closed)return;
            if(!current()){dialog.dismissImmediately();return;}
            String code=normalize(input.getText().toString());input.setText(code);
            if(!code.matches("[A-HJ-NP-Z2-9]{16}")){status.setText(R.string.redeem_invalid_format);status.setVisibility(View.VISIBLE);return;}
            busy=true;status.setVisibility(View.GONE);submit.setEnabled(false);input.setEnabled(false);dialog.setCancelable(false);
            ((InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(),0);input.clearFocus();viewport.requestFocus();showProgress();
            new Thread(()->{
                JSONObject result=null;Exception failure=null;
                try{
                    result=AccountClient.callForAccount(host,owner,"/api/customer/redeem-code",AccountClient.data("code",code));
                    try{if(ServerGrowth.parse(result.optJSONObject("growth"))!=null){AccountClient.cacheGrowthForAccount(host.getApplicationContext(),owner,result);result.put("_growth_experience",result.optLong("growth_awarded"));}else result.put("_growth_experience",LocalGrowth.recordRedemption(host.getApplicationContext(),owner,result));}catch(Exception rewardFailure){result.put("_growth_warning",true);}
                    if(!closed&&!host.isDestroyed()&&owner.equals(AccountClient.email(host))){AccountClient.profile(host);if(!closed&&!host.isDestroyed()&&owner.equals(AccountClient.email(host)))AccountClient.selectDefault(host);}
                }catch(Exception e){failure=e;}
                JSONObject response=result;Exception problem=failure;
                main.post(()->complete(response,problem));
            },"membership-redeem").start();
        }
        LinearLayout feedbackPanel(){
            LinearLayout panel=new LinearLayout(host);panel.setTag("redeem_feedback");panel.setOrientation(LinearLayout.VERTICAL);panel.setGravity(Gravity.CENTER);panel.setPadding(dp(host,22),dp(host,24),dp(host,22),dp(host,24));panel.setMinimumHeight(dp(host,172));panel.setBackground(GlassStyle.surface(host,22,GlassStyle.NORMAL));return panel;
        }
        void showProgress(){
            feedback=new MotionDialog(host);feedback.requestWindowFeature(Window.FEATURE_NO_TITLE);feedback.setCancelable(false);feedback.setCanceledOnTouchOutside(false);
            LinearLayout panel=feedbackPanel();panel.addView(new Spinner(host),new LinearLayout.LayoutParams(dp(host,30),dp(host,30)));TextView message=text(host,host.getString(R.string.redeem_checking),16,ThemePalette.current().text);message.setTag("redeem_feedback_message");message.setGravity(Gravity.CENTER);message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);LinearLayout.LayoutParams caption=new LinearLayout.LayoutParams(-1,-2);caption.topMargin=dp(host,16);panel.addView(message,caption);feedback.setContentView(panel);
            if(feedback.getWindow()!=null){feedback.getWindow().setDimAmount(0);feedback.getWindow().setGravity(Gravity.CENTER);feedback.getWindow().setLayout(Math.max(1,Math.min(host.getResources().getDisplayMetrics().widthPixels-dp(host,48),dp(host,352))),-2);feedback.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);}
            MotionDialog shown=feedback;feedback.setOnDismissListener(d->{if(feedback!=shown)return;feedback=null;if(!closed&&redeemed)dialog.dismiss();});feedback.show();
        }
        void complete(JSONObject response,Exception problem){
            if(!current()){dialog.dismissImmediately();return;}busy=false;dialog.setCancelable(true);
            if(response!=null){redeemed=true;input.setText("");String reward=response.optBoolean("_growth_warning")?"\n成长经验暂未记录，请稍后刷新或联系客服":response.optLong("_growth_experience")>0?"\n成长经验 +"+response.optLong("_growth_experience"):"\n成长经验已记录";String bonus=ServerGrowth.parse(response.optJSONObject("growth"))==null||response.optBoolean("bonus_pending")?"暂未开放":response.optLong("bonus_seconds")<=0?"无":ServerGrowth.duration(response.optLong("bonus_seconds"))+"（"+(response.optInt("bonus_tier")==2?"SVIP":"VIP")+"）";showResult(true,host.getString(R.string.redeem_success,response.optInt("tier")==2?"SVIP":"VIP",response.optInt("days"),problem!=null?"权益已到账，请下拉刷新会员状态":"会员状态与可用线路已更新")+reward+"\n等级权益额外时长："+bonus);refreshed.run();}
            else{input.setEnabled(true);submit.setEnabled(true);String message=problem instanceof java.io.IOException?"网络响应超时，结果待核对。请先刷新会员状态，再决定重试。":problem==null?"兑换未完成，请重试":problem.getMessage();showResult(false,message==null?"兑换未完成，请重试":message);}
        }
        void showResult(boolean success,String message){
            if(feedback==null)return;ThemePalette p=ThemePalette.current();LinearLayout panel=feedbackPanel();
            if(!success){TextView title=text(host,"兑换未完成",18,p.text);title.setGravity(Gravity.CENTER);title.setTypeface(null,Typeface.BOLD);panel.addView(title,new LinearLayout.LayoutParams(-1,-2));}
            TextView result=text(host,message,success?17:14,success?p.accent:p.muted);result.setTag("redeem_feedback_message");result.setGravity(Gravity.CENTER);result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);LinearLayout.LayoutParams details=new LinearLayout.LayoutParams(-1,-2);if(!success)details.topMargin=dp(host,12);panel.addView(result,details);
            TextView acknowledge=text(host,"我知道了",15,p.onAccent);acknowledge.setTag("redeem_feedback_acknowledge");acknowledge.setGravity(Gravity.CENTER);acknowledge.setMinHeight(dp(host,48));acknowledge.setPadding(dp(host,12),dp(host,10),dp(host,12),dp(host,10));acknowledge.setBackground(GlassStyle.primary(host));acknowledge.setOnClickListener(v->{if(feedback!=null)feedback.dismiss();});UiMotion.bindPress(acknowledge);LinearLayout.LayoutParams button=new LinearLayout.LayoutParams(-1,-2);button.topMargin=dp(host,20);panel.addView(acknowledge,button);
            ScrollView scroll=new ElasticScrollView(host);scroll.setVerticalScrollBarEnabled(false);scroll.addView(panel);feedback.setContentView(scroll);feedback.setCancelable(true);feedback.setCanceledOnTouchOutside(true);
        }
    }
    /** The same ring and timing used by the existing account progress dialog. */
    private static final class Spinner extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);final float density;
        Spinner(Activity a){super(a);density=getResources().getDisplayMetrics().density;setTag("redeem_spinner");setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);float inset=2*density;paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2.5f*density);paint.setStrokeCap(Paint.Cap.ROUND);paint.setColor(ThemePalette.current().accent);paint.setAlpha(35);canvas.drawOval(inset,inset,getWidth()-inset,getHeight()-inset,paint);paint.setAlpha(255);
            boolean animate=UiMotion.enabled();float rotation=animate?(android.os.SystemClock.uptimeMillis()%850)*360f/850:0;canvas.drawArc(inset,inset,getWidth()-inset,getHeight()-inset,rotation-90,265,false,paint);if(animate&&isShown())postInvalidateOnAnimation();
        }
    }
}
