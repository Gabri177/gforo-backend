package com.yugao.service.business.file;

import com.yugao.domain.file.UploadFile;
import com.yugao.enums.LightEnum;
import com.yugao.service.business.file.FileServing.Answer;
import com.yugao.service.business.file.light.FileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileServingTest {

    private static final String KEY = "abcdefghijklmnopqrst", OLD_TAG = "\"" + KEY + "-0\"", NEW_TAG = "\"" + KEY + "-newtoken\"";

    @TempDir
    Path dir;
    private FileStore store;
    private FileServing serving;

    @BeforeEach
    void files() throws IOException {
        store = new FileStore(dir.resolve("uploads"), dir.resolve("media"));
        serving = new FileServing(store);
        Files.createDirectories(dir.resolve("uploads/ab"));
        Files.createDirectories(dir.resolve("media"));
        Files.writeString(store.path(KEY, null), "the first one");
        Files.writeString(store.path(KEY, "newtoken"), "light");
    }

    private static UploadFile file(String mime, LightEnum light) {
        UploadFile file = new UploadFile();
        file.setFileKey(KEY);
        file.setImage(mime.startsWith("image/"));
        file.setMime(mime);
        file.setLight(light);
        file.setPoster(false);
        if (light == LightEnum.SWITCHED || light == LightEnum.LIGHT) {
            file.setVersion("newtoken");
            file.setFirstMime(mime);
            file.setMime(file.getImage() ? "image/webp" : "video/mp4");
        }
        return file;
    }

    private void check(Answer answer, String tag, String mime, boolean fixed, boolean whole) {
        assertNull(answer.redirect());
        assertEquals(tag, answer.tag());
        assertEquals(mime, answer.mime());
        assertEquals(tag.equals(OLD_TAG) ? store.path(KEY, null) : store.path(KEY, "newtoken"), answer.path());
        assertEquals(fixed, answer.fixed(), "fixed");
        assertEquals(whole, answer.whole(), "whole");
    }

    @Test
    void filesThatNeverChangeAreKeptForGood() {
        check(serving.answer(file("application/pdf", LightEnum.NONE), null, null), OLD_TAG, "application/pdf", true, false);
        check(serving.answer(file("video/mp4", LightEnum.KEPT), null, null), OLD_TAG, "video/mp4", true, false);
        check(serving.answer(file("image/jpeg", LightEnum.FAILED), null, null), OLD_TAG, "image/jpeg", true, false);
    }

    @Test
    void picturesAreAskedAgainUntilTheyAreLight() {
        check(serving.answer(file("image/jpeg", LightEnum.WAITING), null, null), OLD_TAG, "image/jpeg", false, false);
        check(serving.answer(file("image/jpeg", LightEnum.SWITCHED), null, null), NEW_TAG, "image/webp", true, false);
    }

    @Test
    void videosAreSentToTheOneTheyWillStayWith() {
        assertEquals("0", serving.answer(file("video/quicktime", LightEnum.WAITING), null, null).redirect());
        assertEquals("newtoken", serving.answer(file("video/quicktime", LightEnum.SWITCHED), null, null).redirect());
        assertNull(serving.answer(file("video/quicktime", LightEnum.LIGHT), null, null).redirect());
        check(serving.answer(file("video/quicktime", LightEnum.WAITING), "0", null), OLD_TAG, "video/quicktime", true, false);
    }

    @Test
    void whoeverIsWatchingGetsTheRestOfTheSameFile() throws IOException {
        UploadFile switched = file("video/quicktime", LightEnum.SWITCHED);
        check(serving.answer(switched, "0", null), OLD_TAG, "video/quicktime", true, false);
        check(serving.answer(switched, "0", OLD_TAG), OLD_TAG, "video/quicktime", true, false);
        check(serving.answer(switched, "newtoken", null), NEW_TAG, "video/mp4", true, false);
        UploadFile picture = file("image/png", LightEnum.SWITCHED);
        check(serving.answer(picture, null, OLD_TAG), OLD_TAG, "image/png", false, false);

        // 原来的删掉以后，还拿着旧标记来要中间一段的，从头给新的
        Files.delete(store.path(KEY, null));
        UploadFile light = file("video/quicktime", LightEnum.LIGHT);
        check(serving.answer(light, "0", OLD_TAG), NEW_TAG, "video/mp4", false, true);
        check(serving.answer(light, "0", null), NEW_TAG, "video/mp4", false, true);
        check(serving.answer(light, null, OLD_TAG), NEW_TAG, "video/mp4", true, true);
        check(serving.answer(light, null, NEW_TAG), NEW_TAG, "video/mp4", true, false);
        check(serving.answer(light, "whatever", null), NEW_TAG, "video/mp4", false, true);
    }

    @Test
    void postersOnlyWhenThereIsOne() throws IOException {
        UploadFile video = file("video/mp4", LightEnum.WAITING);
        assertNull(serving.poster(video));
        video.setPoster(true);
        assertNull(serving.poster(video));
        Files.writeString(store.poster(KEY), "still");
        assertEquals("image/webp", serving.poster(video).mime());
        assertTrue(serving.poster(video).fixed());
        assertFalse(serving.poster(video).whole());
    }
}
