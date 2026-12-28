package main

import (
	"context"
	"encoding/json"
	"math"
	"os"
	"strconv"
	"strings"
	"time"
)

const (
	maxSeconds   = 3 * 3600
	maxVideoSide = 8192
	// 压好的最长边最多到 2K。压成 4K 要 1 GB 多的内存，容器只有 768 MB，见 docker-compose.yml
	mostSide   = 2560
	posterSide = 960
	maxFPS     = 60
	// 至少小这么多才换，不然白白多压一遍
	worthVideo = 0.85
	mb         = 1 << 20
)

// videoQuality：crf 越小越清楚。kbps 是 1080p、每秒 30 帧时最多给多少，画面小的按比例少给。
type videoQuality struct{ crf, kbps, sound, fps int }

var videoQualities = map[string]videoQuality{
	"SMALL":    {crf: 29, kbps: 3000, sound: 96, fps: 30},
	"BALANCED": {crf: 26, kbps: 5000, sound: 128, fps: 60},
	"CLEAR":    {crf: 23, kbps: 9000, sound: 160, fps: 60},
}

// probed 是 ffprobe 说的，只留用得到的。
type probed struct {
	Streams []struct {
		Type      string `json:"codec_type"`
		Codec     string `json:"codec_name"`
		Width     int    `json:"width"`
		Height    int    `json:"height"`
		Pixels    string `json:"pix_fmt"`
		Transfer  string `json:"color_transfer"`
		Shape     string `json:"sample_aspect_ratio"`
		FPS       string `json:"avg_frame_rate"`
		BitRate   string `json:"bit_rate"`
		Channels  int    `json:"channels"`
		Placement struct {
			Cover int `json:"attached_pic"`
		} `json:"disposition"`
		Side []struct {
			Rotation float64 `json:"rotation"`
		} `json:"side_data_list"`
	} `json:"streams"`
	Format struct {
		Duration string `json:"duration"`
	} `json:"format"`
}

// clip 是一段视频，宽高是看起来的宽高（转正以后）。
type clip struct {
	kind          kind
	codec, pixels string
	width, height int
	fps           float64
	seconds       float64
	hdr           string // 不空就是 HDR，要换成普通的颜色，不然在多数屏幕上发灰
	sound         string // 声音的格式，没有声音是空的
	soundKbps     int
	channels      int
	size          int64
	streams       bool // 目录在前面，能一边下载一边放
	unmeasured    bool // 没写有多长
}

func (c clip) kbps() float64 { return float64(c.size) * 8 / 1000 / c.seconds }

// everywhere 是不是哪儿都能放：H.264、8 位、普通的颜色格式，声音是 AAC 或 MP3。WebM 现在的浏览器也都行。
func (c clip) everywhere() bool {
	if c.unmeasured {
		return false
	}
	if c.kind == matroska {
		return (c.codec == "vp8" || c.codec == "vp9") && c.pixels == "yuv420p" && (c.sound == "" || c.sound == "opus" || c.sound == "vorbis")
	}
	return c.codec == "h264" && (c.pixels == "yuv420p" || c.pixels == "yuvj420p") && (c.sound == "" || c.sound == "aac" || c.sound == "mp3")
}

func understand(p probed, is kind, size int64) (clip, error) {
	c := clip{kind: is, size: size}
	c.seconds, _ = strconv.ParseFloat(p.Format.Duration, 64)
	found := false
	for _, s := range p.Streams {
		switch {
		case s.Type == "video" && !found && s.Placement.Cover == 0:
			found = true
			c.codec, c.pixels, c.width, c.height, c.fps = s.Codec, s.Pixels, s.Width, s.Height, fraction(s.FPS, "/")
			if shape := fraction(s.Shape, ":"); shape > 0.1 && shape < 10 {
				c.width = int(math.Round(float64(c.width) * shape))
			}
			for _, side := range s.Side {
				if turned := math.Abs(math.Mod(side.Rotation, 180)); turned > 45 && turned < 135 {
					c.width, c.height = c.height, c.width
				}
			}
			if s.Transfer == "arib-std-b67" || s.Transfer == "smpte2084" {
				c.hdr = s.Transfer
			}
		case s.Type == "audio" && c.sound == "":
			c.sound, c.channels = s.Codec, s.Channels
			bits, _ := strconv.Atoi(s.BitRate)
			c.soundKbps = bits / 1000
		}
	}
	if !found || c.width <= 0 || c.height <= 0 || math.IsNaN(c.seconds) || c.seconds < 0 {
		return c, errBroken
	}
	if max(c.width, c.height) > maxVideoSide {
		return c, errTooBig
	}
	return c, nil
}

func fraction(text, by string) float64 {
	top, bottom, ok := strings.Cut(text, by)
	a, _ := strconv.ParseFloat(top, 64)
	b, _ := strconv.ParseFloat(bottom, 64)
	if !ok || b == 0 {
		return 0
	}
	return a / b
}

