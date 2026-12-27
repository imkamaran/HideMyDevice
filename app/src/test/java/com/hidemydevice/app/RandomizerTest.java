package com.hidemydevice.app;

import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class RandomizerTest {
    @Test
    public void allPopulatesValidRandomizableFieldsAndSkipsConfig() {
        for (int i = 0; i < 20; i++) {
            Map<Field, String> values = Randomizer.all();
            for (Field field : Field.values()) {
                if (field.randomizable) {
                    String value = values.get(field);
                    assertNotNull("Missing value for " + field, value);
                    assertTrue("Invalid value for " + field + ": " + value, field.isValid(value));
                } else {
                    assertFalse("Config field should not be randomized: " + field,
                            values.containsKey(field));
                }
            }
            assertTrue("IMEI fails Luhn: " + values.get(Field.IMEI),
                    isValidLuhn(values.get(Field.IMEI)));
            assertTrue("ICCID fails Luhn: " + values.get(Field.SIM_SERIAL),
                    isValidLuhn(values.get(Field.SIM_SERIAL)));
            assertTrue("IMSI should start with operator code",
                    values.get(Field.SUB_ID).startsWith(values.get(Field.SIM_OPERATOR)));
            assertEquals(values.get(Field.SIM_COUNTRY).toUpperCase(java.util.Locale.ROOT),
                    values.get(Field.REGION));
            assertUnicastGloballyAdministeredMac(values.get(Field.WIFI_MAC));
            assertUnicastGloballyAdministeredMac(values.get(Field.BSSID));
            assertUnicastGloballyAdministeredMac(values.get(Field.BT_MAC));
        }
    }

    @Test
    public void linkedModelUpdatesFullDeviceProfile() {
        Map<Field, String> values = Randomizer.linked(Field.MODEL, "");
        assertNotNull(values.get(Field.BRAND));
        assertNotNull(values.get(Field.MANUFACTURER));
        assertNotNull(values.get(Field.DEVICE));
        assertNotNull(values.get(Field.PRODUCT));
        assertNotNull(values.get(Field.BOARD));
        assertNotNull(values.get(Field.HARDWARE));
        assertNotNull(values.get(Field.FINGERPRINT));
        assertTrue(values.get(Field.FINGERPRINT).startsWith(
                values.get(Field.BRAND) + "/" + values.get(Field.PRODUCT) + "/" + values.get(Field.DEVICE) + ":"));
    }

    @Test
    public void linkedOperatorUpdatesLocationConsistently() {
        Map<Field, String> values = Randomizer.linked(Field.SIM_OPERATOR, "");
        assertNotNull(values.get(Field.SIM_OPERATOR_NAME));
        assertNotNull(values.get(Field.SIM_COUNTRY));
        assertNotNull(values.get(Field.TIMEZONE));
        assertNotNull(values.get(Field.REGION));
        assertNotNull(values.get(Field.LATITUDE));
        assertNotNull(values.get(Field.LONGITUDE));
        assertEquals(values.get(Field.SIM_COUNTRY).toUpperCase(java.util.Locale.ROOT),
                values.get(Field.REGION));
    }

    private static void assertUnicastGloballyAdministeredMac(String mac) {
        int firstOctet = Integer.parseInt(mac.substring(0, 2), 16);
        assertEquals("MAC must be unicast and globally administered: " + mac, 0, firstOctet & 0x03);
    }

    private static boolean isValidLuhn(String digits) {
        int sum = 0;
        boolean dbl = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (dbl) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            dbl = !dbl;
        }
        return sum % 10 == 0;
    }
}
