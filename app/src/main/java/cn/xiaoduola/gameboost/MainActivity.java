package cn.xiaoduola.gameboost;

import android.app.Activity;
import android.app.Dialog;
import android.annotation.SuppressLint;
import android.content.SharedPreferences;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.VpnService;
import android.os.Build;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.text.LineBreaker;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Personal-test client for the selected game and its optional Google billing providers. */
public final class MainActivity extends Activity {
    @Override protected void attachBaseContext(android.content.Context base){super.attachBaseContext(UiTypography.wrap(base));}
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){if(launchSplash==null)UiMotion.touch(this,event);return super.dispatchTouchEvent(event);}
    @Override public void finish(){super.finish();UiMotion.closed(this);}








    private static final String VERSION = BuildConfig.VERSION_NAME;
    private static final String REVISION = "games-v1";
    private static final String REGION = "国际服";
    private static boolean launchShown;
    private LaunchSplashTransition launchSplash;
    private final Handler connectionHandler = new Handler(Looper.getMainLooper());
    private AppUpdateController appUpdates;
    private TextView notificationCount;
    private TextView updateCheck;
    private boolean hubLoading,hubReady,manualHubCheck,downloadProgressPending;
    private final java.util.concurrent.ExecutorService hubWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final Runnable refreshHub=new Runnable(){@Override public void run(){fetchHub(false);if(resumed)connectionHandler.postDelayed(this,5000);}};
    private ScStoreDialog storeCheck;
    private OverlayPermissionGuide overlayGuide;
    private final Object autoLaunchOwner=new Object();
    private final Runnable refreshConnection = new Runnable() {
        @Override public void run() {
            if (!TunnelService.status().active() && syncSavedGame()) render();
            else updateHomeState();
            updateMessageBadge();
            if(downloadProgressPending && resumed && launchSplash==null && appUpdates!=null && (root.hasWindowFocus()||appUpdates.showing())){
                downloadProgressPending=false;manualHubCheck=false;
                if(!appUpdates.showDownloadProgress())fetchHub(true);
            }
            if(hubReady && !hubLoading && resumed && launchSplash==null && root.hasWindowFocus() && appUpdates!=null){
                if(manualHubCheck){manualHubCheck=false;appUpdates.manual(MessageHub.snapshot(MainActivity.this).optJSONObject("release"));}
                else if(tab==0)appUpdates.startup();
            }
            maybeAutomaticallyOpenGame();
            TunnelService.Phase phase=TunnelService.status().phase;
            if (resumed) connectionHandler.postDelayed(this,
                    phase==TunnelService.Phase.CONNECTING || phase==TunnelService.Phase.WARMING_UP
                            || phase==TunnelService.Phase.STOPPING ? 180 : 500);
        }
    };
    private String pendingGameId;
    private ConnectionDiagnostics.Trace pendingDiagnostics;
    private TextView homeGameAction, homeGameHint;
    private LinearLayout homeGameCard;
    private SharedPreferences preferences;
    private LinearLayout root;
    private FloatingTabBar bottomBar;
    private PageTransitionHost pageHost;
    private FrostedPageLayout currentPage;
    private View pageToolbar;
    private int pageTravel;
    private ScrollView contentScroll;
    private LinearLayout profileContent;
    private PullRefreshLayout profilePullRefresh;
    private String displayedProfile;
    private Bundle scrollPositions = new Bundle();
    private String renderedPageKey;
    private int tab;
    private int myPage;
    private int game;
    private boolean resumed;
    private final java.util.concurrent.ExecutorService profileWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private boolean profileLoading;
    private AccelerationButtonView accelerationButton;
    private LinearLayout routePill;
    private TextView homeRouteName;
    private FlagView homeRouteFlag;
    private RouteSheet routeSheet;
    private NetworkWaveView networkWave;
    private View homeStatusDot;
    private TextView homeStatus;
    private TextView homeHint;
    private TextView metricStatus,trafficRates;
    private LinearLayout modePills;
    private String modeSignature="";
    private final TextView[] metricValues=new TextView[3];

    @Override public void onCreate(Bundle state) {
        setTheme(R.style.Theme_GameBoost);
        super.onCreate(state);
        appUpdates=new AppUpdateController(this);
        downloadProgressPending=state!=null&&state.getBoolean("downloadProgressPending",false);
        if(getIntent().getBooleanExtra("show_update_download",false)){downloadProgressPending=true;getIntent().removeExtra("show_update_download");}
        preferences = getSharedPreferences("prototype", MODE_PRIVATE);
        game = GameCatalog.index(GameSelection.savedPrimary(preferences).id);
        if (TunnelService.status().active() && TunnelService.status().phase!=TunnelService.Phase.STOPPING
                && GameCatalog.find(TunnelService.status().gameId)!=null)
            game=GameCatalog.index(TunnelService.status().gameId);
        SharedPreferences.Editor migration = preferences.edit();
        for (int i = 0; i < GameCatalog.ALL.length; i++) migration.putString("region_" + i, REGION);
        migration.apply();
        // Do not restore old diagnostic pages, exported text, IP results, or diagnostic logs.
        if (state != null && REVISION.equals(state.getString("uiRevision"))) {
            pendingGameId=state.getString("pendingGameId");
            pendingDiagnostics=ConnectionDiagnostics.restore(this,state.getBundle("pendingDiagnostics"));
            tab = Math.max(0, Math.min(3, state.getInt("tab", 0)));
            myPage = Math.max(0, Math.min(2, state.getInt("myPage", 0)));
            Bundle savedScroll = state.getBundle("scrollPositions");
            if (savedScroll != null) scrollPositions = savedScroll;
        }
        Window window = getWindow();
        window.setStatusBarColor(ThemePalette.TRANSPARENT);
        window.setNavigationBarColor(ThemePalette.TRANSPARENT);
        window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        root = column();
        root.setBackground(GlassStyle.background(this));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        setContentView(root);
        root.requestApplyInsets();
        record("打开个人测试客户端；连接状态由后台服务提供");
        if ((state==null||!REVISION.equals(state.getString("uiRevision")))&&getIntent().hasExtra("tab")) tab=Math.max(0,Math.min(3,getIntent().getIntExtra("tab",0)));
        if ("appearance".equals(getIntent().getStringExtra("page"))) {tab=3;myPage=1;}
        int restoredSubpage=myPage;myPage=0;
        render();
        if(restoredSubpage==1)accountPage("settings");else if(restoredSubpage==2)startActivity(new Intent(this,AboutActivity.class));
        if(getIntent().getBooleanExtra("check_update",false))fetchHub(true);
        if (!launchShown && state==null && getIntent().hasCategory(Intent.CATEGORY_LAUNCHER)) {
            launchShown=true;
            LaunchSplashView splash=new LaunchSplashView(this);
            LaunchSplashTransition transition=new LaunchSplashTransition(root,splash,Build.VERSION.SDK_INT>=31,()->{
                launchSplash=null;
                if(resumed&&!isFinishing()&&!isDestroyed())updateHomeState();
            });
            launchSplash=transition;
            addContentView(splash,new FrameLayout.LayoutParams(-1,-1));
            if (Build.VERSION.SDK_INT>=31) {
                getSplashScreen().setOnExitAnimationListener(systemSplash -> {
                    systemSplash.remove();
                    transition.systemReady();
                });
            }
        }
        if ("logs".equals(getIntent().getStringExtra("page"))) showLogs();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);setIntent(intent);
        if(intent.getBooleanExtra("show_update_download",false)){downloadProgressPending=true;intent.removeExtra("show_update_download");}
        if (intent.hasExtra("tab")) navigate(Math.max(0,Math.min(3,intent.getIntExtra("tab",0))),0);
        else if ("appearance".equals(intent.getStringExtra("page"))) navigate(3,1);
        else if ("logs".equals(intent.getStringExtra("page"))) {navigate(3,0);showLogs();}
        if(intent.getBooleanExtra("check_update",false))fetchHub(true);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        saveScroll();
        state.putString("uiRevision", REVISION);
        state.putString("pendingGameId",pendingGameId);
        if (pendingDiagnostics!=null) state.putBundle("pendingDiagnostics",pendingDiagnostics.save());
        state.putBoolean("downloadProgressPending",downloadProgressPending);
        state.putInt("tab", tab);
        state.putInt("myPage", myPage);
        state.putBundle("scrollPositions", scrollPositions);
    }

    @Override protected void onResume() {
        super.onResume();
        ConnectionDiagnostics.resume(this);
        resumed = true;
        appUpdates.resume();
        connectionHandler.removeCallbacks(refreshHub);
        connectionHandler.postDelayed(refreshHub,1800);
        if (tab==1 || tab==3) render();
        syncProfile();
        updateHomeState();
        connectionHandler.removeCallbacks(refreshConnection);
        connectionHandler.post(refreshConnection);
    }

    @Override protected void onPause() {
        resumed = false;
        if(launchSplash!=null)launchSplash.close();
        if(bottomBar!=null)bottomBar.cancelInteraction();
        if(pageHost!=null)pageHost.finishTransition();
        if(contentScroll instanceof ElasticScrollView scroll)scroll.resetStretch();
        if(routeSheet!=null)routeSheet.close();
        connectionHandler.removeCallbacks(refreshHub);
        if (storeCheck != null) storeCheck.dismiss();
        if (profilePullRefresh != null) profilePullRefresh.finishRefresh();
        connectionHandler.removeCallbacks(refreshConnection);
        if (accelerationButton != null) accelerationButton.setHostActive(false);
        if (networkWave != null) networkWave.setHostActive(false);
        super.onPause();
    }

    @Override protected void onDestroy() {
        if(launchSplash!=null)launchSplash.close();
        connectionHandler.removeCallbacks(refreshConnection);
        if (routeSheet!=null) routeSheet.close();
        if (overlayGuide!=null) overlayGuide.close();
        TunnelService.releaseAutomaticGameLaunch(autoLaunchOwner,TunnelService.status().generation,false);
        if (accelerationButton != null) accelerationButton.setHostActive(false);
        if (networkWave != null) networkWave.setHostActive(false);
        profileWorker.shutdownNow();
        hubWorker.shutdownNow();
        if(appUpdates!=null)appUpdates.close();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if(appUpdates!=null && appUpdates.forced())return;
        if (tab == 3 && myPage != 0) navigate(3, 0);
        else if (tab != 0) navigate(0, 0);
        else super.onBackPressed();
    }

    private void saveScroll() {
        if (contentScroll != null && renderedPageKey != null)
            scrollPositions.putInt(renderedPageKey, contentScroll.getScrollY());
    }

    private void navigate(int destination, int profilePage) {
        if(destination==3&&profilePage==2){startActivity(new Intent(this,AboutActivity.class));return;}
        if(destination==3&&profilePage==1){accountPage("settings");return;}
        saveScroll();
        pageTravel=destination!=tab?Integer.compare(destination,tab):Integer.compare(profilePage,myPage);
        tab = destination;
        myPage = profilePage;
        render();
        syncProfile();
    }

    private void render() {
        int travel=pageTravel;pageTravel=0;
        pageToolbar=null;currentPage=null;
        saveScroll();
        if (accelerationButton != null) accelerationButton.setHostActive(false);
        if (networkWave != null) networkWave.setHostActive(false);
        accelerationButton = null;
        networkWave = null;
        homeStatusDot = null;
        homeStatus = null;
        homeHint = null;
        homeGameAction = null; homeGameHint = null; homeGameCard = null;
        profileContent = null;
        profilePullRefresh = null;
        displayedProfile = null;
        if(pageHost==null){pageHost=new PageTransitionHost(this);root.addView(pageHost,0,new LinearLayout.LayoutParams(-1,0,1));}
        boolean profilePage = tab == 3 && myPage == 0;
        root.setBackground(profilePage ? GlassStyle.profileBackground(this) : GlassStyle.background(this));
        ElasticScrollView scroll = new ElasticScrollView(this);
        scroll.setTag("page_scroll");
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = column();
        content.setPadding(dp(18),dp(12),dp(18),tab==0?0:dp(18));
        if(tab==0){content.setClipChildren(false);content.setClipToPadding(false);scroll.setClipChildren(false);scroll.setClipToPadding(false);}root.setClipChildren(false);root.setClipToPadding(false);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        profileContent = profilePage?content:null;
        contentScroll = scroll;
        renderedPageKey = tab + ":" + (tab == 3 ? myPage : 0);
        if (tab == 0) home(content);
        else if (tab == 1) games(content);
        else if (tab == 2) tools(content);
        else if (myPage == 1) settings(content);
        else if (myPage == 2) about(content);
        else {
            displayedProfile = profileSnapshot();
            profile(content);
        }
        LinearLayout.LayoutParams navParams=new LinearLayout.LayoutParams(-1,-2);navParams.setMargins(dp(ThemePalette.current().options.fixed()?0:16),dp(14),dp(ThemePalette.current().options.fixed()?0:16),dp(ThemePalette.current().options.fixed()?0:10));View nav=navigation();if(nav.getParent()==null)root.addView(nav,navParams);
        ThemeApplication.systemBars(this);
        ThemeApplication.rendered(this);
        int restoreY = scrollPositions.getInt(renderedPageKey, 0);
        scroll.restorePosition(restoreY);
        currentPage=new FrostedPageLayout(this,scroll,scroll,content,pageToolbar);
        pageHost.show(currentPage,travel);
    }

    private PullRefreshLayout dashboardRefresh;
    private void refreshDashboard(){dashboardRefresh=profilePullRefresh;ProbeRunner.refreshExit();updateHomeState();fetchHub(false);}
    private void finishDashboardRefresh(boolean failed){PullRefreshLayout pending=dashboardRefresh;dashboardRefresh=null;if(pending!=null){pending.finishRefresh();if(failed&&resumed)Toast.makeText(this,"刷新失败，请稍后重试",Toast.LENGTH_SHORT).show();}}
    private LinearLayout header(LinearLayout parent, String title, String subtitle) {
        LinearLayout heading = compactHeader(parent,title);
        TextView caption = text(subtitle, 13, ThemePalette.current().muted, false);
        caption.setPadding(0, 0, 0, dp(20));
        parent.addView(caption);
        return heading;
    }

    private void backHeader(LinearLayout parent, String title) {
        parent.setPadding(parent.getPaddingLeft(),dp(SoftUi.BACK_TOP),parent.getPaddingRight(),parent.getPaddingBottom());
        LinearLayout line = row();line.setMinimumHeight(dp(SoftUi.BACK_ROW_HEIGHT));
        FrameLayout back = SoftUi.backButton(this,() -> navigate(3, 0));
        back.setContentDescription("返回我的");
        line.addView(back, new LinearLayout.LayoutParams(dp(SoftUi.BACK_SIZE), dp(SoftUi.BACK_SIZE)));
        TextView heading = text(title, SoftUi.BACK_TITLE, ThemePalette.current().text, true);heading.setTag("page_title");
        heading.setPadding(dp(SoftUi.BACK_GAP), 0, 0, 0);
        line.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        pageToolbar=line;
        gap(parent, 20);
    }

    private void home(LinearLayout parent) {
        compactHeader(parent,"游戏加速");
        LinearLayout selected=row();selected.setTag("selected_game_card");selected.setPadding(dp(10),0,dp(10),0);selected.setGravity(Gravity.CENTER_VERTICAL);
        int headerColor=ThemePalette.current().surface;selected.setBackground(GlassStyle.gradient(this,25,new int[]{headerColor,headerColor},0,0));GlassStyle.softShadow(selected,ThemePalette.current().dark?2:8);homeGameCard=selected;
        int gameArtwork = selectedGame().artwork;
        ImageView gameIcon = gameArtwork == R.drawable.reference_boombeach
                ? new GameIconView(this, 8)
                : new ImageView(this);
        gameIcon.setTag("home_game_icon");
        gameIcon.setImageResource(gameArtwork);
        gameIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        gameIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        selected.addView(gameIcon, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView name=homeText(selectedGame().name,15,ThemePalette.current().text,true);name.setIncludeFontPadding(false);name.setGravity(Gravity.CENTER_VERTICAL);name.setTag("selected_game_name");name.setPadding(dp(10),0,dp(4),0);name.setMaxLines(1);name.setAutoSizeTextTypeUniformWithConfiguration(7,15,1,TypedValue.COMPLEX_UNIT_SP);selected.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        routePill=row();routePill.setPadding(dp(10),0,dp(10),0);routePill.setGravity(Gravity.CENTER_VERTICAL);routePill.setBackground(GlassStyle.boostRoute(this));routePill.setTag("home_route_selector");routePill.setContentDescription("切换线路");
        String route=preferences.getString("forwarding_route_name","选择线路");homeRouteFlag=new FlagView(this,route);routePill.addView(homeRouteFlag,new LinearLayout.LayoutParams(dp(18),dp(18)));
        homeRouteName=homeText(FlagView.name(route),13,ThemePalette.current().text,false);homeRouteName.setIncludeFontPadding(false);homeRouteName.setGravity(Gravity.CENTER_VERTICAL);homeRouteName.setTag("home_route_name");homeRouteName.setPadding(0,0,0,0);homeRouteName.setMaxWidth(dp(Math.max(48,Math.min(128,getResources().getConfiguration().screenWidthDp-216))));homeRouteName.setMaxLines(1);homeRouteName.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);homeRouteName.setTextSize(TypedValue.COMPLEX_UNIT_PX,Math.min(13*getResources().getDisplayMetrics().scaledDensity,dp(20)));homeRouteName.setEllipsize(android.text.TextUtils.TruncateAt.END);LinearLayout.LayoutParams routeNameParams=new LinearLayout.LayoutParams(-2,-1);routeNameParams.setMarginStart(dp(6));routePill.addView(homeRouteName,routeNameParams);TextView triangle=homeText("▾",13,ThemePalette.current().text,false);triangle.setTag("home_route_arrow");triangle.setIncludeFontPadding(false);triangle.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams triangleParams=new LinearLayout.LayoutParams(-2,-1);triangleParams.setMarginStart(dp(4));routePill.addView(triangle,triangleParams);clickable(routePill,this::chooseRoute);
        selected.addView(routePill,new LinearLayout.LayoutParams(-2,dp(32)));View routeTarget=routePill;selected.post(()->{android.graphics.Rect touch=new android.graphics.Rect();routeTarget.getHitRect(touch);touch.inset(0,-dp(8));selected.setTouchDelegate(new android.view.TouchDelegate(touch,routeTarget));});parent.addView(selected,new LinearLayout.LayoutParams(-1,dp(50)));homeGameHint=text("",12,ThemePalette.current().muted,false);

        LinearLayout hero=column();hero.setTag("home_hero");hero.setGravity(Gravity.CENTER);hero.setClipChildren(false);
        homeStatus=centeredText("",12,ThemePalette.current().muted,false);homeStatus.setTag("home_status");homeStatus.setMaxLines(1);homeStatus.setAutoSizeTextTypeUniformWithConfiguration(5,12,1,TypedValue.COMPLEX_UNIT_SP);homeStatusDot=new View(this);hero.addView(homeStatus,new LinearLayout.LayoutParams(-1,dp(20)));
        modePills=row();modePills.setTag("home_modes");modePills.setVisibility(View.GONE);modeSignature="";
        accelerationButton=new AccelerationButtonView(this);accelerationButton.setTag("home_power");accelerationButton.setOnClickListener(v->{if(TunnelService.status().connectedTo(selectedGame()))openGame();else toggleConnection();});accelerationButton.setStopAction(()->{if(TunnelService.status().connectedTo(selectedGame()))toggleConnection();});
        hero.addView(accelerationButton,new LinearLayout.LayoutParams(Math.min(dp(getResources().getConfiguration().screenWidthDp-36),dp(AccelerationButtonView.FRAME_WIDTH_DP)),accelerationButton.preferredHeightPx()));
        hero.setMinimumHeight(accelerationButton.preferredHeightPx()+dp(20));
        homeGameAction=accelerationButton.actionView();homeGameAction.setTag("game_action");
        homeHint=centeredText("",12,ThemePalette.current().muted,false);homeHint.setTag("home_hint");homeHint.setVisibility(View.GONE);hero.addView(homeHint);
        parent.addView(hero,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout network=column();network.setTag("network_panel");network.setBackground(GlassStyle.surface(this,20,GlassStyle.NETWORK));GlassStyle.softShadow(network,ThemePalette.current().dark?2:10);network.setClipChildren(false);network.setClipToPadding(false);network.addView(metrics());
        networkWave=new NetworkWaveView(this);networkWave.setTag("network_wave");networkWave.setVisibility(View.GONE);network.addView(networkWave,new LinearLayout.LayoutParams(-1,0));parent.addView(network,new LinearLayout.LayoutParams(-1,-2));updateHomeState();
    }

    private View metrics() {
        LinearLayout group=column();group.setTag("metrics_card");group.setPadding(dp(14),dp(14),dp(14),dp(14));
        LinearLayout heading=row();heading.setOrientation(LinearLayout.HORIZONTAL);heading.setGravity(Gravity.CENTER_VERTICAL);LinearLayout mode=row();mode.setGravity(Gravity.CENTER_VERTICAL);
        View bolt=new HomeBoltView(this);bolt.setTag("metrics_bolt");mode.addView(bolt,new LinearLayout.LayoutParams(dp(14),dp(14)));
        metricStatus=homeText("未连接",14,ThemePalette.current().text,true);metricStatus.setIncludeFontPadding(false);metricStatus.setGravity(Gravity.CENTER_VERTICAL);metricStatus.setPadding(dp(5),0,0,0);metricStatus.setMaxLines(1);metricStatus.setAutoSizeTextTypeUniformWithConfiguration(8,14,1,TypedValue.COMPLEX_UNIT_SP);metricStatus.setTag("metrics_status");mode.addView(metricStatus,new LinearLayout.LayoutParams(0,dp(28),1));
        heading.addView(mode,new LinearLayout.LayoutParams(0,dp(28),1));
        trafficRates=homeText("↑0.0K ↓0.0K",12,ThemePalette.current().muted,false);trafficRates.setIncludeFontPadding(false);trafficRates.setTypeface(Typeface.MONOSPACE);trafficRates.setFontFeatureSettings("tnum");trafficRates.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);trafficRates.setTag("traffic_rates");trafficRates.setMaxLines(1);trafficRates.setAutoSizeTextTypeUniformWithConfiguration(7,12,1,TypedValue.COMPLEX_UNIT_SP);heading.addView(trafficRates,new LinearLayout.LayoutParams(dp(126),dp(28)));
        heading.setTag("dashboard_exit");heading.setOnClickListener(v->{String exit=ProbeRunner.status().exit;ProbeRunner.refreshExit();showMessage("出口 IP",exit+"\n已发起重新检测");});group.addView(heading);gap(group,8);
        LinearLayout values=row();String[] names={"延迟","抖动","丢包"};
        for(int i=0;i<3;i++){
            LinearLayout metric=column();metric.setGravity(Gravity.CENTER);metric.setBackground(GlassStyle.boostMetric(this));metric.setTag("metric_cell_"+i);
            TextView value=centeredText("—",18,ThemePalette.current().text,true);value.setIncludeFontPadding(false);value.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);value.setFontFeatureSettings("tnum");value.setMaxLines(1);value.setAutoSizeTextTypeUniformWithConfiguration(6,18,1,TypedValue.COMPLEX_UNIT_SP);value.setTag("metric_"+i);metricValues[i]=value;metric.addView(value,new LinearLayout.LayoutParams(-1,dp(26)));
            TextView label=centeredText(names[i],10,ThemePalette.current().muted,false);label.setIncludeFontPadding(false);label.setMaxLines(1);label.setAutoSizeTextTypeUniformWithConfiguration(6,10,1,TypedValue.COMPLEX_UNIT_SP);metric.addView(label,new LinearLayout.LayoutParams(-1,dp(16)));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(62),1);if(i>0)lp.setMarginStart(dp(10));values.addView(metric,lp);
        }
        group.addView(values);group.setContentDescription("隧道质量：延迟、抖动、丢包；点击顶部查看并重测出口 IP");return group;
    }

    /** Single-line home labels center the glyph ink as well as the font line box. */
    private TextView homeText(String value,int size,int color,boolean bold){
        TextView t=new HomeTextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setIncludeFontPadding(false);t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    private static final class HomeTextView extends TextView {
        private final android.graphics.Rect ink=new android.graphics.Rect();
        HomeTextView(android.content.Context c){super(c);}
        @Override protected void onDraw(android.graphics.Canvas c){
            String value=getText().toString();
            if(getLayout()!=null&&getLayout().getLineCount()==1&&!value.isEmpty()){
                getPaint().getTextBounds(value,0,value.length(),ink);
                float center=getPaddingTop()+(getHeight()-getPaddingTop()-getPaddingBottom())/2f;
                float shift=center-getBaseline()-(ink.top+ink.bottom)/2f;
                c.save();c.translate(0,shift);super.onDraw(c);c.restore();
            }else super.onDraw(c);
        }
    }
    private static final class HomeBoltView extends View {
        private final android.graphics.Path path=new android.graphics.Path();
        private final android.graphics.RectF bounds=new android.graphics.RectF();
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        HomeBoltView(android.content.Context c){super(c);path.moveTo(14,1);path.lineTo(4,14);path.lineTo(10,14);path.lineTo(9,23);path.lineTo(21,9);path.lineTo(14,9);path.close();path.computeBounds(bounds,true);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(android.graphics.Canvas c){
            super.onDraw(c);float scale=Math.min(getWidth()/bounds.width(),getHeight()/bounds.height());
            c.save();c.translate(getWidth()/2f-bounds.centerX()*scale,getHeight()/2f-bounds.centerY()*scale);c.scale(scale,scale);paint.setColor(ThemePalette.current().defaultColors()?(ThemePalette.current().dark?0xFF50E8C1:0xFF111827):ThemePalette.current().accent);c.drawPath(path,paint);c.restore();
        }
    }

    private CharSequence metricReading(String value,int index){
        if(value==null||value.isEmpty()||value.equals("—"))return "—";
        String suffix=index<2?" ms":"%";android.text.SpannableString text=new android.text.SpannableString(value+suffix);
        text.setSpan(new android.text.style.RelativeSizeSpan(11f/18f),value.length(),text.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);return text;
    }

    private void games(LinearLayout parent) {
        LinearLayout heading = header(parent, "支持的游戏", "选择你想加速的游戏");
        boolean multi = GameSelection.enabled(preferences);
        GameSelection selection = GameSelection.read(preferences, GameSelection.savedPrimary(preferences));
        ThemePalette palette = ThemePalette.current();
        int[][] states = {{android.R.attr.state_checked}, {}};
        GradientDrawable capsule = new GradientDrawable();
        capsule.setCornerRadius(dp(100));
        capsule.setColor(new ColorStateList(states, new int[]{
                ThemePalette.mix(palette.surface, palette.accent, palette.dark ? .16f : .09f), palette.surface}));
        capsule.setStroke(Math.max(1, dp(1)), new ColorStateList(states, new int[]{
                ThemePalette.alpha(palette.accent, palette.dark ? .55f : .35f), palette.line}));

        Switch multiSwitch = new Switch(this);
        multiSwitch.setText("多游戏加速");
        multiSwitch.setTextSize(12);
        multiSwitch.setTextColor(palette.text);
        multiSwitch.setBackground(new InsetDrawable(capsule, 0, dp(5), 0, dp(5)));
        multiSwitch.setPaddingRelative(dp(10), 0, dp(7), 0);
        multiSwitch.setSwitchPadding(dp(4));
        multiSwitch.setMinimumWidth(dp(48));
        multiSwitch.setMinHeight(dp(40));
        multiSwitch.setChecked(multi);
        multiSwitch.setTag("multi_game_switch");
        multiSwitch.setOnCheckedChangeListener((button, enabled) -> {
            if (enabled) {
                showGameSelection(() -> multiSwitch.setChecked(GameSelection.enabled(preferences)));
            } else if (GameSelection.enabled(preferences)) {
                GameSelection.disable(preferences);
                clearPendingDiagnostics("cancelled",null);
                pendingGameId = null;
                showSelectionEffectiveMessage();
                render();
            }
        });
        heading.addView(multiSwitch, new LinearLayout.LayoutParams(-2, -2));
        for (int i = 0; i < GameCatalog.ALL.length; i++) {
            final int index = i;
            LinearLayout item = card();
            item.setPadding(dp(16),dp(20),dp(16),dp(20));
            GameCatalog.Game target = GameCatalog.ALL[i];
            boolean primary = target == selection.primary();
            boolean secondary = multi && selection.secondary().contains(target);
            boolean installed = target.installed(this);
            item.setTag("game_" + target.id);
            item.setBackground(GlassStyle.surface(this, 18, primary || secondary ? GlassStyle.SELECTED : GlassStyle.NORMAL));
            LinearLayout line = row();
            line.addView(gameTile(i, 58));
            LinearLayout names = column();
            names.setPadding(dp(12), 0, dp(8), 0);
            names.addView(text(target.name, 18, ThemePalette.current().text, true));
            TextView subtitle = text(REGION + (installed ? " · 已安装" : " · 未安装"), 12, ThemePalette.current().muted, false);
            subtitle.setPadding(0, dp(6), 0, 0);
            boolean roomyGame = getResources().getConfiguration().fontScale > 1.3f;
            if (!roomyGame) names.addView(subtitle);
            line.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
            String role = primary ? (multi ? "主游戏" : "已选择") : secondary ? "次游戏"
                    : installed ? "可选择" : "未安装";
            TextView gameBadge = badge(role, primary || secondary ? ThemePalette.current().accent : ThemePalette.current().muted);
            gameBadge.setTextSize(12);
            if (!roomyGame) line.addView(gameBadge);
            item.addView(line);
            if (roomyGame) {
                subtitle.setPadding(0, dp(12), 0, 0);
                item.addView(subtitle);
                gap(item, 8);
                item.addView(gameBadge, new LinearLayout.LayoutParams(-2, -2));
            }
            if (multi) {
                if (primary) clickable(item, () -> navigate(0,0));
            } else {
                clickable(item, () -> chooseGame(index));
            }
            parent.addView(item);
            gap(parent, 16);
        }
        gap(parent, 12);
        TextView note = text(multi ? "已选游戏共用同一条线路。关闭再开启右上角开关可重新选择，名单在下次连接时生效。"
                : "选择游戏后，返回加速页开始连接。", 13, ThemePalette.current().muted, false);
        note.setLineSpacing(dp(4), 1);
        parent.addView(note);
    }

    private void showGameSelection(Runnable onDismiss) {
        GameSelection saved = GameSelection.saved(preferences, GameSelection.savedPrimary(preferences));
        Set<GameCatalog.Game> secondary = new LinkedHashSet<>(saved.secondary());
        Dialog dialog = sheet("多游戏加速", "选一个主游戏和至少一个次游戏，连接后可从悬浮窗切换。");
        LinearLayout body = dialogBody(dialog);
        body.addView(text("主游戏", 15, ThemePalette.current().text, true));
        gap(body, 8);
        RadioGroup main = new RadioGroup(this);
        main.setTag("multi_game_primary");
        for (GameCatalog.Game target : GameCatalog.ALL) {
            RadioButton option = new RadioButton(this);
            option.setId(View.generateViewId());
            option.setTag(target);
            boolean installed = target.installed(this);
            styleGameOption(option, target, installed);
            RadioGroup.LayoutParams row = new RadioGroup.LayoutParams(-1, -2);
            row.bottomMargin = dp(6);
            main.addView(option, row);
            if (target == saved.primary() && installed) main.check(option.getId());
        }
        body.addView(main);
        gap(body, 10);
        body.addView(text("次游戏", 15, ThemePalette.current().text, true));
        gap(body, 8);
        LinearLayout choices = column();
        choices.setTag("multi_game_secondary");
        body.addView(choices);
        main.setOnCheckedChangeListener((group, id) -> {
            GameCatalog.Game primary = chosenPrimary(group);
            secondary.remove(primary);
            showSecondaryGames(choices, primary, secondary);
        });
        showSecondaryGames(choices, chosenPrimary(main), secondary);
        gap(body, 12);
        TextView save = centeredText("保存并启用", 15, ThemePalette.current().onAccent, true);
        save.setTag("multi_game_save");
        save.setMinHeight(dp(44));
        save.setBackground(GlassStyle.primary(this));
        clickable(save, () -> {
            GameCatalog.Game primary = chosenPrimary(main);
            if (primary == null || secondary.isEmpty()) {
                Toast.makeText(this, "请选择已安装的主游戏和至少一个次游戏", Toast.LENGTH_SHORT).show();
                return;
            }
            GameSelection selection = new GameSelection(primary, new java.util.ArrayList<>(secondary));
            GameCatalog.Game missing = selection.firstMissing(this);
            if (missing != null) {
                Toast.makeText(this, "请先安装或启用" + missing.name + "国际服", Toast.LENGTH_SHORT).show();
                return;
            }
            selection.save(preferences);
            clearPendingDiagnostics("cancelled",null);
            pendingGameId = null;
            if (!TunnelService.status().active()) syncSavedGame();
            dialog.dismiss();
            showSelectionEffectiveMessage();
            render();
        });
        body.addView(save);
        TextView cancel = centeredText("取消", 14, ThemePalette.current().muted, false);
        cancel.setMinHeight(dp(44));
        cancel.setTag("multi_game_cancel");
        clickable(cancel, dialog::dismiss);
        body.addView(cancel);
        dialog.setOnDismissListener(ignored -> onDismiss.run());
        styleSheet(dialog);
        dialog.show();
    }

    private GameCatalog.Game chosenPrimary(RadioGroup group) {
        View option = group.findViewById(group.getCheckedRadioButtonId());
        return option == null ? null : (GameCatalog.Game) option.getTag();
    }

    private void showSecondaryGames(LinearLayout choices, GameCatalog.Game primary, Set<GameCatalog.Game> selected) {
        choices.removeAllViews();
        for (GameCatalog.Game target : GameCatalog.ALL) {
            if (target == primary) continue;
            CheckBox option = new CheckBox(this);
            boolean installed = target.installed(this);
            if (!installed) selected.remove(target);
            styleGameOption(option, target, installed);
            option.setChecked(selected.contains(target));
            option.setOnCheckedChangeListener((button, checked) -> {
                if (checked) selected.add(target);
                else selected.remove(target);
            });
            LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(-1, -2);
            row.bottomMargin = dp(6);
            choices.addView(option, row);
        }
    }

    private void styleGameOption(CompoundButton option, GameCatalog.Game game, boolean installed) {
        ThemePalette palette = ThemePalette.current();
        int[] checked = {android.R.attr.state_checked};
        int[] disabled = {-android.R.attr.state_enabled};
        StateListDrawable background = new StateListDrawable();
        background.addState(checked, GlassStyle.surface(this, 12, GlassStyle.SELECTED));
        background.addState(new int[0], GlassStyle.surface(this, 12, GlassStyle.NORMAL));
        option.setBackground(background);
        option.setEnabled(installed);
        option.setText(game.name + (installed ? "" : " · 未安装"));
        option.setTextSize(14);
        option.setTextColor(new ColorStateList(new int[][]{disabled, {}}, new int[]{palette.muted, palette.text}));
        option.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        option.setMinHeight(dp(48));
        option.setPaddingRelative(dp(10), dp(6), dp(10), dp(6));
        option.setCompoundDrawablePadding(dp(10));

        int iconSize = dp(32);
        var artwork = RoundedBitmapDrawableFactory.create(getResources(),
                GameIconView.loadArtwork(getResources(), game.artwork, iconSize * 2));
        artwork.setCornerRadius(dp(8));
        artwork.setAlpha(installed ? 255 : 130);
        artwork.setBounds(0, 0, iconSize, iconSize);
        Drawable indicator = option.getButtonDrawable().mutate();
        option.setButtonDrawable((Drawable) null);
        indicator.setTintList(new ColorStateList(new int[][]{disabled, checked, {}},
                new int[]{palette.line, palette.accent, palette.muted}));
        indicator.setBounds(0, 0, dp(24), dp(24));
        option.setCompoundDrawablesRelative(artwork, null, indicator, null);
    }

    private void showSelectionEffectiveMessage() {
        if (TunnelService.status().active())
            Toast.makeText(this, "已保存，下次连接时生效", Toast.LENGTH_SHORT).show();
    }

    private void tools(LinearLayout parent) {
        compactHeader(parent,"小工具");
        View store=SoftUi.row(this,"supercell_store",ScStorePage.Destination.OFFICIAL.name,"通过当前加速线路访问 Supercell 商城",this::checkStoreConnection);store.setTag("sc_store_card");parent.addView(store);
        gap(parent,14);
        View points=SoftUi.row(this,"supercell_id",ScStorePage.Destination.POINTS.name,"通过当前加速线路访问 ID 奖励页面",()->checkStoreConnection(ScStorePage.Destination.POINTS));points.setTag("points_store_card");parent.addView(points);
        gap(parent,14);
        View support=SoftUi.row(this,"supercell_support",ScStorePage.Destination.SUPPORT.name,"通过当前加速线路访问玩家支持",()->checkStoreConnection(ScStorePage.Destination.SUPPORT));support.setTag("player_support_card");parent.addView(support);
        gap(parent,14);
        View ipPurity = SoftUi.row(this, "ippure_leaf", ScStorePage.Destination.IP_PURITY.name,
                "通过当前加速线路查询出口 IP 和纯净度",
                () -> checkStoreConnection(ScStorePage.Destination.IP_PURITY));
        ipPurity.setTag("ip_purity_card");
        parent.addView(ipPurity);
    }

    private void checkStoreConnection() {
        checkStoreConnection(ScStorePage.Destination.OFFICIAL);
    }

    private void checkStoreConnection(ScStorePage.Destination destination) {
        if (storeCheck != null) return;
        ScStoreDialog dialog = new ScStoreDialog(this,destination);
        storeCheck = dialog;
        dialog.setOnDismissListener(ignored -> {
            if (storeCheck == dialog) storeCheck = null;
        });
        dialog.display(ScStoreDialog.Mark.CHECKING, "检查网络中", null);
        dialog.show();
        connectionHandler.postDelayed(() -> showStoreConnection(dialog,destination), 220);
    }

    private void showStoreConnection(ScStoreDialog dialog,ScStorePage.Destination destination) {
        if (!resumed || storeCheck != dialog || !dialog.isShowing()) return;
        TunnelService.StoreConnection connection = TunnelService.storeConnection(this);
        if (connection == null) {
            showStoreConnectionFailure(dialog);
            return;
        }
        dialog.display(ScStoreDialog.Mark.SUCCESS, "连接成功", "已连接" + connection.routeName());
        connectionHandler.postDelayed(() -> {
            if (!resumed || storeCheck != dialog || !dialog.isShowing()) return;
            TunnelService.StoreConnection current = TunnelService.storeConnection(this);
            if (current == null) {
                showStoreConnectionFailure(dialog);
            } else if (!connection.sameSession(current)) {
                showStoreConnection(dialog,destination);
            } else {
                dialog.dismiss();
                startActivity(ScStoreActivity.open(this, current,destination));
            }
        }, 700);
    }

    private void showStoreConnectionFailure(ScStoreDialog dialog) {
        dialog.display(ScStoreDialog.Mark.FAILURE, "连接失败", "尚未连接到节点",
                new ScStoreDialog.Action("返回", dialog::dismiss));
    }

    private void updateMessageBadge(){
        int count=MessageHub.unread(this);if(notificationCount!=null){notificationCount.setText("");notificationCount.setContentDescription(count+" 条未读消息");notificationCount.setVisibility(count>0?View.VISIBLE:View.GONE);}
        if(updateCheck!=null){
            android.text.SpannableString label=new android.text.SpannableString(MessageHub.newer(MessageHub.snapshot(this).optJSONObject("release"))?"检查更新  ● 新版本":"检查更新");
            int dot=label.toString().indexOf('●');if(dot>=0)label.setSpan(new android.text.style.ForegroundColorSpan(ThemePalette.tonal(ThemePalette.C_FFF17D86)),dot,dot+1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);updateCheck.setText(label);
        }
    }
    private void fetchHub(boolean manual){
        if(manual)manualHubCheck=true;
        if(hubLoading){if(manual)Toast.makeText(this,"正在检查更新…",Toast.LENGTH_SHORT).show();return;}hubLoading=true;
        hubWorker.execute(()->{try{org.json.JSONObject data=MessageHub.fetch(this);runOnUiThread(()->{hubLoading=false;finishDashboardRefresh(false);if(isDestroyed()||isFinishing())return;hubReady=true;if(appUpdates!=null)appUpdates.reconcileAnnouncements();updateMessageBadge();});}catch(Exception e){runOnUiThread(()->{hubLoading=false;finishDashboardRefresh(true);if(manualHubCheck&&resumed){manualHubCheck=false;Toast.makeText(this,"检查失败，请稍后重试",Toast.LENGTH_SHORT).show();}});}});
    }

    private LinearLayout compactHeader(LinearLayout parent,String title) {
        TextView titleView=text(title,22,ThemePalette.current().text,true);titleView.setTag("page_title");
        LinearLayout heading=row();heading.setMinimumHeight(dp(40));heading.setClipChildren(false);heading.setClipToPadding(false);heading.addView(titleView,new LinearLayout.LayoutParams(0,-2,1));pageToolbar=heading;
        if("游戏加速".equals(title)){
            FrameLayout notification=new FrameLayout(this);notification.setTag("home_message_button");int fill=ThemePalette.current().dark?0xFF1C2432:0xFFFFFFFF;notification.setBackground(GlassStyle.gradient(this,100,new int[]{fill,fill},0,0));GlassStyle.softShadow(notification,ThemePalette.current().dark?2:6);
            IconView bell=new IconView(this,"envelope",ThemePalette.current().dark?0xFFF1F5FA:0xFF1F2937);bell.setTag("home_message_envelope");notification.addView(bell,new FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER));
            notificationCount=text("",1,ThemePalette.TRANSPARENT,false);notificationCount.setTag("home_unread_dot");notificationCount.setBackground(GlassStyle.gradient(this,100,new int[]{0xFFFF6376,0xFFFF6376},0,0));FrameLayout.LayoutParams dot=new FrameLayout.LayoutParams(dp(7),dp(7),Gravity.TOP|Gravity.END);dot.setMargins(0,dp(5),dp(5),0);notification.addView(notificationCount,dot);
            notification.setContentDescription("消息中心");notification.setFocusable(true);notification.setOnClickListener(v->startActivity(new Intent(this,MessageCenterActivity.class)));heading.addView(notification,new LinearLayout.LayoutParams(dp(40),dp(40)));gap(parent,16);updateMessageBadge();return heading;
        }
        gap(parent,16);
        return heading;
    }

    private void accountPage(String page) {
        startActivity(new Intent(this,AccountActivity.class).putExtra("page",page));
    }

    private String profileSnapshot() {
        org.json.JSONObject state = AccountClient.state(this);
        org.json.JSONObject account = state.optJSONObject("account");
        if (account == null) return null;
        org.json.JSONObject profile = state.optJSONObject("account_profile");
        return account.optString("email", "已登录") + "\n" + (profile == null ? "" : profile.toString());
    }

    private void syncProfile() {
        if (!resumed || profileContent == null || isFinishing() || isDestroyed() || !AccountClient.logged(this)) {
            if (profilePullRefresh != null) profilePullRefresh.finishRefresh();
            return;
        }
        // A gesture may show progress for a read already started on entry.
        if (profileLoading) return;
        profileLoading = true;
        profileWorker.execute(() -> {
            boolean succeeded = false;
            try {
                AccountClient.profile(this);
                succeeded = true;
            } catch (Exception ignored) {
                // The existing profile remains available if the read fails.
            }
            boolean result = succeeded;
            runOnUiThread(() -> finishProfileSync(result));
        });
    }

    private void finishProfileSync(boolean succeeded) {
        profileLoading = false;
        if (!resumed || profileContent == null || isFinishing() || isDestroyed()) return;
        boolean manual = profilePullRefresh!=null && profilePullRefresh.isRefreshing();
        if(profilePullRefresh!=null)profilePullRefresh.finishRefresh();
        String latestProfile = profileSnapshot();
        if (!java.util.Objects.equals(displayedProfile, latestProfile)) {
            displayedProfile = latestProfile;
            profileContent.removeAllViews();
            profile(profileContent);
            if(currentPage!=null)currentPage.header(pageToolbar);
        }
        if (manual && !succeeded) Toast.makeText(this, "刷新失败，请稍后重试", Toast.LENGTH_SHORT).show();
    }

    private void profile(LinearLayout parent) {
        compactHeader(parent,"我的");boolean logged=AccountClient.logged(this);org.json.JSONObject cached=logged?AccountClient.state(this).optJSONObject("account_profile"):null;org.json.JSONObject membership=cached==null?null:cached.optJSONObject("membership");int tier=membership==null?-1:membership.optInt("tier",-1);
        LinearLayout identity=card();identity.setTag("profile_identity");LinearLayout line=row();View avatar=AccountProfile.avatarView(this,52);avatar.setTag("profile_avatar");clickable(avatar,()->accountPage("profile"));line.addView(avatar,new LinearLayout.LayoutParams(dp(52),dp(52)));
        LinearLayout names=column();names.setTag("profile_identity_names");names.setPadding(dp(10),0,dp(8),0);TextView nick=text(logged?AccountProfile.nickname(this):"欢迎来到小哆啦",17,ThemePalette.current().text,true);nick.setTag("profile_nickname");nick.setMaxLines(2);names.addView(nick);TextView email=text(logged?AccountProfile.maskedEmail(this):"登录后同步账号与线路",12,ThemePalette.current().muted,false);email.setTag("profile_email");email.setPadding(0,dp(5),0,0);email.setSingleLine(true);email.setEllipsize(android.text.TextUtils.TruncateAt.END);names.addView(email);line.addView(names,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout actions=row();actions.setTag("profile_identity_actions");actions.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        FrameLayout edit=profileAction(logged?"编辑":"登录",false);edit.setTag("account_entry");clickable(edit,()->accountPage("profile"));actions.addView(edit,new LinearLayout.LayoutParams(-2,dp(48)));
        if(logged){FrameLayout exit=profileAction("退出",true);exit.setTag("account_logout");clickable(exit,()->new PaletteDialogBuilder(this).setTitle("退出登录？").setMessage("将停止加速并撤销本次会话").setNegativeButton("取消",null).setPositiveButton("退出",(d,w)->{TunnelService.disconnect(this);String owner=AccountClient.email(this);profileWorker.execute(()->{try{if(owner.equals(AccountClient.email(this)))AccountClient.logout(this);runOnUiThread(()->{if(!isDestroyed())render();});}catch(Exception e){runOnUiThread(()->Toast.makeText(this,"退出未完成，请稍后重试",Toast.LENGTH_SHORT).show());}});}).show());LinearLayout.LayoutParams exitParams=new LinearLayout.LayoutParams(-2,dp(48));exitParams.setMarginStart(dp(8));actions.addView(exit,exitParams);}
        boolean actionsBelow=getResources().getConfiguration().fontScale>1.3f||getResources().getConfiguration().screenWidthDp<360;
        if(!actionsBelow)line.addView(actions);identity.addView(line);
        if(actionsBelow){LinearLayout.LayoutParams actionParams=new LinearLayout.LayoutParams(-1,-2);actionParams.topMargin=dp(6);identity.addView(actions,actionParams);}
        parent.addView(identity);gap(parent,14);
        LinearLayout member=card();member.setTag("membership_card");member.setBackground(GlassStyle.memberCard(this,tier));int ink=GlassStyle.memberInk(tier);LinearLayout title=row();boolean memberLarge=getResources().getConfiguration().fontScale>1.3f;if(memberLarge)title.setOrientation(LinearLayout.VERTICAL);TextView label=text(tier==2?"SVIP 尊享会员":tier==1?"VIP 会员":"会员中心",21,ink,true);label.setTag("profile_member_title");title.addView(label,new LinearLayout.LayoutParams(memberLarge?-1:0,-2,memberLarge?0:1));TextView action=text("会员中心 ›",12,ink,false);title.addView(action);member.addView(title);gap(member,14);member.addView(text(SoftUi.membershipRemaining(membership),13,ink,false));clickable(member,()->startActivity(new Intent(this,MembershipActivity.class)));parent.addView(member);gap(parent,18);
        parent.addView(SoftUi.row(this,"key","卡密兑换",null,()->RedeemDialog.show(this,this::render)));gap(parent,10);
        parent.addView(SoftUi.row(this,"envelope","消息通知",null,()->startActivity(new Intent(this,MessageCenterActivity.class))));gap(parent,10);
        parent.addView(SoftUi.row(this,"chat","在线客服",null,()->startActivity(new Intent(this,SupportChatActivity.class))));gap(parent,10);
        LinearLayout pair=row();View devices=SoftUi.row(this,"devices","设备中心",null,()->accountPage("devices")),orders=SoftUi.row(this,"receipt","我的订单",null,()->accountPage("orders"));devices.setTag("profile_menu_0");orders.setTag("profile_menu_1");boolean large=getResources().getConfiguration().fontScale>1.3f||getResources().getConfiguration().screenWidthDp<360;if(large){pair.setOrientation(LinearLayout.VERTICAL);pair.addView(devices,new LinearLayout.LayoutParams(-1,-2));gap(pair,10);pair.addView(orders,new LinearLayout.LayoutParams(-1,-2));}else{pair.addView(devices,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMarginStart(dp(10));pair.addView(orders,lp);}parent.addView(pair);gap(parent,10);
        View settings=SoftUi.row(this,"settings","系统设置",null,()->accountPage("settings"));settings.setTag("profile_menu_2");parent.addView(settings);gap(parent,10);View about=SoftUi.row(this,"info","关于应用",null,()->navigate(3,2));about.setTag("profile_menu_3");parent.addView(about);
    }

    private void settings(LinearLayout parent) {
        backHeader(parent,"系统设置");parent.addView(SoftUi.appearance(this));gap(parent,14);
        parent.addView(SoftUi.row(this,"brush","主题与外观","颜色、底栏与字体",()->startActivity(new Intent(this,ThemeSettingsActivity.class))));gap(parent,14);
        parent.addView(SoftUi.row(this,"pulse","启动设置",null,()->accountPage("startup")));gap(parent,10);
        parent.addView(SoftUi.row(this,"repair","设备与连接修复",null,()->accountPage("recovery")));gap(parent,10);
        parent.addView(SoftUi.row(this,"log","日志与诊断",null,this::showLogs));gap(parent,10);parent.addView(SoftUi.row(this,"shield","账号与安全",null,()->accountPage("settings")));
    }

    private void about(LinearLayout parent) {
        backHeader(parent, "关于应用");
        LinearLayout version = card();
        LinearLayout brand = row();
        ImageView brandIcon = new ImageView(this);
        if(ThemePalette.current().dark)brandIcon.setImageDrawable(GlassStyle.brandIcon(this));else brandIcon.setImageResource(R.drawable.ic_launcher);
        brandIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        brand.addView(brandIcon, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView brandName = text("小哆啦 · 游戏加速", 20, ThemePalette.current().text, true);
        brandName.setPadding(dp(12), 0, 0, 0);
        brand.addView(brandName, new LinearLayout.LayoutParams(0, -2, 1));
        version.addView(brand);
        TextView number = text(VERSION, 14, ThemePalette.current().accent, false);
        number.setPadding(0, dp(12), 0, 0);
        version.addView(number);
        TextView scope = text("Supercell 国际服\n安全加密连接 · 单游戏加速\n支持专属游戏主题与在线客服", 13, ThemePalette.current().muted, false);
        scope.setPadding(0, dp(14), 0, 0);
        scope.setLineSpacing(dp(4), 1);
        version.addView(scope);
        gap(version,12);
        updateCheck=text("检查更新",15,ThemePalette.current().accent,true);
        updateCheck.setMinHeight(dp(48));
        updateCheck.setGravity(Gravity.CENTER_VERTICAL);
        updateCheck.setOnClickListener(v->fetchHub(true));
        LinearLayout updateRow=row();updateRow.addView(SoftUi.badge(this,"refresh"));updateCheck.setPadding(dp(12),0,dp(8),0);updateRow.addView(updateCheck,new LinearLayout.LayoutParams(0,-2,1));updateRow.addView(icon("chevron",18,ThemePalette.current().muted));clickable(updateRow,()->fetchHub(true));version.addView(updateRow);
        updateMessageBadge();
        parent.addView(version);
        gap(parent, 16);
        LinearLayout permissions = card();
        permissions.setPadding(dp(16), 0, dp(12), 0);
        permissions.addView(menuRow("shield", "权限说明", "网络、VPN 授权及连接通知",
                () -> showMessage("权限说明", "使用网络与网络状态权限；连接时由系统请求 VPN 授权，并显示前台连接通知。仅查询部落冲突、皇室战争、荒野乱斗三款国际服是否安装，不扫描全部应用。\n\n设备密钥与接入凭证经 Android Keystore 加密存储，自选头像通过系统照片选择器读取，不申请全盘存储或定位权限。Android 每个用户只能运行一个活动 VPN。\n\n第三方组件许可见 docs/THIRD-PARTY-NOTICES.md。")));
        parent.addView(permissions);
        gap(parent, 24);
        parent.addView(text("本应用为独立项目，与 Supercell 无官方关联。\n\n可在小工具中通过加速线路访问 Supercell 官方商店。", 12, ThemePalette.current().muted, false));
    }

    private View navigation() {
        if(bottomBar==null){bottomBar=new FloatingTabBar(this,tab,index->{navigate(index,0);return true;});bottomBar.setTag("bottom_nav");}
        bottomBar.select(tab);return bottomBar;
    }

    private void chooseRoute(){if(routeSheet!=null)routeSheet.close();routeSheet=new RouteSheet(this,()->{if(!isDestroyed())render();});routeSheet.show();}

    private boolean hasConnectionIdentity() {
        return AccountClient.logged(this) && AccountClient.state(this).has("account_device_id");
    }

    private GameCatalog.Game selectedGame() { return GameCatalog.ALL[game]; }

    private boolean syncSavedGame() {
        int saved = GameCatalog.index(GameSelection.savedPrimary(preferences).id);
        if (saved == game) return false;
        game = saved;
        ThemePalette.reload(this);
        return true;
    }

    private void chooseGame(int index) {
        if (index==game) { navigate(0,0); return; }
        Runnable select=() -> {
            clearPendingDiagnostics("cancelled",null);
            pendingGameId=null;
            if (TunnelService.status().active()) TunnelService.disconnect(this);
            game=index;
            preferences.edit().putInt("game",game).putString("game_id",selectedGame().id).apply();
            ThemePalette.reload(this);
            record("选择游戏："+selectedGame().name+" / "+REGION);
            navigate(0,0);
        };
        if (!TunnelService.status().active()) { select.run(); return; }
        Dialog dialog=sheet("切换游戏", "切换游戏将停止当前加速，当前游戏可能断开连接。");
        LinearLayout body=dialogBody(dialog);
        TextView confirm=text("停止并切换",16,ThemePalette.current().accent,true);
        confirm.setTag("confirm_game_switch"); confirm.setMinHeight(dp(48));
        clickable(confirm,() -> { dialog.dismiss(); select.run(); }); body.addView(confirm);
        addClose(body,dialog,"取消"); styleSheet(dialog); dialog.show();
    }

    private void maybeAutomaticallyOpenGame() {
        if (!resumed || isFinishing() || isDestroyed() || overlayGuide!=null || appUpdates!=null&&appUpdates.showing()) return;
        TunnelService.Snapshot status=TunnelService.status();
        if (TunnelService.claimAutomaticGameLaunch(this,selectedGame(),status.generation,autoLaunchOwner))
            openGame(true);
    }

    private void openGame() { openGame(false); }
    private void openGame(boolean automatic) {
        GameCatalog.Game target=selectedGame();
        TunnelService.Snapshot status=TunnelService.status();
        if (!status.connectedTo(target)) {
            if (automatic) TunnelService.releaseAutomaticGameLaunch(autoLaunchOwner,status.generation,true);
            updateHomeState(); return;
        }
        if (!target.installed(this)) {
            TunnelService.disconnect(this); updateHomeState();
            showMessage("未检测到国际服","请安装或启用"+target.name+"国际服。"); return;
        }
        Intent launch=getPackageManager().getLaunchIntentForPackage(target.packageName);
        if (launch==null) {
            if (automatic) TunnelService.releaseAutomaticGameLaunch(autoLaunchOwner,status.generation,true);
            showMessage("无法打开游戏","未找到游戏启动入口，请检查游戏是否已启用。"); return;
        }
        if (!TunnelService.status().connectedTo(target) || TunnelService.status().generation!=status.generation) return;
        if (overlayGuide!=null) overlayGuide.close();
        overlayGuide=new OverlayPermissionGuide(this,false,() -> {
            boolean retry=false;
            try {
                if (!automatic) launchGame(target,status.generation);
                else if (StartupSettings.autoLaunchGame(this)) {
                    if (TunnelService.automaticGameLaunchReady(autoLaunchOwner,status.generation))
                        launchGame(target,status.generation);
                    else retry=true; // A temporary Phoenix outage must not start the game into a dead path.
                }
            } finally {
                if (automatic) TunnelService.releaseAutomaticGameLaunch(autoLaunchOwner,status.generation,!retry);
                overlayGuide=null;
            }
        });
        overlayGuide.start();
    }

    private void launchGame(GameCatalog.Game target,long generation) {
        TunnelService.Snapshot current=TunnelService.status();
        if (!current.connectedTo(target) || current.generation!=generation) return;
        Intent launch=getPackageManager().getLaunchIntentForPackage(target.packageName);
        if (launch==null || !target.installed(this)) return;
        try {
            startActivity(launch); TunnelService.gameOpened(target.id,generation);
            record("打开游戏："+target.name);
        }
        catch (android.content.ActivityNotFoundException | SecurityException error) {
            showMessage("无法打开游戏","系统未能打开游戏，请检查安装状态后重试。");
        }
    }

    private void toggleConnection() {
        if (TunnelService.status().phase==TunnelService.Phase.STOPPING) return;
        if (TunnelService.status().active()) {
            clearPendingDiagnostics("cancelled",null);
            pendingGameId=null;
            TunnelService.disconnect(this); record("停止游戏连接"); updateHomeState(); return;
        }
        clearPendingDiagnostics("cancelled",null);
        // A new attempt can fail before the service even receives an intent.
        if (TunnelService.status().phase==TunnelService.Phase.FAILED) {
            TunnelService.clearLastFailure();
            updateHomeState();
        }
        ConnectionDiagnostics.Trace trace=ConnectionDiagnostics.begin(this);
        GameSelection selection = GameSelection.read(preferences, selectedGame());
        GameCatalog.Game missing = selection.firstMissing(this);
        if (missing != null) {
            trace.record("failed",ConnectionDiagnostics.fields("reason","game_missing"));
            showMessage("未检测到国际服", "请先安装或启用" + missing.name + "国际服，再开始连接。");
            return;
        }
        if (!hasConnectionIdentity()) { trace.record("cancelled",ConnectionDiagnostics.fields()); startActivity(new Intent(this,AccountActivity.class)); return; }
        if (AccountClient.selected(this).isEmpty()) { trace.record("cancelled",ConnectionDiagnostics.fields()); startActivity(new Intent(this,RoutesActivity.class)); return; }
        pendingDiagnostics=trace;
        pendingGameId=selectedGame().id;
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 102);
            return;
        }
        prepareVpn();
    }

    private boolean pendingMatches() {
        return selectedGame().id.equals(pendingGameId) && selectedGame().installed(this)
                && hasConnectionIdentity() && !TunnelService.status().active();
    }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code == 102 && pendingMatches()) prepareVpn();
    }
    private void prepareVpn() {
        if (!pendingMatches()) { clearPendingDiagnostics("cancelled",null); pendingGameId=null; return; }
        Intent consent = VpnService.prepare(this);
        if (consent != null) startActivityForResult(consent, 101);
        else startPendingConnection();
    }
    private void startPendingConnection() {
        if (pendingMatches()) {
            GameSelection selection = GameSelection.read(preferences, selectedGame());
            GameCatalog.Game missing = selection.firstMissing(this);
            if (missing == null) {
                if (pendingDiagnostics!=null) pendingDiagnostics.record("vpn_allowed",ConnectionDiagnostics.fields());
                TunnelService.connect(this, selection, pendingDiagnostics);
                pendingDiagnostics=null;
                record("启动" + selectedGame().name + "国际服连接");
            } else {
                failPendingConnection("game_missing","未检测到国际服","请先安装或启用" + missing.name + "国际服。");
            }
        }
        clearPendingDiagnostics("cancelled",null);
        pendingGameId=null; updateHomeState();
    }
    private void clearPendingDiagnostics(String code,String reason) {
        if (pendingDiagnostics!=null) pendingDiagnostics.record(code,ConnectionDiagnostics.fields("reason",reason));
        pendingDiagnostics=null;
    }
    private void failPendingConnection(String reason,String title,String message) {
        clearPendingDiagnostics("failed",reason);
        showMessage(title,message);
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (overlayGuide!=null && overlayGuide.result(requestCode)) return;
        if (requestCode == 101) {
            if (resultCode == RESULT_OK) startPendingConnection();
            else {
                if (pendingGameId!=null) failPendingConnection("vpn_denied","VPN 授权未通过","请在下次加速时允许建立 VPN 连接。");
                pendingGameId=null;
                updateHomeState();
            }
        }
    }

    private void updateModes(TunnelService.Snapshot state,boolean connected){
        if(modePills==null)return;String description=connected?state.message:"";String signature=state.phase+":"+description;if(signature.equals(modeSignature))return;modeSignature=signature;modePills.removeAllViews();
        java.util.ArrayList<String> modes=new java.util.ArrayList<>();
        if(connected){if(description.contains("不死鸟"))modes.add("不死鸟护航");else if(description.contains("中转"))modes.add("中转护航");else if(description.contains("优化"))modes.add("通道优化中");else if(description.contains("直连"))modes.add("直连通道");if(description.contains("双通道"))modes.add("双通道");}
        for(String mode:modes){TextView pill=badge(mode,ThemePalette.current().accent);pill.setTextSize(11);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(dp(4),dp(5),dp(4),dp(2));modePills.addView(pill,lp);}modePills.setVisibility(modes.isEmpty()?View.GONE:View.VISIBLE);
    }
    private void updateHomeState() {
        if (accelerationButton == null) return;
        TunnelService.Snapshot status = TunnelService.status();
        boolean stopping=status.phase==TunnelService.Phase.STOPPING;
        boolean warming=status.phase==TunnelService.Phase.WARMING_UP;
        boolean connecting = status.phase == TunnelService.Phase.CONNECTING || warming || stopping;
        boolean connected = status.connectedTo(selectedGame());
        GameSelection active = status.active() ? TunnelService.activeGames()
                : GameSelection.read(preferences, GameSelection.savedPrimary(preferences));
        int secondaryCount = active == null ? 0 : active.secondary().size();
        homeGameHint.setText(secondaryCount > 0 ? REGION + " · " + (connected ? "同时加速 " : "另选 ") + secondaryCount + " 款次游戏"
                : REGION + (selectedGame().installed(this) ? " · 已安装" : " · 未安装"));
        
        homeGameAction.setContentDescription(connected?"打开"+selectedGame().name+"国际服":connecting?"连接中，点击取消":"开始加速");
        homeGameCard.setClickable(false);
        homeGameCard.setContentDescription("当前游戏 "+selectedGame().name+" 国际服");
        DemoConnection.State visual = stopping ? DemoConnection.State.STOPPING : connecting ? DemoConnection.State.CONNECTING
                : connected ? DemoConnection.State.CONNECTED : DemoConnection.State.IDLE;
        accelerationButton.setState(visual);
        accelerationButton.setHostActive(resumed && tab == 0 && launchSplash==null);
        TunnelService.TrafficSnapshot traffic=TunnelService.traffic();
        if(trafficRates!=null)trafficRates.setText(String.format(Locale.ROOT,"↑%.1fK ↓%.1fK",traffic.up()/1024d,traffic.down()/1024d));
        updateModes(status,connected);
        if(networkWave!=null){
            networkWave.setActive(connected||status.phase==TunnelService.Phase.CONNECTING||warming);
            networkWave.setThroughput(traffic.up(),traffic.down());networkWave.setHostActive(resumed&&tab==0&&launchSplash==null);
        }
        homeStatus.setText(stopping ? "正在停止连接" : status.startupNotice != 0 ? getString(status.startupNotice)
                : warming ? "正在检测出口 IP 与通道稳定度..."
                : connecting ? "正在建立加速通道..." : connected ? (status.message.isEmpty()?"加速已就绪":status.message)
                : status.phase == TunnelService.Phase.FAILED ? "连接失败" : "尚未连接");
        homeStatus.setVisibility(connecting||status.phase==TunnelService.Phase.FAILED?View.VISIBLE:View.INVISIBLE);
        homeStatus.setTextColor(status.startupNotice != 0 ? ThemePalette.WARNING
                : status.active() ? ThemePalette.current().accent : ThemePalette.current().muted);
        homeStatusDot.setBackground(shape(status.active() ? ThemePalette.current().accent : ThemePalette.current().muted, 5, ThemePalette.TRANSPARENT));
        homeHint.setText(connected ? getString(status.maintenanceWarning?R.string.overlay_home_maintenance:R.string.overlay_home_connected)
                : stopping ? "正在停止旧隧道\n请稍候" : warming ? "点击可取消连接\n正在验证隧道内往返与真实出口"
                : connecting ? "点击可取消连接\n"+status.message
                : status.phase == TunnelService.Phase.FAILED ? (status.message.contains("此游戏")
                        ? "请先升级主平台\n当前平台未支持此游戏" : status.message+"\n点击重试")
                : getString(R.string.overlay_home_idle));
        homeHint.setTextColor(status.maintenanceWarning || status.phase == TunnelService.Phase.FAILED ? ThemePalette.ERROR : ThemePalette.current().muted);
        homeHint.setVisibility(status.phase==TunnelService.Phase.FAILED?View.VISIBLE:View.GONE);
        String currentRoute=preferences.getString("forwarding_route_name","选择线路");
        if (homeRouteName != null) {
            String displayName = FlagView.name(currentRoute);
            if (!homeRouteName.getText().toString().equals(displayName)) homeRouteName.setText(displayName);
            homeRouteFlag.setRoute(currentRoute);
        }
        ProbeRunner.Snapshot quality=ProbeRunner.status();
        if (metricStatus != null) {
            metricStatus.setText(connected?(status.message.contains("不死鸟")?"不死鸟护航":status.message.contains("中转")?"中转护航":status.message.contains("优化")?"通道优化中":"加速护航"):connecting?"通道优化中":"未连接");
            metricStatus.setTextColor(connected?ThemePalette.current().text:ThemePalette.current().muted);metricStatus.setContentDescription(status.message+"，"+quality.metrics.state+"，出口 IP："+quality.exit);
            String[] values={quality.metrics.latency,quality.metrics.jitter,quality.metrics.loss};
            for (int i=0;i<3;i++) if (metricValues[i]!=null) metricValues[i].setText(metricReading(values[i],i));

        }
    }

    private void showLogs() {
        startActivity(new Intent(this,LogsActivity.class));
    }

    private void showMessage(String title, String message) {
        Dialog dialog = sheet(title, null);
        LinearLayout body = dialogBody(dialog);
        TextView copy = text(message, 14, ThemePalette.current().muted, false);
        copy.setLineSpacing(dp(5), 1);
        copy.setTextIsSelectable(true);
        body.addView(copy);
        addClose(body, dialog, "知道了");
        styleSheet(dialog);
        dialog.show();
    }

    private Dialog sheet(String title, String subtitle) {
        Dialog dialog = new MotionDialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll = new ElasticScrollView(this);
        LinearLayout body = column();
        body.setPadding(dp(22), dp(20), dp(22), dp(26));
        body.setBackground(shape(ThemePalette.current().surface, 22, ThemePalette.current().line));
        body.addView(text(title, 21, ThemePalette.current().text, true));
        gap(body, 14);
        if (subtitle != null) {
            TextView hint = text(subtitle, 12, ThemePalette.current().muted, false);
            hint.setLineSpacing(dp(4), 1);
            body.addView(hint);
            gap(body, 14);
        }
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        dialog.setContentView(scroll);
        dialog.findViewById(android.R.id.content).setTag(body);
        dialog.setCanceledOnTouchOutside(true);
        return dialog;
    }

    private LinearLayout dialogBody(Dialog dialog) {
        return (LinearLayout) dialog.findViewById(android.R.id.content).getTag();
    }

    private void addClose(LinearLayout body, Dialog dialog, String label) {
        gap(body, 20);
        TextView close = centeredText(label, 15, ThemePalette.current().bg, true);
        close.setPadding(dp(12), dp(15), dp(12), dp(15));
        close.setBackground(GlassStyle.primary(this));close.setTextColor(ThemePalette.current().onAccent);
        close.setOnClickListener(view -> dialog.dismiss());
        close.setFocusable(true);
        body.addView(close, new LinearLayout.LayoutParams(-1, -2));
    }

    private void styleSheet(Dialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams parameters = window.getAttributes();
        parameters.width = Math.min(getResources().getDisplayMetrics().widthPixels - dp(24), dp(480));
        parameters.height = -2;
        parameters.gravity = Gravity.BOTTOM;
        parameters.y = dp(12);
        parameters.dimAmount = .65f;
        window.setAttributes(parameters);
        window.getDecorView().setSystemUiVisibility(0);
    }

    private LinearLayout menuRow(String symbol, String title, String subtitle, Runnable action) {
        LinearLayout line = row();
        line.setMinimumHeight(dp(subtitle==null?58:70));
        line.setPadding(0, dp(12), 0, dp(12));
        line.addView(SoftUi.badge(this,symbol));
        LinearLayout names = column();
        names.setPadding(dp(12), 0, dp(8), 0);
        names.addView(text(title, 15, ThemePalette.current().text, true));
        if (subtitle != null) {
            TextView hint = text(subtitle, 12, ThemePalette.current().muted, false);
            hint.setPadding(0, dp(6), 0, 0);
            names.addView(hint);
        }
        line.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        line.addView(icon("chevron", 18, ThemePalette.current().muted));
        clickable(line, action);
        return line;
    }

    private View gameTile(int index, int size) {
        GameIconView tile=new GameIconView(this);
        GameCatalog.Game target=GameCatalog.ALL[index];
        tile.setArtwork(target.artwork);
        tile.setScaleType(ImageView.ScaleType.CENTER_CROP);
        tile.setBackground(shape(target.color,12,ThemePalette.TRANSPARENT));
        tile.setClipToOutline(true);
        tile.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return tile;
    }

    private FrameLayout profileAction(String value,boolean destructive){
        ThemePalette palette=ThemePalette.current();
        int ink=destructive?ThemePalette.ERROR:"登录".equals(value)?palette.accent:palette.muted;
        int fill=ThemePalette.mix(palette.surface,destructive?ThemePalette.ERROR:palette.muted,palette.dark?.16f:destructive?.065f:.025f);
        TextView label=homeText(value,12,ink,true);label.setTag(destructive?"account_logout_label":"account_entry_label");label.setIncludeFontPadding(false);label.setGravity(Gravity.CENTER);label.setMaxLines(1);label.setHorizontallyScrolling(false);label.setPadding(dp(10),0,dp(10),0);label.setMinWidth(dp(54));
        int visualHeight=Math.max(dp(30),(int)Math.ceil(label.getPaint().getFontMetrics().descent-label.getPaint().getFontMetrics().ascent)+dp(10));
        label.setBackground(GlassStyle.gradient(this,visualHeight/getResources().getDisplayMetrics().density/2,new int[]{fill,fill},destructive?0:palette.line,destructive?0:.75f));
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout target=new FrameLayout(this);target.setMinimumHeight(dp(48));target.setContentDescription(destructive?"退出登录":"编辑".equals(value)?"编辑资料":"登录账号");
        target.addView(label,new FrameLayout.LayoutParams(-2,visualHeight,Gravity.CENTER));
        target.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName("android.widget.Button");}});
        return target;
    }

    private TextView badge(String value, int color) {
        TextView badge = centeredText(value, 11, color, true);
        badge.setPadding(dp(9), dp(5), dp(9), dp(5));
        badge.setBackground(GlassStyle.pill(this,color));
        return badge;
    }

    private LinearLayout card() {
        LinearLayout card = column();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(GlassStyle.surface(this,20,GlassStyle.NORMAL));card.setElevation(dp(2));
        return card;
    }

    private void section(LinearLayout parent, String name) {
        TextView label = text(name, 12, ThemePalette.current().muted, true);
        label.setPadding(dp(2), 0, 0, dp(10));
        parent.addView(label);
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private LinearLayout row() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.HORIZONTAL);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    @SuppressLint("InlinedApi") // LineBreaker's int 0 is inlined; setBreakStrategy exists since API 23.
    private TextView text(String value, float size, int color, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setIncludeFontPadding(false);
        text.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        // This compile-time int is inlined; simple wrapping itself is available on API 23+.
        text.setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE);
        return text;
    }

    private TextView centeredText(String value, float size, int color, boolean bold) {
        TextView text = text(value, size, color, bold);
        text.setGravity(Gravity.CENTER);
        return text;
    }

    @SuppressLint("InlinedApi") // The wrapping constant is an inlined API 23-compatible int.
    private int reservedTextHeight(TextView template, String[] samples, int width, int lines) {
        if (lines > 1) {
            for (String sample : samples) {
                android.text.Layout layout = android.text.StaticLayout.Builder.obtain(sample, 0, sample.length(),
                        template.getPaint(), Math.max(dp(60), width))
                        .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE).build();
                lines = Math.max(lines, layout.getLineCount());
            }
            template.setLines(lines);
        }
        // Measure real CJK fallback glyphs, not the Latin metrics of an empty TextView.
        TextView probe = new TextView(this);
        probe.setTypeface(template.getTypeface());
        probe.setTextSize(TypedValue.COMPLEX_UNIT_PX, template.getTextSize());
        probe.setIncludeFontPadding(template.getIncludeFontPadding());
        probe.setLineSpacing(template.getLineSpacingExtra(), template.getLineSpacingMultiplier());
        probe.setPadding(template.getPaddingLeft(), template.getPaddingTop(),
                template.getPaddingRight(), template.getPaddingBottom());
        probe.setLines(lines);
        probe.setHorizontallyScrolling(false);
        probe.setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE);
        // A measured detached TextView also needs params before setText can relayout it.
        probe.setLayoutParams(new LinearLayout.LayoutParams(Math.max(dp(60), width), -2));
        int height = 0;
        for (String sample : samples) {
            probe.setText(sample);
            probe.measure(View.MeasureSpec.makeMeasureSpec(Math.max(dp(60), width), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            height = Math.max(height, probe.getMeasuredHeight());
        }
        return height;
    }

    private View icon(String name, int size, int color) {
        IconView view = new IconView(this, name, color);
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return view;
    }

    private GradientDrawable shape(int color, int radius, int border) {
        if(ThemePalette.current().dark&&color==ThemePalette.current().surface)return (GradientDrawable)GlassStyle.surface(this,radius,GlassStyle.NORMAL);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        if (border != ThemePalette.TRANSPARENT) shape.setStroke(dp(1), border);
        return shape;
    }

    private void clickable(View view, Runnable action) {
        view.setFocusable(true);
        view.setClickable(true);
        view.setForeground(new RippleDrawable(ColorStateList.valueOf(ThemePalette.tonal(ThemePalette.C_2052E2BC)),
                null, shape(ThemePalette.current().text, 12, ThemePalette.TRANSPARENT)));
        view.setOnClickListener(clicked -> action.run());
    }

    private void divider(LinearLayout parent, int margin) {
        View divider = new View(this);
        divider.setBackgroundColor(ThemePalette.current().line);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, dp(1));
        size.topMargin = dp(margin);
        size.bottomMargin = dp(margin);
        parent.addView(divider, size);
    }

    private void gap(LinearLayout parent, int size) {
        parent.addView(new View(this), new LinearLayout.LayoutParams(1, dp(size)));
    }

    private int contentWidth() {
        return dp(getResources().getConfiguration().screenWidthDp - 44);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void record(String value) {
        LocalOperationLog.record(value);
    }
}


