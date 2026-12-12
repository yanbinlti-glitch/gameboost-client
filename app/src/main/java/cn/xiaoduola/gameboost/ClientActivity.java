package cn.xiaoduola.gameboost;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native dark layouts and lifecycle-guarded asynchronous customer requests. */
abstract class ClientActivity extends Activity{
    @Override protected void attachBaseContext(android.content.Context base){super.attachBaseContext(UiTypography.wrap(base));}
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){UiMotion.touch(this,event);return super.dispatchTouchEvent(event);}
    @Override public void finish(){super.finish();UiMotion.closed(this);}


    LinearLayout content;TextView message;private LinearLayout actions;LinearLayout root;boolean busy,visible;int renderVersion;final ExecutorService worker=Executors.newSingleThreadExecutor();
    private PullRefreshLayout refreshLayout;
    private PageTransitionHost pageHost;
    private int refreshVersion = -1;
    interface Work{Object run()throws Exception;}interface Done{void run(Object result)throws Exception;}
    @Override public void onCreate(Bundle state){super.onCreate(state);getWindow().setStatusBarColor(ThemePalette.current().bg);getWindow().setNavigationBarColor(ThemePalette.current().bg);}
    @Override protected void onResume(){super.onResume();visible=true;}
    @Override protected void onPause(){visible=false;if(pageHost!=null)pageHost.finishTransition();super.onPause();}
    @Override protected void onDestroy(){renderVersion++;worker.shutdownNow();super.onDestroy();}
    int dp(float n){return Math.round(getResources().getDisplayMetrics().density*n);}
    GradientDrawable shape(int color){if(ThemePalette.current().dark&&color==ThemePalette.current().surface)return (GradientDrawable)GlassStyle.surface(this,16,GlassStyle.NORMAL);GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(16));if(ThemePalette.current().dark)d.setStroke(dp(1),ThemePalette.current().line);return d;}
    TextView label(String value,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setIncludeFontPadding(false);t.setLineSpacing(dp(3),1);return t;}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    void gap(LinearLayout parent,int n){View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(1,dp(n)));}
    LinearLayout card(){LinearLayout l=column();l.setPadding(dp(16),dp(16),dp(16),dp(16));l.setBackground(GlassStyle.surface(this,20,GlassStyle.NORMAL));l.setElevation(dp(2));return l;}
    void page(String title){
        renderVersion++;root=column();root.setBackground(GlassStyle.background(this));root.setFitsSystemWindows(true);
        root.setOnApplyWindowInsetsListener((view,insets)->{view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets.consumeSystemWindowInsets();});
        ScrollView scroll=new ElasticScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        content=column();content.setPadding(dp(18),dp(SoftUi.BACK_TOP),dp(18),dp(24));scroll.addView(content);
        refreshLayout=new PullRefreshLayout(this,scroll);
        LinearLayout toolbar=new LinearLayout(this);toolbar.setGravity(Gravity.CENTER_VERTICAL);toolbar.setMinimumHeight(dp(SoftUi.BACK_ROW_HEIGHT));
        View back=SoftUi.backButton(this,this::onBackPressed);toolbar.addView(back,new LinearLayout.LayoutParams(dp(SoftUi.BACK_SIZE),dp(SoftUi.BACK_SIZE)));
        TextView heading=label(title,SoftUi.BACK_TITLE,ThemePalette.current().text,true);heading.setTag("page_title");LinearLayout.LayoutParams headingParams=new LinearLayout.LayoutParams(0,-2,1);headingParams.setMarginStart(dp(SoftUi.BACK_GAP));toolbar.addView(heading,headingParams);
        actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER_VERTICAL);boolean roomy=getResources().getConfiguration().fontScale>1.3f||getResources().getConfiguration().screenWidthDp<360;if(!roomy)toolbar.addView(actions);
        LinearLayout header=column();header.setClipChildren(false);header.setClipToPadding(false);header.addView(toolbar);if(roomy){actions.setGravity(Gravity.END);header.addView(actions,new LinearLayout.LayoutParams(-1,-2));}gap(content,12);
        root.addView(new FrostedPageLayout(this,scroll,refreshLayout,content,header),new LinearLayout.LayoutParams(-1,0,1));
        if(pageHost==null){pageHost=new PageTransitionHost(this);pageHost.setTag("client_page_host");setContentView(pageHost);}
        // User navigation opens Activities. Re-rendering local state must not add a second fade.
        pageHost.show(root,0);
        root.requestApplyInsets();
        message=label("",13,ThemePalette.ERROR,false);message.setTag("page_message");message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        TextView notice=message;
        notice.setVisibility(View.GONE);
        notice.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) {
                notice.setVisibility(s.length()==0?View.GONE:View.VISIBLE);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        content.addView(notice);
    }
    void returnTo(Runnable page){page.run();}
    void fixedFooter(LinearLayout footer){footer.setTag("fixed_checkout");root.addView(footer,new LinearLayout.LayoutParams(-1,-2));}
    TextView pageAction(String title,Runnable action){
        TextView control=label(title,14,ThemePalette.current().accent,true);control.setGravity(Gravity.CENTER);control.setPadding(dp(8),0,dp(8),0);
        control.setMinHeight(dp(48));control.setMinWidth(dp(48));control.setOnClickListener(v->{if(!busy)action.run();});
        actions.addView(control,new LinearLayout.LayoutParams(-2,-2));return control;
    }
    TextView button(LinearLayout parent,String text,int color,Runnable action){boolean primary=color==ThemePalette.current().accent||color==ThemePalette.current().secondary;TextView b=label(text,15,primary?ThemePalette.current().onAccent:ThemePalette.current().text,true);b.setBackground(primary?GlassStyle.primary(this):GlassStyle.surface(this,20,GlassStyle.NORMAL));b.setGravity(Gravity.CENTER);b.setPadding(dp(12),dp(14),dp(12),dp(14));b.setMinHeight(dp(48));b.setOnClickListener(v->{if(!busy)action.run();});parent.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;}
    EditText input(LinearLayout parent,String title,boolean secret){parent.addView(label(title,13,ThemePalette.current().muted,false));gap(parent,7);EditText e=new EditText(this);e.setTextColor(ThemePalette.current().text);e.setHintTextColor(ThemePalette.current().muted);e.setTextSize(15);e.setSingleLine(true);e.setSaveEnabled(false);e.setBackground(GlassStyle.inset(this,100));e.setPadding(dp(14),dp(12),dp(14),dp(12));e.setMinHeight(dp(48));e.setOnFocusChangeListener((view,focused)->{GradientDrawable frame=shape(ThemePalette.current().inset);frame.setStroke(dp(focused?1.5f:.5f),focused?ThemePalette.current().accent:ThemePalette.current().line);e.setBackground(frame);});e.setInputType(secret?129:android.text.InputType.TYPE_CLASS_TEXT);e.setContentDescription(title);parent.addView(e);gap(parent,14);return e;}
    void open(Class<?> type){startActivity(new Intent(this,type));}
    /** Device overview has the same four destinations as its parent page. */
    void bottomNavigation(int selected){
        FloatingTabBar bar=new FloatingTabBar(this,selected,target->{
            if(busy){message.setText("正在处理，请完成后再切换页面");return false;}
            startActivity(new Intent(this,MainActivity.class).putExtra("tab",target).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));finish();return true;
        });bar.setTag("account_bottom_nav");
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.setMargins(dp(16),dp(14),dp(16),dp(10));root.addView(bar,params);
    }
    void error(Exception error){message.setText(error.getMessage()==null?"网络暂不可用，请稍后重试":error.getMessage());}
    void async(Work task,Done done) {
        runAsync(task,done,true);
    }
    void asyncQuietly(Work task,Done done) {
        runAsync(task,done,false);
    }
    private void runAsync(Work task,Done done,boolean showStatus) {
        if (busy) return;
        busy = true;
        if (showStatus) message.setText("");
        int version = renderVersion;
        worker.execute(() -> {
            Object result;
            try { result = task.run(); }
            catch (Exception failure) {
                runOnUiThread(() -> finishAsync(version,showStatus,() -> { throw failure; }));
                return;
            }
            runOnUiThread(() -> finishAsync(version,showStatus,() -> done.run(result)));
        });
    }
    private void finishAsync(int version,boolean showStatus,Completion completion) {
        busy = false;
        if (isFinishing() || isDestroyed() || version != renderVersion) return;
        if (showStatus) message.setText("");
        try { completion.run(); }
        catch (Exception failure) { if (showStatus) error(failure); }
    }
    private interface Completion { void run() throws Exception; }
    void pullToRefresh(Runnable action) {
        refreshLayout.setOnRefreshListener(action);
    }
    boolean isRefreshing() {
        return refreshVersion == renderVersion;
    }
    void finishPullRefresh() {
        refreshLayout.finishRefresh();
    }
    /** Coalesce silent entry reads with a pull on the same page. */
    void refresh(Work task, Done done) {
        if (isRefreshing()) return;
        if (busy || isFinishing() || isDestroyed()) {
            finishPullRefresh();
            return;
        }
        int version = renderVersion;
        PullRefreshLayout layout = refreshLayout;
        refreshVersion = version;
        worker.execute(() -> {
            Object result = null;
            Exception failure = null;
            try { result = task.run(); }
            catch (Exception e) { failure = e; }
            Object data = result;
            Exception problem = failure;
            runOnUiThread(() -> completeRefresh(version, layout, done, data, problem));
        });
    }
    private void completeRefresh(int version, PullRefreshLayout layout, Done done, Object data, Exception failure) {
        if (refreshVersion == version) refreshVersion = -1;
        boolean manual = layout.isRefreshing();
        layout.finishRefresh();
        if (version != renderVersion || isFinishing() || isDestroyed()) return;
        try {
            if (failure != null) throw failure;
            done.run(data);
        } catch (Exception ignored) {
            if (manual && visible && version == renderVersion)
                Toast.makeText(this,"刷新失败，请稍后重试",Toast.LENGTH_SHORT).show();
        }
    }
    void confirm(String title,String explanation,Runnable run){AlertDialog dialog=new PaletteDialogBuilder(this).setTitle(title).setMessage(explanation).setNegativeButton("取消",null).setPositiveButton("确认",(d,w)->run.run()).create();dialog.setOnShowListener(ignored->{PaletteDialogBuilder.style(dialog);});dialog.show();}
    static String money(int cents){return String.format(java.util.Locale.CHINA,"¥%.2f",cents/100.0);}
}
