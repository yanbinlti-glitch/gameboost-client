package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Typeface;
import android.icu.text.BreakIterator;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;

/** Local Unicode picker. Sending continues through the existing text-message pipeline. */
@android.annotation.SuppressLint("ViewConstructor") // Programmatic view: requires its account and editing callbacks.
final class SupportEmojiPanel extends LinearLayout {
    interface Pick { boolean insert(String emoji); }
    private static final int RECENT_LIMIT=14;
    private static final String[][] EMOJIS={
        {"😀","开心"},{"😄","大笑"},{"😁","露齿笑"},{"😂","笑哭"},{"🤣","捧腹大笑"},{"😊","微笑"},{"😉","眨眼"},
        {"😍","喜欢"},{"🥰","幸福"},{"😘","飞吻"},{"😎","酷"},{"🤔","思考"},{"😅","汗颜"},{"😋","美味"},
        {"😇","天使"},{"😐","无语"},{"😢","难过"},{"😭","大哭"},{"🥺","委屈"},{"😤","生气"},{"😡","愤怒"},
        {"😱","惊讶"},{"🤫","嘘"},{"😴","睡觉"},{"👍","赞"},{"👎","不赞同"},{"👏","鼓掌"},{"🙏","感谢"},
        {"👌","好的"},{"💪","加油"},{"❤️","爱心"},{"💔","心碎"},{"🎉","庆祝"},{"🔥","火热"},{"✅","完成"},
        {"❓","疑问"},{"👋","挥手"},{"🤝","握手"},{"✌️","胜利"},{"🙌","欢呼"}
    };
    private final String recentKey;
    private final Pick pick;
    private final LinearLayout recentGrid,allGrid;
    private final TextView empty,recentTitle,allTitle;
    private final List<String> recent=new ArrayList<>();
    private int columns=7;
    private boolean open;
    private boolean compact;
    private float reveal;
    private ValueAnimator motion;

