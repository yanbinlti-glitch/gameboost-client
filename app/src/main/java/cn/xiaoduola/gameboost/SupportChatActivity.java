package cn.xiaoduola.gameboost;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;

public final class SupportChatActivity extends ClientActivity {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final java.util.TreeMap<Long,JSONObject> messages=new java.util.TreeMap<>();
    private LinearLayout history;private EditText draft;private ScrollView scroll;private String account;private boolean loading,hasMore=true;private String retryBody,retryId;
    private SupportEmojiPanel emojiPanel;private SupportToolsPanel toolsPanel;private View emojiToggle,moreToggle;private TextView submit;
    private android.net.Uri pendingFile;private String pendingRequest="",pickerOwner="";private static final int PICK_ATTACHMENT=71,PICK_CAMERA=73,PHOTO=0,FILE=1,CAMERA=2;private String captureName="",captureOwner="",pendingCaptureName="";private android.app.AlertDialog mediaDialog;
    private long clearedThrough;private int chatGeneration;
    private android.app.AlertDialog clearDialog,diagnosisDialog;
    private String diagnosticRequest="",diagnosticKey="";
    private final Runnable poll=new Runnable(){@Override public void run(){if(visible){load(false);handler.postDelayed(this,5000);}}};
    @Override public void onCreate(Bundle s){super.onCreate(s);account=AccountClient.email(this);page("在线客服");if(!AccountClient.logged(this)){button(content,"登录后联系客服",ThemePalette.current().accent,()->{open(AccountActivity.class);finish();});return;}
        scroll=(ScrollView)content.getParent();history=column();history.setPadding(0,dp(8),0,dp(16));content.addView(history);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        buildComposer();restoreCache();
        pageAction("清理",this::confirmClear).setContentDescription("清理聊天记录");
        if(s!=null&&account.equals(s.getString("draft_account"))){draft.setText(s.getString("draft",""));retryBody=s.getString("retry_body");retryId=s.getString("retry_id");String uri=s.getString("pending_file","");pendingFile=uri.isEmpty()?null:android.net.Uri.parse(uri);pendingRequest=s.getString("pending_request","");pickerOwner=s.getString("picker_owner","");captureName=s.getString("capture_name",captureName);captureOwner=s.getString("capture_owner",captureOwner);pendingCaptureName=s.getString("pending_capture_name",pendingCaptureName);}
        recoverCapture();
        if(s!=null&&account.equals(s.getString("draft_account"))){if(s.getBoolean("emoji_open"))showEmojiPanel(true,false);else if(s.getBoolean("tools_open"))showToolsPanel(true,false);}
        pullToRefresh(()->load(true));load(false);
    }
    @Override protected void onResume(){super.onResume();if(history!=null){if(!account.equals(AccountClient.email(this))){finish();return;}handler.post(poll);}}
    @Override protected void onPause(){handler.removeCallbacks(poll);saveCache();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putString("draft_account",account);if(draft!=null)state.putString("draft",draft.getText().toString());state.putBoolean("emoji_open",emojiPanel!=null&&emojiPanel.isOpen());state.putString("retry_body",retryBody);state.putString("retry_id",retryId);state.putString("pending_file",pendingFile==null?"":pendingFile.toString());state.putString("pending_request",pendingRequest);state.putString("picker_owner",pickerOwner);state.putBoolean("tools_open",toolsPanel!=null&&toolsPanel.isOpen());state.putString("capture_name",captureName);state.putString("capture_owner",captureOwner);state.putString("pending_capture_name",pendingCaptureName);}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);if(clearDialog!=null)clearDialog.dismiss();if(diagnosisDialog!=null)diagnosisDialog.dismiss();if(mediaDialog!=null)mediaDialog.dismiss();if(emojiPanel!=null)emojiPanel.stopMotion();if(toolsPanel!=null)toolsPanel.stopMotion();if(isFinishing()&&!captureName.isEmpty())SupportCapture.discard(this,captureName);super.onDestroy();}
    @Override public void onBackPressed(){if(emojiPanel!=null&&emojiPanel.isOpen()){showEmojiPanel(false,true);return;}if(toolsPanel!=null&&toolsPanel.isOpen()){showToolsPanel(false,true);return;}super.onBackPressed();}
    private void load(boolean older){if(loading||busy||history==null||!visible){finishPullRefresh();return;}if(older&&!hasMore){finishPullRefresh();return;}loading=true;int generation=chatGeneration;long cursor=messages.isEmpty()?0:older?messages.firstKey():messages.lastKey();
        worker.execute(()->{try{JSONObject result=AccountClient.callForAccount(this,account,"/api/customer/support?"+(older?"before=":"after=")+cursor,null);runOnUiThread(()->{if(generation!=chatGeneration)return;loading=false;finishPullRefresh();if(!visible||isDestroyed()||!account.equals(AccountClient.email(this)))return;JSONArray items=result.optJSONArray("items");if(items==null)return;clearedThrough=Math.max(clearedThrough,result.optLong("cleared_through"));boolean removed=!messages.headMap(clearedThrough,true).isEmpty();messages.headMap(clearedThrough,true).clear();for(int i=0;i<items.length();i++){JSONObject m=items.optJSONObject(i);if(m!=null&&m.optLong("id")>clearedThrough)messages.put(m.optLong("id"),m);}if(older||cursor==0||removed)hasMore=result.optBoolean("has_more");saveCache();if(items.length()>0||removed||messages.isEmpty()){draw(older);markRead();}message.setText("");});}catch(Exception e){runOnUiThread(()->{if(generation!=chatGeneration)return;loading=false;finishPullRefresh();if(visible&&!isDestroyed()&&account.equals(AccountClient.email(this)))error(e);});}});
    }
    private void chooseDiagnostic(){
        showToolsPanel(false,false);
        if(busy || isFinishing() || isDestroyed())return;
        if(!account.equals(AccountClient.email(this))){finish();return;}
        String device=AccountClient.diagnosticDevice(this);
        LocalOperationLog.initialize(this);
        var errors=LocalOperationLog.errorsFor(device);
        if(errors.isEmpty()){
            diagnosisDialog=new PaletteDialogBuilder(this).setTitle("发送诊断")
                    .setMessage("最近 7 天没有可发送的异常记录。正常日志不会发送给客服。")
                    .setPositiveButton("知道了",null).show();
            return;
        }
        var palette=ThemePalette.current();
        ScrollView viewport=new ScrollView(this);
        LinearLayout list=column();
        list.addView(label("最近 7 天 · 仅显示异常，选中后可预览",13,palette.muted,false));
        addErrors(list,errors,device,0);
        viewport.addView(list,new ScrollView.LayoutParams(-1,-2));
        diagnosisDialog=new PaletteDialogBuilder(this).setTitle("选择异常记录").setView(viewport)
                .setNegativeButton("取消",null).show();
    }
    private void addErrors(LinearLayout list,java.util.List<LocalOperationLog.Entry> errors,String device,int first){
        var palette=ThemePalette.current();
        int end=Math.min(first+12,errors.size());
        for(int i=first;i<end;i++){
            LocalOperationLog.Entry entry=errors.get(i);
            LinearLayout row=column();
            row.setTag("diagnostic_error_"+i);
            row.setFocusable(true);
            row.setPadding(dp(12),dp(10),dp(12),dp(10));
            row.setBackground(GlassStyle.surface(this,12,GlassStyle.NORMAL));
            String when=diagnosticTime(entry)+(entry.eventSeq>0?"   ·   #"+entry.eventSeq:"");
            String reason=entry.message.isEmpty()?entry.title:entry.message;
            row.addView(label(when,12,palette.muted,false));
            gap(row,4);row.addView(label(reason,15,palette.text,true));
            row.setContentDescription(when+"，"+reason+"，查看发送内容");
            row.setOnClickListener(v->confirmDiagnostic(entry,device));
            gap(list,9);list.addView(row,new LinearLayout.LayoutParams(-1,-2));
        }
        if(end<errors.size()){
            TextView more=label("加载更早的异常",14,palette.accent,true);
            more.setGravity(Gravity.CENTER);more.setMinHeight(dp(48));more.setFocusable(true);
            more.setOnClickListener(v->{list.removeView(v);addErrors(list,errors,device,end);});
            list.addView(more,new LinearLayout.LayoutParams(-1,-2));
        }
    }
    private static String diagnosticTime(LocalOperationLog.Entry entry){
        return new java.text.SimpleDateFormat("MM-dd HH:mm:ss",java.util.Locale.CHINA)
                .format(new java.util.Date(entry.at));
    }
    private boolean stillOwned(String device,LocalOperationLog.Entry entry){
        return !isFinishing() && !isDestroyed() && account.equals(AccountClient.email(this))
                && device.equals(AccountClient.diagnosticDevice(this)) && LocalOperationLog.errorsFor(device).contains(entry);
    }
    private void confirmDiagnostic(LocalOperationLog.Entry entry,String device){
        diagnosisDialog.dismiss();
        if(!stillOwned(device,entry)){message.setText("记录已变更，请重新选择");return;}
        String reason=entry.message.isEmpty()?entry.title:entry.message;
        diagnosisDialog=new PaletteDialogBuilder(this).setTitle("发送给客服？")
                .setMessage(diagnosticTime(entry)+(entry.eventSeq>0?"   ·   #"+entry.eventSeq:"")+"\n"+reason+"\n"+entry.diagnostic
                        +"\n\n客服可按编号查看这次加速的监控记录。正常日志、草稿和附件不会发送。")
                .setNegativeButton("取消",null)
                .setPositiveButton("发送",(dialog,which)->shareDiagnostic(entry,device)).show();
    }
    private void shareDiagnostic(LocalOperationLog.Entry entry,String device){
        if(busy || !stillOwned(device,entry)){message.setText("记录已变更，请重新选择");return;}
        String key=entry.diagnostic+"/"+entry.eventSeq;
        if(!diagnosticKey.equals(key)){
            diagnosticKey=key;
            diagnosticRequest=java.util.UUID.randomUUID().toString();
        }
        String request=diagnosticRequest;
        async(()->{
            try{return AccountClient.shareDiagnostic(this,account,device,entry.diagnostic,entry.eventSeq,request);}
            catch(AccountClient.Error failure){
                if(failure.status==409||failure.status==404)return failure;
                throw failure;
            }
        },result->{
            if(!account.equals(AccountClient.email(this))||!device.equals(AccountClient.diagnosticDevice(this))){finish();return;}
            if(result instanceof AccountClient.Error failure){
                diagnosisDialog=new PaletteDialogBuilder(this).setTitle("诊断未发送").setMessage(failure.getMessage())
                        .setPositiveButton("知道了",null).show();
                return;
            }
            diagnosticKey=diagnosticRequest="";
            message.setText("诊断已发送");load(false);
        });
    }
    private void confirmClear(){
        if(busy||messages.isEmpty()||!account.equals(AccountClient.email(this)))return;
        long through=messages.lastKey();
        clearDialog=new PaletteDialogBuilder(this).setTitle("清理聊天记录？").setMessage("清理后，当前账号在 App 一侧将不再显示这些旧消息，其他设备也会同步清理。客服一侧保留，新消息仍正常接收。此操作不能恢复展示。").setNegativeButton("取消",null).setPositiveButton("清理",(dialog,which)->{
            if(busy||isDestroyed()||!visible||!account.equals(AccountClient.email(this)))return;
            chatGeneration++;loading=false;finishPullRefresh();
            async(()->AccountClient.callForAccount(this,account,"/api/customer/support/clear",AccountClient.data("through_id",through)),result->{
                if(!account.equals(AccountClient.email(this))){finish();return;}
                clearedThrough=Math.max(clearedThrough,((JSONObject)result).optLong("cleared_through"));messages.headMap(clearedThrough,true).clear();hasMore=false;saveCache();draw(false);message.setText("聊天记录已清理");load(false);
            });
        }).create();clearDialog.show();
    }
    static String timeLabel(double seconds,long now){
        java.util.TimeZone zone=java.util.TimeZone.getTimeZone("Asia/Shanghai");
        java.text.SimpleDateFormat day=new java.text.SimpleDateFormat("yyyy-MM-dd",java.util.Locale.CHINA),hm=new java.text.SimpleDateFormat("HH:mm",java.util.Locale.CHINA);day.setTimeZone(zone);hm.setTimeZone(zone);
        java.util.Date date=new java.util.Date((long)(seconds*1000));String value=day.format(date),today=day.format(new java.util.Date(now));
        if(value.equals(today))return hm.format(date);
        if(value.equals(day.format(new java.util.Date(now-86400000L))))return "昨天 "+hm.format(date);
        return (value.substring(0,4).equals(today.substring(0,4))?value.substring(5):value)+" "+hm.format(date);
    }
    static boolean needsTime(double previous,double current){return previous<=0||current-previous>=300||(long)((previous+28800)/86400)!=(long)((current+28800)/86400);}
    private void buildComposer(){
        ThemePalette p=ThemePalette.current();LinearLayout footer=column();footer.setClipChildren(false);footer.setClipToPadding(false);
        LinearLayout composer=new LinearLayout(this);composer.setTag("support_composer");composer.setOrientation(LinearLayout.HORIZONTAL);composer.setGravity(Gravity.CENTER_VERTICAL);composer.setPadding(dp(12),dp(8),dp(6),dp(10));composer.setBackground(new ColorDrawable(p.surface));
        draft=new EditText(this);draft.setTag("support_input");draft.setSaveEnabled(false);draft.setIncludeFontPadding(false);draft.setTextSize(15);draft.setTextColor(p.text);draft.setHintTextColor(p.muted);draft.setHint("输入消息…");draft.setContentDescription("输入消息");draft.setGravity(Gravity.CENTER_VERTICAL);draft.setBackground(GlassStyle.inset(this,22));draft.setPadding(dp(14),dp(10),dp(14),dp(10));draft.setMinHeight(dp(44));draft.setSingleLine(false);draft.setMinLines(1);draft.setMaxLines(4);draft.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1000)});draft.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);draft.setOnEditorActionListener((v,action,event)->{if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_SEND)return false;if(!busy)send(draft.getText().toString());return true;});composer.addView(draft,new LinearLayout.LayoutParams(0,-2,1));
        SupportComposerIcon face=new SupportComposerIcon(this,SupportComposerIcon.EMOJI);emojiToggle=face;face.setTag("support_emoji_toggle");face.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);face.setContentDescription("展开表情");face.setFocusable(true);face.setOnClickListener(v->{boolean open=!emojiPanel.isOpen();showEmojiPanel(open,true);if(!open)showKeyboard();});composer.addView(face,new LinearLayout.LayoutParams(dp(44),dp(48)));
        SupportComposerIcon more=new SupportComposerIcon(this,SupportComposerIcon.MORE);moreToggle=more;more.setTag("support_more");more.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);more.setContentDescription("展开更多功能");more.setFocusable(true);more.setOnClickListener(v->showToolsPanel(!toolsPanel.isOpen(),true));composer.addView(more,new LinearLayout.LayoutParams(dp(44),dp(48)));
        submit=label("发送",14,p.defaultColors()?0xFFFFFFFF:p.onAccent,true);submit.setTag("support_send");submit.setGravity(Gravity.CENTER);submit.setPadding(dp(9),dp(10),dp(9),dp(10));submit.setMinWidth(dp(48));submit.setMinHeight(dp(44));submit.setMaxLines(1);submit.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);int blue=p.defaultColors()?(p.dark?0xFF2B7BFF:0xFF1683FF):p.accent;submit.setBackground(chatSurface(22,new int[]{blue,blue}));GlassStyle.softShadow(submit,3);submit.setOnClickListener(v->{if(!busy)send(draft.getText().toString());});LinearLayout.LayoutParams sendParams=new LinearLayout.LayoutParams(-2,-2);sendParams.setMarginEnd(dp(4));composer.addView(submit,sendParams);footer.addView(composer);fixedFooter(footer);
        emojiPanel=new SupportEmojiPanel(this,account,this::insertEmoji,()->SupportEmojiPanel.deletePrevious(draft));footer.addView(emojiPanel,new LinearLayout.LayoutParams(-1,-2));
        toolsPanel=new SupportToolsPanel(this,()->pickAttachment(PHOTO),()->pickAttachment(CAMERA),()->pickAttachment(FILE),this::chooseDiagnostic);footer.addView(toolsPanel,new LinearLayout.LayoutParams(-1,-2));
        draft.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void afterTextChanged(android.text.Editable value){}public void onTextChanged(CharSequence s,int start,int before,int count){updateSend();}});updateSend();
        draft.setOnClickListener(v->{if(emojiPanel.isOpen()||toolsPanel.isOpen()){showEmojiPanel(false,false);showToolsPanel(false,false);showKeyboard();}});getWindow().setNavigationBarColor(p.surface);
    }
    private void updateSend(){if(submit!=null)submit.setVisibility(draft.getText().toString().trim().isEmpty()?View.GONE:View.VISIBLE);}
    private void showKeyboard(){draft.setShowSoftInputOnFocus(true);draft.requestFocus();android.view.inputmethod.InputMethodManager input=getSystemService(android.view.inputmethod.InputMethodManager.class);if(input!=null)input.showSoftInput(draft,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);}
    private void hideKeyboard(){draft.setShowSoftInputOnFocus(false);android.view.inputmethod.InputMethodManager input=getSystemService(android.view.inputmethod.InputMethodManager.class);if(input!=null)input.hideSoftInputFromWindow(draft.getWindowToken(),0);draft.requestFocus();}
    private boolean insertEmoji(String emoji){
        if(!account.equals(AccountClient.email(this))){finish();return false;}
        int start=Math.max(0,draft.getSelectionStart()),end=Math.max(0,draft.getSelectionEnd());int from=Math.min(start,end),to=Math.max(start,end);
        if(draft.length()-(to-from)+emoji.length()>1000){android.widget.Toast.makeText(this,"消息长度已达上限",android.widget.Toast.LENGTH_SHORT).show();return false;}
        draft.getText().replace(from,to,emoji);draft.setSelection(from+emoji.length());return true;
    }
    private void showEmojiPanel(boolean open,boolean animate){
        if(emojiPanel==null)return;if(!account.equals(AccountClient.email(this))){finish();return;}
        if(open){if(toolsPanel!=null&&toolsPanel.isOpen())showToolsPanel(false,false);hideKeyboard();}else draft.setShowSoftInputOnFocus(toolsPanel==null||!toolsPanel.isOpen());
        emojiPanel.setOpen(open,animate);emojiToggle.setContentDescription(open?"切换键盘":"展开表情");emojiToggle.setSelected(open);((SupportComposerIcon)emojiToggle).keyboard(open);
    }
    private void showToolsPanel(boolean open,boolean animate){
        if(toolsPanel==null)return;if(!account.equals(AccountClient.email(this))){finish();return;}
        if(open){if(emojiPanel.isOpen())showEmojiPanel(false,false);hideKeyboard();}else draft.setShowSoftInputOnFocus(!emojiPanel.isOpen());
        toolsPanel.setOpen(open,animate);moreToggle.setContentDescription(open?"收起更多功能":"展开更多功能");moreToggle.setSelected(open);moreToggle.animate().cancel();if(animate&&UiMotion.enabled())moreToggle.animate().rotation(open?45:0).setDuration(180).start();else moreToggle.setRotation(open?45:0);
    }
    private android.graphics.drawable.Drawable chatSurface(float radius,int[] colors){
        // Dark native elevation needs no white software backing at the rounded edge.
        return ThemePalette.current().dark?GlassStyle.gradient(this,radius,colors,0,0):new SoftSurfaceDrawable(this,radius,colors,false);
    }
    private void draw(boolean older){
        int y=scroll.getScrollY(),height=history.getHeight();boolean atBottom=height-y-scroll.getHeight()<dp(80);history.removeAllViews();ThemePalette p=ThemePalette.current();double previous=0;
        if(messages.isEmpty()){TextView empty=label("暂无聊天记录",13,p.muted,false);empty.setGravity(Gravity.CENTER);empty.setPadding(0,dp(24),0,dp(24));empty.setTag("support_empty");history.addView(empty);}
        for(java.util.Map.Entry<Long,JSONObject> entry:messages.entrySet()){
            JSONObject m=entry.getValue();boolean self="customer".equals(m.optString("sender"));String body=m.optString("body");JSONObject card=m.optJSONObject("diagnostic");
            if(card!=null&&self)body+="\n"+card.optString("code")+"\n"+timeLabel(card.optDouble("occurred"),System.currentTimeMillis());
            boolean diagnostic=card!=null||body.startsWith("【连接诊断】")||body.startsWith("诊断信息");
            double created=m.optDouble("created_at");if(created>0&&needsTime(previous,created)){TextView time=label(timeLabel(created,System.currentTimeMillis()),12,p.muted,false);time.setTag("support_time_"+entry.getKey());time.setGravity(Gravity.CENTER);time.setPadding(0,dp(8),0,dp(14));history.addView(time,new LinearLayout.LayoutParams(-1,-2));}previous=created;
            LinearLayout row=new LinearLayout(this);row.setTag("support_message_"+entry.getKey());row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity((self?Gravity.END:Gravity.START)|Gravity.TOP);row.setClipChildren(false);row.setClipToPadding(false);
            if(!self){ChatGlyph avatar=new ChatGlyph(this,ChatGlyph.SUPPORT);avatar.setTag("support_avatar_"+entry.getKey());avatar.setBackground(GlassStyle.surface(this,16,GlassStyle.NORMAL));GlassStyle.softShadow(avatar,2);LinearLayout.LayoutParams avatarParams=new LinearLayout.LayoutParams(dp(32),dp(32));avatarParams.setMarginEnd(dp(8));row.addView(avatar,avatarParams);}
            JSONObject attachment=m.optJSONObject("attachment");if(attachment!=null)body=(attachment.optString("mime").startsWith("image/")?"图片 · 点击查看":"附件 · 点击打开")+"\n"+attachment.optString("name")+" · "+((attachment.optLong("size")+1023)/1024)+" KiB";
            TextView bubble=label(body,14,self&&!diagnostic?(p.defaultColors()?0xFFFFFFFF:p.onAccent):p.text,false);bubble.setTag("support_bubble_"+entry.getKey());bubble.setTextIsSelectable(attachment==null);if(attachment!=null){bubble.setOnClickListener(v->viewAttachment(attachment));bubble.setFocusable(true);}bubble.setLineSpacing(dp(2),1);bubble.setMaxWidth(Math.min(dp(280),Math.max(dp(100),getResources().getDisplayMetrics().widthPixels-dp(self?72:94))));bubble.setPadding(dp(12),dp(10),dp(12),dp(10));
            if(diagnostic){bubble.setBackground(chatSurface(16,p.dark?new int[]{0xFF17322E,0xFF162C36}:new int[]{0xFFF0FDFA,0xFFEFF9FF}));SpannableString styled=new SpannableString(body);int start=body.indexOf('\n')+1,end=body.indexOf('\n',start);if(start>0){if(end<0)end=body.length();styled.setSpan(new ForegroundColorSpan(p.dark?0xFF5ADCC8:0xFF259E95),start,end,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}bubble.setText(styled);}
            else if(self){int blue=p.defaultColors()?(p.dark?0xFF2B7BFF:0xFF1683FF):p.accent;bubble.setBackground(GlassStyle.gradient(this,16,new int[]{blue,blue},0,0));}
            else bubble.setBackground(GlassStyle.surface(this,16,GlassStyle.NORMAL));
            if(!self||diagnostic)GlassStyle.softShadow(bubble,3);
            bubble.setContentDescription((self?"我":"小哆啦客服")+" · "+MessageHub.relative(m.optDouble("created_at"))+"\n"+body);
            row.addView(bubble,new LinearLayout.LayoutParams(-2,-2));history.addView(row,new LinearLayout.LayoutParams(-1,-2));gap(history,14);
        }
        scroll.post(()->scroll.scrollTo(0,older?Math.max(0,y+history.getHeight()-height):atBottom?history.getHeight():y));
    }
    /** Small vector glyphs stay sharp at every density, without bitmap assets. */
    private static final class ChatGlyph extends View {
        static final int SUPPORT=0,MORE=1,DIAGNOSTIC=2;private final int kind;private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);private final RectF bounds=new RectF();private final Path bolt=new Path();
        private final android.graphics.LinearGradient diagnosticColor=new android.graphics.LinearGradient(0,0,24,24,0xFFF4A7D8,0xFF87A9F5,android.graphics.Shader.TileMode.CLAMP);
        ChatGlyph(Context context,int kind){super(context);this.kind=kind;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);bolt.moveTo(6,15);bolt.lineTo(10,10);bolt.lineTo(13,13);bolt.lineTo(18,8);}
        @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);canvas.save();float side=Math.min(getWidth(),getHeight())*(kind==SUPPORT?.62f:kind==MORE?.52f:1f);canvas.translate((getWidth()-side)/2,(getHeight()-side)/2);canvas.scale(side/24,side/24);ink.setShader(null);ink.setStrokeWidth(1.7f);ink.setStrokeCap(Paint.Cap.ROUND);ink.setStrokeJoin(Paint.Join.ROUND);
            if(kind==MORE){ink.setColor(ThemePalette.current().muted);ink.setStyle(Paint.Style.STROKE);canvas.drawCircle(12,12,10,ink);canvas.drawLine(7,12,17,12,ink);canvas.drawLine(12,7,12,17,ink);}
            else if(kind==DIAGNOSTIC){ink.setStyle(Paint.Style.FILL);ink.setShader(diagnosticColor);canvas.drawCircle(12,12,11,ink);ink.setShader(null);ink.setColor(0xFFFFFFFF);ink.setStyle(Paint.Style.STROKE);canvas.drawPath(bolt,ink);}
            else {ink.setColor(ThemePalette.current().dark?0xFFA3ADBF:0xFFB8C2D2);ink.setStyle(Paint.Style.STROKE);bounds.set(3,3,21,21);canvas.drawArc(bounds,180,180,false,ink);bounds.set(5,5,19,22);canvas.drawArc(bounds,0,80,false,ink);ink.setStyle(Paint.Style.FILL);bounds.set(2,10,6,18);canvas.drawRoundRect(bounds,2,2,ink);bounds.set(18,10,22,18);canvas.drawRoundRect(bounds,2,2,ink);canvas.drawCircle(12,20,1.6f,ink);canvas.drawCircle(9,11,1,ink);canvas.drawCircle(15,11,1,ink);ink.setStyle(Paint.Style.STROKE);bounds.set(8,11,16,17);canvas.drawArc(bounds,20,140,false,ink);}
            canvas.restore();
        }
    }
    private void restoreCache(){
        JSONObject data=AccountCache.read(this,account,"support");clearedThrough=data.optLong("cleared_through");JSONArray items=data.optJSONArray("items");if(items!=null)for(int i=0;i<items.length();i++){JSONObject m=items.optJSONObject(i);if(m!=null&&m.optLong("id")>clearedThrough)messages.put(m.optLong("id"),m);}
        hasMore=data.optBoolean("has_more",true);draft.setText(data.optString("draft",""));retryBody=data.optString("retry_body",null);retryId=data.optString("retry_id",null);pendingRequest=data.optString("pending_request","");String uri=data.optString("pending_file","");if(!uri.isEmpty())pendingFile=android.net.Uri.parse(uri);pendingCaptureName=data.optString("pending_capture_name","");captureName=data.optString("capture_name","");captureOwner=data.optString("capture_owner","");draw(false);
    }
    private void saveCache(){
        if(history==null||!account.equals(AccountClient.email(this)))return;
        try{JSONArray items=new JSONArray();int skip=Math.max(0,messages.size()-200),index=0;for(JSONObject m:messages.values())if(index++>=skip)items.put(m);
            AccountCache.write(this,account,"support",new JSONObject().put("items",items).put("cleared_through",clearedThrough).put("has_more",hasMore||skip>0).put("draft",draft.getText().toString()).put("retry_body",retryBody).put("retry_id",retryId).put("pending_file",pendingFile==null?"":pendingFile.toString()).put("pending_request",pendingRequest).put("pending_capture_name",pendingCaptureName).put("capture_name",captureName).put("capture_owner",captureOwner));
        }catch(Exception ignored){}
    }
    private void pickAttachment(int kind){
        if(busy||!account.equals(AccountClient.email(this)))return;showToolsPanel(false,false);
        if(pendingFile!=null){mediaDialog=new PaletteDialogBuilder(this).setTitle("待发送附件").setMessage("上次附件尚未确认发送成功，重试不会重复发送。也可以重新选择文件。").setNegativeButton("重新选择",(d,w)->{discardAttachment();pickAttachment(kind);}).setPositiveButton("重试发送",(d,w)->sendAttachment()).create();mediaDialog.show();return;}
        if(kind==CAMERA){takePhoto();return;}
        pickerOwner=account;android.content.Intent pick=new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).setType(kind==PHOTO?"image/*":"*/*").addCategory(android.content.Intent.CATEGORY_OPENABLE).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION|android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        pick.putExtra(android.content.Intent.EXTRA_MIME_TYPES,kind==PHOTO?new String[]{"image/png","image/jpeg","image/webp"}:new String[]{"image/png","image/jpeg","image/webp","text/plain","application/pdf","application/zip","audio/*","application/octet-stream"});
        try{startActivityForResult(pick,PICK_ATTACHMENT);}catch(Exception e){error(new java.io.IOException("系统文件选择器不可用"));}
    }
    private void takePhoto(){
        if(!captureName.isEmpty()){message.setText("请先完成当前拍摄");return;}
        try{java.io.File file=SupportCapture.create(this);captureName=file.getName();captureOwner=account;android.net.Uri uri=SupportCapture.uri(this,captureName);saveCache();
            android.content.Intent camera=new android.content.Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).putExtra(android.provider.MediaStore.EXTRA_OUTPUT,uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION|android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION);camera.setClipData(android.content.ClipData.newRawUri("客服拍摄照片",uri));startActivityForResult(camera,PICK_CAMERA);
        }catch(Exception e){SupportCapture.discard(this,captureName);captureName="";captureOwner="";saveCache();error(new java.io.IOException("系统相机不可用，请使用照片选择"));}
    }
    private void recoverCapture(){
        if(captureName.equals(pendingCaptureName)){captureName="";captureOwner="";}
        if(!captureName.isEmpty())try{if(!account.equals(captureOwner)||!SupportCapture.file(this,captureName).isFile()){SupportCapture.discard(this,captureName);captureName="";captureOwner="";}}catch(Exception ignored){captureName="";captureOwner="";}
        if(!pendingCaptureName.isEmpty())try{java.io.File file=SupportCapture.file(this,pendingCaptureName);if(!file.isFile()||file.length()==0)throw new java.io.IOException();pendingFile=SupportCapture.uri(this,pendingCaptureName);}catch(Exception ignored){pendingFile=null;pendingCaptureName="";pendingRequest="";}
    }
    @Override protected void onActivityResult(int request,int result,android.content.Intent data){super.onActivityResult(request,result,data);
        if(request==PICK_CAMERA){String name=captureName,owner=captureOwner;captureName="";captureOwner="";if(name.isEmpty())return;
            if(result!=RESULT_OK||!account.equals(owner)||!account.equals(AccountClient.email(this))){SupportCapture.discard(this,name);saveCache();return;}
            try{java.io.File file=SupportCapture.file(this,name);if(!file.isFile()||file.length()==0)throw new java.io.IOException("未读取到照片，请重新拍摄");pendingFile=SupportCapture.uri(this,name);revokeUriPermission(pendingFile,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION|android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION);pendingCaptureName=name;pendingRequest=java.util.UUID.randomUUID().toString();saveCache();confirmAttachment();}catch(Exception e){SupportCapture.discard(this,name);pendingFile=null;pendingCaptureName="";saveCache();error(e);}return;
        }
        if(request!=PICK_ATTACHMENT||result!=RESULT_OK||data==null||data.getData()==null)return;if(!account.equals(pickerOwner)||!account.equals(AccountClient.email(this)))return;
        pendingFile=data.getData();pendingCaptureName="";pendingRequest=java.util.UUID.randomUUID().toString();try{getContentResolver().takePersistableUriPermission(pendingFile,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}saveCache();confirmAttachment();
    }
    private void confirmAttachment(){mediaDialog=new PaletteDialogBuilder(this).setTitle("发送附件？").setMessage("图片会适当压缩，文件最大 2 MiB。发送后当前账号和客服可查看。").setNegativeButton("取消",(d,w)->discardAttachment()).setPositiveButton("发送",(d,w)->sendAttachment()).create();mediaDialog.show();}
    private void discardAttachment(){if(pendingFile!=null)try{getContentResolver().releasePersistableUriPermission(pendingFile,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}SupportCapture.discard(this,pendingCaptureName);pendingCaptureName="";pendingFile=null;pendingRequest="";saveCache();}
    private void sendAttachment(){
        if(pendingFile==null||busy||!account.equals(AccountClient.email(this)))return;android.net.Uri file=pendingFile;String id=pendingRequest;
        async(()->{SupportMedia.Upload upload=SupportMedia.prepare(this,file);return AccountClient.sendAttachment(this,account,id,upload.name,upload.bytes);},result->{if(!account.equals(AccountClient.email(this)))return;discardAttachment();load(false);});
    }
    private void viewAttachment(JSONObject item){
        if(busy||!account.equals(AccountClient.email(this)))return;long id=item.optLong("id");
        async(()->{byte[] cached=SupportMedia.cached(this,account,id,item.optString("name"));if(cached!=null)return cached;byte[] bytes=AccountClient.attachment(this,account,id);if(account.equals(AccountClient.email(this)))SupportMedia.save(this,account,id,item.optString("name"),bytes);return bytes;},result->{if(!visible||!account.equals(AccountClient.email(this)))return;byte[] bytes=(byte[])result;
            if(item.optString("mime").startsWith("image/")){android.graphics.Bitmap bitmap=SupportMedia.decode(bytes,1600);if(bitmap==null)throw new java.io.IOException("图片无法读取");android.widget.ImageView image=new android.widget.ImageView(this);image.setAdjustViewBounds(true);image.setMaxHeight(getResources().getDisplayMetrics().heightPixels*2/3);image.setImageBitmap(bitmap);image.setContentDescription("客服图片");mediaDialog=new PaletteDialogBuilder(this).setTitle("图片预览").setView(image).setPositiveButton("关闭",null).create();mediaDialog.setOnDismissListener(d->bitmap.recycle());mediaDialog.show();}
            else{java.io.File file=SupportMedia.save(this,account,id,item.optString("name"),bytes);android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".support",file);String ext=android.webkit.MimeTypeMap.getFileExtensionFromUrl(file.getName());String mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);try{startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri,mime==null?"application/octet-stream":mime).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION));}catch(Exception e){message.setText("附件已下载，系统中没有可打开此文件的应用");}}
        });
    }
    private void markRead(){if(messages.isEmpty())return;long through=messages.lastKey();worker.execute(()->{try{if(!account.equals(AccountClient.email(this)))return;AccountClient.callForAccount(this,account,"/api/customer/support/read",AccountClient.data("through_id",through));MessageHub.fetch(this);}catch(Exception ignored){}});}
    private void send(String text){if(text.trim().isEmpty())return;if(!account.equals(AccountClient.email(this))){finish();return;}if(!text.equals(retryBody)){retryBody=text;retryId=java.util.UUID.randomUUID().toString();}String rid=retryId;async(()->AccountClient.call(this,"/api/customer/support",AccountClient.data("body",text,"request_id",rid)),result->{if(!account.equals(AccountClient.email(this))){finish();return;}if(text.equals(draft.getText().toString()))draft.setText("");retryBody=null;retryId=null;load(false);});}
}
