package main

import (
	"fmt"
	"math"
	"runtime"
	"strings"
	"time"
	"unsafe"

	"golang.org/x/sys/windows"
)

var (
	user             = windows.NewLazySystemDLL("user32.dll")
	register         = user.NewProc("RegisterClassExW")
	create           = user.NewProc("CreateWindowExW")
	defaultProc      = user.NewProc("DefWindowProcW")
	destroy          = user.NewProc("DestroyWindow")
	invalidate       = user.NewProc("InvalidateRect")
	getClient        = user.NewProc("GetClientRect")
	loadCursor       = user.NewProc("LoadCursorW")
	setCursor        = user.NewProc("SetCursor")
	beginPaint       = user.NewProc("BeginPaint")
	endPaint         = user.NewProc("EndPaint")
	minimized        = user.NewProc("IsIconic")
	getMessage       = user.NewProc("GetMessageW")
	dispatchMessage  = user.NewProc("DispatchMessageW")
	translateMessage = user.NewProc("TranslateMessage")
	bits             = windows.NewLazySystemDLL("gdi32.dll").NewProc("StretchDIBits")
	app              *desktop
)

type windowClass struct {
	size, style                      uint32
	proc                             uintptr
	classExtra, windowExtra          int32
	instance, bigIcon, cursor, brush uintptr
	menu, name                       *uint16
	smallIcon                        uintptr
}
type winRect struct{ left, top, right, bottom int32 }
type point struct{ x, y int32 }
type message struct {
	window  uintptr
	id      uint32
	w, l    uintptr
	time    uint32
	pt      point
	private uint32
}
type paintStruct struct {
	dc              uintptr
	erase           int32
	rc              winRect
	restore, update int32
	reserved        [32]byte
}
type bitmap struct {
	size               uint32
	width, height      int32
	planes, bpp        uint16
	compression, bytes uint32
	ppmX, ppmY         int32
	colors, important  uint32
	masks              [3]uint32
}
type scanResult struct {
	items []endpoint
	err   error
}
type desktop struct {
	hwnd, hand, arrow uintptr
	state             screen
	drawn             screen
	canvas            *painter
	work              *job
	scans             chan scanResult
	nextScan          time.Time
	scanning          bool
	list              []endpoint
	ep                endpoint
	menu, leaving     bool
	missed            int
}

func str(s string) *uint16 { p, _ := windows.UTF16PtrFromString(s); return p }
func notice(h uintptr, s string) {
	windows.MessageBox(windows.HWND(h), str(s), str("Apex Relay Bridge"), 0x40)
}
func (u *desktop) redraw() { invalidate.Call(u.hwnd, 0, 0) }
func (u *desktop) scan(force bool) {
	if u.scanning {
		return
	}
	u.scanning = true
	if force {
		u.state.scanning = true
	}
	delay := 1500 * time.Millisecond
	if u.work == nil && u.state.armed {
		delay = 650 * time.Millisecond
	}
	u.nextScan = time.Now().Add(delay)
	go func() {
		list, err := adapters()
		u.scans <- scanResult{list, err}
	}()
}
func (u *desktop) pick() {
	a, info := selectAdapter(u.list, u.state.cfg.ip)
	u.ep = a
	u.state.network(a, info)
}
func (u *desktop) launch() {
	if u.work != nil || u.ep.ip == nil {
		return
	}
	u.state.armed = false
	u.missed = 0
	u.state.state = starting
	u.state.problem = ""
	u.work = start(u.state.cfg, u.ep)
}
func (u *desktop) halt() {
	if u.work == nil || u.state.state == stopping {
		return
	}
	close(u.work.stop)
	u.state.state = stopping
	u.state.t = telemetry{}
	u.state.pin = ""
}
func (u *desktop) poll() {
	s := &u.state
	if u.work != nil {
		select {
		case err := <-u.work.done:
			if err == errAdapterLost && s.automatic && s.state != stopping {
				s.armed = true
				err = nil
				u.list = nil
				u.nextScan = time.Time{}
			}
			u.work = nil
			if u.leaving {
				destroy.Call(u.hwnd)
				return
			}
			s.t = telemetry{}
			s.pin = ""
			s.state = ready
			u.pick()
			if err != nil {
				s.problem = err.Error()
			}
			if s.problem != "" {
				s.state = failed
			}
		default:
			if t := u.work.latest.Load(); t != nil && s.state != stopping {
				s.pin = u.work.code
				s.update(*t)
			}
		}
	}
	if !u.menu && !u.leaving {
		select {
		case result := <-u.scans:
			s.scanning = false
			u.scanning = false
			if result.err == nil || result.err == windows.ERROR_NO_DATA {
				u.list = result.items
				if u.work == nil {
					u.pick()
					if s.shouldStart() {
						u.launch()
					}
				} else {
					active, why := selectAdapter(u.list, s.cfg.ip)
					if why != "" || !u.work.ep.sameAdapter(active) {
						u.missed++
					} else {
						u.missed = 0
					}
					if (u.missed >= 2 || (s.automatic && u.missed > 0)) && s.state != stopping {
						if s.automatic {
							s.armed = true
							u.nextScan = time.Time{}
						} else {
							s.problem = "The network adapter changed. Check tethering, choose the adapter and restart the bridge."
						}
						u.halt()
					}
				}
			} else if u.work == nil {
				s.issue = "Could not read network adapters. Confirm USB tethering is enabled and click Refresh."
			}
		default:
		}
		if time.Now().After(u.nextScan) {
			u.scan(false)
		}
	}
	if *s != u.drawn {
		if icon, _, _ := minimized.Call(u.hwnd); icon == 0 {
			u.redraw()
		}
	}
}

