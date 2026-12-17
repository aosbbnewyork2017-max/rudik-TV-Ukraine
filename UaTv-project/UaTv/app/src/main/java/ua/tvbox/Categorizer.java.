package ua.tvbox;

import java.util.regex.Pattern;

/** Визначає категорію каналу за group-title з плейлиста або за назвою. */
final class Categorizer {

    static final String NEWS = "Новини";
    static final String MOVIES = "Кіно та серіали";
    static final String ENT = "Розваги";
    static final String MUSIC = "Музика";
    static final String KIDS = "Дитячі";
    static final String SPORT = "Спорт";
    static final String DOC = "Пізнавальні";
    static final String OTHER = "Регіональні та інші";

    /** Порядок категорій у меню. */
    static final String[] ORDER = {NEWS, MOVIES, ENT, MUSIC, KIDS, SPORT, DOC, OTHER};

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;

    private static final Pattern P_KIDS = Pattern.compile(
            "kids?\\b|дит|мульт|cartoon|піксель|pixel|nick|disney|baby|малюк|kinder|gulli", FLAGS);
    private static final Pattern P_MUSIC = Pattern.compile(
            "music|музик|\\bmuz|radio|радіо|\\bmtv|vh1|trace|\\bfm\\b|\\bm[12]\\b", FLAGS);
    private static final Pattern P_SPORT = Pattern.compile(
            "sport|спорт|football|футбол|бокс|\\bmma\\b|\\bufc\\b", FLAGS);
    private static final Pattern P_NEWS = Pattern.compile(
            "news|новин|новост|(?<![0-9])24(?![0-9]|/7)|espreso|espresso|еспресо|hromadske|громадськ|pryam|прям"
                    + "|(?<![а-яіїєґ])рада(?![а-яіїєґ])|\\brada\\b|\\btsn\\b|\\b112\\b"
                    + "|\\b5 ?(kanal|канал|channel)|marafon|марафон|telethon|army tv|армія", FLAGS);
    private static final Pattern P_MOVIES = Pattern.compile(
            "kino|кіно|cinema|film|movie|серіал|series|детектив|бойовик|мелодрам|comedy|horror|фільм", FLAGS);
    private static final Pattern P_DOC = Pattern.compile(
            "\\bdoc|док|history|історі|nature|природ|viasat|planet|animal|discovery|explor"
                    + "|science|наук|travel|мандр|знанн|wild|ocean", FLAGS);
    private static final Pattern P_ENT = Pattern.compile(
            "1\\+1|ictv|stb|стб|новий|novyi|novy kanal|new channel|\\binter\\b|інтер|2\\+2"
                    + "|(?<![а-яіїєґ])тет(?![а-яіїєґ])|\\btet\\b|\\bk[12]\\b|(?<![а-яіїєґ])к[12](?![а-яіїєґ0-9])"
                    + "|mega|мега|\\bnlo|нло|ukrain|україн|tonis|тоніс|zoom|\\bfun|show|шоу", FLAGS);

    private Categorizer() {}

    static String classify(String name, String group) {
        String byGroup = fromGroup(group);
        if (byGroup != null && !byGroup.equals(ENT)) {
            return byGroup;
        }
        String byName = fromName(name);
        if (byName != null) {
            return byName;
        }
        if (byGroup != null) {
            return byGroup;
        }
        return OTHER;
    }

    private static String fromName(String name) {
        if (name == null) {
            return null;
        }
        if (P_KIDS.matcher(name).find()) return KIDS;
        if (P_MUSIC.matcher(name).find()) return MUSIC;
        if (P_SPORT.matcher(name).find()) return SPORT;
        if (P_NEWS.matcher(name).find()) return NEWS;
        if (P_MOVIES.matcher(name).find()) return MOVIES;
        if (P_DOC.matcher(name).find()) return DOC;
        if (P_ENT.matcher(name).find()) return ENT;
        return null;
    }

    /** Категорії iptv-org (News, Movies, Music …) → наші. */
    private static String fromGroup(String group) {
        if (group == null || group.trim().isEmpty()) {
            return null;
        }
        String[] tokens = group.toLowerCase().split(";");
        for (String raw : tokens) {
            String t = raw.trim();
            switch (t) {
                case "news":
                case "weather":
                case "business":
                case "legislative":
                    return NEWS;
                case "movies":
                case "series":
                case "classic":
                    return MOVIES;
                case "music":
                    return MUSIC;
                case "kids":
                case "animation":
                    return KIDS;
                case "sports":
                    return SPORT;
                case "documentary":
                case "science":
                case "education":
                case "culture":
                case "religious":
                    return DOC;
                case "entertainment":
                case "general":
                case "lifestyle":
                case "comedy":
                case "cooking":
                case "family":
                case "travel":
                case "outdoor":
                case "relax":
                case "shop":
                case "auto":
                case "interactive":
                case "public":
                    return ENT;
                default:
                    break;
            }
        }
        return null;
    }
}
