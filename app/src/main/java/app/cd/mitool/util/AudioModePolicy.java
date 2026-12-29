package app.cd.mitool.util;

public final class AudioModePolicy {
    public static final int CHANNEL_MEDIA = 0;
    public static final int CHANNEL_RING = 1;
    public static final int CHANNEL_ALARM = 2;

    private AudioModePolicy() {}

    public static int combine(boolean ring, boolean master, boolean voice) {
        return (ring ? 1 : 0) | (master && voice ? 2 : 0);
    }

    public static int normalizeChannel(int channel) {
        return (channel >= CHANNEL_MEDIA && channel <= CHANNEL_ALARM) ? channel : CHANNEL_MEDIA;
    }

    public static int streamTypeForChannel(int channel) {
        switch (normalizeChannel(channel)) {
            case CHANNEL_RING: return 2;  // AudioManager.STREAM_RING
            case CHANNEL_ALARM: return 4; // AudioManager.STREAM_ALARM
            default: return 3;            // AudioManager.STREAM_MUSIC
        }
    }

    public static int usageForChannel(int channel) {
        switch (normalizeChannel(channel)) {
            case CHANNEL_RING: return 6;  // AudioAttributes.USAGE_NOTIFICATION_RINGTONE
            case CHANNEL_ALARM: return 4; // AudioAttributes.USAGE_ALARM
            default: return 1;            // AudioAttributes.USAGE_MEDIA
        }
    }
}
