package cn.xiaoduola.gameboost;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ServiceWorkerController;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import androidx.webkit.WebStorageCompat;
import androidx.webkit.WebViewFeature;

/** An official storefront whose WebView and network binding live in a dedicated app process. */
public final class ScStoreActivity extends Activity {
    @Override protected void attachBaseContext(android.content.Context base){super.attachBaseContext(UiTypography.wrap(base));}
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN){dockGesture=bottomDock!=null&&bottomDock.suppressesPress(event);browserGesture=!dockGesture&&insideBrowser(event);}
        if(browserGesture||dockGesture)UiMotion.clear(getWindow().getDecorView());else UiMotion.touch(this,event);
        boolean handled=super.dispatchTouchEvent(event);
        if(event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL){browserGesture=false;dockGesture=false;}
        return handled;
    }
    @Override public void finish(){super.finish();UiMotion.closed(this);}

    private static final long STATUS_INTERVAL_MS = 600;
    private static final long STATUS_TIMEOUT_MS = 1800;
    private static final String LOGIN_VISITED = "login_visited";
    private static final String RESET_OFFERED = "reset_offered";
    private static final String FULLSCREEN = "store_fullscreen";
    private static final int ARROW_TARGET_DP = SoftUi.BACK_SIZE;
    private static final int HEADER_START_DP = 18;
    private static final int HEADER_END_DP = 18;
    private static boolean profileConfigured;
    private static boolean clearing;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Messenger statusReceiver = new Messenger(new Handler(Looper.getMainLooper(), this::connectionReply));
    private Messenger statusSource;
    private ConnectivityManager connectivity;
    private Network boundNetwork;
    private long boundGeneration;
    private long lastReply;
    private int requestId;
    private int lastResponse;
    private boolean watching;
    private boolean ready;
    private boolean loadRequested = true;
    private boolean resetFailed;
    private boolean loginVisited;
    private boolean resetOffered;
    private boolean fullscreen;
    private SharedPreferences session;
    private LinearLayout root;
    private View storeTitle;
    private View storeHeader;
    private View addressBar;
    private FrameLayout fullscreenButton;
    private IconView fullscreenIcon;
    private TextView fullscreenLabel;
    private StoreDockLayout bottomDock;
    private FrameLayout content;
    private LinearLayout statePanel;
    private TextView domain;
    private TextView networkLabel;
    private TextView stateMessage;
    private ImageView loadingBrand;
    private ProgressBar loadingProgress;
    private boolean awaitingFirstPaint;
    private boolean browserGesture;
    private boolean dockGesture;
    private Button retry;
    private Button manualReset;
    private WebView browser;
    private String pageUrl;
    private ScStorePage.Destination destination=ScStorePage.Destination.OFFICIAL;
    private int pageGeneration;
    private String pageHttp403;
    private ScStoreDialog resetDialog;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (SystemClock.elapsedRealtime() - lastReply > STATUS_TIMEOUT_MS) connectionLost();
            requestConnection();
            handler.postDelayed(this, STATUS_INTERVAL_MS);
        }
    };
    private final ConnectivityManager.NetworkCallback vpnCallback = new ConnectivityManager.NetworkCallback() {
        @Override public void onLost(Network network) {
            handler.post(() -> {
                if (!isDestroyed() && network.equals(boundNetwork)) connectionLost();
            });
        }
    };

    static Intent open(Context context, TunnelService.StoreConnection connection) {
        return open(context,connection,ScStorePage.Destination.OFFICIAL);
    }

    static Intent open(Context context, TunnelService.StoreConnection connection, ScStorePage.Destination destination) {
        return new Intent(context, ScStoreActivity.class)
                .putExtra(ScStorePage.DESTINATION_EXTRA,destination.key)
                .putExtra("status_source", TunnelService.storeConnectionSource(context))
                .putExtra("generation", connection.generation());
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        destination=ScStorePage.Destination.fromKey(getIntent().getStringExtra(ScStorePage.DESTINATION_EXTRA));
        session = getSharedPreferences("sc_store", MODE_PRIVATE);
        loginVisited = session.getBoolean(LOGIN_VISITED, false);
        resetOffered = session.getBoolean(RESET_OFFERED, false);
        connectivity = getSystemService(ConnectivityManager.class);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        buildPage();
        if (state != null && state.getBoolean(FULLSCREEN)) setFullscreen(true);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBackInStore);
        }
        if (!profileConfigured) {
            try {
                // API 26–27 have one WebView directory per app. This is the sole WebView process.
                if (Build.VERSION.SDK_INT >= 28) WebView.setDataDirectorySuffix("sc_store");
                profileConfigured = true;
            } catch (RuntimeException | LinkageError error) {
                manualReset.setVisibility(View.GONE);
                showState("无法初始化" + (destination.usesSupercellLogin() ? "商店网页" : "网页") + "，请检查系统 WebView。", false);
                return;
            }
        }
        startWatching();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!profileConfigured) return;
        setIntent(intent);
        pauseBrowser();
        destination=ScStorePage.Destination.fromKey(intent.getStringExtra(ScStorePage.DESTINATION_EXTRA));
        if(storeTitle instanceof TextView title)title.setText(destination.title);
        domain.setText(destination.host);
        updateResetButton();
        loadRequested = true;
        startWatching();
    }

    @SuppressWarnings("deprecation") // The typed Parcelable overload requires API 33.
    private void startWatching() {
        statusSource = getIntent().getParcelableExtra("status_source");
        boundGeneration = getIntent().getLongExtra("generation", -1);
        lastReply = SystemClock.elapsedRealtime();
        lastResponse = requestId;
        if (!watching) {
            connectivity.registerNetworkCallback(new NetworkRequest.Builder()
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .addTransportType(NetworkCapabilities.TRANSPORT_VPN).build(), vpnCallback);
            watching = true;
        }
        handler.removeCallbacks(poll);
        handler.post(poll);
    }

    private void requestConnection() {
        if (statusSource == null) {
            connectionLost();
            return;
        }
        Message request = Message.obtain(null, ++requestId);
        request.replyTo = statusReceiver;
        try { statusSource.send(request); }
        catch (RemoteException ignored) { connectionLost(); }
    }

    @SuppressWarnings("deprecation")
    private boolean connectionReply(Message message) {
        if (isDestroyed() || message.what <= lastResponse) return true;
        lastResponse = message.what;
        lastReply = SystemClock.elapsedRealtime();
        Bundle result = message.peekData();
        Network network = result == null ? null : result.getParcelable("network");
        NetworkCapabilities caps = network == null ? null : connectivity.getNetworkCapabilities(network);
        if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
            connectionLost();
            return true;
        }
        long generation = result.getLong("generation");
        if (generation != boundGeneration || (boundNetwork != null && !boundNetwork.equals(network))) {
            connectionLost();
            boundGeneration = generation;
        }
        if (!ready && !connectivity.bindProcessToNetwork(network)) {
            connectionLost();
            return true;
        }
        boundNetwork = network;
        ready = true;
        displayNetwork();
        if (loadRequested && browser == null && !clearing && !resetFailed) loadStore();
        return true;
    }

    private void connectionLost() {
        ready = false;
        loadRequested = false;
        displayNetwork();
        pauseBrowser();
        if (!clearing && !resetFailed) showState("加速连接已断开，请连接节点后重试。", true);
    }

    void applyPalette(){
        if(root==null)return;ThemeApplication.systemBars(this);retintShell(root);if(storeTitle instanceof TextView title)title.setTextColor(ThemePalette.current().text);if(domain!=null)domain.setTextColor(ThemePalette.current().text);if(stateMessage!=null)stateMessage.setTextColor(ThemePalette.current().text);root.setBackground(GlassStyle.background(this));addressBar.setBackground(GlassStyle.surface(this,28,GlassStyle.NORMAL));GlassStyle.softShadow(addressBar,10);
        for(Button button:new Button[]{manualReset,retry})if(button!=null){button.setTextColor(ThemePalette.current().accent);button.setBackground(GlassStyle.pill(this,ThemePalette.current().accent));}
        getWindow().setBackgroundDrawable(GlassStyle.background(this));statePanel.setBackground(GlassStyle.background(this));loadingBrand.setImageDrawable(GlassStyle.brandIcon(this));loadingProgress.setIndeterminateTintList(ColorStateList.valueOf(ThemePalette.current().accent));fullscreenButton.setBackground(GlassStyle.inset(this,24));if(browser!=null)browser.setBackgroundColor(ThemePalette.current().bg);new PaletteWidgets().apply(root);bottomDock.applyPalette();displayNetwork();
    }
    private void retintShell(View view){if(view instanceof android.webkit.WebView)return;if("floating_back_surface".equals(view.getTag())){int color=ThemePalette.current().dark?0xFF1C2432:0xFFFFFFFF;view.setBackground(GlassStyle.gradient(this,SoftUi.BACK_DISC/2f,new int[]{color,color},0,0));GlassStyle.softShadow(view,ThemePalette.current().dark?2:5);}if(view instanceof TextView text)text.setTextColor(ThemePalette.current().text);if(view instanceof IconView icon)icon.setColor(ThemePalette.current().text);if(view instanceof android.view.ViewGroup group)for(int i=0;i<group.getChildCount();i++)retintShell(group.getChildAt(i));}
    private void displayNetwork() {
        networkLabel.setText(ready ? "VPN 已连接" : "VPN 未连接");
        networkLabel.setTextColor(ready ? ThemePalette.current().accent : ThemePalette.current().text);
    }

    @SuppressWarnings("deprecation")
    private void buildPage() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(GlassStyle.background(this));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                int areas = fullscreen ? WindowInsets.Type.ime()
                        : WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime();
                Insets safe = insets.getInsets(areas);
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                if(bottomDock!=null)bottomDock.bottomGestureInset(Math.max(0,insets.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom-safe.bottom));
            } else {
                view.setPadding(fullscreen ? 0 : insets.getSystemWindowInsetLeft(), fullscreen ? 0 : insets.getSystemWindowInsetTop(),
                        fullscreen ? 0 : insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
                if(Build.VERSION.SDK_INT>=29&&bottomDock!=null)bottomDock.bottomGestureInset(Math.max(0,insets.getMandatorySystemGestureInsets().bottom-insets.getSystemWindowInsetBottom()));
            }
            return insets;
        });

        LinearLayout header = new LinearLayout(this);
        header.setTag("pinned_toolbar");
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBaselineAligned(false);
        header.setMinimumHeight(dp(SoftUi.BACK_ROW_HEIGHT));
        FrameLayout back = arrowButton("back", "返回小工具", this::closeStore);
        header.addView(back, dp(ARROW_TARGET_DP), dp(ARROW_TARGET_DP));
        TextView title = SoftUi.text(this,destination.title,SoftUi.BACK_TITLE,ThemePalette.current().text,true);
        title.setTag("page_title");
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setMinHeight(dp(SoftUi.BACK_SIZE));
        title.setLineSpacing(dp(3),1);
        storeTitle = title;
        LinearLayout.LayoutParams titleSize=new LinearLayout.LayoutParams(0,-2,1);titleSize.setMarginStart(dp(SoftUi.BACK_GAP));header.addView(title,titleSize);
        manualReset = button("清除登录数据", this::confirmReset);
        LinearLayout headerStack=new LinearLayout(this);headerStack.setOrientation(LinearLayout.VERTICAL);headerStack.setTag("sc_store_header");storeHeader=headerStack;headerStack.addView(header,new LinearLayout.LayoutParams(-1,-2));
        if(getResources().getConfiguration().fontScale>1.3f||getResources().getConfiguration().screenWidthDp<360){LinearLayout.LayoutParams resetSize=new LinearLayout.LayoutParams(-2,-2);resetSize.gravity=Gravity.END;headerStack.addView(manualReset,resetSize);}else header.addView(manualReset,-2,-2);
        LinearLayout.LayoutParams headerSize=new LinearLayout.LayoutParams(-1,-2);headerSize.setMargins(dp(HEADER_START_DP),dp(SoftUi.BACK_TOP),dp(HEADER_END_DP),dp(12));root.addView(headerStack,headerSize);

        LinearLayout address = new LinearLayout(this);
        addressBar = address;
        address.setTag("sc_store_address");
        address.setGravity(Gravity.CENTER_VERTICAL);
        address.setBaselineAligned(false);
        address.setPadding(dp(14), dp(8), dp(8), dp(8));
        address.setBackground(GlassStyle.surface(this, 28, GlassStyle.NORMAL));
        GlassStyle.softShadow(address,10);
        LinearLayout location=new LinearLayout(this);location.setOrientation(LinearLayout.VERTICAL);location.setGravity(Gravity.CENTER_VERTICAL);
        domain = label(destination.host, 14, ThemePalette.current().text);
        domain.setIncludeFontPadding(false);domain.setSingleLine(true);domain.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);location.addView(domain,new LinearLayout.LayoutParams(-1,-2));
        networkLabel = label("检查网络中", 12, ThemePalette.current().text);
        networkLabel.setIncludeFontPadding(false);networkLabel.setSingleLine(true);networkLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);LinearLayout.LayoutParams networkSize=new LinearLayout.LayoutParams(-1,-2);networkSize.topMargin=dp(4);location.addView(networkLabel,networkSize);
        address.addView(location,new LinearLayout.LayoutParams(0,-2,1));

        content = new FrameLayout(this);
        content.setTag("popup_dialog_viewport");
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        statePanel = new LinearLayout(this);
        statePanel.setOrientation(LinearLayout.VERTICAL);
        statePanel.setGravity(Gravity.CENTER);
        statePanel.setPadding(dp(24), dp(20), dp(24), dp(20));
        statePanel.setBackground(GlassStyle.background(this));
        statePanel.setTag("sc_store_loading");
        loadingBrand=new ImageView(this);loadingBrand.setImageDrawable(GlassStyle.brandIcon(this));loadingBrand.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams brandSize=new LinearLayout.LayoutParams(dp(64),dp(64));brandSize.bottomMargin=dp(18);statePanel.addView(loadingBrand,brandSize);
        stateMessage = label("", 16, ThemePalette.current().text);
        stateMessage.setGravity(Gravity.CENTER);
        statePanel.addView(stateMessage, -1, -2);
        loadingProgress=new ProgressBar(this);loadingProgress.setIndeterminateTintList(ColorStateList.valueOf(ThemePalette.current().accent));LinearLayout.LayoutParams progressSize=new LinearLayout.LayoutParams(dp(26),dp(26));progressSize.topMargin=dp(18);statePanel.addView(loadingProgress,progressSize);
        retry = button("重试", this::retryStore);
        statePanel.addView(retry, -2, -2);
        content.addView(statePanel, new FrameLayout.LayoutParams(-1, -1));
        fullscreenButton=arrowButton("chevron","全屏浏览",()->setFullscreen(!fullscreen));fullscreenButton.setTag("sc_store_fullscreen");fullscreenIcon=(IconView)fullscreenButton.getChildAt(0);fullscreenButton.removeView(fullscreenIcon);fullscreenIcon.setRotation(-90);
        LinearLayout toggle=new LinearLayout(this);toggle.setGravity(Gravity.CENTER);toggle.setPadding(dp(12),0,dp(12),0);toggle.addView(fullscreenIcon,new LinearLayout.LayoutParams(dp(20),dp(20)));
        fullscreenLabel=label("全屏浏览",14,ThemePalette.current().text);fullscreenLabel.setIncludeFontPadding(false);LinearLayout.LayoutParams textSize=new LinearLayout.LayoutParams(-2,-2);textSize.setMarginStart(dp(6));toggle.addView(fullscreenLabel,textSize);fullscreenButton.addView(toggle,new FrameLayout.LayoutParams(-2,-1,Gravity.CENTER));fullscreenButton.setBackground(GlassStyle.inset(this,24));fullscreenButton.setForeground(null);
        LinearLayout.LayoutParams toggleSize=new LinearLayout.LayoutParams(-2,dp(48));toggleSize.setMarginStart(dp(10));address.addView(fullscreenButton,toggleSize);
        bottomDock=new StoreDockLayout(this,address,fullscreenButton);
        content.addView(bottomDock,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));updateBottomControls();
        setContentView(root);
        root.requestApplyInsets();
        updateResetButton();
        showState(clearing ? "正在清除登录数据…" : "检查网络中", false);
    }

    private void setFullscreen(boolean enabled) {
        fullscreen = enabled;
        storeHeader.setVisibility(enabled ? View.GONE : View.VISIBLE);
        fullscreenButton.setContentDescription(enabled ? "退出全屏" : "全屏浏览");
        fullscreenIcon.setRotation(enabled ? 90 : -90);
        fullscreenLabel.setText(enabled ? "退出全屏" : "全屏浏览");
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams attributes = getWindow().getAttributes();
            attributes.layoutInDisplayCutoutMode = enabled
                    ? (Build.VERSION.SDK_INT >= 30 ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                            : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES)
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
            getWindow().setAttributes(attributes);
        }
        applySystemBars(getWindow(), enabled);
        bottomDock.fullscreen(enabled);
        root.requestApplyInsets();
    }

    private void updateBottomControls(){
        Configuration config=getResources().getConfiguration();
        fullscreenLabel.setVisibility(config.screenWidthDp<360&&config.fontScale>1.3f?View.GONE:View.VISIBLE);
        fullscreenButton.setMinimumWidth(dp(48));
    }

    @SuppressWarnings("deprecation")
    private static void applySystemBars(Window window, boolean hide) {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController insets = window.getInsetsController();
            if (insets == null) return;
            int bars = WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars();
            if (hide) {
                insets.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                insets.hide(bars);
            } else {
                insets.show(bars);
                if (Build.VERSION.SDK_INT >= 31) {
                    insets.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_DEFAULT);
                }
            }
        } else {
            View decor = window.getDecorView();
            int flags = decor.getSystemUiVisibility();
            int immersive = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
            decor.setSystemUiVisibility(hide ? flags | immersive : flags & ~immersive);
        }
    }

    private void showState(String message, boolean offerRetry) {
        stateMessage.setText(message);
        retry.setVisibility(offerRetry ? View.VISIBLE : View.GONE);
        statePanel.setVisibility(View.VISIBLE);
        loadingProgress.setVisibility(!offerRetry&&UiMotion.enabled()&&(message.startsWith("正在")||message.equals("检查网络中"))?View.VISIBLE:View.GONE);
    }

    private void retryStore() {
        if (clearing) return;
        pauseBrowser();
        loadRequested = true;
        showState("检查网络中", false);
        requestConnection();
    }

    @SuppressLint("SetJavaScriptEnabled") // Top-level navigation is restricted to each destination's HTTPS allowlist.
    private void loadStore() {
        loadRequested = false;
        try {
            WebView.setWebContentsDebuggingEnabled(false);
            // Each site keeps origin-scoped cookies in the tools WebView profile.
            CookieManager.getInstance().setAcceptCookie(true);
            ServiceWorkerController.getInstance().getServiceWorkerWebSettings().setBlockNetworkLoads(false);
            browser = new WebView(this);
            browser.setBackgroundColor(ThemePalette.current().bg);
            browser.setOverScrollMode(View.OVER_SCROLL_NEVER);
            WebSettings settings = browser.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            if (destination == ScStorePage.Destination.IP_PURITY) {
                settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
            }
            browser.setWebViewClient(new StoreClient());
            content.addView(browser, 0, new FrameLayout.LayoutParams(-1, -1));
            awaitingFirstPaint=true;
            showState("正在打开 "+destination.name+"…",false);
            domain.setText(destination.host);
            browser.loadUrl(destination.home);
        } catch (RuntimeException | LinkageError error) {
            pauseBrowser();
            showState("无法打开" + destination.pageKind() + "，请检查系统 WebView 后重试。", true);
        }
    }

    private boolean insideBrowser(MotionEvent event){
        if(bottomDock!=null&&bottomDock.controlsContain(event))return false;
        if(browser==null||!browser.isShown()||statePanel.getVisibility()==View.VISIBLE)return false;
        int[] at=new int[2];browser.getLocationOnScreen(at);
        return event.getRawX()>=at[0]&&event.getRawX()<at[0]+browser.getWidth()
                &&event.getRawY()>=at[1]&&event.getRawY()<at[1]+browser.getHeight();
    }

    private void revealFirstPage(WebView view,String url){
        if(!awaitingFirstPaint||view!=browser||!ready||clearing||!ScStorePage.isAllowed(url, destination)||!url.equals(pageUrl))return;
        int generation=pageGeneration;
        // Page completion alone does not mean Chromium has a frame ready to draw.
        view.postVisualStateCallback(generation,new WebView.VisualStateCallback(){
            @Override public void onComplete(long request){
                if(view!=browser||generation!=pageGeneration||!ready||clearing||!url.equals(pageUrl))return;
                awaitingFirstPaint=false;statePanel.setVisibility(View.GONE);
            }
        });
    }

    private final class StoreClient extends WebViewClient {
        @Override public void onPageCommitVisible(WebView view,String url){revealFirstPage(view,url);}
        @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            if (!ready || clearing || view != browser) return true;
            if (!request.isForMainFrame()) return false;
            String url = request.getUrl().toString();
            if (!ScStorePage.isAllowed(url, destination)) {
                Toast.makeText(ScStoreActivity.this, "此链接暂不支持在" + destination.pageKind() + "内打开", Toast.LENGTH_SHORT).show();
                return true;
            }
            noteLogin(url);
            return false;
        }

        @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
            if (view != browser) return;
            if (!ready || clearing || !ScStorePage.isAllowed(url, destination)) {
                view.stopLoading();
                showPageFailure(view, "无法在" + destination.pageKind() + "内加载此页面。");
                return;
            }
            noteLogin(url);
            domain.setText(ScStorePage.host(url));
            pageUrl = url;
            pageHttp403 = null;
            pageGeneration++;
        }

        @Override public void onPageFinished(WebView view, String url) {
            if (view == browser && url.equals(view.getUrl()) && !url.equals(pageUrl)) {
                pageUrl = url;
                pageGeneration++;
            }
            revealFirstPage(view,url);
            if (eligibleForReset(view, url)) {
                inspectErrorPage(view, url, pageGeneration);
                schedulePageInspection(view, url, 850);
                schedulePageInspection(view, url, 2500);
            }
        }

        @Override public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                                   WebResourceResponse response) {
            String url = request.getUrl().toString();
            if (request.isForMainFrame() && response.getStatusCode() == 403 && view == browser
                    && destination.usesSupercellLogin() && loginVisited
                    && ScStorePage.isStore(url,destination) && !ScStorePage.startsLogin(url)) {
                pageHttp403 = url;
                schedulePageInspection(view, url, 650);
            }
        }

        @Override public void onReceivedError(WebView view, WebResourceRequest request,
                                                android.webkit.WebResourceError error) {
            if (request.isForMainFrame() && view == browser && ready && !clearing) {
                showPageFailure(view, destination.pageKind() + "加载失败，请稍后重试。");
            }
        }

        @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            if (view == browser) {
                browser = null;
                awaitingFirstPaint=false;
                pageGeneration++;
                ServiceWorkerController.getInstance().getServiceWorkerWebSettings().setBlockNetworkLoads(true);
                content.removeView(view);
                view.destroy();
                showState((destination.usesSupercellLogin() ? "商店页面" : "网页") + "已关闭，请重试。", true);
            }
            return true;
        }
    }

    private void showPageFailure(WebView view, String message) {
        handler.post(() -> {
            if (view != browser) return;
            pauseBrowser();
            showState(message, true);
        });
    }

    private void noteLogin(String url) {
        if (!destination.usesSupercellLogin()) return;
        if (ScStorePage.startsLogin(url) && resetOffered) {
            resetOffered = false;
            updateResetButton();
            session.edit().remove(RESET_OFFERED).apply();
        }
        if (ScStorePage.isLoginPage(url) && !loginVisited) {
            loginVisited = true;
            session.edit().putBoolean(LOGIN_VISITED, true).apply();
        }
    }

    private boolean eligibleForReset(WebView view, String url) {
        return destination.usesSupercellLogin() && ready && !clearing && loginVisited && !resetOffered && resetDialog == null
                && view == browser && url.equals(pageUrl) && ScStorePage.isStore(url,destination)
                && !ScStorePage.startsLogin(url);
    }

    private void schedulePageInspection(WebView view, String url, long delay) {
        int generation = pageGeneration;
        handler.postDelayed(() -> inspectErrorPage(view, url, generation), delay);
    }

    private void inspectErrorPage(WebView view, String url, int generation) {
        if (generation != pageGeneration || !eligibleForReset(view, url)) return;
        view.evaluateJavascript(ScStorePage.inspection(destination), result -> {
            if (generation != pageGeneration || !eligibleForReset(view, url)) return;
            if (url.equals(pageHttp403) || "1".equals(result) || "2".equals(result)) {
                showResetDialog("2".equals(result));
            }
        });
    }

    private void updateResetButton() {
        int visibility = destination.usesSupercellLogin() && resetOffered && resetDialog == null && !clearing
                ? View.VISIBLE : View.GONE;
        if (manualReset.getVisibility() != visibility) {
            manualReset.setVisibility(visibility);
            if (fullscreen) root.requestApplyInsets();
        }
    }

    private void confirmReset() {
        showResetDialog(false);
    }

    private void showResetDialog(boolean mainlandRestriction) {
        if (!destination.usesSupercellLogin() || clearing || resetDialog != null || isFinishing() || isDestroyed()) return;
        ScStoreDialog dialog = new ScStoreDialog(this);
        resetDialog = dialog;
        updateResetButton();
        dialog.setOnDismissListener(ignored -> {
            if (resetDialog == dialog) {
                resetDialog = null;
                updateResetButton();
            }
        });
        dialog.display(ScStoreDialog.Mark.NONE, "商店访问受限", mainlandRestriction
                        ? "检测到当前账号处于国区，您的商店已被锁。是否清除登录数据？"
                        : "登录后商店拒绝访问（403），是否清除登录数据？",
                new ScStoreDialog.Action("不必", () -> {
                    enableManualReset();
                    dialog.dismiss();
                }),
                new ScStoreDialog.Action("确认", () -> {
                    clearLoginData();
                    dialog.dismiss();
                }));
        dialog.show();
        if (fullscreen) applySystemBars(dialog.getWindow(), true);
    }

    private void enableManualReset() {
        resetOffered = true;
        session.edit().putBoolean(RESET_OFFERED, true).apply();
        updateResetButton();
    }

    private void clearLoginData() {
        clearing = true;
        resetFailed = false;
        loadRequested = false;
        updateResetButton();
        showState("正在清除登录数据…", false);
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)) {
                pauseBrowser();
                WebStorageCompat.deleteBrowsingData(WebStorage.getInstance(), this::resetCompleted);
            } else {
                clearLegacyBrowserData();
            }
        } catch (RuntimeException | LinkageError error) {
            resetFailed();
        }
    }

    private void clearLegacyBrowserData() {
        WebView old = browser;
        if (old == null) old = new WebView(this);
        old.getSettings().setBlockNetworkLoads(true);
        old.stopLoading();
        old.clearCache(true);
        if (old == browser) pauseBrowser();
        else old.destroy();
        WebStorage.getInstance().deleteAllData();
        CookieManager cookies = CookieManager.getInstance();
        cookies.removeAllCookies(removed -> {
            try {
                cookies.flush();
                resetCompleted();
            } catch (RuntimeException error) {
                resetFailed();
            }
        });
    }

    private void resetFailed() {
        clearing = false;
        resetFailed = true;
        enableManualReset();
        if (!isDestroyed()) showState("清理未完成，请从顶部再试一次。", false);
    }

    private void resetCompleted() {
        session.edit().remove(LOGIN_VISITED).remove(RESET_OFFERED).apply();
        loginVisited = false;
        resetOffered = false;
        clearing = false;
        if (isDestroyed() || isFinishing()) return;
        updateResetButton();
        retryStore();
    }

    private void pauseBrowser() {
        awaitingFirstPaint=false;
        browserGesture=false;
        if (browser == null) return;
        if(!clearing){try{CookieManager.getInstance().flush();}catch(RuntimeException|LinkageError ignored){/* Keep navigation usable if storage is temporarily unavailable. */}}
        WebView view = browser;
        browser = null;
        pageGeneration++;
        ServiceWorkerController.getInstance().getServiceWorkerWebSettings().setBlockNetworkLoads(true);
        view.getSettings().setBlockNetworkLoads(true);
        view.stopLoading();
        content.removeView(view);
        view.destroy();
        // Keep the store process pinned to the VPN even while WebView threads are unwinding.
    }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateBottomControls();
        bottomDock.resized();
        if (resetDialog != null) resetDialog.resize();
        root.requestApplyInsets();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean(FULLSCREEN, fullscreen);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && fullscreen) applySystemBars(getWindow(), true);
    }

    @Override public void onBackPressed() {
        goBackInStore();
    }

    private void goBackInStore() {
        if (!clearing && browser != null && browser.canGoBack()) browser.goBack();
    }

    private void closeStore() {
        if (!clearing) finish();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if(bottomDock!=null)bottomDock.close();
        if (watching) connectivity.unregisterNetworkCallback(vpnCallback);
        if (resetDialog != null) resetDialog.dismiss();
        pauseBrowser();
        super.onDestroy();
    }

    private TextView label(String value, int size, int color) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        return text;
    }

    private Button button(String value, Runnable action) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextSize(14);
        button.setTextColor(ThemePalette.current().accent);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinHeight(dp(48));
        button.setPadding(dp(8), dp(4), dp(8), dp(4));
        button.setBackground(GlassStyle.pill(this, ThemePalette.current().accent));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private FrameLayout arrowButton(String icon, String description, Runnable action) {
        if("back".equals(icon)){FrameLayout button=SoftUi.backButton(this,action);button.setContentDescription(description);return button;}
        FrameLayout button = new FrameLayout(this);
        button.addView(new IconView(this, icon, ThemePalette.current().text),
                new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        button.setContentDescription(description);
        button.setForeground(new RippleDrawable(ColorStateList.valueOf(ThemePalette.tonal(ThemePalette.C_20FFFFFF)), null,
                new ColorDrawable(ThemePalette.current().text)));
        button.setFocusable(true);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
