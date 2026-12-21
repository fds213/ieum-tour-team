package com.ieumtour.member.controller;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.member.dto.MemberPasswordResetRequest;
import com.ieumtour.member.service.MemberPasswordReset;
import java.io.InputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequiredArgsConstructor
public class MemberPasswordResetController {
    private final MemberPasswordReset reset;
    private final JsonMapper mapper;

    /** C-22 시험용 재설정. 잘못된 JSON도 비밀번호가 예외 로그에 남지 않게 처리한다. */
    @PostMapping(value = "/api/auth/password-reset", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<Void> reset(InputStream body) {
        MemberPasswordResetRequest form;
        try {
            form = MemberPasswordResetRequest.from(mapper.readTree(body));
        } catch (JacksonException ex) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT);
        }
        reset.request(form);
        return ApiResponse.ok();
    }
}
