package cn.xiaoduola.gameboost;

/** Foreground-only reads use each page's existing lifecycle/refresh ownership checks. */
final class AnnouncementPoller {
    private final ClientActivity host;
    private final Runnable read;
    private final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable poll=new Runnable(){@Override public void run(){if(host.visible&&!host.isFinishing()&&!host.isDestroyed()){read.run();handler.postDelayed(this,5000);}}};
    AnnouncementPoller(ClientActivity host,Runnable read){this.host=host;this.read=read;}
    void start(){stop();handler.postDelayed(poll,5000);}
    void stop(){handler.removeCallbacks(poll);}
}
