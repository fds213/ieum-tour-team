package com.ieumtour.member.repository;

import com.ieumtour.member.entity.AdminStatus;
import com.ieumtour.member.entity.AdminUser;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.Collection;
import java.util.List;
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
     * Hibernate 7.4는 PostgreSQL에서 이 힌트를 이 조회 동안만 {@code lock_timeout}으로 걸고 되돌린다 — 같은 트랜잭션이 커밋 때 보내는
     * UPDATE에는 걸리지 않아, 누가 표 단위 잠금(인덱스 만들기 같은 DDL, 직접 건 {@code LOCK TABLE})을 쥐고 있으면 그 UPDATE는 상한 없이
     * 기다린다. 같은 계정의 다른 요청(행 잠금)은 이 조회에서 걸러지므로 3초 상한이 듣는다.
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

    /** 모든 계정(사용 중지 포함)을 처음 만든 순서로 읽는다 — 계정 목록(A-47). 잠그지 않는다. */
    List<AdminUser> findAllByOrderByIdAsc();

    /** 이 아이디의 계정이 있는가. 사용 중지된 계정의 아이디도 다시 쓰지 않으므로 상태를 가리지 않는다(A-47 계정 추가). */
    boolean existsByLoginId(String loginId);

    /**
     * 계정 관리(A-47)의 쓰기가 처음 읽는 조회 — 이 번호들의 행을 번호 순으로 한 번에 잠가 읽는다(이슈 #47 3). 없는 번호는 빠진다.
     * 여러 행을 늘 번호 순으로 잠그므로, 같은 행을 잠그려는 두 요청이 서로를 기다리며 멈추지 않는다. 기다림 상한은 행 하나마다
     * 3초다({@link #findByLoginIdForUpdate}와 같은 힌트) — 넘으면 {@code PessimisticLockingFailureException}.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
    @Query("select a from AdminUser a where a.id in :ids order by a.id")
    List<AdminUser> findAllByIdForUpdate(@Param("ids") Collection<Long> ids);

    /**
     * {@link #findAllByIdForUpdate}에 이 상태의 계정 전체를 더해 번호 순으로 잠가 읽는다 — 사용 중지(A-47)가 바꾸기 직전에 사용 중인
     * 계정 전체를 보려고 쓴다. 기다리던 행이 그 사이 바뀌었으면 PostgreSQL이 바뀐 행으로 조건을 다시 보므로, 방금 사용 중지된 계정은 빠진다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
    @Query("select a from AdminUser a where a.id in :ids or a.status = :status order by a.id")
    List<AdminUser> findAllByIdOrStatusForUpdate(
            @Param("ids") Collection<Long> ids, @Param("status") AdminStatus status);
}
