package com.ieumtour.member.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.content.service.TermService;
import com.ieumtour.member.dto.MemberLocalSignupRequest;
import com.ieumtour.member.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class MemberLocalSignupService {
    public record MemberLocalSignupResponse(long id) {}

    private final MemberRepository members;
    private final TermService terms;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transaction;

    /** 입력 검사와 해시 계산을 마친 뒤 회원과 가입 동의를 한 번에 저장한다. */
    public MemberLocalSignupResponse signup(MemberLocalSignupRequest form) {
        var termIds = form.termIds();
        String email = MemberEmail.normalize(form.email())
                .orElseThrow(() -> BusinessException.invalidField("email", "이메일 주소를 확인해 주세요."));
        String password = form.passwordText();
        MemberPasswordRule.problem(password, email).ifPresent(reason -> {
            throw BusinessException.invalidField("password", reason);
        });

        String hash = passwordEncoder.encode(password);
        return transaction.execute(status -> {
            long id = members.insertLocal(form.name(), form.phone(), email, hash)
                    .orElseThrow(() -> new BusinessException(MemberErrorCode.MEMBER_ALREADY_REGISTERED,
                            "이미 사용 중인 이메일입니다. 다른 이메일을 입력하거나 로그인해 주세요."));
            terms.recordSignupAgreements(id, termIds);
            return new MemberLocalSignupResponse(id);
        });
    }
}
