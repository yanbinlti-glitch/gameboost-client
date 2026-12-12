package cn.xiaoduola.gameboost;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.app.Dialog;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import org.json.JSONObject;

/** Account membership status and card redemption, without a purchasable catalogue. */
public final class MembershipActivity extends ClientActivity {
    private static final String[] REDEMPTION_BONUS={"无","无","1天","2天12小时","4天12小时","6天12小时"};
    private String accountOwner="";
    private LinearLayout accountSummary;
    private TextView accountEmail,memberTagline,accountLevel,memberUntil,pausedVip,nickname;
    private FrameLayout avatarHolder;
    private View growthCard;
    private MemberCenterArtwork.LevelBadge growthBadge;
    private LocalGrowth.State growthState;
    private JSONObject growthServer;
    private boolean growthSubmitting;
    private Dialog membershipPreview;
    private String avatarValue;
    private int summaryTier=-1;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable poll=()->{if(visible){if(syncAccount())updateGrowth();load(true);}};
    @Override public void onCreate(Bundle state){super.onCreate(state);accountOwner=currentAccount();if(accountOwner.isEmpty())showLogin();else render();}
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putString("member_owner",accountOwner);}
    @Override protected void onResume(){super.onResume();if(syncAccount()){updateGrowth();load();}}
    @Override protected void onPause(){handler.removeCallbacks(poll);super.onPause();}
    @Override void page(String title){closePreview();accountSummary=null;avatarHolder=null;growthCard=null;growthBadge=null;growthState=null;super.page(title);}
    @Override protected void onDestroy(){closePreview();handler.removeCallbacks(poll);super.onDestroy();}
    private String currentAccount(){JSONObject account=AccountClient.state(this).optJSONObject("account");return account==null?"":account.optString("email","").trim().toLowerCase(Locale.ROOT);}
    private boolean syncAccount(){String current=currentAccount();if(!current.equals(accountOwner)){accountOwner=current;if(current.isEmpty())showLogin();else render();}return !current.isEmpty();}
    private void showLogin(){
        page("会员中心");ThemePalette p=ThemePalette.current();LinearLayout profile=new LinearLayout(this);profile.setGravity(Gravity.CENTER_VERTICAL);profile.setPadding(0,dp(4),0,dp(4));profile.setTag("membership_identity");profile.addView(AccountProfile.avatarView(this,54,"bell"),new LinearLayout.LayoutParams(dp(54),dp(54)));
        LinearLayout identity=column();identity.setPadding(dp(12),0,0,0);TextView guest=label("游客",18,p.text,true);guest.setTag("membership_nickname");guest.setSingleLine(true);guest.setEllipsize(android.text.TextUtils.TruncateAt.END);MemberCenterArtwork.LevelBadge badge=new MemberCenterArtwork.LevelBadge(this,0);badge.setTag("membership_identity_level");identity.addView(new MemberCenterArtwork.NameRow(this,guest,badge,28,18));gap(identity,7);identity.addView(label("注册账号后，从 LV1 开始成长",12,p.muted,false));profile.addView(identity,new LinearLayout.LayoutParams(0,-2,1));content.addView(profile);gap(content,18);
        button(content,"登录后查看会员状态",p.accent,()->startActivity(new Intent(this,AccountActivity.class).putExtra("page","login")));
    }
    private void load(){load(false);}
    private void load(boolean quiet){
        handler.removeCallbacks(poll);
        if(busy||isRefreshing()||!syncAccount()){finishPullRefresh();schedulePoll();return;}
        String owner=accountOwner;
        Work work=()->{try{return AccountClient.profileForAccount(this,owner);}finally{handler.post(this::schedulePoll);}};
        Done done=result->applyProfile(owner);if(quiet)asyncQuietly(work,done);else refresh(work,done);
    }
    private void schedulePoll(){handler.removeCallbacks(poll);if(visible&&!isFinishing()&&!isDestroyed())handler.postDelayed(poll,5000);}
    private void applyProfile(String owner){if(syncAccount()&&owner.equals(accountOwner))updateSummary();}
    private void render(){
        page("会员中心");pullToRefresh(this::load);ThemePalette p=ThemePalette.current();
        LinearLayout profile=new LinearLayout(this);profile.setGravity(Gravity.CENTER_VERTICAL);profile.setPadding(0,dp(4),0,dp(4));profile.setTag("membership_identity");
        avatarHolder=new FrameLayout(this);profile.addView(avatarHolder,new LinearLayout.LayoutParams(dp(54),dp(54)));avatarValue=null;
        LinearLayout identity=column();identity.setPadding(dp(12),0,dp(8),0);
        nickname=label("",18,p.text,true);nickname.setTag("membership_nickname");nickname.setSingleLine(true);nickname.setEllipsize(android.text.TextUtils.TruncateAt.END);
        growthBadge=new MemberCenterArtwork.LevelBadge(this,-1);growthBadge.setTag("membership_identity_level");identity.addView(new MemberCenterArtwork.NameRow(this,nickname,growthBadge,28,18));gap(identity,7);
        memberUntil=label("",12,p.muted,false);memberUntil.setTag("membership_until");identity.addView(memberUntil);profile.addView(identity,new LinearLayout.LayoutParams(0,-2,1));
        boolean large=getResources().getConfiguration().fontScale>1.3f;content.addView(profile);gap(content,14);

        accountSummary=card();accountSummary.setTag("membership_summary");accountSummary.setPadding(dp(18),dp(18),dp(18),dp(10));
        LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);accountEmail=label("",24,p.text,true);accountEmail.setTag("membership_level");accountEmail.setMaxLines(2);heading.addView(accountEmail,new LinearLayout.LayoutParams(0,-2,1));
        FrameLayout crown=new FrameLayout(this);crown.setTag("membership_crown");heading.addView(crown,new LinearLayout.LayoutParams(dp(44),dp(44)));accountSummary.addView(heading);gap(accountSummary,7);
        memberTagline=label("卡密兑换开通与续费",13,p.text,false);accountSummary.addView(memberTagline);gap(accountSummary,12);
        accountLevel=label("",15,p.text,true);accountLevel.setTag("membership_remaining");accountSummary.addView(accountLevel);gap(accountSummary,6);
        pausedVip=label("",12,p.text,false);pausedVip.setTag("membership_paused_vip");accountSummary.addView(pausedVip);gap(accountSummary,8);
        TextView exchange=label("立即兑换",13,p.text,false);exchange.setTag("membership_redeem");exchange.setGravity(Gravity.CENTER);exchange.setMinHeight(dp(44));exchange.setElevation(0);exchange.setOnClickListener(v->RedeemDialog.show(this,this::load));UiMotion.bindPress(exchange);LinearLayout.LayoutParams exchangeSize=new LinearLayout.LayoutParams(-2,-2);exchangeSize.gravity=Gravity.START;accountSummary.addView(exchange,exchangeSize);content.addView(accountSummary);gap(content,18);

        LinearLayout features=card();features.setPadding(dp(6),dp(6),dp(6),dp(6));features.setTag("membership_features");
        View[] cells={feature("key","卡密兑换","开通 / 续费会员","membership_exchange_entry",()->RedeemDialog.show(this,this::load)),feature("wallet","订单记录","查看兑换记录","membership_orders",()->startActivity(new Intent(this,AccountActivity.class).putExtra("page","orders"))),feature("diamond","会员权益","查看当前权益","membership_benefits",this::openBenefits),feature("trophy","等级权益","查看当前权益","membership_growth_entry",this::openLevelBenefits)};
        for(int start=0;start<4;start+=large?1:2){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.addView(cells[start],new LinearLayout.LayoutParams(0,-2,1));if(!large){View divider=new View(this);divider.setBackgroundColor(p.line);row.addView(divider,new LinearLayout.LayoutParams(dp(1),dp(50)));row.addView(cells[start+1],new LinearLayout.LayoutParams(0,-2,1));}features.addView(row);if(start+(large?1:2)<4){View divider=new View(this);divider.setBackgroundColor(p.line);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1));lp.setMargins(dp(12),0,dp(12),0);features.addView(divider,lp);}}
        content.addView(features);gap(content,20);content.addView(label("我的会员成长",18,p.text,true));gap(content,12);
        String accountForCheckIn=accountOwner;
        growthCard=MembershipGrowthUi.growthCard(this,null,this::openGrowthRules,()->submitCheckIn(accountForCheckIn),this::openGrowthBenefit);content.addView(growthCard);gap(content,8);summaryTier=-1;updateSummary();
    }
    private View feature(String icon,String title,String subtitle,String tag,Runnable run){
        LinearLayout cell=new LinearLayout(this);cell.setTag(tag);cell.setGravity(Gravity.CENTER_VERTICAL);cell.setPadding(dp(10),dp(12),dp(10),dp(12));cell.setMinimumHeight(dp(78));cell.setOnClickListener(v->run.run());cell.setFocusable(true);cell.setContentDescription(title+"，"+subtitle);UiMotion.bindPress(cell);
        cell.addView(SoftUi.badge(this,icon));LinearLayout words=column();words.setPadding(dp(9),0,0,0);words.addView(label(title,14,ThemePalette.current().text,true));gap(words,5);words.addView(label(subtitle,11,ThemePalette.current().muted,false));cell.addView(words,new LinearLayout.LayoutParams(0,-2,1));return cell;
    }
    private void openLevelBenefits(){if(previewReady())startActivity(new Intent(this,LevelBenefitsActivity.class));}
    private boolean previewReady(){return syncAccount()&&!isFinishing()&&!isDestroyed()&&(membershipPreview==null||!membershipPreview.isShowing());}
    private void ownPreview(Dialog dialog){membershipPreview=dialog;dialog.setOnDismissListener(d->{if(membershipPreview==dialog)membershipPreview=null;});if(!dialog.isShowing())dialog.show();}
    private void submitCheckIn(String expected){
        if(!previewReady()||!expected.equals(accountOwner))return;
        if(growthServer!=null){submitGrowth("check-in",expected,null);return;}
        try{
            long now=System.currentTimeMillis();LocalGrowth.CheckIn result=LocalGrowth.checkIn(this,expected,now);
            if(!expected.equals(currentAccount())){syncAccount();return;}
            updateGrowth();
            if(!result.awarded()&&!result.state().checked(now))android.widget.Toast.makeText(this,"请校准系统日期后再签到",android.widget.Toast.LENGTH_SHORT).show();
        }catch(Exception failure){
            updateGrowth();android.widget.Toast.makeText(this,"签到未完成，请稍后重试",android.widget.Toast.LENGTH_SHORT).show();
        }
    }
    private void updateGrowth(){
        if(growthCard==null||accountOwner.isEmpty())return;
        growthServer=ServerGrowth.snapshot(this,accountOwner);
        try{growthState=growthServer==null?LocalGrowth.read(this,accountOwner):ServerGrowth.parse(growthServer);}catch(Exception failure){growthState=null;}
        MembershipGrowthUi.update(growthCard,growthState,growthServer==null?null:growthServer.optBoolean("checked_today"));growthBadge.setLevel(growthState==null?-1:growthState.level());
        if(growthSubmitting)growthCard.findViewWithTag("membership_growth_action").setEnabled(false);
        if(membershipPreview!=null&&membershipPreview.isShowing()){
            TextView route=membershipPreview.getWindow().getDecorView().findViewWithTag("membership_route_benefit_message");if(route!=null)route.setText(routeOptimizationText());
            MonthlyTimeDialog.update(membershipPreview,growthState,growthServer,growthSubmitting);
            TextView bonus=membershipPreview.getWindow().getDecorView().findViewWithTag("membership_redemption_bonus_message");if(bonus!=null)bonus.setText(redemptionBonusText());
        }
    }
    private void openGrowthRules(){if(previewReady())startActivity(new Intent(this,GrowthRulesActivity.class));}
    private void claimMonthly(){
        if(growthServer==null||ServerGrowth.available(growthServer)<=0)return;
        submitGrowth("monthly-claim",accountOwner,growthServer.optJSONObject("monthly").optString("period"));
    }
    private void submitGrowth(String action,String owner,String period){
        if(growthSubmitting||!owner.equals(currentAccount()))return;
        growthSubmitting=true;updateGrowth();
        new Thread(()->{
            Exception problem=null;
            JSONObject response=null;
            try{response=AccountClient.growthAction(getApplicationContext(),owner,action,period==null?new JSONObject():AccountClient.data("period",period));}
            catch(Exception failure){problem=failure;}
            Exception failure=problem;
            JSONObject receipt=response;
            handler.post(()->{
                growthSubmitting=false;
                if(isFinishing()||isDestroyed()||!owner.equals(currentAccount()))return;
                updateSummary();
                if(failure!=null){String text=failure instanceof java.io.IOException?"结果待同步，请刷新后核对；重复领取不会重复发放":failure.getMessage();android.widget.Toast.makeText(this,text==null?"操作未完成，请稍后重试":text,android.widget.Toast.LENGTH_LONG).show();load(true);}
                else if(action.equals("monthly-claim")&&receipt!=null){
                    long seconds=receipt.optLong("awarded_seconds",0);
                    boolean alreadyClaimed=receipt.optBoolean("already_claimed",false);
                    closePreview();
                    ownPreview(new PaletteDialogBuilder(this).setTitle(seconds>0?"领取成功":alreadyClaimed?"本月已领取":"领取结果")
                        .setMessage(seconds>0?"已获得 "+ServerGrowth.duration(seconds)+" SVIP 时长\n\n时长已发放至当前账号。":alreadyClaimed?"本月赠送时长已领取，下个月可再次领取。":"领取结果已同步，请查看当前会员时长。")
                        .setPositiveButton("知道了",null).create());
                }
            });
        },"membership-growth").start();
    }
    private String routeOptimizationText(){return growthState==null?"当前等级为：暂不可用\n\n成长记录暂不可用，请稍后重试。":"当前等级为：LV"+growthState.level()+"\n\n"+MembershipGrowthUi.benefitDescription(0);}
    private String redemptionBonusText(){
        String level=growthState==null?"暂不可用":"LV"+growthState.level(),duration=growthState==null?"暂不可用":REDEMPTION_BONUS[growthState.level()-1];
        if(growthServer!=null){long extra=growthServer.optLong("redemption_bonus_seconds");duration=extra<=0?"无":ServerGrowth.duration(extra);}
        return "当前等级为："+level+"\n\n"+MembershipGrowthUi.benefitDescription(2)+duration+(growthServer!=null&&growthServer.optBoolean("bonus_enabled")?"":"\n\n加赠时长暂未开放。");
    }
    private void openGrowthBenefit(int index){
        if(index<0||index>=3||!previewReady())return;
        updateGrowth();
        if(index==1){ownPreview(MonthlyTimeDialog.create(this,growthState,growthServer,growthServer==null?null:this::claimMonthly));return;}
        Dialog detail=new PaletteDialogBuilder(this).setTitle(MembershipGrowthUi.benefitTitle(index)).setMessage(index==0?routeOptimizationText():redemptionBonusText()).setPositiveButton("知道了",null).create();ownPreview(detail);
        TextView message=detail.findViewById(android.R.id.message);if(message!=null)message.setTag(index==0?"membership_route_benefit_message":"membership_redemption_bonus_message");
    }
    private void openBenefits(){if(previewReady())startActivity(new Intent(this,MembershipBenefitsActivity.class));}
    private void closePreview(){Dialog dialog=membershipPreview;membershipPreview=null;if(dialog instanceof MotionDialog motion)motion.dismissImmediately();else if(dialog!=null)dialog.dismiss();}
    private void updateSummary(){
        if(accountSummary==null)return;
        JSONObject profile=AccountClient.state(this).optJSONObject("account_profile");JSONObject membership=profile==null?null:profile.optJSONObject("membership");
        boolean known=membership!=null&&membership.has("tier");int tier=known?membership.optInt("tier",0):0;if(tier!=1&&tier!=2)tier=0;
        if(summaryTier!=tier){summaryTier=tier;accountSummary.setBackground(new MemberCenterArtwork.Waves(this,tier));int ink=GlassStyle.memberInk(tier);for(TextView text:new TextView[]{accountEmail,memberTagline,accountLevel,pausedVip})text.setTextColor(ink);
            FrameLayout crown=accountSummary.findViewWithTag("membership_crown");crown.removeAllViews();crown.addView(new MemberCenterArtwork.Icon(this,MemberCenterArtwork.CROWN,ink),new FrameLayout.LayoutParams(-1,-1));
            TextView exchange=accountSummary.findViewWithTag("membership_redeem");exchange.setTextColor(ink);GradientDrawable pill=new GradientDrawable();pill.setColor(android.graphics.Color.TRANSPARENT);pill.setCornerRadius(dp(100));pill.setStroke(Math.max(1,dp(.75f)),ThemePalette.alpha(ink,.7f));int percent=ThemePalette.current().options.percent();float textScale=percent==0?getResources().getConfiguration().fontScale:percent/100f;int inset=dp(Math.max(2,10-Math.max(0,textScale-1)*8));exchange.setBackground(new InsetDrawable(pill,0,inset,0,inset));exchange.setPadding(dp(12),dp(4),dp(12),dp(4));
        }
        updateText(nickname,AccountProfile.nickname(this));String nextAvatar=AccountProfile.avatar(this);if(!nextAvatar.equals(avatarValue)){avatarValue=nextAvatar;avatarHolder.removeAllViews();avatarHolder.addView(AccountProfile.avatarView(this,54,nextAvatar),new FrameLayout.LayoutParams(-1,-1));}
        updateText(accountEmail,!known?"会员状态待同步":tier==2?"SVIP 尊享会员":tier==1?"VIP 会员":"暂无会员");
        double until=membership==null?0:membership.optDouble("current_until",0);boolean hasUntil=Double.isFinite(until)&&until>0&&until<Long.MAX_VALUE/1000d;
        if(!known){updateText(accountLevel,"下拉刷新，查看最新会员状态");updateText(memberUntil,"会员状态以账号同步结果为准");}
        else if(tier==0){updateText(accountLevel,"使用卡密开通 VIP / SVIP");updateText(memberUntil,"兑换成功后即可查看生效时间");}
        else if(hasUntil){double seconds=until-System.currentTimeMillis()/1000d;updateText(accountLevel,seconds>0?"剩余约 "+days(seconds)+" 天":"时长待同步，请下拉刷新");SimpleDateFormat format=new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.CHINA);format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));updateText(memberUntil,"会员到期："+format.format(new Date((long)(until*1000))));}
        else{updateText(accountLevel,"会员有效期以账号权益为准");updateText(memberUntil,"下拉刷新，查看最新生效时间");}
        double paused=membership==null?0:membership.optDouble("paused_vip",0);updateText(pausedVip,tier==2&&Double.isFinite(paused)&&paused>0?"VIP 时长已保留 · 约 "+days(paused)+" 天":"兑换记录可在订单记录中查看");
        updateGrowth();
    }
    private static long days(double seconds){return (long)Math.ceil(Math.max(0,seconds)/86400d);}
    private static void updateText(TextView label,String text){if(!text.contentEquals(label.getText()))label.setText(text);}
}

