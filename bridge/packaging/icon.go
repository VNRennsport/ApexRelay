//go:build ignore

// Run with go run packaging/icon.go to regenerate the multi-size Windows
// icon from the same two paths as the Android adaptive logo.
package main

import (
	"bytes"
	"encoding/binary"
	"github.com/fogleman/gg"
	"image/png"
	"os"
)

func main() {
	sizes := []int{16, 20, 24, 32, 40, 48, 64, 96, 128, 256}
	var header, body bytes.Buffer
	add := func(x any) {
		if e := binary.Write(&header, binary.LittleEndian, x); e != nil {
			panic(e)
		}
	}
	add([3]uint16{0, 1, uint16(len(sizes))})
	for _, n := range sizes {
		d := gg.NewContext(n, n)
		d.Scale(float64(n)/108, float64(n)/108)
		d.DrawRoundedRectangle(0, 0, 108, 108, 23)
		d.SetHexColor("#0c1015")
		d.Fill()
		d.Translate(-1, -4)
		d.Scale(1.28, 1.19)
		path := func(c string, ps ...float64) {
			d.MoveTo(ps[0], ps[1])
			for i := 2; i < len(ps); i += 2 {
				d.LineTo(ps[i], ps[i+1])
			}
			d.ClosePath()
			d.SetHexColor(c)
			d.Fill()
		}
		path("#D6FF48", 18, 75, 49, 32, 64, 32, 43, 61, 60, 61, 58, 47, 69, 32, 78, 75)
		path("#FFFFFF", 29, 32, 42, 32, 20, 62, 7, 62)
		var pic bytes.Buffer
		if e := png.Encode(&pic, d.Image()); e != nil {
			panic(e)
		}
		add([4]byte{byte(n), byte(n), 0, 0})
		add([2]uint16{1, 32})
		add([2]uint32{uint32(pic.Len()), uint32(6 + 16*len(sizes) + body.Len())})
		body.Write(pic.Bytes())
	}
	if e := os.WriteFile("packaging/apex.ico", append(header.Bytes(), body.Bytes()...), 0644); e != nil {
		panic(e)
	}
}
