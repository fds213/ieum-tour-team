package com.ieumtour.member.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.member.service.MemberLocalAuthService.Result;
import com.ieumtour.member.service.MemberService.LoginMember;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class MemberLocalLogin {
    private final MemberLocalAuthService auth;
    private final PasswordEncoder encoder;
    private final String dummyHash;

    /** 서버가 시작할 때 회원과 같은 설정으로 가짜 해시를 만든다. */
    public MemberLocalLogin(MemberLocalAuthService auth, PasswordEncoder encoder) {
        this.auth = auth;
        this.encoder = encoder;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    /** 관리자 인증기와 분리한다. 가짜 해시는 회원 행의 잠금을 푼 뒤에만 견준다. */
    public LoginMember authenticate(String email, String password) {
        if (password.indexOf('\0') >= 0 || password.getBytes(StandardCharsets.UTF_8).length > 72
                || !StandardCharsets.UTF_8.newEncoder().canEncode(password)) {
            throw failed();
        }
        Result result;
        try {
            result = MemberEmail.normalize(email).map(id -> auth.login(id, password)).orElse(Result.SKIPPED);
        } catch (PessimisticLockingFailureException timeout) {
            throw failed();
        }
        if (!result.compared()) {
            encoder.matches(password, dummyHash);
        }
        if (result.login() == null) {
            throw failed();
        }
        return result.login();
    }

    /** 계정이 있는지와 잠금 여부를 알려 주지 않는다. */
    private BusinessException failed() {
        return new BusinessException(CommonErrorCode.LOGIN_FAILED,
                "이메일 또는 비밀번호가 맞지 않습니다. 5번 틀리면 10분 동안 로그인할 수 없습니다.");
    }
}
