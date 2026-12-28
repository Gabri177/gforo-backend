package main

import (
	"bytes"
	"context"
	"errors"
	"math/rand"
	"os"
	"os/exec"
	"path/filepath"
	"strconv"
	"strings"
	"sync/atomic"
	"testing"
	"time"
)

// 真的文件、真的 ffmpeg 和 vips。电脑上没有就跳过，在镜像里跑：docker build --target test

func bench(t *testing.T) *worker {
	for _, tool := range []string{"ffmpeg", "ffprobe", "vips", "gif2webp"} {
		if _, err := exec.LookPath(tool); err != nil {
			t.Skip("没有 " + tool)
		}
	}
	dir := t.TempDir()
	w := &worker{files: filepath.Join(dir, "uploads"), work: filepath.Join(dir, "media"), problem: &atomic.Value{}}
	w.problem.Store("")
	os.MkdirAll(filepath.Join(w.files, "ke"), 0o755)
	os.MkdirAll(w.work, 0o755)
	return w
}

func sh(t *testing.T, args ...string) string {
	t.Helper()
	out, err := exec.Command(args[0], args[1:]...).CombinedOutput()
	if err != nil {
		t.Fatalf("%v: %v\n%s", args, err, out)
	}
	return string(out)
}

func ffmpeg(t *testing.T, args ...string) {
	t.Helper()
	sh(t, append([]string{"ffmpeg", "-v", "error", "-y"}, args...)...)
}

const testKey = "keyForTheTests000001"

func (w *worker) source() string { return filepath.Join(w.files, "ke", testKey) }

// put 把文件放到上传的位置，像后端存的那样，没有后缀。
func (w *worker) put(t *testing.T, from string) int64 {
	t.Helper()
	data, err := os.ReadFile(from)
	if err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(w.source(), data, 0o644); err != nil {
		t.Fatal(err)
	}
	return int64(len(data))
}

// all 办到底，和真的一样，看过以后接着压。
func (w *worker) all(t *testing.T, j job) (*report, string, error) {
	t.Helper()
	j.Key, j.Token = testKey, "tokentok"
	if j.Quality == "" {
		j.Quality, j.MaxSide = "BALANCED", 1920
	}
	r, next, err := w.do(context.Background(), &j)
	if err == nil && next != "" {
		if r.Type != "LOOK" || !r.Poster {
			t.Errorf("first look: %+v", r)
		}
		j.Phase = next
		r, _, err = w.do(context.Background(), &j)
	}
	left, _ := filepath.Glob(filepath.Join(w.work, "*.part.*"))
	if len(left) > 0 {
		t.Errorf("left behind: %v", left)
	}
	return r, filepath.Join(w.work, testKey+".tokentok"), err
}

