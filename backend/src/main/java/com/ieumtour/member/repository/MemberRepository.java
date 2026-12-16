package com.ieumtour.member.repository;

import com.ieumtour.member.entity.Member;
import com.ieumtour.member.entity.MemberSocialAccount.Provider;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface MemberRepository extends JpaRepository<Member, Long> {
    /** 이메일·휴대폰은 계정의 식별자가 아니다. */
    @Query("""
            select m from Member m join MemberSocialAccount a on a.memberId = m.id
            where a.provider = :provider and a.providerUserId = :userId
            """)
    Optional<Member> findLinked(Provider provider, String userId);

    /** 중복 오류에 제공자 번호가 찍히지 않게, PostgreSQL에서 지정한 유일 제약 충돌만 건수 0으로 받는다. */
    @Modifying
    @Query(value = """
            insert into member_social_account (member_id, provider, provider_user_id)
            values (:memberId, :provider, :userId)
            on conflict on constraint member_social_account_provider_user_unique do nothing
            """, nativeQuery = true)
    int link(long memberId, String provider, String userId);
}
