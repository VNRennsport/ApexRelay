package main

import (
	"encoding/binary"
	"math"
	"net"
	"testing"
	"time"
)

func TestGameReaders(t *testing.T) {
	for _, tc := range []struct {
		game      source
		offset, n int
	}{{ac, 308, 312}, {lmu, 68, 72}, {rf2, 8, 16}} {
		b := make([]byte, tc.n)
		if tc.game == rf2 {
			binary.LittleEndian.PutUint64(b[tc.offset:], math.Float64bits(-.375))
		} else {
			binary.LittleEndian.PutUint32(b[tc.offset:], math.Float32bits(-.375))
		}
		if f, _, ok := decode(tc.game, b); !ok || f != -.375 {
			t.Fatalf("wrong sample for %v: %v", tc.game, f)
		}
		if _, _, ok := decode(tc.game, b[:tc.n-1]); ok {
			t.Fatal("short mapping accepted")
		}
		for i := range b {
			b[i] = 255
		}
		if _, _, ok := decode(tc.game, b); ok {
			t.Fatal("NaN accepted")
		}
	}
	var a activity
	now := time.Now()
	if a.live(11, now) || !a.live(12, now) || a.live(12, now.Add(360*time.Millisecond)) {
		t.Fatal("activity watchdog")
	}
}
func TestVibration(t *testing.T) {
	var m mixer
	now := time.Now()
	m.sample(ac, .02, now)
	if m.take() != 0 {
		t.Fatal("noise should be suppressed")
	}
	m.sample(ac, -.9, now.Add(4*time.Millisecond))
	m.sample(ac, .02, now.Add(8*time.Millisecond))
	if m.take() != 255 {
		t.Error("impact was lost")
	}
	for i := 3; i < 120; i++ {
		m.sample(ac, .02, now.Add(time.Duration(i)*4*time.Millisecond))
		m.take()
	}
	m.sample(ac, .02, now.Add(480*time.Millisecond))
	if m.take() != 0 {
		t.Error("impact did not decay")
	}
	m.sample(lmu, -.5, now)
	if a := m.take(); a < 45 || a > 65 {
		t.Errorf("unexpected sustained load %d", a)
	}
	m.sample(idle, 1, now)
	if m.take() != 0 {
		t.Error("no source must be silent")
	}
}
func TestSession(t *testing.T) {
	p := frame('I', 77, 50)
	p.sign("654321")
	if !p.valid("654321") || p.valid("987654") {
		t.Fatal("authentication")
	}
	p[16] = 1
	if p.valid("654321") {
		t.Fatal("tampered frame")
	}
	now := time.Now()
	s := session{id: 77}
	msg := incoming{frame: p, from: net.UDPAddr{IP: net.IPv4(10, 0, 0, 1), Port: port}}
	if !s.accept(msg, now) || s.accept(msg, now) {
		t.Fatal("replay")
	}
	be.PutUint32(msg.frame[12:], 49)
	if s.accept(msg, now) {
		t.Fatal("out of order")
	}
	be.PutUint32(msg.frame[12:], 51)
	msg.from.Port++
	if s.accept(msg, now) {
		t.Fatal("peer changed")
	}
	msg.from.Port--
	if s.expire(now.Add(deadman-time.Millisecond)) || !s.expire(now.Add(deadman)) || s.axes != (controls{}) || s.accept(msg, now) {
		t.Fatal("neutral or session rotation failed")
	}
}
func TestJoystickReport(t *testing.T) {
	r := controls{gas: 65535, brake: 32768, buttons: 13}.report(2)
	if r[0] != 2 || r[4] != 16384 || r[5] != 32767 || r[6] != 16384 || r[19] != 13 || r[20] != 0xffffffff {
		t.Fatal(r)
	}
	if (controls{steering: -32767}).report(1)[4] != 0 || (controls{steering: 32767}).report(1)[4] != 32767 {
		t.Fatal("steering limits")
	}
}
