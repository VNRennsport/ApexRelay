package dev.apexrelay;

import static org.junit.Assert.*;

import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import org.junit.Test;

public class UsbTest {
  @Test
  public void onlyTetherInterfaces() throws Exception {
    InetAddress phone = InetAddress.getByName("192.168.42.129");
    for (String name : new String[] {"rndis0", "usb0", "ncm0", "rndis_ipa0", "usbnet1"}) {
      UsbTether.Route route = UsbTether.check(name, phone, 24);
      assertNotNull(name, route);
      assertTrue(route.contains(InetAddress.getByName("192.168.42.101")));
      assertFalse(route.contains(phone));
      for (String peer :
          new String[] {"192.168.42.0", "192.168.42.255", "192.168.43.4", "127.0.0.1", "::1"})
        assertFalse(peer, route.contains(InetAddress.getByName(peer)));
    }
    for (String name :
        new String[] {
          "eth0", "wlan0", "swlan0", "ap0", "bt-pan", "tun0", "rmnet_data1", "usbtunnel", "lo"
        }) assertNull(name, UsbTether.check(name, phone, 24));
    assertNull(UsbTether.check("usb0", phone, 0));
    assertNull(UsbTether.check("rndis0", InetAddress.getByName("198.51.100.1"), 24));
    assertNull(UsbTether.check("ncm0", InetAddress.getByName("::1"), 64));
  }

  @Test(expected = IllegalArgumentException.class)
  public void noAutomaticPairingToManualIP() throws Exception {
    new Link("", InetAddress.getByName("192.168.1.2"), null);
  }

  @Test
  public void malformedOffer() {
    byte[] packet =
        ByteBuffer.allocate(UsbPairing.SIZE)
            .putInt(UsbPairing.OFFER)
            .putLong(11L)
            .put((byte) 4)
            .array();
    try {
      new UsbPairing(packet);
      fail("Invalid point accepted");
    } catch (GeneralSecurityException | IllegalArgumentException expected) {
    }
  }
}
