package main

import (
	"encoding/binary"
	"math"
	"time"
)

type source uint8

const (
	idle source = iota
	ac
	lmu
	rf2
	vjoy
	demo
)

var names = []string{"waiting", "ac", "lmu", "rf2", "vjoy", "demo"}
var mappings = []struct {
	name   string
	length int
}{
	ac:  {`Local\acpmf_physics`, 312},
	lmu: {"LMU_Data", 72},
	rf2: {"$rFactor2SMMP_ForceFeedback$", 16},
}

func clamp(x float64) float64 { return math.Max(0, math.Min(1, x)) }

// Only the prefix through the requested field is mapped, read-only.
// rF2's single double does not advance the version block. Watch its bits.
func decode(which source, b []byte) (force float64, mark uint64, ok bool) {
	if which < ac || which > rf2 || len(b) < mappings[which].length {
		return
	}
	le := binary.LittleEndian
	switch which {
	case ac: // Physics.finalFF, packetId
		force = float64(math.Float32frombits(le.Uint32(b[308:])))
		mark = uint64(le.Uint32(b))
	case lmu: // 16 event counters (SME_FFB is last), gameVersion, FFBTorque
		force = float64(math.Float32frombits(le.Uint32(b[68:])))
		mark = uint64(le.Uint32(b[60:]))<<32 | uint64(le.Uint32(b[68:]))
	case rf2: // version begin + end, mForceValue
		mark = le.Uint64(b[8:])
		force = math.Float64frombits(mark)
	}
	ok = !math.IsNaN(force) && math.Abs(force) <= 100
	return
}

type activity struct {
	seen    bool
	mark    uint64
	changed time.Time
}

func (a *activity) live(mark uint64, now time.Time) bool {
	if a.seen && a.mark != mark {
		a.changed = now
	}
	a.mark = mark
	a.seen = true
	return !a.changed.IsZero() && now.Sub(a.changed) < 350*time.Millisecond
}

// Preserve a low level of steady cornering load and emphasize rapid force
// changes. Envelope peaks are held until the next 50 Hz phone update.
type mixer struct {
	last, texture, peak float64
	kind                source
	at                  time.Time
}

func (m *mixer) sample(k source, raw float64, now time.Time) {
	if k == idle || math.IsNaN(raw) || math.IsInf(raw, 0) {
		*m = mixer{}
		return
	}
	f := math.Max(-1, math.Min(1, raw))
	if m.kind != k || now.Sub(m.at) > 150*time.Millisecond {
		*m = mixer{kind: k, last: f, at: now}
	}
	dt := math.Max(0, now.Sub(m.at).Seconds())
	m.texture = math.Max(m.texture*math.Exp(-dt/.055), math.Min(1, math.Abs(f-m.last)*2.6))
	m.last = f
	m.at = now
	level := clamp((math.Abs(f)-.025)/.975)*.46 + .82*m.texture
	m.peak = math.Max(m.peak, clamp(level))
}
func (m *mixer) take() byte { v := byte(math.Round(m.peak * 255)); m.peak = 0; return v }
