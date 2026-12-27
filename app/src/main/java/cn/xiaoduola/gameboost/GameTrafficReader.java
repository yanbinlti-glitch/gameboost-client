package cn.xiaoduola.gameboost;

import android.net.ConnectivityManager;
import android.os.Build;
import cn.duola.kernel.mobilev2.Client;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.HashMap;
import org.json.JSONArray;
import org.json.JSONObject;

/** Optional host bridge. No addresses, ports, UIDs or unfiltered objects enter the journal. */
final class GameTrafficReader {
    private GameTrafficReader(){}
    static JSONObject sample(Client client,ConnectivityManager manager,android.content.Context context,GameSelection selection) {
        try {
            if(Build.VERSION.SDK_INT>=29 && manager!=null) {
                try { resolve(client,manager,context,selection); }
                catch(Exception | LinkageError unavailable){ /* Port hints remain explicitly unverified. */ }
            }
            String data=client.gameTelemetryJSON();
            return data==null || data.isEmpty()?null:new JSONObject(data);
        } catch(Exception | LinkageError unavailable){return null;}
    }

    private static InetSocketAddress endpoint(long address,int port)throws Exception {
        if(address<0||address>0xffffffffL)throw new IllegalArgumentException();
        return new InetSocketAddress(InetAddress.getByAddress(new byte[]{(byte)(address>>>24),
                (byte)(address>>>16),(byte)(address>>>8),(byte)address}),port);
    }

    @androidx.annotation.RequiresApi(29)
    private static void resolve(Client client,ConnectivityManager manager,android.content.Context context,
                                GameSelection selection)throws Exception{
        String pending=client.pendingGameOwnersJSON();
        if(pending==null || pending.isEmpty() || "[]".equals(pending))return;
        JSONArray list=new JSONArray(pending);
        var packages=context.getPackageManager();
        var matches=new HashMap<Integer,String>();
        for(int i=0;i<Math.min(8,list.length());i++){
            try {
                JSONObject flow=list.getJSONObject(i);
                int uid=manager.getConnectionOwnerUid(flow.getInt("Protocol"),
                        endpoint(flow.getLong("IP"),flow.getInt("LocalPort")),
                        endpoint(flow.getLong("Remote"),flow.getInt("RemotePort")));
                if(uid<0)continue;
                String match=matches.get(uid);
                if(match==null){
                    String[] names=packages.getPackagesForUid(uid);
                    if(names==null||names.length!=1)continue;
                    match="ignore";
                    for(GameCatalog.Game game:selection.games())if(game.packageName.equals(names[0])){
                        match=game.id;break;
                    }
                    matches.put(uid,match);
                }
                client.markGameOwner(flow.getString("flow_ref"),flow.getLong("generation"),match);
            } catch(RuntimeException | org.json.JSONException unavailable) {
                // A socket may already have closed. Never substitute a guessed owner.
            }
        }
    }
}
