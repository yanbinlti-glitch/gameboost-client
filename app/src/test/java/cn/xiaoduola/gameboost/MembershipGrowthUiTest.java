package cn.xiaoduola.gameboost;

import android.app.Dialog;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MembershipGrowthUiTest {
    private final MembershipVisualTest fixture=new MembershipVisualTest();private Context context;
    @Before public void setup()throws Exception{fixture.reset();context=RuntimeEnvironment.getApplication();JSONObject cached=ReflectionHelpers.getStaticField(AccountClient.class,"cached");cached.getJSONObject("account_profile").put("profile",new JSONObject().put("nickname","小哆啦").put("avatar","mountain"));}
    @After public void cleanup(){fixture.restore();}
    private void size(int width,int height,float scale){RuntimeEnvironment.setQualifiers("w"+width+"dp-h"+height+"dp-mdpi");Configuration c=context.getResources().getConfiguration();c.fontScale=scale;context.getResources().updateConfiguration(c,null);}
    private void layout(View root,int width,int height){root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);NativeRender.prepare(root);}
    private void capture(View root,int width,int height,String name)throws Exception{layout(root,width,height);String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(image));try(FileOutputStream stream=new FileOutputStream(new File(dir,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,stream);}image.recycle();}
    private Dialog preview(MembershipActivity a){return ReflectionHelpers.getField(a,"membershipPreview");}
    private String text(View root){String s=root instanceof TextView t?t.getText().toString():"";if(root instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)s+="\n"+text(group.getChildAt(i));return s;}
    @Test public void referenceLayoutKeepsRealMembershipAndLimitsGrowthToLevelSix()throws Exception{
        for(String mode:new String[]{"light","dark"}){((JSONObject)ReflectionHelpers.getStaticField(AccountClient.class,"cached")).getJSONObject("account").put("email","growth-ui-"+mode+"-"+java.util.UUID.randomUUID()+"@example.com");ThemePalette.appearance(context,mode);try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            MembershipActivity a=host.get();View root=a.getWindow().getDecorView();capture(root,393,852,"member175-"+mode+"-top");assertEquals("小哆啦",((TextView)root.findViewWithTag("membership_nickname")).getText().toString());assertNotNull(root.findViewWithTag("membership_features"));assertNotNull(root.findViewWithTag("membership_growth_action"));assertNull(root.findViewWithTag("membership_checkin"));assertTrue(root.findViewWithTag("membership_growth_level") instanceof TextView);assertEquals("V1",((TextView)root.findViewWithTag("membership_growth_level")).getText().toString());assertNotNull(root.findViewWithTag("membership_exchange_entry"));assertNotNull(root.findViewWithTag("membership_orders"));assertNotNull(root.findViewWithTag("membership_benefits"));
            for(int level=0;level<=7;level++)assertNull(root.findViewWithTag("membership_growth_stage_"+level));assertNull(root.findViewWithTag("membership_growth_next"));assertNull(root.findViewWithTag("membership_growth_duration"));assertEquals(0,((ProgressBar)root.findViewWithTag("membership_growth_progress")).getProgress());assertTrue(text(root).contains("我的会员成长"));assertFalse(text(root).contains("联系在线客服"));assertFalse(text(root).contains("22189"));
            ScrollView scroll=(ScrollView)a.content.getParent();scroll.scrollTo(0,scroll.getChildAt(0).getHeight());capture(root,393,852,"member175-"+mode+"-growth");
            root.findViewWithTag("membership_orders").performClick();assertEquals("orders",Shadows.shadowOf(a).getNextStartedActivity().getStringExtra("page"));
            root.findViewWithTag("membership_growth_entry").performClick();Intent privileges=Shadows.shadowOf(a).getNextStartedActivity();assertEquals(LevelBenefitsActivity.class.getName(),privileges.getComponent().getClassName());
            try(var detail=Robolectric.buildActivity(LevelBenefitsActivity.class,privileges).setup()){View page=detail.get().getWindow().getDecorView();assertTrue(text(page).contains("每月赠送时长：50小时"));assertTrue(text(page).contains("卡密兑换加赠时长：6天12小时"));assertTrue(text(page).contains("LV1<LV2<LV3<LV4<LV5<LV6"));page.findViewWithTag("floating_back").performClick();assertTrue(detail.get().isFinishing());}
            root.findViewWithTag("membership_redeem").performClick();assertNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog());org.robolectric.shadows.ShadowDialog.getLatestDialog().dismiss();
        }}
    }
    @Test public void checkInAwardsOnceAndUpdatesTheRealLocalProgress()throws Exception{
        for(String mode:new String[]{"light","dark"}){((JSONObject)ReflectionHelpers.getStaticField(AccountClient.class,"cached")).getJSONObject("account").put("email","growth-ui-"+mode+"-"+java.util.UUID.randomUUID()+"@example.com");ThemePalette.appearance(context,mode);try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            MembershipActivity a=host.get();View root=a.getWindow().getDecorView();String before=AccountClient.state(a).toString();View action=root.findViewWithTag("membership_growth_action");
            capture(root,393,852,"member191-"+mode+"-before");assertTrue(action.isEnabled());action.performClick();
            assertNull(preview(a));assertEquals("今日已签",((TextView)action).getText().toString());assertFalse(action.isEnabled());assertEquals(1f,action.getAlpha(),0f);
            assertEquals(ThemePalette.current().accent,((TextView)action).getCurrentTextColor());
            android.graphics.drawable.InsetDrawable inset=(android.graphics.drawable.InsetDrawable)action.getBackground();android.graphics.drawable.GradientDrawable pill=(android.graphics.drawable.GradientDrawable)inset.getDrawable();assertEquals(Color.TRANSPARENT,pill.getColor().getDefaultColor());
            action.performClick();assertEquals(5,LocalGrowth.read(a,LocalGrowth.owner(a)).experience());assertEquals(before,AccountClient.state(a).toString());assertTrue(text(root).contains("5 / 200 经验"));
            ScrollView scroll=(ScrollView)a.content.getParent();scroll.scrollTo(0,10000);capture(root,393,852,"member191-"+mode+"-signed");
            root.findViewWithTag("membership_growth_rules").performClick();Intent rules=Shadows.shadowOf(a).getNextStartedActivity();assertEquals(GrowthRulesActivity.class.getName(),rules.getComponent().getClassName());assertNull(preview(a));assertEquals(before,AccountClient.state(a).toString());
            try(var article=Robolectric.buildActivity(GrowthRulesActivity.class,rules).setup()){View page=article.get().getWindow().getDecorView();assertTrue(text(page).contains("28800"));assertTrue(text(page).contains("1天 +2经验"));assertTrue(text(page).contains("1天 +4经验"));page.findViewWithTag("floating_back").performClick();assertTrue(article.get().isFinishing());}
        }}
    }
    @Test public void largeTextAndSmallWindowsKeepDirectCheckInAndRedemptionReachable()throws Exception{
        size(320,640,2);try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            MembershipActivity a=host.get();View root=a.getWindow().getDecorView();capture(root,320,560,"member175-large-top");View redeem=root.findViewWithTag("membership_redeem");redeem.requestRectangleOnScreen(new Rect(0,0,redeem.getWidth(),redeem.getHeight()),true);capture(root,320,560,"member175-large-redeem");Rect visible=new Rect();assertTrue(redeem.getGlobalVisibleRect(visible));assertEquals(redeem.getHeight(),visible.height());
            View action=root.findViewWithTag("membership_growth_action");action.requestRectangleOnScreen(new Rect(0,0,action.getWidth(),action.getHeight()),true);capture(root,320,560,"member191-large-before");assertTrue(action.getGlobalVisibleRect(visible));assertEquals(action.getHeight(),visible.height());
            action.performClick();capture(root,320,560,"member191-large-signed");assertNull(preview(a));assertEquals("今日已签",((TextView)action).getText().toString());assertFalse(action.isEnabled());assertEquals(5,LocalGrowth.read(a,LocalGrowth.owner(a)).experience());assertTrue(action.getGlobalVisibleRect(visible));assertEquals(action.getHeight(),visible.height());
            root.findViewWithTag("membership_growth_rules").performClick();Intent target=Shadows.shadowOf(a).getNextStartedActivity();
            try(var rules=Robolectric.buildActivity(GrowthRulesActivity.class,target).setup()){View page=rules.get().getWindow().getDecorView();capture(page,320,560,"growth-rules194-large-top");ScrollView scroll=(ScrollView)rules.get().content.getParent();scroll.scrollTo(0,100000);capture(page,320,560,"growth-rules194-large-bottom");assertTrue(scroll.getScrollY()>0);View sources=page.findViewWithTag("growth_rules_sources");assertTrue(sources.getGlobalVisibleRect(visible));assertTrue(sources.getBottom()-scroll.getScrollY()<=scroll.getHeight());}
            root.findViewWithTag("membership_growth_entry").performClick();Intent privileges=Shadows.shadowOf(a).getNextStartedActivity();
            try(var detail=Robolectric.buildActivity(LevelBenefitsActivity.class,privileges).setup()){View page=detail.get().getWindow().getDecorView();capture(page,320,560,"level-benefits197-large-top");ScrollView scroll=(ScrollView)detail.get().content.getParent();scroll.scrollTo(0,100000);capture(page,320,560,"level-benefits197-large-bottom");assertTrue(scroll.getScrollY()>0);View tail=page.findViewWithTag("level_benefits_route");assertTrue(tail.getGlobalVisibleRect(visible));assertEquals(tail.getHeight(),visible.height());}
            
        }
    }
    @Test public void aSuccessfulCheckInCrossesTheThresholdAndSurvivesPageRecreation()throws Exception{
        String owner=LocalGrowth.owner(context);LocalGrowth.addAcceleration(context,owner,299*LocalGrowth.INTERVAL_MS);
        try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            MembershipActivity a=host.get();assertTrue(text(a.root).contains("1495 / 1500 经验"));a.root.findViewWithTag("membership_growth_action").performClick();assertNull(preview(a));
            assertEquals(3,LocalGrowth.read(a,owner).level());assertTrue(text(a.root).contains("1500 / 4500 经验"));
        }
        try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){assertTrue(text(host.get().root).contains("今日已签"));assertTrue(text(host.get().root).contains("1500 / 4500 经验"));}
    }
    @Test public void anOldAccountsCheckInControlCannotCreditTheNewAccount()throws Exception{
        String original=LocalGrowth.owner(context);
        try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            MembershipActivity a=host.get();View action=a.root.findViewWithTag("membership_growth_action");
            ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","other-growth@example.com")));action.performClick();assertNull(preview(a));assertEquals(0,LocalGrowth.read(a,original).experience());assertEquals(0,LocalGrowth.read(a,LocalGrowth.owner(a)).experience());

        }
    }
    @Test public void maxLevelHasFullProgressWithoutChangingMembershipEntitlements()throws Exception{
        LocalGrowth.addAcceleration(context,LocalGrowth.owner(context),5760*LocalGrowth.INTERVAL_MS);
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            MembershipActivity a=host.get();capture(a.getWindow().getDecorView(),393,852,"member175-"+mode+"-max-top");ScrollView scroll=(ScrollView)a.content.getParent();scroll.scrollTo(0,scroll.getChildAt(0).getHeight());capture(a.getWindow().getDecorView(),393,852,"member175-"+mode+"-max-growth");assertEquals(1000,((ProgressBar)a.root.findViewWithTag("membership_growth_progress")).getProgress());assertTrue(text(a.root).contains("已达到最高等级"));assertEquals("V6",((TextView)a.root.findViewWithTag("membership_growth_level")).getText().toString());assertTrue(a.root.findViewWithTag("membership_growth_action").isEnabled());assertEquals("SVIP 尊享会员",((TextView)a.root.findViewWithTag("membership_level")).getText().toString());
        }}
    }
    @Test public void guestIsLevelZeroAndAnAuthenticatedAccountStartsAtLevelOne()throws Exception{
        JSONObject registered=new JSONObject(AccountClient.state(context).toString());
        for(String mode:new String[]{"light","dark"}){
            ThemePalette.appearance(context,mode);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());
            try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
                MembershipActivity a=host.get();capture(a.getWindow().getDecorView(),393,852,"member178-"+mode+"-guest");View badge=a.root.findViewWithTag("membership_identity_level");assertTrue(badge.getContentDescription().toString().contains("零级"));assertEquals("游客",((TextView)a.root.findViewWithTag("membership_nickname")).getText().toString());assertNull(a.root.findViewWithTag("membership_growth_action"));
                ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject(registered.toString()));ReflectionHelpers.callInstanceMethod(a,"syncAccount");capture(a.getWindow().getDecorView(),393,852,"member178-"+mode+"-registered");assertEquals(1,LocalGrowth.read(a,LocalGrowth.owner(a)).level());assertEquals("成长等级 1 级",a.root.findViewWithTag("membership_identity_level").getContentDescription().toString());
                for(int level=1;level<=6;level++)assertNull(a.root.findViewWithTag("membership_growth_stage_"+level));
            }
        }
    }
    @Test public void allLevelArtworkKeepsIdenticalPixelsAcrossThemesAndOriginalColorSettings()throws Exception{
        Bitmap[] originals=new Bitmap[7];AppearanceSettings.reset(context);ThemePalette.appearance(context,"light");
        try{
            for(int level=0;level<=6;level++){MemberCenterArtwork.LevelBadge badge=new MemberCenterArtwork.LevelBadge(context,level);layout(badge,200,104);Bitmap bitmap=Bitmap.createBitmap(200,104,Bitmap.Config.ARGB_8888);NativeRender.draw(badge,new Canvas(bitmap));originals[level]=bitmap;String directory=System.getProperty("gb.qa.output");if(directory!=null)try(FileOutputStream out=new FileOutputStream(new File(directory,"member178-lv"+level+".png"))){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}}
            for(String style:new String[]{"vivid","ambient","soft","mono"})for(String mode:new String[]{"light","dark"})for(boolean keep:new boolean[]{false,true}){
                context.getSharedPreferences(AppearanceSettings.STORE,0).edit().putInt("seed",0xFF8B5CF6).putString("style",style).putBoolean("gradient",true).putInt("gradient_end",0xFFFF9E41).putBoolean("keep_icons",keep).commit();ThemePalette.appearance(context,mode);
                for(int level=0;level<=6;level++){MemberCenterArtwork.LevelBadge badge=new MemberCenterArtwork.LevelBadge(context,level);layout(badge,200,104);Bitmap bitmap=Bitmap.createBitmap(200,104,Bitmap.Config.ARGB_8888);NativeRender.draw(badge,new Canvas(bitmap));assertTrue("LV"+level+" "+style+" "+mode+" keep="+keep,originals[level].sameAs(bitmap));bitmap.recycle();}
            }
        }finally{for(Bitmap bitmap:originals)if(bitmap!=null)bitmap.recycle();AppearanceSettings.reset(context);}
    }
    @Test public void benefitDialogsReadCurrentGrowthLevelWithoutChangingMembership()throws Exception{
        try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            MembershipActivity a=host.get();capture(a.getWindow().getDecorView(),393,852,"member181-benefits-top");String before=AccountClient.state(a).toString();long experience=LocalGrowth.read(a,LocalGrowth.owner(a)).experience();
            for(int i=0;i<3;i++){a.root.findViewWithTag("membership_growth_benefit_"+i).performClick();Dialog dialog=preview(a);assertTrue(dialog.isShowing());if(i==0){assertTrue(text(dialog.getWindow().getDecorView()).contains("当前等级为：LV1"));assertTrue(text(dialog.getWindow().getDecorView()).contains("已为您优化路线，对应规则请前往等级权益查看。"));LocalGrowth.addAcceleration(a,LocalGrowth.owner(a),40*LocalGrowth.INTERVAL_MS);ReflectionHelpers.callInstanceMethod(a,"updateGrowth");assertTrue(text(dialog.getWindow().getDecorView()).contains("当前等级为：LV2"));}
                else if(i==1){assertTrue(text(dialog.getWindow().getDecorView()).contains("当前等级为：LV2"));assertTrue(text(dialog.getWindow().getDecorView()).contains("目前您可领取的时长为：12小时（SVIP）"));
                    android.app.AlertDialog monthly=(android.app.AlertDialog)dialog;Button claim=monthly.getButton(android.app.AlertDialog.BUTTON_POSITIVE),cancel=monthly.getButton(android.app.AlertDialog.BUTTON_NEGATIVE);LinearLayout actions=(LinearLayout)claim.getParent();assertEquals(LinearLayout.HORIZONTAL,actions.getOrientation());assertSame(claim,actions.getChildAt(0));assertSame(cancel,actions.getChildAt(1));assertEquals(Color.TRANSPARENT,((android.graphics.drawable.GradientDrawable)cancel.getBackground()).getColor().getDefaultColor());
                    long beforeExperience=LocalGrowth.read(a,LocalGrowth.owner(a)).experience();claim.performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue(dialog.isShowing());assertEquals(beforeExperience,LocalGrowth.read(a,LocalGrowth.owner(a)).experience());assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast().contains("暂未开放"));assertTrue(text(dialog.getWindow().getDecorView()).contains("12小时（SVIP）"));
                }
                else {assertTrue(text(dialog.getWindow().getDecorView()).contains("当前等级为：LV2"));assertTrue(text(dialog.getWindow().getDecorView()).contains("目前每次可增加时长：无"));LocalGrowth.addAcceleration(a,LocalGrowth.owner(a),260*LocalGrowth.INTERVAL_MS);ReflectionHelpers.callInstanceMethod(a,"updateGrowth");assertTrue(text(dialog.getWindow().getDecorView()).contains("当前等级为：LV3"));assertTrue(text(dialog.getWindow().getDecorView()).contains("目前每次可增加时长：1天"));assertTrue(text(dialog.getWindow().getDecorView()).contains("加赠时长暂未开放"));}assertEquals(before,AccountClient.state(a).toString());dialog.dismiss();Shadows.shadowOf(Looper.getMainLooper()).idle();}
            experience=LocalGrowth.read(a,LocalGrowth.owner(a)).experience();View action=a.root.findViewWithTag("membership_growth_action");assertTrue(action.isEnabled());action.performClick();assertNull(preview(a));assertEquals(experience+5,LocalGrowth.read(a,LocalGrowth.owner(a)).experience());assertEquals(before,AccountClient.state(a).toString());
        }
    }
    @Test public void largeLevelAndMeterKeepTheSameLevelColorThroughThemeApplication()throws Exception{
        long[] points={100,850,3000,7650,19800,28800};
        try{
            for(String mode:new String[]{"light","dark"}){
                AppearanceSettings.reset(context);ThemePalette.appearance(context,mode);
                try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
                    MembershipActivity a=host.get();View card=a.root.findViewWithTag("membership_growth");int defaultGreen=0;
                    for(String style:new String[]{"default","vivid","ambient","soft","mono"}){
                        context.getSharedPreferences(AppearanceSettings.STORE,0).edit().putInt("seed","default".equals(style)?0:0xFF8B5CF6).putString("style","default".equals(style)?"vivid":style).putBoolean("gradient",!"default".equals(style)).putInt("gradient_end",0xFFFF9E41).putBoolean("keep_icons",false).commit();ThemePalette.appearance(context,mode);
                        java.util.Set<Integer> colors=new java.util.HashSet<>();
                        for(int level=1;level<=6;level++){
                            LocalGrowth.State state=new LocalGrowth.State(points[level-1],0,0,Long.MIN_VALUE,java.util.Collections.emptySet());MembershipGrowthUi.update(card,state);new PaletteWidgets().apply(card);
                            card.measure(View.MeasureSpec.makeMeasureSpec(357,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));int height=card.getMeasuredHeight();layout(card,357,height);
                            int color=((TextView)card.findViewWithTag("membership_growth_level")).getCurrentTextColor();ProgressBar meter=card.findViewWithTag("membership_growth_progress");assertEquals(color,meter.getProgressTintList().getDefaultColor());assertEquals(state.progress(),meter.getProgress());colors.add(color);
                            if("mono".equals(style)){assertEquals(Color.red(color),Color.green(color));assertEquals(Color.green(color),Color.blue(color));}
                            if(level==2){if("default".equals(style))defaultGreen=color;else if("vivid".equals(style))assertNotEquals(defaultGreen,color);}
                            if("default".equals(style)||"vivid".equals(style))capture(card,357,height,"member183-"+mode+"-"+style+"-v"+level);
                        }
                        assertEquals("Distinct levels in "+style+" "+mode,6,colors.size());
                    }
                    context.getSharedPreferences(AppearanceSettings.STORE,0).edit().putString("style","mono").putBoolean("keep_icons",true).commit();ThemePalette.appearance(context,mode);MembershipGrowthUi.update(card,new LocalGrowth.State(850,0,0,Long.MIN_VALUE,java.util.Collections.emptySet()));new PaletteWidgets().apply(card);int restored=((TextView)card.findViewWithTag("membership_growth_level")).getCurrentTextColor();assertTrue(Color.green(restored)>Color.red(restored));assertEquals(restored,((ProgressBar)card.findViewWithTag("membership_growth_progress")).getProgressTintList().getDefaultColor());
                }
            }
        }finally{AppearanceSettings.reset(context);}
    }
}





