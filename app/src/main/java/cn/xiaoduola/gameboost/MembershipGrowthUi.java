package cn.xiaoduola.gameboost;

import android.view.*;
import android.widget.*;

/** Device-local growth presentation, independent of paid membership. */
final class MembershipGrowthUi {
    static LinearLayout growthCard(ClientActivity a,LocalGrowth.State state,Runnable rules,Runnable checkIn,java.util.function.IntConsumer benefits){
        ThemePalette p=ThemePalette.current();LinearLayout card=a.card();card.setTag("membership_growth");
        float textScale=p.options.percent()==0?a.getResources().getConfiguration().fontScale:p.options.percent()/100f;boolean large=textScale>1.15f||a.getResources().getConfiguration().screenWidthDp<360;
        LinearLayout top=new LinearLayout(a);top.setGravity(Gravity.CENTER_VERTICAL);TextView badge=a.label("V—",36,p.muted,true);badge.setSingleLine(true);badge.setMinWidth(a.dp(52));badge.setTag("membership_growth_level");top.addView(badge,new LinearLayout.LayoutParams(-2,-2));
        LinearLayout progressColumn=a.column();progressColumn.setPadding(a.dp(12),0,large?0:a.dp(12),0);TextView summary=a.label("",12,p.muted,false);summary.setTag("membership_growth_title");progressColumn.addView(summary);a.gap(progressColumn,7);
        ProgressBar progress=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);progress.setTag("membership_growth_progress");progress.setMax(1000);progress.setProgressTintList(android.content.res.ColorStateList.valueOf(p.accent));progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(p.line));progressColumn.addView(progress,new LinearLayout.LayoutParams(-1,a.dp(6)));a.gap(progressColumn,5);
        TextView value=a.label("",11,p.muted,false);value.setTag("membership_growth_value");value.setGravity(Gravity.CENTER);progressColumn.addView(value);top.addView(progressColumn,new LinearLayout.LayoutParams(0,-2,1));
        TextView action=a.label("每日签到",12,p.onAccent,true);action.setTag("membership_growth_action");action.setGravity(Gravity.CENTER);action.setMinHeight(a.dp(44));int inset=a.dp(Math.max(2,8-Math.max(0,textScale-1)*6));action.setBackground(new android.graphics.drawable.InsetDrawable(GlassStyle.primary(a),0,inset,0,inset));action.setPadding(a.dp(16),a.dp(4),a.dp(16),a.dp(4));action.setOnClickListener(v->checkIn.run());UiMotion.bindPress(action);
        if(!large)top.addView(action,new LinearLayout.LayoutParams(-2,-2));card.addView(top);if(large){a.gap(card,8);LinearLayout actionRow=new LinearLayout(a);actionRow.setGravity(Gravity.END);actionRow.addView(action);card.addView(actionRow);}a.gap(card,16);
        TextView planned=a.label("等级专属权益如下",13,p.text,false);planned.setTag("membership_growth_planned");card.addView(planned);a.gap(card,12);
        LinearLayout tiles=new LinearLayout(a);tiles.setOrientation(large?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);tiles.setTag("membership_growth_benefits");
        for(int i=0;i<3;i++){int index=i;LinearLayout tile=a.column();tile.setTag("membership_growth_benefit_"+i);tile.setGravity(Gravity.CENTER);tile.setPadding(a.dp(6),a.dp(12),a.dp(6),a.dp(12));tile.setBackground(GlassStyle.inset(a,14));View icon=i==1?new MemberCenterArtwork.Icon(a,MemberCenterArtwork.CALENDAR,p.muted):new IconView(a,i==0?"globe":"bag",p.muted);tile.addView(icon,new LinearLayout.LayoutParams(a.dp(30),a.dp(30)));a.gap(tile,10);TextView title=a.label(benefitTitle(i),12,p.text,false);title.setGravity(Gravity.CENTER);tile.addView(title);tile.setContentDescription(benefitTitle(i)+"，查看当前等级权益");tile.setFocusable(true);tile.setOnClickListener(v->benefits.accept(index));UiMotion.bindPress(tile);LinearLayout.LayoutParams lp=large?new LinearLayout.LayoutParams(-1,-2):new LinearLayout.LayoutParams(0,-2,1);if(i>0){if(large)lp.topMargin=a.dp(8);else lp.setMarginStart(a.dp(8));}tiles.addView(tile,lp);}card.addView(tiles);a.gap(card,10);
        View divider=new View(a);divider.setBackgroundColor(p.line);card.addView(divider,new LinearLayout.LayoutParams(-1,a.dp(.5f)));
        TextView more=a.label("查看成长规则  ›",14,p.muted,false);more.setGravity(Gravity.CENTER);more.setMinHeight(a.dp(48));more.setTag("membership_growth_rules");more.setOnClickListener(v->rules.run());UiMotion.bindPress(more);card.addView(more,new LinearLayout.LayoutParams(-1,-2));update(card,state);return card;
    }
    static String benefitTitle(int index){return switch(index){case 0->"线路优化";case 1->"每月赠时长";case 2->"兑换加赠";default->throw new IllegalArgumentException("等级权益无效");};}
    static String benefitDescription(int index){return switch(index){
        case 0->"已为您优化路线，对应规则请前往等级权益查看。";
        case 1->"领取后本月额度归零，每月刷新，未领取不累计。\n领取暂未开放。";
        case 2->"您在使用卡密兑换时长时将获得额外时长，目前每次可增加时长：";
        default->throw new IllegalArgumentException("等级权益无效");};}
    private static void text(View root,String tag,String value){((TextView)root.findViewWithTag(tag)).setText(value);}
    static void update(View card,LocalGrowth.State state){
        update(card,state,null);
    }
    static void update(View card,LocalGrowth.State state,Boolean serverChecked){
        ThemePalette palette=ThemePalette.current();int color=MembershipGrowthColors.resolve(palette,state==null?-1:state.level());TextView level=card.findViewWithTag("membership_growth_level");level.setText(state==null?"V—":"V"+state.level());level.setTextColor(color);level.setContentDescription(state==null?"成长记录暂不可用":"成长等级 "+state.level()+" 级");
        text(card,"membership_growth_title",state==null?"成长记录暂不可用":state.level()==6?"已达到最高等级":"还差 "+(state.next()-state.experience())+" 经验升至 V"+(state.level()+1));
        ProgressBar progress=card.findViewWithTag("membership_growth_progress");progress.setProgress(state==null?0:state.progress());progress.setProgressTintList(android.content.res.ColorStateList.valueOf(color));progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(color));progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(ThemePalette.mix(palette.line,color,palette.dark?.22f:.15f)));
        text(card,"membership_growth_value",state==null?"本机记录读取失败":state.level()==6?"累计 "+state.experience()+" 经验 · 已满级":state.experience()+" / "+state.next()+" 经验");
        TextView action=card.findViewWithTag("membership_growth_action");boolean checked=state!=null&&(serverChecked!=null?serverChecked:state.checked(System.currentTimeMillis()));
        action.setText(checked?"今日已签":"每日签到");action.setEnabled(state!=null&&!checked);action.setAlpha(state!=null?1f:.55f);
        action.setTextColor(checked?palette.accent:palette.onAccent);
        int reward=GrowthConfig.current(action.getContext()).optInt("checkin_xp",5);action.setContentDescription(checked?"今日已签，已领取"+reward+"经验":"每日签到，领取"+reward+"经验");action.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        android.content.Context context=action.getContext();float textScale=palette.options.percent()==0?context.getResources().getConfiguration().fontScale:palette.options.percent()/100f;
        int inset=SoftUi.dp(context,Math.max(2,8-Math.max(0,textScale-1)*6));android.graphics.drawable.Drawable material;
        if(checked){android.graphics.drawable.GradientDrawable pill=new android.graphics.drawable.GradientDrawable();pill.setColor(android.graphics.Color.TRANSPARENT);pill.setCornerRadius(SoftUi.dp(context,100));pill.setStroke(Math.max(1,SoftUi.dp(context,.75f)),ThemePalette.alpha(palette.accent,.7f));material=pill;}
        else material=GlassStyle.primary(context);
        action.setBackground(new android.graphics.drawable.InsetDrawable(material,0,inset,0,inset));
        action.setPadding(SoftUi.dp(context,16),SoftUi.dp(context,4),SoftUi.dp(context,16),SoftUi.dp(context,4));
        progress.setContentDescription(state==null?"成长记录暂不可用":"成长等级 "+state.level()+" 级，累计 "+state.experience()+" 经验");
    }
    private MembershipGrowthUi(){}
}
