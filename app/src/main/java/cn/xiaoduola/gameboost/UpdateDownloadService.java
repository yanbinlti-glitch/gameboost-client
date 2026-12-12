package cn.xiaoduola.gameboost;

import android.app.*;
import android.content.*;
import android.os.*;
import java.io.File;
import java.lang.ref.WeakReference;
import java.util.concurrent.CopyOnWriteArrayList;
import org.json.JSONObject;

/** User-started foreground download; the task owns application context, never an Activity. */
public final class UpdateDownloadService extends Service {
    private static final int NOTICE=7301;
    private static final String CHANNEL="app_downloads",PAUSE="pause";
    private static final Handler main=new Handler(Looper.getMainLooper());
    interface Observer {void changed(Snapshot state);}
    static final class Snapshot {
        final JSONObject release;final AppUpdateController.DownloadState state;final long bytes,total,speed;final String text;final File file;
        Snapshot(Task t){release=t.release;state=t.state;bytes=t.bytes;total=t.total;speed=t.speed;text=t.text;file=t.file;}
        boolean matches(JSONObject r){return r!=null&&release.optLong("version_code")==r.optLong("version_code")&&release.optString("sha256").equals(r.optString("sha256"));}
    }
    private static final class Task {
        final JSONObject release;volatile AppUpdateController.DownloadState state=AppUpdateController.DownloadState.DOWNLOADING;
        volatile long bytes,total,speed;volatile String text="连接下载服务器…";volatile File file;volatile ApkDownload download;boolean started;volatile boolean finished;
        Task(JSONObject r){release=r;total=r.optLong("size");}
    }
    private static volatile Task current;
    private Task owned;
    private static final CopyOnWriteArrayList<WeakReference<Observer>> observers=new CopyOnWriteArrayList<>();
    private PowerManager.WakeLock wake;
    static synchronized Snapshot snapshot(Context c){
        if(current==null){JSONObject saved=AccountCache.read(c,"application","download");if(saved.has("version_code")&&MessageHub.newer(saved)){current=new Task(saved);current.state=AppUpdateController.DownloadState.PAUSED;current.text="下载已中断，可继续下载";}}
        return current==null?null:new Snapshot(current);
    }
    static void observe(Observer observer){remove(observer);observers.add(new WeakReference<>(observer));}
    static void remove(Observer observer){observers.removeIf(ref->ref.get()==null||ref.get()==observer);}
    private static void publish(Task task){main.post(()->{if(current!=task)return;Snapshot state=new Snapshot(task);for(WeakReference<Observer> ref:observers){Observer observer=ref.get();if(observer==null)observers.remove(ref);else observer.changed(state);}});}
    static synchronized void start(Context c,JSONObject release)throws Exception{
        ApkDownload.validate(release);
        if(current!=null&&(current.state==AppUpdateController.DownloadState.DOWNLOADING||current.state==AppUpdateController.DownloadState.PAUSING)){if(new Snapshot(current).matches(release))return;throw new java.io.IOException("请先暂停当前版本下载");}
        if(current!=null&&current.started&&!current.finished)throw new java.io.IOException("下载任务正在收尾，请稍后重试");
        Task task=new Task(new JSONObject(release.toString()));AccountCache.write(c,"application","download",task.release);current=task;publish(task);
        try{c.startForegroundService(new Intent(c,UpdateDownloadService.class));}catch(Exception e){task.state=AppUpdateController.DownloadState.FAILED;task.text="无法启动后台下载，请返回前台重试";publish(task);throw e;}
    }
    static synchronized void pause(){if(current==null)return;Task task=current;if(task.state!=AppUpdateController.DownloadState.DOWNLOADING)return;task.state=AppUpdateController.DownloadState.PAUSING;task.text="正在暂停，已下载内容会保留…";if(task.download!=null)task.download.close();publish(task);}
    @Override public void onCreate(){super.onCreate();getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,"应用更新下载",NotificationManager.IMPORTANCE_LOW));startForeground(NOTICE,notification("正在准备更新下载",0,0));}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null&&PAUSE.equals(intent.getAction())){pause();return START_NOT_STICKY;}
        final Task task; synchronized(UpdateDownloadService.class){task=current;if(task==null||task.started){if(task==null)stopSelf(startId);return START_NOT_STICKY;}task.started=true;owned=task;}
        PowerManager manager=getSystemService(PowerManager.class);wake=manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,getPackageName()+":app-download");wake.acquire(30*60*1000L);
        new Thread(()->runTask(task,startId),"app-update-service").start();return START_NOT_STICKY;
    }
    private void runTask(Task task,int startId){
        try{
            task.download=new ApkDownload(getApplicationContext());if(task.state==AppUpdateController.DownloadState.PAUSING)task.download.close();
            File file=task.download.run(task.release,new ApkDownload.Progress(){
                @Override public void update(long bytes,long total,long speed){if(task.download.isCancelled())return;task.bytes=bytes;task.total=total;task.speed=speed;task.text=speed<1048576?String.format(java.util.Locale.CHINA,"下载中 %.1f KiB/s",speed/1024d):String.format(java.util.Locale.CHINA,"下载中 %.1f MiB/s",speed/1048576d);publish(task);updateNotice(task);}
                @Override public void state(String text){if(!task.download.isCancelled()){task.text=text;publish(task);}}
            });
            if(task.download.isCancelled())throw new java.io.IOException("已暂停，可继续下载");AppUpdateController.verifyPackage(getApplicationContext(),file,task.release);
            if(task.download.isCancelled())throw new java.io.IOException("已暂停，可继续下载");task.file=file;task.bytes=task.total;task.state=AppUpdateController.DownloadState.VERIFIED;task.text="安装包校验通过，点击安装新版本";
        }catch(Exception e){task.state=task.download!=null&&task.download.isCancelled()?AppUpdateController.DownloadState.PAUSED:AppUpdateController.DownloadState.FAILED;task.text=task.state==AppUpdateController.DownloadState.PAUSED?"已暂停，可继续下载":e.getMessage()==null?"下载未完成，请继续下载":e.getMessage();}
        finally{synchronized(UpdateDownloadService.class){publish(task);releaseWake();stopForeground(STOP_FOREGROUND_REMOVE);getSystemService(NotificationManager.class).notify(NOTICE,notification(task.text,task.bytes,task.total));stopSelf(startId);task.finished=true;}}
    }
    private Notification notification(String text,long bytes,long total){
        Intent open=new Intent(this,MainActivity.class).setAction(getPackageName()+".SHOW_UPDATE_DOWNLOAD").putExtra("show_update_download",true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent tap=PendingIntent.getActivity(this,NOTICE,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder=new Notification.Builder(this,CHANNEL).setSmallIcon(R.mipmap.ic_gameboost_brand).setContentTitle("小哆啦应用更新").setContentText(text).setContentIntent(tap).setOnlyAlertOnce(true).setAutoCancel(true);
        if(current!=null&&current.state==AppUpdateController.DownloadState.DOWNLOADING){PendingIntent pause=PendingIntent.getService(this,NOTICE,new Intent(this,UpdateDownloadService.class).setAction(PAUSE),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);builder.setOngoing(true).setProgress(1000,total==0?0:(int)Math.min(1000,bytes*1000/Math.max(1,total)),total<=0).addAction(new Notification.Action.Builder(null,"暂停下载",pause).build());}
        return builder.build();
    }
    private long lastNotice;
    private void updateNotice(Task task){long now=SystemClock.elapsedRealtime();if(now-lastNotice<1000)return;lastNotice=now;getSystemService(NotificationManager.class).notify(NOTICE,notification(task.text,task.bytes,task.total));}
    @Override public void onTimeout(int startId,int type){pause();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf(startId);}
    private synchronized void releaseWake(){if(wake!=null){if(wake.isHeld())wake.release();wake=null;}}
    @Override public void onDestroy(){Task task=owned;if(task!=null&&task.download!=null&&task.state==AppUpdateController.DownloadState.DOWNLOADING)pause();releaseWake();super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}