// plan 是打算怎么压。
type plan struct {
	width, height int
	fps           int // 0 是不变
	kbps          int
	quality       videoQuality
	light         bool // 已经很小了，不用再压，最多换个包装
}

// planFor maxSide 是最长的那条边。短的那条边也跟着限制，1920 就是平常说的 1080p，方的视频也不会超过 1080。
func planFor(c clip, name string, maxSide int) plan {
	quality, ok := videoQualities[name]
	if !ok {
		quality = videoQualities["BALANCED"]
	}
	if maxSide < 320 {
		maxSide = 1920
	}
	maxSide = min(maxSide, mostSide)
	long, short := float64(max(c.width, c.height)), float64(min(c.width, c.height))
	scale := math.Min(1, math.Min(float64(maxSide)/long, float64(maxSide)*9/16/short))
	p := plan{quality: quality, width: even(float64(c.width) * scale), height: even(float64(c.height) * scale)}
	fps := c.fps
	if fps > float64(quality.fps)+1 {
		p.fps, fps = quality.fps, float64(quality.fps)
	}
	if fps < 1 {
		fps = 30
	}
	// 画面小一半，要的码率不止少一半；帧数多一倍，也不用多一倍
	p.kbps = max(300, int(float64(quality.kbps)*math.Pow(float64(p.width*p.height)/(1920*1080), 0.75)*math.Pow(fps/30, 0.5)))
	p.light = c.everywhere() && scale == 1 && p.fps == 0 && c.kbps() <= float64(p.kbps)*0.6+float64(quality.sound)
	return p
}

func even(n float64) int { return max(2, int(math.Round(n/2))*2) }

// input 读的时候只许打开这一个文件，也不许 ffmpeg 自己猜格式：有的格式能让它去读别的文件。
func input(source string, is kind) []string {
	format := "mov"
	if is == matroska {
		format = "matroska"
	}
	return []string{"-protocol_whitelist", "file", "-f", format, "-i", "file:" + source}
}

func (w *worker) look(ctx context.Context, source string) (clip, error) {
	is, err := sniff(source)
	if err != nil {
		return clip{}, err
	}
	if is != mov && is != matroska {
		return clip{}, errBroken
	}
	info, err := os.Stat(source)
	if err != nil {
		return clip{}, err
	}
	said, err := w.run(ctx, tool{limit: time.Minute, args: append([]string{"ffprobe", "-v", "error", "-of", "json",
		"-show_entries", "format=duration:stream=codec_type,codec_name,width,height,pix_fmt,color_transfer,sample_aspect_ratio,avg_frame_rate,bit_rate,channels:stream_disposition=attached_pic:stream_side_data=rotation"},
		input(source, is)...)})
	if err != nil {
		return clip{}, err
	}
	var p probed
	if json.Unmarshal([]byte(said), &p) != nil {
		return clip{}, errBroken
	}
	c, err := understand(p, is, info.Size())
	c.streams = is == mov && streamsWell(source)
	if err == nil && c.seconds == 0 {
		c.unmeasured = true
		c.seconds, err = w.measure(ctx, c, source)
	}
	return c, err
}

// measure 在网页里录的视频常常没写有多长，从头读一遍才知道。这样的也没法往后跳，所以都会重新压。
func (w *worker) measure(ctx context.Context, c clip, source string) (seconds float64, err error) {
	args := append([]string{"ffmpeg", "-v", "error", "-nostdin", "-progress", "pipe:1", "-nostats"}, input(source, c.kind)...)
	_, err = w.run(ctx, tool{limit: 5 * time.Minute, args: append(args, "-map", "0:V:0", "-c", "copy", "-f", "null", "-"), line: func(line string) {
		if text, ok := strings.CutPrefix(line, "out_time_us="); ok {
			if done, err := strconv.ParseFloat(text, 64); err == nil {
				seconds = done / 1e6
			}
		}
	}})
	if err == nil && seconds <= 0 {
		err = errBroken
	}
	return seconds, err
}

// colours 把 HDR 换成普通的颜色。平常的亮度（白纸是 203 尼特）一点不变，只把特别亮的地方慢慢收进来，
// 收到 1000 尼特为止，手机拍的就是这么亮。常见的 hable 会让整个画面暗三成，试过，不用。
func colours(c clip, width, height int) string {
	size := strconv.Itoa(width) + ":" + strconv.Itoa(height)
	if c.hdr == "" {
		return "scale=" + size + ":flags=bicubic,setsar=1,format=yuv420p"
	}
	return "zscale=w=" + strconv.Itoa(width) + ":h=" + strconv.Itoa(height) + ":tin=" + c.hdr + ":pin=bt2020:min=bt2020nc:t=linear:npl=203,format=gbrpf32le," +
		"tonemap=mobius:param=0.5:desat=0:peak=4.93,zscale=p=bt709:t=bt709:m=bt709:r=tv,setsar=1,format=yuv420p"
}

