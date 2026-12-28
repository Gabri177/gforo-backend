package com.yugao.service.business.file;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Set;
import java.util.zip.CRC32;

/**
 * 去掉照片和视频里记着的拍摄地点、手机型号这些，存下来的那一刻就去掉，不等压缩。
 * 直接在文件里把那几段抹成 0，画面一点不动，也不用把文件读进内存，1 GB 的视频也很快。
 * 照片该转几度要留着，不然会横过来。
 */
final class PrivateData {

    private static final int BUFFER = 64 * 1024;
    /** 视频的目录里，这几种盒子放的都是说明，不影响播放 */
    private static final Set<String> NOTES = Set.of("udta", "meta", "uuid");
    /** 有人故意做出几千万个小段来拖住服务器，看这么多就不看了。正常的文件离这个数很远 */
    private static final int MOST = 100_000, MOST_SAMPLES = 2_000_000;

    private final RandomAccessFile file;
    private int left = MOST;

    private PrivateData(RandomAccessFile file) {
        this.file = file;
    }

    private boolean more() {
        return left-- > 0;
    }

    /** 看不懂的文件就不动它。 */
    static void remove(Path path) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "rw")) {
            byte[] head = new byte[12];
            if (file.length() < 64)
                return;
            file.readFully(head);
            String text = new String(head, StandardCharsets.ISO_8859_1);
            PrivateData it = new PrivateData(file);
            if (text.startsWith("\u00ff\u00d8\u00ff"))
                it.jpeg();
            else if (text.startsWith("\u0089PNG\r\n\u001a\n"))
                it.png();
            else if (text.startsWith("RIFF") && text.startsWith("WEBP", 8))
                it.webp();
            else if (Set.of("ftyp", "moov", "mdat", "wide", "free", "skip").contains(text.substring(4, 8)))
                it.boxes(0, file.length(), "");
        } catch (EOFException e) {
            // 说有那么长，其实没有：坏的文件
        }
    }

    private void jpeg() throws IOException {
        long at = 2;
        while (at + 4 <= file.length() && more()) {
            file.seek(at);
            if (file.readUnsignedByte() != 0xff)
                return;
            int marker = file.readUnsignedByte();
            if (marker == 0xff) { // 垫着的
                at++;
                continue;
            }
            if (marker == 0xda) {
                cutAfterJpeg(at);
                return;
            }
            int length = file.readUnsignedShort() - 2;
            long start = at + 4;
            if (length < 0 || start + length > file.length())
                return;
            // 留下：JFIF、颜色（ICC、Adobe）。别的附加信息和写在照片里的话都抹掉
            boolean note = marker >= 0xe0 && marker <= 0xef || marker == 0xfe;
            if (note) {
                byte[] data = new byte[length];
                file.readFully(data);
                String name = new String(data, 0, Math.min(16, length), StandardCharsets.ISO_8859_1);
                if (marker != 0xe0 && marker != 0xee && !(marker == 0xe2 && name.startsWith("ICC_PROFILE"))) {
                    int turned = marker == 0xe1 ? orientation(data) : 1;
                    zero(start, length);
                    if (turned > 1 && length >= 32) {
                        file.seek(start);
                        file.write(onlyOrientation(turned));
                    }
                }
            }
            at = start + length;
        }
    }

    /** 有的手机在照片后面还藏了一小段视频，里面也有地点。照片结束以后的都不要。 */
    private void cutAfterJpeg(long from) throws IOException {
        file.seek(from);
        DataInputStream in = new DataInputStream(new BufferedInputStream(Channels.newInputStream(file.getChannel()), BUFFER));
        long at = from;
        boolean marker = false;
        for (int b; (b = in.read()) >= 0; ) {
            at++;
            if (!marker) {
                marker = b == 0xff;
                continue;
            }
            if (b == 0xff)
                continue;
            marker = false;
            if (b == 0xd9) {
                if (at < file.length())
                    file.setLength(at);
                return;
            }
            // 一段一段地存的照片，中间还有别的段，按长度跳过去
            if (b == 0xc4 || b == 0xda || b == 0xdb || b == 0xdd || b == 0xfe || b >= 0xe0 && b <= 0xef) {
                int length = in.read() << 8 | in.read();
                if (length < 2)
                    return;
                in.skipNBytes(length - 2L);
                at += length;
            }
        }
    }

    /** 照片要转几度才是正的，1 到 8，看不懂就是 1。data 是 Exif 那一段。 */
    static int orientation(byte[] data) {
        if (data.length < 14 || !new String(data, 0, 6, StandardCharsets.ISO_8859_1).equals("Exif\0\0"))
            return 1;
        boolean little = data[6] == 'I';
        long first = number(data, 10, 4, little);
        if (first + 8 > data.length)
            return 1;
        int at = (int) first + 6, count = (int) number(data, at, 2, little);
        for (int i = 0; i < count && at + 14 <= data.length; i++, at += 12)
            if (number(data, at + 2, 2, little) == 0x0112) {
                int turned = (int) number(data, at + 10, 2, little);
                return turned >= 1 && turned <= 8 ? turned : 1;
            }
        return 1;
    }

    private static long number(byte[] data, int at, int bytes, boolean little) {
        long value = 0;
        for (int i = 0; i < bytes; i++)
            value = value << 8 | data[little ? at + bytes - 1 - i : at + i] & 0xff;
        return value;
    }

    private static byte[] onlyOrientation(int turned) {
        return new byte[]{'E', 'x', 'i', 'f', 0, 0, 'I', 'I', 42, 0, 8, 0, 0, 0, 1, 0, 0x12, 0x01, 3, 0, 1, 0, 0, 0, (byte) turned, 0, 0, 0, 0, 0, 0, 0};
    }

    private void png() throws IOException {
        for (long at = 8; at + 12 <= file.length() && more(); ) {
            file.seek(at);
            long length = file.readInt();
            byte[] type = new byte[4];
            file.readFully(type);
            String name = new String(type, StandardCharsets.ISO_8859_1);
            if (length < 0 || at + 12 + length > file.length())
                return;
            if (Set.of("eXIf", "tEXt", "zTXt", "iTXt", "tIME").contains(name)) {
                // 换成一个谁都不认识、看图时会跳过的段，校验码也要对上
                byte[] empty = "gfRe".getBytes(StandardCharsets.ISO_8859_1);
                file.seek(at + 4);
                file.write(empty);
                zero(at + 8, length);
                CRC32 sum = new CRC32();
                sum.update(empty);
                byte[] zeros = new byte[(int) Math.min(BUFFER, Math.max(1, length))];
                for (long left = length; left > 0; left -= zeros.length)
                    sum.update(zeros, 0, (int) Math.min(left, zeros.length));
                file.seek(at + 8 + length);
                file.writeInt((int) sum.getValue());
            }
            at += 12 + length;
            if (name.equals("IEND")) {
                if (at < file.length())
                    file.setLength(at);
                return;
            }
        }
    }

    private void webp() throws IOException {
        for (long at = 12; at + 8 <= file.length() && more(); ) {
            file.seek(at);
            byte[] head = new byte[8];
            file.readFully(head);
            String name = new String(head, 0, 4, StandardCharsets.ISO_8859_1);
            long length = number(head, 4, 4, true);
            if (at + 8 + length > file.length())
                return;
            if (name.equals("VP8X") && length >= 1) {
                int flags = file.readUnsignedByte();
                file.seek(at + 8);
                file.write(flags & ~0x0c); // 不再说后面有 Exif 和 XMP
            }
            if (name.equals("EXIF") || name.equals("XMP ")) {
                file.seek(at);
                file.write("gfRe".getBytes(StandardCharsets.ISO_8859_1));
                zero(at + 8, length);
            }
            at += 8 + length + (length & 1);
        }
    }

    /** mp4 和 mov 是一个套一个的盒子。写说明的盒子改名叫 free（空着的），里面抹掉。 */
    private void boxes(long from, long to, String inside) throws IOException {
        for (long at = from; at + 8 <= to && more(); ) {
            file.seek(at);
            long size = file.readInt() & 0xffffffffL;
            byte[] type = new byte[4];
            file.readFully(type);
            String name = new String(type, StandardCharsets.ISO_8859_1);
            int head = 8;
            if (size == 1) {
                size = file.readLong();
                head = 16;
            } else if (size == 0) {
                size = to - at;
            }
            if (size < head || at + size > to)
                return;
            if (NOTES.contains(name)) {
                free(at, head, size);
            } else if (name.equals("moov")) {
                boxes(at + head, at + size, name);
            } else if (name.equals("trak") && inside.equals("moov")) {
                if (isNotes(at + head, at + size)) {
                    eraseSamples(at + head, at + size);
                    free(at, head, size);
                } else {
                    boxes(at + head, at + size, name);
                }
            }
            at += size;
        }
    }

    private void free(long at, int head, long size) throws IOException {
        file.seek(at + 4);
        file.write("free".getBytes(StandardCharsets.ISO_8859_1));
        zero(at + head, size - head);
    }

    /** 运动相机和无人机把每一秒在哪儿单独记成一条轨道，不是画面也不是声音。 */
    private boolean isNotes(long from, long to) throws IOException {
        long[] handler = find(from, to, "mdia", "hdlr");
        if (handler == null || handler[1] - handler[0] < 12)
            return false;
        file.seek(handler[0] + 8);
        byte[] kind = new byte[4];
        file.readFully(kind);
        return !Set.of("vide", "soun").contains(new String(kind, StandardCharsets.ISO_8859_1));
    }

    /** 轨道没了，内容还在文件里，也要抹掉。每一块从哪儿开始、有多长，照着目录算。 */
    private void eraseSamples(long from, long to) throws IOException {
        String[] table = {"mdia", "minf", "stbl", null};
        long[][] found = new long[4][];
        String[] names = {"stsz", "stsc", "stco", "co64"};
        for (int i = 0; i < names.length; i++) {
            table[3] = names[i];
            found[i] = find(from, to, table);
        }
        long[] sizes = found[0], groups = found[1], places = found[2] != null ? found[2] : found[3];
        if (sizes == null || groups == null || places == null)
            return;
        int wide = found[2] != null ? 4 : 8;
        long same = unsigned(sizes[0] + 4), samples = unsigned(sizes[0] + 8);
        long groupCount = unsigned(groups[0] + 4), chunks = unsigned(places[0] + 4);
        if (same == 0 && sizes[0] + 12 + samples * 4 > sizes[1] || groups[0] + 8 + groupCount * 12 > groups[1] || places[0] + 8 + chunks * wide > places[1])
            return;
        if (samples > MOST_SAMPLES || chunks > MOST_SAMPLES)
            return;
        long sample = 0, group = 0, each = 0, erased = 0;
        for (long chunk = 0; chunk < chunks && sample < samples; chunk++) {
            if (group < groupCount && unsigned(groups[0] + 8 + group * 12) == chunk + 1) {
                each = unsigned(groups[0] + 12 + group * 12);
                group++;
            }
            long last = Math.min(samples, sample + each), length = same * (last - sample);
            for (; sample < last; sample++)
                length += same != 0 ? 0 : unsigned(sizes[0] + 12 + sample * 4);
            file.seek(places[0] + 8 + chunk * wide);
            long place = wide == 4 ? file.readInt() & 0xffffffffL : file.readLong();
            // 加起来比整个文件还多，就是有人把很多块指到同一个地方
            if (place < 0 || length < 0 || place + length > file.length() || (erased += length) > file.length())
                return;
            zero(place, length);
        }
    }

    private long unsigned(long at) throws IOException {
        file.seek(at);
        return file.readInt() & 0xffffffffL;
    }

    /** 一层一层找进去，回答里面的内容从哪儿到哪儿 */
    private long[] find(long from, long to, String... path) throws IOException {
        for (String wanted : path) {
            boolean here = false;
            for (long at = from; at + 8 <= to && more(); ) {
                long size = unsigned(at);
                byte[] type = new byte[4];
                file.readFully(type);
                if (size < 8 || at + size > to)
                    return null;
                if (wanted.equals(new String(type, StandardCharsets.ISO_8859_1))) {
                    from = at + 8;
                    to = at + size;
                    here = true;
                    break;
                }
                at += size;
            }
            if (!here)
                return null;
        }
        return new long[]{from, to};
    }

    private void zero(long at, long length) throws IOException {
        byte[] zeros = new byte[(int) Math.min(BUFFER, Math.max(0, length))];
        file.seek(at);
        for (long left = length; left > 0; left -= zeros.length)
            file.write(zeros, 0, (int) Math.min(left, zeros.length));
    }
}
