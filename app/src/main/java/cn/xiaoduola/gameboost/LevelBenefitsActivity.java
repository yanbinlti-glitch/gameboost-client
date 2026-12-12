package cn.xiaoduola.gameboost;

import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Level privilege information, using the existing native article layout. */
public final class LevelBenefitsActivity extends ClientActivity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);page("等级权益");
        render();
    }
    @Override protected void onResume(){super.onResume();GrowthConfig.refresh(this,this::render);}
    private void render(){
        content.removeAllViews();if(MembershipArticleUi.render(this,"level","level_benefits_article"))return;
        org.json.JSONObject rules=GrowthConfig.current(this);
        LinearLayout article=column();article.setTag("level_benefits_article");article.setPadding(dp(4),dp(12),dp(4),0);content.addView(article);
        heading(article,"【对应等级特权】",18);gap(article,20);
        for(int index=0;index<6;index++){
            heading(article,"LV"+(index+1)+":",16);gap(article,8);
            long monthly=rules.optJSONArray("monthly_hours").optLong(index)*3600,extra=rules.optJSONArray("bonus_hours").optLong(index)*3600;
            paragraph(article,"每月赠送时长："+(monthly/3600)+"小时\n卡密兑换加赠时长："+(extra==0?"无":ServerGrowth.duration(extra)),"level_benefits_lv"+(index+1));gap(article,24);
        }
        heading(article,"线路优化：",18);gap(article,12);
        paragraph(article,"同等线路下，等级越高拥堵越小\nLV1<LV2<LV3<LV4<LV5<LV6","level_benefits_route");
    }
    private void heading(LinearLayout article,String value,int size) {
        TextView title=label(value,size,ThemePalette.current().text,true);article.addView(title,new LinearLayout.LayoutParams(-1,-2));
    }
    private void paragraph(LinearLayout article,String value,String tag) {
        TextView body=label(value,16,ThemePalette.current().text,false);body.setTag(tag);body.setLineSpacing(dp(8),1);body.setTextIsSelectable(true);article.addView(body,new LinearLayout.LayoutParams(-1,-2));
    }
}
