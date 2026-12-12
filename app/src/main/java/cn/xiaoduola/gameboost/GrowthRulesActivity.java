package cn.xiaoduola.gameboost;

import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A readable, local article using the same shell as announcement details. */
public final class GrowthRulesActivity extends ClientActivity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state); page("成长规则");
        render();
    }
    @Override protected void onResume(){super.onResume();GrowthConfig.refresh(this,this::render);}
    private void render(){
        content.removeAllViews();if(MembershipArticleUi.render(this,"growth","growth_rules_article"))return;
        org.json.JSONObject rules=GrowthConfig.current(this);org.json.JSONArray levels=rules.optJSONArray("thresholds");
        LinearLayout article=column();article.setTag("growth_rules_article");article.setPadding(dp(4),dp(12),dp(4),0);content.addView(article);
        section(article,"【等级制度】");
        StringBuilder text=new StringBuilder("LV1：完成注册即可成为LV1会员");for(int i=1;i<6;i++)text.append("\nLV").append(i+1).append(i==5?"（最高等级）":"").append("：累计").append(levels.optLong(i)).append("经验");paragraph(article,text.toString(),"growth_rules_levels");
        gap(article,28);section(article,"【经验获取方式】");
        paragraph(article,"常见经验来源包括：\n1.每日签到 +"+rules.optInt("checkin_xp",5)+"经验\n2.每累计使用"+rules.optInt("usage_minutes",15)+"分钟加速时长 +"+rules.optInt("usage_xp",5)+"经验\n3.使用VIP卡密按天数结算经验，1天 +"+rules.optInt("vip_day_xp",2)+"经验\n4.使用SVIP卡密按天数结算经验，1天 +"+rules.optInt("svip_day_xp",4)+"经验","growth_rules_sources");
    }
    private void section(LinearLayout article,String title) {
        TextView heading=label(title,18,ThemePalette.current().text,true);article.addView(heading,new LinearLayout.LayoutParams(-1,-2));gap(article,12);
    }
    private void paragraph(LinearLayout article,String value,String tag) {
        TextView body=label(value,16,ThemePalette.current().text,false);body.setTag(tag);body.setLineSpacing(dp(8),1);body.setTextIsSelectable(true);article.addView(body,new LinearLayout.LayoutParams(-1,-2));
    }
}
