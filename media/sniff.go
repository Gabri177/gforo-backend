package main

import (
	"encoding/binary"
	"io"
	"os"
)

// kind 是看内容认出来的种类，不看名字。认不出来的不交给任何程序去读。
type kind string

const (
	jpeg       kind = "jpeg"
	png        kind = "png"
	gif        kind = "gif"
	webpLossy  kind = "webp-lossy"
	webpSharp  kind = "webp-lossless"
	moving     kind = "moving" // 会动的 WebP 和 PNG，已经很轻，或者转了会不动，都不碰
	mov        kind = "mov"    // mp4、mov 是一家的
	matroska   kind = "matroska"
	unknown    kind = ""
	maxScanned      = 4096
)

func sniff(path string) (kind, error) {
	file, err := os.Open(path)
	if err != nil {
		return unknown, err
	}
	defer file.Close()
	head := make([]byte, maxScanned)
	n, err := io.ReadFull(file, head)
	if err != nil && err != io.ErrUnexpectedEOF && err != io.EOF {
		return unknown, err
	}
	return kindOf(head[:n]), nil
}

func kindOf(head []byte) kind {
	at := func(offset int, text string) bool {
		return len(head) >= offset+len(text) && string(head[offset:offset+len(text)]) == text
	}
	switch {
	case at(0, "\xff\xd8\xff"):
		return jpeg
	case at(0, "\x89PNG\r\n\x1a\n"):
		if animatedPNG(head) {
			return moving
		}
		return png
	case at(0, "GIF87a"), at(0, "GIF89a"):
		return gif
	case at(0, "RIFF") && at(8, "WEBPVP8 "):
		return webpLossy
	case at(0, "RIFF") && at(8, "WEBPVP8L"):
		return webpSharp
	case at(0, "RIFF") && at(8, "WEBPVP8X"):
		return extendedWebP(head)
	case at(0, "\x1a\x45\xdf\xa3"):
		return matroska
	case at(4, "ftyp"), at(4, "moov"), at(4, "mdat"), at(4, "wide"), at(4, "free"), at(4, "skip"):
		return mov
	}
	return unknown
}

// animatedPNG 会动的 PNG 在图像数据前面有一段 acTL。
func animatedPNG(head []byte) bool {
	for at := 8; at+8 <= len(head); {
		size, name := int(binary.BigEndian.Uint32(head[at:])), string(head[at+4:at+8])
		if name == "acTL" {
			return true
		}
		if name == "IDAT" || size < 0 || size > maxScanned {
			return false
		}
		at += size + 12
	}
	return false
}

func extendedWebP(head []byte) kind {
	if len(head) < 21 || head[20]&0x02 != 0 {
		return moving
	}
	for at := 12; at+8 <= len(head); {
		switch string(head[at : at+4]) {
		case "VP8 ":
			return webpLossy
		case "VP8L":
			return webpSharp
		}
		size := int(binary.LittleEndian.Uint32(head[at+4:]))
		if size < 0 || size > maxScanned {
			break
		}
		at += 8 + size + size&1
	}
	return webpLossy
}

// streamsWell 看是不是 mp4（不是苹果的 mov），目录在不在内容前面。在前面才能一边下载一边放。
func streamsWell(path string) bool {
	file, err := os.Open(path)
	if err != nil {
		return false
	}
	defer file.Close()
	var at int64
	head := make([]byte, 16)
	for i := 0; i < 64; i++ {
		if _, err := file.ReadAt(head, at); err != nil {
			return false
		}
		size := int64(binary.BigEndian.Uint32(head))
		switch string(head[4:8]) {
		case "ftyp":
			if string(head[8:12]) == "qt  " {
				return false
			}
		case "moov":
			return true
		case "mdat":
			return false
		}
		if size == 1 {
			size = int64(binary.BigEndian.Uint64(head[8:]))
		}
		if size < 8 {
			return false
		}
		at += size
	}
	return false
}
