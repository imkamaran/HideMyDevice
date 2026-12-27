package com.hidemydevice.app;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FieldTest {
    @Test
    public void normalizeCasingAndWhitespace() {
        assertEquals("us", Field.SIM_COUNTRY.normalize("  US "));
        assertEquals("GB", Field.REGION.normalize(" gb "));
        assertEquals("", Field.IMEI.normalize("   "));
        assertEquals("", Field.IMEI.normalize(null));
    }

    @Test
    public void simCountryAcceptsUpperAndLowerCase() {
        assertTrue(Field.SIM_COUNTRY.isValid("us"));
        assertTrue(Field.SIM_COUNTRY.isValid("US"));
        assertFalse(Field.SIM_COUNTRY.isValid("USA"));
        assertFalse(Field.SIM_COUNTRY.isValid("12"));
    }

    @Test
    public void timezoneChecksPlatformIds() {
        assertTrue(Field.TIMEZONE.isValid("America/New_York"));
        assertTrue(Field.TIMEZONE.isValid("UTC"));
        assertFalse(Field.TIMEZONE.isValid("Atlantis/Nowhere"));
    }

    @Test
    public void coordinatesEnforceRange() {
        assertTrue(Field.LATITUDE.isValid("90"));
        assertTrue(Field.LATITUDE.isValid("-90"));
        assertTrue(Field.LATITUDE.isValid("40.7128"));
        assertFalse(Field.LATITUDE.isValid("90.0001"));
        assertFalse(Field.LATITUDE.isValid("-91"));

        assertTrue(Field.LONGITUDE.isValid("180"));
        assertTrue(Field.LONGITUDE.isValid("-180"));
        assertFalse(Field.LONGITUDE.isValid("180.1"));
        assertFalse(Field.LONGITUDE.isValid("-181"));
    }

    @Test
    public void proxyPortRange() {
        assertTrue(Field.PROXY_PORT.isValid("1"));
        assertTrue(Field.PROXY_PORT.isValid("8080"));
        assertTrue(Field.PROXY_PORT.isValid("65535"));
        assertFalse(Field.PROXY_PORT.isValid("0"));
        assertFalse(Field.PROXY_PORT.isValid("65536"));
        assertFalse(Field.PROXY_PORT.isValid("abc"));
    }

    @Test
    public void imeiAndMacValidation() {
        assertTrue(Field.IMEI.isValid("351234567890123"));
        assertFalse(Field.IMEI.isValid("35123456789012"));
        assertFalse(Field.IMEI.isValid("35123456789012a"));

        assertTrue(Field.WIFI_MAC.isValid("aa:bb:cc:dd:ee:ff"));
        assertTrue(Field.BT_MAC.isValid("AA:BB:CC:DD:EE:FF"));
        assertFalse(Field.WIFI_MAC.isValid("aa-bb-cc-dd-ee-ff"));
        assertFalse(Field.WIFI_MAC.isValid("zz:bb:cc:dd:ee:ff"));
    }
}
