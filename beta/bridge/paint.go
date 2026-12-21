package main

import (
	"embed"
	"fmt"
	"image"
	"image/color"
	"image/draw"
	"math"
	"strconv"

	"github.com/fogleman/gg"
	"github.com/golang/freetype/truetype"
	"golang.org/x/image/font"
	"golang.org/x/image/math/fixed"
)

//go:embed assets/*.ttf
var fonts embed.FS

const (
	base    = "#0B0F14"
	card    = "#151C24"
	border  = "#2A3440"
	surface = "#202B38"
	white   = "#F4F7FA"
	muted   = "#A5B3C3"
	faint   = "#77899C"
	lime    = "#D6FF48"
	green   = "#46E69A"
	red     = "#FF7374"
	amber   = "#FFBF60"
	cyan    = "#68CDFF"
)

type painter struct {
	*gg.Context
	fb       *image.RGBA
	scale    float64
	fonts    [3]*truetype.Font
	faces    map[int]font.Face
	previous screen
	painted  bool
}

func newPainter(w, h int) *painter {
	img := image.NewRGBA(image.Rect(0, 0, w, h))
	p := &painter{Context: gg.NewContextForRGBA(img), fb: img, scale: math.Min(float64(w)/width, float64(h)/height), faces: map[int]font.Face{}}
	p.Scale(p.scale, p.scale)
	for i, name := range []string{"barlowsemibold", "barlowbolditalic", "barlowcondensedsemibolditalic"} {
		b, _ := fonts.ReadFile("assets/" + name + ".ttf")
		f, err := truetype.Parse(b)
		if err != nil {
			panic(err)
		}
		p.fonts[i] = f
	}
	return p
}
func (p *painter) box(x, y, w, h, r float64, fill, edge string) {
	if w <= 0 || h <= 0 {
		return
	}
	p.DrawRoundedRectangle(x, y, w, h, math.Min(r, math.Min(w, h)/2))
	p.SetHexColor(fill)
	if edge == "" {
		p.Fill()
		return
	}
	p.FillPreserve()
	p.SetLineWidth(1)
	p.SetHexColor(edge)
	p.Stroke()
}
func (p *painter) line(x, y, x1, y1, w float64, c string) {
	p.DrawLine(x, y, x1, y1)
	p.SetLineWidth(w)
	p.SetHexColor(c)
	p.Stroke()
}
func (p *painter) dot(x, y, r float64, c string) { p.DrawCircle(x, y, r); p.SetHexColor(c); p.Fill() }
func (p *painter) poly(c string, xy ...float64) {
	p.MoveTo(xy[0], xy[1])
	for i := 2; i < len(xy); i += 2 {
		p.LineTo(xy[i], xy[i+1])
	}
	p.ClosePath()
	p.SetHexColor(c)
	p.Fill()
}
func (p *painter) face(size int) font.Face {
	if f, ok := p.faces[size]; ok {
		return f
	}
	k := 0
	sz := size
	if sz < 0 {
		k = 1
		sz = -sz
	}
	if sz > 40 {
		k = 2
	}
	f := truetype.NewFace(p.fonts[k], &truetype.Options{Size: p.scale * float64(sz), DPI: 72, Hinting: font.HintingNone})
	p.faces[size] = f
	return f
}
func (p *painter) label(x, y float64, size int, c, txt string, align, maxW float64) {
	if txt == "" {
		return
	}
	f := p.face(size)
	w := font.MeasureString(f, txt)
	if maxW != 0 && float64(w)/64 > maxW*p.scale {
		runes := []rune(txt)
		for len(runes) > 0 && float64(w)/64 > maxW*p.scale {
			runes = runes[:len(runes)-1]
			txt = string(runes) + "…"
			w = font.MeasureString(f, txt)
		}
	}
	hex, _ := strconv.ParseUint(c[1:], 16, 32)
	fg := color.RGBA{byte(hex >> 16), byte(hex >> 8), byte(hex), 255}
	d := font.Drawer{Dst: p.fb, Src: image.NewUniform(fg), Face: f, Dot: fixed.P(int(math.Round(x*p.scale-align*float64(w)/64)), int(math.Round((y+math.Abs(float64(size))*.345)*p.scale)))}
	d.DrawString(txt)
}
func (p *painter) text(x, y float64, size int, c, txt string)  { p.label(x, y, size, c, txt, 0, 0) }
func (p *painter) mid(x, y float64, size int, c, txt string)   { p.label(x, y, size, c, txt, .5, 0) }
func (p *painter) right(x, y float64, size int, c, txt string) { p.label(x, y, size, c, txt, 1, 0) }
func (p *painter) logo() {
	p.poly(lime, 27, 46, 47, 18, 57, 18, 43, 37, 54, 37, 53, 28, 61, 18, 67, 46)
	p.poly(white, 20, 37, 34, 18, 43, 18, 29, 37)
	p.text(77, 33, -26, white, "APEX")
	p.text(144, 33, -26, lime, "RELAY")
	p.line(238, 23, 238, 44, 1.25, border)
	p.text(255, 33, 16, muted, "Windows Bridge")
}
func (p *painter) ring(x, y, r, w float64, c string) {
	p.DrawCircle(x, y, r)
	p.SetLineWidth(w)
	p.SetHexColor(c)
	p.Stroke()
}
func (p *painter) button(s screen, a action, fill, edge string) {
	r := bounds[a]
	if a == s.hot && s.enabled(a) {
		if fill == lime {
			fill = "#E5FF8E"
		} else {
			fill = "#2A3948"
			edge = "#52667B"
		}
	}
	if a == s.down {
		fill = "#364657"
		if a == power && !s.running() {
			fill = "#B4D538"
		}
	}
	p.box(r.x, r.y, r.w, r.h, 9, fill, edge)
	if a == s.focus && s.enabled(a) {
		p.DrawRoundedRectangle(r.x-2, r.y-2, r.w+4, r.h+4, 11)
		p.SetHexColor(lime)
		p.SetLineWidth(1.3)
		p.Stroke()
	}
}
func (p *painter) header(s screen) {
	p.logo()
	name, c := s.status()
	p.dot(498, 34, 7, "#212C36")
	p.dot(498, 34, 4, c)
	p.text(512, 33, 15, c, name)
	p.button(s, guide, card, border)
	if s.help {
		p.line(695, 35, 707, 35, 2, white)
		p.line(695, 35, 700, 30, 2, white)
		p.line(695, 35, 700, 40, 2, white)
		p.text(715, 34, 15, white, "Back to app")
	} else {
		p.ring(698, 35, 8, 1.5, muted)
		p.mid(698, 35, 13, white, "?")
		p.text(718, 34, 15, white, "Setup guide")
	}
	p.line(22, 67, 818, 67, 1, border)
}
func (p *painter) selectBox(s screen, a action, name, value string) {
	r := bounds[a]
	p.text(r.x, r.y-14, 14, muted, name)
	c, edge := white, "#364353"
	if !s.enabled(a) {
		c = muted
		edge = border
	}
	p.button(s, a, "#10161E", edge)
	p.label(r.x+14, r.y+20, 16, c, value, 0, r.w-44)
	if s.enabled(a) {
		x := r.x + r.w - 20
		y := r.y + 21
		p.line(x-4, y-2, x, y+2, 1.6, muted)
		p.line(x, y+2, x+4, y-2, 1.6, muted)
	}
}
func (p *painter) settings(s screen) {
	p.box(22, 83, 314, 430, 15, card, border)
	for i := 0; i < 3; i++ {
		y := 105 + float64(i)*6
		x := 48 + float64(i%2)*8
		p.line(43, y, 59, y, 1.6, lime)
		p.dot(x, y, 2.6, lime)
	}
	p.text(71, 110, 21, white, "Bridge setup")
	p.selectBox(s, adapterBox, "Network adapter", s.adapter)
	if s.enabled(refresh) || s.scanning {
		c := lime
		if s.hot == refresh || s.focus == refresh {
			c = white
		}
		if s.scanning {
			p.right(313, 148, 14, c, "Scanning…")
		} else {
			p.DrawArc(251, 149, 5, -.35, math.Pi*1.65)
			p.SetHexColor(c)
			p.SetLineWidth(1.5)
			p.Stroke()
			p.poly(c, 252, 146, 257, 147, 257, 141)
			p.right(314, 148, 14, c, "Refresh")
		}
	}
	p.selectBox(s, modeBox, "Bridge mode", modes[s.cfg.mode])
	p.selectBox(s, sourceBox, "Force feedback source", sources[s.cfg.source()])
	device := "Not needed"
	if s.cfg.mode == driving {
		device = fmt.Sprintf("Device %d", s.cfg.device)
	}
	p.selectBox(s, deviceBox, "vJoy device", device)
	name, c, fg := "Start bridge", lime, base
	if s.state == starting || s.state == stopping {
		if s.state == starting {
			name = "Starting…"
		} else {
			name = "Stopping…"
		}
		p.button(s, power, surface, border)
		p.mid(178.5, 467, 17, muted, name)
		return
	}
	if s.running() {
		name = "Stop bridge"
		c = "#352129"
		fg = "#FF8A8A"
	}
	if !s.enabled(power) {
		c = surface
		fg = faint
	}
	p.button(s, power, c, "")
	if s.running() {
		p.box(120, 462, 11, 11, 2, fg, "")
	} else {
		p.poly(fg, 119, 460, 119, 474, 130, 467)
	}
	p.mid(190, 467, 18, fg, name)
}
func (p *painter) pair(s screen) {
	p.box(354, 83, 464, 122, 15, card, border)
	p.line(596, 104, 596, 184, 1, border)
	auto := s.automatic || (s.cfg.ip == "" && s.ip == "")
	if auto {
		p.text(375, 109, 14, muted, "USB pairing")
		p.text(375, 141, -31, lime, "AUTOMATIC")
		p.text(375, 171, 14, muted, "No PIN needed")
	} else {
		p.text(375, 109, 14, muted, "Manual pairing PIN")
	}
	if !auto && len(s.pin) == 6 {
		for i, v := range s.pin {
			x := 388 + float64(i)*30
			if i >= 3 {
				x += 12
			}
			p.mid(x, 157, -53, lime, string(v))
		}
	} else if !auto {
		for i := 0; i < 6; i++ {
			x := 378 + float64(i)*30
			if i >= 3 {
				x += 12
			}
			p.box(x, 151, 19, 5, 2, "#526174", "")
		}
	}
	p.text(617, 109, 14, muted, "PC address")
	addr := s.ip
	if addr == "" {
		addr = "Unavailable"
	}
	p.text(617, 139, 21, white, addr)
	caption := "Check USB tethering"
	if s.automatic {
		caption = "USB tethering"
	} else if s.ip != "" {
		caption = "Enter on phone"
	}
	p.text(617, 171, 14, muted, caption)
}
func (p *painter) wave(x, y float64, c string) {
	for i, h := range []float64{4, 10, 17, 9, 4} {
		p.line(x+float64(i)*4, y-h/2, x+float64(i)*4, y+h/2, 2, c)
	}
}
func (p *painter) meter(y float64, name, c string, amount float64, steer bool) {
	p.text(375, y, 15, white, name)
	x, w := 462., 263.
	p.box(x, y-4, w, 9, 4, "#303C49", "")
	val := fmt.Sprintf("%d%%", int(math.Round(math.Abs(amount)*100)))
	if steer {
		if amount != 0 {
			if amount < 0 {
				val = "L " + val
			} else {
				val = "R " + val
			}
		}
		middle := x + w/2
		end := middle + w/2*amount
		p.box(math.Min(middle, end), y-4, math.Abs(end-middle), 9, 1, c, "")
		p.line(middle, y-8, middle, y+8, 1.5, muted)
		p.dot(end, y+.5, 6.3, c)
	} else {
		p.box(x, y-4, w*amount, 9, 4, c, "")
	}
	p.right(796, y, 16, c, val)
}
func (p *painter) live(s screen) {
	p.box(354, 221, 464, 292, 15, card, border)
	p.wave(376, 249, lime)
	p.text(404, 248, 21, white, "Live inputs")
	p.gauges(s)
}
func (p *painter) gauges(s screen) {
	msg := "No signal"
	if s.t.peer != "" {
		msg = s.t.peer
		if s.t.hz != 0 {
			msg += fmt.Sprintf("    ·    %d Hz", s.t.hz)
		}
	}
	p.right(796, 248, 14, muted, msg)
	t := s.t
	p.meter(293, "Steering", lime, float64(t.input.steering)/32767, true)
	p.meter(327, "Throttle", green, float64(t.input.gas)/65535, false)
	p.meter(361, "Brake", red, float64(t.input.brake)/65535, false)
	for i, name := range []string{"Shift −", "Shift +", "Clutch", "Handbrake"} {
		x := 375 + float64(i)*107
		bg, fg, outline := "#1C2631", muted, border
		if t.input.buttons&(1<<i) != 0 {
			bg = lime
			fg = base
			outline = lime
		}
		p.box(x, 388, 100, 35, 7, bg, outline)
		p.mid(x+50, 405, 14, fg, name)
	}
	p.line(375, 441, 796, 441, 1, border)
	p.text(375, 463, 15, white, "Force feedback")
	src := "Waiting for game"
	if s.t.peer == "" {
		src = "Inactive"
	} else if t.game != idle {
		src = sources[t.game]
	}
	p.right(796, 463, 14, muted, src)
	filled := int(math.Ceil(float64(t.strength) * 38 / 255))
	for i := 0; i < 38; i++ {
		c := "#30404F"
		if i < filled {
			c = cyan
		}
		p.box(375+9.5*float64(i), 482, 7.5, 10, 1.5, c, "")
	}
	p.right(796, 486, 16, cyan, fmt.Sprintf("%d%%", int(math.Round(float64(t.strength)*100/255))))
}
func (p *painter) footer(s screen) {
	title, msg := s.message()
	c := muted
	if s.state == failed || s.state == lost {
		c = red
	} else if s.state == online {
		c = lime
	} else if s.state == waiting {
		c = amber
	}
	p.ring(34, 548, 9, 1.5, c)
	p.mid(34, 548, 14, c, "i")
	p.text(54, 539, 15, white, title)
	p.label(54, 561, 15, muted, msg, 0, 760)
}
func (p *painter) clear(x, y, w, h float64) {
	r := image.Rect(int(x*p.scale), int(y*p.scale), int(w*p.scale), int(h*p.scale))
	draw.Draw(p.fb, r, image.NewUniform(color.RGBA{0x15, 0x1c, 0x24, 0xff}), image.Point{}, draw.Src)
}
func (p *painter) render(s screen) *image.RGBA {
	// The phone updates much more often than the setup controls. Keep the
	// stationary frame and clear only the live area on telemetry changes.
	last := p.previous
	p.previous = s
	last.t = s.t
	if p.painted && last == s {
		if !s.help {
			p.clear(540, 231, 805, 268)
			p.clear(368, 276, 806, 501)
			p.gauges(s)
		}
		return p.fb
	}
	p.painted = true
	p.SetHexColor(base)
	p.Clear()
	p.header(s)
	if s.help {
		p.setupGuide(s)
	} else {
		p.settings(s)
		p.pair(s)
		p.live(s)
		p.footer(s)
	}
	return p.fb
}

