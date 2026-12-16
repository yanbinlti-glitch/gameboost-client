package cn.xiaoduola.gameboost;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashSet;
import java.util.Set;

/** Explicit international editions only. Remote metadata cannot introduce arbitrary apps. */
final class GameCatalog {
    static final class Game {
        final String id, name, packageName;
        final int artwork, color;
        Game(String id, String name, String packageName, int artwork, int color) {
            this.id=id; this.name=name; this.packageName=packageName; this.artwork=artwork; this.color=color;
        }
        boolean canRequestLease() { return !"boombeach".equals(id); }

        boolean installed(Context context) {
            try {
                ApplicationInfo info=context.getPackageManager().getApplicationInfo(packageName,0);
                return info.enabled;
            } catch (PackageManager.NameNotFoundException error) { return false; }
        }
    }
    static final Game[] ALL={
        new Game("coc","部落冲突","com.supercell.clashofclans",R.drawable.reference_coc,ThemePalette.C_FFE5A735),
        new Game("cr","皇室战争","com.supercell.clashroyale",R.drawable.reference_cr,ThemePalette.C_FF4487F5),
        new Game("bs","荒野乱斗","com.supercell.brawlstars",R.drawable.reference_bs,ThemePalette.C_FF9B6DE4),
        new Game("hayday","卡通农场","com.supercell.hayday",R.drawable.reference_hayday,0xFF69AB40),
        new Game("boombeach","海岛奇兵","com.supercell.boombeach",R.drawable.reference_boombeach,0xFF3983B1)
    };
    static Game find(String id) {
        for (Game game:ALL) if (game.id.equals(id)) return game;
        return null;
    }
    static int index(String id) {
        for (int i=0;i<ALL.length;i++) if (ALL[i].id.equals(id)) return i;
        return 0;
    }
    static Set<String> supported(JSONObject response) throws Exception {
        Set<String> result=new HashSet<>();
        if (!response.has("supported_games")) {
            if (!ALL[0].packageName.equals(response.getString("game_package")))
                throw new IllegalStateException("平台游戏配置无效");
            result.add(ALL[0].id);
            return result;
        }
        JSONArray games=response.getJSONArray("supported_games");
        if (games.length()>32) throw new IllegalStateException("平台游戏配置无效");
        for (int i=0;i<games.length();i++) {
            JSONObject value=games.getJSONObject(i);
            Game game=find(value.getString("id"));
            if (game!=null && game.packageName.equals(value.getString("package_name"))) result.add(game.id);
        }
        return result;
    }
}
