package cn.xiaoduola.gameboost;

import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

/** Owns one cold-start handoff, independent of server/bootstrap readiness. */
final class LaunchSplashTransition implements AutoCloseable {
    static final long HOLD_MS=1500,EXIT_MS=360;
    private final View home;
    private final LaunchSplashView splash;
    private final Runnable completed;
    private final Runnable firstFrame=this::contentReady,exit=this::exit;
    private boolean systemReady,contentReady,started,exiting,closed;

    LaunchSplashTransition(View home,LaunchSplashView splash,boolean waitForSystem,Runnable completed){
        this.home=home;this.splash=splash;this.completed=completed;systemReady=!waitForSystem;
        splash.setClickable(true);splash.setFocusable(true);
        splash.afterFirstDraw(firstFrame);
    }
    void systemReady(){systemReady=true;startWhenReady();}
    private void contentReady(){contentReady=true;startWhenReady();}
    private void startWhenReady(){
        if(closed||started||!systemReady||!contentReady)return;
        started=true;splash.beginMotion();splash.postDelayed(exit,HOLD_MS);
    }
    private void exit(){
        if(closed||exiting)return;exiting=true;splash.stopMotion();
        if(!UiMotion.enabled()||!splash.isAttachedToWindow()||splash.getWidth()==0){close();return;}
        PathInterpolator easing=new PathInterpolator(.22f,0,.12f,1);
        // Property transforms are vsync-driven and respect the system animator scale.
        // Freeze the artwork before promoting it to a temporary hardware texture.
        home.setTranslationX(home.getWidth()*.08f);home.setAlpha(.96f);
        home.animate().translationX(0).alpha(1).setDuration(EXIT_MS).setInterpolator(easing).withLayer().start();
        splash.animate().translationX(-splash.getWidth()).alpha(.92f).setDuration(EXIT_MS)
                .setInterpolator(easing).withLayer().withEndAction(this::close).start();
    }
    @Override public void close(){
        if(closed)return;closed=true;splash.afterFirstDraw(null);
        splash.removeCallbacks(firstFrame);splash.removeCallbacks(exit);splash.stopMotion();
        splash.animate().cancel();home.animate().cancel();home.setAlpha(1);home.setTranslationX(0);home.setTranslationY(0);
        if(splash.getParent() instanceof ViewGroup parent)parent.removeView(splash);
        completed.run();
    }
}
