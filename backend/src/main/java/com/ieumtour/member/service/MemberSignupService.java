package com.ieumtour.member.service;

import com.ieumtour.content.service.TermService;
import com.ieumtour.member.entity.MemberSocialAccount.Provider;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberSignupService {
    public record MemberSignupResponse(long id, Provider provider) {}

    private final MemberService members;
    private final TermService terms;

    /** 회원·소셜 연결·가입 동의를 함께 저장한다. 하나라도 실패하면 모두 취소한다. */
    @Transactional
    public MemberSignupResponse signup(MemberSessions.Pending account, String name, String phone, List<Long> agreedTermIds) {
        var provider = account.form().provider();
        long memberId = members.createLinked(provider, account.userId(), name, phone);
        terms.recordSignupAgreements(memberId, agreedTermIds);
        return new MemberSignupResponse(memberId, provider);
    }
}
