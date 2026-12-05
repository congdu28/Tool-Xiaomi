package app.cd.mitool.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class UpdatePolicyTest {
    @Test
    public void foregroundDoesNotWaitForTheBackgroundCooldown() {
        long checked = 6_000_000L;
        assertFalse(UpdatePolicy.shouldCheck(true, checked + 59_000L, checked, checked));
        assertTrue(UpdatePolicy.shouldCheck(true, checked + 60_000L, checked, checked));
        assertFalse(UpdatePolicy.shouldCheck(false, checked + 60_000L, checked, checked));
        assertTrue(UpdatePolicy.shouldCheck(false, checked + 30 * 60_000L, checked, checked));
    }

    @Test
    public void failedChecksHaveBoundedRetryDelays() {
        long attempt = 6_000_000L;
        assertFalse(UpdatePolicy.shouldCheck(true, attempt + 19_000L, 0, attempt));
        assertTrue(UpdatePolicy.shouldCheck(true, attempt + 20_000L, 0, attempt));
        assertFalse(UpdatePolicy.shouldCheck(false, attempt + 29 * 60_000L, 0, attempt));
        assertTrue(UpdatePolicy.shouldCheck(false, attempt + 30 * 60_000L, 0, attempt));
        assertTrue(UpdatePolicy.shouldCheck(true, attempt - 1, attempt, attempt));
    }

    @Test
    public void releaseVersionsAreComparedNumericallyAndSuffixesAreRejected() {
        UpdateRelease release = new UpdateRelease("v1.0.100", "", 4096);
        assertTrue(release.isNewerThan("1.0.99"));
        assertFalse(release.isNewerThan("v1.0.100"));
        assertFalse(release.isNewerThan("1.1.0"));
        assertFalse(release.isNewerThan(null));
        assertNull(UpdateRelease.normalizeTag("v1.0.100-beta"));
        assertTrue(release.apkUrl().endsWith("/v1.0.100/Mi-Tool-v1.0.100-Release.apk"));
    }

    @Test
    public void releaseNotesKeepTheirListAndHideTheDuplicateDownloadFooter() {
        String markdown = "# Mi Tool v1.0.72\r\n\r\n- **Thông báo** bản mới\r\n- Tải APK\r\n\r\n"
                + "Tệp phát hành **Mi-Tool-v1.0.72-Release.apk**.";
        assertEquals("• Thông báo bản mới\n• Tải APK", UpdateRelease.readableNotes(markdown));
    }
}