func TestPictures(t *testing.T) {
	w := bench(t)
	in := func(name string) string { return filepath.Join(t.TempDir(), name) }
	noise := "nullsrc=s=2400x1800,geq=r='128+90*sin(X/60)+20*random(1)':g='128+80*cos(Y/70)+20*random(2)':b='100+40*sin((X+Y)/90)'"

	photo := in("photo.jpg")
	ffmpeg(t, "-f", "lavfi", "-i", noise, "-frames:v", "1", "-q:v", "2", photo)
	before := w.put(t, photo)
	r, made, err := w.all(t, job{Width: 2400, Height: 1800})
	if err != nil || r.Type != "LIGHT" || r.Mime != "image/webp" {
		t.Fatalf("photo: %+v %v", r, err)
	}
	if size := strings.Fields(sh(t, "webpinfo", "-quiet", made)); fileSize(made) > before/3 {
		t.Errorf("photo: %d → %d %v", before, fileSize(made), size)
	}
	if got := sizeOf(t, made); got != "2133x1600" {
		t.Error("photo:", got)
	}

	// 浏览器缩小过、存得很清楚的，再压一次；压好的不压第二遍
	sent := in("sent.webp")
	sh(t, "vips", "thumbnail", photo, sent+"[Q=92]", "2133", "--height", "1600")
	before = w.put(t, sent)
	if r, made, err = w.all(t, job{Width: 2133, Height: 1600}); err != nil || r.Type != "LIGHT" || fileSize(made) > before*3/4 {
		t.Errorf("from the browser: %+v %v, %d →", r, err, before)
	}
	sh(t, "vips", "thumbnail", photo, sent+"[Q=60]", "2133", "--height", "1600")
	w.put(t, sent)
	if r, _, err = w.all(t, job{Width: 2133, Height: 1600}); err != nil || r.Type != "KEPT" {
		t.Errorf("already light: %+v %v", r, err)
	}

	// 截图：每一个像素都要一样
	shot := in("shot.png")
	ffmpeg(t, "-f", "lavfi", "-i", "testsrc2=s=1200x900", "-frames:v", "1", "-pix_fmt", "rgb24", shot)
	w.put(t, shot)
	r, made, err = w.all(t, job{Width: 1200, Height: 900})
	if err != nil || r.Type != "LIGHT" {
		t.Fatalf("shot: %+v %v", r, err)
	}
	if pixels(t, shot, "rgb24") != pixels(t, made, "rgb24") {
		t.Error("the screenshot changed")
	}

	// 透明的还是透明的
	clear := in("clear.png")
	ffmpeg(t, "-f", "lavfi", "-i", "testsrc2=s=600x400,format=rgba,colorchannelmixer=aa=0.5", "-frames:v", "1", clear)
	w.put(t, clear)
	if r, made, err = w.all(t, job{Width: 600, Height: 400}); err != nil || r.Type != "LIGHT" {
		t.Fatalf("clear: %+v %v", r, err)
	}
	if head, _ := os.ReadFile(made); !bytes.Contains(head[:64], []byte("VP8")) || !strings.Contains(sh(t, "vips", "copy", made, in("x.png"))+sh(t, "vipsheader", made), "4 bands") {
		t.Error("no longer transparent")
	}

	// 动图还是会动，帧数一样
	moves := in("moves.gif")
	ffmpeg(t, "-f", "lavfi", "-i", "testsrc2=s=320x240:d=2:r=10", moves)
	w.put(t, moves)
	if r, made, err = w.all(t, job{Width: 320, Height: 240}); err != nil || r.Type != "LIGHT" {
		t.Fatalf("gif: %+v %v", r, err)
	}
	if info := sh(t, "webpmux", "-info", made); !strings.Contains(info, "Number of frames: 20") {
		t.Error("gif:", info)
	}

	// 已经压过的不再压第二遍
	done := in("done.webp")
	ffmpeg(t, "-i", photo, "-vf", "scale=1600:-1", "-c:v", "libwebp", "-quality", "80", done)
	w.put(t, done)
	if r, _, err = w.all(t, job{Width: 1600, Height: 1200}); err != nil || r.Type != "KEPT" {
		t.Errorf("webp: %+v %v", r, err)
	}
	for name, content := range map[string]string{"text": "just text", "half a photo": "\xff\xd8\xff\xe0\x00\x10JFIF", "half a png": "\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR"} {
		os.WriteFile(w.source(), []byte(content), 0o644)
		if _, _, err = w.all(t, job{Width: 100, Height: 100}); !errors.Is(err, errBroken) {
			t.Errorf("%s: %v", name, err)
		}
	}
}

func fileSize(path string) int64 {
	info, err := os.Stat(path)
	if err != nil {
		return -1
	}
	return info.Size()
}

func sizeOf(t *testing.T, path string) string {
	return strings.TrimSpace(sh(t, "ffprobe", "-v", "error", "-select_streams", "v", "-show_entries", "stream=width,height", "-of", "csv=p=0:s=x", path))
}

