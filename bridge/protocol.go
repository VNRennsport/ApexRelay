// Apex Relay v1: all wire integers are big-endian. Keep in sync with Link.java.
package main

import (
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/binary"
	"math/big"
	"net"
	"time"
)

const port = 40193
const deadman = 200 * time.Millisecond

var be = binary.BigEndian

type controls struct {
	steering            int16
	gas, brake, buttons uint16
}
type packet [40]byte
type incoming struct {
	frame packet
	from  net.UDPAddr
	reply offer
}

func newCode() string {
	n, err := rand.Int(rand.Reader, big.NewInt(900000))
	if err != nil {
		panic(err)
	}
	return n.Add(n, big.NewInt(100000)).String()
}
func newSession() uint64 { var n [8]byte; rand.Read(n[:]); return be.Uint64(n[:]) | 1 }
func frame(kind byte, id uint64, seq uint32) packet {
	p := packet{'A', 'R', '1', kind}
	be.PutUint64(p[4:], id)
	be.PutUint32(p[12:], seq)
	return p
}
func (p *packet) sign(code string) {
	h := hmac.New(sha256.New, []byte(code))
	h.Write(p[:24])
	copy(p[24:], h.Sum(nil))
}
func (p packet) valid(code string) bool {
	if p[0] != 'A' || p[1] != 'R' || p[2] != '1' {
		return false
	}
	tag := [16]byte(p[24:])
	p.sign(code)
	return hmac.Equal(tag[:], p[24:])
}

type session struct {
	id   uint64
	peer *net.UDPAddr
	seq  uint32
	last time.Time
	axes controls
}

func (s *session) expire(now time.Time) bool {
	if s.peer == nil || now.Sub(s.last) < deadman {
		return false
	}
	*s = session{id: newSession()}
	return true
}
func (s *session) accept(msg incoming, now time.Time) bool {
	p, addr := msg.frame, msg.from
	if p[3] != 'I' || be.Uint64(p[4:]) != s.id {
		return false
	}
	seq := be.Uint32(p[12:])
	if s.peer != nil && (!addr.IP.Equal(s.peer.IP) || addr.Port != s.peer.Port || int32(seq-s.seq) <= 0) {
		return false
	}
	c := controls{int16(be.Uint16(p[16:])), be.Uint16(p[18:]), be.Uint16(p[20:]), be.Uint16(p[22:])}
	if c.steering == -32768 || c.buttons & ^uint16(15) != 0 {
		return false
	}
	s.peer = &addr
	s.last = now
	s.seq = seq
	s.axes = c
	return true
}

func readPackets(c *net.UDPConn, ep endpoint, automatic bool, inbox chan<- incoming, closed <-chan struct{}) {
	defer close(inbox)
	var buf [65535]byte
	for {
		n, from, err := c.ReadFromUDP(buf[:])
		if err != nil {
			return
		}
		if !ep.subnet.Contains(from.IP) || (automatic && !ep.acceptsUSB(from)) {
			continue
		}
		msg := incoming{from: *from}
		switch {
		case automatic && n == offerSize && string(buf[:4]) == "AR2R":
			msg.reply = offer(buf[:offerSize])
		case n == 40 && (buf[3] == 'I' || (!automatic && buf[3] == 'H')):
			msg.frame = packet(buf[:40])
		default:
			continue
		}
		// Only the stream owner knows the current session key.
		select {
		case inbox <- msg:
		case <-closed:
			return
		default:
		}
	}
}
