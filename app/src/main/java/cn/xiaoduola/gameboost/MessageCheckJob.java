package cn.xiaoduola.gameboost;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.*;
import android.content.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Best-effort system-scheduled checks, without a persistent connection. */
public final class MessageCheckJob extends JobService {
    private static final int JOB=7201,NOTICE=7202;
    private static final String CHANNEL="customer_messages";
    private volatile boolean stopped;private volatile int generation;
    static boolean enabled(Context c){return c.getSharedPreferences("message_checks",0).getBoolean("enabled",false);}
    static boolean permitted(Context c){return c.getSystemService(NotificationManager.class).areNotificationsEnabled()&&(android.os.Build.VERSION.SDK_INT<33||c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==android.content.pm.PackageManager.PERMISSION_GRANTED);}
    static boolean configure(Context c,boolean enable){
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);if(scheduler==null)return false;
        if(!enable){scheduler.cancel(JOB);c.getSystemService(NotificationManager.class).cancel(NOTICE);c.getSharedPreferences("message_checks",0).edit().putBoolean("enabled",false).apply();return true;}
        if(!permitted(c))return false;
        int result=scheduler.schedule(new JobInfo.Builder(JOB,new ComponentName(c,MessageCheckJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15*60*1000L).setPersisted(true).build());
        if(result!=JobScheduler.RESULT_SUCCESS)return false;c.getSharedPreferences("message_checks",0).edit().putBoolean("enabled",true).apply();return true;
    }
    static void restore(Context c){if(enabled(c)&&permitted(c)){JobScheduler scheduler=c.getSystemService(JobScheduler.class);if(scheduler!=null&&scheduler.getPendingJob(JOB)==null)configure(c,true);}}
    @Override public boolean onStartJob(JobParameters params){
        stopped=false;int run=++generation;if(!enabled(this)||!AccountClient.logged(this)||!permitted(this))return false;String owner=AccountClient.email(this);
        new Thread(()->{boolean retry=false;try{JSONObject data=MessageHub.fetch(this);if(!stopped&&run==generation&&owner.equals(AccountClient.email(this))&&enabled(this))notifyUnread(owner,data);}catch(Exception ignored){retry=true;}finally{if(!stopped&&run==generation)jobFinished(params,retry);}},"message-check").start();return true;
    }
    private void notifyUnread(String owner,JSONObject data)throws Exception{
        android.content.SharedPreferences prefs=getSharedPreferences("message_checks",0);String key=AccountCache.key(owner);JSONObject reply=data.optJSONObject("support_latest_reply");long id=reply==null?0:reply.optLong("id");
        boolean support=data.optInt("support_unread")>0&&id>prefs.getLong(key+"_reply",0);JSONArray rows=MessageHub.announcements(this,"system");java.util.ArrayList<String> notices=new java.util.ArrayList<>();
        for(int i=0;i<rows.length();i++){JSONObject a=rows.getJSONObject(i);String seen=key+"_"+MessageHub.readKey(a);if(!getSharedPreferences("message_hub",0).getBoolean(MessageHub.readKey(a),false)&&!prefs.getBoolean(seen,false))notices.add(seen);}
        boolean announcements=!notices.isEmpty();
        if(!support&&!announcements)return;if(stopped||!owner.equals(AccountClient.email(this))||!enabled(this)||!permitted(this))return;
        NotificationManager manager=getSystemService(NotificationManager.class);manager.createNotificationChannel(new NotificationChannel(CHANNEL,"客服与系统公告",NotificationManager.IMPORTANCE_DEFAULT));
        Intent open=new Intent(this,MessageCenterActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent tap=PendingIntent.getActivity(this,NOTICE,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        manager.notify(NOTICE,new Notification.Builder(this,CHANNEL).setSmallIcon(R.mipmap.ic_gameboost_brand).setContentTitle(support?"在线客服有新回复":"有新的系统公告").setContentText("点击进入消息中心查看").setContentIntent(tap).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build());
        android.content.SharedPreferences.Editor saved=prefs.edit().putLong(key+"_reply",Math.max(id,prefs.getLong(key+"_reply",0)));for(String seen:notices)saved.putBoolean(seen,true);saved.apply();
    }
    @Override public boolean onStopJob(JobParameters params){stopped=true;generation++;return enabled(this);}
}
