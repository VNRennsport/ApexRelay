package main

import (
	"bytes"
	"image"
	"image/png"
	"net"
	"os"
	"path/filepath"
	"testing"
)

func testUSB() endpoint {
	return endpoint{ip: net.IPv4(192, 168, 42, 109), gateway: net.IPv4(192, 168, 42, 1), label: "USB Ethernet", usb: true}
}
func TestPreferUSB(t *testing.T) {
	a := testUSB()
	eth := endpoint{ip: net.IPv4(10, 0, 0, 41)}
	if e, _ := selectAdapter([]endpoint{eth, a}, ""); !e.ip.Equal(a.ip) {
		t.Fatal("USB must win")
	}
	for _, list := range [][]endpoint{nil, {eth}, {a, a}} {
		if e, msg := selectAdapter(list, ""); e.ip != nil || msg == "" {
			t.Fatal("expected explicit choice")
		}
	}
	if e, _ := selectAdapter([]endpoint{eth, a}, eth.ip.String()); !e.ip.Equal(eth.ip) {
		t.Fatal("manual adapter ignored")
	}
	if !isUSB("Remote NDIS based Internet Sharing Device") || isUSB("Wireless LAN") {
		t.Fatal("adapter detection")
	}
}
func TestModes(t *testing.T) {
	c, err := options([]string{"-ip", "192.168.42.102", "-source", "demo"})
	if err != nil || c.mode != testMode || c.source() != demo {
		t.Fatal(c, err)
	}
	c, err = options([]string{"-haptics-only", "-source", "ac"})
	if err != nil || c.mode != feedback || c.source() != ac {
		t.Fatal(c, err)
	}
	for _, args := range [][]string{{"-device", "17"}, {"-source", "unknown"}, {"-ip", "no"}, {"-haptics-only", "-source", "vjoy"}} {
		if _, e := options(args); e == nil {
			t.Fatal(args)
		}
	}
	s := screen{cfg: config{game: vjoy}}
	s.changeMode(feedback)
	if s.cfg.game != idle || s.enabled(deviceBox) {
		t.Fatal("bad feedback setup")
	}
	s.changeMode(testMode)
	if s.enabled(sourceBox) || s.cfg.source() != demo {
		t.Fatal("source must be simulated")
	}
}
func TestLifeCycle(t *testing.T) {
	var s screen
	s.update(telemetry{})
	if s.state != waiting || s.enabled(modeBox) {
		t.Fatal("waiting")
	}
	data := telemetry{peer: "192.168.42.1", input: controls{buttons: 3}}
	s.update(data)
	if s.state != online || s.t != data {
		t.Fatal("online")
	}
	s.update(telemetry{})
	if s.state != lost || s.t.input.buttons != 0 {
		t.Fatal("timed out")
	}
	s.update(data)
	if s.state != online {
		t.Fatal("reconnect")
	}
}
func screenshots() map[string]screen {
	s := screen{cfg: config{device: 1}}
	s.network(testUSB(), "")
	shots := map[string]screen{"ready": s}
	s.help = true
	shots["guide"] = s
	s.help = false
	s.state = waiting
	manual := s
	manual.cfg.ip = s.ip
	manual.network(testUSB(), "")
	manual.pin = "824615"
	shots["manual"] = manual
	shots["pair"] = s
	s.update(telemetry{peer: "192.168.42.1", hz: 100, game: ac, input: controls{steering: 10639, gas: 49772, brake: 7785, buttons: 2}, strength: 161})
	shots["live"] = s
	s.update(telemetry{})
	shots["lost"] = s
	s = screen{cfg: config{device: 1}}
	s.network(selectAdapter(nil, ""))
	shots["usb"] = s
	return shots
}
func TestBridgeScreens(t *testing.T) {
	p := newPainter(width, height)
	for n, s := range screenshots() {
		img := p.render(s)
		if img.Bounds() != (image.Rect(0, 0, width, height)) {
			t.Fatal(n)
		}
		if os.Getenv("APEX_SCREENS") != "" {
			f, e := os.Create(filepath.Join(os.Getenv("APEX_SCREENS"), n+".png"))
			if e != nil {
				t.Fatal(e)
			}
			if e = png.Encode(f, img); e != nil {
				t.Fatal(e)
			}
			f.Close()
		}
	}
}
func BenchmarkPaint(b *testing.B) {
	s := screenshots()["live"]
	p := newPainter(width, height)
	for i := 0; i < b.N; i++ {
		p.render(s)
	}
}

func TestKeyboardAndPointer(t *testing.T) {
	s := screenshots()["ready"]
	if s.hit(80, 170) != adapterBox || s.hit(160, 469) != power || s.hit(713, 30) != guide {
		t.Fatal("hit test")
	}
	s.tab(false)
	if s.focus != adapterBox {
		t.Fatal("first control")
	}
	s.tab(true)
	if s.focus != guide {
		t.Fatal("reverse tab")
	}
	s.state = waiting
	if s.hit(80, 170) != none || s.hit(160, 469) != power {
		t.Fatal("active session changes")
	}
	s.help = true
	s.tab(false)
	if s.focus != driver || s.hit(710, 32) != guide {
		t.Fatal("guide controls")
	}
}

func TestRedraw(t *testing.T) {
	for _, pct := range []int{85, 100, 125, 150, 200} {
		w, h := width*pct/100, height*pct/100
		p := newPainter(w, h)
		s := screenshots()["live"]
		p.render(s)
		s.t = telemetry{peer: "10.1.2.3", input: controls{steering: -32767, gas: 0, brake: 65535, buttons: 13}, game: lmu}
		a := p.render(s)
		b := newPainter(w, h).render(s)
		if !bytes.Equal(a.Pix, b.Pix) {
			t.Fatalf("missed update at %d percent", pct)
		}
	}
}
