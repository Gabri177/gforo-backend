package main

import (
	"bufio"
	"encoding/json"
	"strings"
	"testing"
)

func TestKindIsReadFromTheContent(t *testing.T) {
	webp := func(chunk string, flags byte, then string) string {
		return "RIFF\x00\x00\x00\x00WEBP" + chunk + "\x0a\x00\x00\x00" + string(flags) + "\x00\x00\x00\x00\x00\x00\x00\x00\x00" + then
	}
	for name, test := range map[string]struct {
		head string
		want kind
	}{
		"jpeg":        {"\xff\xd8\xff\xe1", jpeg},
		"png":         {"\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR0123456789abcCRC1\x00\x00\x00\x01IDAT", png},
		"moving png":  {"\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR0123456789abcCRC1\x00\x00\x00\x08acTL", moving},
		"gif":         {"GIF89a", gif},
		"webp":        {webp("VP8 ", 0, ""), webpLossy},
		"sharp webp":  {webp("VP8L", 0, ""), webpSharp},
		"alpha webp":  {webp("VP8X", 0x10, "VP8L\x01\x00\x00\x00"), webpSharp},
		"moving webp": {webp("VP8X", 0x02, ""), moving},
		"mp4":         {"\x00\x00\x00\x18ftypisom", mov},
		"webm":        {"\x1a\x45\xdf\xa3", matroska},
		"text":        {"#EXTM3U\nfile:///etc/passwd", unknown},
		"svg":         {"<svg xmlns=", unknown},
		"empty":       {"", unknown},
		"cut off":     {"RIFF\x00\x00\x00\x00WEBPVP8X", moving},
	} {
		if got := kindOf([]byte(test.head)); got != test.want {
			t.Errorf("%s: %q, want %q", name, got, test.want)
		}
	}
}

func TestLongScreenshotsKeepTheirWidth(t *testing.T) {
	for _, test := range [][4]int{{4000, 3000, 2133, 1600}, {1080, 9600, 1080, 9600}, {1600, 1200, 1600, 1200}, {1600, 16000, 1265, 12649}, {8000, 100, 8000, 100}} {
		if w, h, _ := fit(test[0], test[1]); w != test[2] || h != test[3] {
			t.Errorf("%v: %d×%d", test, w, h)
		}
	}
}

func phone() clip {
	return clip{kind: mov, codec: "h264", pixels: "yuv420p", width: 1920, height: 1080, fps: 30, seconds: 10, sound: "aac", soundKbps: 128, channels: 2, size: 20 * mb, streams: true}
}

func TestPlan(t *testing.T) {
	with := func(change func(*clip), quality string, side int) plan {
		c := phone()
		change(&c)
		return planFor(c, quality, side)
	}
	size := func(p plan, w, h int) {
		t.Helper()
		if p.width != w || p.height != h {
			t.Errorf("%d×%d, want %d×%d", p.width, p.height, w, h)
		}
	}
	size(with(func(c *clip) {}, "BALANCED", 1920), 1920, 1080)
	size(with(func(c *clip) { c.width, c.height = 3840, 2160 }, "BALANCED", 1920), 1920, 1080)
	size(with(func(c *clip) { c.width, c.height = 2160, 3840 }, "BALANCED", 1920), 1080, 1920)
	size(with(func(c *clip) { c.width, c.height = 2160, 2160 }, "BALANCED", 1920), 1080, 1080)
	size(with(func(c *clip) { c.width, c.height = 641, 361 }, "BALANCED", 1920), 642, 362)
	size(with(func(c *clip) {}, "BALANCED", 1280), 1280, 720)
	size(with(func(c *clip) {}, "who knows", 0), 1920, 1080)
	size(with(func(c *clip) { c.width, c.height = 3840, 2160 }, "CLEAR", 7680), 2560, 1440)

	if p := with(func(c *clip) { c.fps = 60 }, "BALANCED", 1920); p.fps != 0 {
		t.Error("60 frames a second are fine")
	}
	if p := with(func(c *clip) { c.fps = 240 }, "BALANCED", 1920); p.fps != 60 {
		t.Error("slow motion clips come down to 60")
	}
	if p := with(func(c *clip) { c.fps = 60 }, "SMALL", 1920); p.fps != 30 {
		t.Error("the smallest setting uses 30")
	}
	if with(func(c *clip) {}, "BALANCED", 1920).light {
		t.Error("16 Mbps are not light")
	}
	if !with(func(c *clip) { c.size = 2 * mb }, "BALANCED", 1920).light {
		t.Error("1.7 Mbps are light")
	}
	for name, change := range map[string]func(*clip){
		"hevc":        func(c *clip) { c.codec = "hevc" },
		"10 bit":      func(c *clip) { c.pixels = "yuv420p10le" },
		"pcm":         func(c *clip) { c.sound = "pcm_s16le" },
		"no duration": func(c *clip) { c.unmeasured = true },
	} {
		if with(func(c *clip) { c.size = mb; change(c) }, "BALANCED", 1920).light {
			t.Errorf("%s does not play everywhere, so it is never left alone", name)
		}
	}
}

func TestWhatFFprobeSays(t *testing.T) {
	var p probed
	err := json.Unmarshal([]byte(`{"streams": [
		{"codec_type": "video", "codec_name": "mjpeg", "width": 300, "height": 300, "disposition": {"attached_pic": 1}},
		{"codec_type": "video", "codec_name": "hevc", "width": 1920, "height": 1080, "sample_aspect_ratio": "1:1", "avg_frame_rate": "30000/1001", "side_data_list": [{}, {"rotation": -90}]},
		{"codec_type": "audio", "codec_name": "aac", "channels": 2}
	], "format": {"duration": "12.5"}}`), &p)
	if err != nil {
		t.Fatal(err)
	}
	c, err := understand(p, mov, 100)
	if err != nil || c.codec != "hevc" || c.width != 1080 || c.height != 1920 || c.seconds != 12.5 || c.sound != "aac" {
		t.Errorf("%+v %v", c, err)
	}
	p.Streams[1].Width = 20000
	if _, err := understand(p, mov, 100); err != errTooBig {
		t.Error(err)
	}
	if _, err := understand(probed{}, mov, 100); err != errBroken {
		t.Error(err)
	}
}

func TestRedisReplies(t *testing.T) {
	read := func(text string) (any, error) { return readReply(bufio.NewReader(strings.NewReader(text))) }
	if reply, _ := read("*3\r\n$2\r\nok\r\n:7\r\n$-1\r\n"); len(reply.([]any)) != 3 || reply.([]any)[0] != "ok" || reply.([]any)[1] != int64(7) || reply.([]any)[2] != nil {
		t.Error(reply)
	}
	if _, err := read("-NOPERM no\r\n"); err != redisError("NOPERM no") {
		t.Error(err)
	}
	for _, bad := range []string{"", "x\r\n", "$99999999999\r\n", "$5\r\nab", ":seven\r\n"} {
		if _, err := read(bad); err == nil {
			t.Errorf("%q should not be understood", bad)
		}
	}
}
