package main

import (
	"context"
	"math"
	"os"
	"strconv"
	"strings"
	"time"
)

const (
	shortSide = 1600       // 和浏览器里 lib/upload.ts 缩小时用的一样
	maxArea   = 16_000_000 // 同上
	// 无损 WebP 每一百万像素要用 27 MB 内存，再大的就用有损的高质量
	maxSharpArea = 12_000_000
	// 省不到一成，就不值得换
	worthPicture = 0.9
)

// pictureQuality：photo 是照片的，text 是截图和画实在太大、只好用有损时的，
// rather 是无损的比有损的大过这么多倍，才用有损的，
// light 是有损的 WebP 平均每个像素不到这么多字节，就当作已经压过了，不再压第二遍。
// 浏览器缩小过的照片故意存得很清楚，每个像素 0.25 个字节上下，见网站的 lib/upload.ts，那些要再压。
type pictureQuality struct {
	photo, text   int
	rather, light float64
}

var pictureQualities = map[string]pictureQuality{
	"SMALL":    {photo: 70, text: 85, rather: 1.5, light: 0.1},
	"BALANCED": {photo: 80, text: 90, rather: 2, light: 0.16},
	"CLEAR":    {photo: 88, text: 95, rather: 4, light: 0.25},
}

// fit 缩小以后的宽高。按短边算，长截图才不会缩得看不清字。
func fit(width, height int) (int, int, bool) {
	short, area := float64(min(width, height)), float64(width)*float64(height)
	scale := math.Min(1, math.Min(shortSide/short, math.Sqrt(maxArea/area)))
	if scale == 1 {
		return width, height, false
	}
	return max(1, int(math.Round(float64(width)*scale))), max(1, int(math.Round(float64(height)*scale))), true
}

// picture 把图片变成 WebP，写到 out。返回空的 note 就是写好了，不然是原来的就很好。
func (w *worker) picture(ctx context.Context, j *job, source, out string) (*report, error) {
	is, err := sniff(source)
	if err != nil {
		return nil, err
	}
	if j.Width <= 0 || j.Height <= 0 {
		return nil, errBroken
	}
	info, err := os.Stat(source)
	if err != nil {
		return nil, err
	}
	quality, ok := pictureQualities[j.Quality]
	if !ok {
		quality = pictureQualities["BALANCED"]
	}
	width, height, smaller := fit(j.Width, j.Height)
	size := info.Size()

	switch is {
	case moving:
		return kept("moving"), nil
	case jpeg:
		err = w.thumbnail(ctx, source, out, width, height, "Q="+strconv.Itoa(quality.photo))
	case webpLossy:
		if !smaller && float64(size) < quality.light*float64(j.Width)*float64(j.Height) {
			return kept("light"), nil
		}
		err = w.thumbnail(ctx, source, out, width, height, "Q="+strconv.Itoa(quality.photo))
	case webpSharp, png:
		if is == webpSharp && !smaller {
			return kept("light"), nil
		}
		err = w.drawing(ctx, source, out, width, height, quality)
	case gif:
		err = w.gif(ctx, source, out)
	default:
		return nil, errBroken
	}
	if err != nil {
		return nil, err
	}
	made, err := os.Stat(out)
	if err != nil {
		return nil, err
	}
	if made.Size() == 0 || float64(made.Size()) > float64(size)*worthPicture {
		return kept("light"), nil
	}
	return &report{Type: "LIGHT", Mime: "image/webp", Playable: true}, nil
}

func kept(note string) *report { return &report{Type: "KEPT", Note: note, Playable: true} }

// thumbnail 摆正、缩小、换成网页用的颜色（苹果手机拍的颜色更多），其他信息全部去掉。
func (w *worker) thumbnail(ctx context.Context, source, out string, width, height int, options string) error {
	_, err := w.run(ctx, tool{limit: 2 * time.Minute, args: []string{"vips", "thumbnail", source, out + "[" + options + ",effort=4,keep=none]", strconv.Itoa(width),
		"--height", strconv.Itoa(height), "--size", "down", "--output-profile", "srgb"}})
	return err
}

// drawing 截图和画：无损的字最清楚，通常也比 PNG 小很多。里面有照片时无损的会很大，那就用质量很高的有损。
func (w *worker) drawing(ctx context.Context, source, out string, width, height int, quality pictureQuality) error {
	lossy := "Q=" + strconv.Itoa(quality.text) + ",smart_subsample=true"
	if width*height > maxSharpArea {
		return w.thumbnail(ctx, source, out, width, height, lossy)
	}
	if err := w.thumbnail(ctx, source, out, width, height, "lossless=true"); err != nil {
		return err
	}
	return w.smaller(out, quality.rather, func(other string) error {
		return w.thumbnail(ctx, source, other, width, height, lossy)
	})
}

// gif 照样会动。一帧一帧自己挑有损还是无损，再和全部无损的比，留小的。
func (w *worker) gif(ctx context.Context, source, out string) error {
	convert := func(to string, options ...string) error {
		args := append([]string{"gif2webp", "-quiet", "-metadata", "none"}, options...)
		_, err := w.run(ctx, tool{limit: 10 * time.Minute, args: append(args, source, "-o", to)})
		return err
	}
	if err := convert(out); err != nil {
		return err
	}
	return w.smaller(out, 1, func(other string) error { return convert(other, "-mixed", "-q", "75", "-m", "4") })
}

// smaller 再做一份，out 比它的 times 倍还大，就换成它。
func (w *worker) smaller(out string, times float64, make func(string) error) error {
	other := strings.TrimSuffix(out, ".webp") + ".2.webp" // vips 按后缀决定存成什么
	defer os.Remove(other)
	if err := make(other); err != nil {
		return err
	}
	first, err := os.Stat(out)
	if err != nil {
		return err
	}
	second, err := os.Stat(other)
	if err != nil {
		return err
	}
	if float64(first.Size()) > float64(second.Size())*times {
		return os.Rename(other, out)
	}
	return nil
}
