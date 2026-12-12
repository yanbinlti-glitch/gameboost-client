package cn.xiaoduola.gameboost;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;

/** Category summaries share the existing bootstrap, support and announcement read state. */
public final class MessageCenterActivity extends ClientActivity {
    private LinearLayout rows;
    private String rendered="";
    private final AnnouncementPoller polling=new AnnouncementPoller(this,this::load);
    @Override public void onCreate(Bundle state){super.onCreate(state);page("消息中心");pageAction("提醒",this::notificationSettings);rows=column();rows.setClipChildren(false);rows.setClipToPadding(false);content.addView(rows);pullToRefresh(this::load);draw();}
    @Override protected void onResume(){super.onResume();draw();load();polling.start();}
    @Override protected void onPause(){polling.stop();super.onPause();}
    @Override protected void onDestroy(){polling.stop();super.onDestroy();}
    private void notificationSettings(){
        boolean enabled=MessageCheckJob.enabled(this);new PaletteDialogBuilder(this).setTitle("后台消息提醒").setMessage((enabled?"已开启":"未开启")+"。开启后由 Android 定期检查客服回复和系统公告，通常以 15 分钟为调度周期，省电、断网或系统限制可能延迟；强制停止后需重新打开 App。消息内容不会显示在通知预览中。")
            .setNegativeButton("返回",null).setPositiveButton(enabled?"关闭提醒":"开启提醒",(d,w)->{if(enabled){MessageCheckJob.configure(this,false);message.setText("后台提醒已关闭");}else if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},72);else enableChecks();}).show();
    }
    private void enableChecks(){message.setText(MessageCheckJob.configure(this,true)?"后台提醒已开启，系统限制下可能延迟":"无法开启提醒，请在系统设置中允许通知后重试");}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){super.onRequestPermissionsResult(request,permissions,grants);if(request==72)enableChecks();}
    private void load(){refresh(()->MessageHub.fetch(this),result->{if(visible){JSONObject current=MessageHub.snapshot(this);current.remove("server_time");current.remove("_received_elapsed_ms");String signature=current.toString();if(!signature.equals(rendered)){draw();rendered=signature;}}});}
    private void draw(){
        rows.removeAllViews();JSONObject system=MessageHub.announcements(this,"system").optJSONObject(0),snapshot=MessageHub.snapshot(this),reply=snapshot.optJSONObject("support_latest");
        conversation("system","系统公告",summary(system,"暂无系统公告"),time(system),MessageHub.announcementUnread(this,"system"),()->announcements("system"));
        conversation("support","在线客服",reply==null?"有问题，随时留言给小哆啦":reply.optString("body"),time(reply),snapshot.optInt("support_unread"),()->open(SupportChatActivity.class));
    }
    private void announcements(String category){startActivity(new Intent(this,AnnouncementsActivity.class).putExtra("category",category));}
    private String summary(JSONObject item,String empty){if(item==null)return empty;String body=item.optString("body").trim();return body.isEmpty()?item.optString("title",empty):body;}
    private double time(JSONObject item){if(item==null)return 0;double updated=item.optDouble("updated_at",0);return updated>0?updated:item.optDouble("created_at",0);}
    private String relative(double at){long seconds=System.currentTimeMillis()/1000-(long)at;return at>0&&seconds>=86400&&seconds<172800?"昨天":MessageHub.relative(at);}
    private TextView unread(int count,String key){
        TextView badge=label(count>99?"99+":String.valueOf(count),11,0xFFFFFFFF,true);badge.setTag("message_unread_"+key);badge.setIncludeFontPadding(false);badge.setGravity(Gravity.CENTER);badge.setPadding(dp(6),dp(3),dp(6),dp(3));badge.setMinWidth(dp(20));badge.setMinHeight(dp(20));badge.setBackground(GlassStyle.gradient(this,10,new int[]{0xFFF24763,0xFFF24763},0,0));badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return badge;
    }
    private void conversation(String key,String title,String preview,double at,int unread,Runnable open){
        boolean roomy=getResources().getConfiguration().fontScale>1.3f||getResources().getConfiguration().screenWidthDp<360;unread=Math.max(0,unread);
        LinearLayout row=card();row.setTag("message_category_"+key);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(104));row.setPadding(dp(16),dp(16),dp(16),dp(16));row.setBackground(GlassStyle.surface(this,20,GlassStyle.NORMAL));GlassStyle.softShadow(row,ThemePalette.current().dark?2:6);row.setClipChildren(false);row.setClipToPadding(false);
        int badgeSize=getResources().getConfiguration().fontScale>1.3f?52:48;row.addView(iconBadge(key,badgeSize),new LinearLayout.LayoutParams(dp(badgeSize),dp(badgeSize)));
        LinearLayout words=column();words.setPadding(dp(12),0,roomy?0:dp(8),0);if(!roomy)words.setMinimumHeight(dp(68));
        TextView heading=label(title,17,ThemePalette.current().text,true);heading.setTag("message_title_"+key);heading.setMaxLines(roomy?2:1);heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if(roomy){LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);top.addView(heading,new LinearLayout.LayoutParams(0,-2,1));if(unread>0)top.addView(unread(unread,key),new LinearLayout.LayoutParams(-2,-2));words.addView(top);}else words.addView(heading);
        gap(words,5);TextView line=label(preview.replace('\n',' ').replace('\r',' '),13,ThemePalette.mix(ThemePalette.current().text,ThemePalette.current().muted,.35f),false);line.setTag("message_preview_"+key);line.setMaxLines(2);line.setEllipsize(android.text.TextUtils.TruncateAt.END);line.setLineSpacing(dp(2),1);words.addView(line,new LinearLayout.LayoutParams(-1,-2));
        TextView clock=label(relative(at),11,ThemePalette.current().muted,false);clock.setTag("message_time_"+key);clock.setGravity(Gravity.END);clock.setMaxLines(1);clock.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        if(roomy){if(at>0){gap(words,8);words.addView(clock,new LinearLayout.LayoutParams(-1,-2));}}
        else{LinearLayout right=column();right.setGravity(Gravity.END);right.addView(clock,new LinearLayout.LayoutParams(-1,-2));right.addView(new View(this),new LinearLayout.LayoutParams(1,0,1));if(unread>0)right.addView(unread(unread,key),new LinearLayout.LayoutParams(-2,-2));int rightWidth=Math.max(dp(56),(int)Math.ceil(clock.getPaint().measureText(clock.getText().toString())+dp(1)));row.addView(right,new LinearLayout.LayoutParams(rightWidth,dp(68)));}
        row.setOnClickListener(v->open.run());row.setFocusable(true);row.setContentDescription(title+"，"+preview+"，"+relative(at)+"，未读 "+unread);rows.addView(row,new LinearLayout.LayoutParams(-1,-2));gap(rows,12);
    }
    private View iconBadge(String key,int size){
        boolean dark=ThemePalette.current().dark;int ink="system".equals(key)?0xFFA773E6:"support".equals(key)?0xFF2CB9A5:0xFF3BA4EC;int pastel="system".equals(key)?0xFFEDE9FE:"support".equals(key)?0xFFD1FAF0:0xFFDBF0FF;
        FrameLayout badge=new FrameLayout(this);badge.setTag("message_icon_"+key);badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);ThemePalette icons=ThemePalette.current().options.keepIcons()?ThemePalette.matrix("default",dark):ThemePalette.current();int fill=dark?ThemePalette.mix(icons.surface,ink,.22f):pastel;badge.setBackground(GlassStyle.gradient(this,14,new int[]{fill,fill},0,0));
        int glyphColor=dark?ThemePalette.mix(ink,0xFFFFFFFF,.18f):ink;View glyph="system".equals(key)?new IconView(this,"megaphone",glyphColor):new MessageGlyph("update".equals(key),glyphColor);badge.addView(glyph,new FrameLayout.LayoutParams(dp(size==52?28:26),dp(size==52?28:26),Gravity.CENTER));return badge;
    }
    private final class MessageGlyph extends View {
        private final boolean update;private final int color;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final Path path=new Path();private final RectF bounds=new RectF();
        MessageGlyph(boolean update,int color){super(MessageCenterActivity.this);this.update=update;this.color=color;}
        @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);canvas.save();canvas.scale(getWidth()/24f,getHeight()/24f);paint.setStyle(Paint.Style.FILL);paint.setColor(color);path.reset();
            if(update){path.moveTo(7,4);path.lineTo(21,3);path.lineTo(20,17);path.lineTo(16,13);path.lineTo(8,21);path.lineTo(3,16);path.lineTo(12,8);path.close();canvas.drawPath(path,paint);}
            else{bounds.set(2,3,22,18);canvas.drawRoundRect(bounds,6,6,paint);path.moveTo(6,16);path.lineTo(4,22);path.lineTo(13,17);path.close();canvas.drawPath(path,paint);paint.setColor(0xFFFFFFFF);for(int i=0;i<3;i++)canvas.drawCircle(7+i*5,10.5f,1.1f,paint);}
            canvas.restore();
        }
    }
}