func pixels(t *testing.T, path, format string) string {
	return sh(t, "ffmpeg", "-v", "error", "-i", path, "-pix_fmt", format, "-f", "md5", "-")
}

func TestVideos(t *testing.T) {
	w := bench(t)
	in := func(name string) string { return filepath.Join(t.TempDir(), name) }
	sound := []string{"-f", "lavfi", "-i", "sine=440:d=3"}
	busy := "testsrc2=s=1280x720:r=30:d=3,noise=alls=30:allf=t"
	check := func(name, path string, want job, codec, size string) *report {
		t.Helper()
		before := w.put(t, path)
		r, made, err := w.all(t, want)
		if err != nil {
			t.Errorf("%s: %v", name, err)
			return nil
		}
		if r.Type != "LIGHT" || r.Mime != "video/mp4" || !r.Playable {
			t.Errorf("%s: %+v", name, r)
			return r
		}
		about := sh(t, "ffprobe", "-v", "error", "-show_entries", "stream=codec_name,pix_fmt:format_tags:stream_tags:format=format_name", made)
		if !strings.Contains(about, "codec_name="+codec) || !strings.Contains(about, "pix_fmt=yuv420p\n") || strings.Contains(strings.ToLower(about), "location") || strings.Contains(about, "Apple") {
			t.Errorf("%s: %s", name, about)
		}
		if got := strings.Split(sizeOf(t, made), "\n")[0]; !strings.HasPrefix(got, size) {
			t.Errorf("%s: %s, want %s", name, got, size)
		}
		if !streamsWell(made) {
			t.Errorf("%s cannot start before it is all there", name)
		}
		t.Logf("%-14s %6d KB → %6d KB  %+v", name, before/1024, fileSize(made)/1024, *r)
		return r
	}

	// 像苹果手机：HEVC 10 位、竖着拍、记着拍摄地点
	flat, iphone := in("flat.mov"), in("iphone.mov")
	ffmpeg(t, append(append([]string{"-f", "lavfi", "-i", busy}, sound...), "-c:v", "libx265", "-x265-params", "log-level=error:colorprim=bt2020:transfer=arib-std-b67:colormatrix=bt2020nc", "-preset", "ultrafast", "-pix_fmt", "yuv420p10le", "-tag:v", "hvc1", "-c:a", "aac",
		"-color_primaries", "bt2020", "-color_trc", "arib-std-b67", "-colorspace", "bt2020nc", flat)...)
	ffmpeg(t, "-display_rotation", "90", "-i", flat, "-c", "copy", "-map_metadata", "-1", "-metadata", "com.apple.quicktime.location.ISO6709=+31.2304+121.4737+010.000/", "-metadata", "location=+31.2304+121.4737/",
		"-metadata", "com.apple.quicktime.make=Apple", "-movflags", "use_metadata_tags", iphone)
	if !strings.Contains(sh(t, "ffprobe", "-v", "error", "-show_entries", "format_tags", iphone), "31.2304") {
		t.Fatal("the test clip has no location")
	}
	check("iphone", iphone, job{Video: true}, "h264", "720x1280")
	if posters, _ := filepath.Glob(filepath.Join(w.work, "*.poster")); len(posters) != 1 || sizeOf(t, posters[0]) != "540x960" {
		t.Error("poster:", posters)
	}

	heavy := in("heavy.mp4")
	ffmpeg(t, append(append([]string{"-f", "lavfi", "-i", busy}, sound...), "-c:v", "libx264", "-preset", "ultrafast", "-crf", "10", "-pix_fmt", "yuv420p", heavy)...)
	check("heavy", heavy, job{Video: true}, "h264", "1280x720")
	check("small side", heavy, job{Video: true, Quality: "SMALL", MaxSide: 640}, "h264", "640x360")

	// 已经很小的：mp4 不动，mov 只换包装
	small, wrapped := in("small.mp4"), in("small.mov")
	ffmpeg(t, "-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=3", "-c:v", "libx264", "-crf", "30", "-pix_fmt", "yuv420p", "-movflags", "+faststart", small)
	ffmpeg(t, "-i", small, "-c", "copy", "-metadata", "location=+31.2304+121.4737/", wrapped)
	w.put(t, small)
	if r, _, err := w.all(t, job{Video: true}); err != nil || r.Type != "KEPT" || r.Seconds != 3 || !r.Poster {
		t.Errorf("small: %+v %v", r, err)
	}
	check("small mov", wrapped, job{Video: true}, "h264", "1280x720")

	// 网页里录的，没写有多长，也没有声音
	recorded := in("recorded.webm")
	ffmpeg(t, "-f", "lavfi", "-i", "testsrc2=s=640x360:r=30:d=3", "-c:v", "libvpx", "-deadline", "realtime", "-live", "1", "-f", "webm", recorded)
	check("recorded", recorded, job{Video: true}, "h264", "640x360")

	// 一会儿快一会儿慢
	uneven := in("uneven.mp4")
	ffmpeg(t, "-f", "lavfi", "-i", "testsrc2=s=640x360:r=60:d=4,select='if(lt(t,2),1,not(mod(n,6)))'", "-fps_mode", "vfr", "-c:v", "libx264", "-preset", "ultrafast", "-crf", "5", "-pix_fmt", "yuv420p", uneven)
	if r := check("uneven", uneven, job{Video: true}, "h264", "640x360"); r != nil && r.Seconds != 4 {
		t.Error("uneven:", r.Seconds)
	}

	slowMotion := in("240.mp4")
	ffmpeg(t, "-f", "lavfi", "-i", "testsrc2=s=640x360:r=240:d=1", "-c:v", "libx264", "-preset", "ultrafast", "-crf", "5", "-pix_fmt", "yuv420p", slowMotion)
	check("240 frames", slowMotion, job{Video: true}, "h264", "640x360")
}

