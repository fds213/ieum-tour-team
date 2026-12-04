package com.ieumtour.member.repository;

import com.ieumtour.member.entity.AdminUser;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

/** 관리자 계정 표. */
public interface AdminUserRepository extends JpaRepository<AdminUser, Long> {

    /**
     * 아이디로 계정 행을 잠가 읽는다({@code select … for update}). 같은 계정의 다른 로그인은 이 트랜잭션이 끝날 때까지 기다린다.
     * 기다림은 3초까지다 [가정](member.md 1.3) — 넘으면 {@code PessimisticLockingFailureException}이 난다.
     * Hibernate 7.4는 PostgreSQL에서 이 힌트를 트랜잭션 안의 {@code set local lock_timeout}으로 건다.
     * 그 트랜잭션에서 계정 행을 처음 읽는 조회로 쓴다 — 먼저 읽어 둔 엔티티가 있으면 예전 값이 남을 수 있다(이슈 #47 1).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
    @Query("select a from AdminUser a where a.loginId = :loginId")
    Optional<AdminUser> findByLoginIdForUpdate(@Param("loginId") String loginId);

    /**
     * 번호로 계정 행을 잠가 읽는다 — 비밀번호 바꾸기(로그인한 관리자 자신). 기다림 상한과 「처음 읽는 조회로 쓴다」는
     * {@link #findByLoginIdForUpdate}와 같다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
    @Query("select a from AdminUser a where a.id = :id")
    Optional<AdminUser> findByIdForUpdate(@Param("id") Long id);
}
