package ua.tvbox;

/** Один телеканал із M3U-плейлиста. */
final class Channel {
    final String name;
    final String url;
    final String group;
    final String userAgent;
    final String referrer;
    final String category;

    Channel(String name, String url, String group, String userAgent, String referrer) {
        this.name = name;
        this.url = url;
        this.group = group;
        this.userAgent = userAgent;
        this.referrer = referrer;
        this.category = Categorizer.classify(name, group);
    }
}