// HDR 换成普通颜色以后，不能变暗，也不能发灰
func TestBrightVideosStayBright(t *testing.T) {
	w := bench(t)
	dir := t.TempDir()
	plain, hdr := filepath.Join(dir, "plain.mp4"), filepath.Join(dir, "hdr.mov")
	ffmpeg(t, "-f", "lavfi", "-i", "testsrc2=s=640x360:r=10:d=1,format=yuv420p,eq=contrast=0.8", "-c:v", "libx264", "-qp", "0", "-pix_fmt", "yuv420p", plain)
	ffmpeg(t, "-i", plain, "-vf", "format=gbrp,zscale=tin=bt709:min=gbr:pin=bt709:rin=pc:t=linear:m=gbr:p=bt709:npl=203,format=gbrpf32le,zscale=p=bt2020:t=arib-std-b67:m=bt2020nc:r=tv:npl=203,format=yuv420p10le",
		"-c:v", "libx265", "-x265-params", "log-level=error:colorprim=bt2020:transfer=arib-std-b67:colormatrix=bt2020nc", "-crf", "12", hdr)
	w.put(t, hdr)
	r, made, err := w.all(t, job{Video: true})
	if err != nil || r.Type != "LIGHT" {
		t.Fatalf("%+v %v", r, err)
	}
	brightness := func(path string) float64 {
		said := sh(t, "ffmpeg", "-hide_banner", "-i", path, "-frames:v", "1", "-vf", "signalstats,metadata=print:key=lavfi.signalstats.YAVG", "-f", "null", "-")
		_, after, _ := strings.Cut(said, "YAVG=")
		value, _ := strconv.ParseFloat(strings.Fields(after)[0], 64)
		return value
	}
	if before, after := brightness(plain), brightness(made); after < before-6 || after > before+6 {
		t.Errorf("brightness %v → %v", before, after)
	}
}

