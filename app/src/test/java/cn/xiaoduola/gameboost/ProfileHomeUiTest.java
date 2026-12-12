package cn.xiaoduola.gameboost;

import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ProfileHomeUiTest {
    @Before public void reset() throws Exception {
        cached(new JSONObject());
        RuntimeEnvironment.getApplication().getSharedPreferences("prototype",0).edit().clear().commit();
        size(393,1f);
    }
    private void cached(JSONObject value) throws Exception {
        java.lang.reflect.Field f=AccountClient.class.getDeclaredField("cached");f.setAccessible(true);f.set(null,value);
    }
    private void size(int width,float scale) {
        RuntimeEnvironment.setQualifiers("w"+width+"dp-h852dp-mdpi");
        Configuration config=RuntimeEnvironment.getApplication().getResources().getConfiguration();config.fontScale=scale;
        RuntimeEnvironment.getApplication().getResources().updateConfiguration(config,null);
    }
    private void profile(MainActivity activity) throws Exception {
        profile(activity, 2);
    }
    private JSONObject profileFixture(int tier) throws Exception {
        JSONObject profile = new JSONObject().put("nickname", "小哆啦").put("avatar", "bell");
        JSONObject membership = new JSONObject().put("label", new String[]{"普通", "VIP", "SVIP"}[tier]).put("tier", tier);
        return new JSONObject().put("account", new JSONObject().put("email", "fixture@example.com"))
                .put("account_profile", new JSONObject().put("profile", profile).put("membership", membership));
    }
    private void profile(MainActivity activity, int tier) throws Exception {
        cached(profileFixture(tier));
        // The cached fixture has no access token, so it cannot start a platform request.
        activity.getWindow().getDecorView().findViewWithTag("nav_3").performClick();
    }
    private String copy(View v) {
        String result=v instanceof TextView?((TextView)v).getText().toString()+"\n":"";
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)result+=copy(((ViewGroup)v).getChildAt(i));
        return result;
    }
    private TextView find(View v,String title) {
        if(v instanceof TextView&&title.contentEquals(((TextView)v).getText()))return (TextView)v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView result=find(((ViewGroup)v).getChildAt(i),title);if(result!=null)return result;}
        return null;
    }
    private void screenshot(View view,String name,int width) throws Exception {
        // Material checks sample the settled destination, not an offscreen slide frame.
        PageTransitionHost host=view.findViewWithTag("page_transition_host");if(host!=null)host.finishTransition();
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));
        view.layout(0,0,width,852);
        String dir=System.getProperty("gb.qa.output");if(dir==null)return;
        Bitmap image=Bitmap.createBitmap(width,852,Bitmap.Config.ARGB_8888);NativeRender.draw(view,new Canvas(image));
        try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}finally{image.recycle();}
    }
    @Test public void personalCenterUsesNicknameMasksEmailAndOpensProfile() throws Exception {
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()) {
            profile(c.get());View decor=c.get().getWindow().getDecorView();
            assertEquals("小哆啦",((TextView)decor.findViewWithTag("profile_nickname")).getText().toString());
            assertNull(decor.findViewWithTag("profile_growth_level"));
            assertFalse(copy(decor).contains("fixture@example.com"));assertTrue(copy(decor).contains("SVIP"));
            decor.findViewWithTag("account_entry").performClick();Intent target=shadowOf(c.get()).getNextStartedActivity();
            assertEquals("profile",target.getStringExtra("page"));assertEquals(AccountActivity.class.getName(),target.getComponent().getClassName());
            screenshot(decor,"personal-center-393",393);
        }
    }
    @Test public void deviceCenterAndSettingsHaveDistinctEntrypoints() throws Exception {
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()) {
            profile(c.get());View decor=c.get().getWindow().getDecorView();
            ((View)find(decor,"设备中心").getParent().getParent()).performClick();
            assertEquals("devices",shadowOf(c.get()).getNextStartedActivity().getStringExtra("page"));
            ((View)find(decor,"系统设置").getParent().getParent()).performClick();
            assertEquals("settings",shadowOf(c.get()).getNextStartedActivity().getStringExtra("page"));
        }
    }
    @Test public void memberColorsFollowAccountTierAcrossProfileAndMembershipCenter() throws Exception {
        CardAppearance[] profileCards = new CardAppearance[3];
        CardAppearance[] centerCards = new CardAppearance[3];
        for (int tier = 0; tier <= 2; tier++) {
            cached(new JSONObject());
            Intent openCenter;
            try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup()) {
                profile(controller.get(), tier);
                View decor = controller.get().getWindow().getDecorView();
                screenshot(decor, "profile-tier-" + tier, 393);
                View card = decor.findViewWithTag("membership_card");
                profileCards[tier] = cardAppearance(card);
                card.performClick();
                openCenter = shadowOf(controller.get()).getNextStartedActivity();
                assertEquals(MembershipActivity.class.getName(), openCenter.getComponent().getClassName());
            }
            // Start without a session, then render a cached fixture locally without API calls.
            cached(new JSONObject());
            try (ActivityController<MembershipActivity> controller = Robolectric.buildActivity(MembershipActivity.class, openCenter).create()) {
                cached(profileFixture(tier));
                MembershipActivity activity = controller.get();
                java.lang.reflect.Method render = MembershipActivity.class.getDeclaredMethod("render");
                render.setAccessible(true);
                render.invoke(activity);
                View decor = activity.getWindow().getDecorView();
                screenshot(decor, "membership-tier-" + tier, 393);
                centerCards[tier] = cardAppearance(decor.findViewWithTag("membership_summary"));
                find(decor, "立即兑换").performClick();
                org.robolectric.shadows.ShadowDialog.getLatestDialog().dismiss();
                screenshot(decor, "membership-tier-" + tier + "-svip-selected", 393);
                assertEquals(centerCards[tier], cardAppearance(decor.findViewWithTag("membership_summary")));
            }
        }
        for (CardAppearance[] cards : new CardAppearance[][]{profileCards, centerCards}) {
            CardAppearance gold = cards[2];
            for (CardAppearance card : cards) {
                assertEquals(gold.bounds(), card.bounds());
                assertTrue(Math.abs(gold.face().left-card.face().left)<=1&&Math.abs(gold.face().top-card.face().top)<=1&&Math.abs(gold.face().right-card.face().right)<=1&&Math.abs(gold.face().bottom-card.face().bottom)<=1);
                assertTrue("light cards keep a bright face",ThemePalette.luminance(card.center())>.35);
            }
            assertTrue(Color.blue(cards[1].center())-Color.red(cards[1].center())>8);
            assertNotEquals(cards[0].center(),cards[1].center());
            assertTrue(Color.red(gold.center())-Color.blue(gold.center())>5);
        }
    }
    private record CardAppearance(Rect bounds, Rect face, int center, int textureContrast) {}

    private CardAppearance cardAppearance(View card) {
        int width = card.getWidth(), height = card.getHeight();
        Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        try {
            card.getBackground().draw(new Canvas(image));
            int x = width / 2, y = height / 2;
            int center = image.getPixel(x, y);
            assertTrue(Color.alpha(center) >= 230);
            int left = 0, top = 0, right = width - 1, bottom = height - 1;
            while (Color.alpha(image.getPixel(left, y)) < 230) left++;
            while (Color.alpha(image.getPixel(right, y)) < 230) right--;
            while (Color.alpha(image.getPixel(x, top)) < 230) top++;
            while (Color.alpha(image.getPixel(x, bottom)) < 230) bottom--;
            int highlight = image.getPixel(width * 70 / 100, height / 4);
            int shade = image.getPixel(width * 95 / 100, height / 4);
            return new CardAppearance(new Rect(0, 0, width, height), new Rect(left, top, right + 1, bottom + 1),
                    center, Color.green(highlight) - Color.green(shade));
        } finally {
            image.recycle();
        }
    }
    @Test public void compactHomeRemovesShieldAndPreservesStableExitSpace() throws Exception {
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){View d=c.get().getWindow().getDecorView();screenshot(d,"compact-home-393",393);View metrics=d.findViewWithTag("metrics_card");int height=metrics.getHeight();View selector=d.findViewWithTag("home_route_selector");assertNotNull(selector);assertTrue(((android.view.ViewGroup)selector).getChildAt(0) instanceof FlagView);assertNotNull(d.findViewWithTag("dashboard_exit"));assertEquals(height,metrics.getHeight());assertTrue(height<210);assertNotNull(d.findViewWithTag("traffic_rates"));}
    }
    @Test public void personalCenterAdaptsToNarrowWidthAndLargeText() throws Exception {
        for(int width:new int[]{320,393})for(float scale:new float[]{1f,1.3f,2f}) {
            size(width,scale);
            try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()) {
                profile(c.get());View decor=c.get().getWindow().getDecorView();
                if (scale == 1.3f) {
                    JSONObject fixture = profileFixture(2);
                    fixture.getJSONObject("account_profile").getJSONObject("profile").put("nickname", "测试昵称".repeat(8));
                    cached(fixture);
                    decor.findViewWithTag("nav_3").performClick();
                }
                screenshot(decor,"personal-center-"+width+"-"+scale,width);
                assertTrue(decor.findViewWithTag("account_entry").getMeasuredHeight()>=48);assertTrue(copy(decor).contains("SVIP"));
                assertCompactAccountActions(decor);
                if (scale == 1.3f) {
                    TextView title = decor.findViewWithTag("profile_member_title");
                    assertTrue(title.getLineCount()>=1);assertEquals(title.length(),title.getLayout().getLineEnd(title.getLineCount()-1));
                }
                for(int i=0;i<4;i++)assertNotNull(decor.findViewWithTag("nav_"+i));
                if (scale == 2f) {
                    CardAppearance gold = cardAppearance(decor.findViewWithTag("membership_card"));
                    for (int tier = 0; tier < 2; tier++) {
                        profile(c.get(), tier);
                        screenshot(decor, "profile-tier-" + tier + "-" + width + "-large", width);
                        CardAppearance card = cardAppearance(decor.findViewWithTag("membership_card"));
                        assertEquals(gold.bounds(), card.bounds());
                        assertTrue(Math.abs(gold.face().left-card.face().left)<=1&&Math.abs(gold.face().top-card.face().top)<=1&&Math.abs(gold.face().right-card.face().right)<=1&&Math.abs(gold.face().bottom-card.face().bottom)<=1);
                    }
                }
            }
            cached(new JSONObject());
        }
    }
    private void assertCompactAccountActions(View decor){
        Rect edit=new Rect(),exit=new Rect(),names=new Rect();
        assertTrue(decor.findViewWithTag("account_entry").getGlobalVisibleRect(edit));assertTrue(decor.findViewWithTag("account_logout").getGlobalVisibleRect(exit));assertTrue(decor.findViewWithTag("profile_identity_names").getGlobalVisibleRect(names));
        assertEquals(edit.top,exit.top);assertEquals(edit.height(),exit.height());assertTrue("separate action touch regions",exit.left-edit.right>=8);assertFalse("account details must not overlap actions",Rect.intersects(names,edit)||Rect.intersects(names,exit));
        for(String tag:new String[]{"account_entry_label","account_logout_label"}){
            TextView label=decor.findViewWithTag(tag);assertEquals(label.length(),label.getLayout().getLineEnd(0));assertTrue("short horizontal capsule",label.getWidth()>label.getHeight());
            Bitmap pixels=Bitmap.createBitmap(label.getWidth(),label.getHeight(),Bitmap.Config.ARGB_8888);try{
                label.draw(new Canvas(pixels));int ink=label.getCurrentTextColor(),visible=0;
                for(int y=0;y<pixels.getHeight();y++)for(int x=0;x<pixels.getWidth();x++){int c=pixels.getPixel(x,y);if(Color.alpha(c)>240&&Math.abs(Color.red(c)-Color.red(ink))<20&&Math.abs(Color.green(c)-Color.green(ink))<20&&Math.abs(Color.blue(c)-Color.blue(ink))<20)visible++;}
                assertTrue("both account action labels must actually render",visible>8);
            }finally{pixels.recycle();}
        }
    }
    @Test public void cachedProfileReadsDoNotWaitForNetworkSerializationLock() throws Exception {
        java.lang.reflect.Field field=AccountClient.class.getDeclaredField("REQUEST_LOCK");field.setAccessible(true);
        Object requestLock=field.get(null);
        java.util.concurrent.ExecutorService reader=java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            synchronized(requestLock) {
                java.util.concurrent.Future<JSONObject> result=reader.submit(()->AccountClient.state(RuntimeEnvironment.getApplication()));
                assertNotNull(result.get(1,java.util.concurrent.TimeUnit.SECONDS));
            }
        } finally {reader.shutdownNow();}
    }
    @Test public void profileSaveRejectsChangedAccountBeforeSendingRequest() throws Exception {
        cached(new JSONObject("{\"account\":{\"email\":\"new@example.com\"}}"));
        try {
            AccountClient.saveProfile(RuntimeEnvironment.getApplication(),new JSONObject(),"old@example.com");
            fail("old profile draft was accepted for another account");
        } catch(IllegalStateException expected) {assertTrue(expected.getMessage().contains("账号已变化"));}
    }
    @Test public void longMetricsAndRouteNamesStayReadableWithLargeText() throws Exception {
        size(320,2f);java.lang.reflect.Field probe=ProbeRunner.class.getDeclaredField("snapshot");probe.setAccessible(true);Object previous=probe.get(null);try{probe.set(null,new ProbeRunner.Snapshot(new ProbeStats.Result("9999","9999","100.0","探测无响应"),"检测失败"));try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){View d=c.get().getWindow().getDecorView();screenshot(d,"compact-home-large-metrics",320);for(int i=0;i<3;i++){TextView value=d.findViewWithTag("metric_"+i);assertEquals(1,value.getLayout().getLineCount());assertEquals(0,value.getLayout().getEllipsisCount(0));}assertNotNull(d.findViewWithTag("home_route_selector"));}}finally{probe.set(null,previous);}
    }
}
