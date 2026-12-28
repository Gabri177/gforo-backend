package main

import (
	"context"
	"errors"
	"io/fs"
	"log"
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"sync/atomic"
	"syscall"
	"time"
)

const (
	maxTries  = 3
	spareDisk = 300 * mb
	// 正在写的文件一直在变，这么久没动过的就是没人要的
	leftOver = 7 * time.Hour
)

// worker 一件一件地办。一共两个：一个只管新传的图片和封面，另一个压视频和旧文件。
// 前一个有事时，后一个会停下来让它，所以同一时间还是只有一件在算。
type worker struct {
	files, work string // 用户传的（只读），和放成品的地方
	queue       *queue
	from, to    lane
	turn        *turn // 自己可以被插队
	ahead       *turn // 自己可以插别人的队
	wake        chan struct{}
	percent     atomic.Int64
	problem     *atomic.Value
}

var goodKey = regexp.MustCompile(`^[A-Za-z0-9_-]{10,40}$`)

func (w *worker) loop(ctx context.Context) {
	for ctx.Err() == nil {
		if problem := w.checkFolders(); problem != "" {
			w.setProblem(problem)
			w.rest(ctx, 15*time.Second)
			continue
		}
		j, err := w.queue.take(w.from, w.to)
		switch {
		case err != nil && j != nil:
			log.Printf("%s 的内容看不懂：%v", j.Key, err)
			w.finish(ctx, j, failed("broken"), "")
		case err != nil:
			log.Printf("Redis 现在用不了，过一会儿再试：%v", err)
			w.rest(ctx, 5*time.Second)
		case j == nil:
			w.setProblem("")
			w.rest(ctx, 15*time.Second)
		default:
			w.handle(ctx, j)
		}
	}
}

func (w *worker) rest(ctx context.Context, most time.Duration) {
	select {
	case <-ctx.Done():
	case <-w.wake:
	case <-time.After(most):
	}
}

// checkFolders 先看看能不能干活：读得到、写得进、硬盘还有地方。
func (w *worker) checkFolders() string {
	if _, err := os.ReadDir(w.files); err != nil {
		return "folder"
	}
	probe := filepath.Join(w.work, ".probe")
	if err := os.WriteFile(probe, nil, 0o644); err != nil {
		if errors.Is(err, syscall.ENOSPC) {
			return "disk"
		}
		return "folder"
	}
	os.Remove(probe)
	if w.free() < spareDisk {
		return "disk"
	}
	return ""
}

func (w *worker) free() int64 {
	var disk syscall.Statfs_t
	if syscall.Statfs(w.work, &disk) != nil {
		return 0
	}
	return int64(disk.Bavail) * int64(disk.Bsize)
}

func (w *worker) setProblem(problem string) {
	if old := w.problem.Swap(problem); old != problem && problem != "" {
		log.Printf("现在干不了活：%s", map[string]string{"disk": "硬盘快满了", "folder": "上传的文件夹读不了，或者成品的文件夹写不了"}[problem])
	}
}

func failed(note string) *report { return &report{Type: "FAILED", Note: note, Playable: true} }

// handle 办一件，不管出什么事都有个交代：办好了、办不成、还回去。
func (w *worker) handle(ctx context.Context, j *job) {
	w.percent.Store(0)
	if !goodKey.MatchString(j.Key) {
		w.finish(ctx, j, failed("broken"), "")
		return
	}
	// 上一次突然停了，会留下写到一半的
	w.sweep(j.Key+".", ".part.")
	if j.Tries > maxTries {
		w.finish(ctx, j, failed("crashed"), "")
		return
	}
	started := time.Now()
	work, stop := context.WithCancel(ctx)
	go w.heartbeat(work, stop, j)
	if w.ahead != nil {
		w.ahead.pause()
	}
	result, next, err := w.do(work, j)
	if w.ahead != nil {
		w.ahead.goOn()
	}
	cancelled := work.Err() != nil && ctx.Err() == nil
	stop()
	if err != nil || cancelled {
		w.sweep(j.Key+"."+j.Token, "")
	}

	switch {
	case ctx.Err() != nil && err != nil:
		// 正要关机，还回去，不算试过
		if err := w.queue.back(j, false); err != nil {
			log.Printf("%s 没能还回去，过一分钟会自己重新排：%v", j.Key, err)
		}
	case cancelled:
		log.Printf("%s 不用办了", j.Key)
	case err == nil:
		log.Printf("%s %s%s 用了 %.1f 秒", j.Key, result.Type, note(result), time.Since(started).Seconds())
		w.finish(ctx, j, result, next)
	case errors.Is(err, fs.ErrPermission):
		w.setProblem("folder")
		w.queue.back(j, false)
		w.rest(ctx, 15*time.Second)
	default:
		log.Printf("%s 第 %d 次没办成：%v", j.Key, j.Tries, err)
		reason := reasonOf(err)
		if reason == "crashed" && j.Tries < maxTries {
			w.queue.back(j, true)
			w.rest(ctx, 5*time.Second)
			return
		}
		w.finish(ctx, j, failed(reason), "")
	}
}

