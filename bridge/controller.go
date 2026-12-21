package main

// The vJoy v2/v3 reports use the same offsets for the first three axes,
// button mask and hats. The extra four DWORDs make room for the v3 tail.
// Use one UpdateVJD call so brakes, throttle and steering change together.
func (c controls) report(id uint32) [31]uint32 {
	var r [31]uint32
	r[0] = id
	r[4] = (uint32(int32(c.steering)+32767) + 1) / 2
	r[5] = uint32(c.gas) >> 1
	r[6] = uint32(c.brake) >> 1
	r[19] = uint32(c.buttons)
	for i := 20; i < 24; i++ {
		r[i] = 0xffffffff
	}
	return r
}
