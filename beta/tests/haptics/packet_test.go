package main

import (
	"fmt"
	"net"
	"os"
	"os/exec"
	"path/filepath"
	"testing"
	"time"
)

// A scripted local bridge peer, using the original USB exchange, packet layout and signer.
func TestWireHaptics(t *testing.T) {
	dir := os.Getenv("APEX_WIRE")
	to := &net.UDPAddr{IP: net.IPv4(127, 0, 0, 2), Port: port}
	c, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1), Port: port})
	if err != nil {
		t.Fatal(err)
	}
	defer c.Close()
	cmd := exec.Command("java", "-cp", dir, "dev.apexrelay.LiveReceiver", filepath.Join(dir, "live-receive.csv"))
	cmd.Stderr = os.Stderr
	if err := cmd.Start(); err != nil {
		t.Fatal(err)
	}
	defer cmd.Process.Kill()
	id := uint64(546)
	x, err := newExchange(id)
	if err != nil {
		t.Fatal(err)
	}
	var key string
	var rx offer
	for j := 0; j < 20 && key == ""; j++ {
		_, err = c.WriteToUDP(x.hello[:], to)
		if err != nil {
			t.Fatal(err)
		}
		c.SetReadDeadline(time.Now().Add(time.Second))
		n, _, err := c.ReadFromUDP(rx[:])
		if err == nil && n == len(rx) {
			key, _ = x.finish(rx)
		}
	}
	if key == "" {
		t.Fatal("pair")
	}
	send := func(p packet) {
		p.sign(key)
		if _, err := c.WriteToUDP(p[:], to); err != nil {
			t.Fatal(err)
		}
	}
	send(frame('B', id, 0))
	f, err := os.Create(filepath.Join(dir, "live-send.csv"))
	if err != nil {
		t.Fatal(err)
	}
	defer f.Close()
	fmt.Fprintln(f, "seq,strength,send_ns,echo")
	var echo uint32
	c.SetReadDeadline(time.Now().Add(time.Second))
	var first packet
	n, _, err := c.ReadFromUDP(first[:])
	if err != nil || n != 40 || first[3] != 'I' || !first.valid(key) {
		t.Fatalf("waiting for authenticated input n=%d err=%v type=%q valid=%v", n, err, first[:4], first.valid(key))
	}
	echo = be.Uint32(first[12:])
	start := time.Now()
	for i := 0; i < 200; i++ {
		until := start.Add(time.Duration(i+1) * 20 * time.Millisecond)
		c.SetReadDeadline(until)
		for time.Now().Before(until) {
			var in packet
			n, _, err := c.ReadFromUDP(in[:])
			if err != nil {
				if e, ok := err.(net.Error); ok && e.Timeout() {
					break
				}
				t.Fatal(err)
			}
			if n == 40 && in[3] == 'I' && in.valid(key) && be.Uint64(in[4:]) == id {
				echo = be.Uint32(in[12:])
			}
		}
		if echo == 0 {
			t.Fatal("no control frame")
		}
		p := frame('F', id, uint32(i+1))
		be.PutUint32(p[16:], echo)
		p[20] = []byte{57, 20, 15, 0, 8, 9, 47, 230, 14, 26, 180, 22, 135, 66, 32, 200, 255, 0, 29, 66}[i%20]
		p[21] = byte(ac)
		p[22] = 3
		stamp := time.Since(start)
		send(p)
		fmt.Fprintf(f, "%d,%d,%d,%d\n", i+1, p[20], stamp, echo)
	}
	if err := cmd.Wait(); err != nil {
		t.Fatal(err)
	}
}