func note(r *report) string {
	if r.Note == "" {
		return ""
	}
	return "（" + r.Note + "）"
}

func reasonOf(err error) string {
	for _, known := range []error{errBroken, errTimeout, errTooBig, errTooLong} {
		if errors.Is(err, known) {
			return known.Error()
		}
	}
	if errors.Is(err, fs.ErrNotExist) {
		return "gone"
	}
	return "crashed"
}

// heartbeat 隔几秒报一次到。Redis 说不用办了就停下；Redis 断了就接着办，等它回来。
func (w *worker) heartbeat(ctx context.Context, stop context.CancelFunc, j *job) {
	beat := time.NewTicker(5 * time.Second)
	defer beat.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-beat.C:
			if mine, err := w.queue.keep(j, int(w.percent.Load())); err == nil && !mine {
				stop()
				return
			}
		}
	}
}

// finish 交结果。Redis 断了就等它回来，不白干。对方说不要了，就把成品扔掉。
func (w *worker) finish(ctx context.Context, j *job, r *report, next string) {
	for try := 0; ; try++ {
		mine, err := w.queue.done(j, r, next, max(slow, j.Lane))
		if err == nil {
			if !mine {
				w.sweep(j.Key+"."+j.Token, "")
			}
			return
		}
		if try == 0 {
			log.Printf("%s 的结果还交不出去，等 Redis 回来：%v", j.Key, err)
		}
		if ctx.Err() != nil || try > 200 {
			w.sweep(j.Key+"."+j.Token, "")
			return
		}
		select {
		case <-ctx.Done():
		case <-time.After(3 * time.Second):
		}
	}
}

// do 真正动手。next 不空，就是看过了，接下来排到压视频的队里。
func (w *worker) do(ctx context.Context, j *job) (result *report, next string, err error) {
	source := filepath.Join(w.files, j.Key[:2], j.Key)
	info, err := os.Stat(source)
	if err != nil {
		return nil, "", err
	}
	if w.free() < info.Size()+spareDisk {
		return nil, "", syscall.ENOSPC
	}
	made := filepath.Join(w.work, j.Key+"."+j.Token)
	if !j.Video {
		part := made + ".part.webp"
		if result, err = w.picture(ctx, j, source, part); err == nil && result.Type == "LIGHT" {
			err = os.Rename(part, made)
		}
		os.Remove(part)
		return result, "", err
	}
	return w.video(ctx, j, source, made)
}

func (w *worker) video(ctx context.Context, j *job, source, made string) (result *report, next string, err error) {
	c, err := w.look(ctx, source)
	if err != nil {
		return nil, "", err
	}
	if c.seconds > maxSeconds {
		return nil, "", errTooLong
	}
	about := report{Width: c.width, Height: c.height, Seconds: max(1, int(c.seconds+0.5)), Playable: c.everywhere()}
	p := planFor(c, j.Quality, j.MaxSide)
	part := made + ".part.mp4"
	defer os.Remove(part)

	if j.Phase == "" {
		cover := made + ".poster"
		// 没有封面也没关系，播放器会自己截一张
		if err := w.poster(ctx, c, source, cover); err == nil {
			about.Poster = true
		} else if ctx.Err() != nil {
			return nil, "", errStopped
		} else {
			os.Remove(cover)
		}
		if !p.light {
			about.Type = "LOOK"
			return &about, "encode", nil
		}
	}
	better := false
	if !p.light {
		if err := w.encode(ctx, c, p, source, part); err != nil {
			return nil, "", err
		}
		info, err := os.Stat(part)
		if err != nil {
			return nil, "", err
		}
		better = !about.Playable || float64(info.Size()) < float64(c.size)*worthVideo
	}
	if better {
		about.Width, about.Height = p.width, p.height
	} else if c.kind == mov && !c.streams {
		// 压了也小不了多少，就只换包装，能一边下载一边放
		if err := w.rewrap(ctx, c, source, part); err != nil {
			return nil, "", err
		}
	} else {
		about.Type, about.Note = "KEPT", "light"
		return &about, "", nil
	}
	about.Type, about.Mime, about.Playable = "LIGHT", "video/mp4", true
	return &about, "", os.Rename(part, made)
}

// sweep 删掉放成品的地方里，名字以 prefix 开头、里面有 part 的。
func (w *worker) sweep(prefix, part string) {
	entries, _ := os.ReadDir(w.work)
	for _, entry := range entries {
		if name := entry.Name(); strings.HasPrefix(name, prefix) && strings.Contains(name, part) {
			os.Remove(filepath.Join(w.work, entry.Name()))
		}
	}
}

// sweepOld 突然断电、后端一直没来拿的，过几个小时清掉。
func sweepOld(work string) {
	entries, _ := os.ReadDir(work)
	for _, entry := range entries {
		if info, err := entry.Info(); err == nil && !info.IsDir() && time.Since(info.ModTime()) > leftOver {
			os.Remove(filepath.Join(work, entry.Name()))
		}
	}
}
