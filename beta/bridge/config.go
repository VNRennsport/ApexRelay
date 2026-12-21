package main

import (
	"flag"
	"fmt"
	"io"
	"net"
	"strings"
)

const version = "0.4.0"

type runMode int

const (
	driving runMode = iota
	feedback
	testMode
)

var modes = []string{"Drive with vJoy", "Feedback only", "Link test"}
var sources = []string{"Automatic", "Assetto Corsa", "Le Mans Ultimate", "rFactor 2", "vJoy constant force", "Simulated feedback"}

type config struct {
	ip, dll string
	mode    runMode
	game    source
	device  int
}

func options(args []string) (config, error) {
	var c config
	var only bool
	var chosen string
	f := flag.NewFlagSet("ApexBridge", flag.ContinueOnError)
	f.SetOutput(io.Discard)
	f.StringVar(&c.ip, "ip", "", "")
	f.StringVar(&c.dll, "dll", "", "")
	f.IntVar(&c.device, "device", 1, "")
	f.BoolVar(&only, "haptics-only", false, "")
	f.StringVar(&chosen, "source", "auto", "")
	if err := f.Parse(args); err != nil {
		return c, err
	}
	if f.NArg() != 0 {
		return c, fmt.Errorf("unexpected argument %q", f.Arg(0))
	}
	if c.device < 1 || c.device > 16 {
		return c, fmt.Errorf("choose a vJoy device from 1 to 16")
	}
	if c.ip != "" && net.ParseIP(c.ip).To4() == nil {
		return c, fmt.Errorf("enter an IPv4 address for -ip")
	}
	if only {
		c.mode = feedback
	}
	if chosen != "auto" {
		for i, s := range names {
			if chosen == s && i != 0 {
				c.game = source(i)
			}
		}
		if c.game == idle {
			return c, fmt.Errorf("choose auto, ac, lmu, rf2, vjoy or demo for -source")
		}
	}
	if c.game == demo {
		c.mode = testMode
		c.game = idle
	}
	if c.mode == feedback && c.game == vjoy {
		return c, fmt.Errorf("vJoy feedback requires Drive with vJoy mode")
	}
	return c, nil
}

func (c config) source() source {
	if c.mode == testMode {
		return demo
	}
	return c.game
}

// Automatic discovery must never enable a LAN listener on an arbitrary adapter.
func selectAdapter(list []endpoint, target string) (endpoint, string) {
	var usb []endpoint
	for _, a := range list {
		if target != "" && target == a.ip.String() {
			return a, ""
		}
		if a.usb {
			usb = append(usb, a)
		}
	}
	if target != "" {
		return endpoint{}, "Selected adapter unavailable. Reconnect it or choose another adapter."
	}
	if len(usb) == 1 {
		for _, other := range list {
			if !other.usb && other.ip.Equal(usb[0].ip) {
				return endpoint{}, "Two adapters have the same address. Check your network settings."
			}
		}
		return usb[0], ""
	}
	if len(usb) > 1 {
		return endpoint{}, "Multiple USB adapters found. Choose the one connected to your phone."
	}
	return endpoint{}, "Enable USB tethering on your phone or choose an adapter manually."
}

// Match the driver description, never the user-editable adapter name.
func tetherDriver(ifType uint32, description string) bool {
	return (ifType == 6 || ifType == 160) && isUSB(description)
}
func isUSB(name string) bool {
	desc := strings.ToLower(name)
	for _, s := range []string{"rndis", "remote ndis", "usb tether", "ndis based internet sharing", "usb ncm", "usb ethernet ncm", "usb network control model", "cdc-ncm", "mobile remote ndis", "android ethernet", "cdc ncm", "usb ethernet/rndis", "remote network driver interface"} {
		if strings.Contains(desc, s) {
			return true
		}
	}
	return false
}