    SupportEmojiPanel(Context context,String account,Pick pick,Runnable delete){
        super(context);this.pick=pick;recentKey=accountKey(account);setTag("support_emoji_panel");setOrientation(VERTICAL);setBackgroundColor(ThemePalette.current().surface);setVisibility(GONE);
        View divider=new View(context);divider.setBackgroundColor(ThemePalette.current().line);addView(divider,new LayoutParams(-1,dp(1)));
        LinearLayout toolbar=new LinearLayout(context);toolbar.setGravity(Gravity.CENTER_VERTICAL);toolbar.setPadding(dp(18),dp(2),dp(12),dp(2));
        TextView tab=text("☺",24,ThemePalette.current().accent);tab.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,26);tab.setGravity(Gravity.CENTER);tab.setBackground(GlassStyle.inset(context,14));tab.setContentDescription("常用表情");toolbar.addView(tab,new LayoutParams(dp(40),dp(36)));
        TextView title=text("表情",14,ThemePalette.current().text);title.setPadding(dp(10),0,0,0);toolbar.addView(title,new LayoutParams(0,-2,1));
        TextView backspace=text("⌫",24,ThemePalette.current().text);backspace.setTag("support_emoji_delete");backspace.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,24);backspace.setGravity(Gravity.CENTER);backspace.setContentDescription("删除上一个表情或文字");backspace.setOnClickListener(v->delete.run());UiMotion.bindPress(backspace);toolbar.addView(backspace,new LayoutParams(dp(48),dp(44)));addView(toolbar,new LayoutParams(-1,dp(48)));
        ScrollView viewport=new ScrollView(context){@Override public void setClipChildren(boolean clip){super.setClipChildren(true);}@Override public void setClipToPadding(boolean clip){super.setClipToPadding(true);}};viewport.setTag("support_emoji_scroll");viewport.setFillViewport(false);viewport.setVerticalScrollBarEnabled(false);
        LinearLayout body=new LinearLayout(context);body.setOrientation(VERTICAL);body.setPadding(dp(12),0,dp(12),dp(10));viewport.addView(body,new ScrollView.LayoutParams(-1,-2));
        recentTitle=text("最近使用",12,ThemePalette.current().muted);recentTitle.setPadding(dp(5),dp(8),0,dp(4));body.addView(recentTitle);
        empty=text("还没有最近使用的表情",12,ThemePalette.current().muted);empty.setPadding(dp(5),dp(8),0,dp(8));body.addView(empty);
        recentGrid=new LinearLayout(context);recentGrid.setOrientation(VERTICAL);recentGrid.setTag("support_emoji_recent");body.addView(recentGrid,new LayoutParams(-1,-2));
        allTitle=text("所有表情",12,ThemePalette.current().muted);allTitle.setPadding(dp(5),dp(8),0,dp(4));body.addView(allTitle);
        allGrid=new LinearLayout(context);allGrid.setOrientation(VERTICAL);allGrid.setTag("support_emoji_all");body.addView(allGrid,new LayoutParams(-1,-2));addView(viewport,new LayoutParams(-1,0,1));
        loadRecent();rebuildAll();rebuildRecent();
    }
    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private TextView text(String value,int size,int color){TextView t=new TextView(getContext());t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.DEFAULT);t.setIncludeFontPadding(false);return t;}
    boolean isOpen(){return open;}
    @Override public void setClipChildren(boolean clip){super.setClipChildren(true);}
    @Override public void setClipToPadding(boolean clip){super.setClipToPadding(true);}
    void setOpen(boolean value,boolean animate){
        if(value&&!open)rebuildAll();
        open=value;stopMotion();if(value)setVisibility(VISIBLE);
        float target=value?1:0;
        if(!animate||!UiMotion.enabled()){reveal=target;setVisibility(value?VISIBLE:GONE);requestLayout();return;}
        motion=ValueAnimator.ofFloat(reveal,target);motion.setDuration(200);motion.setInterpolator(new DecelerateInterpolator());
        motion.addUpdateListener(a->{reveal=(float)a.getAnimatedValue();if(!open&&reveal==0)setVisibility(GONE);requestLayout();});motion.start();
    }
    void stopMotion(){if(motion!=null){motion.cancel();motion=null;}}
    @Override protected void onDetachedFromWindow(){stopMotion();super.onDetachedFromWindow();}
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int width=MeasureSpec.getSize(widthSpec),next=Math.max(1,Math.min(8,Math.max(0,width-dp(24))/dp(48)));
        if(next!=columns){columns=next;rebuildAll();rebuildRecent();}
        int pageHeight=getRootView().getHeight();if(pageHeight<=0)pageHeight=getResources().getDisplayMetrics().heightPixels;
        int target=Math.min(dp(300),Math.round(pageHeight*.4f));if(MeasureSpec.getMode(heightSpec)!=MeasureSpec.UNSPECIFIED)target=Math.min(target,MeasureSpec.getSize(heightSpec)/2);
        boolean shortPanel=target<dp(240)||getResources().getConfiguration().fontScale>1.3f;if(compact!=shortPanel){compact=shortPanel;rebuildAll();rebuildRecent();}
        super.onMeasure(widthSpec,MeasureSpec.makeMeasureSpec(Math.round(target*reveal),MeasureSpec.EXACTLY));
    }
    private void rebuildAll(){List<String> values=new ArrayList<>();if(compact)values.addAll(recent);for(String[] item:EMOJIS)if(!values.contains(item[0]))values.add(item[0]);grid(allGrid,values,"all");}
    private void rebuildRecent(){recentTitle.setVisibility(compact?GONE:VISIBLE);allTitle.setVisibility(compact?GONE:VISIBLE);empty.setVisibility(!compact&&recent.isEmpty()?VISIBLE:GONE);recentGrid.setVisibility(compact?GONE:VISIBLE);grid(recentGrid,recent,"recent");}
    private void grid(LinearLayout parent,List<String> values,String section){
        parent.removeAllViews();for(int start=0;start<values.size();start+=columns){LinearLayout row=new LinearLayout(getContext());row.setGravity(Gravity.CENTER_VERTICAL);
            for(int col=0;col<columns;col++){int index=start+col;if(index>=values.size()){row.addView(new View(getContext()),new LayoutParams(0,dp(48),1));continue;}
                String emoji=values.get(index);TextView cell=text(emoji,28,ThemePalette.current().text);cell.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,28);cell.setGravity(Gravity.CENTER);cell.setTag("support_emoji_"+section+"_"+emoji);cell.setContentDescription("表情："+description(emoji));cell.setOnClickListener(v->{if(pick.insert(emoji)){recent.remove(emoji);recent.add(0,emoji);while(recent.size()>RECENT_LIMIT)recent.remove(recent.size()-1);saveRecent();rebuildRecent();}});UiMotion.bindPress(cell);row.addView(cell,new LayoutParams(0,dp(48),1));}
            parent.addView(row,new LayoutParams(-1,dp(48)));
        }
    }
    private static String description(String emoji){for(String[] item:EMOJIS)if(item[0].equals(emoji))return item[1];return emoji;}
    private void loadRecent(){try{JSONArray saved=new JSONArray(getContext().getSharedPreferences("support_emoji",0).getString(recentKey,"[]"));for(int i=0;i<saved.length()&&recent.size()<RECENT_LIMIT;i++){String value=saved.optString(i);boolean known=false;for(String[] item:EMOJIS)if(item[0].equals(value)){known=true;break;}if(known&&!recent.contains(value))recent.add(value);}}catch(org.json.JSONException ignored){}}
    private void saveRecent(){getContext().getSharedPreferences("support_emoji",0).edit().putString(recentKey,new JSONArray(recent).toString()).apply();}
    private static String accountKey(String account){try{byte[] hash=MessageDigest.getInstance("SHA-256").digest(account.getBytes(StandardCharsets.UTF_8));StringBuilder key=new StringBuilder("recent_");for(byte value:hash)key.append(String.format(Locale.ROOT,"%02x",value&255));return key.toString();}catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}}
    static void deletePrevious(EditText input){
        int a=Math.max(0,input.getSelectionStart()),b=Math.max(0,input.getSelectionEnd()),from=Math.min(a,b),to=Math.max(a,b);if(to==0)return;
        BreakIterator boundaries=BreakIterator.getCharacterInstance(Locale.ROOT);boundaries.setText(input.getText().toString());
        if(from==to){if(!boundaries.isBoundary(to))to=boundaries.following(to);from=boundaries.preceding(from);}
        else {if(!boundaries.isBoundary(from))from=boundaries.preceding(from);if(!boundaries.isBoundary(to))to=boundaries.following(to);}
        if(from<0||to<from)return;input.getText().delete(from,to);input.setSelection(from);
    }
}
