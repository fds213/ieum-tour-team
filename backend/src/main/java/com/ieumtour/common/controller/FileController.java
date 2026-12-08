package com.ieumtour.common.controller;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.storage.FileStorage;
import com.ieumtour.common.storage.ImageType;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * 올린 그림을 내려 준다(docs/api/README.md 3.7). 로그인 없이 누구나 읽는다 — 고객 화면의 {@code <img src>}가 부른다.
 *
 * <pre>
 * GET /files/0b9f…c1.jpg → 그림 바이트 (없으면 404 NOT_FOUND, 공통 응답 형식)
 * </pre>
 *
 * <p>저장 이름은 바뀌지 않으므로(새로 올리면 새 이름) 브라우저가 오래 담아 두게 한다.
 */
@RestController
@RequiredArgsConstructor
public class FileController {

    private final FileStorage fileStorage;

    /** 저장 이름의 그림을 확장자에 맞는 형식으로 내려 준다. */
    @GetMapping("/files/{name}")
    public ResponseEntity<Resource> read(@PathVariable String name) {
        int dot = name.lastIndexOf('.');
        ImageType type = ImageType.fromExtension(dot < 0 ? "" : name.substring(dot + 1))
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        Resource file = fileStorage.read(name).orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        return ResponseEntity.ok()
                .contentType(type.mediaType())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().build().toString())
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .body(file);
    }
}
