package main

import (
	"errors"
	"fmt"
	"net"
	"time"
)

var errAdapterLost = errors.New("adapter disconnected or UDP read failed")

type feeder interface{ send(controls) error }
type reader interface {
	sample(time.Time, controls) (source, float64)
}
type endpoint struct {
	index       uint32
	ip, gateway net.IP
	subnet      *net.IPNet
	label       string
	usb         bool
}

// The GUI reads immutable snapshots. The 4 ms feedback loop never waits for a repaint.
type telemetry struct {
	peer     string
	input    controls
	game     source
	strength byte
	hz       int
}

func serve(c *net.UDPConn, ep endpoint, code string, joy feeder, src reader, stop <-chan struct{}) error {
	return stream(c, ep, code, joy, src, stop, nil)
}

// One owner of the session and joystick. A missing phone produces a
// neutral update even during a game pause or a complete network outage.
func stream(c *net.UDPConn, ep endpoint, code string, joy feeder, src reader, stop <-chan struct{}, publish func(telemetry)) error {
	closed := make(chan struct{})
	defer close(closed)
	inbox := make(chan incoming, 8)
	automatic := code == ""
	if automatic && (!ep.usb || ep.gateway == nil || !ep.subnet.Contains(ep.gateway) || ep.ip.Equal(ep.gateway)) {
		return fmt.Errorf("automatic pairing requires a USB tether gateway")
	}
	go readPackets(c, ep, automatic, inbox, closed)
	var exchange *exchange
	var lastReply time.Time
	s := session{id: newSession()}
	var mix mixer
	var seq uint32
	var lastBeacon, lastFeedback, lastUpdate, lastHello time.Time
	var intensity byte
	var incomingCount, hz int
	var peer string
	rateStart := time.Now()
	flags := byte(0)
	if joy != nil {
		flags |= 1
	}
	if ep.usb {
		flags |= 2
	}
	send := func(p packet, to *net.UDPAddr) { p.sign(code); _, _ = c.WriteToUDP(p[:], to) }
	ticker := time.NewTicker(4 * time.Millisecond)
	defer ticker.Stop()
	if joy != nil {
		defer joy.send(controls{})
		if err := joy.send(controls{}); err != nil {
			return err
		}
	}
	for {
		var input incoming
		select {
		case <-stop:
			return nil
		case msg, open := <-inbox:
			if !open {
				return errAdapterLost
			}
			input = msg
		case <-ticker.C:
		}
		now := time.Now()
		if s.expire(now) {
			if automatic {
				code = ""
				exchange = nil
				lastBeacon = time.Time{}
			}
			mix = mixer{}
			intensity = 0
			hz, incomingCount, peer = 0, 0, ""
			if publish != nil {
				publish(telemetry{})
			}
			if joy != nil {
				if err := joy.send(controls{}); err != nil {
					return err
				}
			}
		}
		if input.frame[3] != 0 && (code == "" || !input.frame.valid(code)) {
			continue
		}
		if s.peer == nil {
			if automatic && exchange == nil {
				var err error
				exchange, err = newExchange(s.id)
				if err != nil {
					return err
				}
			}
			if ep.gateway != nil && now.Sub(lastBeacon) >= 300*time.Millisecond {
				to := &net.UDPAddr{IP: ep.gateway, Port: port}
				if automatic {
					_, _ = c.WriteToUDP(exchange.hello[:], to)
				} else {
					send(frame('B', s.id, 0), to)
				}
				lastBeacon = now
			}
			if automatic && input.reply[0] != 0 && now.Sub(lastReply) >= 50*time.Millisecond {
				lastReply = now
				if key, ok := exchange.finish(input.reply); ok {
					code = key
					send(frame('B', s.id, 0), &input.from)
				}
			}
			if !automatic && input.frame[3] == 'H' && now.Sub(lastHello) > 100*time.Millisecond {
				send(frame('B', s.id, 0), &input.from)
				lastHello = now
			}
		}
		if input.frame[3] == 'I' && s.accept(input, now) {
			if peer == "" {
				peer = s.peer.IP.String()
				rateStart = now
				lastUpdate = time.Time{}
			}
			incomingCount++
			if joy != nil {
				if err := joy.send(s.axes); err != nil {
					return err
				}
			}
		}
		if input.frame[3] != 0 {
			continue
		}
		if s.peer != nil {
			k, f := src.sample(now, s.axes)
			mix.sample(k, f, now)
			if now.Sub(lastFeedback) >= 19*time.Millisecond {
				seq++
				p := frame('F', s.id, seq)
				be.PutUint32(p[16:], s.seq)
				intensity = mix.take()
				p[20] = intensity
				p[21] = byte(mix.kind)
				p[22] = flags
				send(p, s.peer)
				lastFeedback = now
			}
		}
		if publish != nil && s.peer != nil && now.Sub(lastUpdate) >= 32*time.Millisecond {
			if dt := now.Sub(rateStart); dt >= time.Second {
				hz = int(float64(incomingCount)/dt.Seconds() + .5)
				incomingCount = 0
				rateStart = now
			}
			lastUpdate = now
			publish(telemetry{peer, s.axes, mix.kind, intensity, hz})
		}
	}
}
