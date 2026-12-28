// media 把用户传的图片和视频变轻：图片变成 WebP，视频变成哪儿都能放的 MP4。
// 只从 Redis 领活，只读上传的文件夹，只写放成品的文件夹，不碰数据库。它停着，网站照样能用，只是放原来的文件。
package main

import (
	"context"
	"log"
	"os"
	"os/signal"
	"runtime/debug"
	"strconv"
	"sync"
	"sync/atomic"
	"syscall"
	"time"
)

func env(name, otherwise string) string {
	if value := os.Getenv(name); value != "" {
		return value
	}
	return otherwise
}

func main() {
	log.SetFlags(log.Ltime)
	debug.SetGCPercent(50)
	hideSecrets()
	db, _ := strconv.Atoi(env("REDIS_DB", "0"))
	connect := func() *redisClient {
		return &redisClient{addr: env("REDIS_ADDR", "redis:6379"), user: os.Getenv("REDIS_USER"), password: os.Getenv("REDIS_PASSWORD"), db: db}
	}
	jobs := &queue{redis: connect(), bell: connect()}
	files, work := env("FILES_DIR", "/data/uploads"), env("WORK_DIR", "/data/media")

	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGTERM, syscall.SIGINT)
	defer stop()
	var problem atomic.Value
	problem.Store("")
	turn := &turn{}
	workers := []*worker{
		{files: files, work: work, queue: jobs, from: quick, to: quick, ahead: turn, wake: make(chan struct{}, 1), problem: &problem},
		{files: files, work: work, queue: jobs, from: slow, to: older, turn: turn, wake: make(chan struct{}, 1), problem: &problem},
	}
	var all sync.WaitGroup
	for _, w := range workers {
		all.Go(func() { w.loop(ctx) })
	}
	go listen(ctx, jobs, workers)
	go every(ctx, 10*time.Second, func() { jobs.alive(problem.Load().(string)) })
	go every(ctx, time.Hour, func() { sweepOld(work) })
	log.Print("准备好了，等着图片和视频")
	all.Wait()
	log.Print("停下了")
}

// listen 铃声一响就叫醒两个人。
func listen(ctx context.Context, jobs *queue, workers []*worker) {
	for ctx.Err() == nil {
		if err := jobs.wait(30 * time.Second); err != nil {
			time.Sleep(5 * time.Second)
			continue
		}
		for _, w := range workers {
			select {
			case w.wake <- struct{}{}:
			default:
			}
		}
	}
}

func every(ctx context.Context, pause time.Duration, do func()) {
	do()
	tick := time.NewTicker(pause)
	defer tick.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-tick.C:
			do()
		}
	}
}

// hideSecrets 不让别的程序从 /proc 里看到自己的环境变量，那里有 Redis 的密码。
func hideSecrets() {
	const setDumpable = 4
	syscall.RawSyscall(syscall.SYS_PRCTL, setDumpable, 0, 0)
}
