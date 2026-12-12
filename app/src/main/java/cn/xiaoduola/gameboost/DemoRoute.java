package cn.xiaoduola.gameboost;

/** Explicit sample routes, never remote nodes or measured internet exits. */
enum DemoRoute {
    SINGAPORE("SG", "新加坡", "203.0.113.10"),
    JAPAN("JP", "日本", "198.51.100.20"),
    UNITED_STATES("US", "美国", "192.0.2.30");

    final String code;
    final String country;
    final String exampleIp;

    DemoRoute(String code, String country, String exampleIp) {
        this.code = code;
        this.country = country;
        this.exampleIp = exampleIp;
    }

    String title() { return country + "线路"; }

    static DemoRoute fromCode(String code) {
        for (DemoRoute route : values()) if (route.code.equals(code)) return route;
        return SINGAPORE;
    }
}