// poster 挑一张封面。开头常常是黑的，所以从后面一点点开始，在十几帧里挑最像样的一帧。
func (w *worker) poster(ctx context.Context, c clip, source, out string) error {
	scale := math.Min(1, posterSide/float64(max(c.width, c.height)))
	args := []string{"ffmpeg", "-v", "error", "-nostdin", "-y", "-threads", "1", "-ss", strconv.FormatFloat(math.Min(1, c.seconds/10), 'f', 2, 64)}
	args = append(args, input(source, c.kind)...)
	args = append(args, "-map", "0:V:0", "-frames:v", "1", "-vf", colours(c, even(float64(c.width)*scale), even(float64(c.height)*scale))+",thumbnail=12",
		"-map_metadata", "-1", "-c:v", "libwebp", "-quality", "75", "-f", "webp", out)
	if _, err := w.run(ctx, tool{limit: time.Minute, args: args, out: out, most: 4 * mb}); err != nil {
		return err
	}
	if info, err := os.Stat(out); err != nil || info.Size() == 0 {
		return errBroken
	}
	return nil
}

// rewrap 画面和声音都不动，只换成 mp4 的包装：目录放到前面，别的信息去掉。
func (w *worker) rewrap(ctx context.Context, c clip, source, out string) error {
	return w.write(ctx, c, source, out, c.size+c.size/10+mb, 10*time.Minute, "-c", "copy")
}

func (w *worker) encode(ctx context.Context, c clip, p plan, source, out string) error {
	picture := colours(c, p.width, p.height)
	if p.fps != 0 {
		picture = "fps=" + strconv.Itoa(p.fps) + "," + picture
	}
	fps := p.fps
	if fps == 0 {
		fps = min(maxFPS, max(10, int(math.Round(c.fps))))
	}
	args := []string{"-vf", picture, "-c:v", "libx264", "-preset", "veryfast", "-crf", strconv.Itoa(p.quality.crf),
		"-maxrate", strconv.Itoa(p.kbps) + "k", "-bufsize", strconv.Itoa(p.kbps*2) + "k", "-profile:v", "high",
		// 每 5 秒一个能跳过去的点
		"-g", strconv.Itoa(fps * 5), "-threads", "1", "-filter_threads", "1", "-fps_mode", "vfr"}
	if c.sound == "aac" && c.channels <= 2 && c.soundKbps > 0 && c.soundKbps <= p.quality.sound*5/4 {
		args = append(args, "-c:a", "copy")
	} else {
		args = append(args, "-c:a", "aac", "-ac", "2", "-b:a", strconv.Itoa(p.quality.sound)+"k")
	}
	// 小服务器大约每秒能压半分钟到几秒的画面，给够时间，但不能没完没了
	limit := min(6*time.Hour, 2*time.Minute+time.Duration(c.seconds*30)*time.Second)
	most := int64(float64(p.kbps+p.quality.sound)*1000/8*c.seconds*1.3) + 5*mb
	return w.write(ctx, c, source, out, most, limit, args...)
}

func (w *worker) write(ctx context.Context, c clip, source, out string, most int64, limit time.Duration, how ...string) error {
	args := append([]string{"ffmpeg", "-v", "error", "-nostdin", "-y", "-progress", "pipe:1", "-nostats", "-threads", "1"}, input(source, c.kind)...)
	args = append(args, "-map", "0:V:0", "-map", "0:a:0?", "-map_metadata", "-1", "-map_metadata:s", "-1", "-map_chapters", "-1", "-t", strconv.Itoa(maxSeconds))
	args = append(args, how...)
	args = append(args, "-max_muxing_queue_size", "1024", "-movflags", "+faststart", "-f", "mp4", out)
	_, err := w.run(ctx, tool{limit: limit, args: args, out: out, most: most, line: func(line string) {
		if text, ok := strings.CutPrefix(line, "out_time_us="); ok && c.seconds > 0 {
			if done, err := strconv.ParseFloat(text, 64); err == nil {
				w.percent.Store(int64(min(99, max(0, done/1e4/c.seconds))))
			}
		}
	}})
	if err != nil {
		return err
	}
	return w.check(ctx, c, out)
}

// check 压完再看一眼：能打开，长度对得上，才拿去换原来的。中间断掉的文件会在这里发现。
func (w *worker) check(ctx context.Context, c clip, out string) error {
	made, err := w.look(ctx, out)
	if err != nil {
		return err
	}
	if c.seconds > 0 && math.Abs(made.seconds-c.seconds) > math.Max(1.5, c.seconds*0.02) {
		return errBroken
	}
	return nil
}
