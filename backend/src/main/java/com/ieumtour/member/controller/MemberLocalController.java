package com.ieumtour.member.controller;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.member.dto.MemberLocalSignupRequest;
import com.ieumtour.member.service.MemberLocalSignupService;
import com.ieumtour.member.service.MemberLocalSignupService.MemberLocalSignupResponse;
import jakarta.validation.Validator;
import java.io.InputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequiredArgsConstructor
public class MemberLocalController {
    private final MemberLocalSignupService signups;
    private final JsonMapper mapper;
    private final Validator validator;

    /** C-20 자체 가입은 로그인이나 소셜 가입 대기를 바꾸지 않는다. */
    @PostMapping(value = "/api/members/local", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<MemberLocalSignupResponse> signup(InputStream body) {
        // 개발 환경에서는 JSON 해석·검증 예외에 포함된 입력값까지 기록하므로 칸 이름과 안내 문장만 넘긴다.
        MemberLocalSignupRequest form;
        try {
            form = mapper.readValue(body, MemberLocalSignupRequest.class);
        } catch (JacksonException ex) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT);
        }
        if (form == null) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT);
        }
        for (var error : validator.validate(form)) {
            throw BusinessException.invalidField(error.getPropertyPath().toString(), error.getMessage());
        }
        return ApiResponse.ok(signups.signup(form));
    }
}
