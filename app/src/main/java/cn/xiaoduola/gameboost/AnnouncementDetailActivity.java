package cn.xiaoduola.gameboost;

import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;

/** A full native article, identified by ID so deleted or expired copies cannot linger. */
public final class AnnouncementDetailActivity extends ClientActivity {
    private LinearLayout article;
    private long announcementId;
    private String rendered;
    private boolean resolved;
    private final AnnouncementPoller polling=new AnnouncementPoller(this,this::load);

    @Override public void onCreate(Bundle state){
        super.onCreate(state);announcementId=getIntent().getLongExtra("announcement_id",0);
        page("公告详情");article=column();article.setTag("announcement_article");article.setPadding(dp(4),dp(12),dp(4),0);
        content.addView(article);draw();pullToRefresh(this::load);
    }
    @Override protected void onResume(){super.onResume();draw();load();polling.start();}
    @Override protected void onPause(){polling.stop();super.onPause();}
    @Override protected void onDestroy(){polling.stop();super.onDestroy();}

    private void load(){refresh(()->MessageHub.fetch(this),result->{if(visible){resolved=true;draw();}});}
    private JSONObject current(){
        JSONArray items=MessageHub.announcements(this);
        for(int i=0;i<items.length();i++){
            JSONObject item=items.optJSONObject(i);
            if(item!=null&&announcementId>0&&item.optLong("id")==announcementId)return item;
        }
        return null;
    }
    private void draw(){
        JSONObject item=current();
        boolean known=resolved||MessageHub.snapshot(this).optJSONArray("announcements")!=null||announcementId<=0;
        String next=item!=null?item.toString():known?"unavailable":"loading";
        if(next.equals(rendered))return;rendered=next;article.removeAllViews();
        ThemePalette palette=ThemePalette.current();
        if(item==null){
            article.addView(label(known?"这条公告已下架或暂不可用":"正在读取公告…",15,palette.muted,false));
            return;
        }
        LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.TOP);
        TextView title=label(item.optString("title"),22,palette.text,true);title.setTag("announcement_detail_title");
        heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        if(item.optInt("pinned")==1){
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-2,-2);params.setMarginStart(dp(12));params.topMargin=dp(3);
            heading.addView(AnnouncementUi.pinned(this),params);
        }
        article.addView(heading,new LinearLayout.LayoutParams(-1,-2));gap(article,12);
        TextView date=label(AnnouncementUi.date(item,true),13,palette.muted,false);date.setTag("announcement_detail_date");article.addView(date);
        gap(article,24);
        TextView body=label(item.optString("body"),16,palette.text,false);body.setTag("announcement_detail_body");
        body.setLineSpacing(dp(8),1);body.setTextIsSelectable(true);article.addView(body,new LinearLayout.LayoutParams(-1,-2));
        MessageHub.read(this,new JSONArray().put(item));
    }
}
