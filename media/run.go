package main

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"os"
	"os/exec"
	"strconv"
	"strings"
	"sync"
	"syscall"
	"time"
)

// 没办成的原因。前面这几种再试也一样，直接算失败；别的（被系统杀掉、硬盘读写出错）可以再试。
var (
	errBroken  = errors.New("broken")
	errTimeout = errors.New("timeout")
	errTooBig  = errors.New("too-big")
	errTooLong = errors.New("too-long")
	errStopped = errors.New("stopped") // 不用办了，或者正要关机
	errKilled  = errors.New("crashed")
)

// turn 保证同一时间只有一个在算。新传的图片来了，正在压的视频先停一停，图片好了再接着压。
type turn struct {
	mu     sync.Mutex
	paused bool
	pid    int // 正在压视频的那个程序，没有就是 0
}

func (t *turn) pause() { t.set(true, syscall.SIGSTOP) }
func (t *turn) goOn()  { t.set(false, syscall.SIGCONT) }

func (t *turn) set(paused bool, signal syscall.Signal) {
	t.mu.Lock()
	defer t.mu.Unlock()
	t.paused = paused
	if t.pid != 0 {
		syscall.Kill(-t.pid, signal)
	}
}

func (t *turn) isPaused() bool {
	t.mu.Lock()
	defer t.mu.Unlock()
	return t.paused
}

func (t *turn) enter(pid int) {
	t.mu.Lock()
	defer t.mu.Unlock()
	t.pid = pid
	if t.paused && pid != 0 {
		syscall.Kill(-pid, syscall.SIGSTOP)
	}
}

// tool 是要跑的一个程序。里面读的是陌生人传来的文件，所以时间、写多少、能看见什么都有限制。
type tool struct {
	args  []string
	limit time.Duration // 只算真正在跑的时间，停着等的不算
	out   string        // 写到哪个文件，超过 most 就停
	most  int64
	line  func(string) // 每输出一行叫一次
}

const maxOutput = 1 << 20

func (w *worker) run(ctx context.Context, t tool) (string, error) {
	cmd := exec.Command(t.args[0], t.args[1:]...)
	// 不把自己的环境变量传下去，里面有 Redis 的密码
	cmd.Env = []string{"PATH=" + os.Getenv("PATH"), "HOME=/tmp", "TMPDIR=/tmp", "LC_ALL=C.UTF-8",
		"VIPS_BLOCK_UNTRUSTED=1", "VIPS_CONCURRENCY=1", "VIPS_WARNING=0"}
	cmd.SysProcAttr = &syscall.SysProcAttr{Setpgid: true, Pdeathsig: syscall.SIGKILL}
	var stderr tail
	stdout := &lines{each: t.line}
	cmd.Stdout, cmd.Stderr = stdout, &stderr
	cmd.WaitDelay = 5 * time.Second
	if err := cmd.Start(); err != nil {
		return "", err
	}
	pid := cmd.Process.Pid
	// 内存不够时先停它，别停自己
	os.WriteFile("/proc/"+strconv.Itoa(pid)+"/oom_score_adj", []byte("1000"), 0)
	if w.turn != nil {
		w.turn.enter(pid)
		defer w.turn.enter(0)
	}
	ended := make(chan error, 1)
	go func() { ended <- cmd.Wait() }()

	const tick = 500 * time.Millisecond
	watch := time.NewTicker(tick)
	defer watch.Stop()
	var why error
	var spent time.Duration
	stop := func(reason error) {
		if why == nil {
			why = reason
			syscall.Kill(-pid, syscall.SIGKILL)
		}
	}
	done := ctx.Done()
	for {
		select {
		case err := <-ended:
			if why != nil {
				return "", why
			}
			return stdout.String(), explain(err, stderr.String())
		case <-done:
			stop(errStopped)
			done = nil
		case <-watch.C:
			if w.turn == nil || !w.turn.isPaused() {
				spent += tick
			}
			if spent > t.limit {
				stop(errTimeout)
			}
			if info, err := os.Stat(t.out); t.out != "" && err == nil && info.Size() > t.most {
				stop(errTooBig)
			}
		}
	}
}

// explain 分清楚是文件坏了（程序自己说不行），还是被系统停掉的。
func explain(err error, said string) error {
	if err == nil {
		return nil
	}
	var exit *exec.ExitError
	if !errors.As(err, &exit) {
		return err
	}
	if status, ok := exit.Sys().(syscall.WaitStatus); ok && status.Signaled() {
		return fmt.Errorf("%w: %v", errKilled, status.Signal())
	}
	if strings.Contains(said, "No space left on device") || strings.Contains(said, "Cannot allocate memory") {
		return fmt.Errorf("%w: %s", errKilled, said)
	}
	return fmt.Errorf("%w: %s", errBroken, said)
}

// lines 一边收输出，一边按行交出去。太多了就只留前面的。
type lines struct {
	each func(string)
	text bytes.Buffer
	rest []byte
}

func (l *lines) Write(data []byte) (int, error) {
	if l.each == nil {
		if room := maxOutput - l.text.Len(); room > 0 {
			l.text.Write(data[:min(room, len(data))])
		}
		return len(data), nil
	}
	l.rest = append(l.rest, data...)
	for {
		at := bytes.IndexByte(l.rest, '\n')
		if at < 0 {
			break
		}
		l.each(strings.TrimSpace(string(l.rest[:at])))
		l.rest = l.rest[at+1:]
	}
	if len(l.rest) > maxOutput {
		l.rest = nil
	}
	return len(data), nil
}

func (l *lines) String() string { return l.text.String() }

// tail 只留最后几百个字，出错时写进日志。
type tail struct{ data []byte }

func (t *tail) Write(data []byte) (int, error) {
	t.data = append(t.data, data...)
	if len(t.data) > 600 {
		t.data = append([]byte(nil), t.data[len(t.data)-600:]...)
	}
	return len(data), nil
}

func (t *tail) String() string { return strings.Join(strings.Fields(string(t.data)), " ") }
