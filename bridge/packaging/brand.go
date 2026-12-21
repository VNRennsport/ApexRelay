//go:build ignore

// Run go run packaging/brand.go from the bridge directory.
package main

import (
	"os"

	"github.com/fogleman/gg"
	"golang.org/x/image/bmp"
)

func main() {
	d := gg.NewContext(164, 314)
	d.SetHexColor("#0b0f14")
	d.Clear()
	for i := 0; i < 44; i++ {
		x := float64(i * 10)
		d.DrawLine(x-180, 314, x+40, 0)
		d.SetHexColor("#19212A")
		d.SetLineWidth(1)
		d.Stroke()
	}
	path := func(c string, ps ...float64) {
		d.MoveTo(ps[0], ps[1])
		for i := 2; i < len(ps); i += 2 {
			d.LineTo(ps[i], ps[i+1])
		}
		d.ClosePath()
		d.SetHexColor(c)
		d.Fill()
	}
	d.Push()
	d.Translate(35, 41)
	d.Scale(1.1, 1.1)
	path("#D6FF48", 18, 75, 49, 32, 64, 32, 43, 61, 60, 61, 58, 47, 69, 32, 78, 75)
	path("#FFFFFF", 29, 32, 42, 32, 20, 62, 7, 62)
	d.Pop()
	if err := d.LoadFontFace("assets/barlowbolditalic.ttf", 22); err != nil {
		panic(err)
	}
	d.SetHexColor("#F4F7FA")
	d.DrawStringAnchored("APEX", 52, 148, .5, .5)
	d.SetHexColor("#D6FF48")
	d.DrawStringAnchored("RELAY", 111, 148, .5, .5)
	path("#D6FF48", 49, 314, 164, 151, 164, 213, 93, 314)
	path("#F4F7FA", 107, 314, 164, 232, 164, 256, 123, 314)
	f, err := os.Create("packaging/sidebar.bmp")
	if err != nil {
		panic(err)
	}
	defer f.Close()
	if err = bmp.Encode(f, d.Image()); err != nil {
		panic(err)
	}
}
