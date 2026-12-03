package com.ieumtour.common.controller;

import com.ieumtour.common.response.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 서버가 켜져 있는지, 화면에서 서버를 부를 수 있는지 확인하는 주소. 명세: docs/api/README.md 4장 예시.
 *
 * <pre>
 * GET /api/ping → { "success": true, "data": { "message": "pong" }, "error": null }
 * </pre>
 */
@RestController
public class PingController {

    /** 언제나 pong 을 돌려준다. */
    @GetMapping("/api/ping")
    public ApiResponse<PingResponse> ping() {
        return ApiResponse.ok(new PingResponse("pong"));
    }

    /** {@code GET /api/ping}의 {@code data}. */
    public record PingResponse(String message) {}
}
