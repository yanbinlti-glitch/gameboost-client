package cn.xiaoduola.gameboost;

import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows=OrderTimelineTest.Paths.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class OrderTimelineTest {
    private final MembershipVisualTest fixture=new MembershipVisualTest();private Context c;
    private static final List<JSONObject> source=new CopyOnWriteArrayList<>();private static final List<String> queries=new CopyOnWriteArrayList<>();private static final AtomicInteger calls=new AtomicInteger();private static volatile boolean fail;private static CountDownLatch entered,release;
    @Implements(value=NetworkPaths.class,isInAndroidSdk=false) public static class Paths {
        @Implementation public static HttpURLConnection direct(Context c,URL url){return new HttpURLConnection(url){
            @Override public int getResponseCode(){String q=android.net.Uri.parse(url.toString()).getQueryParameter("search");queries.add(q==null?"":q);calls.incrementAndGet();if("first".equals(q)&&entered!=null){entered.countDown();try{release.await(3,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}}return fail?500:200;}
            @Override public InputStream getInputStream(){try{android.net.Uri uri=android.net.Uri.parse(url.toString());String query=uri.getQueryParameter("search"),before=uri.getQueryParameter("before");ArrayList<JSONObject> matches=new ArrayList<>();boolean started=before==null||before.isEmpty();for(JSONObject row:source){if(!started){if(row.getString("id").equals(before))started=true;continue;}if(query==null||query.isEmpty()||row.getString("id").contains(query))matches.add(row);}JSONArray result=new JSONArray();for(int i=0;i<Math.min(50,matches.size());i++)result.put(matches.get(i));boolean more=matches.size()>50;JSONObject data=new JSONObject().put("orders",result).put("has_more",more).put("next_cursor",more?result.getJSONObject(49).getString("id"):JSONObject.NULL);return new ByteArrayInputStream(data.toString().getBytes(StandardCharsets.UTF_8));}catch(Exception e){throw new AssertionError(e);}}
            @Override public InputStream getErrorStream(){return new ByteArrayInputStream("{\"error\":\"模拟读取失败\"}".getBytes(StandardCharsets.UTF_8));}
            @Override public void disconnect(){}@Override public boolean usingProxy(){return false;}@Override public void connect(){}
        };}
    }
    @Before public void setup()throws Exception{fixture.reset();c=RuntimeEnvironment.getApplication();JSONObject state=AccountClient.state(c);state.getJSONObject("account").put("access_token","fixture-access");ReflectionHelpers.setStaticField(AccountClient.class,"cached",state);c.getSharedPreferences("order_visibility",0).edit().clear().commit();source.clear();queries.clear();calls.set(0);fail=false;entered=null;release=null;}
    @After public void cleanup(){if(release!=null)release.countDown();fixture.restore();}
    private JSONObject row(String id,String when,int days)throws Exception{return new JSONObject().put("id",id).put("created_at",LocalDateTime.parse(when).toEpochSecond(ZoneOffset.ofHours(8))).put("tier",2).put("seconds",days*86400L).put("amount",0).put("status","redeemed").put("issued",1).put("type","activation").put("channel","activation");}
    private org.robolectric.android.controller.ActivityController<AccountActivity> open(){return Robolectric.buildActivity(AccountActivity.class,new Intent(c,AccountActivity.class).putExtra("page","orders")).create().start();}
    private OrderTimeline feed(AccountActivity a){return ReflectionHelpers.getField(a,"orderTimeline");}
    private EditText input(AccountActivity a){return a.root.findViewWithTag("orders_search");}
    private void populate(AccountActivity a,JSONArray rows)throws Exception{java.lang.reflect.Method m=AccountActivity.class.getDeclaredMethod("renderOrders",LinearLayout.class,String.class,JSONArray.class);m.setAccessible(true);m.invoke(a,ReflectionHelpers.getField(a,"currentList"),ReflectionHelpers.getField(a,"listOwner"),rows);}
    private void settle(AccountActivity a,java.util.function.BooleanSupplier done)throws Exception{long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);while(System.nanoTime()<until){Shadows.shadowOf(Looper.getMainLooper()).idle();if(done.getAsBoolean())return;Thread.sleep(5);}fail("order request did not settle");}
    private void layout(AccountActivity a,int width,int height){View root=a.getWindow().getDecorView();root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);NativeRender.prepare(root);}
    private void render(AccountActivity a,String name)throws Exception{layout(a,393,852);String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap image=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);NativeRender.draw(a.getWindow().getDecorView(),new Canvas(image));try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();}
    private int top(View v){int y=0;View item=v;while(item.getParent() instanceof View parent){y+=item.getTop()-parent.getScrollY();item=parent;}return y;}
    private String text(View v){String value=v instanceof TextView t?t.getText().toString():"";if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)value+="\n"+text(g.getChildAt(i));return value;}
    @Test public void groupsUseBeijingMonthsAndFoldWithoutDeletingRecords()throws Exception{
        JSONObject december=row("D","2026-12-01T00:00:00",30),november=row("N","2026-11-30T23:59:59",90);assertEquals("2026-12",OrderTimeline.month(december));assertEquals("unknown",OrderTimeline.month(new JSONObject()));
        try(var host=open()){AccountActivity a=host.get();populate(a,new JSONArray().put(november).put(december));View root=a.root;assertTrue(text(root).contains("2026年12月"));assertTrue(text(root).contains("2026年11月"));assertFalse(text(root).contains("加载更多订单"));root.findViewWithTag("orders_month_toggle_2026-12").performClick();assertNull(root.findViewWithTag("order_card_D"));assertNotNull(root.findViewWithTag("order_card_N"));assertEquals(2,feed(a).snapshot().length());root.findViewWithTag("orders_month_toggle_2026-12").performClick();assertNotNull(root.findViewWithTag("order_card_D"));root.findViewWithTag("orders_fold_all").performClick();assertNull(root.findViewWithTag("order_card_N"));root.findViewWithTag("orders_fold_all").performClick();assertNotNull(root.findViewWithTag("order_card_N"));}
    }
    @Test public void bottomScrollAutomaticallyContinuesAndKeepsAlreadyRenderedCards()throws Exception{
        for(int i=0;i<123;i++)source.add(row("R"+i,"2026-12-02T12:00:00",30).put("created_at",1796200000-i));
        try(var host=open()){AccountActivity a=host.get();layout(a,393,852);host.resume();settle(a,()->feed(a).snapshot().length()==50);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(1,calls.get());View first=a.root.findViewWithTag("order_card_R0");ScrollView scroll=(ScrollView)a.content.getParent();layout(a,393,852);scroll.fullScroll(View.FOCUS_DOWN);ReflectionHelpers.callInstanceMethod(scroll.getViewTreeObserver(),"dispatchOnScrollChanged");settle(a,()->feed(a).snapshot().length()==100);assertSame(first,a.root.findViewWithTag("order_card_R0"));layout(a,393,852);scroll.fullScroll(View.FOCUS_DOWN);ReflectionHelpers.callInstanceMethod(scroll.getViewTreeObserver(),"dispatchOnScrollChanged");settle(a,()->feed(a).snapshot().length()==123);assertEquals(3,calls.get());assertFalse(text(a.root).contains("加载更多订单"));assertTrue(text(a.root).contains("已显示全部订单"));}
    }
    @Test public void searchQueriesAllRecordsAndClearingRestoresNormalFeed()throws Exception{
        for(int i=0;i<75;i++)source.add(row("normal-"+i,"2026-12-02T12:00:00",30));source.add(row("older-target","2026-08-02T12:00:00",90));
        try(var host=open()){AccountActivity a=host.get();host.resume();settle(a,()->feed(a).snapshot().length()==50);input(a).setText("older-target");Shadows.shadowOf(Looper.getMainLooper()).idleFor(350,TimeUnit.MILLISECONDS);settle(a,()->feed(a).snapshot().length()==1);assertNotNull(a.root.findViewWithTag("order_card_older-target"));assertTrue(queries.contains("older-target"));a.root.findViewWithTag("orders_search_clear").performClick();Shadows.shadowOf(Looper.getMainLooper()).idleFor(350,TimeUnit.MILLISECONDS);settle(a,()->feed(a).snapshot().length()==50);assertEquals("",input(a).getText().toString());}
    }
    @Test public void changingSearchDiscardsLateResultsAndCoalescesToNewestQuery()throws Exception{
        source.add(row("first-result","2026-12-02T12:00:00",30));source.add(row("second-result","2026-11-02T12:00:00",30));entered=new CountDownLatch(1);release=new CountDownLatch(1);
        try(var host=open()){AccountActivity a=host.get();a.visible=true;input(a).setText("first");Shadows.shadowOf(Looper.getMainLooper()).idleFor(350,TimeUnit.MILLISECONDS);assertTrue(entered.await(2,TimeUnit.SECONDS));input(a).setText("second");Shadows.shadowOf(Looper.getMainLooper()).idleFor(350,TimeUnit.MILLISECONDS);release.countDown();settle(a,()->a.root.findViewWithTag("order_card_second-result")!=null);assertNull(a.root.findViewWithTag("order_card_first-result"));assertEquals(Arrays.asList("first","second"),queries);a.visible=false;}
    }
    @Test public void accountSwitchCannotPublishAnOldSearchResponse()throws Exception{
        source.add(row("first-private","2026-12-02T12:00:00",30));entered=new CountDownLatch(1);release=new CountDownLatch(1);
        try(var host=open()){AccountActivity a=host.get();a.visible=true;input(a).setText("first");Shadows.shadowOf(Looper.getMainLooper()).idleFor(350,TimeUnit.MILLISECONDS);assertTrue(entered.await(2,TimeUnit.SECONDS));ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","other@example.com")));release.countDown();a.worker.submit(()->{}).get(3,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();assertNull(a.root.findViewWithTag("order_card_first-private"));assertEquals(0,feed(a).snapshot().length());a.visible=false;}
    }
    @Test public void failedContinuationKeepsRowsAndOnlyRetriesAfterExplicitTap()throws Exception{
        for(int i=0;i<51;i++)source.add(row("R"+i,"2026-12-02T12:00:00",30).put("created_at",1796200000-i));
        try(var host=open()){AccountActivity a=host.get();host.resume();settle(a,()->feed(a).snapshot().length()==50);fail=true;layout(a,393,852);ScrollView scroll=(ScrollView)a.content.getParent();scroll.fullScroll(View.FOCUS_DOWN);ReflectionHelpers.callInstanceMethod(scroll.getViewTreeObserver(),"dispatchOnScrollChanged");settle(a,()->text(a.root).contains("读取中断"));assertEquals(50,feed(a).snapshot().length());fail=false;a.root.findViewWithTag("orders_load_status").performClick();settle(a,()->feed(a).snapshot().length()==51);}
    }
    @Test public void searchAndFoldStateSurviveRecreationForTheSameAccountOnly()throws Exception{
        Bundle saved=new Bundle();try(var host=open()){host.get().root.findViewWithTag("orders_fold_all").performClick();input(host.get()).setText("SVIP");host.get().onSaveInstanceState(saved);}
        try(var host=Robolectric.buildActivity(AccountActivity.class,new Intent(c,AccountActivity.class).putExtra("page","orders")).create(saved).start()){assertEquals("SVIP",input(host.get()).getText().toString());assertTrue((boolean)ReflectionHelpers.getField(feed(host.get()),"folded"));}
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","different@example.com")));
        try(var host=Robolectric.buildActivity(AccountActivity.class,new Intent(c,AccountActivity.class).putExtra("page","orders")).create(saved).start()){assertEquals("",input(host.get()).getText().toString());}
    }
    @Test public void searchCapsuleStaysAtBottomWithLargeTextAndReducedWindow()throws Exception{
        Configuration config=c.getResources().getConfiguration();config.fontScale=2;c.getResources().updateConfiguration(config,null);
        try(var host=open()){AccountActivity a=host.get();populate(a,new JSONArray().put(row("A","2026-12-02T12:00:00",30)));for(int height:new int[]{852,520}){layout(a,320,height);View bar=a.root.findViewWithTag("orders_search_bar");int top=top(bar);assertTrue(top+bar.getHeight()<=height);assertTrue(top>height/2);assertTrue(bar.getHeight()>=54);ScrollView scroll=(ScrollView)a.content.getParent();scroll.scrollTo(0,99999);assertEquals(top,top(bar));}}
    }
    @Test public void previewsUseExistingThemesCardsAndFloatingSearch()throws Exception{
        JSONArray rows=new JSONArray().put(row("D1","2026-12-03T10:20:00",30)).put(row("D2","2026-12-01T15:30:00",90)).put(row("N1","2026-11-21T10:20:00",30)).put(row("O1","2026-10-03T10:20:00",90));
        for(String theme:new String[]{"light","dark"}){ThemePalette.appearance(c,theme);try(var host=open()){AccountActivity a=host.get();populate(a,rows);render(a,"orders164-expanded-"+theme);a.root.findViewWithTag("orders_fold_all").performClick();render(a,"orders164-collapsed-"+theme);input(a).setText("2026年11月");Shadows.shadowOf(Looper.getMainLooper()).idleFor(350,TimeUnit.MILLISECONDS);populate(a,new JSONArray().put(rows.getJSONObject(2)));render(a,"orders164-search-"+theme);}}
    }
}
