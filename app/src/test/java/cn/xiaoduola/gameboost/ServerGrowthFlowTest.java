package cn.xiaoduola.gameboost;

import android.content.Context;
import android.app.Dialog;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import android.graphics.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows={ServerGrowthFlowTest.Paths.class,SessionPaymentTest.Store.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ServerGrowthFlowTest {
    static volatile JSONObject server;
    static volatile boolean reject,alreadyClaimed;
    static volatile long awardedSeconds;
    static AtomicInteger checks,claims;
    private final MembershipVisualTest fixture=new MembershipVisualTest();
    private Context context;private String owner;
    static JSONObject snapshot()throws Exception{
        return new JSONObject().put("authority","server").put("server_time",1800000000).put("experience",0).put("level",1)
            .put("remainder_ms",0).put("accelerated_ms",0).put("checkin_days",new JSONArray()).put("checked_today",false)
            .put("bonus_enabled",true).put("monthly",new JSONObject().put("period","2026-12").put("available_seconds",3600).put("claimed",false));
    }
    @Implements(value=NetworkPaths.class,isInAndroidSdk=false)
    public static class Paths {
        @Implementation public static HttpURLConnection direct(Context c,URL url){return new HttpURLConnection(url){
            String value="{}";int status=200;
            @Override public OutputStream getOutputStream(){return new ByteArrayOutputStream();}
            @Override public int getResponseCode()throws IOException{
                try{
                    if(url.getPath().endsWith("/check-in")){checks.incrementAndGet();server.put("experience",5).put("checked_today",true);}
                    if(url.getPath().endsWith("/monthly-claim")){
                        claims.incrementAndGet();if(reject){status=503;value="{\"error\":\"暂不可用\"}";return status;}
                        server.getJSONObject("monthly").put("available_seconds",0).put("claimed",true);
                    }
                    value=new JSONObject().put("growth",new JSONObject(server.toString())).put("membership",new JSONObject().put("tier",2).put("current_until",9999999999L)).toString();
                    if(url.getPath().endsWith("/monthly-claim"))value=new JSONObject(value).put("awarded_seconds",alreadyClaimed?0:awardedSeconds).put("already_claimed",alreadyClaimed).toString();
                    return status;
                }catch(Exception failure){throw new IOException(failure);}
            }
            @Override public InputStream getInputStream(){return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));}
            @Override public InputStream getErrorStream(){return getInputStream();}
            @Override public void connect(){}
            @Override public void disconnect(){}
            @Override public boolean usingProxy(){return false;}
        };}
    }
    @Before public void setup()throws Exception{
        fixture.reset();context=RuntimeEnvironment.getApplication();owner="growth-server-"+java.util.UUID.randomUUID()+"@example.com";
        server=snapshot();reject=false;alreadyClaimed=false;awardedSeconds=3600;checks=new AtomicInteger();claims=new AtomicInteger();
        AccountClient.save(context,new JSONObject().put("account",new JSONObject().put("email",owner).put("access_token","test-access"))
            .put("account_profile",new JSONObject().put("growth",server).put("membership",new JSONObject().put("tier",2))));
    }
    @After public void cleanup(){fixture.restore();}
    private void waitFor(MembershipActivity a)throws Exception{
        long end=System.nanoTime()+4_000_000_000L;
        do{Shadows.shadowOf(Looper.getMainLooper()).idle();if(!ReflectionHelpers.<Boolean>getField(a,"growthSubmitting"))return;Thread.sleep(5);}while(System.nanoTime()<end);
        fail("growth callback missing");
    }
    private void capture(View root,String name)throws Exception{
        String dir=System.getProperty("gb.qa.output");if(dir==null)return;
        root.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.AT_MOST));root.layout(0,0,393,root.getMeasuredHeight());NativeRender.prepare(root);
        Bitmap b=Bitmap.createBitmap(393,root.getHeight(),Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(b));
        try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();
    }
    @Test public void serverWinsWithoutErasingOldDeviceExperience()throws Exception{
        LocalGrowth.addAcceleration(context,owner,60*LocalGrowth.INTERVAL_MS);
        try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            MembershipActivity a=host.get();assertEquals("V1",((TextView)a.root.findViewWithTag("membership_growth_level")).getText().toString());
            assertEquals(300,LocalGrowth.read(context,owner).experience());capture(a.getWindow().getDecorView(),"member202-server-full");
        }
    }
    @Test public void checkInUsesServerOnceAndNeverShowsSuccessPopup()throws Exception{
        try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            MembershipActivity a=host.get();View check=a.root.findViewWithTag("membership_growth_action");check.performClick();check.performClick();waitFor(a);
            assertEquals(1,checks.get());assertEquals("今日已签",((TextView)check).getText().toString());assertFalse(check.isEnabled());
            assertNull(ReflectionHelpers.getField(a,"membershipPreview"));assertEquals(0,LocalGrowth.read(context,owner).experience());
            assertEquals(5,ServerGrowth.snapshot(context,owner).getLong("experience"));
        }
    }
    @Test public void monthlySuccessShowsZeroAndDisablesRepeatClaim()throws Exception{
        try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            MembershipActivity a=host.get();a.root.findViewWithTag("membership_growth_benefit_1").performClick();Dialog dialog=ReflectionHelpers.getField(a,"membershipPreview");
            TextView message=dialog.findViewById(android.R.id.message);assertTrue(message.getText().toString().contains("1小时（SVIP）"));capture(dialog.getWindow().getDecorView(),"member202-monthly-before");
            View claim=dialog.findViewById(android.R.id.button1);claim.performClick();claim.performClick();waitFor(a);
            assertEquals(1,claims.get());assertTrue(message.getText().toString().contains("0小时（SVIP）"));assertFalse(claim.isEnabled());
            assertEquals("已领取",((TextView)claim).getText().toString());
            Dialog success=ReflectionHelpers.getField(a,"membershipPreview");assertNotSame(dialog,success);assertFalse(dialog.isShowing());assertTrue(success.isShowing());
            assertTrue(((TextView)success.findViewById(android.R.id.message)).getText().toString().contains("已获得 1小时 SVIP 时长"));
            assertEquals("知道了",((TextView)success.findViewById(android.R.id.button1)).getText().toString());capture(success.getWindow().getDecorView(),"member205-monthly-success");
            success.findViewById(android.R.id.button1).performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();assertNull(ReflectionHelpers.getField(a,"membershipPreview"));
        }
        try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            host.get().root.findViewWithTag("membership_growth_benefit_1").performClick();Dialog dialog=ReflectionHelpers.getField(host.get(),"membershipPreview");assertFalse(dialog.findViewById(android.R.id.button1).isEnabled());
        }
    }
    @Test public void failedClaimRetainsAvailableTime()throws Exception{
        reject=true;
        try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            MembershipActivity a=host.get();a.root.findViewWithTag("membership_growth_benefit_1").performClick();Dialog dialog=ReflectionHelpers.getField(a,"membershipPreview");
            dialog.findViewById(android.R.id.button1).performClick();waitFor(a);assertEquals(3600,ServerGrowth.available(ServerGrowth.snapshot(context,owner)));assertTrue(dialog.findViewById(android.R.id.button1).isEnabled());
            assertSame(dialog,ReflectionHelpers.getField(a,"membershipPreview"));
        }
    }
    @Test public void monthlyPopupUsesActualServerAward()throws Exception{
        awardedSeconds=43200;
        try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            MembershipActivity a=host.get();a.root.findViewWithTag("membership_growth_benefit_1").performClick();Dialog dialog=ReflectionHelpers.getField(a,"membershipPreview");
            dialog.findViewById(android.R.id.button1).performClick();waitFor(a);
            Dialog result=ReflectionHelpers.getField(a,"membershipPreview");assertTrue(((TextView)result.findViewById(android.R.id.message)).getText().toString().contains("已获得 12小时 SVIP 时长"));
        }
    }
    @Test public void duplicateServerReceiptDoesNotClaimNewTime()throws Exception{
        alreadyClaimed=true;
        try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            MembershipActivity a=host.get();a.root.findViewWithTag("membership_growth_benefit_1").performClick();Dialog dialog=ReflectionHelpers.getField(a,"membershipPreview");
            dialog.findViewById(android.R.id.button1).performClick();waitFor(a);
            Dialog result=ReflectionHelpers.getField(a,"membershipPreview");String message=((TextView)result.findViewById(android.R.id.message)).getText().toString();
            assertTrue(message.contains("本月赠送时长已领取"));assertFalse(message.contains("已获得"));assertEquals(1,claims.get());
        }
    }
    @Test public void staleAccountReceiptCannotOverwriteNewAccount()throws Exception{
        JSONObject result=new JSONObject().put("growth",snapshot().put("experience",200).put("level",2));
        AccountClient.save(context,new JSONObject().put("account",new JSONObject().put("email","other@example.com")));
        AccountClient.cacheGrowthForAccount(context,owner,result);assertNull(AccountClient.state(context).optJSONObject("account_profile"));assertNull(ServerGrowth.snapshot(context,owner));
    }
    @Test public void invalidSnapshotsCannotForgeUiLevel()throws Exception{
        assertNull(ServerGrowth.parse(snapshot().put("level",6)));assertNull(ServerGrowth.parse(snapshot().put("experience",-1)));assertNull(ServerGrowth.parse(snapshot().put("remainder_ms",900000)));
        assertEquals("2天12小时",ServerGrowth.duration(216000));
    }
}
