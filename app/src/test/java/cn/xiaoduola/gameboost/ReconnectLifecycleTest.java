package cn.xiaoduola.gameboost;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowNetwork;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Real AccountClient and Service lifecycle; storage and HTTP are controlled fixtures.
 * The companion Python/Go integration covers actual HTTP, grants and UDP data.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,instrumentedPackages={"cn.xiaoduola.gameboost"},
        shadows={ReconnectLifecycleTest.Storage.class,ReconnectLifecycleTest.Http.class})
public final class ReconnectLifecycleTest {
    private Context context;
    private static String active;
    private static int failedReleases;
    private static final List<String> events=new ArrayList<>();

    @Implements(value=DeviceStore.class,isInAndroidSdk=false)
    public static class Storage {
        static String disk="{}";
        @Implementation protected static JSONObject read(Context ignored) throws Exception {return new JSONObject(disk);}
        @Implementation protected static void write(Context ignored,JSONObject value) {disk=value.toString();}
    }
    @Implements(Network.class)
    public static class Http extends ShadowNetwork {
        @Implementation protected java.net.URLConnection openConnection(URL url,Proxy proxy) {
            return new HttpURLConnection(url) {
                final ByteArrayOutputStream request=new ByteArrayOutputStream();
                String reply;int status;
                @Override public java.io.OutputStream getOutputStream(){return request;}
                @Override public int getResponseCode() throws java.io.IOException {
                    try {
                        JSONObject body=new JSONObject(request.toString(StandardCharsets.UTF_8));
                        String generation=body.optString("generation");
                        if(url.getPath().endsWith("/disconnect")){
                            events.add("release:"+generation);
                            if(failedReleases-->0)throw new SocketTimeoutException("fixture lost disconnect");
                            if(generation.equals(active))active=null;
                            reply="{\"ok\":true}";return status=200;
                        }
                        if(url.getPath().endsWith("/connect")){
                            events.add("connect:"+generation);
                            if(active!=null&&!generation.equals(active)){
                                reply="{\"error\":\"old lease active\"}";return status=409;
                            }
                            active=generation;
                            reply=new JSONObject().put("transport","kcp").put("engine",DeviceClient.ENGINE).put("name","test")
                                .put("node_id","1".repeat(32)).put("generation",generation)
                                .put("endpoint","8.8.8.8:30000").put("address","10.78.0.2/32").put("dns","1.1.1.1")
                                .put("game_package",GameCatalog.ALL[0].packageName)
                                .put("expires_at",System.currentTimeMillis()/1000.0+300)
                                .put("kcp",new JSONObject().put("lease_id","2".repeat(32)).put("key","a".repeat(64)).put("mtu",1280)).toString();
                            return status=200;
                        }
                        throw new java.io.IOException("unexpected request");
                    }catch(org.json.JSONException error){throw new java.io.IOException(error);}
                }
                @Override public java.io.InputStream getInputStream(){return new ByteArrayInputStream(reply.getBytes(StandardCharsets.UTF_8));}
                @Override public java.io.InputStream getErrorStream(){return getInputStream();}
                @Override public void connect(){}
                @Override public void disconnect(){}
                @Override public boolean usingProxy(){return false;}
            };
        }
    }
    @Before public void reset() throws Exception {
        context=RuntimeEnvironment.getApplication();active=null;failedReleases=0;events.clear();Storage.disk="{}";
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",null);
        ReflectionHelpers.setStaticField(TunnelService.class,"instance",null);
        ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.IDLE,"idle",null,0));
        context.getSharedPreferences("prototype",0).edit().putString("account_node_id","1".repeat(32)).commit();
        ConnectivityManager cm=context.getSystemService(ConnectivityManager.class);
        var shadow=shadowOf(cm);shadow.clearAllNetworks();
        Network wifi=ShadowNetwork.newInstance(101);shadow.addNetwork(wifi,null);
        NetworkCapabilities caps=org.robolectric.shadows.ShadowNetworkCapabilities.newInstance();
        shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN);
        shadow.setNetworkCapabilities(wifi,caps);
        AccountClient.save(context,new JSONObject().put("account_device_id","3".repeat(32))
            .put("account",new JSONObject().put("access_token","fixture-token").put("refresh_token","fixture-refresh")));
    }
    private void connect(String generation) throws Exception {
        assertNotNull(AccountClient.route(context,GameCatalog.ALL[0],generation,false,()->true));
    }
    @Test public void forceKillThenReleaseTimeoutRetainsPredecessorAcrossAnotherProcessRestart() throws Exception {
        String old="a".repeat(32),next="b".repeat(32);
        connect(old);
        // OS process death loses every static cache; encrypted state survives.
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",null);
        failedReleases=1;
        AccountClient.Error error=assertThrows(AccountClient.Error.class,()->connect(next));
        assertEquals("lease_releasing",error.code);
        assertEquals(old,active);
        assertEquals(old,AccountClient.state(context).getJSONArray("lease_releases").getString(0));
        assertFalse(events.contains("connect:"+next));
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",null);
        connect(next);
        assertEquals(next,active);
        assertEquals(0,AccountClient.state(context).getJSONArray("lease_releases").length());
        AccountClient.disconnect(context,old);
        assertEquals(next,active);
        assertEquals(List.of("connect:"+old,"release:"+old,"release:"+old,"connect:"+next),events);
    }
    @Test public void stopServiceThenImmediatelyStartAgainPreservesGenerationAndDoesNotReportTimeout() throws Exception {
        String old="a".repeat(32),next="b".repeat(32);
        connect(old);
        ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.CONNECTED,"ready","coc",81));
        var controller=Robolectric.buildService(TunnelService.class).create();
        ReflectionHelpers.setField(controller.get(),"started",true);
        ReflectionHelpers.setField(controller.get(),"attempt",old);
        TunnelService.disconnect(context);
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(4);
        while(!ReflectionHelpers.<Boolean>getField(controller.get(),"localClosed")&&System.nanoTime()<deadline){
            shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(5);
        }
        assertTrue(ReflectionHelpers.<Boolean>getField(controller.get(),"localClosed"));
        controller.destroy();
        assertEquals(TunnelService.Phase.IDLE,TunnelService.status().phase);
        TunnelService.connect(context,GameCatalog.ALL[0]);
        assertEquals(TunnelService.Phase.CONNECTING,TunnelService.status().phase);
        connect(next);
        assertEquals(next,active);
        AccountClient.disconnect(context,old);
        assertEquals(next,active);
        assertTrue(events.indexOf("release:"+old)<events.indexOf("connect:"+next));
        ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.IDLE,"idle",null,0));
    }
}
