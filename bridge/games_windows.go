package main

import (
	"golang.org/x/sys/windows"
	"math"
	"sync"
	"time"
	"unsafe"
)

var kernel = windows.NewLazySystemDLL("kernel32.dll")
var openMap = kernel.NewProc("OpenFileMappingW")
var copyBytes = kernel.NewProc("RtlMoveMemory")

type mappedFeed struct {
	view            uintptr
	lastTry, opened time.Time
	active          activity
	data            [312]byte
}

func (m *mappedFeed) close() {
	if m.view != 0 {
		windows.UnmapViewOfFile(m.view)
		m.view = 0
	}
	m.active = activity{}
}
func (m *mappedFeed) read(k source, now time.Time) (float64, bool) {
	spec := mappings[k]
	if m.view == 0 {
		if now.Sub(m.lastTry) < time.Second {
			return 0, false
		}
		m.lastTry = now
		name, _ := windows.UTF16PtrFromString(spec.name)
		h, _, _ := openMap.Call(windows.FILE_MAP_READ, 0, uintptr(unsafe.Pointer(name)))
		if h == 0 {
			return 0, false
		}
		defer windows.CloseHandle(windows.Handle(h))
		view, err := windows.MapViewOfFile(windows.Handle(h), windows.FILE_MAP_READ, 0, 0, uintptr(spec.length))
		if err != nil {
			return 0, false
		}
		m.view = view
		m.opened = now
	}
	copyBytes.Call(uintptr(unsafe.Pointer(&m.data[0])), m.view, uintptr(spec.length))
	raw, mark, valid := decode(k, m.data[:spec.length])
	if valid && m.active.live(mark, now) {
		return raw, true
	}
	// Drop our reference to a stopped game's map so it can be recreated.
	if now.Sub(m.opened) > 2*time.Second && now.Sub(m.active.changed) > 2*time.Second {
		m.close()
	}
	return 0, false
}

type callbackForce struct {
	mu    sync.Mutex
	level float64
	stamp time.Time
}

func (v *callbackForce) set(level float64) {
	v.mu.Lock()
	defer v.mu.Unlock()
	v.level = level
	v.stamp = time.Now()
}
func (v *callbackForce) get(now time.Time) (float64, bool) {
	v.mu.Lock()
	defer v.mu.Unlock()
	return v.level, now.Sub(v.stamp) < 200*time.Millisecond
}

type simReader struct {
	mode source
	maps [4]mappedFeed
	ffb  callbackForce
}

func (r *simReader) close() {
	for i := range r.maps {
		r.maps[i].close()
	}
}
func (r *simReader) sample(now time.Time, c controls) (source, float64) {
	if r.mode == demo {
		return demo, demoForce(c)
	}
	for k := ac; k <= rf2; k++ {
		if r.mode != idle && r.mode != k {
			continue
		}
		if level, live := r.maps[k].read(k, now); live {
			return k, level
		}
	}
	if r.mode == idle || r.mode == vjoy {
		if level, live := r.ffb.get(now); live {
			return vjoy, level
		}
	}
	return idle, 0
}
func demoForce(c controls) float64 {
	if c.buttons != 0 {
		return 1
	}
	return math.Max(math.Abs(float64(c.steering)/32767), math.Max(float64(c.gas), float64(c.brake))/65535)
}
