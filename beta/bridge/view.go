package main

import (
	"fmt"
	"strings"
)

const width, height = 840, 586

type action int

const (
	none action = iota
	adapterBox
	refresh
	modeBox
	sourceBox
	deviceBox
	power
	guide
	driver
	controllers
)

type rect struct{ x, y, w, h float64 }

var bounds = []rect{
	adapterBox:  {43, 162, 271, 42},
	refresh:     {221, 130, 93, 30},
	modeBox:     {43, 234, 271, 42},
	sourceBox:   {43, 306, 271, 42},
	deviceBox:   {43, 378, 271, 42},
	power:       {43, 443, 271, 49},
	guide:       {674, 16, 144, 38},
	driver:      {43, 449, 170, 39},
	controllers: {223, 449, 195, 39},
}

type stage int

const (
	ready stage = iota
	starting
	waiting
	online
	lost
	stopping
	failed
)

type screen struct {
	cfg                                   config
	state                                 stage
	t                                     telemetry
	adapter, ip, pin, problem, issue      string
	automatic, usb, help, scanning, armed bool
	hot, down, focus                      action
}

func (s screen) running() bool {
	return s.state == waiting || s.state == online || s.state == lost
}
func (s screen) shouldStart() bool {
	return s.armed && s.state == ready && s.issue == "" && s.ip != "" && (s.automatic || s.cfg.ip != "")
}
func (ep endpoint) sameAdapter(other endpoint) bool {
	return ep.index == other.index && ep.usb == other.usb && ep.ip.Equal(other.ip) && ep.gateway.Equal(other.gateway) && ep.subnet.String() == other.subnet.String()
}

func (s screen) enabled(a action) bool {
	if a == guide {
		return true
	}
	if s.help {
		return a == driver || a == controllers
	}
	if a == power {
		return s.state != stopping && s.state != starting && s.issue == ""
	}
	if s.state != ready && s.state != failed {
		return false
	}
	switch a {
	case refresh:
		return !s.scanning
	case modeBox, adapterBox:
		return true
	case sourceBox:
		return s.cfg.mode != testMode
	case deviceBox:
		return s.cfg.mode == driving
	}
	return false
}
func (s screen) hit(x, y float64) action {
	for n, r := range bounds {
		if x >= r.x && x < r.x+r.w && y >= r.y && y < r.y+r.h && s.enabled(action(n)) {
			return action(n)
		}
	}
	return none
}
func (s *screen) tab(back bool) {
	step := 1
	if back {
		step = len(bounds) - 1
	}
	for i := 0; i < len(bounds); i++ {
		s.focus = action((int(s.focus) + step) % len(bounds))
		if s.enabled(s.focus) {
			return
		}
	}
}
func (s screen) status() (string, string) {
	switch s.state {
	case starting:
		return "Starting bridge", amber
	case waiting:
		return "Waiting for phone", amber
	case online:
		return "Phone connected", lime
	case lost:
		return "Connection lost", red
	case stopping:
		return "Stopping bridge", amber
	case failed:
		return "Check setup", red
	}
	if s.issue != "" {
		if s.armed && s.cfg.ip == "" {
			return "Waiting for USB", muted
		}
		return "No adapter", muted
	}
	return "Ready to start", muted
}
func (s screen) message() (string, string) {
	switch s.state {
	case failed:
		return "Bridge stopped", s.problem
	case stopping:
		return "Stopping the bridge", "Releasing the controller and closing the network connection."
	case starting:
		return "Starting the bridge", "Opening the selected adapter and checking the bridge settings."
	case waiting:
		if s.automatic {
			return "USB pairing is automatic", "Open Apex Relay on your tethered phone. If needed, choose Auto USB in Link setup."
		}
		return "Pair manually", "On your phone, open Link setup and choose Use PIN. Enter the PIN and PC address, then tap Connect."
	case lost:
		if s.automatic {
			return "Reconnecting over USB", "Check the cable and turn on USB tethering. Keep Apex Relay open on your phone."
		}
		return "Waiting for your phone to reconnect", "Check the PC address and PIN in Link setup on your phone."
	case online:
		if s.cfg.mode == testMode {
			return "Link test active", "Tap Start Playing on your phone. Tilt or swipe to test vibration without sending inputs to a game."
		}
		if s.cfg.mode == feedback {
			return "Feedback only", "Tap Start Playing and drive with your usual controller. The bridge sends game forces to your phone."
		}
		return fmt.Sprintf("vJoy device %d connected", s.cfg.device), "Tap Start Playing on the phone. Bind X to steering, Y to throttle and Z to brake in your game."
	}
	if s.issue != "" {
		return "Connect your phone", s.issue
	}
	if s.cfg.mode == testMode {
		return "Test the connection", "Start the bridge to try steering, pedals and phone vibration without a driver or game."
	}
	if s.cfg.mode == feedback {
		return "Use your own wheel or gamepad", "Start the bridge to send game feedback to the phone. This mode works without vJoy."
	}
	if s.automatic {
		return "Ready to connect", "Start the bridge and open Apex Relay on your phone. USB pairing needs no PIN."
	}
	return "Manual pairing", "Start the bridge to generate a PIN. Use Link setup on your phone to enter it."
}
func (s *screen) network(ep endpoint, issue string) {
	s.issue = issue
	s.ip = ""
	if ep.ip != nil {
		s.ip = ep.ip.String()
	}
	s.usb = ep.usb
	s.automatic = s.cfg.autoUSB(ep)
	s.adapter = "USB tethering (auto)"
	if s.cfg.ip != "" {
		if s.ip == "" {
			s.adapter = s.cfg.ip + " (offline)"
		} else {
			s.adapter = strings.Split(ep.label, " / ")[0] + "  ·  " + s.ip
		}
	}
}
func (s *screen) update(t telemetry) {
	s.t = t
	if t.peer != "" {
		s.state = online
	} else if s.state == online || s.state == lost {
		s.state = lost
	} else {
		s.state = waiting
	}
}
func (s *screen) changeMode(m runMode) {
	s.cfg.mode = m
	if m == feedback && s.cfg.game == vjoy {
		s.cfg.game = idle
	}
}
