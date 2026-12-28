package main

import (
	"context"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync/atomic"
	"testing"
	"time"
)

// 要有真的 Redis：REDIS_ADDR、REDIS_USER、REDIS_PASSWORD。没有就跳过。
// 用的就是 media 自己那个只能碰 media:* 的用户，所以权限少给了一样也会在这里发现。
func line(t *testing.T) *queue {
	if os.Getenv("REDIS_ADDR") == "" {
		t.Skip("没有 REDIS_ADDR")
	}
	connect := func() *redisClient {
		return &redisClient{addr: os.Getenv("REDIS_ADDR"), user: os.Getenv("REDIS_USER"), password: os.Getenv("REDIS_PASSWORD")}
	}
	q := &queue{redis: connect(), bell: connect()}
	q.must(t, "DEL", "media:queue", "media:doing", "media:bell", "events:media-done")
	return q
}

func (q *queue) must(t *testing.T, args ...string) any {
	t.Helper()
	reply, err := q.redis.do(0, args...)
	if err != nil {
		t.Fatalf("%v: %v", args, err)
	}
	return reply
}

func (q *queue) add(t *testing.T, key string, in lane, score int64) {
	q.must(t, "DEL", "media:job:"+key)
	q.must(t, "HSET", "media:job:"+key, "body", `{"video":true,"quality":"SMALL","maxSide":1280}`, "lane", strconv.Itoa(int(in)), "phase", "")
	q.must(t, "ZADD", "media:queue", number(float64(in)*laneSize+float64(score)), key)
}

func TestQueue(t *testing.T) {
	q := line(t)
	take := func(from, to lane, want string) *job {
		t.Helper()
		j, err := q.take(from, to)
		if err != nil {
			t.Fatal(err)
		}
		if got := ""; j != nil && j.Key != want || j == nil && want != got {
			t.Fatalf("took %+v, want %q", j, want)
		}
		return j
	}
	q.add(t, "oldFile00000", older, 1)
	q.add(t, "newVideo0000", slow, 2)
	q.add(t, "newPicture00", quick, 3)
	take(quick, quick, "newPicture00")
	take(quick, quick, "")
	video := take(slow, older, "newVideo0000")
	if !video.Video || video.Quality != "SMALL" || video.MaxSide != 1280 || video.Tries != 1 || video.Lane != slow {
		t.Errorf("%+v", video)
	}
	if mine, err := q.keep(video, 40); !mine || err != nil {
		t.Error(mine, err)
	}
	// 看过了，接着排到下一步
	if ok, err := q.done(video, &report{Type: "LOOK", Seconds: 9}, "encode", slow); !ok || err != nil {
		t.Error(ok, err)
	}
	video = take(slow, older, "newVideo0000")
	if video.Phase != "encode" || video.Tries != 1 {
		t.Errorf("%+v", video)
	}
	// 突然停了：过了时间没报到，就轮到别人。先前那个回来时，说什么都不算
	q.must(t, "ZADD", "media:doing", "5", video.Key)
	take(slow, slow, "newVideo0000")
	if mine, _ := q.keep(video, 50); mine {
		t.Error("someone else has it now")
	}
	if ok, _ := q.done(video, &report{Type: "LIGHT"}, "", slow); ok {
		t.Error("the late one must not count")
	}
	// 用户把文件删了，后端会把这一件拿掉
	old := take(older, older, "oldFile00000")
	q.must(t, "DEL", "media:job:"+old.Key)
	q.must(t, "ZREM", "media:doing", old.Key)
	if mine, err := q.keep(old, 1); mine || err != nil {
		t.Error("deleted", mine, err)
	}
	// 还回去的不算试过，办砸的算
	q.add(t, "again0000000", older, 1)
	j := take(older, older, "again0000000")
	q.back(j, false)
	if j = take(older, older, "again0000000"); j.Tries != 1 {
		t.Error("tries", j.Tries)
	}
	q.back(j, true)
	if j = take(older, older, "again0000000"); j.Tries != 2 {
		t.Error("tries", j.Tries)
	}
	if err := q.alive("disk"); err != nil {
		t.Error(err)
	}
	if _, err := q.redis.do(0, "SET", "login:token", "x"); err == nil {
		t.Error("the media account must not touch anything else")
	}
}

