package com.yugao.service.business.file;

import com.yugao.domain.file.UploadFile;
import com.yugao.enums.LightEnum;
import com.yugao.service.business.file.light.FileStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 同一个网址，今天是原来的文件，明天可能是压好的。怎么换才不会让正在看、正在下载的人拿到两份拼在一起的东西，都在这里定：
 * 每一份有自己的标记（ETag）；网址后面可以写明要哪一份（?v=），写明了的内容永远不变，可以一直缓存；
 * 没写明、又正好在换的视频，先转到写明的网址去，之后不管分多少段来取，取的都是同一份。
 */
@Component
@RequiredArgsConstructor
public class FileServing {

    private static final String FIRST = "0";
    public static final String POSTER = "poster";

    private final FileStore store;

    /**
     * @param redirect 不是空的，就转到这一份去，别的都不用看
     * @param fixed    这个网址的内容不会再变，浏览器可以一直留着
     * @param whole    对方只要一段，但那是另一份的一段，只能从头给
     */
    public record Answer(String redirect, Path path, String mime, String tag, boolean fixed, boolean whole) {}

    static String versionOf(UploadFile file) {
        return file.getVersion() == null ? FIRST : file.getVersion();
    }

    private static String tag(UploadFile file, String version) {
        return "\"" + file.getFileKey() + "-" + version + "\"";
    }

    /** 没有封面就是 null */
    public Answer poster(UploadFile file) {
        Path path = store.poster(file.getFileKey());
        return file.getPoster() && Files.isRegularFile(path) ? new Answer(null, path, "image/webp", tag(file, POSTER), true, false) : null;
    }

    /**
     * @param wanted  网址里写明的那一份，没写是 null
     * @param ifRange 接着上次的往下取时，上次那一份的标记
     */
    public Answer answer(UploadFile file, String wanted, String ifRange) {
        String current = versionOf(file);
        boolean switching = file.getLight().isWaiting() || file.getLight() == LightEnum.SWITCHED;
        if (wanted == null && switching && file.isVideo())
            return new Answer(current, null, null, null, false, false);

        boolean first = file.getLight() == LightEnum.SWITCHED && (FIRST.equals(wanted) || wanted == null && tag(file, FIRST).equals(ifRange))
                && Files.isRegularFile(store.path(file.getFileKey(), null));
        String version = first ? FIRST : current;
        boolean same = wanted == null || wanted.equals(version);
        return new Answer(null, store.path(file.getFileKey(), first ? null : file.getVersion()), first ? file.getFirstMime() : file.getMime(), tag(file, version),
                wanted == null ? !switching || !first && file.getLight() == LightEnum.SWITCHED : same,
                ifRange == null ? !same : !tag(file, version).equals(ifRange));
    }
}