func TestBadVideos(t *testing.T) {
	w := bench(t)
	dir := t.TempDir()
	good, long := filepath.Join(dir, "good.mp4"), filepath.Join(dir, "long.mp4")
	ffmpeg(t, "-f", "lavfi", "-i", "testsrc2=s=640x360:r=30:d=10", "-c:v", "libx264", "-preset", "ultrafast", "-crf", "5", "-pix_fmt", "yuv420p", "-movflags", "+faststart", good)
	ffmpeg(t, "-f", "lavfi", "-i", "color=s=64x64:r=1/10:d=11000", "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", long)
	data, _ := os.ReadFile(good)
	noise := make([]byte, 200_000)
	rand.New(rand.NewSource(1)).Read(noise)
	scrambled := append([]byte(nil), data...)
	copy(scrambled[len(scrambled)/3:], noise)
	longData, _ := os.ReadFile(long)
	for _, test := range []struct {
		name string
		data []byte
		want error
	}{
		{"cut off", data[:len(data)/3], errBroken},
		{"only a name", []byte("#EXTM3U\n#EXTINF:1,\nfile:///etc/passwd\n"), errBroken},
		{"noise", append([]byte("\x00\x00\x00\x18ftypisom"), noise...), errBroken},
		{"text in a webm", append([]byte("\x1a\x45\xdf\xa3"), bytes.Repeat([]byte("hello "), 1000)...), errBroken},
		{"three hours and more", longData, errTooLong},
		{"empty", nil, errBroken},
	} {
		os.WriteFile(w.source(), test.data, 0o644)
		start := time.Now()
		if r, _, err := w.all(t, job{Video: true}); !errors.Is(err, test.want) {
			t.Errorf("%s: %+v %v", test.name, r, err)
		}
		if time.Since(start) > 30*time.Second {
			t.Errorf("%s took %v", test.name, time.Since(start))
		}
	}
	// 中间坏了一段的，能放多少算多少，但是不能卡住
	os.WriteFile(w.source(), scrambled, 0o644)
	r, _, err := w.all(t, job{Video: true})
	t.Logf("scrambled: %+v %v", r, err)
}

func TestLimitsAndTurns(t *testing.T) {
	w := bench(t)
	w.turn = &turn{}
	started := time.Now()
	if _, err := w.run(context.Background(), tool{args: []string{"sleep", "20"}, limit: time.Second}); err != errTimeout || time.Since(started) > 5*time.Second {
		t.Error(err, time.Since(started))
	}
	out := filepath.Join(w.work, "big")
	if _, err := w.run(context.Background(), tool{args: []string{"dd", "if=/dev/zero", "of=" + out, "bs=1M", "count=3000"}, limit: time.Minute, out: out, most: 5 * mb}); err != errTooBig {
		t.Error(err)
	}
	os.Remove(out)
	ctx, stop := context.WithCancel(context.Background())
	time.AfterFunc(300*time.Millisecond, stop)
	if _, err := w.run(ctx, tool{args: []string{"sleep", "20"}, limit: time.Minute}); err != errStopped {
		t.Error(err)
	}
	if _, err := w.run(context.Background(), tool{args: []string{"sh", "-c", "kill -9 $$"}, limit: time.Minute}); !errors.Is(err, errKilled) {
		t.Error(err)
	}
	if said, err := w.run(context.Background(), tool{args: []string{"env"}, limit: time.Minute}); err != nil || strings.Contains(said, "REDIS") {
		t.Error(said, err)
	}
	// 停着的时间不算在里面，之后还能接着办完
	w.turn.pause()
	time.AfterFunc(2*time.Second, w.turn.goOn)
	started = time.Now()
	if _, err := w.run(context.Background(), tool{args: []string{"sleep", "0.3"}, limit: 1500 * time.Millisecond}); err != nil || time.Since(started) < 1900*time.Millisecond {
		t.Error(err, time.Since(started))
	}
}
