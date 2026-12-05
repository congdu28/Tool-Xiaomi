package app.cd.mitool.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record UpdateRelease(String tag, String notes, long apkBytes) {
    static final String REPOSITORY_URL = "https://github.com/congdu28/Tool-Xiaomi";
    private static final Pattern VERSION = Pattern.compile("[vV]?(\\d{1,9})\\.(\\d{1,9})\\.(\\d{1,9})");
    private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s+");
    private static final Pattern BULLET = Pattern.compile("^[-*+]\\s+");

    public static String normalizeTag(String value) {
        if (value == null) return null;
        Matcher matcher = VERSION.matcher(value.trim());
        if (!matcher.matches()) return null;
        return "v" + Integer.parseInt(matcher.group(1)) + "." + Integer.parseInt(matcher.group(2))
                + "." + Integer.parseInt(matcher.group(3));
    }

    public boolean isNewerThan(String installed) {
        String installedTag = normalizeTag(installed);
        String releaseTag = normalizeTag(tag);
        if (installedTag == null || releaseTag == null) return false;
        String[] left = releaseTag.substring(1).split("\\.");
        String[] right = installedTag.substring(1).split("\\.");
        for (int i = 0; i < left.length; i++) {
            int comparison = Integer.compare(Integer.parseInt(left[i]), Integer.parseInt(right[i]));
            if (comparison != 0) return comparison > 0;
        }
        return false;
    }

    public String apkName() {
        return "Mi-Tool-" + tag + "-Release.apk";
    }

    public String releaseUrl() {
        return REPOSITORY_URL + "/releases/tag/" + tag;
    }

    public String apkUrl() {
        return REPOSITORY_URL + "/releases/download/" + tag + "/" + apkName();
    }

    public boolean hasApk() {
        return apkBytes > 0;
    }

    public static String readableNotes(String markdown) {
        if (markdown == null || markdown.trim().isEmpty()) return "";
        StringBuilder result = new StringBuilder();
        boolean firstContent = true;
        for (String line : markdown.split("\\R")) {
            String text = line.trim().replace("**", "").replace("__", "").replace("\u0060", "");
            if (text.isEmpty()) {
                if (result.length() > 0 && result.charAt(result.length() - 1) != '\n') result.append('\n');
                continue;
            }
            if (text.startsWith("Tệp phát hành ") || text.startsWith("Tải Mi-Tool-")) break;
            Matcher heading = HEADING.matcher(text);
            if (heading.find()) {
                text = text.substring(heading.end());
                if (firstContent && text.startsWith("Mi Tool ")) {
                    firstContent = false;
                    continue;
                }
            }
            firstContent = false;
            if (result.length() > 0 && result.charAt(result.length() - 1) != '\n') result.append('\n');
            result.append(BULLET.matcher(text).replaceFirst("• "));
        }
        return result.toString().trim();
    }
}
