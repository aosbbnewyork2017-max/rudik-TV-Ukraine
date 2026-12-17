package ua.tvbox;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Простий розбирач M3U/M3U8-плейлистів (підтримує #EXTINF та #EXTVLCOPT). */
final class M3uParser {

    private M3uParser() {}

    static List<Channel> parse(InputStream in) throws IOException {
        List<Channel> out = new ArrayList<>();
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        try {
            String line;
            String name = null;
            String group = null;
            String userAgent = null;
            String referrer = null;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\uFEFF")) {
                    line = line.substring(1);
                }
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }
                if (line.startsWith("#EXTINF")) {
                    name = extractName(line);
                    group = attribute(line, "group-title");
                    userAgent = null;
                    referrer = null;
                } else if (line.startsWith("#EXTVLCOPT:")) {
                    String opt = line.substring("#EXTVLCOPT:".length());
                    int eq = opt.indexOf('=');
                    if (eq > 0) {
                        String key = opt.substring(0, eq).trim().toLowerCase();
                        String value = opt.substring(eq + 1).trim();
                        if (key.equals("http-user-agent")) {
                            userAgent = value;
                        } else if (key.equals("http-referrer") || key.equals("http-referer")) {
                            referrer = value;
                        }
                    }
                } else if (line.startsWith("#")) {
                    // інші службові рядки ігноруємо
                } else if (line.startsWith("http://") || line.startsWith("https://")) {
                    String title = (name == null || name.isEmpty()) ? line : name;
                    out.add(new Channel(title, line, group, userAgent, referrer));
                    name = null;
                    group = null;
                    userAgent = null;
                    referrer = null;
                }
            }
        } finally {
            try {
                reader.close();
            } catch (IOException ignored) {
            }
        }
        return out;
    }

    private static String extractName(String line) {
        int lastQuote = line.lastIndexOf('"');
        int comma = line.indexOf(',', lastQuote >= 0 ? lastQuote : 0);
        if (comma < 0) {
            return null;
        }
        return line.substring(comma + 1).trim();
    }

    private static String attribute(String line, String key) {
        Matcher m = Pattern.compile(key + "=\"([^\"]*)\"").matcher(line);
        return m.find() ? m.group(1) : null;
    }
}
