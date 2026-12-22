package com.ieumtour.member;

import static com.ieumtour.support.AdminLogin.csrfCookie;
import static com.ieumtour.support.AdminLogin.login;
import static com.ieumtour.support.AdminLogin.loginRequest;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.common.config.SecurityConfig;
import com.ieumtour.member.controller.MemberController;
import com.ieumtour.member.controller.MemberPasswordResetController;
import com.ieumtour.reservation.controller.ReservationCardPaymentController;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * 관리자 API 막기와 CSRF가 빠짐없이 걸리는지(docs/api/member.md 1.1, AGENTS.md 「로그인·보안」). 주소를 손으로 적지 않고 컨트롤러에
 * 매핑된 주소 목록을 읽어 모두 부른다 — 새 컨트롤러를 더하면 저절로 시험에 들어간다. 보안 설정은 적어 둔 주소 밖을 누구나 부를 수
 * 있게 두므로({@code anyRequest().permitAll()}), 관리자 컨트롤러(이름이 {@code Admin}으로 시작 — AGENTS.md 「폴더·이름」)의 주소나
 * 쓰기 주소를 {@code /api/admin} 밖에 잘못 만들면 이 시험이 알린다 — 로그인 없이 누구나 부르는 쓰기({@code PUBLIC_WRITE_ENDPOINTS}에
 * 방식·주소까지 적은 것)와 가입 대기 전용 가입, 시험용 재설정, 본인 확인을 거치는 카드 주문만 밖에 둔다. 주소를 비틀어 부르는 시험은 실제 Tomcat이 주소를 고치는 것까지
 * 봐야 해서 내장 서버 HTTP 시험({@code AdminAuthHttpTest})에 있다.
 *
 * <p>{@code @Import}는 시계를 쓰지 않아도 다른 관리자 로그인 시험과 같게 둔다 — 같은 시험 문맥을 다시 써서 서버를 한 번 더 띄우지 않는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovableClockConfig.class, AdminLoginApiTest.CountingEncoderConfig.class})
