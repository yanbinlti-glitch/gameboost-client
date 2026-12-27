package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Locale;

/** One small application-overlay window owned by one VPN service generation.
 * All window operations and animations run on the main looper. */
final class FloatingOverlayManager implements AutoCloseable,ComponentCallbacks {


    static final long IDLE_MS=2500, REMIND_MS=60000;
    record State(boolean running,long startedAt,String routeName,String connection,
                 boolean warning,NetworkRecovery.Status network) {
        State(boolean running,long startedAt,String routeName,String connection,boolean warning) {
            this(running,startedAt,routeName,connection,warning,NetworkRecovery.Status.NORMAL);
        }
    }
    interface Controls {
        State state();
        void switchNode();
        void endGame();
        default void startGame() {}
        default boolean networkCheckAvailable() { return false; }
        default void checkNetwork() {}
        default GameTrafficDiagnostics.Status gameStatus(){return null;}
        default boolean recordGameIssue(){return false;}
        default java.util.List<GameCatalog.Game> switchableGames() { return java.util.Collections.emptyList(); }
        default boolean canSwitchGames() { return !switchableGames().isEmpty(); }
        default GameCatalog.Game foregroundGame() { return null; }
        default boolean switchGame(GameCatalog.Game game) { return false; }
    }
    private final Context context;
    private final Controls controls;
    private final WindowManager windows;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private BellBubble bubble;
    private ScrollView card;
    private TextView duration,status,connection,warningIcon,endGame,channelDot;
    private TextView gameStatus,markGame;
    private LinearLayout gameStatusRow;
    private long markedUntil;
    private LinearLayout warning, gameTabs, statusPage, gameChoices;
    private TextView statusTab, gamesTab, networkMode, networkDot;
    private boolean showingGames;
    private WindowManager.LayoutParams params;
    private final Rect area=new Rect();
    private ValueAnimator pulse,snap,reveal;
    private OverlayEntryAnimation entry;
    private boolean entryPlayed;
    private boolean requested,closed,registered,expanded,dockedRight,wasWarning,dragging;
    private float ballX,ballY,downX,downY,originX,originY;
    private long remindAt;
    private long endConfirmUntil;
    private String lastConnection;
    private long paletteVersion=ThemePalette.revision();
    private final ThemePalette.Listener paletteListener=this::refresh;
    private final SharedPreferences.OnSharedPreferenceChangeListener startupListener=(preferences,key) -> {
        if (StartupSettings.FLOATING_OVERLAY.equals(key)) refresh();
    };
    private float hidden;
    private boolean touchedHidden;
    private final Runnable resetEnd=() -> {
        endConfirmUntil=0;
        if (endGame!=null) endGame.setText(R.string.overlay_end_game);
    };
    private final Runnable tick=this::update;
    private final Runnable idle=() -> {
        if (root!=null && !expanded && !dragging) {
            dock();
            animateHidden(1);
        }
    };

    FloatingOverlayManager(Context context,Controls controls) {
        this.context=context; this.controls=controls;
        windows=context.getSystemService(WindowManager.class);
    }

    void start() {
        if (Looper.myLooper()!=Looper.getMainLooper()) { handler.post(this::start); return; }
        if (closed) return;
        requested=true;
        if (!registered) {
            context.registerComponentCallbacks(this);
            ThemePalette.listen(paletteListener);
            StartupSettings.preferences(context).registerOnSharedPreferenceChangeListener(startupListener);
            registered=true;
        }
        handler.removeCallbacks(tick);
        update();
    }

    void refresh() {
        handler.post(() -> { if (requested && !closed) { handler.removeCallbacks(tick); update(); } });
    }

    /** Called only after the existing ready-gated game launch has been dispatched. */
    void gameEntered() {
        if (Looper.myLooper()!=Looper.getMainLooper()) { handler.post(this::gameEntered); return; }
        if (closed||entryPlayed||entry!=null) return;
        if (root==null||!controls.state().running()||controls.state().warning()||!UiMotion.enabled()) return;
        startEntryWindow();
    }
    private void startEntryWindow(){
        handler.removeCallbacks(idle);
        if(reveal!=null){reveal.cancel();reveal=null;}if(snap!=null){snap.cancel();snap=null;}
        hidden=0;expanded=false;root.setAlpha(1);relayout();root.setVisibility(View.INVISIBLE);
        entry=new OverlayEntryAnimation(context,area,ballX+dp(21),ballY+dp(21),()->{
            // Interrupted/hidden entrances must remain eligible on the next explicit launch.
            entryPlayed=entry!=null&&entry.completedNormally();
            entry=null;
            if(root!=null&&!closed&&requested){root.setVisibility(View.VISIBLE);relayout();scheduleIdle();}
        });
        if(!entry.start()){entry=null;root.setVisibility(View.VISIBLE);scheduleIdle();}
    }
    private void cancelEntry(boolean showBubble){
        if(entry!=null){entry.close();entry=null;}
        if(showBubble&&root!=null)root.setVisibility(View.VISIBLE);
    }

