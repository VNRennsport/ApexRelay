package dev.apexrelay;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.*;
import java.util.Arrays;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Ephemeral P-256 exchange on the tether only. See bridge/usb.go for its peer. */
final class UsbPairing {
  static final int SIZE = 4 + 8 + 65;
  static final int OFFER = 0x41523255; // AR2U
  private static final int REPLY = 0x41523252; // AR2R

  final byte[] response;
  final Link.Codec codec;
  final long id;

  UsbPairing(byte[] hello) throws GeneralSecurityException {
    ByteBuffer input = ByteBuffer.wrap(hello);
    id = input.getLong(4);
    if (input.getInt(0) != OFFER || id == 0 || hello[12] != 4)
      throw new InvalidKeyException("Invalid USB offer");
    KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
    generator.initialize(new ECGenParameterSpec("secp256r1"));
    KeyPair pair = generator.generateKeyPair();
    ECPublicKey pub = (ECPublicKey) pair.getPublic();
    ECPoint point =
        new ECPoint(
            new BigInteger(1, Arrays.copyOfRange(hello, 13, 45)),
            new BigInteger(1, Arrays.copyOfRange(hello, 45, SIZE)));
    PublicKey pc =
        KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(point, pub.getParams()));
    KeyAgreement ecdh = KeyAgreement.getInstance("ECDH");
    ecdh.init(pair.getPrivate());
    ecdh.doPhase(pc, true);

    ByteBuffer out = ByteBuffer.allocate(SIZE);
    out.putInt(REPLY).putLong(id).put((byte) 4);
    coordinate(out, pub.getW().getAffineX());
    coordinate(out, pub.getW().getAffineY());
    response = out.array();
    Mac kdf = Mac.getInstance("HmacSHA256");
    kdf.init(new SecretKeySpec(ecdh.generateSecret(), "HmacSHA256"));
    kdf.update(hello, 0, SIZE);
    codec = new Link.Codec(kdf.doFinal(response));
  }

  private static void coordinate(ByteBuffer out, BigInteger value) {
    byte[] bytes = value.toByteArray();
    for (int i = bytes.length; i < 32; i++) out.put((byte) 0);
    out.put(bytes, Math.max(0, bytes.length - 32), Math.min(32, bytes.length));
  }
}
