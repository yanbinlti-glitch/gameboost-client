package cn.xiaoduola.gameboost;

import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Membership information in the same native article shell as growth rules. */
public final class MembershipBenefitsActivity extends ClientActivity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);page("会员权益");
        render();
    }
    @Override protected void onResume(){super.onResume();GrowthConfig.refresh(this,this::render);}
    private void render(){
        content.removeAllViews();if(MembershipArticleUi.render(this,"membership","membership_benefits_article"))return;
        LinearLayout article=column();article.setTag("membership_benefits_article");article.setPadding(dp(4),dp(12),dp(4),0);content.addView(article);
        section(article,"【会员权益】");
        paragraph(article,"1.VIP：解锁对应线路，增加可授权设备3台，无中转协议，路线无低价区。","membership_benefits_vip");gap(article,18);
        paragraph(article,"2.SVIP：解锁对应线路，增加可授权设备5台，有中转协议，解锁不死鸟防掉机制，使用vip线路时减少拥堵，路线基本为低价区。","membership_benefits_svip");
        gap(article,28);section(article,"【中转协议】");
        paragraph(article,"无中转协议，对应线路是直连，直接加速到对应地区，延迟看对应线路服务器。","membership_benefits_direct");gap(article,18);
        paragraph(article,"有中转协议，对应路线会加入中转池，优化延迟，因为路线对应服务器原本延迟可能过高。","membership_benefits_relay");gap(article,18);
        paragraph(article,"sp：有中转协议不一定比无中转协议好，这个主要看对应线路。","membership_benefits_relay_note");
        gap(article,28);section(article,"【不死鸟机制】");
        paragraph(article,"这个确实很简单，就是加入了一个保险，这个是有中转协议的才有，拿部落的举例，如果你使用的路线是有中转协议的，在对局中中转服务器突然出故障，你并不会直接断开连接，不死鸟机制检测到中转服务器断开，会直接切换为直连，已保证对局正常进行。\n（这个看悬浮窗可以得知）","membership_benefits_phoenix");gap(article,18);
        paragraph(article,"sp：没有这个机制的直连线路如果服务器出故障，会直接掉线（没招），另外如果有中转协议的服务器，不是中转出故障，是落地出故障那也会掉线（没招）。","membership_benefits_note");
    }
    private void section(LinearLayout article,String title) {
        TextView heading=label(title,18,ThemePalette.current().text,true);article.addView(heading,new LinearLayout.LayoutParams(-1,-2));gap(article,12);
    }
    private void paragraph(LinearLayout article,String value,String tag) {
        TextView body=label(value,16,ThemePalette.current().text,false);body.setTag(tag);body.setLineSpacing(dp(8),1);body.setTextIsSelectable(true);article.addView(body,new LinearLayout.LayoutParams(-1,-2));
    }
}
