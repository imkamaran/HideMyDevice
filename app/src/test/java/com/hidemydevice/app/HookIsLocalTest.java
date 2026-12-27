package com.hidemydevice.app;

import org.junit.Test;

import java.net.URI;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HookIsLocalTest {
    @Test
    public void detectsLoopbackAndLocalHosts() {
        assertTrue(Hook.isLocal(null));
        assertTrue(Hook.isLocal(URI.create("http://localhost:8080/test")));
        assertTrue(Hook.isLocal(URI.create("http://127.0.0.1:8080")));
        assertTrue(Hook.isLocal(URI.create("http://[::1]:8080/path")));
        assertTrue(Hook.isLocal(URI.create("http://printer.local")));
    }

    @Test
    public void detectsPrivateIpRanges() {
        assertTrue(Hook.isLocal(URI.create("http://10.0.0.1")));
        assertTrue(Hook.isLocal(URI.create("http://172.16.0.1")));
        assertTrue(Hook.isLocal(URI.create("http://172.31.255.254")));
        assertTrue(Hook.isLocal(URI.create("http://192.168.1.100:8080")));
        assertTrue(Hook.isLocal(URI.create("http://169.254.1.2")));
        assertTrue(Hook.isLocal(URI.create("http://[fd00::1]")));
        assertTrue(Hook.isLocal(URI.create("http://[fe80::1]")));
    }

    @Test
    public void doesNotMisclassifyPublicHosts() {
        assertFalse(Hook.isLocal(URI.create("https://example.com")));
        assertFalse(Hook.isLocal(URI.create("https://10.example.com")));
        assertFalse(Hook.isLocal(URI.create("https://192.168.example.com")));
        assertFalse(Hook.isLocal(URI.create("http://172.15.255.255")));
        assertFalse(Hook.isLocal(URI.create("http://172.32.0.1")));
        assertFalse(Hook.isLocal(URI.create("http://8.8.8.8")));
    }
}