func TestTwoAtOnce(t *testing.T) {
	q := line(t)
	const all = 60
	for i := range all {
		q.add(t, "twoAtOnce"+strconv.Itoa(1000+i), quick, int64(i))
	}
	var done atomic.Int64
	seen := make(chan string, all*2)
	finished := make(chan bool)
	for range 2 {
		go func() {
			mine := line2(q)
			for {
				j, err := mine.take(quick, older)
				if err != nil || j == nil {
					break
				}
				seen <- j.Key
				if ok, _ := mine.done(j, &report{Type: "KEPT"}, "", quick); ok {
					done.Add(1)
				}
			}
			finished <- true
		}()
	}
	<-finished
	<-finished
	close(seen)
	keys := map[string]bool{}
	for key := range seen {
		if keys[key] {
			t.Error("twice:", key)
		}
		keys[key] = true
	}
	if len(keys) != all || done.Load() != all {
		t.Error(len(keys), done.Load())
	}
}

func line2(q *queue) *queue {
	r := &redisClient{addr: q.redis.addr, user: q.redis.user, password: q.redis.password}
	return &queue{redis: r, bell: r}
}

// 一整圈：排着视频和图片，图片先好；中途删掉的停下来，坏的不挡着后面的。
func TestWholeWorker(t *testing.T) {
	one := bench(t)
	q := line(t)
	turn := &turn{}
	one.queue, one.from, one.to, one.turn, one.wake = q, slow, older, turn, make(chan struct{}, 1)
	two := &worker{files: one.files, work: one.work, queue: q, ahead: turn, wake: make(chan struct{}, 1), problem: one.problem}
	store := func(key string, args ...string) {
		os.MkdirAll(filepath.Join(one.files, key[:2]), 0o755)
		path := filepath.Join(t.TempDir(), key)
		ffmpeg(t, append(args, path+".mp4")...)
		os.Rename(path+".mp4", filepath.Join(one.files, key[:2], key))
	}
	store("longVideo00001", "-f", "lavfi", "-i", "testsrc2=s=1920x1080:r=30:d=60,noise=alls=20:allf=t", "-c:v", "libx264", "-preset", "ultrafast", "-crf", "20", "-pix_fmt", "yuv420p")
	store("shortVideo0001", "-f", "lavfi", "-i", "testsrc2=s=640x360:r=30:d=2", "-c:v", "libx264", "-preset", "ultrafast", "-crf", "5", "-pix_fmt", "yuv420p")
	os.WriteFile(filepath.Join(one.files, "sh", "shBroken000001"), []byte("not a video"), 0o644)

	ctx, stop := context.WithCancel(context.Background())
	defer stop()
	q.add(t, "longVideo00001", quick, 1)
	go two.loop(ctx)
	go one.loop(ctx)
	until := func(what string, ok func() bool) {
		t.Helper()
		for start := time.Now(); !ok(); time.Sleep(200 * time.Millisecond) {
			if time.Since(start) > time.Minute {
				t.Fatal("still waiting for", what)
			}
		}
	}
	said := func(key, kind string) bool {
		files, _ := filepath.Glob(filepath.Join(one.work, key+".*"))
		return len(files) > 0 && strings.Contains(strings.Join(files, " "), kind)
	}
	until("the poster", func() bool { return said("longVideo00001", ".poster") })
	until("the encoder", func() bool { return said("longVideo00001", ".part.mp4") })
	q.add(t, "shBroken000001", quick, 1)
	q.add(t, "shortVideo0001", quick, 1)
	two.wake <- struct{}{}
	until("the short one's poster, while the long one waits", func() bool { return said("shortVideo0001", ".poster") })
	if !said("longVideo00001", ".part.mp4") {
		t.Error("the long one should still be there")
	}
	// 删掉正在压的那个，短的就轮到了
	q.must(t, "DEL", "media:job:longVideo00001")
	q.must(t, "ZREM", "media:doing", "longVideo00001")
	until("the short one", func() bool {
		light, _ := filepath.Glob(filepath.Join(one.work, "shortVideo0001.????????"))
		return len(light) == 1
	})
	if said("longVideo00001", ".part.") {
		t.Error("a cancelled job left its file behind")
	}
}
