package com.hidemydevice.app;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UpdateCheckerTest {
    @Test
    public void handlesVersionCodePrefixedTags() {
        assertEquals(5L, UpdateChecker.versionCodeOf("5-1.4.0"));
        assertEquals("1.4.0", UpdateChecker.versionNameOf("5-1.4.0", ""));
        assertTrue(UpdateChecker.isNewer("5-1.4.0", 4L, "1.3.0"));
        assertFalse(UpdateChecker.isNewer("4-1.3.0", 4L, "1.3.0"));
        assertFalse(UpdateChecker.isNewer("3-1.2.0", 4L, "1.3.0"));
    }

    @Test
    public void handlesSemverTags() {
        assertEquals(-1L, UpdateChecker.versionCodeOf("v1.4.0"));
        assertEquals("1.4.0", UpdateChecker.versionNameOf("v1.4.0", ""));
        assertTrue(UpdateChecker.isNewer("v1.4.0", 4L, "1.3.0"));
        assertTrue(UpdateChecker.isNewer("v1.3.1", 4L, "1.3.0"));
        assertTrue(UpdateChecker.isNewer("v2.0.0", 4L, "1.3.0"));
        assertFalse(UpdateChecker.isNewer("v1.3.0", 4L, "1.3.0"));
        assertFalse(UpdateChecker.isNewer("v1.2.9", 4L, "1.3.0"));
    }

    @Test
    public void comparesDifferentLengthSemverStrings() {
        assertTrue(UpdateChecker.compareSemver("1.3.1", "1.3") > 0);
        assertEquals(0, UpdateChecker.compareSemver("1.3.0", "1.3"));
        assertTrue(UpdateChecker.compareSemver("1.10.0", "1.9.9") > 0);
        assertEquals(0, UpdateChecker.compareSemver("invalid", "1.3.0"));
    }

    @Test
    public void validatesHttpsUrls() {
        assertTrue(UpdateChecker.isHttpsUrl("https://github.com/imkamaran/HideMyDevice/releases/tag/v1.4.0"));
        assertFalse(UpdateChecker.isHttpsUrl("http://github.com/imkamaran/HideMyDevice"));
        assertFalse(UpdateChecker.isHttpsUrl("javascript:alert(1)"));
        assertFalse(UpdateChecker.isHttpsUrl(""));
        assertFalse(UpdateChecker.isHttpsUrl(null));
    }
}
