package com.yugao.controller.file;

import com.yugao.enums.AdminActionEnum;
import com.yugao.aspect.Logged;
import com.yugao.domain.file.UploadFile;
import com.yugao.dto.file.StartUploadDTO;
import com.yugao.exception.BusinessException;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.file.FileNames;
import com.yugao.service.business.file.FileServing;
import com.yugao.service.business.file.FileService;
import com.yugao.util.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

@RestController
@RequestMapping("/file")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;
    private final FileServing serving;

    @PostMapping
    public ResponseEntity<ResultFormat> upload(@RequestParam("file") MultipartFile file) throws IOException {
        return ResultResponse.success(fileService.save(SecurityUtils.mustGetLoginUserId(), file));
    }

    /** 我现在能传多大的 */
    @GetMapping("/limits")
    public ResponseEntity<ResultFormat> getLimits() {
        return ResultResponse.success(fileService.limitOf(SecurityUtils.mustGetLoginUserId()));
    }

    /** 开始传一个大一点的文件，之后用 receive 一块一块传 */
    @PostMapping("/pieces")
    public ResponseEntity<ResultFormat> start(@Validated @RequestBody StartUploadDTO dto) {
        return ResultResponse.success(fileService.start(SecurityUtils.mustGetLoginUserId(), dto.getName(), dto.getSize()));
    }

    /** 请求的内容就是从 offset 开始的那一块 */
    @PutMapping(value = "/pieces/{key}", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public ResponseEntity<ResultFormat> receive(@PathVariable("key") String key, @RequestParam("offset") long offset,
                                                HttpServletRequest request) throws IOException {
        return ResultResponse.success(fileService.receive(SecurityUtils.mustGetLoginUserId(), key, offset, request.getInputStream()));
    }

    @GetMapping("/mine")
    public ResponseEntity<ResultFormat> getMine(
            @RequestParam(name = "currentPage", defaultValue = "1") Integer currentPage,
            @RequestParam(name = "pageSize", defaultValue = "20") Integer pageSize
    ) {
        return ResultResponse.success(fileService.getMine(SecurityUtils.mustGetLoginUserId(),
                Math.max(currentPage, 1), Math.min(Math.max(pageSize, 1), 50)));
    }

    @Logged(AdminActionEnum.FILE_DELETE)
    @DeleteMapping("/{key}")
    public ResponseEntity<ResultFormat> delete(@PathVariable("key") String key) throws IOException {
        fileService.delete(SecurityUtils.mustGetLoginUserId(),
                SecurityUtils.mustGetLoginUser().hasAuthority("file:delete:any"), key);
        return ResultResponse.success(null);
    }

    /** 这几个视频压好了没有、现在是哪一份 */
    @GetMapping("/state")
    public ResponseEntity<ResultFormat> getStates(@RequestParam("keys") List<String> keys) {
        return ResultResponse.success(fileService.states(keys));
    }

    /**
     * 文件内容，不用登录。图片在页面里显示，其他的一律下载。
     * 只看过图片头，所以禁止浏览器自己猜类型，也不许内容里的脚本运行。
     * @param version 要哪一份，poster 是封面。见 {@link FileServing}
     */
    @GetMapping("/raw/{key}")
    public ResponseEntity<Resource> read(@PathVariable("key") String key,
                                         @RequestParam(name = "v", required = false) String version,
                                         @RequestHeader(name = HttpHeaders.RANGE, required = false) String range,
                                         @RequestHeader(name = HttpHeaders.IF_RANGE, required = false) String ifRange) {
        UploadFile file;
        try {
            file = fileService.find(key);
        } catch (BusinessException e) {
            return ResponseEntity.notFound().build();
        }
        boolean poster = FileServing.POSTER.equals(version), picture = poster || file.getImage();
        FileServing.Answer answer = poster ? serving.poster(file) : serving.answer(file, version, ifRange);
        if (answer == null)
            return ResponseEntity.notFound().build();
        if (answer.redirect() != null)
            return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore())
                    .header(HttpHeaders.LOCATION, key + "?v=" + answer.redirect()).build();
        // 看视频时浏览器会分很多段来取，只数第一段
        if (!picture && (range == null || range.startsWith("bytes=0-")))
            fileService.countDownload(file);
        Resource content = new FileSystemResource(answer.path());
        // 这样包一层，Spring 就不会按对方要的那一段来切
        if (range != null && answer.whole())
            content = new InputStreamResource(content, key);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(answer.mime()))
                .contentLength(answer.path().toFile().length())
                .eTag(answer.tag())
                .cacheControl(answer.fixed() ? CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable() : CacheControl.noCache().cachePublic())
                .header(HttpHeaders.CONTENT_DISPOSITION, (picture ? ContentDisposition.inline() : ContentDisposition.attachment())
                        .filename(poster ? FileNames.withExtension(file.getName(), "webp") : file.getName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .body(content);
    }
}
