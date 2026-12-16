package com.ieumtour.product.controller;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.product.service.AdminDepartureRosterFileService;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 출발건 명단 파일(A-25). */
@Slf4j
@RestController
@RequiredArgsConstructor
public class AdminDepartureRosterFileController {

    private final AdminDepartureRosterFileService fileService;

    /** 성공할 때만 파일 머리글을 붙인다. 실패는 공통 JSON 오류로 보낸다. */
    @GetMapping("/api/admin/departures/{id}/roster/file")
    public ResponseEntity<byte[]> download(
            @PathVariable @Positive long id,
            @RequestParam(defaultValue = "xlsx")
            @Pattern(regexp = "xlsx|csv", message = "파일 형식은 xlsx 또는 csv로 선택해 주세요.") String format,
            @AuthenticationPrincipal LoginAdmin admin) throws IOException {
        var file = fileService.createFile(id, format);
        var disposition = ContentDisposition.attachment().filename(file.filename(), UTF_8).build();
        log.info("명단 받기 adminId={} departureId={} format={} rows={}", admin.getId(), id, format, file.rowCount());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, format.equals("csv") ? "text/csv; charset=UTF-8"
                        : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .body(file.content());
    }
}
