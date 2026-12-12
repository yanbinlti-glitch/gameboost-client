package cn.xiaoduola.gameboost;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.widget.*;
import java.io.File;
import org.json.JSONArray;
import org.json.JSONObject;

/** One startup choice per process. Rotation reattaches the same outstanding dialog. */
final class AppUpdateController {
    private static boolean consumed;
    private static JSONObject active;
    private static boolean activeUpdate;
    private static boolean installPending;
    private final Activity host;
    private boolean sharedDownloads;
    private final UpdateDownloadService.Observer sharedObserver=this::sharedChanged;
    private Dialog dialog;
    private ApkDownload downloader;
    private File verified;
    private boolean closed,working,waitingSettings;
    private JSONObject release;
    private TextView status,action,cancel,percent;
    enum DownloadState {READY,DOWNLOADING,PAUSING,PAUSED,FAILED,VERIFIED}
    private DownloadState downloadState=DownloadState.READY;
    interface DownloadFactory {ApkDownload create();}
    private final DownloadFactory downloadFactory;
    private int downloadGeneration;

    private ProgressBar progress;
    AppUpdateController(Activity host){this(host,()->new ApkDownload(host.getApplicationContext()));sharedDownloads=true;}
    AppUpdateController(Activity host,DownloadFactory factory){this.host=host;downloadFactory=factory;ApkDownload.cleanup(host);}
    boolean showing(){return dialog!=null&&dialog.isShowing();}
    boolean forced(){return showing()&&release!=null&&release.optBoolean("force_update");}
    boolean showDownloadProgress(){
        if(closed||host.isFinishing())return false;
        UpdateDownloadService.Snapshot state=UpdateDownloadService.snapshot(host);
        if(state==null||!MessageHub.newer(state.release))return false;
        if(forced()||showing()&&state.matches(release))return true;
        if(dialog instanceof MotionDialog motion)motion.dismissImmediately();else if(dialog!=null)dialog.dismiss();
        active=null;consumed=true;showUpdate(state.release);return true;
    }
    void startup(){reconcileAnnouncements();if(showing()||closed||host.isFinishing())return;if(active!=null){if(activeUpdate)showUpdate(active);else showAnnouncement(active);return;}if(consumed)return;JSONObject data=MessageHub.snapshot(host),r=data.optJSONObject("release");if(MessageHub.updatePopup(host,r)){consumed=true;showUpdate(r);}else{JSONObject a=MessageHub.popup(host);if(a!=null){consumed=true;showAnnouncement(a);}}}
    void reconcileAnnouncements(){
        if(active==null||activeUpdate)return;JSONArray rows=MessageHub.announcements(host);
        for(int i=0;i<rows.length();i++){JSONObject item=rows.optJSONObject(i);if(item!=null&&item.optLong("id")==active.optLong("id")&&item.optInt("popup")==1)return;}
        active=null;if(dialog instanceof MotionDialog motion)motion.dismissImmediately();else if(dialog!=null)dialog.dismiss();
    }
    void manual(JSONObject r){if(showing()||closed||host.isFinishing())return;if(MessageHub.newer(r)){consumed=true;showUpdate(r);}else{release=null;dialog=new PaletteDialogBuilder(host).setTitle("已是最新版本").setMessage("当前版本 v"+BuildConfig.VERSION_NAME+"，暂无可用更新。").setPositiveButton("知道了",(d,which)->d.dismiss()).create();dialog.show();}}
    private int dp(float n){return Math.round(host.getResources().getDisplayMetrics().density*n);}
    private TextView label(String value,int size,int color){TextView t=new TextView(host);t.setText(value);t.setTextColor(color);t.setTextSize(size);t.setIncludeFontPadding(false);t.setLineSpacing(dp(3),1);return t;}
    private TextView button(LinearLayout parent,String title,Runnable run){TextView t=label(title,14,ThemePalette.current().muted);t.setGravity(Gravity.CENTER);t.setMinHeight(dp(40));t.setOnClickListener(v->run.run());parent.addView(t,parent.getOrientation()==LinearLayout.HORIZONTAL?new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(-1,-2));return t;}
    private void gap(LinearLayout parent,int height){parent.addView(new View(host),new LinearLayout.LayoutParams(1,dp(height)));}
    private void primary(TextView button){ThemePalette p=ThemePalette.current();button.setTextSize(16);button.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));button.setTextColor(p.onAccent);button.setMinHeight(dp(48));button.setPadding(dp(12),dp(10),dp(12),dp(10));button.setBackground(p.dark?GlassStyle.primary(host):new SoftSurfaceDrawable(host,24,p.primaryColors(),false));GlassStyle.softShadow(button,p.dark?3:5);}
    @android.annotation.SuppressLint("ViewConstructor") // Programmatic bounds require the host and a maximum height.
    private final class BoundedPanel extends FrameLayout {
        private final int maximum;
        BoundedPanel(int maximum){super(host);this.maximum=maximum;}
        @Override protected void onMeasure(int w,int h){int limit=View.MeasureSpec.getMode(h)==View.MeasureSpec.UNSPECIFIED?maximum:Math.min(maximum,View.MeasureSpec.getSize(h));super.onMeasure(w,View.MeasureSpec.makeMeasureSpec(Math.max(1,limit),View.MeasureSpec.AT_MOST));}
    }
    @android.annotation.SuppressLint("ClickableViewAccessibility") // Observe ownership only; native ScrollView still handles every touch and accessibility action.
    private void isolateNotesScroll(ScrollView scroll){
        scroll.setNestedScrollingEnabled(false);
        scroll.setOnTouchListener((view,event)->{
            int action=event.getActionMasked();
            if(view.getParent()!=null){
                if(action==android.view.MotionEvent.ACTION_DOWN||action==android.view.MotionEvent.ACTION_MOVE)view.getParent().requestDisallowInterceptTouchEvent(true);
                else if(action==android.view.MotionEvent.ACTION_UP||action==android.view.MotionEvent.ACTION_CANCEL)view.getParent().requestDisallowInterceptTouchEvent(false);
            }
            return false;
        });
    }
    private LinearLayout create(String title,String tag,String content,boolean rocket,boolean compact){
        dialog=new MotionDialog(host);dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);ThemePalette p=ThemePalette.current();
        LinearLayout body=new LinearLayout(host);body.setTag("popup_card");body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(20),dp(compact?14:18),dp(20),dp(compact?8:12));body.setBackground(GlassStyle.surface(host,22,GlassStyle.NORMAL));
        LinearLayout.LayoutParams artwork=new LinearLayout.LayoutParams(dp(48),dp(48));artwork.gravity=Gravity.CENTER_HORIZONTAL;body.addView(new PopupArtworkView(host,rocket),artwork);gap(body,compact?6:8);
        TextView heading=label(title,20,p.text);heading.setTag("popup_title");heading.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));heading.setGravity(Gravity.CENTER);heading.setLines(2);heading.setEllipsize(android.text.TextUtils.TruncateAt.END);heading.setContentDescription(title);UiTypography.apply(heading);body.addView(heading,new LinearLayout.LayoutParams(-1,(int)Math.ceil(heading.getTextSize()*(compact?2.6f:2.8f))+dp(3)));
        gap(body,compact?4:6);TextView category=label(tag,11,p.accent);category.setTag("popup_category");category.setMaxLines(1);category.setEllipsize(android.text.TextUtils.TruncateAt.END);category.setGravity(Gravity.CENTER);UiTypography.apply(category);body.addView(category,new LinearLayout.LayoutParams(-1,(int)Math.ceil(category.getTextSize()*1.6f)));
        gap(body,compact?10:14);ScrollView scroll=new ElasticScrollView(host);isolateNotesScroll(scroll);scroll.setTag("popup_notes_scroll");scroll.setVerticalScrollBarEnabled(false);TextView notes=label(content,14,p.text);notes.setTag("popup_notes");notes.setPadding(dp(12),dp(11),dp(12),dp(11));scroll.setBackground(GlassStyle.inset(host,14));scroll.addView(notes,new ScrollView.LayoutParams(-1,-2));BoundedPanel noteBox=new BoundedPanel(dp(160));noteBox.setTag("popup_notes_viewport");noteBox.addView(scroll,new FrameLayout.LayoutParams(-1,dp(160)));body.addView(noteBox,new LinearLayout.LayoutParams(-1,dp(160)));
        ElasticScrollView outer=new ElasticScrollView(host);outer.setTag("popup_outer_scroll");outer.setVerticalScrollBarEnabled(false);outer.setPadding(dp(8),dp(8),dp(8),dp(8));outer.addView(body,new ScrollView.LayoutParams(-1,-2));BoundedPanel viewport=new BoundedPanel(Math.max(1,host.getResources().getDisplayMetrics().heightPixels-dp(72)));viewport.setTag("popup_dialog_viewport");viewport.addView(outer,new FrameLayout.LayoutParams(-1,-2));dialog.setContentView(viewport);dialog.setCanceledOnTouchOutside(false);return body;
    }
    private void display(){if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);dialog.getWindow().setLayout(Math.min(dp(352),Math.max(1,host.getResources().getDisplayMetrics().widthPixels-dp(32))),ViewGroup.LayoutParams.WRAP_CONTENT);dialog.getWindow().setGravity(Gravity.CENTER);}dialog.show();}
    private void showAnnouncement(JSONObject a){release=null;active=a;activeUpdate=false;boolean update="update".equals(a.optString("kind"));LinearLayout body=create(a.optString("title"),update?"版本更新":"系统公告",a.optString("body"),update,false);Runnable dismiss=()->{host.getSharedPreferences("message_hub",0).edit().putBoolean("closed_"+a.optLong("id"),true).apply();JSONArray rows=new JSONArray();rows.put(a);MessageHub.read(host,rows);active=null;dialog.dismiss();};gap(body,16);TextView acknowledge=button(body,"我知道了",dismiss);acknowledge.setTag("popup_acknowledge");primary(acknowledge);dialog.setOnCancelListener(d->dismiss.run());display();}
    private void showUpdate(JSONObject r){verified=null;working=false;release=r;active=r;activeUpdate=true;boolean force=r.optBoolean("force_update");String title=r.optString("title").trim();MessageHub.updateShown(host,r);LinearLayout body=create(title.isEmpty()?"发现新版本 v"+r.optString("version_name"):title,"版本更新",r.optString("changelog"),true,true);
        gap(body,10);ThemePalette p=ThemePalette.current();progress=new ProgressBar(host,null,android.R.attr.progressBarStyleHorizontal);progress.setTag("popup_download_progress");progress.setMax(1000);GradientDrawable track=new GradientDrawable();track.setColor(p.inset);track.setCornerRadius(dp(3));GradientDrawable fill=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,p.primaryColors());fill.setCornerRadius(dp(3));LayerDrawable layers=new LayerDrawable(new android.graphics.drawable.Drawable[]{track,new ClipDrawable(fill,Gravity.START,ClipDrawable.HORIZONTAL)});layers.setId(0,android.R.id.background);layers.setId(1,android.R.id.progress);progress.setProgressTintList(null);progress.setProgressBackgroundTintList(null);progress.setProgressDrawable(layers);body.addView(progress,new LinearLayout.LayoutParams(-1,dp(6)));
        LinearLayout meter=new LinearLayout(host);meter.setGravity(Gravity.CENTER_VERTICAL);meter.setPadding(0,dp(4),0,0);meter.setMinimumHeight(dp(22));status=label("准备下载 · "+String.format(java.util.Locale.CHINA,"%.1f MiB",r.optLong("size")/1048576.0),12,p.muted);status.setTag("popup_download_status");status.setSingleLine(true);status.setEllipsize(android.text.TextUtils.TruncateAt.END);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);meter.addView(status,new LinearLayout.LayoutParams(0,-2,1));percent=label("0%",12,p.muted);percent.setTag("popup_download_percent");percent.setTypeface(Typeface.MONOSPACE);percent.setGravity(Gravity.END);LinearLayout.LayoutParams percentage=new LinearLayout.LayoutParams(-2,-2);percentage.setMarginStart(dp(8));meter.addView(percent,percentage);body.addView(meter);gap(body,10);
        LinearLayout buttons=new LinearLayout(host);buttons.setTag("popup_update_buttons");buttons.setGravity(Gravity.CENTER_VERTICAL);body.addView(buttons,new LinearLayout.LayoutParams(-1,-2));
        action=button(buttons,"立即更新",()->{if(verified!=null)install();else download();});action.setTag("popup_update_action");primary(action);
        LinearLayout.LayoutParams left=(LinearLayout.LayoutParams)action.getLayoutParams();left.setMarginEnd(dp(6));action.setLayoutParams(left);
        cancel=button(buttons,"稍后更新",this::secondaryAction);cancel.setTag(force?"popup_update_secondary":"popup_later");primary(cancel);
        LinearLayout.LayoutParams right=(LinearLayout.LayoutParams)cancel.getLayoutParams();right.setMarginStart(dp(6));cancel.setLayoutParams(right);
        for(TextView control:new TextView[]{action,cancel}){control.setMaxLines(1);control.setAutoSizeTextTypeUniformWithConfiguration(10,16,1,android.util.TypedValue.COMPLEX_UNIT_SP);UiMotion.bindPress(control);}
        setDownloadState(DownloadState.READY);
        dialog.setCancelable(!force);dialog.setOnCancelListener(d->{MessageHub.updateLater(host,r);active=null;if(downloader!=null)downloader.close();});display();if(sharedDownloads)attachShared();if(installPending&&host.getPackageManager().canRequestPackageInstalls()){installPending=false;download();}
    }
    private void showError(String text){status.setText(text);status.setContentDescription(text);}
    private void setDownloadState(DownloadState state){
        downloadState=state;
        action.setText(state==DownloadState.VERIFIED?"安装新版本":state==DownloadState.DOWNLOADING||state==DownloadState.PAUSING?"更新中":"立即更新");
        action.setEnabled(state==DownloadState.READY||state==DownloadState.FAILED||state==DownloadState.VERIFIED);
        cancel.setText(release.optBoolean("force_update")&&(state==DownloadState.READY||state==DownloadState.VERIFIED)?"暂停下载":state==DownloadState.DOWNLOADING?"暂停下载":state==DownloadState.PAUSING?"暂停中…":state==DownloadState.PAUSED||state==DownloadState.FAILED?"继续下载":"稍后更新");
        cancel.setEnabled(state!=DownloadState.PAUSING&&(!(state==DownloadState.READY||state==DownloadState.VERIFIED)||!release.optBoolean("force_update")));
        secondaryStyle(!release.optBoolean("force_update")&&(state==DownloadState.READY||state==DownloadState.VERIFIED));
    }
    private void secondaryStyle(boolean later){
        ThemePalette p=ThemePalette.current();primary(cancel);
        if(later){cancel.setElevation(0);cancel.setTextColor(p.accent);GradientDrawable outline=new GradientDrawable();outline.setColor(android.graphics.Color.TRANSPARENT);outline.setCornerRadius(dp(24));outline.setStroke(Math.max(1,dp(.75f)),ThemePalette.alpha(p.accent,.7f));cancel.setBackground(outline);}
        else{cancel.setTextColor(0xFF654B16);int[] yellow={0xFFFFEAAF,0xFFFFE1A0};cancel.setBackground(p.dark?GlassStyle.gradient(host,24,yellow,0,0):new SoftSurfaceDrawable(host,24,yellow,false));}
        cancel.setPadding(dp(12),dp(10),dp(12),dp(10));
        cancel.setAutoSizeTextTypeUniformWithConfiguration(10,16,1,android.util.TypedValue.COMPLEX_UNIT_SP);
    }
    private void secondaryAction(){
        if(downloadState==DownloadState.DOWNLOADING){setDownloadState(DownloadState.PAUSING);status.setText("正在暂停，已下载内容会保留…");if(sharedDownloads)UpdateDownloadService.pause();else if(downloader!=null)downloader.close();}
        else if(downloadState==DownloadState.PAUSED||downloadState==DownloadState.FAILED)download();
        else if(downloadState!=DownloadState.PAUSING&&!release.optBoolean("force_update")){MessageHub.updateLater(host,release);active=null;if(downloader!=null)downloader.close();dialog.dismiss();}
    }
    private void showTransfer(long bytes,long total,long speed){
        long boundedTotal=Math.max(1,total),boundedBytes=Math.min(boundedTotal,Math.max(0,bytes));progress.setProgress((int)(boundedBytes*1000/boundedTotal));percent.setText(String.format(java.util.Locale.CHINA,"%.0f%%",boundedBytes*100.0/boundedTotal));
        status.setText(speed<1048576?String.format(java.util.Locale.CHINA,"下载中 %.1f KiB/s",Math.max(0,speed)/1024.0):String.format(java.util.Locale.CHINA,"下载中 %.1f MiB/s",speed/1048576.0));
    }
    private void attachShared(){UpdateDownloadService.observe(sharedObserver);UpdateDownloadService.Snapshot state=UpdateDownloadService.snapshot(host);if(state!=null)sharedChanged(state);}
    private void sharedChanged(UpdateDownloadService.Snapshot state){
        if(closed||!showing()||!state.matches(release))return;
        working=state.state==DownloadState.DOWNLOADING||state.state==DownloadState.PAUSING;verified=state.file;setDownloadState(state.state);
        if(state.state==DownloadState.DOWNLOADING)showTransfer(state.bytes,state.total,state.speed);
        else if(state.state==DownloadState.VERIFIED){progress.setProgress(1000);percent.setText(String.format(java.util.Locale.CHINA,"%.0f%%",100d));}
        status.setText(state.text);
    }
    private void download(){
        if(sharedDownloads){if(closed||working)return;if(verified!=null&&downloadState==DownloadState.VERIFIED){install();return;}try{UpdateDownloadService.start(host,release);attachShared();}catch(Exception e){working=false;setDownloadState(DownloadState.FAILED);showError(e.getMessage()==null?"下载任务无法启动，请重试":e.getMessage());}return;}
        if(working||closed)return;working=true;setDownloadState(DownloadState.DOWNLOADING);status.setText("连接下载服务器…");
        downloader=downloadFactory.create();final ApkDownload task=downloader;final Dialog owner=dialog;final int generation=++downloadGeneration;JSONObject info=release;
        new Thread(()->{try{
            File file=task.run(info,new ApkDownload.Progress(){
                @Override public void update(long bytes,long total,long speed){host.runOnUiThread(()->{if(acceptTransfer(owner,generation,task))showTransfer(bytes,total,speed);});}
                @Override public void state(String value){host.runOnUiThread(()->{if(acceptTransfer(owner,generation,task))status.setText(value);});}
            });
            if(task.isCancelled())throw new java.io.IOException("已暂停，可继续下载");verifyPackage(file,info);
            host.runOnUiThread(()->{if(!ownsDownload(owner,generation))return;working=false;if(task.isCancelled()){setDownloadState(DownloadState.PAUSED);status.setText("已暂停，可继续下载");return;}verified=file;progress.setProgress(1000);percent.setText(String.format(java.util.Locale.CHINA,"%.0f%%",100d));setDownloadState(DownloadState.VERIFIED);status.setText("SHA-256、包名、版本与签名校验通过");install();});
        }catch(Exception e){host.runOnUiThread(()->{if(!ownsDownload(owner,generation))return;working=false;setDownloadState(task.isCancelled()?DownloadState.PAUSED:DownloadState.FAILED);showError(task.isCancelled()?"已暂停，可继续下载":e.getMessage()==null?"下载未完成，请继续下载":e.getMessage());});}},"app-update").start();
    }
    private boolean ownsDownload(Dialog owner,int generation){return !closed&&showing()&&dialog==owner&&downloadGeneration==generation;}
    private boolean acceptTransfer(Dialog owner,int generation,ApkDownload task){return ownsDownload(owner,generation)&&working&&downloadState==DownloadState.DOWNLOADING&&!task.isCancelled();}
    @SuppressWarnings("deprecation")
    private void verifyPackage(File file,JSONObject info)throws Exception{verifyPackage(host,file,info);}
    @SuppressWarnings("deprecation")
    static void verifyPackage(android.content.Context host,File file,JSONObject info)throws Exception{PackageManager pm=host.getPackageManager();PackageInfo archive=pm.getPackageArchiveInfo(file.getPath(),PackageManager.GET_SIGNATURES),installed=pm.getPackageInfo(host.getPackageName(),PackageManager.GET_SIGNATURES);if(archive==null||!host.getPackageName().equals(archive.packageName)||archive.versionCode!=info.optLong("version_code")||!java.util.Objects.equals(archive.versionName,info.optString("version_name"))||archive.signatures==null||installed.signatures==null||!new java.util.HashSet<Signature>(java.util.Arrays.asList(archive.signatures)).equals(new java.util.HashSet<Signature>(java.util.Arrays.asList(installed.signatures)))){if(!file.delete())throw new java.io.IOException("安装包身份不符且清理失败");throw new java.io.IOException("安装包包名、版本或签名不符，请联系管理员");}}
    private void install(){if(verified==null||closed)return;try{if(!host.getPackageManager().canRequestPackageInstalls()){waitingSettings=true;installPending=true;status.setText("请允许本应用安装更新，返回后继续");host.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+host.getPackageName())));return;}installPending=false;Uri uri=androidx.core.content.FileProvider.getUriForFile(host,host.getPackageName()+".updates",verified);host.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));status.setText("已打开系统安装界面；未完成时可再次安装");}catch(Exception e){showError("无法打开安装界面，请确认系统安装权限后重试");}}
    void resume(){if(waitingSettings){waitingSettings=false;installPending=false;if(host.getPackageManager().canRequestPackageInstalls())install();else showError("尚未授权，可点击安装新版本重试");}}
    void close(){closed=true;UpdateDownloadService.remove(sharedObserver);if(!sharedDownloads&&downloader!=null)downloader.close();if(dialog instanceof MotionDialog motion)motion.dismissImmediately();else if(dialog!=null)dialog.dismiss();}
}
