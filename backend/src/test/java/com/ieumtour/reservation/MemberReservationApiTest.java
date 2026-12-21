package com.ieumtour.reservation;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static com.ieumtour.support.FixedClockConfig.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.member.entity.MemberSocialAccount.Provider;
import com.ieumtour.member.service.MemberService.LoginMember;
import com.ieumtour.member.service.MemberSessions;
import com.ieumtour.reservation.service.ReservationApplyService;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/reservation/apply-fixtures.sql", "/member/fixtures.sql"}, statements = """
        insert into member (id, name, phone) values
          (77001, '회원 하나', '01000000000'), (77002, '회원 둘', '01000000000');
        """)
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql", "/member/cleanup.sql"},
        statements = "delete from member where id in (77001, 77002)", executionPhase = AFTER_TEST_METHOD)
class MemberReservationApiTest {
    private static final String MINE = "/api/me/reservations";
    private static final String APPLY = "/api/reservations";
    private static final String INTENT = "X-Member-Reservation";
    private static final String TOKEN = "X-Reservation-Token";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper mapper;
    @Autowired MemberSessions sessions;
    @MockitoSpyBean ReservationApplyService applyService;

    /** 소셜 로그인 성공 때와 같은 서버 인증 정보를 쓴다. */
    static RequestPostProcessor member(long id, Instant loggedInAt) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new LoginMember(id, loggedInAt, 0), null, List.of(new SimpleGrantedAuthority("ROLE_MEMBER"))));
    }

    /** 신청서 연락처는 모두 같고, 회원 가입 때 쓴 번호와는 다르다. */
    private MockHttpServletRequestBuilder form() throws Exception {
        return withCsrf(mvc, post(APPLY).contentType(MediaType.APPLICATION_JSON).content(ReservationApplyApiTest.VALID));
    }

    /** 신청 결과에서 예약번호와 신청 직후 조회 값을 읽는다. */
    private JsonNode apply(MockHttpServletRequestBuilder request) throws Exception {
        var response = mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse();
        return mapper.readTree(response.getContentAsByteArray()).get("data");
    }

    /** 같은 예약자 휴대폰으로 C-12에서 조회를 시도한다. */
    private ResultActions lookup(String number) throws Exception {
        return mvc.perform(withCsrf(mvc, post(APPLY + "/lookup").contentType(MediaType.APPLICATION_JSON).content("""
                {"reservationNo":"%s","bookerPhone":"01012345678"}
                """.formatted(number))));
    }

    @Test
    @DisplayName("같은 전화번호의 두 회원과 비회원 중 내 예약만 세고, 같은 시각이면 나중에 저장한 예약부터 보여 준다")
    void onlyMine() throws Exception {
        String first = apply(form().with(member(77001, NOW)).header(INTENT, "true")).get("reservationNo").asString();
        String last = apply(form().with(member(77001, NOW))).get("reservationNo").asString();
        apply(form().with(member(77002, NOW)));
        apply(form());
        jdbc.update("update reservation set status = 'REJECTED' where reservation_no = ?", first);
        jdbc.update("update reservation set status = 'CANCELLED' where reservation_no = ?", last);

        mvc.perform(get(MINE).with(member(77001, NOW)).param("memberId", "77002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalElements").value(2))
                .andExpect(jsonPath("$.data.page.size").value(20))
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.content[0].reservationNo").value(last))
                .andExpect(jsonPath("$.data.content[0].status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.content[0].paymentStatus").value("UNPAID"))
                .andExpect(jsonPath("$.data.content[0].productName").value("신청 시험 상품"))
                .andExpect(jsonPath("$.data.content[0].departureDate").value("2026-12-20"))
                .andExpect(jsonPath("$.data.content[0].requestedAt").value("2026-12-01T12:00:00+09:00"))
                .andExpect(jsonPath("$.data.content[0].totalAmount").value(500000))
                .andExpect(jsonPath("$.data.content[0].length()").value(7));
        mvc.perform(get(MINE).with(member(77001, NOW)).param("page", "1").param("size", "1")
                        .param("sort", "requestedAt,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalElements").value(2))
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].reservationNo").value(first))
                .andExpect(jsonPath("$.data.content[0].status").value("REJECTED"));
        jdbc.update("update reservation set requested_at = requested_at - interval '1 hour' where reservation_no = ?", last);
        mvc.perform(get(MINE).with(member(77001, NOW))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].reservationNo").value(first));
    }

    @Test
    @DisplayName("목록의 최대 크기는 100이고 다른 정렬이나 여러 정렬은 받지 않는다")
    void sortAndSize() throws Exception {
        mvc.perform(get(MINE).with(member(77001, NOW)).param("size", "101"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty())
                .andExpect(jsonPath("$.data.page.totalElements").value(0))
                .andExpect(jsonPath("$.data.page.size").value(100));
        for (String[] sort : List.of(new String[]{"requestedAt,asc"}, new String[]{"id,desc"},
                new String[]{"requestedAt,desc", "requestedAt,desc"})) {
            mvc.perform(get(MINE).with(member(77001, NOW)).param("sort", sort))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
    }

    @Test
    @DisplayName("회원 번호를 직접 보내도 세션 회원에게만 연결하고 신청 직후와 내 예약 상세의 연락처를 똑같이 가린다")
    void ownDetail() throws Exception {
        var body = mapper.readTree(ReservationApplyApiTest.VALID).asObject().put("memberId", 77002);
        var created = apply(form().with(member(77001, NOW)).header(INTENT, "true").content(body.toString()));
        Mockito.verify(applyService, Mockito.never()).verifyBookerPhone(Mockito.any());
        String number = created.get("reservationNo").asString();
        assertThat(jdbc.queryForObject("select member_id from reservation where reservation_no = ?", Long.class, number))
                .isEqualTo(77001L);
        assertThat(jdbc.queryForObject("""
                select count(*) from terms_agreement a join reservation r on r.id = a.reservation_id
                where r.reservation_no = ? and a.member_id is null
                """, Integer.class, number)).isEqualTo(3);
        var immediate = mvc.perform(get(APPLY + "/" + number).header(TOKEN, created.get("accessToken").asString()))
                .andExpect(status().isOk()).andReturn().getResponse();
        var own = mvc.perform(get(MINE + "/" + number).with(member(77001, NOW)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bookerPhone").value("010-****-5678"))
                .andExpect(jsonPath("$.data.bookerEmail").value("ie***@example.com"))
                .andReturn().getResponse();
        assertThat(mapper.readTree(own.getContentAsByteArray())).isEqualTo(mapper.readTree(immediate.getContentAsByteArray()));
    }

    @Test
    @DisplayName("남의 예약·비회원 예약·없는 번호는 내 예약 상세에서 토큰을 보내도 똑같이 거절한다")
    void denyOthers() throws Exception {
        for (var created : List.of(apply(form().with(member(77002, NOW))), apply(form()))) {
            for (String number : List.of(created.get("reservationNo").asString(), "IE-261201-000000")) {
                mvc.perform(get(MINE + "/" + number).with(member(77001, NOW))
                                .param("memberId", "77002").header(TOKEN, created.get("accessToken").asString()))
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.error.code").value("RESERVATION_ACCESS_DENIED"));
            }
        }
    }

    @Test
    @DisplayName("비회원 조회는 회원 예약의 번호와 휴대폰이 맞아도 5번까지 같은 실패로 세고 비회원 예약은 조회된다")
    void guestLookup() throws Exception {
        String number = apply(form().with(member(77001, NOW))).get("reservationNo").asString();
        for (int i = 0; i < 5; i++) {
            lookup(number).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("RESERVATION_LOOKUP_FAILED"));
        }
        lookup(number).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("RESERVATION_LOOKUP_LIMITED"));
        mvc.perform(get(MINE + "/" + number).with(member(77001, NOW))).andExpect(status().isOk());
        var body = mapper.readTree(ReservationApplyApiTest.VALID).asObject().put("memberId", 77001);
        lookup(apply(form().content(body.toString())).get("reservationNo").asString())
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.accessToken").isNotEmpty());
    }

    @Test
    @DisplayName("이미 신청한 본인 예약도 로그인 기한이 지나거나 중지되면 회원 전용 주소에서 열리지 않는다")
    void denyFormerOwner() throws Exception {
        var created = apply(form().with(member(77001, NOW)));
        String detail = MINE + "/" + created.get("reservationNo").asString();
        for (String path : List.of(MINE, detail)) {
            mvc.perform(get(path).with(member(77001, NOW.minusSeconds(43200)))).andExpect(status().isUnauthorized());
        }
        jdbc.update("update member set status = 'DISABLED' where id = 77001");
        mvc.perform(get(detail).with(member(77001, NOW)).header(TOKEN, created.get("accessToken").asString()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("로그인 전이나 가입 대기 중에는 내 예약을 조회할 수 없다")
    void unauthenticated() throws Exception {
        var pending = new MockHttpSession();
        sessions.begin(pending, Provider.KAKAO, "pending");
        mvc.perform(form().session(pending).header(INTENT, "true")).andExpect(status().isUnauthorized());
        assertThat(sessions.waiting(pending)).isTrue();
        assertNothingSaved();
        for (String path : List.of(MINE, MINE + "/IE-261201-TESTAA")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).session(pending)).andExpect(status().isUnauthorized());
        }
    }

    @Test
    @WithLoginAdmin
    @DisplayName("관리자는 회원 전용 목록과 상세를 열 수 없고 회원으로 신청할 수도 없다")
    void admin() throws Exception {
        mvc.perform(withCsrf(mvc, post(MINE + "/IE-261201-TESTAA/card-payments")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        mvc.perform(get(MINE)).andExpect(status().isForbidden());
        mvc.perform(get(MINE + "/IE-261201-TESTAA")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        var session = new MockHttpSession();
        mvc.perform(form().session(session).header(INTENT, "true")).andExpect(status().isUnauthorized());
        assertThat(session.isInvalid()).isFalse();
        assertNothingSaved();
    }

    @Test
    @DisplayName("회원 신청 중 세션이 사라지거나 12시간이 지났거나 사용 중지되면 비회원으로도 접수하지 않는다")
    void expired() throws Exception {
        mvc.perform(post(APPLY).header(INTENT, "true").with(member(77001, NOW)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        mvc.perform(form().header(INTENT, "true").content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(form().header(INTENT, "true", "true")).andExpect(status().isBadRequest());
        mvc.perform(form().header(INTENT, "true")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        mvc.perform(form().header(INTENT, "false")).andExpect(status().isBadRequest());
        mvc.perform(form().with(member(77001, NOW.minusSeconds(43200)))).andExpect(status().isUnauthorized());
        jdbc.update("update member set status = 'DISABLED' where id = 77001");
        var session = new MockHttpSession();
        mvc.perform(form().with(member(77001, NOW)).session(session).header(INTENT, "true"))
                .andExpect(status().isUnauthorized());
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get(MINE).with(member(77001, NOW))).andExpect(status().isUnauthorized());
        assertNothingSaved();
    }

    @Test
    @DisplayName("판 번호가 오른 뒤 옛 세션으로 내 정보·예약을 보거나 신청하면 회원 표시와 관계없이 세션을 끝낸다")
    void staleVersion() throws Exception {
        jdbc.update("update member set session_version = session_version + 1 where id = 77001");
        for (var request : List.of(get("/api/me"), get(MINE), get(MINE + "/IE-261201-TESTAA"),
                form(), form().header(INTENT, "true"))) {
            var session = new MockHttpSession();
            mvc.perform(request.with(member(77001, NOW)).session(session)).andExpect(status().isUnauthorized());
            assertThat(session.isInvalid()).isTrue();
        }
        assertNothingSaved();
    }

    /** 거절된 신청은 예약과 동의를 남기지 않고 좌석 수도 바꾸지 않는다. */
    private void assertNothingSaved() {
        Mockito.verifyNoInteractions(applyService);
        assertThat(jdbc.queryForObject("select count(*) from reservation", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from terms_agreement", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 4001", Integer.class))
                .isEqualTo(5);
    }
}
