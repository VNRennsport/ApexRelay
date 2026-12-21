package main

import (
	"fmt"
	"testing"
	"time"
)

func TestForces(t *testing.T) {
	now := time.Unix(1000, 0)
	for _, trace := range []string{"steady", "kerb", "zero", "flip", "switch", "silence"} {
		var m mixer
		for step := 0; step < 30; step++ {
			k, f := ac, .5
			switch trace {
			case "kerb":
				if step == 6 {
					f = 1
				}
			case "zero":
				if step >= 5 {
					f = 0
				}
			case "flip":
				if step >= 5 {
					f = -.5
				}
			case "switch":
				if step >= 5 {
					k = lmu
					f = -.5
				}
			case "silence":
				if step >= 5 {
					k = idle
					f = 0
				}
			}
			m.sample(k, f, now.Add(time.Duration(step)*4*time.Millisecond))
			if step%5 == 4 {
				fmt.Printf("mix,%s,%d,%d\n", trace, step*4, m.take())
			}
		}
	}
	var a activity
	for _, p := range []struct {
		at   int
		mark uint64
	}{{0, 1}, {40, 1}, {60, 2}, {409, 2}, {410, 2}, {411, 3}} {
		fmt.Println("fresh", p.at, p.mark, a.live(p.mark, now.Add(time.Duration(p.at)*time.Millisecond)))
	}
}
