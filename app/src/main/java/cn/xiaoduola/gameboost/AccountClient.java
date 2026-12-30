package cn.xiaoduola.gameboost;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** Customer tokens are independent of operator cookies and node credentials. */
final class AccountClient {
    static final String TERMS="2026-11-04";
    private static volatile JSONObject cached;
    // Single-flight credential gate. Every authenticated call re-reads credentials
    // after entering, so concurrent 401s reuse the first successful rotation.
    // Keep the persisted request ID across IO failures: server rotation is retry-safe.
    private static final Object REQUEST_LOCK=new Object();
    static final class Error extends Exception {
        final int status;
        final String code;
        Error(int status,String message){this(status,message,"");}
        Error(int status,String message,String code){super(message);this.status=status;this.code=code;}
        boolean authorizationEnded(){
            if(status!=401 && status!=403)return false;
            String message=getMessage();
            return "请先登录账号".equals(message) || "请重新登录账号".equals(message)
                    || "登录已失效".equals(message) || "登录已失效，请重新登录".equals(message)
                    || "设备授权已撤销".equals(message) || "此设备授权已撤销，请重新登录".equals(message)
                    || "设备授权无效".equals(message) || "设备与当前登录会话不匹配".equals(message);
        }
    }
    static synchronized JSONObject state(Context context){
        if(cached==null)try{cached=DeviceStore.read(context);}catch(Exception ignored){cached=new JSONObject();}
        try{return new JSONObject(cached.toString());}catch(Exception ignored){return new JSONObject();}
    }
    static synchronized void save(Context context,JSONObject value)throws Exception{DeviceStore.write(context,value);cached=new JSONObject(value.toString());}
    static String rememberedEmail(Context context){return state(context).optString("last_login_email","");}
    static boolean logged(Context context){return state(context).optJSONObject("account")!=null;}
    static String email(Context context){JSONObject a=state(context).optJSONObject("account");return a==null?"未登录":a.optString("email","已登录");}
    static String selected(Context context){return context.getSharedPreferences("prototype",Context.MODE_PRIVATE).getString("account_node_id","");}
    static JSONObject data(Object... values)throws Exception{JSONObject r=new JSONObject();for(int i=0;i<values.length;i+=2)r.put((String)values[i],values[i+1]);return r;}
    private static JSONObject raw(Context context,String path,JSONObject data,String token)throws Exception{
        return raw(context,path,data,token,null);
    }
    private static JSONObject raw(Context context,String path,JSONObject data,String token,android.net.Network network)throws Exception{
        if(!path.startsWith("/api/customer/")&&!path.equals(DeviceClient.INGRESS_REPORT))throw new IllegalArgumentException("接口路径无效");
        java.net.URL url=new URI(DeviceClient.platform(BuildConfig.PLATFORM_URL)+path).toURL();
        HttpURLConnection http=network==null?NetworkPaths.direct(context,url)
                :(HttpURLConnection)network.openConnection(url,java.net.Proxy.NO_PROXY);
        boolean connecting=path.equals("/api/customer/connect");
        boolean cleanup=path.equals("/api/customer/disconnect")||path.equals("/api/customer/connection-status")
                ||path.equals("/api/customer/connection-events")||path.equals("/api/customer/capabilities")
                ||path.equals(DeviceClient.INGRESS_REPORT)||path.startsWith("/api/customer/lease-status?");
        http.setConnectTimeout(connecting?4000:cleanup?2000:10000);
        http.setReadTimeout(connecting?6000:cleanup?2500:15000);
        http.setInstanceFollowRedirects(false);http.setRequestProperty("Accept","application/json");
        if(token!=null)http.setRequestProperty("Authorization","Customer "+token);
        try{
            if(data!=null){byte[] bytes=data.toString().getBytes(StandardCharsets.UTF_8);http.setRequestMethod("POST");http.setDoOutput(true);http.setRequestProperty("Content-Type","application/json");http.setFixedLengthStreamingMode(bytes.length);try(java.io.OutputStream out=http.getOutputStream()){out.write(bytes);}}
            int code=http.getResponseCode();InputStream stream=code>=400?http.getErrorStream():http.getInputStream();
            if(stream==null)throw new Error(code,"平台暂不可用");JSONObject result;
            try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){
                int limit=path.equals("/api/customer/bootstrap")?4*1024*1024:path.startsWith("/api/customer/support")?262144:path.equals("/api/customer/me?profile=1")||path.equals("/api/customer/profile")?131072:65536;
                byte[] block=new byte[2048];int n;while((n=in.read(block))!=-1){if(out.size()+n>limit)throw new Error(code,"平台响应过大");out.write(block,0,n);}result=new JSONObject(out.toString("UTF-8"));
            }
            if(code==404&&path.startsWith("/api/customer/auth/"))throw new Error(code,"主平台暂不支持账号功能，请先升级主平台和节点");
            if(code<200||code>=300)throw new Error(code,result.optString("error","请求未完成，请稍后重试"),result.optString("code"));return result;
        }finally{http.disconnect();}
    }
    static void sendIngress(Context context,android.net.Network network,String access,JSONObject payload)throws Exception{
        raw(context,DeviceClient.INGRESS_REPORT,payload,access,network);
    }
    static JSONObject leaseStatus(Context context,String lease)throws Exception{
        if (!lease.matches("[0-9a-f]{32}")) throw new IllegalArgumentException("连接授权无效");
        JSONObject account=state(context).optJSONObject("account");
        if (account==null) throw new Error(401,"请先登录账号");
        String path="/api/customer/lease-status?lease_id="+lease;
        try {
            return raw(context,path,null,account.getString("access_token"));
        } catch (Error error) {
            if (error.status!=401) throw error;
            return call(context,path,null);
        }
    }
    static JSONObject callForAccount(Context context,String expected,String path,JSONObject data)throws Exception{synchronized(REQUEST_LOCK){
        if(!expected.equals(email(context)))throw new Error(401,"账号已切换，请重新打开当前页面");
        return call(context,path,data);
    }}
    static byte[] attachment(Context context,String expected,long id)throws Exception{
        return supportTransfer(context,expected,"/api/customer/support/attachments/"+id,null,null);
    }
    static JSONObject sendAttachment(Context context,String expected,String rid,String name,byte[] bytes)throws Exception{
        if(bytes.length==0||bytes.length>2*1024*1024)throw new java.io.IOException("附件须小于 2 MiB");
        String boundary="gb"+java.util.UUID.randomUUID().toString().replace("-","");java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
        String clean=name.replaceAll("[^\\p{L}\\p{N} .()_-]","_");if(clean.length()>120)clean=clean.substring(0,120);
        String head="--"+boundary+"\r\nContent-Disposition: form-data; name=\"request_id\"\r\n\r\n"+rid+"\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"body\"\r\n\r\n【附件】"+clean+"\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\""+clean+"\"\r\nContent-Type: application/octet-stream\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.UTF_8));out.write(bytes);out.write(("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8));
        return new JSONObject(new String(supportTransfer(context,expected,"/api/customer/support/attachment",out.toByteArray(),"multipart/form-data; boundary="+boundary),StandardCharsets.UTF_8));
    }
    private static byte[] supportTransfer(Context context,String expected,String path,byte[] payload,String type)throws Exception{
        String access;synchronized(REQUEST_LOCK){
        if(!expected.equals(email(context)))throw new Error(401,"账号已切换");
        // Uses the existing single-flight refresh protocol before the binary request.
        call(context,"/api/customer/me",null);access=state(context).getJSONObject("account").getString("access_token");}
        java.net.URL url=new URI(DeviceClient.platform(BuildConfig.PLATFORM_URL)+path).toURL();
        HttpURLConnection http=NetworkPaths.direct(context,url);http.setConnectTimeout(10000);http.setReadTimeout(20000);http.setInstanceFollowRedirects(false);
        http.setRequestProperty("Authorization","Customer "+access);
        try{
            if(payload!=null){http.setRequestMethod("POST");http.setDoOutput(true);http.setRequestProperty("Content-Type",type);http.setFixedLengthStreamingMode(payload.length);try(java.io.OutputStream out=http.getOutputStream()){for(int offset=0;offset<payload.length;offset+=65536){if(!expected.equals(email(context)))throw new Error(401,"账号已切换");out.write(payload,offset,Math.min(65536,payload.length-offset));}}}
            int status=http.getResponseCode();InputStream stream=status>=400?http.getErrorStream():http.getInputStream();if(stream==null)throw new Error(status,"附件请求未完成");
            try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] block=new byte[8192];int n;while((n=in.read(block))!=-1){if(out.size()+n>2*1024*1024)throw new java.io.IOException("附件超过大小上限");out.write(block,0,n);}if(status<200||status>=300){String error="附件请求未完成";try{error=new JSONObject(out.toString("UTF-8")).optString("error",error);}catch(Exception ignored){}throw new Error(status,error);}return out.toByteArray();}
        }finally{http.disconnect();}
    }
    static JSONObject call(Context context,String path,JSONObject data)throws Exception{
        return call(context,path,data,null);
    }
    private static JSONObject call(Context context,String path,JSONObject data,android.net.Network network)throws Exception{synchronized(REQUEST_LOCK){
        JSONObject store=state(context),account=store.optJSONObject("account");boolean auth=!path.startsWith("/api/customer/auth/")&&!path.equals("/api/customer/capabilities")&&(!path.equals("/api/customer/bootstrap")||account!=null);
        if(auth&&account==null)throw new Error(401,"请先登录账号");
        try{return raw(context,path,data,auth?account.getString("access_token"):null,network);}catch(Error error){
            if(error.status!=401||!auth)throw error;JSONObject fresh;
            String refreshRequest=account.optString("refresh_request");
            if(refreshRequest.isEmpty()){
                refreshRequest=java.util.UUID.randomUUID().toString().replace("-","");
                account.put("refresh_request",refreshRequest);
                save(context,store);
            }
            try{fresh=raw(context,"/api/customer/auth/refresh",
                    data("refresh_token",account.getString("refresh_token"),"request_id",refreshRequest),null,network);}
            catch(Error expired){
                if(expired.status==401 && expired.authorizationEnded()){
                    store.remove("account");
                    save(context,store);
                }
                throw expired;
            }
            account.put("access_token",fresh.getString("access_token")).put("refresh_token",fresh.getString("refresh_token")).put("expires_at",fresh.getDouble("expires_at"));
            account.remove("refresh_request");
            save(context,store);
            return raw(context,path,data,account.getString("access_token"),network);
        }
    }}
    static void finishLogin(Context context,JSONObject account)throws Exception{synchronized(REQUEST_LOCK){
        JSONObject store=state(context);
        JSONObject previous=store.optJSONObject("account");
        if(previous==null||!previous.optString("refresh_token").equals(account.optString("refresh_token")))clearLease(store);
        store.remove("account_profile");store.put("account",account).put("last_login_email",account.optString("email",""));save(context,store);
        String identity=DeviceIdentity.prepare(store);save(context,store);
        JSONObject metadata = deviceMetadata(context);
        metadata.put("name", metadata.getString("model"));
        metadata.put("public_key", identity);
        JSONObject registered = call(context, "/api/customer/devices", metadata);
        store = state(context);
        store.put("account_device_id", registered.getString("id"));
        save(context, store);
        profile(context);selectDefault(context);
    }}
    static JSONObject profile(Context context)throws Exception{synchronized(REQUEST_LOCK){JSONObject profile=call(context,"/api/customer/me?profile=1",null),store=state(context);store.put("account_profile",profile);save(context,store);return profile;}}
    static JSONObject profileForAccount(Context context,String expected)throws Exception{synchronized(REQUEST_LOCK){
        if(!expected.equals(email(context).trim().toLowerCase(java.util.Locale.ROOT)))throw new Error(401,"账号已切换，请重新打开当前页面");
        return profile(context);
    }}
    static JSONObject growthAction(Context context,String expected,String action,JSONObject data)throws Exception{synchronized(REQUEST_LOCK){
        if(!action.equals("check-in")&&!action.equals("monthly-claim"))throw new IllegalArgumentException("成长操作无效");
        JSONObject result=callForAccount(context,expected,"/api/customer/growth/"+action,data);
        cacheGrowthForAccount(context,expected,result);return result;
    }}
    static void cacheGrowthForAccount(Context context,String expected,JSONObject result)throws Exception{synchronized(REQUEST_LOCK){
        if(!expected.equals(email(context)))return;
        JSONObject growth=result.optJSONObject("growth");if(ServerGrowth.parse(growth)==null)return;
        JSONObject store=state(context),profile=store.optJSONObject("account_profile");if(profile==null)profile=new JSONObject();
        profile.put("growth",new JSONObject(growth.toString()));
        JSONObject membership=result.optJSONObject("membership");if(membership!=null)profile.put("membership",membership);
        store.put("account_profile",profile);save(context,store);
    }}
    static JSONObject deviceProfile(Context context, String expectedEmail) throws Exception {
        synchronized (REQUEST_LOCK) {
            JSONObject store = requireDeviceAccount(context, expectedEmail);
            String localId = store.optString("account_device_id");
            JSONObject profile = profile(context);
            JSONObject local = findDevice(profile, localId);
            if (local != null && local.optInt("enabled") == 1 && (local.isNull("model") || local.isNull("device_type"))) {
                JSONObject response = call(context, devicePath(localId, "metadata"), deviceMetadata(context));
                JSONObject updated = response.getJSONObject("device");
                mergeDevice(local, updated);
                store = state(context);
                store.put("account_profile", profile);
                save(context, store);
            }
            return profile;
        }
    }

    static JSONObject renameDevice(Context context, String expectedEmail, String localId,
                                   String targetId, String customName) throws Exception {
        synchronized (REQUEST_LOCK) {
            JSONObject store = requireDeviceAccount(context, expectedEmail);
            if (!localId.equals(store.optString("account_device_id"))) {
                throw new IllegalStateException("本机设备已变化，请重新打开设备详情");
            }
            JSONObject response;
            try {
                response = call(context, devicePath(targetId, "name"),
                        data("custom_name", customName == null ? JSONObject.NULL : customName));
            } catch (java.io.IOException failure) {
                throw new IllegalStateException("名称保存结果待核对，请返回设备中心刷新", failure);
            }
            JSONObject updated = response.getJSONObject("device");
            try {
                store = state(context);
                JSONObject profile = store.optJSONObject("account_profile");
                JSONObject cachedDevice = findDevice(profile, targetId);
                if (cachedDevice != null) {
                    mergeDevice(cachedDevice, updated);
                    save(context, store);
                }
            } catch (Exception failure) {
                throw new IllegalStateException("名称已保存，请返回设备中心刷新", failure);
            }
            return updated;
        }
    }

    private static JSONObject requireDeviceAccount(Context context, String expectedEmail) {
        JSONObject store = state(context);
        JSONObject account = store.optJSONObject("account");
        if (account == null || expectedEmail.isEmpty() || !expectedEmail.equalsIgnoreCase(account.optString("email"))) {
            throw new IllegalStateException("账号已变化，请重新打开设备中心");
        }
        return store;
    }

    private static JSONObject deviceMetadata(Context context) throws Exception {
        return data("model", DeviceDisplay.model(), "device_type", DeviceDisplay.type(context));
    }

    private static String devicePath(String id, String action) {
        if (!id.matches("[0-9a-f]{32}")) throw new IllegalArgumentException("设备编号无效，请刷新设备中心");
        return "/api/customer/devices/" + id + "/" + action;
    }

    private static JSONObject findDevice(JSONObject profile, String id) {
        if (profile == null || id.isEmpty()) return null;
        JSONArray list = profile.optJSONArray("devices");
        if (list == null) return null;
        for (int index = 0; index < list.length(); index++) {
            JSONObject device = list.optJSONObject(index);
            if (device != null && id.equals(device.optString("id"))) return device;
        }
        return null;
    }

    private static void mergeDevice(JSONObject cachedDevice, JSONObject updated) throws Exception {
        java.util.Iterator<String> fields = updated.keys();
        while (fields.hasNext()) {
            String field = fields.next();
            cachedDevice.put(field, updated.get(field));
        }
    }

    static JSONObject saveProfile(Context context,JSONObject value,String expectedEmail)throws Exception{synchronized(REQUEST_LOCK){
        if(!logged(context)||!email(context).equalsIgnoreCase(expectedEmail))throw new IllegalStateException("账号已变化，请重新打开个人资料");
        JSONObject response=call(context,"/api/customer/profile",value);
        try {
            JSONObject store=state(context),profile=store.optJSONObject("account_profile");
            if(profile==null)profile=new JSONObject();
            profile.put("profile",response.getJSONObject("profile"));store.put("account_profile",profile);save(context,store);
        } catch(Exception error) {throw new IllegalStateException("资料已提交，但本机保存未完成，请返回个人中心刷新核对");}
        return response;
    }}
    static void selectDefault(Context context)throws Exception{
        JSONArray nodes=call(context,"/api/customer/nodes?transport=kcp",null).getJSONArray("nodes");
        JSONObject pick=defaultRoute(nodes,selected(context));
        if(pick!=null)select(context,pick);else context.getSharedPreferences("prototype",Context.MODE_PRIVATE).edit().remove("account_node_id").remove("forwarding_route_name").apply();
    }
    static JSONObject defaultRoute(JSONArray nodes,String previous)throws Exception {
        JSONObject pick=null;
        for(int i=0;i<nodes.length();i++){
            JSONObject node=nodes.getJSONObject(i);
            if (node.optBoolean("maintenance") && node.getString("id").equals(previous)) return node;
            if (node.optBoolean("maintenance") || node.optBoolean("disabled") || node.optBoolean("no_nodes")
                    || DeviceClient.ingressBlocked(node) || DeviceClient.RouteLoad.of(node)==DeviceClient.RouteLoad.FULL) continue;
            if (node.getString("id").equals(previous)) return node;
            if (node.optBoolean("usable") && (pick==null || node.optBoolean("preferred"))) pick=node;
        }
        return pick;
    }
    static void select(Context context,JSONObject node)throws Exception{context.getSharedPreferences("prototype",Context.MODE_PRIVATE).edit().putString("account_node_id",node.getString("id")).putString("forwarding_route_name",node.getString("name")).apply();}
    static void refreshSelectedRouteName(Context context, JSONObject node) {
        String id = node.optString("id");
        String name = node.optString("name");
        if (id.isEmpty() || name.isEmpty() || !id.equals(selected(context))) return;
        SharedPreferences preferences = context.getSharedPreferences("prototype", Context.MODE_PRIVATE);
        if (!name.equals(preferences.getString("forwarding_route_name", ""))) {
            preferences.edit().putString("forwarding_route_name", name).apply();
        }
    }
    static DeviceClient.Route route(Context context,GameCatalog.Game game,String attempt,
                                    boolean renewing,
                                    java.util.function.BooleanSupplier active)throws Exception {
        return route(context,game,attempt,renewing,false,active);
    }
    static DeviceClient.Route route(Context context,GameCatalog.Game game,String attempt,
                                    boolean renewing,boolean switchLanding,
                                    java.util.function.BooleanSupplier active)throws Exception{
        return route(context,game,attempt,renewing,switchLanding,active,null);
    }
    static DeviceClient.Route route(Context context,GameCatalog.Game game,String attempt,
                                    boolean renewing,boolean switchLanding,
                                    java.util.function.BooleanSupplier active,android.net.Network network)throws Exception{synchronized(REQUEST_LOCK){
        if(!active.getAsBoolean())return null;
        if(!logged(context))throw new Error(401,"请先登录账号");
        JSONObject store=state(context);
        boolean sameAttempt=ownsLeaseAttempt(store,attempt);
        String node=sameAttempt?store.optString("lease_node"):selected(context);
        if(renewing && (!sameAttempt || node.isEmpty()))
            throw new Error(409,"此连接请求已结束，请重新连接","lease_ended");
        if(node.isEmpty())throw new Error(409,"请先选择线路");
        if(!sameAttempt){
            replaceLeaseAttempt(store,attempt,node);
            save(context,store);
        }
        // A failed release must survive both a retry and process death. Never
        // issue a replacement while its predecessor may still own a slot.
        org.json.JSONArray pending=store.optJSONArray("lease_releases");
        while(pending!=null && pending.length()>0){
            String previous=pending.getString(0);
            try{releaseGeneration(context,previous,false,null);}
            catch(Exception error){
                if(error instanceof Error api && api.authorizationEnded())throw api;
                throw new Error(409,"旧连接释放请求待重试","lease_releasing");
            }
            store=state(context);
            pending=store.optJSONArray("lease_releases");
            if(pending!=null){pending.remove(0);save(context,store);}
            if(!active.getAsBoolean())return null;
        }
        store=state(context);
        if(!active.getAsBoolean())return null;
        if(!renewing&&DeviceIdentity.requiresCleanup(store)){DeviceIdentity.prepare(store);save(context,store);}
        JSONObject query=DeviceClient.connectionOptions(renewing,switchLanding)
                .put("device_id",store.getString("account_device_id")).put("node_id",node).put("game_id",game.id)
                .put("transport","kcp").put("engine",DeviceClient.ENGINE)
                .put("attempt_id",attempt).put("generation",attempt);
        JSONObject response=call(context,"/api/customer/connect",query,network);store=state(context);
        if(!attempt.equals(response.getString("generation")))
            throw new IllegalStateException("线路响应与当前连接代次不一致");
        save(context,store.put("lease_issued",true));
        if(!active.getAsBoolean())return null;
        if (!DeviceClient.ENGINE.equals(response.optString("engine")))
            throw new DeviceClient.UnsupportedTransport();
        DeviceClient.Route route=new DeviceClient.Route(response,game);
        if(route.exitProbe!=null&&!route.exitProbe.getString("url").equals(BuildConfig.PLATFORM_URL))
            throw new IllegalStateException("探测地址与账号平台不一致");
        context.getSharedPreferences("prototype",Context.MODE_PRIVATE).edit().putString("forwarding_route_name",route.name).apply();return route;
    }}
    private static void clearLease(JSONObject store){
        clearCurrentLease(store);
        store.remove("lease_releases");
    }
    private static void clearCurrentLease(JSONObject store){
        store.remove("lease_generation");store.remove("lease_node");store.remove("lease_attempt");store.remove("lease_issued");
    }
    static boolean ownsLeaseAttempt(JSONObject store,String attempt){
        return attempt.equals(store.optString("lease_attempt")) && attempt.equals(store.optString("lease_generation"));
    }
    static String replaceLeaseAttempt(JSONObject store,String attempt,String node)throws Exception{
        String previous=store.optString("lease_attempt");
        boolean releasePrevious=previous.matches("[0-9a-f]{32}") && !previous.equals(attempt)
                && ownsLeaseAttempt(store,previous);
        org.json.JSONArray pending=store.optJSONArray("lease_releases");
        if(pending==null)pending=new org.json.JSONArray();
        if(releasePrevious){
            boolean queued=false;
            for(int i=0;i<pending.length();i++)queued|=previous.equals(pending.getString(i));
            if(!queued){
                if(pending.length()>=64)throw new IllegalStateException("旧连接释放队列已满，请联网后重试");
                pending.put(previous);
            }
        }
        clearCurrentLease(store);
        store.put("lease_releases",pending);
        store.put("lease_attempt",attempt).put("lease_generation",attempt).put("lease_node",node);
        return releasePrevious?previous:"";
    }
    private static JSONObject releaseGeneration(Context context,String generation,boolean cancel,String access)throws Exception{
        JSONObject request=data("generation",generation,"cancel_attempt",cancel);
        return access==null?call(context,"/api/customer/disconnect",request)
                :raw(context,"/api/customer/disconnect",request,access);
    }
    static void disconnect(Context context,String attempt){synchronized(REQUEST_LOCK){
        JSONObject store=state(context),account=store.optJSONObject("account");
        if(account==null || !ownsLeaseAttempt(store,attempt))return;
        try{
            String access=account.getString("access_token");
            boolean cancel=!store.optBoolean("lease_issued");
            JSONObject result=releaseGeneration(context,attempt,cancel,access);
            // The first connect response may have been lost after the node got the lease.
            if(cancel && result.optBoolean("active"))releaseGeneration(context,attempt,false,access);
            clearCurrentLease(store);
            save(context,store);
        }catch(Exception ignored){}
    }}
    static void report(Context context,String attempt){
        JSONObject store=state(context),account=store.optJSONObject("account");
        if(account==null||!ownsLeaseAttempt(store,attempt))return;
        try{raw(context,"/api/customer/connection-status",data("generation",attempt,
                "phase","connected"),account.getString("access_token"));}catch(Exception ignored){}
    }
    static String diagnosticDevice(Context context) {
        JSONObject store=state(context);
        return store.optJSONObject("account")==null ? "" : store.optString("account_device_id");
    }
    static JSONObject monitorCapabilities(Context context)throws Exception {
        return raw(context,"/api/customer/capabilities",null,null);
    }
    static JSONObject shareDiagnostic(Context context,String email,String device,String code,int seq,String request)throws Exception {
        synchronized(REQUEST_LOCK){
            if(device.isEmpty() || !device.equals(diagnosticDevice(context)))
                throw new Error(401,"设备已变更，请重新打开客服");
            try {
                return callForAccount(context,email,"/api/customer/support/diagnostic",
                        data("diagnostic_code",code,"event_seq",seq,"request_id",request));
            } catch(Error e) {
                if(e.status==409) {
                    if("ambiguous_diagnostic".equals(e.code))
                        throw new Error(409,"此编号有多条异常，请选择具体记录，或提供编号和时间");
                    ConnectionDiagnostics.resume(context);
                    throw new Error(409,"异常记录尚未同步或已过期，请联网后重新选择");
                }
                if(e.status==404)throw new Error(404,"客服暂不支持诊断卡片，请在设置的日志与诊断中复制编号");
                throw e;
            }
        }
    }
    static JSONObject uploadDiagnostics(Context context,String device,JSONArray events)throws Exception {
        JSONObject store=state(context), account=store.optJSONObject("account");
        if(account==null || !device.equals(store.optString("account_device_id"))) return null;
        return raw(context,"/api/customer/connection-events",data("events",events),account.getString("access_token"));
    }
    static void prepareNewDevice(Context context)throws Exception{synchronized(REQUEST_LOCK){
        JSONObject store=state(context);
        String did=store.optString("account_device_id");
        if(!did.isEmpty())try{call(context,"/api/customer/devices/"+did+"/revoke",data());}catch(Error e){if(e.status!=401&&e.status!=403)throw e;}
        try{logout(context);}catch(Exception ignored){}
        store=state(context);DeviceIdentity.replace(store);save(context,store);
    }}
    static void logout(Context context)throws Exception{synchronized(REQUEST_LOCK){
        try{call(context,"/api/customer/logout",data());}finally{JSONObject store=state(context);store.remove("pending_payment");store.remove("account");store.remove("account_device_id");store.remove("account_profile");clearLease(store);save(context,store);context.getSharedPreferences("prototype",Context.MODE_PRIVATE).edit().remove("account_node_id").remove("forwarding_route_name").apply();}
    }}
}
