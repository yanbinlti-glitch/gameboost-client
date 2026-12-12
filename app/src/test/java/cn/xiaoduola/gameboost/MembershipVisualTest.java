package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.Method;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MembershipVisualTest {
    private Context context;
    @Before public void reset()throws Exception{
        context=RuntimeEnvironment.getApplication();context.getSharedPreferences("prototype",0).edit().clear().commit();context.getSharedPreferences("theme_palette",0).edit().clear().commit();
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","member-preview@example.com")).put("account_profile",new JSONObject().put("membership",new JSONObject().put("tier",2).put("current_until",System.currentTimeMillis()/1000d+50*86400d))));ThemePalette.appearance(context,"light");
    }
    @After public void restore(){ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private void size(int width,int height,float scale){RuntimeEnvironment.setQualifiers("w"+width+"dp-h"+height+"dp-mdpi");Configuration config=context.getResources().getConfiguration();config.fontScale=scale;context.getResources().updateConfiguration(config,null);}
    private void fixtures(MembershipActivity a)throws Exception{ReflectionHelpers.callInstanceMethod(a,"render");}
    private Rect at(View v){Rect r=new Rect(0,0,v.getWidth(),v.getHeight());View item=v;while(item.getParent() instanceof View parent){r.offset(item.getLeft()-parent.getScrollX(),item.getTop()-parent.getScrollY());item=parent;}return r;}
    private void render(View root,int width,int height,String name)throws Exception{
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);NativeRender.prepare(root);String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(b));try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();
    }
    @Test public void cardRedemptionReplacesCatalogueWithoutCheckoutOrPrices()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start()){
            fixtures(host.get());View root=host.get().getWindow().getDecorView();render(root,393,852,"member-center-"+mode);
            assertNotNull(root.findViewWithTag("membership_summary"));assertNotNull(root.findViewWithTag("membership_redeem"));assertNull(root.findViewWithTag("membership_plans"));assertNull(find(root,"待开发"));
            assertNull(root.findViewWithTag("membership_payment_wechat"));assertNull(root.findViewWithTag("membership_payment_alipay"));assertNull(root.findViewWithTag("membership_coupon"));assertNull(root.findViewWithTag("fixed_checkout"));
        }}
    }
    @Test public void cardRedemptionAndOrdersRemainReachableAtNormalLargeAndLandscapeSizes()throws Exception{
        for(String mode:new String[]{"light","dark"})for(int[] viewport:new int[][]{{393,852,1},{320,852,2},{740,393,1}}){size(viewport[0],viewport[1],viewport[2]);ThemePalette.appearance(context,mode);try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start()){
            MembershipActivity a=host.get();View root=a.getWindow().getDecorView();render(root,viewport[0],viewport[1],"member-development-"+mode+"-"+viewport[0]);
            assertNull(root.findViewWithTag("membership_development"));assertNotNull(root.findViewWithTag("membership_summary"));
            View redeem=root.findViewWithTag("membership_redeem"),orders=root.findViewWithTag("membership_orders");assertNotNull(redeem);assertNotNull(orders);redeem.requestRectangleOnScreen(new Rect(0,0,redeem.getWidth(),redeem.getHeight()),true);render(root,viewport[0],viewport[1],"member173-"+mode+"-redeem-"+viewport[0]);Rect visible=new Rect();assertTrue(redeem.getGlobalVisibleRect(visible));assertEquals(redeem.getHeight(),visible.height());assertTrue(at(redeem).right<=viewport[0]);assertTrue(at(orders).right<=viewport[0]);
            orders.performClick();assertEquals("orders",org.robolectric.Shadows.shadowOf(a).getNextStartedActivity().getStringExtra("page"));
            redeem.performClick();assertNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog());org.robolectric.shadows.ShadowDialog.getLatestDialog().dismiss();
            root.findViewWithTag("membership_benefits").performClick();android.content.Intent benefitsIntent=Shadows.shadowOf(a).getNextStartedActivity();
            try(var benefits=Robolectric.buildActivity(MembershipBenefitsActivity.class,benefitsIntent).setup()){
                View page=benefits.get().getWindow().getDecorView();render(page,viewport[0],viewport[1],"member196-benefits-"+mode+"-top-"+viewport[0]);ScrollView scroll=(ScrollView)benefits.get().content.getParent();scroll.scrollTo(0,100000);render(page,viewport[0],viewport[1],"member196-benefits-"+mode+"-bottom-"+viewport[0]);
                View tail=page.findViewWithTag("membership_benefits_note");assertTrue(scroll.getScrollY()>0);assertTrue(tail.getGlobalVisibleRect(visible));assertTrue(tail.getBottom()-scroll.getScrollY()<=scroll.getHeight());assertTrue(at(tail).right<=viewport[0]);
            }
        }}
    }
    @Test public void profileChangesReuseSummaryAndShowPausedVipWithBenefitsPage()throws Exception{
        for(String mode:new String[]{"light","dark"})for(int tier=0;tier<=2;tier++){
            ThemePalette.appearance(context,mode);JSONObject cached=ReflectionHelpers.getStaticField(AccountClient.class,"cached");JSONObject profile=cached.getJSONObject("account_profile");
            profile.put("max_devices",3).put("membership",new JSONObject().put("tier",tier).put("current_until",tier==0?JSONObject.NULL:System.currentTimeMillis()/1000d+50*86400d).put("paused_vip",tier==2?10*86400:0));
            try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start()){
                MembershipActivity a=host.get();View root=a.getWindow().getDecorView(),card=root.findViewWithTag("membership_summary");render(root,393,852,"member173-"+mode+"-tier"+tier);
                assertEquals(tier==2?"SVIP 尊享会员":tier==1?"VIP 会员":"暂无会员",((TextView)root.findViewWithTag("membership_level")).getText().toString());
                root.findViewWithTag("membership_benefits").performClick();android.content.Intent target=Shadows.shadowOf(a).getNextStartedActivity();assertEquals(MembershipBenefitsActivity.class.getName(),target.getComponent().getClassName());
                try(var benefits=Robolectric.buildActivity(MembershipBenefitsActivity.class,target).setup()){View page=benefits.get().getWindow().getDecorView();assertNotNull(find(page,"【会员权益】"));assertNotNull(find(page,"【中转协议】"));assertNotNull(find(page,"【不死鸟机制】"));assertNull(page.findViewWithTag("popup_card"));page.findViewWithTag("floating_back").performClick();assertTrue(benefits.get().isFinishing());}
                if(tier==2)assertTrue(((TextView)root.findViewWithTag("membership_paused_vip")).getText().toString().contains("约 10 天"));
                ReflectionHelpers.callInstanceMethod(a,"applyProfile",ReflectionHelpers.ClassParameter.from(String.class,"member-preview@example.com"));assertSame(card,root.findViewWithTag("membership_summary"));
                android.os.Bundle saved=new android.os.Bundle();a.onSaveInstanceState(saved);assertFalse(saved.containsKey("plans"));assertFalse(saved.containsKey("development"));
            }
        }
    }
    @Test public void oldAccountResponsesCannotReplaceTheNewAccountsMembership()throws Exception{
        try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start()){
            MembershipActivity a=host.get();ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","other@example.com")).put("account_profile",new JSONObject().put("membership",new JSONObject().put("tier",0))));
            ReflectionHelpers.callInstanceMethod(a,"applyProfile",ReflectionHelpers.ClassParameter.from(String.class,"member-preview@example.com"));assertEquals("暂无会员",((TextView)a.root.findViewWithTag("membership_level")).getText().toString());
            try{AccountClient.profileForAccount(a,"member-preview@example.com");fail();}catch(AccountClient.Error expected){assertEquals(401,expected.status);}
        }
    }
    @Test public void legacyCatalogueStateAndMissingExpiryDoNotRestorePricesOrInventDates()throws Exception{
        ((JSONObject)ReflectionHelpers.getStaticField(AccountClient.class,"cached")).remove("account_profile");android.os.Bundle old=new android.os.Bundle();old.putString("member_owner","member-preview@example.com");old.putString("plans","[{\"price\":660}]");old.putBoolean("development",true);
        try(var host=Robolectric.buildActivity(MembershipActivity.class).create(old).start()){
            MembershipActivity a=host.get();assertEquals("会员状态待同步",((TextView)a.root.findViewWithTag("membership_level")).getText().toString());assertNull(a.root.findViewWithTag("membership_plans"));
            ((JSONObject)ReflectionHelpers.getStaticField(AccountClient.class,"cached")).put("account_profile",new JSONObject().put("membership",new JSONObject().put("tier",2).put("current_until","invalid")));ReflectionHelpers.callInstanceMethod(a,"updateSummary");assertEquals("会员有效期以账号权益为准",((TextView)a.root.findViewWithTag("membership_remaining")).getText().toString());
        }
    }
    private View find(View root,String text){if(root instanceof TextView t&&text.contentEquals(t.getText()))return t;if(root instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){View found=find(g.getChildAt(i),text);if(found!=null)return found;}return null;}
}


