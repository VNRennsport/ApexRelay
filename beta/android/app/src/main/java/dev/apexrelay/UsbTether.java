package dev.apexrelay;

import java.net.*;
import java.util.Enumeration;
import java.util.Locale;
import java.util.regex.Pattern;

/** Discover the downstream interface, which Android does not expose as the default Network. */
final class UsbTether {
  interface Finder {
    Route find() throws SocketException;
  }

  // Includes AOSP rndis0, usb0 and ncm0 and common vendor variants.
  private static final Pattern USB =
      Pattern.compile("(?:rndis(?:_ipa)?|usb(?:net)?|ncm|cdc_ncm)\\d*(?:\\.\\d+)?");

  static final class Route {
    final InetAddress address;
    final int prefix;

    Route(InetAddress address, int prefix) {
      this.address = address;
      this.prefix = prefix;
    }

    boolean contains(InetAddress peer) {
      if (!(peer instanceof Inet4Address) || peer.equals(address)) return false;
      int mask = -1 << (32 - prefix);
      int remote = ipv4(peer);
      return ((remote ^ ipv4(address)) & mask) == 0
          && (remote & ~mask) != 0
          && (remote & ~mask) != ~mask;
    }

    private int ipv4(InetAddress a) {
      byte[] b = a.getAddress();
      return (b[0] << 24) | ((b[1] & 255) << 16) | ((b[2] & 255) << 8) | (b[3] & 255);
    }

    boolean matches(Route other) {
      return other != null && address.equals(other.address) && prefix == other.prefix;
    }
  }

  static Route check(String name, InetAddress ip, int prefix) {
    if (name == null
        || !USB.matcher(name.toLowerCase(Locale.ROOT)).matches()
        || !(ip instanceof Inet4Address)
        || !ip.isSiteLocalAddress()
        || prefix < 8
        || prefix > 30) return null;
    return new Route(ip, prefix);
  }

  static Route find() throws SocketException {
    Enumeration<NetworkInterface> all;
    try {
      all = NetworkInterface.getNetworkInterfaces();
    } catch (NullPointerException ex) {
      // On Android before S a virtual child can briefly outlive its parent
      // during a network change. Wait for a consistent interface list.
      return null;
    }
    Route result = null;
    while (all != null && all.hasMoreElements()) {
      NetworkInterface nic = all.nextElement();
      for (InterfaceAddress address : nic.getInterfaceAddresses()) {
        Route candidate =
            check(nic.getName(), address.getAddress(), address.getNetworkPrefixLength());
        if (candidate == null) continue;
        if (result != null && !result.matches(candidate)) return null;
        result = candidate;
      }
    }
    return result;
  }
}
