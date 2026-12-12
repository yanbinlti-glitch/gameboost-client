package cn.xiaoduola.gameboost;

import android.content.Context;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class LocalGrowthTest {
    private Context context;private String owner;
    @Before public void setup()throws Exception{context=RuntimeEnvironment.getApplication();owner="growth-"+UUID.randomUUID()+"@example.com";account(owner);}
    private void account(String email)throws Exception{ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email",email)));}
    @After public void cleanup(){ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());}
    private long at(String value){return Instant.parse(value).toEpochMilli();}
    @Test public void cumulativeThresholdsUseExactBoundariesAndStopAtLevelSix(){
        long[] xp={0,199,200,1499,1500,4499,4500,10799,10800,28799,28800,Long.MAX_VALUE};int[] levels={1,1,2,2,3,3,4,4,5,5,6,6};
        for(int i=0;i<xp.length;i++){var s=new LocalGrowth.State(xp[i],0,0,Long.MIN_VALUE,Collections.emptySet());assertEquals(levels[i],s.level());assertTrue(s.progress()>=0&&s.progress()<=1000);}
    }
    @Test public void checkInIsOncePerBeijingDayAndRejectsClockRollback()throws Exception{
        long before=at("2026-12-05T15:59:59Z"),after=before+1000;
        assertTrue(LocalGrowth.checkIn(context,owner,before).awarded());assertFalse(LocalGrowth.checkIn(context,owner,before).awarded());assertTrue(LocalGrowth.checkIn(context,owner,after).awarded());assertFalse(LocalGrowth.checkIn(context,owner,before).awarded());
        assertEquals(10,LocalGrowth.read(context,owner).experience());assertEquals(2,LocalGrowth.read(context,owner).days().size());
    }
    @Test public void accelerationKeepsFractionsAcrossSessionsAndAccountChanges()throws Exception{
        LocalGrowth.addAcceleration(context,owner,899999);assertEquals(0,LocalGrowth.read(context,owner).experience());LocalGrowth.addAcceleration(context,owner,1);assertEquals(5,LocalGrowth.read(context,owner).experience());
        LocalGrowth.addAcceleration(context,owner,2*LocalGrowth.INTERVAL_MS+123);assertEquals(15,LocalGrowth.read(context,owner).experience());assertEquals(123,LocalGrowth.read(context,owner).remainderMs());
        String other="other-"+owner;account(other);assertEquals(0,LocalGrowth.read(context,other).experience());try{LocalGrowth.checkIn(context,owner,System.currentTimeMillis());fail();}catch(java.io.IOException expected){}
        account(owner);assertEquals(15,LocalGrowth.read(context,owner).experience());assertEquals(123,LocalGrowth.read(context,owner).remainderMs());
    }
    @Test public void simultaneousCheckInCannotAwardTwiceOrOverwriteUsage()throws Exception{
        ExecutorService pool=Executors.newFixedThreadPool(4);long now=System.currentTimeMillis();List<Future<?>> futures=new ArrayList<>();
        try{for(int i=0;i<20;i++){futures.add(pool.submit(()->{try{LocalGrowth.checkIn(context,owner,now);LocalGrowth.addAcceleration(context,owner,45000);}catch(Exception e){throw new RuntimeException(e);}}));}for(Future<?> f:futures)f.get(3,TimeUnit.SECONDS);}finally{pool.shutdownNow();}
        assertEquals(10,LocalGrowth.read(context,owner).experience());assertEquals(900000,LocalGrowth.read(context,owner).acceleratedMs());
    }
    @Test public void monotonicSessionExcludesRecoveryStallsAndForeignAccounts(){
        AtomicLong written=new AtomicLong();var session=new LocalGrowth.Session(owner,written::addAndGet);
        session.sample(0,false,owner);session.sample(500,true,owner);session.sample(1500,true,owner);session.sample(2000,false,owner);assertEquals(1000,written.get());
        session.sample(3000,true,owner);session.sample(10000,true,owner);session.sample(11000,true,owner);session.sample(12000,true,"other");session.sample(13000,true,owner);session.sample(14000,true,owner);session.pause();session.sample(15000,true,owner);session.sample(16000,true,owner);session.close();session.close();session.sample(17000,true,owner);
        assertEquals(4000,written.get());
    }
    @Test public void checkpointsSurviveRecreationWithoutCountingTimeBetweenProcesses()throws Exception{
        var first=new LocalGrowth.Session(owner,millis->LocalGrowth.addAcceleration(context,owner,millis));for(int t=0;t<=10000;t+=500)first.sample(t,true,owner);assertEquals(10000,LocalGrowth.read(context,owner).remainderMs());
        var restarted=new LocalGrowth.Session(owner,millis->LocalGrowth.addAcceleration(context,owner,millis));restarted.sample(100000,true,owner);restarted.sample(101000,true,owner);restarted.close();assertEquals(11000,LocalGrowth.read(context,owner).remainderMs());
    }
    @Test public void failedCheckpointRetainsPendingWithoutDuplicatingOnRetry(){
        AtomicLong writes=new AtomicLong(),saved=new AtomicLong();var session=new LocalGrowth.Session(owner,millis->{if(writes.incrementAndGet()==1)throw new java.io.IOException("fixture");saved.addAndGet(millis);});
        for(int t=0;t<=10000;t+=500)session.sample(t,true,owner);session.close();assertEquals(10000,saved.get());assertEquals(2,writes.get());
    }
    @Test public void corruptedLocalDataDoesNotResetOrClaimASuccessfulReward()throws Exception{
        LocalGrowth.checkIn(context,owner,System.currentTimeMillis());java.io.File file=new java.io.File(context.getNoBackupFilesDir(),"member-growth/"+AccountCache.key(BuildConfig.PLATFORM_URL+"|"+owner)+".json");java.nio.file.Files.write(file.toPath(),"broken".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        try{LocalGrowth.checkIn(context,owner,System.currentTimeMillis());fail();}catch(java.io.IOException expected){}assertEquals("broken",new String(java.nio.file.Files.readAllBytes(file.toPath()),java.nio.charset.StandardCharsets.UTF_8));
    }
    @Test public void storageRuntimeFailureCannotBreakTheTunnelSampler(){
        var session=new LocalGrowth.Session(owner,millis->{throw new SecurityException("fixture");});for(int t=0;t<=10000;t+=500)session.sample(t,true,owner);session.close();
    }
    private JSONObject receipt(int tier,int days,int id)throws Exception{return new JSONObject().put("tier",tier).put("days",days).put("order_id",String.format(java.util.Locale.ROOT,"%032x",id));}
    private java.io.File growthFile(){return new java.io.File(context.getNoBackupFilesDir(),"member-growth/"+AccountCache.key(BuildConfig.PLATFORM_URL+"|"+owner)+".json");}
    @Test public void redemptionRatesAndReceiptsSurviveOtherGrowthWrites()throws Exception{
        assertEquals(6,LocalGrowth.recordRedemption(context,owner,receipt(1,3,1)));assertEquals(12,LocalGrowth.recordRedemption(context,owner,receipt(2,3,2)));assertEquals(18,LocalGrowth.read(context,owner).experience());
        LocalGrowth.checkIn(context,owner,System.currentTimeMillis());LocalGrowth.addAcceleration(context,owner,LocalGrowth.INTERVAL_MS+123);
        assertEquals(0,LocalGrowth.recordRedemption(context,owner,receipt(1,3,1)));assertEquals(0,LocalGrowth.recordRedemption(context,owner,receipt(2,3,2)));
        var state=LocalGrowth.read(context,owner);assertEquals(28,state.experience());assertEquals(123,state.remainderMs());assertEquals(2,state.redemptions().size());
    }
    @Test public void concurrentRedemptionAndCheckInCreditEachReceiptOnce()throws Exception{
        ExecutorService pool=Executors.newFixedThreadPool(4);List<Future<?>> tasks=new ArrayList<>();long now=System.currentTimeMillis();
        try{for(int i=0;i<12;i++)tasks.add(pool.submit(()->{try{LocalGrowth.recordRedemption(context,owner,receipt(1,30,7));LocalGrowth.checkIn(context,owner,now);}catch(Exception e){throw new RuntimeException(e);}}));for(Future<?> task:tasks)task.get(5,TimeUnit.SECONDS);}finally{pool.shutdownNow();}
        assertEquals(65,LocalGrowth.read(context,owner).experience());assertEquals(1,LocalGrowth.read(context,owner).redemptions().size());
    }
    @Test public void pendingReceiptRecoversAfterGrowthStorageFailureWithoutDoubleCredit()throws Exception{
        LocalGrowth.checkIn(context,owner,System.currentTimeMillis());java.io.File file=growthFile();byte[] previous=java.nio.file.Files.readAllBytes(file.toPath());java.nio.file.Files.write(file.toPath(),"broken".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        try{LocalGrowth.recordRedemption(context,owner,receipt(1,30,8));fail();}catch(java.io.IOException expected){}
        assertTrue(new java.io.File(file.getPath()+".pending").exists());java.nio.file.Files.write(file.toPath(),previous);
        assertEquals(65,LocalGrowth.read(context,owner).experience());assertEquals(65,LocalGrowth.read(context,owner).experience());assertEquals(0,LocalGrowth.recordRedemption(context,owner,receipt(1,30,8)));assertFalse(new java.io.File(file.getPath()+".pending").exists());
    }
    @Test public void malformedReceiptsCannotGrantExperience()throws Exception{
        JSONObject[] invalid={new JSONObject(),receipt(0,30,1),receipt(1,0,1),receipt(2,3651,1),receipt(1,1,1).put("days",1.5),receipt(1,30,1).put("order_id","missing"),receipt(1,30,1).put("days","30")};
        for(JSONObject response:invalid){try{LocalGrowth.recordRedemption(context,owner,response);fail();}catch(java.io.IOException expected){}}
        assertEquals(0,LocalGrowth.read(context,owner).experience());
    }
    @Test public void aConfirmedOldAccountReceiptNeverCreditsTheNewAccount()throws Exception{
        String other="other-"+owner;account(other);LocalGrowth.recordRedemption(context,owner,receipt(2,30,9));assertEquals(120,LocalGrowth.read(context,owner).experience());assertEquals(0,LocalGrowth.read(context,other).experience());
    }
    @Test public void oldGrowthSchemaMigratesWithoutLosingCheckInOrAcceleration()throws Exception{
        LocalGrowth.checkIn(context,owner,System.currentTimeMillis());LocalGrowth.addAcceleration(context,owner,123);java.io.File file=growthFile();JSONObject legacy=new JSONObject(new String(java.nio.file.Files.readAllBytes(file.toPath()),java.nio.charset.StandardCharsets.UTF_8));legacy.remove("redemptions");java.nio.file.Files.write(file.toPath(),legacy.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(60,LocalGrowth.recordRedemption(context,owner,receipt(1,30,10)));var state=LocalGrowth.read(context,owner);assertEquals(65,state.experience());assertEquals(123,state.remainderMs());assertTrue(state.checked(System.currentTimeMillis()));assertEquals(1,state.redemptions().size());
    }

}
