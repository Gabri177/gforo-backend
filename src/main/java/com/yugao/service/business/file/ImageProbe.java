package com.yugao.service.business.file;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** 看文件内容判断是不是图片，并读出宽高。不看文件名，改了后缀也骗不过去。 */
public final class ImageProbe {

    public record Image(String mime, int width, int height) {
    }

    private ImageProbe() {
    }

    /** @return 不是支持的图片，或者图片头坏了，返回 null */
    public static Image probe(InputStream source) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(source));
        in.mark(64);
        byte[] head = in.readNBytes(30);
        in.reset();
        try {
            Image image = parse(in, head);
            return image == null || image.width <= 0 || image.height <= 0 ? null : image;
        } catch (EOFException | IndexOutOfBoundsException e) {
            return null;
        }
    }

    private static Image parse(DataInputStream in, byte[] head) throws IOException {
        if (startsWith(head, 0, "\u0089PNG\r\n\u001a\n"))
            return new Image("image/png", bigEndian(head, 16), bigEndian(head, 20));
        if (startsWith(head, 0, "GIF87a") || startsWith(head, 0, "GIF89a"))
            return new Image("image/gif", little(head, 6, 2), little(head, 8, 2));
        if (startsWith(head, 0, "RIFF") && startsWith(head, 8, "WEBP"))
            return webp(head);
        if (startsWith(head, 0, "\u00ff\u00d8\u00ff"))
            return jpeg(in);
        return null;
    }

    private static Image webp(byte[] head) {
        if (startsWith(head, 12, "VP8X"))
            return new Image("image/webp", little(head, 24, 3) + 1, little(head, 27, 3) + 1);
        if (startsWith(head, 12, "VP8L")) {
            int bits = little(head, 21, 4);
            return new Image("image/webp", (bits & 0x3fff) + 1, (bits >> 14 & 0x3fff) + 1);
        }
        if (startsWith(head, 12, "VP8 "))
            return new Image("image/webp", little(head, 26, 2) & 0x3fff, little(head, 28, 2) & 0x3fff);
        return null;
    }

    private static Image jpeg(DataInputStream in) throws IOException {
        in.readUnsignedShort();
        boolean onItsSide = false;
        while (true) {
            if (in.readUnsignedByte() != 0xff)
                return null;
            int marker = in.readUnsignedByte();
            while (marker == 0xff)
                marker = in.readUnsignedByte();
            // 0xda 之后是图像数据，到这里还没找到宽高就是坏的
            if (marker == 0xda || marker == 0xd9)
                return null;
            int length = in.readUnsignedShort();
            if (length < 2)
                return null;
            boolean frame = marker >= 0xc0 && marker <= 0xcf && marker != 0xc4 && marker != 0xc8 && marker != 0xcc;
            if (frame) {
                in.readUnsignedByte();
                int height = in.readUnsignedShort(), width = in.readUnsignedShort();
                return onItsSide ? new Image("image/jpeg", height, width) : new Image("image/jpeg", width, height);
            }
            // 手机竖着拍的，存的是横着的，另外记一笔要转多少。浏览器会转正，所以宽高也要按转正以后的
            if (marker == 0xe1) {
                byte[] note = in.readNBytes(length - 2);
                onItsSide |= PrivateData.orientation(note) >= 5;
                continue;
            }
            in.skipNBytes(length - 2L);
        }
    }

    private static boolean startsWith(byte[] data, int offset, String magic) {
        byte[] expected = magic.getBytes(StandardCharsets.ISO_8859_1);
        if (data.length < offset + expected.length)
            return false;
        for (int i = 0; i < expected.length; i++) {
            if (data[offset + i] != expected[i])
                return false;
        }
        return true;
    }

    private static int bigEndian(byte[] data, int offset) {
        return (data[offset] & 0xff) << 24 | (data[offset + 1] & 0xff) << 16 | (data[offset + 2] & 0xff) << 8 | data[offset + 3] & 0xff;
    }

    private static int little(byte[] data, int offset, int bytes) {
        int value = 0;
        for (int i = bytes - 1; i >= 0; i--)
            value = value << 8 | data[offset + i] & 0xff;
        return value;
    }
}
