package main

import (
	"bytes"
	"net"
	"os"
	"os/exec"
	"path/filepath"
	"testing"
	"time"
)

type mockJoy struct{ cmds chan controls }

func (j mockJoy) send(c controls) error { j.cmds <- c; return nil }

type testFeed struct{}

func (testFeed) sample(_ time.Time, c controls) (source, float64) { return ac, float64(c.gas) / 65535 }

// Set APEX_INTEGRATION=1 on a Unix host with a JDK to use the real phone
// codec and I/O thread against the Go server on a loopback /8 network.
func TestPhone(t *testing.T) {
	if os.Getenv("APEX_INTEGRATION") == "" {
		t.Skip("requires JDK and 127.0.0.2 loopback")
	}
	dir := compilePhone(t)
	for _, kind := range []string{"usb", "beacon", "manual"} {
		addr := &net.UDPAddr{IP: net.ParseIP("127.0.0.1"), Port: port}
		c, err := net.ListenUDP("udp4", addr)
		if err != nil {
			t.Fatal(err)
		}
		_, subnet, _ := net.ParseCIDR("127.0.0.0/8")
		ep := endpoint{ip: addr.IP, subnet: subnet, usb: true}
		args := []string{"-cp", dir, "dev.apexrelay.Phone"}
		code := "654321"
		if kind == "manual" {
			args = append(args, "manual")
		} else {
			ep.gateway = net.ParseIP("127.0.0.2")
			if kind == "usb" {
				code = ""
				args = append(args, kind)
			}
		}
		j := mockJoy{make(chan controls, 1024)}
		stop := make(chan struct{})
		done := make(chan error, 1)
		go func() { done <- serve(c, ep, code, j, testFeed{}, stop) }()
		out, err := exec.Command("java", args...).CombinedOutput()
		time.Sleep(300 * time.Millisecond)
		beforeClose := len(j.cmds)
		close(stop)
		runErr := <-done
		c.Close()
		if err != nil || runErr != nil {
			t.Fatalf("%s %v %v", out, err, runErr)
		}
		if beforeClose < 6 {
			t.Fatal("too few control packets")
		}
		for i := 0; i < beforeClose; i++ {
			got := <-j.cmds
			if i == 0 || i == beforeClose-1 {
				if got != (controls{}) {
					t.Fatal("did not release on timeout", got)
				}
			} else if got != (controls{-16383, 65535, 16384, 9}) {
				t.Fatal("axes changed", got)
			}
		}
	}
}

// Verify that the controls shown in the GUI come from the authenticated session
// and reset when packets stop. Use ephemeral ports so tests can run side by side.
func TestLiveMonitor(t *testing.T) {
	server, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)})
	if err != nil {
		t.Fatal(err)
	}
	defer server.Close()
	client, err := net.DialUDP("udp4", nil, server.LocalAddr().(*net.UDPAddr))
	if err != nil {
		t.Fatal(err)
	}
	defer client.Close()
	client.SetDeadline(time.Now().Add(time.Second * 3))
	_, subnet, _ := net.ParseCIDR("127.0.0.0/8")
	stop := make(chan struct{})
	done := make(chan error, 1)
	ticks := make(chan telemetry, 100)
	const code = "806725"
	go func() {
		done <- stream(server, endpoint{subnet: subnet}, code, nil, testFeed{}, stop, func(v telemetry) { ticks <- v })
	}()
	defer func() {
		close(stop)
		if err := <-done; err != nil {
			t.Error(err)
		}
	}()
	hello := frame('H', 0, 0)
	hello.sign(code)
	if _, err := client.Write(hello[:]); err != nil {
		t.Fatal(err)
	}
	var b packet
	if _, err := client.Read(b[:]); err != nil || !b.valid(code) || b[3] != 'B' {
		t.Fatal("missing beacon", err)
	}
	in := frame('I', be.Uint64(b[4:]), 1)
	be.PutUint16(in[16:], 12000)
	be.PutUint16(in[18:], 48500)
	be.PutUint16(in[20:], 4200)
	be.PutUint16(in[22:], 9)
	in.sign(code)
	if _, err := client.Write(in[:]); err != nil {
		t.Fatal(err)
	}
	timeout := time.After(3 * time.Second)
	live := false
	for {
		select {
		case x := <-ticks:
			if x.peer == "" {
				if !live || x != (telemetry{}) {
					t.Fatalf("no reset: %+v", x)
				}
				return
			}
			if x.input != (controls{12000, 48500, 4200, 9}) || x.game != ac || x.strength == 0 {
				t.Fatalf("telemetry mismatch: %+v", x)
			}
			live = true
		case <-timeout:
			t.Fatal("missing GUI report")
		}
	}
}

// USB appears after the phone starts. Remove the PC, then restore the cable
// with new addresses on both ends. Keep the same Java Link throughout.
func TestUSBReplug(t *testing.T) {
	if os.Getenv("APEX_INTEGRATION") == "" {
		t.Skip("requires JDK and IPv4 loopback")
	}
	dir := compilePhone(t)
	cmd := exec.Command("java", "-cp", dir, "dev.apexrelay.Phone", "replug")
	var log bytes.Buffer
	cmd.Stdout = &log
	cmd.Stderr = &log
	if err := cmd.Start(); err != nil {
		t.Fatal(err)
	}
	defer cmd.Process.Kill()
	for _, host := range []byte{1, 3} {
		ep := endpoint{ip: net.IPv4(127, 0, 0, host), gateway: net.IPv4(127, 0, 0, host+1), usb: true,
			subnet: &net.IPNet{IP: net.IPv4(127, 0, 0, 0), Mask: net.CIDRMask(8, 32)}}
		server, err := net.ListenUDP("udp4", &net.UDPAddr{IP: ep.ip, Port: port})
		if err != nil {
			t.Fatal(err)
		}
		stop := make(chan struct{})
		done := make(chan error, 1)
		seen := make(chan bool, 1)
		go func() {
			done <- stream(server, ep, "", nil, testFeed{}, stop, func(v telemetry) {
				if v.peer == ep.gateway.String() && v.input.gas == 65535 {
					select {
					case seen <- true:
					default:
					}
				}
			})
		}()
		var paired bool
		select {
		case <-seen:
			paired = true
		case <-time.After(7 * time.Second):
		}
		time.Sleep(200 * time.Millisecond)
		close(stop)
		err = <-done
		server.Close()
		if !paired || err != nil {
			t.Fatalf("pair on %v failed: %v", ep.ip, err)
		}
		if host == 1 {
			time.Sleep(800 * time.Millisecond)
		}
	}
	if err := cmd.Wait(); err != nil {
		t.Fatalf("%v %s", err, log.String())
	}
}

func compilePhone(t *testing.T) string {
	t.Helper()
	dir := t.TempDir()
	src := "../android/app/src/main/java/dev/apexrelay"
	cmd := exec.Command("javac", "-d", dir, filepath.Join(src, "Link.java"), filepath.Join(src, "UsbPairing.java"), filepath.Join(src, "UsbTether.java"), filepath.Join(src, "Drive.java"), "../tests/Phone.java")
	if log, err := cmd.CombinedOutput(); err != nil {
		t.Fatalf("%v %s", err, log)
	}
	return dir
}
