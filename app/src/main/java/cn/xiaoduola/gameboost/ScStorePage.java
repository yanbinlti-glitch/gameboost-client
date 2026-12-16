package cn.xiaoduola.gameboost;

import java.net.URI;

/** Fixed destinations and HTTPS navigation policy for the tools browser. */
final class ScStorePage {
    static final String HOME = "https://store.supercell.com/";
    static final String HOST = "store.supercell.com";
    static final String DESTINATION_EXTRA = "store_destination";
    enum Destination {
        OFFICIAL("official", HOME, HOST, "Supercell商城", "Supercell商城"),
        POINTS("points", "https://id.supercell.com/zh-CN/clashofclans/?gamecontext=clashofclans",
                "id.supercell.com", "Supercell ID奖励", "Supercell ID奖励"),
        SUPPORT("support", "https://support.supercell.com/supercell-id/zh_cn/index.html",
                "support.supercell.com", "Supercell玩家支持中心", "Supercell玩家支持中心"),
        IP_PURITY("ip_purity", "https://ippure.com/", "ippure.com", "IP 纯净度查询", "IP 纯净度查询");
        final String key, home, host, title, name;
        Destination(String key, String home, String host, String title, String name) {
            this.key=key;this.home=home;this.host=host;this.title=title;this.name=name;
        }
        boolean usesSupercellLogin() {
            return this != IP_PURITY;
        }
        String pageKind() {
            return usesSupercellLogin() ? "商店" : "网页";
        }
        static Destination fromKey(String key) { for(Destination value:values())if(value.key.equals(key))return value;return OFFICIAL; }
    }
    static final String INSPECT_PAGE = """
            (() => {
              if (location.origin !== 'https://store.supercell.com' || !document.body) return 0;
              const body = document.querySelector('main') || document.body;
              const text = (body.innerText || '').slice(0, 8192);
              const lines = text.split(/\\n/).map(line => line.trim());
              const error = lines.some(line => /^(403|403\\s*(error|forbidden|错误))$/i.test(line))
                  && /糟糕[，,]\\s*出错了[，,]\\s*请稍后重试|something went wrong|access (?:is )?denied/i.test(text);
              const region = /(?:中国大陆|国区)账号[^\\n。]{0,25}(?:无法|不可|不能|不支持)[^\\n。]{0,20}(?:访问|使用)[^\\n。]{0,20}(?:商店|Supercell Store)/i.test(text)
                  || /(?:this|your) account[^\\n.]{0,120}(?:mainland China|China mainland)[^\\n.]{0,80}(?:cannot access|not available|not supported|restricted)[^\\n.]{0,80}(?:store|shop)/i.test(text);
              return region ? 2 : (error ? 1 : 0);
            })()
            """;

    private ScStorePage() { }

    static boolean isStore(String url) {
        return HOST.equals(host(url));
    }

    static boolean isStore(String url, Destination destination) {
        return destination.host.equals(host(url));
    }

    static String inspection(Destination destination) {
        return INSPECT_PAGE.replace("https://"+HOST, "https://"+destination.host);
    }

    static boolean isLoginPage(String url) {
        String host = host(url);
        return "accounts.supercell.com".equals(host) || "id.supercell.com".equals(host);
    }

    static boolean isAllowed(String url, Destination destination) {
        String host = host(url);
        if (!destination.usesSupercellLogin()) return destination.host.equals(host);
        return HOST.equals(host) || "accounts.supercell.com".equals(host)
                || "id.supercell.com".equals(host) || "support.supercell.com".equals(host);
    }

    static boolean startsLogin(String url) {
        return isStore(url) && "/oauth/begin".equals(parse(url).getPath());
    }

    static String host(String url) {
        URI uri = parse(url);
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null
                || (uri.getPort() != -1 && uri.getPort() != 443)) return null;
        String host = uri.getHost();
        return host == null ? null : host.toLowerCase(java.util.Locale.ROOT);
    }

    private static URI parse(String url) {
        if (url == null) return null;
        try { return URI.create(url); }
        catch (IllegalArgumentException ignored) { return null; }
    }
}
