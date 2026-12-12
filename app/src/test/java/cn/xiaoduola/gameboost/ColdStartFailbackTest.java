package cn.xiaoduola.gameboost;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public final class ColdStartFailbackTest {
    private static JSONObject entry(String ip,String kind) throws Exception {
        return new JSONObject().put("ipv4",ip).put("port",30000).put("kind",kind);
    }
    private static JSONObject lease() throws Exception {
        return new JSONObject().put("transport","kcp").put("name","冷启动测试")
                .put("endpoint","8.8.8.8:30000").put("direct_endpoint","1.1.1.1:30000")
                .put("address","10.78.0.2/32").put("dns","1.1.1.1").put("relay_configured",true)
                .put("game_package",GameCatalog.ALL[0].packageName)
                .put("expires_at",System.currentTimeMillis()/1000.0+300)
                .put("kcp",new JSONObject().put("lease_id","1".repeat(32)).put("key","a".repeat(64)).put("mtu",1280));
    }
    static DeviceClient.Route route() throws Exception {
        return new DeviceClient.Route(lease().put("wait_for_load",true)
                .put("endpoints",new JSONArray().put(entry("8.8.8.8","relay"))
                        .put(entry("9.9.9.9","relay")).put(entry("1.1.1.1","direct"))),GameCatalog.ALL[0]);
    }
    private static KcpTunnel.Phoenix policy(DeviceClient.Route route) {
        var state=new KcpTunnel.Phoenix(route.endpoints);
        state.relayConfigured=route.relayConfigured; state.directEndpoint=route.directEndpoint;
        return state;
    }
    @Test public void recoverySuccessIsNotSuppressedByEarlierSuccessWithinThirtySeconds() {
        java.util.Map<String,Long> times=new java.util.HashMap<>();
        assertTrue(TunnelService.recordIngressReport(times,"lease","8.8.8.8:30000",true,100));
        assertTrue(TunnelService.recordIngressReport(times,"lease","8.8.8.8:30000",false,6000));
        assertTrue(TunnelService.recordIngressReport(times,"lease","8.8.8.8:30000",true,9000));
        assertFalse(TunnelService.recordIngressReport(times,"lease","8.8.8.8:30000",true,9100));
    }
    @Test public void legacySplitPoolIsMergedWithoutReadyReceiptFiltering() throws Exception {
        var route=new DeviceClient.Route(lease().put("endpoints",new JSONArray().put(entry("1.1.1.1","relay")))
                .put("relay_candidates",new JSONArray().put(entry("8.8.8.8","relay")).put(entry("9.9.9.9","relay"))),
                GameCatalog.ALL[0]);
        assertEquals(List.of("direct","relay","relay"),route.endpoints.stream().map(item -> item.kind).toList());
        assertEquals(3,route.endpoints.size());
        assertEquals("1.1.1.1:30000",policy(route).begin(0,100).address());
        assertEquals(3,route.endpoints.size());
    }
    @Test public void directGets4500MillisecondsBeforeTryingRelaysInOrder() throws Exception {
        var route=route(); var state=policy(route);
        assertSame(route.endpoints.get(0),state.begin(0,100));
        assertFalse(state.timedOut(0,4599,-1)); assertTrue(state.timedOut(0,4600,-1));
        assertSame(route.endpoints.get(1),state.advance(0,4600,new long[]{-1,-1}));
        state.begin(0,4600);
        assertFalse(state.timedOut(0,9099,-1)); assertTrue(state.timedOut(0,9100,-1));
        assertSame(route.endpoints.get(2),state.advance(0,9100,new long[]{-1,-1}));
        state.begin(0,9100);
        assertEquals("加速稳定 · 中转护航",state.description(new long[]{0,-1}));
        assertEquals(3,route.endpoints.size());
    }
    @Test public void warmupCannotProbeRelaysAndGraceStartsOnlyAtConnected() throws Exception {
        var route=route(); var state=policy(route); state.begin(0,0);
        assertEquals("加速稳定 · 通道优化中",state.description(new long[]{0,-1}));
        assertTrue(state.probesDue(0,30000,new long[]{0,-1}).isEmpty());
        state.connected(31000);
        state.update(route.endpoints); state.connected(39000); // Renewals cannot restart the grace.
        assertTrue(state.probesDue(0,42999,new long[]{0,-1}).isEmpty());
        assertEquals(route.endpoints.subList(1,3),state.probesDue(0,43000,new long[]{0,-1}));
        assertSame(route.endpoints.get(0),state.slots[0].endpoint); // Probing never changes the live path.
        state.returned(0,route.endpoints.get(2),43100); // Only a verified Ready promotes it.
        assertEquals("加速稳定 · 中转护航",state.description(new long[]{0,-1}));
        assertTrue(state.probesDue(0,100000,new long[]{0,-1}).isEmpty());
    }
    @Test public void failedColdRoundsBackOff15Then30Then60WithoutRenewalReset() throws Exception {
        var route=route(); var state=policy(route);
        state.begin(0,0); state.connected(0);
        for (long at:new long[]{12000,27000,57000,117000,177000}) {
            state.update(route.endpoints);
            assertTrue(state.probesDue(0,at-1,new long[]{0,-1}).isEmpty());
            assertEquals(route.endpoints.subList(1,3),state.probesDue(0,at,new long[]{0,-1}));
            assertSame(route.endpoints.get(0),state.slots[0].endpoint);
        }
    }
    @Test public void authenticatedRelayFailureAt5500ShowsPhoenixAndRecoversAfter15Seconds() throws Exception {
        var route=route(); var state=policy(route);
        state.begin(0,0); state.connected(0);
        var relay=route.endpoints.get(2); state.returned(0,relay,12100);
        assertEquals("加速稳定 · 中转护航",state.description(new long[]{0,-1}));
        assertFalse(state.timedOut(0,17599,5499)); assertTrue(state.timedOut(0,17600,5500));
        assertSame(route.endpoints.get(0),state.advance(0,17600,new long[]{5500,-1}));
        state.begin(0,17600);
        assertEquals("不死鸟护航 · 已直连落地",state.description(new long[]{0,-1}));
        assertTrue(state.probesDue(0,17600,new long[]{0,-1}).isEmpty());
        assertTrue(state.probesDue(0,32599,new long[]{0,-1}).isEmpty());
        assertEquals(route.endpoints.subList(1,3),state.probesDue(0,32600,new long[]{0,-1}));
        state.returned(0,route.endpoints.get(1),32700);
        assertEquals("加速稳定 · 中转护航",state.description(new long[]{0,-1}));
    }
    @Test public void mixedSlotsKeepTheirOwnGraceAndHealthyRelaysAreEqual() throws Exception {
        var route=route(); var state=policy(route);
        state.begin(0,0); state.begin(1,0); state.connected(1000);
        state.returned(1,route.endpoints.get(2),2000);
        assertEquals("加速稳定 · 通道优化中",state.description(new long[]{0,0}));
        assertTrue(state.probesDue(0,12999,new long[]{0,0}).isEmpty());
        assertEquals(route.endpoints.subList(1,3),state.probesDue(0,13000,new long[]{0,0}));
        assertTrue(state.probesDue(1,13000,new long[]{0,0}).isEmpty());
        state.returned(0,route.endpoints.get(1),13100);
        assertEquals("加速稳定 · 中转护航 · 双通道",state.description(new long[]{0,0}));
        assertTrue(state.probesDue(1,90000,new long[]{0,0}).isEmpty());
        assertSame(route.endpoints.get(2),state.slots[1].endpoint);
    }
    @Test public void authoritativeRevocationStopsProbingButKeepsAuthenticatedDirectSocket() throws Exception {
        var route=route(); var state=policy(route);
        state.begin(0,0); state.connected(0);
        state.update(List.of(route.endpoints.get(0)));
        assertTrue(state.probesDue(0,13000,new long[]{0,-1}).isEmpty());
        assertSame(route.endpoints.get(0),state.slots[0].endpoint);
    }
    @Test public void actualSocketAddressOverridesStaleRelayKind() {
        var relay=new DeviceClient.Endpoint("8.8.8.8",30000,"relay","relay");
        var state=new KcpTunnel.Phoenix(List.of(relay));
        state.begin(0,0); state.directEndpoint="1.1.1.1:30000";
        state.slots[0].remoteAddress=state.directEndpoint; state.connected(100);
        assertEquals("加速稳定 · 通道优化中",state.description(new long[]{0,-1}));
        assertTrue(state.probesDue(0,12099,new long[]{0,-1}).isEmpty());
        assertEquals(List.of(relay),state.probesDue(0,12100,new long[]{0,-1}));
    }
    @Test public void lateSecondPhysicalNetworkStillStartsDirectAndGetsItsOwn4500Budget() throws Exception {
        var route=route(); var state=policy(route);
        state.begin(0,0); state.observe(0,0); state.connected(2500);
        assertSame(route.endpoints.get(0),state.begin(1,3000));
        assertFalse(state.timedOut(1,7499,-1)); assertTrue(state.timedOut(1,7500,-1));
        assertSame(route.endpoints.get(1),state.advance(1,7500,new long[]{0,-1}));
        assertTrue(state.probesDue(0,14499,new long[]{0,-1}).isEmpty());
        assertEquals(route.endpoints.subList(1,3),state.probesDue(0,14500,new long[]{0,-1}));
    }
}
