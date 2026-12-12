package cn.xiaoduola.gameboost;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;

/** Compact announcement summaries share the existing floating material and page gestures. */
public final class AnnouncementsActivity extends ClientActivity {
    private LinearLayout rows;
    private String category;
    private String rendered="";
    private final AnnouncementPoller polling=new AnnouncementPoller(this,this::load);

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        category=getIntent().getStringExtra("category");
        page("update".equals(category)?"版本更新":"系统公告");
        rows=new UniformCards(this);rows.setClipChildren(false);rows.setClipToPadding(false);
        content.addView(rows);draw();pullToRefresh(this::load);
    }
    @Override protected void onResume(){super.onResume();drawIfChanged();load();polling.start();}
    @Override protected void onPause(){polling.stop();super.onPause();}
    @Override protected void onDestroy(){polling.stop();super.onDestroy();}

    private void load(){refresh(()->MessageHub.fetch(this),result->{if(visible)drawIfChanged();});}
    private void drawIfChanged(){if(!MessageHub.announcements(this,category).toString().equals(rendered))draw();}
    private void draw(){
        rows.removeAllViews();
        JSONArray items=MessageHub.announcements(this,category);rendered=items.toString();
        for(int i=0;i<items.length();i++){
            JSONObject item=items.optJSONObject(i);if(item==null)continue;
            rows.addView(summary(item));gap(rows,16);
        }
        if(items.length()==0)rows.addView(label("update".equals(category)?"暂无版本更新通知":"暂无生效公告",14,ThemePalette.current().muted,false));
        // Preserve the message center's existing category-read behavior.
        MessageHub.read(this,items);
    }
    private View summary(JSONObject item){
        ThemePalette palette=ThemePalette.current();
        LinearLayout card=card();card.setTag("announcement_card_"+item.optLong("id"));
        card.setPadding(dp(18),dp(18),dp(18),dp(18));GlassStyle.softShadow(card,6);
        LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=label(item.optString("title"),18,palette.text,true);
        title.setTag("announcement_title");title.setSingleLine(true);title.setEllipsize(TextUtils.TruncateAt.END);
        heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        if(item.optInt("pinned")==1){
            TextView pinned=AnnouncementUi.pinned(this);
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-2,-2);params.setMarginStart(dp(10));
            heading.addView(pinned,params);
        }
        card.addView(heading,new LinearLayout.LayoutParams(-1,-2));gap(card,10);
        TextView preview=label(AnnouncementUi.summary(item),14,palette.muted,false);
        preview.setTag("announcement_preview");preview.setLines(2);preview.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(preview,new LinearLayout.LayoutParams(-1,-2));gap(card,12);
        card.addView(new View(this),new LinearLayout.LayoutParams(1,0,1));
        TextView date=label(AnnouncementUi.date(item,false),12,palette.muted,false);date.setTag("announcement_date");
        card.addView(date,new LinearLayout.LayoutParams(-1,-2));
        card.setMinimumHeight(dp(148));card.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
        card.setFocusable(true);card.setContentDescription(item.optString("title")+(item.optInt("pinned")==1?"，置顶":"")+"，"+date.getText()+"，查看详情");
        card.setOnClickListener(view->startActivity(new Intent(this,AnnouncementDetailActivity.class).putExtra("announcement_id",item.optLong("id"))));
        return card;
    }

    /** Measure actual fallback fonts, then give every summary the same bounded row height. */
    private static final class UniformCards extends LinearLayout {
        UniformCards(android.content.Context context){super(context);setOrientation(VERTICAL);}
        private boolean isCard(View child){return child.getTag() instanceof String tag&&tag.startsWith("announcement_card_");}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            int height=0;
            for(int i=0;i<getChildCount();i++){
                View child=getChildAt(i);if(!isCard(child))continue;
                child.getLayoutParams().height=LayoutParams.WRAP_CONTENT;
                measureChildWithMargins(child,widthSpec,0,MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED),0);
                height=Math.max(height,child.getMeasuredHeight());
            }
            for(int i=0;i<getChildCount();i++){
                View child=getChildAt(i);if(isCard(child))child.getLayoutParams().height=height;
            }
            super.onMeasure(widthSpec,heightSpec);
        }
    }
}
