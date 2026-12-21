package com.ieumtour.member.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.member.entity.Member;
import com.ieumtour.member.entity.MemberSocialAccount.Provider;
import com.ieumtour.member.repository.MemberRepository;
import java.io.Serializable;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberService {
    public record LoginMember(long id, Instant loggedInAt, int sessionVersion) implements Serializable {
        /** 로그인한 지 12시간이 지나면 회원 전용 요청과 예약 신청을 받지 않는다. */
        public boolean validAt(Instant now) {
            return now.isBefore(loggedInAt.plus(Duration.ofHours(12)));
        }
    }
    public record MemberMe(String name, String accountKey) {}

    private final MemberRepository members;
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
            return new LoginMember(member.getId(), now, member.getSessionVersion());
        });
    }

    /** 가입 서비스가 연 트랜잭션에서만 회원을 만든다. 약관 기록까지 성공해야 함께 커밋된다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public long createLinked(Provider provider, String userId, String name, String phone) {
        long id = members.save(new Member(name, phone)).getId();
        if (members.link(id, provider.name(), userId) == 0) {
            throw new BusinessException(MemberErrorCode.MEMBER_ALREADY_REGISTERED);
        }
        return id;
    }

    /** 회원 전용 요청과 좌석을 잡은 직후에 사용 중지와 비밀번호 재설정 여부를 다시 본다. */
    @Transactional(readOnly = true)
    public Optional<MemberMe> active(LoginMember login) {
        return members.findById(login.id())
                .filter(member -> member.getStatus() == Member.Status.ACTIVE
                        && member.getSessionVersion() == login.sessionVersion())
                .map(member -> new MemberMe(member.getName(), member.getId().toString()));
    }
}
