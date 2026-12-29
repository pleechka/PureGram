package main

/*
#include <stdlib.h>
*/
import "C"

import (
	"bytes"
	"fmt"
	"sync"
	"unsafe"

	"github.com/xtls/xray-core/core"
	"github.com/xtls/xray-core/features/stats"
	"github.com/xtls/xray-core/infra/conf/serial"

	_ "github.com/xtls/xray-core/app/dispatcher"
	_ "github.com/xtls/xray-core/app/log"
	_ "github.com/xtls/xray-core/app/policy"
	_ "github.com/xtls/xray-core/app/proxyman/inbound"
	_ "github.com/xtls/xray-core/app/proxyman/outbound"
	_ "github.com/xtls/xray-core/app/stats"
	_ "github.com/xtls/xray-core/proxy/freedom"
	_ "github.com/xtls/xray-core/proxy/shadowsocks"
	_ "github.com/xtls/xray-core/proxy/shadowsocks_2022"
	_ "github.com/xtls/xray-core/proxy/socks"
	_ "github.com/xtls/xray-core/proxy/trojan"
	_ "github.com/xtls/xray-core/proxy/vless/outbound"
	_ "github.com/xtls/xray-core/proxy/vmess/outbound"
	_ "github.com/xtls/xray-core/transport/internet/grpc"
	_ "github.com/xtls/xray-core/transport/internet/headers/http"
	_ "github.com/xtls/xray-core/transport/internet/headers/noop"
	_ "github.com/xtls/xray-core/transport/internet/httpupgrade"
	_ "github.com/xtls/xray-core/transport/internet/reality"
	_ "github.com/xtls/xray-core/transport/internet/splithttp"
	_ "github.com/xtls/xray-core/transport/internet/tagged/taggedimpl"
	_ "github.com/xtls/xray-core/transport/internet/tcp"
	_ "github.com/xtls/xray-core/transport/internet/tls"
	_ "github.com/xtls/xray-core/transport/internet/websocket"
)

const (
	resultOK              = 0
	resultAlreadyRunning  = 1
	resultInvalidArgument = 2
	resultConfigInvalid   = 3
	resultStartFailed     = 4
	resultNotRunning      = 5
	resultPanic           = 6

	outboundTag = "proxy"
)

var (
	mutex     sync.Mutex
	instance  *core.Instance
	errorText string
)

func setError(text string) {
	errorText = text
}

func loadConfig(json *C.char) (*core.Config, int) {
	if json == nil {
		setError("empty config")
		return nil, resultInvalidArgument
	}
	raw := C.GoString(json)
	if len(raw) == 0 {
		setError("empty config")
		return nil, resultInvalidArgument
	}
	config, err := serial.LoadJSONConfig(bytes.NewReader([]byte(raw)))
	if err != nil {
		setError(err.Error())
		return nil, resultConfigInvalid
	}
	return config, resultOK
}

//export pgxc_version
func pgxc_version() *C.char {
	return C.CString(core.Version())
}

//export pgxc_free
func pgxc_free(pointer *C.char) {
	if pointer != nil {
		C.free(unsafe.Pointer(pointer))
	}
}

//export pgxc_last_error
func pgxc_last_error() *C.char {
	mutex.Lock()
	defer mutex.Unlock()
	return C.CString(errorText)
}

//export pgxc_test
func pgxc_test(json *C.char) (result C.int) {
	mutex.Lock()
	defer mutex.Unlock()
	defer func() {
		if recovered := recover(); recovered != nil {
			setError(fmt.Sprint(recovered))
			result = resultPanic
		}
	}()
	setError("")
	_, code := loadConfig(json)
	return C.int(code)
}

//export pgxc_start
func pgxc_start(json *C.char) (result C.int) {
	mutex.Lock()
	defer mutex.Unlock()
	defer func() {
		if recovered := recover(); recovered != nil {
			setError(fmt.Sprint(recovered))
			if instance != nil {
				_ = instance.Close()
				instance = nil
			}
			result = resultPanic
		}
	}()
	if instance != nil {
		setError("already running")
		return resultAlreadyRunning
	}
	setError("")
	config, code := loadConfig(json)
	if code != resultOK {
		return C.int(code)
	}
	server, err := core.New(config)
	if err != nil {
		setError(err.Error())
		return resultStartFailed
	}
	if err := server.Start(); err != nil {
		_ = server.Close()
		setError(err.Error())
		return resultStartFailed
	}
	instance = server
	return resultOK
}

//export pgxc_stop
func pgxc_stop() (result C.int) {
	mutex.Lock()
	defer mutex.Unlock()
	defer func() {
		if recovered := recover(); recovered != nil {
			setError(fmt.Sprint(recovered))
			instance = nil
			result = resultPanic
		}
	}()
	if instance == nil {
		return resultNotRunning
	}
	err := instance.Close()
	instance = nil
	if err != nil {
		setError(err.Error())
	} else {
		setError("")
	}
	return resultOK
}

//export pgxc_is_running
func pgxc_is_running() C.int {
	mutex.Lock()
	defer mutex.Unlock()
	if instance != nil {
		return 1
	}
	return 0
}

func counter(direction string) C.longlong {
	mutex.Lock()
	defer mutex.Unlock()
	if instance == nil {
		return 0
	}
	manager, ok := instance.GetFeature(stats.ManagerType()).(stats.Manager)
	if !ok || manager == nil {
		return 0
	}
	value := manager.GetCounter("outbound>>>" + outboundTag + ">>>traffic>>>" + direction)
	if value == nil {
		return 0
	}
	return C.longlong(value.Value())
}

//export pgxc_uplink
func pgxc_uplink() C.longlong {
	return counter("uplink")
}

//export pgxc_downlink
func pgxc_downlink() C.longlong {
	return counter("downlink")
}

func main() {}
