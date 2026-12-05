package app.cd.mitool;

import app.cd.mitool.util.MonitoringPolicy;
import org.junit.Test;
import static org.junit.Assert.*;

public class MonitoringServicePolicyTest {
    @Test public void automaticChecksDoNotRetryRightAfterAFailedAttempt() {
        long lastAttempt = 6_000_000;
        assertFalse(MonitoringPolicy.automaticUpdateDue(lastAttempt, lastAttempt));
        assertFalse(MonitoringPolicy.automaticUpdateDue(lastAttempt + 29 * 60_000, lastAttempt));
        assertTrue(MonitoringPolicy.automaticUpdateDue(lastAttempt + 30 * 60_000, lastAttempt));
        assertTrue(MonitoringPolicy.automaticUpdateDue(lastAttempt - 1, lastAttempt));
    }

    @Test public void hudPollsOnlyForVisibleMetricsOnAnInteractiveDisplay() {
        assertEquals(0, MonitoringPolicy.gameHudInterval(false, true, true));
        assertEquals(0, MonitoringPolicy.gameHudInterval(true, false, false));
        assertEquals(2_000, MonitoringPolicy.gameHudInterval(true, true, true));
        assertEquals(6_000, MonitoringPolicy.gameHudInterval(true, false, true));
    }

    @Test public void turningOffTheClockPreservesIndependentMonitoring() {
        assertFalse(MonitoringPolicy.requiresService(false, false, false, false, false, false));
        assertTrue(MonitoringPolicy.requiresService(true, false, false, false, false, false));
        assertTrue(MonitoringPolicy.requiresService(false, true, false, false, false, false));
        assertTrue(MonitoringPolicy.requiresService(false, false, true, false, false, false));
        assertTrue(MonitoringPolicy.requiresService(false, false, false, true, false, false));
        assertTrue(MonitoringPolicy.requiresService(false, false, false, false, true, false));
        assertTrue(MonitoringPolicy.requiresService(false, false, false, false, false, true));
    }
}