func (u *desktop) paint() {
	var ps paintStruct
	dc, _, _ := beginPaint.Call(u.hwnd, uintptr(unsafe.Pointer(&ps)))
	defer endPaint.Call(u.hwnd, uintptr(unsafe.Pointer(&ps)))
	var rc winRect
	getClient.Call(u.hwnd, uintptr(unsafe.Pointer(&rc)))
	w, h := int(rc.right), int(rc.bottom)
	if w < 1 || h < 1 {
		return
	}
	if u.canvas == nil || u.canvas.fb.Bounds().Dx() != w || u.canvas.fb.Bounds().Dy() != h {
		u.canvas = newPainter(w, h)
		u.drawn = screen{}
	}
	if u.drawn != u.state {
		u.canvas.render(u.state)
		u.drawn = u.state
	}
	// The painter stores RGBA, top row first. Explicit masks avoid a full image
	// channel swap and permit a single flicker-free blit.
	info := bitmap{size: 40, width: int32(w), height: -int32(h), planes: 1, bpp: 32, compression: 3, masks: [3]uint32{0xff, 0xff00, 0xff0000}}
	bits.Call(dc, 0, 0, uintptr(w), uintptr(h), 0, 0, uintptr(w), uintptr(h), uintptr(unsafe.Pointer(&u.canvas.fb.Pix[0])), uintptr(unsafe.Pointer(&info)), 0, 0xcc0020)
}
func (u *desktop) choose(a action, labels []string, current int) int {
	if u.canvas == nil {
		return -1
	}
	menu, _, _ := user.NewProc("CreatePopupMenu").Call()
	if menu == 0 {
		return -1
	}
	defer user.NewProc("DestroyMenu").Call(menu)
	for i, label := range labels {
		style := uintptr(0)
		if i == current {
			style = 8
		}
		txt := str(strings.ReplaceAll(label, "&", "&&"))
		user.NewProc("AppendMenuW").Call(menu, style, uintptr(i+1), uintptr(unsafe.Pointer(txt)))
	}
	r := bounds[a]
	p := point{int32(r.x * u.canvas.scale), int32((r.y + r.h + 2) * u.canvas.scale)}
	user.NewProc("ClientToScreen").Call(u.hwnd, uintptr(unsafe.Pointer(&p)))
	u.menu = true
	id, _, _ := user.NewProc("TrackPopupMenu").Call(menu, 0x182, uintptr(p.x), uintptr(p.y), 0, u.hwnd, 0)
	u.menu = false
	return int(id) - 1
}
func (u *desktop) activate(a action) {
	s := &u.state
	if !s.enabled(a) || u.menu || u.leaving {
		return
	}
	cfg := &s.cfg
	switch a {
	case guide:
		s.help = !s.help
		s.hot = none
		s.focus = none
	case driver:
		if e := windows.ShellExecute(windows.Handle(u.hwnd), str("open"), str("https://github.com/BrunnerInnovation/vJoy/releases/tag/v2.2.2.0"), nil, nil, 1); e != nil {
			notice(u.hwnd, "Visit the BrunnerInnovation vJoy releases page on GitHub.")
		}
	case controllers:
		sys, e := windows.GetSystemDirectory()
		if e != nil || windows.ShellExecute(windows.Handle(u.hwnd), str("open"), str(sys+"\\control.exe"), str("joy.cpl"), nil, 1) != nil {
			notice(u.hwnd, "Open Game Controllers with Win + R and type joy.cpl.")
		}
	case power:
		s.armed = false
		if u.work != nil {
			u.halt()
		} else {
			u.launch()
		}
	case refresh:
		s.state = ready
		s.problem = ""
		u.scan(true)
	case adapterBox:
		labels := []string{"USB tethering (automatic)"}
		selected := -1
		if cfg.ip == "" {
			selected = 0
		}
		for i, ep := range u.list {
			name := ep.label
			if ep.usb {
				name = "USB  ·  " + name
			}
			labels = append(labels, "PIN  ·  "+ep.ip.String()+"   —   "+name)
			if cfg.ip == ep.ip.String() {
				selected = i + 1
			}
		}
		if n := u.choose(a, labels, selected); n >= 0 {
			s.armed = n == 0
			u.nextScan = time.Time{}
			cfg.ip = ""
			if n > 0 {
				cfg.ip = u.list[n-1].ip.String()
			}
			u.pick()
		}
	case modeBox:
		if n := u.choose(a, modes, int(cfg.mode)); n >= 0 {
			s.changeMode(runMode(n))
		}
	case deviceBox:
		labels := make([]string, 16)
		for i := range labels {
			labels[i] = fmt.Sprintf("Device %d", i+1)
		}
		if n := u.choose(a, labels, cfg.device-1); n >= 0 {
			cfg.device = n + 1
		}
	case sourceBox:
		end := int(vjoy) + 1
		if cfg.mode == feedback {
			end--
		}
		if n := u.choose(a, sources[:end], int(cfg.game)); n >= 0 {
			cfg.game = source(n)
		}
	}
	if a == adapterBox || a == modeBox || a == sourceBox || a == deviceBox {
		if s.cfg.ip != "" {
			s.armed = false
		}
		s.problem = ""
		s.state = ready
	}
	u.redraw()
}
func (u *desktop) target(l uintptr) action {
	if u.canvas == nil {
		return none
	}
	return u.state.hit(float64(int16(l))/u.canvas.scale, float64(int16(l>>16))/u.canvas.scale)
}
func (u *desktop) close() {
	if u.work == nil {
		destroy.Call(u.hwnd)
		return
	}
	u.leaving = true
	u.halt()
}

