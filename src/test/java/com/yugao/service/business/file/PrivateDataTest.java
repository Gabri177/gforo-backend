package com.yugao.service.business.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrivateDataTest {

    private static final String PLACE = "+31.2304+121.4737/";

    @TempDir
    Path dir;

    private byte[] cleaned(byte[] data) throws IOException {
        Path file = dir.resolve("file");
        Files.write(file, data);
        PrivateData.remove(file);
        return Files.readAllBytes(file);
    }

    private static byte[] join(Object... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Object part : parts) {
            if (part instanceof byte[] bytes) out.writeBytes(bytes);
            else if (part instanceof Integer value) out.write(value);
            else out.writeBytes(part.toString().getBytes(StandardCharsets.ISO_8859_1));
        }
        return out.toByteArray();
    }

    private static byte[] number(int value) {
        return ByteBuffer.allocate(4).putInt(value).array();
    }

    private static String text(byte[] data) {
        return new String(data, StandardCharsets.ISO_8859_1);
    }

    private static byte[] segment(int marker, byte[] content) {
        return join(0xff, marker, (content.length + 2) >> 8, (content.length + 2) & 0xff, content);
    }

    private static byte[] exif(int turned) {
        return join("Exif\0\0MM\0*", number(8), 0, 2, 0x01, 0x12, 0, 3, number(1), 0, turned, 0, 0, 0x88, 0x25, 0, 4, number(1), number(38), number(0), PLACE);
    }

    @Test
    void photosKeepOnlyTheWayTheyAreTurned() throws IOException {
        byte[] colours = segment(0xe2, join("ICC_PROFILE\0", new byte[20])), picture = join(segment(0xda, new byte[10]), 1, 2, 0xff, 0, 3, 0xff, 0xd0, 4, 0xff, 0xd9);
        byte[] photo = join(0xff, 0xd8, segment(0xe1, exif(6)), segment(0xe1, join("http://ns.adobe.com/xap/1.0/\0", PLACE)), segment(0xfe, join(PLACE)), colours, picture);
        byte[] after = cleaned(join(photo, "a hidden clip " + PLACE));

        assertFalse(text(after).contains(PLACE));
        assertEquals(photo.length, after.length);
        assertArrayEquals(picture, Arrays.copyOfRange(after, after.length - picture.length, after.length));
        assertTrue(text(after).contains("ICC_PROFILE"));
        assertEquals(6, PrivateData.orientation(Arrays.copyOfRange(after, 6, after.length)));
        // 再来一次也还是一样
        assertArrayEquals(after, cleaned(after));
    }

    private static byte[] chunk(String name, byte[] content) {
        CRC32 sum = new CRC32();
        sum.update(join(name, content));
        return join(number(content.length), name, content, number((int) sum.getValue()));
    }

    @Test
    void picturesStayValid() throws IOException {
        byte[] data = chunk("IDAT", new byte[40]);
        byte[] after = cleaned(join("\u0089PNG\r\n\u001a\n", chunk("IHDR", new byte[13]), chunk("tEXt", join(PLACE)), chunk("eXIf", join(PLACE)), data, chunk("IEND", new byte[0]), PLACE));
        assertFalse(text(after).contains(PLACE));
        assertArrayEquals(join("\u0089PNG\r\n\u001a\n", chunk("IHDR", new byte[13]), chunk("gfRe", new byte[PLACE.length()]), chunk("gfRe", new byte[PLACE.length()]), data, chunk("IEND", new byte[0])), after);

        after = cleaned(join("RIFF", 80, 0, 0, 0, "WEBPVP8X", 10, 0, 0, 0, 0x1c, new byte[9], "VP8L", 20, 0, 0, 0, new byte[20], "EXIF", PLACE.length(), 0, 0, 0, PLACE));
        assertFalse(text(after).contains(PLACE));
        assertEquals(0x10, after[20]);
    }

    private static byte[] box(String name, Object... content) {
        byte[] all = join(content);
        return join(number(all.length + 8), name, all);
    }

    private static byte[] track(String kind, int place, int... sizes) {
        byte[] list = new byte[0];
        for (int size : sizes)
            list = join(list, number(size));
        return box("trak", box("tkhd", new byte[20]), box("mdia", box("hdlr", new byte[8], kind, new byte[12]), box("minf", box("stbl",
                box("stsz", new byte[4], number(0), number(sizes.length), list), box("stsc", new byte[4], number(1), number(1), number(sizes.length), number(1)),
                box("stco", new byte[4], number(1), number(place))))));
    }

    @Test
    void videosForgetWhereTheyWereTaken() throws IOException {
        byte[] start = box("ftyp", "qt  ", new byte[8]);
        // 运动相机：第二条轨道不是画面，记着每一秒在哪儿
        byte[] content = box("mdat", "the picture itself", PLACE, PLACE);
        int places = start.length + 8 + 18;
        byte[] film = track("vide", start.length + 8, 18);
        byte[] video = join(start, content, box("moov", box("mvhd", new byte[20]), film, track("meta", places, PLACE.length(), PLACE.length()), box("udta", PLACE), box("meta", PLACE)), box("uuid", PLACE));
        byte[] after = cleaned(video);

        assertEquals(video.length, after.length);
        assertFalse(text(after).contains(PLACE));
        assertTrue(text(after).contains("the picture itself"));
        assertTrue(text(after).contains(text(film)));
    }

    /** 坏的、故意做出来的，都不能出错，也不能没完没了 */
    @Test
    void oddFilesDoNoHarm() throws IOException {
        byte[] head = box("ftyp", "isom", new byte[60]);
        for (byte[] odd : new byte[][]{
                join(head, number(1), "moov", new byte[3]), join(head, number(0), "moov", number(4), "trak"), join(head, number(-1), "moov"),
                join(0xff, 0xd8, 0xff, 0xe1, 0xff, 0xff, new byte[100]), join(0xff, 0xd8, new byte[100]), join(0xff, 0xd8, segment(0xda, new byte[4]), new byte[100]),
                join("\u0089PNG\r\n\u001a\n", number(-5), "tEXt", new byte[100]), join("RIFF", new byte[4], "WEBPEXIF", number(-1), new byte[100]), new byte[100], new byte[3]})
            assertArrayEquals(odd, cleaned(odd));
        // 很多块都指到同一个地方：抹掉的加起来不会比文件还多
        byte[] same = track("meta", 0, new int[2000]);
        cleaned(join(head, box("moov", same)));
    }
}
