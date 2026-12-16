package com.ieumtour.member.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.member.dto.MemberSignupRequest;
import com.ieumtour.member.entity.Member;
import com.ieumtour.member.entity.MemberSocialAccount.Provider;
import com.ieumtour.member.repository.MemberRepository;
import java.io.Serializable;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberService {
    public record LoginMember(long id, Instant loggedInAt) implements Serializable {}
    public record SignupResult(long id, Provider provider) {}
    public record MemberMe(String name) {}

    private final MemberRepository members;
    private final MemberSignupAgreements agreements;
    private final Clock clock;

    /** 제공자의 인증이 끝난 뒤에만 부른다. 연결이 없으면 가입 대기, 사용 중지는 로그인 실패다. */
    @Transactional
    public Optional<LoginMember> login(Provider provider, String userId) {
        return members.findLinked(provider, userId).map(member -> {
            if (member.getStatus() != Member.Status.ACTIVE) {
                throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
            }
            Instant now = clock.instant();
            member.loggedIn(now);
            return new LoginMember(member.getId(), now);
        });
    }

    /** 한 건이라도 저장하지 못하면 회원부터 전부 되돌린다. */
    @Transactional
    public SignupResult signup(Provider provider, String userId, MemberSignupRequest form) {
        long id = members.save(new Member(form.name(), form.phone())).getId();
        if (members.link(id, provider.name(), userId) == 0) {
            throw new BusinessException(MemberErrorCode.MEMBER_ALREADY_REGISTERED);
        }
        agreements.record(id, form.agreedTermIds());
        return new SignupResult(id, provider);
    }

    /** 회원 권한이 필요한 요청마다 사용 중지 여부를 다시 본다. */
    @Transactional(readOnly = true)
    public Optional<MemberMe> active(long id) {
        return members.findById(id).filter(member -> member.getStatus() == Member.Status.ACTIVE)
                .map(member -> new MemberMe(member.getName()));
    }
}
