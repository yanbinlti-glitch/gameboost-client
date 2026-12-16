package cn.xiaoduola.gameboost;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The primary owns the lease. The full list is captured before the VPN is established. */
record GameSelection(GameCatalog.Game primary, List<GameCatalog.Game> secondary) {
    private static final String ENABLED = "multi_game_enabled";
    private static final String SECONDARY = "multi_game_secondary";

    GameSelection {
        if (primary == null || GameCatalog.find(primary.id) != primary || !primary.canRequestLease())
            throw new IllegalArgumentException("请选择可独立加速的主游戏");
        List<GameCatalog.Game> ordered = new ArrayList<>();
        for (GameCatalog.Game game : GameCatalog.ALL)
            if (game != primary && secondary.contains(game)) ordered.add(game);
        secondary = Collections.unmodifiableList(ordered);
    }

    static GameCatalog.Game savedPrimary(SharedPreferences preferences) {
        int fallback = Math.max(0, Math.min(GameCatalog.ALL.length - 1, preferences.getInt("game", 0)));
        GameCatalog.Game saved = GameCatalog.find(preferences.getString("game_id", GameCatalog.ALL[fallback].id));
        return saved != null && saved.canRequestLease() ? saved : GameCatalog.ALL[0];
    }

    static boolean enabled(SharedPreferences preferences) {
        return preferences.getBoolean(ENABLED, false);
    }

    static GameSelection read(SharedPreferences preferences, GameCatalog.Game primary) {
        return enabled(preferences) ? saved(preferences, primary) : new GameSelection(primary, Collections.emptyList());
    }

    static GameSelection saved(SharedPreferences preferences, GameCatalog.Game primary) {
        Set<String> ids = preferences.getStringSet(SECONDARY, Collections.emptySet());
        return fromIds(primary, ids.toArray(new String[0]));
    }

    static GameSelection fromIds(GameCatalog.Game primary, String[] ids) {
        List<GameCatalog.Game> secondary = new ArrayList<>();
        if (ids != null) for (String id : ids) {
            GameCatalog.Game target = GameCatalog.find(id);
            if (target != null) secondary.add(target);
        }
        return new GameSelection(primary, secondary);
    }

    void save(SharedPreferences preferences) {
        Set<String> ids = new HashSet<>();
        for (GameCatalog.Game game : secondary) ids.add(game.id);
        preferences.edit().putBoolean(ENABLED, true)
                .putInt("game", GameCatalog.index(primary.id)).putString("game_id", primary.id)
                .putStringSet(SECONDARY, ids).apply();
    }

    static void disable(SharedPreferences preferences) {
        preferences.edit().putBoolean(ENABLED, false).apply();
    }

    String[] secondaryIds() {
        String[] ids = new String[secondary.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = secondary.get(i).id;
        return ids;
    }

    List<GameCatalog.Game> games() {
        List<GameCatalog.Game> games = new ArrayList<>(secondary.size() + 1);
        games.add(primary);
        games.addAll(secondary);
        return games;
    }

    boolean contains(GameCatalog.Game game) { return game == primary || secondary.contains(game); }

    GameCatalog.Game firstMissing(Context context) {
        if (!primary.installed(context)) return primary;
        for (GameCatalog.Game game : secondary) if (!game.installed(context)) return game;
        return null;
    }
}
