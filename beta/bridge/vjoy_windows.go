package main

import (
	"errors"
	"fmt"
	"golang.org/x/sys/windows"
	"os"
	"path/filepath"
	"sync/atomic"
	"unsafe"
)

type joystick struct {
	id              uintptr
	update, release *windows.Proc
}

func (j *joystick) send(c controls) error {
	report := c.report(uint32(j.id))
	ok, _, _ := j.update.Call(j.id, uintptr(unsafe.Pointer(&report[0])))
	if uint32(ok) == 0 {
		return errors.New("vJoy lost. Check device settings and restart the bridge")
	}
	return nil
}
func (j *joystick) close() {
	activeForce.Store(nil)
	j.send(controls{})
	j.release.Call(j.id)
}

// The library and the callback trampoline live for the process lifetime.
// Starting another session only replaces the active force destination.
var joyDLL *windows.DLL
var forceProc uintptr

type forceTarget struct {
	id   uintptr
	sink *callbackForce
}

var activeForce atomic.Pointer[forceTarget]

func openJoy(id uintptr, path string, force *callbackForce) (*joystick, error) {
	if path == "" {
		path = filepath.Join(os.Getenv("ProgramFiles"), "vJoy", "x64", "vJoyInterface.dll")
	}
	if !filepath.IsAbs(path) {
		return nil, errors.New("supply an absolute path to the installed vJoyInterface.dll")
	}
	// Never search the download folder or the current working directory.
	if joyDLL == nil {
		h, err := windows.LoadLibraryEx(path, 0, windows.LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR|windows.LOAD_LIBRARY_SEARCH_SYSTEM32)
		if err != nil {
			return nil, errors.New("Cannot load vJoy. Install x64 vJoy from Setup guide or choose Link test to try pairing.")
		}
		joyDLL = &windows.DLL{Name: path, Handle: h}
	}
	dll := joyDLL
	lookup := make(map[string]*windows.Proc)
	for _, name := range []string{"vJoyEnabled", "GetVJDAxisExist", "GetVJDButtonNumber", "AcquireVJD", "UpdateVJD", "RelinquishVJD"} {
		p, e := dll.FindProc(name)
		if e != nil {
			return nil, e
		}
		lookup[name] = p
	}
	if ok, _, _ := lookup["vJoyEnabled"].Call(); uint32(ok) == 0 {
		return nil, errors.New("enable the vJoy driver in Configure vJoy")
	}
	for axis := uintptr(0x30); axis <= 0x32; axis++ {
		if ok, _, _ := lookup["GetVJDAxisExist"].Call(id, axis); uint32(ok) == 0 {
			return nil, fmt.Errorf("enable X, Y and Z axes for vJoy device %d", id)
		}
	}
	if n, _, _ := lookup["GetVJDButtonNumber"].Call(id); int32(n) < 4 {
		return nil, errors.New("configure at least 4 vJoy buttons")
	}
	if ok, _, _ := lookup["AcquireVJD"].Call(id); uint32(ok) == 0 {
		return nil, fmt.Errorf("cannot acquire vJoy device %d. Check it is enabled and unused", id)
	}
	j := &joystick{id, lookup["UpdateVJD"], lookup["RelinquishVJD"]}
	registerForce(dll, id, force)
	return j, nil
}

// DirectInput fallback for games that continuously update a constant-force
// effect. The callback extracts just its magnitude before the packet expires.
func registerForce(dll *windows.DLL, id uintptr, v *callbackForce) {
	reg, _ := dll.FindProc("FfbRegisterGenCB")
	device, _ := dll.FindProc("Ffb_h_DeviceID")
	constant, _ := dll.FindProc("Ffb_h_Eff_Constant")
	control, _ := dll.FindProc("Ffb_h_DevCtrl")
	operation, _ := dll.FindProc("Ffb_h_EffOp")
	if reg == nil || device == nil || constant == nil {
		return
	}
	activeForce.Store(&forceTarget{id, v})
	if forceProc == 0 {
		forceProc = windows.NewCallback(func(packet, context uintptr) uintptr {
			target := activeForce.Load()
			if target == nil || packet == 0 {
				return 0
			}
			v, id := target.sink, target.id
			var dev uint32
			if rc, _, _ := device.Call(packet, uintptr(unsafe.Pointer(&dev))); uint32(rc) != 0 || uintptr(dev) != id {
				return 0
			}
			var effect [2]uint32 // padded BYTE effect ID, LONG magnitude
			if rc, _, _ := constant.Call(packet, uintptr(unsafe.Pointer(&effect))); uint32(rc) == 0 {
				v.set(float64(int16(effect[1])) / 10000)
				return 0
			}
			if control != nil {
				var cmd uint32
				if rc, _, _ := control.Call(packet, uintptr(unsafe.Pointer(&cmd))); uint32(rc) == 0 && cmd >= 2 && cmd <= 5 {
					v.set(0)
				}
			}
			if operation != nil {
				var op [3]uint32
				if rc, _, _ := operation.Call(packet, uintptr(unsafe.Pointer(&op))); uint32(rc) == 0 && op[1] == 3 {
					v.set(0)
				}
			}
			return 0
		})
	}
	reg.Call(forceProc, 0)
}
