package app.cd.mitool.util;

public final class UpdatePolicy {
    private static final long FOREGROUND_CACHE_MS = 60_000L;
    private static final long FOREGROUND_RETRY_MS = 20_000L;
    private static final long BACKGROUND_INTERVAL_MS = 30 * 60_000L;

    private UpdatePolicy() {}

    public static boolean shouldCheck(boolean foreground, long now, long checkedAt, long attemptedAt) {
        long freshness = foreground ? FOREGROUND_CACHE_MS : BACKGROUND_INTERVAL_MS;
        long retry = foreground ? FOREGROUND_RETRY_MS : BACKGROUND_INTERVAL_MS;
        return elapsed(now, checkedAt, freshness) && elapsed(now, attemptedAt, retry);
    }

    private static boolean elapsed(long now, long start, long interval) {
        return start <= 0 || start > now || now - start >= interval;
    }
}
