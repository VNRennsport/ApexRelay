package main

import (
	"crypto/ecdh"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"net"
)

// Windows sends a public key only to the gateway of a recognized tether.
// The phone must also see a local USB interface. The cable is the trust
// boundary: ECDH protects against passive listeners, not an active relay.
const offerSize = 4 + 8 + 65

type offer [offerSize]byte
type exchange struct {
	key   *ecdh.PrivateKey
	hello offer
}

func newExchange(id uint64) (*exchange, error) {
	key, err := ecdh.P256().GenerateKey(rand.Reader)
	if err != nil {
		return nil, err
	}
	x := &exchange{key: key}
	copy(x.hello[:], "AR2U")
	be.PutUint64(x.hello[4:], id)
	copy(x.hello[12:], key.PublicKey().Bytes())
	return x, nil
}

func (x *exchange) finish(reply offer) (string, bool) {
	if string(reply[:4]) != "AR2R" || be.Uint64(reply[4:]) != be.Uint64(x.hello[4:]) {
		return "", false
	}
	pub, err := ecdh.P256().NewPublicKey(reply[12:])
	if err != nil {
		return "", false
	}
	shared, err := x.key.ECDH(pub)
	if err != nil {
		return "", false
	}
	mac := hmac.New(sha256.New, shared)
	mac.Write(x.hello[:])
	mac.Write(reply[:])
	return string(mac.Sum(nil)), true
}

func validGateway(ip, gw net.IP, subnet *net.IPNet) bool {
	if ip.To4() == nil || !ip.IsPrivate() || gw.To4() == nil || !gw.IsPrivate() ||
		ip.Equal(gw) || !subnet.Contains(gw) || !subnet.Contains(ip) {
		return false
	}
	bits, _ := subnet.Mask.Size()
	if bits < 8 || bits > 30 {
		return false
	}
	host := be.Uint32(gw.To4()) & ^be.Uint32(subnet.Mask)
	return host != 0 && host != ^be.Uint32(subnet.Mask)
}

// A manual selection always requests the legacy PIN exchange, including
// when the user explicitly selects the USB adapter for an older phone.
func (c config) autoUSB(ep endpoint) bool {
	return c.ip == "" && ep.usb && ep.gateway != nil
}
func (ep endpoint) acceptsUSB(from *net.UDPAddr) bool {
	return ep.usb && ep.gateway != nil && from.Port == port && ep.gateway.Equal(from.IP)
}