func procedure(h, id, w, l uintptr) uintptr {
	u := app
	s := &u.state
	switch id {
	case 0x14:
		return 1 // WM_ERASEBKGND
	case 0x0f:
		u.paint()
	case 0x0113:
		u.poll()
	case 0x0200:
		a := u.target(l)
		if a != none {
			setCursor.Call(u.hand)
		} else {
			setCursor.Call(u.arrow)
		}
		if a != s.hot {
			s.hot = a
			track := struct {
				size, flags uint32
				hwnd        uintptr
				hover       uint32
			}{24, 2, h, 0}
			user.NewProc("TrackMouseEvent").Call(uintptr(unsafe.Pointer(&track)))
			u.redraw()
		}
	case 0x02a3:
		s.hot = none
		u.redraw()
	case 0x0201:
		s.focus = none
		s.down = u.target(l)
		if s.down != none {
			user.NewProc("SetCapture").Call(h)
		}
		u.redraw()
	case 0x0202:
		hit := s.down
		s.down = none
		user.NewProc("ReleaseCapture").Call()
		if hit != none && hit == u.target(l) {
			u.activate(hit)
		}
		u.redraw()
	case 0x0215:
		s.down = none
		u.redraw()
	case 0x0100:
		switch w {
		case 0x09:
			shift, _, _ := user.NewProc("GetKeyState").Call(16)
			s.tab(shift&0x8000 != 0)
		case 0x70:
			u.activate(guide)
		case 0x1b:
			if s.help {
				u.activate(guide)
			}
		case 0x74:
			u.activate(refresh)
		case 0x20, 0xd, 0x28:
			if l&(1<<30) == 0 {
				if s.focus != none {
					u.activate(s.focus)
				} else if w == 13 {
					u.activate(power)
				}
			}
		}
		u.redraw()
	case 0x02e0: // WM_DPICHANGED
		// LPARAM is a pointer to a suggested RECT for this callback only.
		pos := *(**winRect)(unsafe.Pointer(&l))
		resize(h, float64(w&0xffff)/96, pos)
	case 0x10:
		u.close()
	case 0x2:
		user.NewProc("PostQuitMessage").Call(0)
	case 0x11:
		return 1 // WM_QUERYENDSESSION
	case 0x16:
		if w != 0 {
			u.close()
		}
	default:
		r, _, _ := defaultProc.Call(h, id, w, l)
		return r
	}
	return 0
}

