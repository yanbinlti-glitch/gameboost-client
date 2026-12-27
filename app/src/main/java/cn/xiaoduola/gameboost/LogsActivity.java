package cn.xiaoduola.gameboost;

import android.os.Bundle;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Native, searchable local operation history; owns no network requests or credentials. */
public final class LogsActivity extends ClientActivity {
    private LinearLayout rows;private EditText search;private TextView clear;
    private final Runnable changed=()->runOnUiThread(()->{if(visible&&!isDestroyed())renderRows();});
    @Override public void onCreate(Bundle state){
        super.onCreate(state);page("日志与诊断");root.setClipChildren(false);root.setClipToPadding(false);content.setClipChildren(false);content.setClipToPadding(false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        pageAction("导出",this::exportDiagnostic).setContentDescription("导出诊断文件");
        rows=column();rows.setTag("logs_rows");rows.setClipChildren(false);rows.setClipToPadding(false);content.addView(rows,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout footer=column();footer.setPadding(dp(16),dp(8),dp(16),dp(12));footer.setClipChildren(false);footer.setClipToPadding(false);
        footer.setTag("logs_floating_controls");LinearLayout tools=new LinearLayout(this);tools.setGravity(Gravity.END);tools.setClipChildren(false);tools.setClipToPadding(false);
        clear=label("",14,ThemePalette.current().accent,true);clear.setTag("logs_clear");clear.setGravity(Gravity.CENTER);clear.setContentDescription("清空本地日志");clear.setPadding(dp(13),dp(13),dp(13),dp(13));clear.setCompoundDrawablesWithIntrinsicBounds(new LogGlyph(this,true),null,null,null);int fill=ThemePalette.current().dark?0xFF1C2432:0xFFFFFFFF;clear.setBackground(GlassStyle.gradient(this,24,new int[]{fill,fill},0,0));GlassStyle.softShadow(clear,ThemePalette.current().dark?2:5);clear.setOnClickListener(v->{if(!busy)confirmClear();});UiMotion.bindPress(clear);tools.addView(clear,new LinearLayout.LayoutParams(dp(48),dp(48)));footer.addView(tools,new LinearLayout.LayoutParams(-1,-2));gap(footer,12);
        LinearLayout capsule=new LinearLayout(this);capsule.setTag("logs_search_bar");capsule.setGravity(Gravity.CENTER_VERTICAL);capsule.setPadding(dp(16),dp(4),dp(12),dp(4));capsule.setMinimumHeight(dp(54));capsule.setBackground(GlassStyle.surface(this,28,GlassStyle.NORMAL));GlassStyle.softShadow(capsule,6);
        ImageView icon=new ImageView(this);icon.setImageDrawable(new LogGlyph(this,false));icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);capsule.addView(icon,new LinearLayout.LayoutParams(dp(22),dp(22)));
        search=new EditText(this);search.setTag("logs_search");search.setSaveEnabled(false);search.setSingleLine(true);search.setIncludeFontPadding(false);search.setTextSize(15);search.setTextColor(ThemePalette.current().text);search.setHintTextColor(ThemePalette.current().muted);search.setHint("搜索日志");search.setContentDescription("搜索本地日志");search.setBackgroundColor(0x00000000);search.setPadding(dp(10),dp(8),0,dp(8));search.setMinHeight(dp(46));search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(128)});search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);capsule.addView(search,new LinearLayout.LayoutParams(0,-2,1));footer.addView(capsule,new LinearLayout.LayoutParams(-1,-2));
        View page=root.getChildAt(0);root.removeView(page);FloatingLogLayout overlay=new FloatingLogLayout(page,footer);root.addView(overlay,new LinearLayout.LayoutParams(-1,0,1));
        if(state!=null)search.setText(state.getString("log_query",""));
        search.addTextChangedListener(new TextWatcher(){@Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}@Override public void onTextChanged(CharSequence s,int start,int before,int count){((ScrollView)content.getParent()).scrollTo(0,0);renderRows();}@Override public void afterTextChanged(Editable e){}});
        renderRows();root.setFocusableInTouchMode(true);root.requestFocus();
    }
    @Override protected void onResume(){super.onResume();LocalOperationLog.listen(changed);renderRows();}
    @Override protected void onPause(){LocalOperationLog.remove(changed);super.onPause();}
    @Override protected void onDestroy(){LocalOperationLog.remove(changed);super.onDestroy();}
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);if(search!=null)state.putString("log_query",search.getText().toString());}
    @android.annotation.SuppressLint("ViewConstructor") // Page-local overlay requires the existing page and controls.
    private final class FloatingLogLayout extends FrameLayout {
        private final View controls;
        FloatingLogLayout(View page,View controls){super(LogsActivity.this);this.controls=controls;setTag("logs_content_overlay");setClipChildren(false);setClipToPadding(false);addView(page,new FrameLayout.LayoutParams(-1,-1));addView(controls,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));}
        @Override protected void onMeasure(int width,int height){super.onMeasure(width,height);int safeBottom=controls.getMeasuredHeight()+dp(24);if(content.getPaddingBottom()!=safeBottom){content.setPadding(content.getPaddingLeft(),content.getPaddingTop(),content.getPaddingRight(),safeBottom);super.onMeasure(width,height);}}
    }
    private void exportDiagnostic(){async(()->DiagnosticExport.create(this),result->{java.io.File file=(java.io.File)result;android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".support",file);android.content.Intent share=new android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_STREAM,uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);try{startActivity(android.content.Intent.createChooser(share,"导出诊断文件"));}catch(Exception e){message.setText("系统分享不可用，请稍后重试");}});}
    private List<LocalOperationLog.Entry> currentRows(){
        return LocalOperationLog.snapshotFor(AccountClient.diagnosticDevice(this));
    }
    private void confirmClear(){
        String device=AccountClient.diagnosticDevice(this);
        if(LocalOperationLog.snapshotFor(device).isEmpty())return;
        confirm("清空本地日志？","将清除本机的操作记录和当前账号的诊断编号，清除后无法恢复。",()->{
            if(device.equals(AccountClient.diagnosticDevice(this)))LocalOperationLog.clearFor(device);
            else renderRows();
        });
    }
    private void addDiagnostic(LinearLayout tile,LocalOperationLog.Entry entry){
        ThemePalette p=ThemePalette.current();
        TextView number=label(entry.diagnostic,13,p.text,false);
        number.setTag("diagnostic_number_"+entry.id);
        number.setTypeface(Typeface.MONOSPACE);
        number.setTextDirection(View.TEXT_DIRECTION_LTR);
        if(android.os.Build.VERSION.SDK_INT>=29)
            number.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE);
        number.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        number.setGravity(Gravity.CENTER);
        tile.addView(number,new LinearLayout.LayoutParams(-1,-2));
        gap(tile,8);
        TextView copy=label("复制诊断编号",14,p.accent,true);
        copy.setTag("copy_diagnostic_"+entry.id);
        copy.setGravity(Gravity.CENTER);
        copy.setMinHeight(dp(48));
        copy.setPadding(dp(8),dp(8),dp(8),dp(8));
        copy.setBackground(GlassStyle.inset(this,14));
        copy.setOnClickListener(v->{
            // A previous account's button or a cleared row must never copy an old number.
            if(!visible||!v.isAttachedToWindow()||!currentRows().contains(entry)){
                if(visible)renderRows();
                return;
            }
            try{
                ClipboardManager clipboard=getSystemService(ClipboardManager.class);
                if(clipboard==null)throw new IllegalStateException();
                clipboard.setPrimaryClip(ClipData.newPlainText("诊断编号",entry.diagnostic));
                if(android.os.Build.VERSION.SDK_INT<33)Toast.makeText(this,"诊断编号已复制",Toast.LENGTH_SHORT).show();
            }catch(RuntimeException unavailable){
                Toast.makeText(this,"复制失败，请稍后重试",Toast.LENGTH_SHORT).show();
            }
        });
        UiMotion.bindPress(copy);
        tile.addView(copy,new LinearLayout.LayoutParams(-1,-2));
    }
    private void renderRows(){
        if(rows==null)return;ThemePalette p=ThemePalette.current();List<LocalOperationLog.Entry> snapshot=currentRows();String query=search.getText().toString().trim().toLowerCase(Locale.ROOT);rows.removeAllViews();clear.setEnabled(!snapshot.isEmpty());clear.setAlpha(snapshot.isEmpty()?.4f:1f);SimpleDateFormat dates=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.CHINA);int found=0;
        for(LocalOperationLog.Entry entry:snapshot){
            String at=dates.format(new Date(entry.at));
            boolean failure=!entry.diagnostic.isEmpty();
            String searchable=entry.message+" "+entry.title+" "+entry.category+" "+at+(failure?" 诊断编号 "+entry.diagnostic:"");
            if(!query.isEmpty()&&!searchable.toLowerCase(Locale.ROOT).contains(query))continue;
            found++;
            LinearLayout tile=card();tile.setTag("log_card_"+entry.id);tile.setPadding(dp(16),dp(14),dp(16),dp(14));tile.setBackground(GlassStyle.surface(this,22,GlassStyle.NORMAL));GlassStyle.softShadow(tile,4);
            LinearLayout metadata=new LinearLayout(this);metadata.setGravity(Gravity.CENTER_VERTICAL);boolean large=getResources().getConfiguration().fontScale>1.3f;if(large)metadata.setOrientation(LinearLayout.VERTICAL);
            TextView timestamp=label(at,11,p.muted,false);timestamp.setTag("log_time_"+entry.id);metadata.addView(timestamp,new LinearLayout.LayoutParams(-2,-2));TextView kind=label(entry.category,11,p.muted,true);kind.setGravity(Gravity.CENTER);kind.setPadding(dp(7),dp(3),dp(7),dp(3));kind.setBackground(GlassStyle.inset(this,8));LinearLayout.LayoutParams typeParams=new LinearLayout.LayoutParams(-2,-2);if(large)typeParams.topMargin=dp(6);else typeParams.setMarginStart(dp(8));metadata.addView(kind,typeParams);tile.addView(metadata);gap(tile,10);
            tile.addView(label(entry.title,16,failure?ThemePalette.ERROR:p.text,true));
            if(!entry.message.isEmpty()){
                gap(tile,5);
                TextView detail=label(entry.message,14,p.text,false);detail.setTag("log_message_"+entry.id);detail.setTextIsSelectable(true);tile.addView(detail);
            }
            gap(tile,10);
            if(failure){
                addDiagnostic(tile,entry);
                rows.addView(tile,new LinearLayout.LayoutParams(-1,-2));gap(rows,12);
                continue;
            }
            LinearLayout source=new LinearLayout(this);source.setGravity(Gravity.CENTER_VERTICAL);TextView local=label("本地",11,p.muted,true);local.setPadding(dp(7),dp(3),dp(7),dp(3));local.setBackground(GlassStyle.inset(this,8));source.addView(local);TextView origin=label("客户端操作",11,p.muted,false);origin.setPadding(dp(7),0,0,0);source.addView(origin);tile.addView(source);rows.addView(tile,new LinearLayout.LayoutParams(-1,-2));gap(rows,12);
        }
        if(found==0){LinearLayout empty=card();empty.setTag("logs_empty");empty.setPadding(dp(20),dp(24),dp(20),dp(24));empty.addView(label(query.isEmpty()?"暂无本地日志":"没有匹配的日志",16,p.text,true));gap(empty,8);empty.addView(label(query.isEmpty()?"应用操作后会显示在这里":"请尝试其他关键词",13,p.muted,false));rows.addView(empty,new LinearLayout.LayoutParams(-1,-2));}
    }
    private static final class LogGlyph extends Drawable {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final Path broom=new Path();private final boolean clear;private final int size;
        LogGlyph(android.content.Context c,boolean clear){this.clear=clear;size=SoftUi.dp(c,22);setBounds(0,0,size,size);broom.moveTo(11,7);broom.lineTo(18,12);broom.lineTo(11,21);broom.lineTo(3,15);broom.close();}
        @Override public int getIntrinsicWidth(){return size;}@Override public int getIntrinsicHeight(){return size;}
        @Override public void draw(Canvas c){c.save();c.translate(getBounds().left,getBounds().top);c.scale(getBounds().width()/24f,getBounds().height()/24f);paint.setColor(ThemePalette.current().text);paint.setStrokeWidth(2);paint.setStrokeCap(Paint.Cap.ROUND);if(clear){paint.setStyle(Paint.Style.STROKE);c.drawLine(14,9,22,1,paint);paint.setStyle(Paint.Style.FILL);c.drawPath(broom,paint);}else{paint.setStyle(Paint.Style.STROKE);c.drawCircle(10,10,6.5f,paint);c.drawLine(15,15,21,21,paint);}c.restore();}
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);invalidateSelf();}@Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
