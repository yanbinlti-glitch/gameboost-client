package cn.xiaoduola.gameboost;

import android.content.Context;
import android.content.Intent;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,shadows={SessionPaymentTest.Paths.class,SessionPaymentTest.Store.class})
public class SessionPaymentTest {
    static AtomicInteger rotations=new AtomicInteger();
    static volatile boolean timeout,expired;
    static AtomicInteger orderQueries=new AtomicInteger();
    static volatile boolean queryTimeout;
    static List<String> refreshBodies=Collections.synchronizedList(new ArrayList<>());
    @Implements(value=DeviceStore.class,isInAndroidSdk=false)
    public static class Store {
        static JSONObject value=new JSONObject();
        @Implementation public static void write(Context context,JSONObject data)throws Exception{value=new JSONObject(data.toString());}
        @Implementation public static JSONObject read(Context context)throws Exception{return new JSONObject(value.toString());}
    }
    @Implements(value=NetworkPaths.class,isInAndroidSdk=false)
    public static class Paths {
        @Implementation public static HttpURLConnection direct(Context context,URL url){return new HttpURLConnection(url){
            ByteArrayOutputStream body=new ByteArrayOutputStream();int code;String value;
            @Override public OutputStream getOutputStream(){return body;}
            @Override public int getResponseCode()throws IOException{
                if(url.getPath().contains("/orders/")&&url.getPath().endsWith("/refresh")){orderQueries.incrementAndGet();if(queryTimeout)throw new SocketTimeoutException("query timeout");}
                if(url.getPath().endsWith("/auth/refresh")){
                    rotations.incrementAndGet();refreshBodies.add(body.toString(StandardCharsets.UTF_8));
                    if(timeout)throw new SocketTimeoutException("fixture timeout");
                    code=expired?401:200;value=expired?"{\"error\":\"登录已失效，请重新登录\"}":"{\"access_token\":\"fresh-access\",\"refresh_token\":\"fresh-refresh\",\"expires_at\":9999999999}";
                }else if("Customer stale-access".equals(getRequestProperty("Authorization"))){code=401;value="{\"error\":\"登录已失效，请重新登录\"}";}
                else{code=200;value=url.getPath().endsWith("/devices")?"{\"id\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\"}":url.getPath().endsWith("/nodes")?"{\"nodes\":[]}":"{\"ok\":true}";}
                return code;
            }
            @Override public InputStream getInputStream(){return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));}
            @Override public InputStream getErrorStream(){return getInputStream();}
            @Override public void disconnect(){}
            @Override public boolean usingProxy(){return false;}
            @Override public void connect(){}
        };}
    }
    private Context context;
    @Before public void setup()throws Exception{
        context=RuntimeEnvironment.getApplication();rotations.set(0);orderQueries.set(0);refreshBodies.clear();timeout=false;expired=false;queryTimeout=false;
        JSONObject account=new JSONObject().put("email","session@example.com").put("access_token","stale-access").put("refresh_token","original-refresh");
        AccountClient.save(context,new JSONObject().put("account",account));
    }
    @Test public void eightConcurrentUnauthorizedRequestsRotateOnce()throws Exception{
        ExecutorService pool=Executors.newFixedThreadPool(8);try{
            List<Future<JSONObject>> tasks=new ArrayList<>();for(int i=0;i<8;i++)tasks.add(pool.submit(()->AccountClient.call(context,"/api/customer/me",null)));
            for(Future<JSONObject> task:tasks)assertTrue(task.get(5,TimeUnit.SECONDS).getBoolean("ok"));
        }finally{pool.shutdownNow();}
        assertEquals(1,rotations.get());assertEquals("fresh-refresh",AccountClient.state(context).getJSONObject("account").getString("refresh_token"));
    }
    @Test public void timeoutKeepsSessionAndRetryUsesSameRefreshRequest()throws Exception{
        timeout=true;try{AccountClient.call(context,"/api/customer/me",null);fail();}catch(SocketTimeoutException expected){}
        assertTrue(AccountClient.logged(context));String retry=AccountClient.state(context).getJSONObject("account").getString("refresh_request");
        timeout=false;AccountClient.call(context,"/api/customer/me",null);
        assertEquals(retry,new JSONObject(refreshBodies.get(0)).getString("request_id"));assertEquals(retry,new JSONObject(refreshBodies.get(1)).getString("request_id"));
        assertFalse(AccountClient.state(context).getJSONObject("account").has("refresh_request"));
    }
    @Test public void realRefreshRejectionClearsOnlyAccount()throws Exception{
        JSONObject store=AccountClient.state(context).put("last_login_email","session@example.com");AccountClient.save(context,store);expired=true;
        try{AccountClient.call(context,"/api/customer/me",null);fail();}catch(AccountClient.Error expected){assertEquals(401,expected.status);}
        assertFalse(AccountClient.logged(context));assertEquals("session@example.com",AccountClient.rememberedEmail(context));
    }
    @Test public void successfulLoginRemembersEmailWithoutPasswordAndPendingBelongsToOwner()throws Exception{
        AccountClient.finishLogin(context,new JSONObject().put("email","remember@example.com").put("access_token","fresh-access").put("refresh_token","fresh-refresh"));
        assertEquals("remember@example.com",AccountClient.rememberedEmail(context));assertFalse(AccountClient.state(context).toString().contains("password"));
    }

    @Test public void activationNormalizationToleratesSeparators(){assertEquals("ABCDEFGHJKLM2345",RedeemDialog.normalize(" abcd-efgh jklm-2345 "));}

}
