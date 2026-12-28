package com.yugao.service.business.file.light;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.domain.file.Compression;
import com.yugao.domain.file.UploadFile;
import com.yugao.domain.system.SystemSetting;
import com.yugao.enums.CompressQualityEnum;
import com.yugao.enums.LightEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.file.UploadFileMapper;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.service.business.file.UploadSettings;
import com.yugao.service.business.file.light.MediaService.Report;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MediaServiceTest {

    private static final String KEY = "abcdefghijklmnopqrst", TOKEN = "newtoken";
    private static final Compression ON = new Compression(true, CompressQualityEnum.BALANCED, 1920), OFF = new Compression(false, CompressQualityEnum.BALANCED, 1920);
    /** 能认出来的最小的 WebP 头，30×20 */
    private static final byte[] WEBP = {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', 'X', 10, 0, 0, 0, 0, 0, 0, 0, 29, 0, 0, 19, 0, 0};

    @TempDir
    Path dir;
    private final UploadFileMapper files = mock(UploadFileMapper.class);
    private final MediaQueue queue = mock(MediaQueue.class);
    private final UploadSettings settings = mock(UploadSettings.class);
    private final SystemSettingMapper values = mock(SystemSettingMapper.class);
    private FileStore store;
    private MediaService media;

    @BeforeEach
    void start() throws IOException {
        store = new FileStore(dir.resolve("uploads"), dir.resolve("media"));
        media = new MediaService(files, store, queue, settings, values, new ObjectMapper());
        Files.createDirectories(dir.resolve("uploads/ab"));
        Files.createDirectories(dir.resolve("media"));
        Files.writeString(store.path(KEY, null), "the first one");
        when(settings.compression()).thenReturn(ON);
        when(files.updateLight(any())).thenReturn(1);
    }

    private UploadFile waiting(boolean image) {
        UploadFile file = new UploadFile();
        file.setId(7L);
        file.setFileKey(KEY);
        file.setImage(image);
        file.setName(image ? "photo.jpg" : "IMG_1.MOV");
        file.setMime(image ? "image/jpeg" : "video/quicktime");
        file.setSize(1000L);
        file.setLight(LightEnum.WAITING);
        file.setPoster(false);
        file.setPlayable(true);
        when(files.selectOne(any())).thenReturn(file);
        return file;
    }

    private static Report report(String type, String token, String note, boolean poster, boolean playable) {
        return new Report(type, KEY, token, note, "video/mp4", 1920, 1080, 12, poster, playable);
    }

    private Path made(String name, byte[] content) throws IOException {
        return Files.write(dir.resolve("media").resolve(name), content);
    }

    @Test
    void onlyPicturesAndVideosAndOnlyWhenTurnedOn() {
        UploadFile file = waiting(false);
        assertEquals(LightEnum.WAITING, media.plan(file));
        file.setMime("audio/mpeg");
        assertEquals(LightEnum.NONE, media.plan(file));
        when(settings.compression()).thenReturn(OFF);
        assertEquals(LightEnum.NONE, media.plan(waiting(true)));
    }

    @Test
    void theLightOneTakesOver() throws IOException {
        UploadFile file = waiting(true);
        made(KEY + "." + TOKEN, WEBP);
        media.done(report("LIGHT", TOKEN, null, false, true));
        assertEquals(LightEnum.SWITCHED, file.getLight());
        assertEquals(TOKEN, file.getVersion());
        assertEquals("photo.webp", file.getName());
        assertEquals("image/webp", file.getMime());
        assertEquals(30, file.getWidth());
        assertEquals(20, file.getHeight());
        assertEquals(WEBP.length, file.getSize());
        assertEquals(1000, file.getFirstSize());
        assertEquals("image/jpeg", file.getFirstMime());
        assertTrue(Files.exists(store.path(KEY, null)), "whoever is looking at it can finish");
        assertTrue(Files.exists(store.path(KEY, TOKEN)));
    }

    @Test
    void aVideoGetsItsStillFirst() throws IOException {
        UploadFile file = waiting(false);
        made(KEY + "." + TOKEN + ".poster", WEBP);
        media.done(report("LOOK", TOKEN, null, true, false));
        assertEquals(LightEnum.WAITING, file.getLight());
        assertTrue(file.getPoster());
        assertFalse(file.getPlayable());
        assertEquals(12, file.getSeconds());
        assertTrue(Files.exists(store.poster(KEY)));

        made(KEY + ".othertok", new byte[10]);
        media.done(report("LIGHT", "othertok", null, false, true));
        assertTrue(file.getPoster(), "still there");
        assertTrue(file.getPlayable());
        assertEquals("IMG_1.mp4", file.getName());
        assertEquals("video/quicktime", file.getFirstMime());
    }

    @Test
    void theSameReportTwiceChangesNothing() throws IOException {
        UploadFile file = waiting(true);
        made(KEY + "." + TOKEN, WEBP);
        media.done(report("LIGHT", TOKEN, null, false, true));
        media.done(report("LIGHT", TOKEN, null, false, true));
        verify(files).updateLight(any());
        assertTrue(Files.exists(store.path(KEY, TOKEN)));
        assertEquals(1000, file.getFirstSize());
    }

    /** 搬好了，还没来得及记，后端就停了：再来一次接着记 */
    @Test
    void stoppedHalfway() throws IOException {
        UploadFile file = waiting(true);
        Files.write(store.path(KEY, TOKEN), WEBP);
        media.done(report("LIGHT", TOKEN, null, false, true));
        assertEquals(LightEnum.SWITCHED, file.getLight());
    }

    @Test
    void deletedWhileItWasBeingMade() throws IOException {
        waiting(true);
        made(KEY + "." + TOKEN, WEBP);
        when(files.updateLight(any())).thenReturn(0);
        when(files.selectCount(any())).thenReturn(0L);
        media.done(report("LIGHT", TOKEN, null, false, true));
        try (var left = Files.list(dir.resolve("uploads/ab"))) {
            assertEquals(0, left.count());
        }

        when(files.selectOne(any())).thenReturn(null);
        Path late = made(KEY + "." + TOKEN, WEBP);
        media.done(report("LIGHT", TOKEN, null, false, true));
        assertFalse(Files.exists(late));
    }

    @Test
    void theOtherSideIsNotTrusted() throws IOException {
        UploadFile file = waiting(true);
        media.done(report("LIGHT", "../../x", null, false, true));
        verify(files, never()).updateLight(any());

        // 指向密钥的链接，不能搬过来发出去
        Path secret = Files.writeString(dir.resolve("secret"), "secret");
        Files.createSymbolicLink(dir.resolve("media").resolve(KEY + "." + TOKEN), secret);
        media.done(report("LIGHT", TOKEN, null, false, true));
        assertNull(file.getVersion());
        assertFalse(Files.exists(store.path(KEY, TOKEN)));
        Files.createLink(dir.resolve("media").resolve(KEY + "." + TOKEN), secret);
        media.done(report("LIGHT", TOKEN, null, false, true));
        assertNull(file.getVersion());
        assertTrue(Files.exists(secret));

        // 说是图片，其实不是
        made(KEY + "." + TOKEN, "<html>".getBytes());
        media.done(report("LIGHT", TOKEN, null, false, true));
        assertEquals(LightEnum.FAILED, file.getLight());
        assertNull(file.getVersion());
        assertFalse(Files.exists(store.path(KEY, TOKEN)));
    }

    @Test
    void failuresSayWhy() throws IOException {
        UploadFile file = waiting(false);
        media.done(new Report("FAILED", KEY, TOKEN, "too-long", null, null, null, null, false, true));
        assertEquals(LightEnum.FAILED, file.getLight());
        assertEquals("too-long", file.getLightNote());
        assertEquals("IMG_1.MOV", file.getName());
        assertNull(file.getVersion());
    }

    @Test
    void theFirstOneGoesOnlyWhenTheLightOneIsThere() throws IOException {
        UploadFile file = waiting(true);
        file.setLight(LightEnum.SWITCHED);
        file.setVersion(TOKEN);
        when(files.selectList(any())).thenReturn(List.of(file));
        media.dropFirst();
        assertTrue(Files.exists(store.path(KEY, null)));

        Files.write(store.path(KEY, TOKEN), WEBP);
        Files.write(store.path(KEY, "leftover"), WEBP);
        Files.write(store.poster(KEY), WEBP);
        media.dropFirst();
        assertFalse(Files.exists(store.path(KEY, null)));
        assertFalse(Files.exists(store.path(KEY, "leftover")));
        assertTrue(Files.exists(store.path(KEY, TOKEN)));
        assertTrue(Files.exists(store.poster(KEY)));
    }

    private void older(String total) {
        SystemSetting row = new SystemSetting();
        row.setSettingValue(total);
        when(values.selectById("media.older")).thenReturn(row);
    }

    @Test
    void olderFilesComeInSmallPortions() {
        when(files.selectWaiting(anyInt())).thenReturn(List.of());
        media.feed();
        verify(files, never()).markOlder(anyInt());

        older("300");
        when(files.markOlder(20)).thenReturn(20);
        media.feed();
        verify(files).markOlder(20);
        verify(values, never()).upsert(anyString(), anyString(), any());

        when(files.countLight(LightEnum.OLDER)).thenReturn(15L);
        media.feed();
        verify(files).markOlder(20);

        when(files.countLight(LightEnum.OLDER)).thenReturn(0L);
        when(files.markOlder(20)).thenReturn(0);
        media.feed();
        verify(values).upsert(eq("media.older"), eq("0"), any());
    }

    @Test
    void turnedOffMeansNobodyWaits() {
        when(settings.compression()).thenReturn(OFF);
        UploadFile file = waiting(true);
        when(files.selectList(any())).thenReturn(List.of(file));
        when(files.putBack(7L)).thenReturn(1);
        media.feed();
        verify(queue).remove(KEY);
        verify(queue, never()).add(any(), any());
        assertEquals(ResultCodeEnum.COMPRESSION_OFF, assertThrows(BusinessException.class, () -> media.startOlder(1L)).getResultCode());
        assertEquals(ResultCodeEnum.COMPRESSION_OFF, assertThrows(BusinessException.class, () -> media.retry(null)).getResultCode());
    }

    @Test
    void tryAgain() {
        UploadFile file = waiting(true);
        file.setLight(LightEnum.FAILED);
        when(files.selectList(any())).thenReturn(List.of(file));
        assertEquals(ResultCodeEnum.NOTHING_TO_RETRY, assertThrows(BusinessException.class, () -> media.retry(KEY)).getResultCode());
        when(files.retry(7L)).thenReturn(1);
        media.retry(KEY);
        verify(queue).add(file, ON);
    }
}
