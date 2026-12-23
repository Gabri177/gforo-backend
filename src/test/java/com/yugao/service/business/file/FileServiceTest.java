package com.yugao.service.business.file;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileServiceTest {

    private static ImageProbe.Image probe(int... bytes) throws IOException {
        byte[] data = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++)
            data[i] = (byte) bytes[i];
        return ImageProbe.probe(new ByteArrayInputStream(data));
    }

    @Test
    void readsJpegSizeAfterOtherSegments() throws IOException {
        // 开头 + 一段 4 字节的附加信息 + 宽 640 高 480 的图像段
        assertEquals(new ImageProbe.Image("image/jpeg", 640, 480),
                probe(0xff, 0xd8, 0xff, 0xe1, 0, 4, 1, 2, 0xff, 0xc0, 0, 17, 8, 0x01, 0xe0, 0x02, 0x80, 3));
    }

    @Test
    void rejectsBrokenOrDisguisedImages() throws IOException {
        assertNull(probe());
        assertNull(probe(0xff, 0xd8, 0xff));
        assertNull(probe(0xff, 0xd8, 0xff, 0xe1, 0, 0));
        assertNull(probe(0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'));
        assertNull(probe('<', 'h', 't', 'm', 'l', '>'));
    }

    @Test
    void cleansFileNames() {
        assertEquals("passwd", FileService.cleanName("../../etc/passwd"));
        assertEquals("a.txt", FileService.cleanName("C:\\Users\\me\\a.txt"));
        assertEquals("exe.pdf", FileService.cleanName("exe\u202e.pdf"));
        assertEquals("file", FileService.cleanName(" \u200b "));
        assertEquals("file", FileService.cleanName(null));
        String cut = FileService.cleanName("😀".repeat(80) + ".zip");
        assertTrue(cut.length() <= 100 && cut.endsWith("😀.zip"), cut);
    }
}