@Sql(scripts = "/member/fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = "/member/cleanup.sql", executionPhase = AFTER_TEST_METHOD)
class AdminApiGuardTest {

    /** 컨트롤러가 아니라 Spring Security가 처리하는 쓰기 주소. */
    static final Set<String> SECURITY_ENDPOINTS = Set.of("/api/admin/login", "/api/admin/logout", "/api/members/logout");

    /**
     * {@code /api/admin} 밖에 두는, 로그인 없이 누구나 부르는 쓰기 주소 — 방식과 컨트롤러에 적은 주소 꼴({변수} 그대로)이 함께 맞아야
     * 허용한다. 적은 주소는 {@code publicWritesAreOpenButNeedCsrf}가 로그인 없이 그 컨트롤러로 연결되는지와 CSRF를 따로 본다. 조회 확인 토큰이나
     * 로그인이 있어야 하는 고객 쓰기(예: C-14 취소 요청)는 여기에 적지 않는다 — 그 주소의 권한 시험을 따로 만들고 이 시험을 고친다.
     * 요청 본문 없이도 처리되는 주소를 적으면 그 시험이 실제로 쓰기를 실행하니, 그때는 시험 데이터 정리도 함께 본다.
     */
    static final Set<String> PUBLIC_WRITE_ENDPOINTS = Set.of(
            "POST /api/members/local", // C-20 자체 가입
            "POST /api/reservations", // C-10 예약 신청 — 비회원이 로그인 없이 부른다(docs/api/reservation.md)
            "POST /api/reservations/lookup", // C-12 비회원 예약 조회 확인
            "POST /api/auth/login" // C-21 자체 로그인
    );

    @Autowired
    MockMvc mockMvc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping handlerMapping;

    @Test
    @DisplayName("컨트롤러의 모든 /api/admin/** 주소는 로그인 없이 GET이면 401, 쓰기는 CSRF 값이 맞으면 401·머리글이 없으면 403이다")
    void everyAdminEndpointNeedsLogin() throws Exception {
        List<Endpoint> admin = endpoints().stream().filter(Endpoint::isAdminPath).toList();
        assertThat(admin).as("관리자 주소를 하나도 못 찾으면 시험이 잘못됐다").isNotEmpty();
        Cookie csrf = csrfCookie(mockMvc);
        for (Endpoint e : admin) {
            if (!e.isWrite()) {
                mockMvc.perform(request(e.method(), e.path())).andExpect(status().isUnauthorized());
            } else {
                mockMvc.perform(request(e.method(), e.path()).cookie(csrf)).andExpect(status().isForbidden());
                mockMvc.perform(withCsrf(request(e.method(), e.path()), csrf)).andExpect(status().isUnauthorized());
            }
        }
    }

    @Test
    @DisplayName("로그인한 관리자가 CSRF 쿠키만 싣고 머리글 없이 보낸 쓰기 요청은 모든 컨트롤러 주소와 로그인·로그아웃에서 403 FORBIDDEN이다")
    void everyWriteNeedsCsrf() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        Cookie csrf = csrfCookie(mockMvc);
        List<Endpoint> writes = new ArrayList<>(endpoints().stream().filter(Endpoint::isWrite).toList());
        SECURITY_ENDPOINTS.forEach(path -> writes.add(new Endpoint(HttpMethod.POST, path, path, SecurityConfig.class)));
        for (Endpoint e : writes) {
            mockMvc.perform(request(e.method(), e.path()).session(session).cookie(csrf))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        }
    }

    @Test
    @DisplayName("공개 쓰기와 가입 대기 전용 가입·시험용 재설정·본인의 카드 주문 외의 쓰기는 모두 /api/admin/** 아래다")
    void writeEndpointsAreUnderAdmin() {
        List<Endpoint> unlisted = endpoints().stream()
                .filter(e -> e.isWrite() && !e.isAdminPath())
                .filter(e -> !PUBLIC_WRITE_ENDPOINTS.contains(e.route()))
                // 주문 준비와 승인은 ReservationCardOrderTest와 ReservationCardPaymentConfirmTest가 검사한다.
                .filter(e -> !(e.controller() == ReservationCardPaymentController.class && Set.of(
                        "POST /api/reservations/{reservationNo}/card-payments",
                        "POST /api/me/reservations/{reservationNo}/card-payments",
                        "POST /api/reservations/{reservationNo}/card-payments/{orderId}/confirm",
                        "POST /api/me/reservations/{reservationNo}/card-payments/{orderId}/confirm").contains(e.route())))
                // 가입 대기와 CSRF 검사는 MemberLoginApiTest에서 확인한다.
                .filter(e -> !(e.controller() == MemberController.class && e.route().equals("POST /api/members")))
                // 기본 차단과 허용 조건, CSRF는 MemberPasswordResetClosedTest와 MemberPasswordResetApiTest에서 확인한다.
                .filter(e -> !(e.controller() == MemberPasswordResetController.class
                        && e.route().equals("POST /api/auth/password-reset")))
                .toList();
        assertThat(unlisted).isEmpty();
    }

    @Test
    @DisplayName("공개 쓰기 목록의 주소는 로그인 없이도 CSRF 머리글이 없으면 403 FORBIDDEN, 머리글이 맞으면 보안 설정을 지나 그 컨트롤러로 연결되고 4xx로 답한다(401·403이 아니다)")
    void publicWritesAreOpenButNeedCsrf() throws Exception {
        List<Endpoint> publicWrites = endpoints().stream()
                .filter(e -> PUBLIC_WRITE_ENDPOINTS.contains(e.route()))
                .toList();
        Cookie csrf = csrfCookie(mockMvc);
        for (Endpoint e : publicWrites) {
            mockMvc.perform(request(e.method(), e.path()).cookie(csrf))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
            // 본문 없이 보내므로 컨트롤러가 4xx로 거절한다 — 보안 설정이 막지 않았는지와 요청이 그 컨트롤러로 연결됐는지 본다.
            // 404·405·415처럼 컨트롤러를 고르기 전에 막혀도 4xx라 응답 번호만으로는 모른다(500이면 무엇이 막았는지 모른다).
            // 연결은 주소 연결(HandlerMapping)이 고른 컨트롤러로 보므로, 그 뒤 인터셉터가 막는 것은 이 확인으로 잡지 못한다.
            // JSON만 받는 주소(매핑에 consumes를 적은 것)도 연결되게 요청 형식은 JSON으로 적는다.
            mockMvc.perform(withCsrf(request(e.method(), e.path()).contentType(MediaType.APPLICATION_JSON), csrf))
                    .andExpect(result -> assertThat(result.getResponse().getStatus())
                            .as(e.route() + " 이 로그인 없이 열려 있지 않다")
                            .isBetween(400, 499)
                            .isNotIn(401, 403))
                    .andExpect(result -> assertThat(result.getHandler() instanceof HandlerMethod h ? h.getBeanType() : null)
                            .as(e.route() + " 요청이 그 컨트롤러로 연결되지 않았다")
                            .isEqualTo(e.controller()));
        }
    }

    @Test
    @DisplayName("관리자 컨트롤러(이름이 Admin으로 시작)의 주소는 GET까지 모두 /api/admin 아래다 — 밖에 두면 로그인 없이 공개된다")
    void adminControllersUseAdminPath() {
        List<Endpoint> outside = endpoints().stream()
                .filter(e -> e.controller().getSimpleName().startsWith("Admin") && !e.isAdminPath())
                .toList();
        assertThat(endpoints()).as("관리자 컨트롤러를 하나도 못 찾으면 시험이 잘못됐다")
                .anyMatch(e -> e.controller().getSimpleName().startsWith("Admin"));
        assertThat(outside).isEmpty();
    }

    @Test
    @DisplayName("72바이트를 넘는 비밀번호·5000자 아이디로 로그인해도 있는 아이디·없는 아이디 모두 같은 401 LOGIN_FAILED다(500이 아니다)")
    void veryLongInputIsPlainFailure() throws Exception {
        String longPassword = "a".repeat(100);
        for (String loginId : List.of("test-super", "no-such-admin", "x".repeat(5000))) {
            mockMvc.perform(loginRequest(mockMvc, loginId, longPassword))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("LOGIN_FAILED"));
        }
    }

    /** 컨트롤러 주소 하나와 그 방식, 그 주소를 가진 컨트롤러. path는 부를 주소({변수}를 1로 채움), pattern은 컨트롤러에 적은 꼴. */
    record Endpoint(HttpMethod method, String path, String pattern, Class<?> controller) {

        /** 보안 설정이 관리자만 통과시키는 주소인가({@code /api/admin/**} — {@code /api/admin} 자체도 든다). */
        boolean isAdminPath() {
            return path.equals("/api/admin") || path.startsWith("/api/admin/");
        }

        /** 상태를 바꿀 수 있는 방식인가 — CSRF가 걸리는 방식(GET·HEAD·OPTIONS·TRACE 밖). */
        boolean isWrite() {
            return !Set.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.OPTIONS, HttpMethod.TRACE).contains(method);
        }

        /** 공개 쓰기 목록과 견줄 「방식 주소 꼴」(예: {@code POST /api/reservations}). */
        String route() {
            return method.name() + " " + pattern;
        }
    }

    /** 컨트롤러에 매핑된 모든 주소와 방식. 주소의 {변수}는 1로 채운다. 방식 없이 모든 방식을 받는 매핑이 있으면 시험이 실패한다. */
    List<Endpoint> endpoints() {
        List<Endpoint> result = new ArrayList<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            RequestMappingInfo info = entry.getKey();
            if (!entry.getValue().getBeanType().getPackageName().startsWith("com.ieumtour")) {
                continue; // Spring Boot의 오류 주소(/error) 등
            }
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            assertThat(methods).as("방식 없이 모든 방식을 받는 매핑: " + info).isNotEmpty();
            for (String pattern : info.getPatternValues()) {
                String path = pattern.replaceAll("\\{[^}]+}", "1");
                for (RequestMethod method : methods) {
                    result.add(new Endpoint(method.asHttpMethod(), path, pattern, entry.getValue().getBeanType()));
                }
            }
        }
        return result;
    }
}
