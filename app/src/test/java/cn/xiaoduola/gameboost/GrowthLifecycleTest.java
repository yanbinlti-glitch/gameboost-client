package cn.xiaoduola.gameboost;

import android.content.Context;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** Real Service tick and stop, with the existing native/probe fixture. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,shadows=WarmupLifecycleTest.NativeTunnel.class)
public class GrowthLifecycleTest {
    private WarmupLifecycleTest fixture;private TunnelService service;private Context context;private String owner;
    @Before public void setup()throws Exception{
        fixture=new WarmupLifecycleTest();fixture.setup();service=ReflectionHelpers.getField(fixture,"service");context=RuntimeEnvironment.getApplication();owner="growth-lifecycle-"+java.util.UUID.randomUUID()+"@example.com";
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email",owner)));
        ReflectionHelpers.setField(service,"lastReportAt",Long.MAX_VALUE);
        ReflectionHelpers.setField(service,"growthSession",new LocalGrowth.Session(owner,millis->LocalGrowth.addAcceleration(context,owner,millis)));
    }
    @After public void cleanup()throws Exception{fixture.cleanup();ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());}
    private void tick(){ReflectionHelpers.callInstanceMethod(fixture,"tick");}
    private void advance(long millis){ReflectionHelpers.callInstanceMethod(fixture,"advance",ReflectionHelpers.ClassParameter.from(long.class,millis));}
    private void ready(){WarmupLifecycleTest.NativeTunnel.ready=true;tick();advance(1500);ReflectionHelpers.callInstanceMethod(fixture,"replies",ReflectionHelpers.ClassParameter.from(boolean.class,true));tick();assertEquals(TunnelService.Phase.CONNECTED,TunnelService.status().phase);}
    @Test public void onlyHealthyPostWarmupTimeCountsAndStopFlushesOnce()throws Exception{
        tick();advance(2000);tick();ready();assertEquals(0,LocalGrowth.read(context,owner).acceleratedMs());
        advance(500);tick();WarmupLifecycleTest.NativeTunnel.ready=false;advance(500);tick();advance(10000);tick();WarmupLifecycleTest.NativeTunnel.ready=true;advance(500);tick();advance(1000);tick();
        ReflectionHelpers.callInstanceMethod(fixture,"stop");assertEquals(1500,LocalGrowth.read(context,owner).acceleratedMs());advance(1000);tick();assertEquals(1500,LocalGrowth.read(context,owner).acceleratedMs());
    }
    @Test public void switchingAccountCannotTransferConnectionExperience()throws Exception{
        ready();advance(1000);tick();String other="other-"+owner;ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email",other)));advance(1000);tick();advance(1000);tick();
        ReflectionHelpers.callInstanceMethod(fixture,"stop");assertEquals(1000,LocalGrowth.read(context,owner).acceleratedMs());assertEquals(0,LocalGrowth.read(context,other).acceleratedMs());
    }
}