    private void update() {
        if (!requested || closed) return;
        State state=controls.state();
        if (!state.running()) { close(); return; }
        if (!StartupSettings.floatingOverlay(context)) {
            expanded=false;
            dragging=false;
            if (root!=null) detach();
            return;
        }
        if(root!=null&&paletteVersion!=ThemePalette.revision()){
            boolean open=expanded, gamesOpen=showingGames;float x=ballX,y=ballY;long confirm=endConfirmUntil;detach();paletteVersion=ThemePalette.revision();attach();expanded=open;ballX=x;ballY=y;endConfirmUntil=confirm;
            if (open && gamesOpen && controls.canSwitchGames()) setGamePage(true, false);
            if(confirm>SystemClock.elapsedRealtime()){endGame.setText(R.string.overlay_end_confirm);handler.postDelayed(resetEnd,confirm-SystemClock.elapsedRealtime());}relayout();
        }
        try {
            if (Settings.canDrawOverlays(context)) {
                if (root==null) {
                    paletteVersion=ThemePalette.revision();
                    attach();
                }
                render(state);
            } else detach();
        } catch (RuntimeException ignored) {
            // OEM overlay restrictions or permission revocation never stop the VPN.
            detach();
        }
        if (requested && !closed) handler.postDelayed(tick,1000);
    }

