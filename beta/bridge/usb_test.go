package main

import (
	"net"
	"testing"
)

func TestUSBPolicy(t *testing.T) {
	ep := testUSB()
	_, ep.subnet, _ = net.ParseCIDR("192.168.42.0/24")
	if !tetherDriver(6, "Remote NDIS Compatible Device") || !tetherDriver(6, "USB NCM Host Device") ||
		tetherDriver(71, "USB NCM") || tetherDriver(6, "Intel Ethernet") || tetherDriver(6, "USB Gigabit Ethernet") {
		t.Fatal("USB driver detection")
	}
	if !validGateway(ep.ip, ep.gateway, ep.subnet) {
		t.Fatal("real gateway ignored")
	}
	for _, s := range []string{"192.168.42.255", "192.168.42.0", ep.ip.String(), "192.168.0.1", "0.0.0.0", "8.8.8.8", "::1"} {
		if validGateway(ep.ip, net.ParseIP(s), ep.subnet) {
			t.Fatal("unsafe gateway", s)
		}
	}
	if !ep.acceptsUSB(&net.UDPAddr{IP: ep.gateway, Port: port}) || ep.acceptsUSB(&net.UDPAddr{IP: ep.gateway, Port: port + 1}) ||
		ep.acceptsUSB(&net.UDPAddr{IP: net.ParseIP("192.168.42.111"), Port: port}) {
		t.Fatal("only the phone is eligible")
	}
	s := screen{armed: true}
	s.network(ep, "")
	if !s.shouldStart() || !s.automatic {
		t.Fatal("missed automatic startup")
	}
	s.armed = false
	if s.shouldStart() {
		t.Fatal("stop must persist")
	}
	s.armed = true
	s.cfg.ip = ep.ip.String()
	s.network(ep, "")
	if s.automatic {
		t.Fatal("manual selection requires PIN")
	}
	s.cfg.ip = ""
	other := ep
	other.usb = false
	s.network(other, "")
	if s.shouldStart() || s.automatic || other.acceptsUSB(&net.UDPAddr{IP: ep.gateway, Port: port}) {
		t.Fatal("LAN accepted")
	}
	other = ep
	other.gateway = nil
	s.network(other, "")
	if s.shouldStart() || s.automatic {
		t.Fatal("missing gateway")
	}
	other = ep
	other.index++
	if ep.sameAdapter(other) || !ep.sameAdapter(ep) {
		t.Fatal("adapter replacement missed")
	}
	if e, _ := selectAdapter([]endpoint{ep, {ip: ep.ip}}, ""); e.ip != nil {
		t.Fatal("ambiguous adapter allowed")
	}
}
func TestUSBKeys(t *testing.T) {
	x, err := newExchange(32)
	if err != nil {
		t.Fatal(err)
	}
	y, err := newExchange(32)
	if err != nil {
		t.Fatal(err)
	}
	reply := y.hello
	if _, ok := x.finish(reply); ok {
		t.Fatal("reflected offer accepted")
	}
	reply[3] = 'R'
	k, ok := x.finish(reply)
	if !ok || len(k) != 32 {
		t.Fatal("invalid key")
	}
	z, err := newExchange(33)
	if err != nil {
		t.Fatal(err)
	}
	if _, ok := z.finish(reply); ok {
		t.Fatal("stale reply accepted")
	}
	be.PutUint64(reply[4:], 33)
	l, ok := z.finish(reply)
	if !ok || l == k {
		t.Fatal("key reuse")
	}
	p := frame('I', 33, 1)
	p.sign(k)
	if p.valid(l) {
		t.Fatal("old key accepted")
	}
	reply[12] = 0
	if _, ok := z.finish(reply); ok {
		t.Fatal("malformed curve point")
	}
}