func (p *painter) setupGuide(s screen) {
	p.box(22, 83, 796, 430, 15, card, border)
	p.text(44, 114, 22, white, "Getting connected")
	p.line(454, 110, 454, 488, 1, border)
	for i, step := range [][3]string{
		{"Connect by USB", "Open both apps and enable USB tethering.", "The bridge connects without a PIN."},
		{"Choose a mode", "Stop the bridge to change modes. Link test", "works without vJoy. Start the bridge again."},
		{"Manual pairing or Wi-Fi", "Select an adapter by IP and start the bridge.", "Go to Link setup on Android and tap Use PIN."},
		{"Check your controls", "Tap Start Playing. Bind X to steering, Y to", "throttle and Z to brake in the game."},
	} {
		y := 157 + float64(i)*76
		p.dot(57, y+1, 13, "#2B3820")
		p.mid(57, y, 14, lime, strconv.Itoa(i+1))
		p.text(83, y, 16, white, step[0])
		p.text(83, y+21, 15, muted, step[1])
		p.text(83, y+40, 15, muted, step[2])
	}
	p.button(s, driver, surface, border)
	p.mid(128, 467, 15, lime, "vJoy downloads")
	p.button(s, controllers, surface, border)
	p.mid(320, 467, 15, white, "Game Controllers")
	p.text(480, 114, 22, white, "Game setup")
	for i, block := range [][3]string{
		{"vJoy", "Enable X, Y, Z and four buttons. Enable", "constant force for DirectInput feedback."},
		{"Assetto Corsa / Le Mans Ultimate", "Choose Automatic and enter a live driving", "session to start receiving game forces."},
		{"rFactor 2", "Enable the Shared Memory Map Plugin", "and its force feedback buffer."},
		{"Using a separate wheel?", "Choose Feedback only to send vibration", "while your wheel controls the game."},
	} {
		y := 157 + float64(i)*87
		p.text(480, y, 16, lime, block[0])
		p.text(480, y+22, 15, muted, block[1])
		p.text(480, y+41, 15, muted, block[2])
	}
	p.text(24, 542, 15, white, "Apex Relay Bridge   "+version)
	p.text(24, 563, 14, muted, "Use a trusted network. The bridge uses UDP port 40193 on the adapter you select.")
	p.right(816, 553, 14, muted, "F1   Guide      Esc   Back")
}