    private int dp(float value) { return Math.round(value*context.getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color,int stroke) {
        GradientDrawable background=new GradientDrawable(); background.setColor(color);
        background.setCornerRadius(dp(18)); background.setStroke(dp(1),stroke); return background;
    }
    private TextView text(int resource,int size,int color,boolean bold) {
        TextView value=new TextView(context); value.setText(resource); value.setTextSize(size); value.setTextColor(color);
        value.setIncludeFontPadding(false);
        if (bold) value.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        value.setLineSpacing(dp(2),1); return value;
    }
    private TextView button(int resource,String tag,Runnable click) {
        TextView value=text(resource,14,ThemePalette.current().text,true); value.setGravity(Gravity.CENTER);
        value.setPadding(dp(10),dp(8),dp(10),dp(8)); value.setMinHeight(dp(48));
        value.setBackground(shape(ThemePalette.tonal(ThemePalette.C_223A8170),ThemePalette.tonal(ThemePalette.C_554BE3B0))); value.setTag(tag);
        value.setOnClickListener(v -> { wake(); click.run(); }); return value;
    }
    private TextView statusDot(String tag) {
        TextView dot = new TextView(context);
        dot.setTag(tag);
        dot.setText("●");
        dot.setTextSize(10);
        dot.setTextColor(ThemePalette.current().accent);
        dot.setIncludeFontPadding(false);
        dot.setGravity(Gravity.CENTER);
        dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return dot;
    }

    private void gap(LinearLayout parent,int height) {
        parent.addView(new View(context),new LinearLayout.LayoutParams(1,dp(height)));
    }
    @android.annotation.SuppressLint("RtlHardcoded") // x/y use physical display coordinates for docking.
    private void attach() {
        root=new OverlayRoot(context);
        bubble=new BellBubble(context);
        bubble.setTag("overlay_bubble");
        bubble.setContentDescription(context.getString(R.string.overlay_bubble_description));
        bubble.setOnClickListener(v -> {
            wake(); expanded=!expanded;
            setGamePage(false, false);
            relayout(); scheduleIdle();
        });
        root.addView(bubble,new FrameLayout.LayoutParams(dp(42),dp(42)));
        card=new ElasticScrollView(context); card.setTag("overlay_panel");
        card.setBackground(ThemePalette.current().dark?GlassStyle.surface(context,20,GlassStyle.NORMAL):shape(ThemePalette.tonal(ThemePalette.C_E60D1B26),ThemePalette.tonal(ThemePalette.C_384BE3B0)));card.setElevation(dp(6));if(ThemePalette.current().dark)GlassStyle.softShadow(card,3);
        LinearLayout panel=new LinearLayout(context); panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12),dp(8),dp(12),dp(10)); card.addView(panel);
        LinearLayout header=new LinearLayout(context); header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView miniBell=new RoundBrandIcon(context);miniBell.setTag("overlay_brand_icon");miniBell.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams brandParams=new LinearLayout.LayoutParams(dp(28),dp(28));brandParams.setMarginEnd(dp(8));header.addView(miniBell,brandParams);
        TextView heading=new GradientBrandTitle(context);heading.setText(R.string.overlay_title);heading.setTextSize(14);heading.setTypeface(Typeface.DEFAULT,Typeface.BOLD);heading.setIncludeFontPadding(false);heading.setTag("overlay_brand_title");heading.setGravity(Gravity.CENTER_VERTICAL);heading.setMaxLines(1);heading.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);header.addView(heading,new LinearLayout.LayoutParams(0,dp(36),1));
        TextView collapse=button(R.string.overlay_close,"overlay_collapse",() -> {
            expanded=false; relayout(); scheduleIdle();
        });
        collapse.setContentDescription(context.getString(R.string.overlay_collapse));
        collapse.setMinHeight(0); collapse.setPadding(0,0,0,0); collapse.setTextSize(24);
        collapse.setBackground(shape(ThemePalette.tonal(ThemePalette.C_144BE3B0),ThemePalette.tonal(ThemePalette.C_244BE3B0)));
        header.addView(collapse,new LinearLayout.LayoutParams(dp(36),dp(36))); panel.addView(header);
        if (!controls.switchableGames().isEmpty()) {
            gameTabs = new LinearLayout(context);
            gameTabs.setTag("overlay_game_tabs");
            gameTabs.setPadding(dp(3), dp(3), dp(3), dp(3));
            ThemePalette palette = ThemePalette.current();
            gameTabs.setBackground(shape(ThemePalette.alpha(palette.muted, .10f), ThemePalette.alpha(palette.line, .55f)));
            statusTab = overlayTab(R.string.overlay_status_tab, "overlay_status_tab", false);
            gamesTab = overlayTab(R.string.overlay_switch_game, "overlay_switch_game", true);
            statusTab.setSelected(true);
            gameTabs.addView(statusTab, new LinearLayout.LayoutParams(0, -2, 1));
            gameTabs.addView(gamesTab, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams tabsParams = new LinearLayout.LayoutParams(-1, -2);
            tabsParams.topMargin = dp(6);
            panel.addView(gameTabs, tabsParams);
        }
        statusPage = new LinearLayout(context);
        statusPage.setOrientation(LinearLayout.VERTICAL);
        statusPage.setTag("overlay_status_page");
        panel.addView(statusPage);
        LinearLayout content = statusPage;
        gap(content,6);
        status=new TextView(context); status.setTextSize(14); status.setTextColor(ThemePalette.current().text);
        status.setIncludeFontPadding(false);status.setGravity(Gravity.CENTER_VERTICAL);
        status.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        status.setTag("overlay_status"); content.addView(status);
        gap(content,6);
        LinearLayout metrics=new LinearLayout(context); metrics.setGravity(Gravity.CENTER_VERTICAL);
        metrics.setPadding(dp(8),dp(6),dp(8),dp(6)); metrics.setBackground(shape(ThemePalette.tonal(ThemePalette.C_163A8170),ThemePalette.tonal(ThemePalette.C_244BE3B0)));
        channelDot = statusDot("overlay_channel_dot");
        boolean large=context.getResources().getConfiguration().fontScale>1.3f;
        if(large)metrics.setOrientation(LinearLayout.VERTICAL);
        LinearLayout modeRow=new LinearLayout(context);modeRow.setGravity(Gravity.CENTER_VERTICAL);modeRow.addView(channelDot,new LinearLayout.LayoutParams(dp(15),-2));
        connection=new TextView(context); connection.setTextSize(12); connection.setTextColor(ThemePalette.current().accent);
        connection.setIncludeFontPadding(false);connection.setGravity(Gravity.CENTER_VERTICAL);
        if (Build.VERSION.SDK_INT>=29) {
            connection.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
        }
        connection.setMaxLines(large?3:2);connection.setTag("overlay_connection");modeRow.addView(connection,new LinearLayout.LayoutParams(0,-2,1));
        metrics.addView(modeRow,large?new LinearLayout.LayoutParams(-1,-2):new LinearLayout.LayoutParams(0,-2,1));
        duration=new TextView(context); duration.setTextSize(19); duration.setTextColor(ThemePalette.current().text);
        duration.setIncludeFontPadding(false);duration.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        duration.setMaxLines(1);
        duration.setAutoSizeTextTypeUniformWithConfiguration(12,19,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        duration.setTypeface(Typeface.MONOSPACE); duration.setTag("overlay_duration");
        duration.setContentDescription(context.getString(R.string.overlay_duration));
        metrics.addView(duration,new LinearLayout.LayoutParams(
                large?-1:dp(100),dp(40))); content.addView(metrics);
        if (controls.networkCheckAvailable()) {
            LinearLayout networkRow = new LinearLayout(context);
            networkRow.setGravity(Gravity.CENTER_VERTICAL);
            networkRow.setPaddingRelative(dp(8),0,0,0);
            ThemePalette palette = ThemePalette.current();
            networkDot = statusDot("overlay_network_dot");
            networkRow.addView(networkDot, new LinearLayout.LayoutParams(dp(15),-2));
            networkMode = new TextView(context);
            networkMode.setTag("overlay_network_mode");
            networkMode.setTextSize(12);
            networkMode.setIncludeFontPadding(false);
            networkMode.setTextColor(palette.muted);
            networkRow.addView(networkMode, new LinearLayout.LayoutParams(0,-2,1));
            TextView check = button(R.string.overlay_current_network, "overlay_detect_network", controls::checkNetwork);
            check.setContentDescription(context.getString(R.string.overlay_current_network_action));
            check.setTooltipText(context.getString(R.string.network_detect));
            check.setTextSize(12);
            check.setTextColor(palette.accent);
            check.setBackground(GlassStyle.pill(context,palette.accent));
            check.setMinHeight(dp(32));
            check.setPadding(dp(8),dp(5),dp(8),dp(5));
            networkRow.addView(check, new LinearLayout.LayoutParams(-2,-2));
            LinearLayout.LayoutParams detail = new LinearLayout.LayoutParams(-1,-2);
            detail.topMargin=dp(6);
            content.addView(networkRow,detail);
        }
        gameStatusRow=new LinearLayout(context);
        gameStatusRow.setGravity(Gravity.CENTER_VERTICAL);
        gameStatusRow.setPaddingRelative(dp(8),0,0,0);
        gameStatus=new TextView(context);gameStatus.setTextSize(12);gameStatus.setTag("overlay_game_status");
        gameStatusRow.addView(gameStatus,new LinearLayout.LayoutParams(0,-2,1));
        markGame=button(R.string.overlay_mark_game,"overlay_mark_game",()->{
            if(SystemClock.elapsedRealtime()<markedUntil)return;
            if(controls.recordGameIssue()){
                markedUntil=SystemClock.elapsedRealtime()+15000;
                markGame.setText(R.string.overlay_game_marked);
                markGame.announceForAccessibility("已记录掉线时刻，可在在线客服中选择发送诊断");
            }
        });
        markGame.setTextSize(12);markGame.setTextColor(ThemePalette.current().accent);
        markGame.setBackground(GlassStyle.pill(context,ThemePalette.current().accent));
        markGame.setMinHeight(dp(36));markGame.setPadding(dp(8),dp(5),dp(8),dp(5));
        gameStatusRow.addView(markGame,new LinearLayout.LayoutParams(-2,-2));
        content.addView(gameStatusRow,new LinearLayout.LayoutParams(-1,-2));
        warning=new LinearLayout(context); warning.setOrientation(LinearLayout.VERTICAL); warning.setTag("overlay_warning");
        warning.setPadding(dp(10),dp(8),dp(10),dp(8)); warning.setBackground(shape(ThemePalette.tonal(ThemePalette.C_20FFB300),ThemePalette.tonal(ThemePalette.C_55FFB300)));
        warningIcon=text(R.string.overlay_maintenance_title,14,ThemePalette.WARNING,true); warning.addView(warningIcon);
        gap(warning,4); warning.addView(text(R.string.overlay_maintenance_hint,12,ThemePalette.WARNING,false));
        LinearLayout actions=new LinearLayout(context);
        actions.addView(button(R.string.overlay_maintenance_ack,"overlay_ack",() -> {
            remindAt=SystemClock.elapsedRealtime()+REMIND_MS;
            expanded=false; relayout(); scheduleIdle();
        }),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(button(R.string.overlay_maintenance_switch,"overlay_switch_node",controls::switchNode),new LinearLayout.LayoutParams(0,-2,1));
        warning.addView(actions); content.addView(warning,4);
        gap(content,8);
        endGame=button(R.string.overlay_end_game,"overlay_end_game",() -> {
            long now=SystemClock.elapsedRealtime();
            if (endConfirmUntil>now) {
                resetEnd.run(); controls.endGame();
                if (root!=null) close();
            } else {
                endConfirmUntil=now+3000;
                endGame.setText(R.string.overlay_end_confirm);
                handler.removeCallbacks(resetEnd); handler.postDelayed(resetEnd,3000);
            }
        });
        endGame.setBackground(shape(ThemePalette.alpha(ThemePalette.ERROR,.12f),ThemePalette.alpha(ThemePalette.ERROR,.4f))); endGame.setTextColor(ThemePalette.ERROR);
        LinearLayout bottomActions=new LinearLayout(context);bottomActions.setTag("overlay_bottom_actions");
        TextView startGame=button(R.string.overlay_start_game,"overlay_start_game",()->{controls.startGame();expanded=false;relayout();scheduleIdle();});
        startGame.setMaxLines(1);startGame.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);endGame.setMaxLines(1);endGame.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        startGame.setTextColor(ThemePalette.current().accent);startGame.setBackground(GlassStyle.pill(context,ThemePalette.current().accent));
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-2,1);left.setMargins(0,0,dp(5),0);bottomActions.addView(startGame,left);
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-2,1);right.setMargins(dp(5),0,0,0);bottomActions.addView(endGame,right);content.addView(bottomActions);
        if (gameTabs != null) {
            gameChoices = new LinearLayout(context);
            gameChoices.setOrientation(LinearLayout.VERTICAL);
            gameChoices.setPadding(0, dp(12), 0, dp(4));
            gameChoices.setTag("overlay_game_choices");
            gameChoices.setVisibility(View.GONE);
            panel.addView(gameChoices);
        }
        new PaletteWidgets().apply(card);
        root.addView(card);
        params=new WindowManager.LayoutParams(dp(42),dp(42),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.LEFT;
        params.setTitle(context.getString(R.string.overlay_title));
        readArea();
        dockedRight=StartupSettings.preferences(context).getBoolean("overlay_dock_right",true);
        hidden=0; lastConnection=null;
        ballX=dockedRight?area.right-dp(42):area.left;
        float fraction=StartupSettings.preferences(context).getFloat("overlay_y_fraction",.25f);
        ballY=area.top+Math.max(0,Math.min(1,fraction))*Math.max(0,area.height()-dp(42));
        params.x=Math.round(ballX); params.y=Math.round(ballY);
        windows.addView(root,params);
        relayout();
        if (ValueAnimator.areAnimatorsEnabled()) {
            pulse=ValueAnimator.ofFloat(.35f,1); pulse.setDuration(1400);
            pulse.setRepeatCount(ValueAnimator.INFINITE); pulse.setRepeatMode(ValueAnimator.REVERSE);
            pulse.addUpdateListener(value -> {
                if(!UiMotion.enabled()){
                    if(bubble!=null){bubble.pulse=1;bubble.invalidate();}
                    if(warningIcon!=null)warningIcon.setAlpha(1);if(channelDot!=null)channelDot.setAlpha(1);
                    value.cancel();return;
                }
                if (bubble!=null) { bubble.pulse=(float)value.getAnimatedValue(); bubble.invalidate(); }
                if (warningIcon!=null) warningIcon.setAlpha(wasWarning?.6f+.4f*(float)value.getAnimatedValue():1);
                if (channelDot!=null) channelDot.setAlpha(.45f+.55f*(float)value.getAnimatedValue());
            }); pulse.start();
        }
        scheduleIdle();
    }

    private TextView overlayTab(int label, String tag, boolean games) {
        ThemePalette palette = ThemePalette.current();
        TextView tab = button(label, tag, () -> {
            if (games && !controls.canSwitchGames()) return;
            setGamePage(games, true);
            relayout();
        });
        tab.setMinHeight(dp(32));
        tab.setPadding(dp(4), dp(5), dp(4), dp(5));
        tab.setTextSize(12);
        int[] selected = {android.R.attr.state_selected};
        tab.setTextColor(new ColorStateList(new int[][]{selected, {}}, new int[]{palette.accent, palette.muted}));
        StateListDrawable background = new StateListDrawable();
        background.addState(selected, shape(ThemePalette.alpha(palette.accent, .15f), ThemePalette.alpha(palette.accent, .36f)));
        background.addState(new int[0], new ColorDrawable(ThemePalette.TRANSPARENT));
        tab.setBackground(background);
        return tab;
    }

    private void setGamePage(boolean games, boolean animate) {
        if (gameTabs == null || showingGames == games) return;
        showingGames = games;
        statusTab.setSelected(!games);
        gamesTab.setSelected(games);
        statusPage.setVisibility(games ? View.GONE : View.VISIBLE);
        gameChoices.setVisibility(games ? View.VISIBLE : View.GONE);
        if (games) showGameChoices();
        card.scrollTo(0, 0);
        if (animate) UiMotion.enter(games ? gameChoices : statusPage);
    }

    private void showGameChoices() {
        gameChoices.removeAllViews();
        LinearLayout row = null;
        int index = 0;
        for (GameCatalog.Game target : controls.switchableGames()) {
            if (index++ % 3 == 0) {
                row = new LinearLayout(context);
                row.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
                rowParams.bottomMargin = dp(8);
                gameChoices.addView(row, rowParams);
            }
            row.addView(gameChoice(target), new LinearLayout.LayoutParams(dp(60), dp(58)));
        }
    }

    private View gameChoice(GameCatalog.Game target) {
        ThemePalette palette = ThemePalette.current();
        boolean current = target == controls.foregroundGame();
        boolean installed = target.installed(context);
        FrameLayout option = new FrameLayout(context);
        option.setTag("overlay_game_" + target.id);
        option.setContentDescription(current ? context.getString(R.string.overlay_current_game, target.name) : target.name);
        option.setTooltipText(target.name);
        option.setSelected(current);
        option.setFocusable(true);
        option.setEnabled(installed);
        if (current) {
            option.setBackground(new android.graphics.drawable.InsetDrawable(
                    shape(ThemePalette.alpha(palette.accent,.12f), ThemePalette.alpha(palette.accent,.65f)), dp(3), dp(2), dp(3), dp(2)));
        }
        GameIconView icon = new GameIconView(context);
        icon.setArtwork(target.artwork);
        icon.setAlpha(installed ? 1f : .42f);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        option.addView(icon, new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER));
        option.setOnClickListener(view -> {
            if (!installed || !controls.canSwitchGames() || !controls.switchGame(target)) return;
            expanded = false;
            setGamePage(false, false);
            relayout();
            scheduleIdle();
        });
        return option;
    }

    private void render(State state) {
        duration.setText(duration(SystemClock.elapsedRealtime(),state.startedAt()));
        status.setText(state.routeName());
        String diagnostic = state.network().message(context);
        String route=state.connection();
        if (route!=null && route.startsWith("隧道已连接 · ") && route.lastIndexOf(" · ")>route.indexOf(" · ")) {
            route=route.replace("隧道已连接 · ","隧道已连接\n");
        }
        connection.setText(diagnostic.isEmpty() ? route : diagnostic);
        int ink = state.network().abnormal() ? ThemePalette.WARNING : ThemePalette.current().accent;
        connection.setTextColor(ink);
        channelDot.setTextColor(ink);
        if (networkMode != null) {
            String mode = state.network().mode(context);
            networkMode.setText(mode.isEmpty() ? context.getString(R.string.overlay_network_unknown) : mode);
            networkDot.setTextColor(ink);
        }
        var business=controls.gameStatus();
        gameStatusRow.setVisibility(business==null?View.GONE:View.VISIBLE);
        if(business!=null){
            gameStatus.setText(business.label());
            ThemePalette palette=ThemePalette.current();
            int alertInk=ThemePalette.mix(ThemePalette.ERROR,palette.text,.22f);
            int waitInk=ThemePalette.mix(ThemePalette.WARNING,palette.text,palette.dark?.12f:.38f);
            gameStatus.setTextColor(business.alert()?alertInk:
                    "suspected".equals(business.state())?waitInk:palette.text);
            boolean marked=SystemClock.elapsedRealtime()<markedUntil;
            markGame.setText(marked?R.string.overlay_game_marked:R.string.overlay_mark_game);
            markGame.setEnabled(!marked);
        }
        boolean phoenix=lastConnection!=null && !lastConnection.equals(state.connection())
                && (state.connection().contains("不死鸟") || state.connection().contains("备选")
                    || state.connection().contains("恢复") || state.connection().contains("探路"));
        lastConnection=state.connection();
        if (phoenix) { expanded=true; setGamePage(false, false); wake(); }
        if (entry!=null&&(phoenix||state.warning()||!UiMotion.enabled())) cancelEntry(true);
        warning.setVisibility(state.warning()?View.VISIBLE:View.GONE);
        if (gameTabs != null) {
            boolean allowSwitching = controls.canSwitchGames();
            if (!allowSwitching) setGamePage(false, false);
            gameTabs.setVisibility(allowSwitching ? View.VISIBLE : View.GONE);
        }
        bubble.warning=state.warning(); bubble.invalidate();
        if (state.warning()) {
            if (!wasWarning || (remindAt>0 && SystemClock.elapsedRealtime()>=remindAt)) {
                expanded=true; setGamePage(false, false); remindAt=SystemClock.elapsedRealtime()+REMIND_MS; wake();
            }
        } else remindAt=0;
        wasWarning=state.warning();
        relayout();
    }

    static String duration(long now,long startedAt) {
        long seconds=Math.max(0,now-startedAt)/1000;
        return String.format(Locale.ROOT,"%02d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60);
    }
    static int clamp(int value,int start,int end) { return Math.max(start,Math.min(value,Math.max(start,end))); }

    private void readArea() {
        if (Build.VERSION.SDK_INT>=30) {
            var metrics=windows.getMaximumWindowMetrics(); area.set(metrics.getBounds());
            Insets inset=metrics.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            area.set(area.left+inset.left,area.top+inset.top,area.right-inset.right,area.bottom-inset.bottom);
        } else {
            DisplayMetrics metrics=new DisplayMetrics(); windows.getDefaultDisplay().getRealMetrics(metrics);
            area.set(0,0,metrics.widthPixels,metrics.heightPixels);
            WindowInsets inset=root==null?null:root.getRootWindowInsets();
            if (inset!=null) area.set(inset.getStableInsetLeft(),inset.getStableInsetTop(),
                    area.right-inset.getStableInsetRight(),area.bottom-inset.getStableInsetBottom());
        }
        if (area.width()<=0 || area.height()<=0) {
            DisplayMetrics metrics=context.getResources().getDisplayMetrics();
            area.set(0,0,metrics.widthPixels,metrics.heightPixels);
        }
    }

    @android.annotation.SuppressLint("RtlHardcoded") // Ball side is a physical left/right screen edge.
    private void relayout() {
        if (root==null) return;
        readArea();
        int size=dp(42),gap=dp(6),width=expanded?Math.max(size+1,Math.min(dp(372),area.width()-dp(8))):Math.round(size-hidden*dp(26));
boolean entering=expanded&&card.getVisibility()!=View.VISIBLE;card.setVisibility(expanded?View.VISIBLE:View.GONE);if(entering)UiMotion.enter(card);
        FrameLayout.LayoutParams ballLayout=new FrameLayout.LayoutParams(size,size,Gravity.TOP|(dockedRight?Gravity.RIGHT:Gravity.LEFT));
        if (!expanded) { ballLayout.gravity=Gravity.TOP|Gravity.LEFT; ballLayout.leftMargin=dockedRight?0:width-size; }
        bubble.setLayoutParams(ballLayout);
        FrameLayout.LayoutParams cardLayout=new FrameLayout.LayoutParams(Math.max(1,width-size-gap),-2);
        cardLayout.leftMargin=dockedRight?0:size+gap; card.setLayoutParams(cardLayout);
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Math.max(size,area.height()),View.MeasureSpec.AT_MOST));
        params.width=width; params.height=Math.max(size,root.getMeasuredHeight());
        params.x=!expanded && hidden>0 ? (dockedRight?area.right-width:area.left)
                :clamp(Math.round(ballX)-(expanded&&dockedRight?width-size:0),area.left,area.right-width);
        params.y=clamp(Math.round(ballY),area.top,area.bottom-params.height);
        if (expanded || hidden==0) ballX=params.x+(expanded&&dockedRight?width-size:0);
        ballY=params.y;
        if (root.isAttachedToWindow()) windows.updateViewLayout(root,params);
    }

    private boolean touch(View view,MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touchedHidden=hidden>0; wake(); if (snap!=null) snap.cancel();
                downX=event.getRawX(); downY=event.getRawY(); originX=ballX; originY=ballY;
                dragging=false; return true;
            case MotionEvent.ACTION_MOVE:
                float dx=event.getRawX()-downX,dy=event.getRawY()-downY;
                if (event.getPointerCount()==1 && (dragging || Math.hypot(dx,dy)>ViewConfiguration.get(context).getScaledTouchSlop())) {
                    dragging=true; expanded=false; setGamePage(false, false);
                    moveTo(originX+dx,originY+dy);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    dragging=false;
                    if (touchedHidden && (dockedRight?event.getRawX()<downX:event.getRawX()>downX)) {
                        expanded=true; relayout();
                    } else dock();
                } else view.performClick();
                scheduleIdle(); return true;
            case MotionEvent.ACTION_CANCEL:
                dragging=false; dock(); scheduleIdle(); return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                dragging=true; return true; // A second finger never activates the panel.
            default: return true;
        }
    }

    private void moveTo(float x,float y) {
        ballX=clamp(Math.round(x),area.left,area.right-dp(42));
        ballY=clamp(Math.round(y),area.top,area.bottom-dp(42)); relayout();
    }
    private void dock() {
        dockedRight=ballX+dp(21)>=area.exactCenterX();
        float destination=dockedRight?area.right-dp(42):area.left;
        if (!ValueAnimator.areAnimatorsEnabled()) moveTo(destination,ballY);
        else {
            snap=ValueAnimator.ofFloat(ballX,destination); snap.setDuration(220);
            snap.setInterpolator(new DecelerateInterpolator());
            snap.addUpdateListener(value -> moveTo((float)value.getAnimatedValue(),ballY)); snap.start();
        }
        StartupSettings.preferences(context).edit().putBoolean("overlay_dock_right",dockedRight)
                .putFloat("overlay_y_fraction",(ballY-area.top)/Math.max(1,area.height()-dp(42))).apply();
    }
    private void wake() {
        handler.removeCallbacks(idle);
        if (root!=null) { animateHidden(0); root.setAlpha(1); }
    }
    private void animateHidden(float target) {
        if (reveal!=null) reveal.cancel();
        if (!ValueAnimator.areAnimatorsEnabled()) { hidden=target; root.setAlpha(1-.65f*hidden); relayout(); return; }
        reveal=ValueAnimator.ofFloat(hidden,target); reveal.setDuration(240);
        reveal.setInterpolator(new DecelerateInterpolator());
        reveal.addUpdateListener(value -> {
            hidden=(float)value.getAnimatedValue();
            if (root!=null) { root.setAlpha(1-.65f*hidden); relayout(); }
        }); reveal.start();
    }
    private void scheduleIdle() {
        handler.removeCallbacks(idle); if (!expanded) handler.postDelayed(idle,IDLE_MS);
    }

    private void detach() {
        cancelEntry(false);
        handler.removeCallbacks(idle);
        handler.removeCallbacks(resetEnd); endConfirmUntil=0;
        if (reveal!=null) { reveal.cancel(); reveal=null; }
        if (pulse!=null) { pulse.cancel(); pulse=null; }
        if (snap!=null) { snap.cancel(); snap=null; }
        if (root!=null) {
            UiMotion.clear(root);root.animate().cancel();
            try { windows.removeViewImmediate(root); } catch (RuntimeException ignored) { }
        }
        root=null; bubble=null; warningIcon=null; endGame=null; channelDot=null;
        gameStatusRow=null; gameStatus=null; markGame=null;
        gameTabs=null; gameChoices=null; statusPage=null; statusTab=null; gamesTab=null; networkMode=null; networkDot=null; showingGames=false;
    }

    @Override public void close() {
        if (Looper.myLooper()!=Looper.getMainLooper()) { handler.post(this::close); return; }
        closed=true; requested=false;ThemePalette.remove(paletteListener); handler.removeCallbacksAndMessages(null); detach();
        if (registered) {
            context.unregisterComponentCallbacks(this);
            StartupSettings.preferences(context).unregisterOnSharedPreferenceChangeListener(startupListener);
            registered=false;
        }
    }
    @Override public void onConfigurationChanged(Configuration configuration) {
        if (requested && !closed) {
            // Game startup can rotate after the entrance has already begun. Retarget
            // and play the full entrance on the final orientation instead of skipping it.
            boolean pending=entry!=null;
            detach(); handler.removeCallbacks(tick); update();
            if(pending&&root!=null&&!closed&&controls.state().running()&&!controls.state().warning()&&UiMotion.enabled())startEntryWindow();
        }
    }
    @Override public void onLowMemory() { }

    private final class OverlayRoot extends FrameLayout {
        OverlayRoot(Context context) { super(context); }
        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            UiMotion.touch(this,event);
            if (event.getActionMasked()==MotionEvent.ACTION_OUTSIDE && expanded) {
                expanded=false; relayout(); scheduleIdle(); return true;
            }
            return super.dispatchTouchEvent(event);
        }
    }

    private class RoundBrandIcon extends ImageView {
        private final android.graphics.Path iconClip=new android.graphics.Path();
        RoundBrandIcon(Context context){
            super(context);setImageDrawable(GlassStyle.brandIcon(context));setImageTintList(null);
            GradientDrawable background=new GradientDrawable();background.setShape(GradientDrawable.OVAL);
            background.setColor(ThemePalette.current().dark?ThemePalette.current().surface:0xFFFFFFFF);setBackground(background);
        }
        @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
            super.onSizeChanged(w,h,oldw,oldh);iconClip.reset();iconClip.addCircle(w/2f,h/2f,Math.min(w,h)/2f,android.graphics.Path.Direction.CW);
        }
        @Override protected void onDraw(Canvas canvas){int saved=canvas.save();canvas.clipPath(iconClip);super.onDraw(canvas);canvas.restoreToCount(saved);}
    }

    private final class GradientBrandTitle extends TextView {
        private android.graphics.Shader gradient;
        GradientBrandTitle(Context context){super(context);setTextColor(ThemePalette.current().accent);}
        @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
            super.onSizeChanged(w,h,oldw,oldh);
            int[] colors=ThemePalette.current().dark?new int[]{0xFF7999FF,0xFF3B8BFF,0xFF5BD7FF}:new int[]{0xFF5365F6,0xFF237FF4,0xFF36C6EC};
            gradient=new android.graphics.LinearGradient(0,0,Math.max(1,w),0,colors,null,android.graphics.Shader.TileMode.CLAMP);
        }
        @Override protected void onDraw(Canvas canvas){getPaint().setShader(gradient);super.onDraw(canvas);}
    }

    private final class BellBubble extends RoundBrandIcon {
        private final Paint ring=new Paint(Paint.ANTI_ALIAS_FLAG);
        private android.graphics.Shader blueRing,blueGlow;
        boolean warning;
        float pulse=1;
        BellBubble(Context context) {
            super(context);
            setElevation(6*getResources().getDisplayMetrics().density); setClipToOutline(true);
        }
        @Override public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked()==MotionEvent.ACTION_UP && !dragging) {
                performClick(); scheduleIdle(); return true;
            }
            return touch(this,event);
        }
        @Override public boolean performClick() { return super.performClick(); }
        @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
            super.onSizeChanged(w,h,oldw,oldh);float x=w/2f,y=h/2f;
            blueRing=new android.graphics.SweepGradient(x,y,new int[]{0xFF5365F6,0xFF237FF4,0xFF36C6EC,0xFF5365F6},null);
            blueGlow=new android.graphics.RadialGradient(x,y,Math.max(1,Math.min(w,h)/2f),new int[]{0x002B7BFF,0x002B7BFF,0xAA3B8BFF,0x0036C6EC},new float[]{0,.7f,.88f,1},android.graphics.Shader.TileMode.CLAMP);
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float density=getResources().getDisplayMetrics().density;
            float light=UiMotion.enabled()?pulse:1,x=getWidth()/2f,y=getHeight()/2f,radius=Math.min(getWidth(),getHeight())/2f;
            if(!warning){ring.setStyle(Paint.Style.FILL);ring.setShader(blueGlow);ring.setAlpha(Math.round(75+140*light));canvas.drawCircle(x,y,radius,ring);}
            ring.setStyle(Paint.Style.STROKE);ring.setStrokeWidth(1.6f*density);ring.setShader(warning?null:blueRing);
            if(warning)ring.setColor(ThemePalette.WARNING);
            ring.setAlpha(warning?Math.round(255*light):Math.round(170+85*light));canvas.drawCircle(x,y,radius-2.5f*density,ring);ring.setShader(null);
        }
    }
}
