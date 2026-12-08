package com.ieumtour.support;

import com.ieumtour.member.entity.AdminUser;
import com.ieumtour.member.repository.AdminUserRepository;
import java.time.Clock;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.TestExecutionEvent;
import org.springframework.security.test.context.support.WithSecurityContext;
import org.springframework.security.test.context.support.WithSecurityContextFactory;

/**
 * 시험용 관리자로 로그인한 상태를 만든다 — 관리자 API 시험에서 {@code @WithMockUser} 대신 쓴다(이슈 #47 6).
 *
 * <ul>
 *   <li>DB의 시험용 관리자 행(src/test/resources/member/fixtures.sql)을 읽어 그 판 번호로 로그인 정보를 만든다. 서버가 관리자 API
 *       요청마다 이 행을 다시 읽으므로, 시험 DB에 그 행이 있어야 한다({@code @Sql}로 넣는다).
 *   <li>로그인 시각은 시험 문맥의 서버 시계로 지금이다. 그 시험 안에서 시계를 12시간 넘게 옮기면 세션이 끝난다(member.md 1.1 절대 수명).
 *   <li>시험 데이터가 모두 들어간 뒤 행을 읽도록 시험 실행 바로 전에 돈다({@code TEST_EXECUTION}). 기본값이면 {@code @BeforeEach}로
 *       넣는 데이터보다 먼저 돌아 행을 찾지 못한다.
 *   <li>{@code @WithMockUser(roles = "ADMIN")}로는 관리자 API가 401이다 — 로그인 정보가 관리자 계정이 아니다.
 * </ul>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@Documented
@WithSecurityContext(factory = WithLoginAdmin.Factory.class, setupBefore = TestExecutionEvent.TEST_EXECUTION)
public @interface WithLoginAdmin {

    /** 시험용 관리자 번호. 기본은 사용 중인 SUPER(9001). */
    long id() default 9001;

    /** 표시를 보고 로그인 정보를 만든다. */
    class Factory implements WithSecurityContextFactory<WithLoginAdmin> {

        private final AdminUserRepository adminUserRepository;
        private final Clock clock;

        /** 시험 문맥의 저장소와 서버 시계를 받는다. */
        Factory(AdminUserRepository adminUserRepository, Clock clock) {
            this.adminUserRepository = adminUserRepository;
            this.clock = clock;
        }

        /** DB의 시험용 관리자 행으로 로그인한 상태를 만든다. */
        @Override
        public SecurityContext createSecurityContext(WithLoginAdmin annotation) {
            AdminUser admin = adminUserRepository.findById(annotation.id())
                    .orElseThrow(() -> new IllegalStateException(
                            "시험용 관리자 " + annotation.id() + "가 없다 — @Sql 로 /member/fixtures.sql 을 넣었는지 본다"));
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(admin.toLoginAdmin(clock.instant()).toAuthentication());
            return context;
        }
    }
}
