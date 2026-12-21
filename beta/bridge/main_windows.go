package main

import (
	"errors"
	"fmt"
	"golang.org/x/sys/windows"
	"net"
	"os"
	"runtime"
	"sync/atomic"
	"unsafe"
)

func adapters() ([]endpoint, error) {
	size := uint32(16384)
	var first *windows.IpAdapterAddresses
	for {
		buf := make([]byte, size)
		first = (*windows.IpAdapterAddresses)(unsafe.Pointer(&buf[0]))
		err := windows.GetAdaptersAddresses(windows.AF_INET, windows.GAA_FLAG_INCLUDE_GATEWAYS, 0, first, &size)
		if err == windows.ERROR_BUFFER_OVERFLOW {
			continue
		}
		if err != nil {
			return nil, err
		}
		break
	}
	var list []endpoint
	for a := first; a != nil; a = a.Next {
		if a.OperStatus != windows.IfOperStatusUp || a.IfType == 24 {
			continue
		}
		description := windows.UTF16PtrToString(a.Description)
		name := windows.UTF16PtrToString(a.FriendlyName) + " / " + description
		usb := tetherDriver(a.IfType, description)
		for u := a.FirstUnicastAddress; u != nil; u = u.Next {
			ip := u.Address.IP().To4()
			if ip == nil || ip.IsLoopback() || ip.IsUnspecified() || ip.IsLinkLocalUnicast() || u.OnLinkPrefixLength > 32 || u.OnLinkPrefixLength == 0 {
				continue
			}
			mask := net.CIDRMask(int(u.OnLinkPrefixLength), 32)
			subnet := &net.IPNet{IP: ip.Mask(mask), Mask: mask}
			ep := endpoint{index: a.IfIndex, ip: ip, label: name, subnet: subnet, usb: usb}
			if usb {
				for g := a.FirstGatewayAddress; g != nil; g = g.Next {
					if gw := g.Address.IP().To4(); validGateway(ip, gw, subnet) {
						ep.gateway = gw
						break
					}
				}
			}
			list = append(list, ep)
		}
	}
	return list, nil
}

// A new job owns the socket, mapping handles and virtual controller until it
// signals completion. Only the window thread may start or stop jobs.
type job struct {
	stop   chan struct{}
	done   chan error
	latest atomic.Pointer[telemetry]
	code   string
	ep     endpoint
}

func start(c config, ep endpoint) *job {
	j := &job{stop: make(chan struct{}), done: make(chan error, 1), ep: ep}
	if !c.autoUSB(ep) {
		j.code = newCode()
	}
	go func() { j.done <- j.run(c) }()
	return j
}
func (j *job) run(cfg config) error {
	ep := j.ep
	conn, err := net.ListenUDP("udp4", &net.UDPAddr{IP: ep.ip, Port: port})
	if err != nil {
		if errors.Is(err, windows.WSAEADDRNOTAVAIL) && cfg.autoUSB(ep) {
			return errAdapterLost
		}
		return fmt.Errorf("cannot open UDP %d. Close any other bridge and retry. %w", port, err)
	}
	defer conn.Close()
	// Android can reject the initial discovery packet before its socket opens.
	raw, err := conn.SyscallConn()
	if err != nil {
		return err
	}
	var ioctlErr error
	err = raw.Control(func(fd uintptr) {
		var off, returned uint32
		ioctlErr = windows.WSAIoctl(windows.Handle(fd), 0x9800000c, (*byte)(unsafe.Pointer(&off)), 4, nil, 0, &returned, nil, 0)
	})
	if err != nil {
		return err
	}
	if ioctlErr != nil && !errors.Is(ioctlErr, windows.WSAEOPNOTSUPP) {
		return ioctlErr
	}
	var joy feeder
	feed := &simReader{mode: cfg.source()}
	defer feed.close()
	if cfg.mode == driving {
		device, e := openJoy(uintptr(cfg.device), cfg.dll, &feed.ffb)
		if e != nil {
			return e
		}
		defer device.close()
		joy = device
	}
	j.latest.Store(&telemetry{})
	return stream(conn, ep, j.code, joy, feed, j.stop, func(t telemetry) { j.latest.Store(&t) })
}
func main() {
	runtime.LockOSThread()
	cfg, err := options(os.Args[1:])
	if err != nil {
		notice(0, err.Error()+"\n\nOptions: -ip <IPv4>, -device 1, -haptics-only, -source auto|ac|lmu|rf2|vjoy|demo, -dll <absolute path>")
		return
	}
	if err := openWindow(cfg); err != nil {
		notice(0, err.Error())
	}
}