const windowStyle = 0x00ca0000 // caption, system menu, minimize
func resize(h uintptr, scale float64, origin *winRect) {
	var area winRect
	user.NewProc("SystemParametersInfoW").Call(48, 0, uintptr(unsafe.Pointer(&area)), 0)
	if origin != nil {
		mi := struct {
			size          uint32
			monitor, work winRect
			flags         uint32
		}{size: 40}
		mon, _, _ := user.NewProc("MonitorFromRect").Call(uintptr(unsafe.Pointer(origin)), 2)
		if ok, _, _ := user.NewProc("GetMonitorInfoW").Call(mon, uintptr(unsafe.Pointer(&mi))); ok != 0 {
			area = mi.work
		}
	}
	if area.right <= area.left || area.bottom <= area.top {
		area = winRect{0, 0, 1024, 768}
	}
	aw, ah := area.right-area.left, area.bottom-area.top
	factor := math.Min(scale, math.Min(float64(aw-20)/width, (float64(ah)-50*scale)/height))
	if factor <= 0 {
		factor = 1
	}
	r := winRect{0, 0, int32(math.Round(width * factor)), int32(math.Round(height * factor))}
	adjust := user.NewProc("AdjustWindowRectExForDpi")
	if adjust.Find() == nil {
		adjust.Call(uintptr(unsafe.Pointer(&r)), windowStyle, 0, 0, uintptr(96*scale))
	} else {
		user.NewProc("AdjustWindowRectEx").Call(uintptr(unsafe.Pointer(&r)), windowStyle, 0, 0)
	}
	rw, rh := r.right-r.left, r.bottom-r.top
	x, y := area.left+(aw-rw)/2, area.top+(ah-rh)/2
	if origin != nil {
		x = max(area.left, min(origin.left, area.right-rw))
		y = max(area.top, min(origin.top, area.bottom-rh))
	}
	user.NewProc("SetWindowPos").Call(h, 0, uintptr(x), uintptr(y), uintptr(rw), uintptr(rh), 0x14)
}
func openWindow(cfg config) error {
	// One instance per interactive session keeps two processes from fighting over
	// the same UDP port and virtual controller.
	className := str("ApexRelayBridgeWindow")
	if existing, _, _ := user.NewProc("FindWindowW").Call(uintptr(unsafe.Pointer(className)), 0); existing != 0 {
		user.NewProc("ShowWindow").Call(existing, 9)
		user.NewProc("SetForegroundWindow").Call(existing)
		return nil
	}
	u := &desktop{scans: make(chan scanResult, 1)}
	app = u
	u.state.cfg = cfg
	u.state.armed = true
	u.pick()
	u.hand, _, _ = loadCursor.Call(0, 32649)
	u.arrow, _, _ = loadCursor.Call(0, 32512)
	module, _, _ := kernel.NewProc("GetModuleHandleW").Call(0)
	icon, _, _ := user.NewProc("LoadIconW").Call(module, 1)
	wc := windowClass{style: 3, proc: windows.NewCallback(procedure), name: className, instance: module, bigIcon: icon, smallIcon: icon, cursor: u.arrow}
	wc.size = uint32(unsafe.Sizeof(wc))
	if atom, _, e := register.Call(uintptr(unsafe.Pointer(&wc))); atom == 0 {
		return e
	}
	h, _, err := create.Call(0, uintptr(unsafe.Pointer(className)), uintptr(unsafe.Pointer(str("Apex Relay Bridge"))), windowStyle, 0x80000000, 0x80000000, width, height, 0, 0, module, 0)
	runtime.KeepAlive(className)
	if h == 0 {
		return err
	}
	u.hwnd = h
	dpi := uintptr(96)
	if api := user.NewProc("GetDpiForWindow"); api.Find() == nil {
		if d, _, _ := api.Call(h); d != 0 {
			dpi = d
		}
	}
	resize(h, float64(dpi)/96, nil)
	dark := uint32(1)
	dwm := windows.NewLazySystemDLL("dwmapi.dll").NewProc("DwmSetWindowAttribute")
	if dwm.Find() == nil {
		dwm.Call(h, 20, uintptr(unsafe.Pointer(&dark)), 4)
	}
	u.scan(false)
	if timer, _, err := user.NewProc("SetTimer").Call(h, 1, 33, 0); timer == 0 {
		return err
	}
	user.NewProc("ShowWindow").Call(h, 5)
	var msg message
	for {
		ok, _, e := getMessage.Call(uintptr(unsafe.Pointer(&msg)), 0, 0, 0)
		if int32(ok) == -1 {
			return e
		}
		if ok == 0 {
			return nil
		}
		translateMessage.Call(uintptr(unsafe.Pointer(&msg)))
		dispatchMessage.Call(uintptr(unsafe.Pointer(&msg)))
	}
}
