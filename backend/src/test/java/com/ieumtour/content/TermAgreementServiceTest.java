package com.ieumtour.content;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.content.entity.TermType;
import com.ieumtour.content.service.TermService;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.product.entity.RegionType;
import com.ieumtour.reservation.dto.ReservationSaveCommand;
import com.ieumtour.reservation.dto.ReservationSaveCommand.Traveler;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.ReservationTraveler.Gender;
import com.ieumtour.reservation.service.ReservationService;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Transactional
@Sql({"/product/fixtures.sql", "/content/fixtures.sql"})
class TermAgreementServiceTest {

    @Autowired
    private TermService termService;

    @Autowired
    private ReservationService reservationService;

    @Autowired
    private JdbcTemplate jdbc;

    @ParameterizedTest
    @EnumSource(RegionType.class)
    @DisplayName("상품 지역의 필수 판과 선택한 마케팅 동의를 서버 시각으로 한 번씩 기록한다")
    void recordsRequiredAndSelectedTerms(RegionType region) {
        long reservationId = saveReservation(region);
        List<Long> agreedIds = new ArrayList<>(requiredIds(region));
        if (region == RegionType.DOMESTIC) {
            agreedIds.add(currentId(TermType.MARKETING));
        }
        List<Long> requestIds = new ArrayList<>(agreedIds);
        requestIds.addFirst(agreedIds.getFirst());

        termService.recordAgreements(reservationId, region, requestIds);

        assertThat(savedTermIds(reservationId)).containsExactlyInAnyOrderElementsOf(agreedIds);
        assertThat(jdbc.query("""
                select agreed_at from terms_agreement where reservation_id = ?
                """, (rs, row) -> rs.getObject("agreed_at", OffsetDateTime.class).toInstant(), reservationId))
                .hasSize(agreedIds.size())
                .containsOnly(FixedClockConfig.NOW);
    }

    @Test
    @DisplayName("지역 여행약관이 빠지거나 시행 중인 필수 약관이 없으면 저장하지 않는다")
    void rejectsMissingRequiredTerm() {
        long reservationId = saveReservation(RegionType.OVERSEAS);
        List<Long> common = List.of(currentId(TermType.SERVICE), currentId(TermType.PRIVACY_CONSENT));

        assertInvalidAgreedIds(reservationId, RegionType.OVERSEAS, common);

        jdbc.update("delete from terms where terms_type = 'OVERSEAS_TRAVEL'");
        assertInvalidAgreedIds(reservationId, RegionType.OVERSEAS, common);
        assertThat(savedTermIds(reservationId)).isEmpty();
    }

    @Test
    @DisplayName("이전 판·미래 판·없는 판과 예약 동의 대상이 아닌 판을 거절한다")
    void rejectsInvalidTermIds() {
        long reservationId = saveReservation(RegionType.DOMESTIC);
        List<Long> required = requiredIds(RegionType.DOMESTIC);
        for (Long invalidId : Arrays.asList(
                idOf(TermType.SERVICE, "시험 이전 판"),
                idOf(TermType.SERVICE, "시험 미래 판"),
                Long.MAX_VALUE,
                currentId(TermType.OVERSEAS_TRAVEL),
                currentId(TermType.PRIVACY_POLICY),
                currentId(TermType.DISPUTE_RESOLUTION),
                null)) {
            List<Long> requestIds = new ArrayList<>(required);
            requestIds.add(invalidId);
            assertInvalidAgreedIds(reservationId, RegionType.DOMESTIC, requestIds);
        }

        assertThat(savedTermIds(reservationId)).isEmpty();
    }

    @Test
    @DisplayName("예약 트랜잭션을 롤백하면 예약과 동의 기록이 함께 사라진다")
    void rollsBackWithReservation() {
        long reservationId = saveReservation(RegionType.DOMESTIC);
        List<Long> required = requiredIds(RegionType.DOMESTIC);
        termService.recordAgreements(reservationId, RegionType.DOMESTIC, required);
        assertThat(savedTermIds(reservationId)).containsExactlyInAnyOrderElementsOf(required);

        TestTransaction.flagForRollback();
        TestTransaction.end();

        assertThat(savedTermIds(reservationId)).isEmpty();
        assertThat(jdbc.queryForList("select id from reservation where id = ?", Long.class, reservationId)).isEmpty();
    }

    @Test
    @DisplayName("예약·가입 트랜잭션 밖에서는 약관 동의를 기록하지 않는다")
    void requiresExistingTransaction() {
        TestTransaction.flagForRollback();
        TestTransaction.end();

        assertThatThrownBy(() -> termService.recordAgreements(1L, RegionType.DOMESTIC, List.of()))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> termService.recordSignupAgreements(1L, List.of()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @Sql({"/content/fixtures.sql", "/content/signup-terms.sql"})
    @DisplayName("가입 필수 판과 선택한 마케팅 판을 회원 번호와 서버 시각으로 한 번씩 기록한다")
    void recordsSignupAgreements(boolean agreesToMarketing) {
        long memberId = saveMember();
        List<Long> agreedIds = new ArrayList<>(signupRequiredIds());
        if (agreesToMarketing) {
            agreedIds.add(currentId(TermType.MARKETING));
        }
        List<Long> requestIds = new ArrayList<>(agreedIds);
        requestIds.add(agreedIds.getLast());

        termService.recordSignupAgreements(memberId, requestIds);

        assertThat(jdbc.query("""
                select terms_id, reservation_id, agreed_at from terms_agreement where member_id = ?
                """, (rs, row) -> {
            assertThat(rs.getObject("reservation_id", Long.class)).isNull();
            assertThat(rs.getObject("agreed_at", OffsetDateTime.class).toInstant()).isEqualTo(FixedClockConfig.NOW);
            return rs.getLong("terms_id");
        }, memberId)).containsExactlyInAnyOrderElementsOf(agreedIds);
    }

    @Test
    @Sql({"/content/fixtures.sql", "/content/signup-terms.sql"})
    @DisplayName("가입에서 필수 판을 빠뜨리거나 예약용·이전·미래·없는 판을 보냈을 때 저장하지 않는다")
    void rejectsInvalidSignupAgreementIds() {
        long memberId = saveMember();
        List<Long> required = signupRequiredIds();
        for (long id : required) {
            assertInvalidAgreedIds(() -> termService.recordSignupAgreements(memberId, List.of(id)));
        }

        for (Long invalidId : Arrays.asList(
                currentId(TermType.PRIVACY_CONSENT),
                idOf(TermType.SIGNUP_PRIVACY_CONSENT, "시험 이전 판"),
                idOf(TermType.SIGNUP_PRIVACY_CONSENT, "시험 첫 시행 판"),
                idOf(TermType.SIGNUP_PRIVACY_CONSENT, "시험 미래 판"),
                Long.MAX_VALUE,
                null)) {
            List<Long> requestIds = new ArrayList<>(required);
            requestIds.add(invalidId);
            assertInvalidAgreedIds(() -> termService.recordSignupAgreements(memberId, requestIds));
        }

        assertThat(savedSignupTermIds(memberId)).isEmpty();
    }

    @Test
    @DisplayName("시행 중인 가입용 개인정보 동의 판이 없으면 가입 동의를 저장하지 않는다")
    void rejectsSignupWithoutEffectiveRequiredTerm() {
        long memberId = saveMember();

        assertInvalidAgreedIds(() -> termService.recordSignupAgreements(memberId, List.of(currentId(TermType.SERVICE))));

        assertThat(savedSignupTermIds(memberId)).isEmpty();
    }

    @Test
    @Sql({"/product/fixtures.sql", "/content/fixtures.sql", "/content/signup-terms.sql"})
    @DisplayName("예약에서 가입용 개인정보 동의 판이 포함된 제출을 거절한다")
    void rejectsSignupPrivacyConsentInReservation() {
        long reservationId = saveReservation(RegionType.DOMESTIC);
        List<Long> requestIds = new ArrayList<>(requiredIds(RegionType.DOMESTIC));
        requestIds.add(signupRequiredIds().getLast());

        assertInvalidAgreedIds(reservationId, RegionType.DOMESTIC, requestIds);

        assertThat(savedTermIds(reservationId)).isEmpty();
    }

    @Test
    @Sql({"/content/fixtures.sql", "/content/signup-terms.sql"})
    @DisplayName("가입 트랜잭션을 롤백하면 회원과 약관 동의 기록이 함께 사라진다")
    void rollsBackWithMember() {
        long memberId = saveMember();
        List<Long> required = signupRequiredIds();
        termService.recordSignupAgreements(memberId, required);
        assertThat(savedSignupTermIds(memberId)).containsExactlyInAnyOrderElementsOf(required);

        TestTransaction.flagForRollback();
        TestTransaction.end();

        assertThat(savedSignupTermIds(memberId)).isEmpty();
        assertThat(jdbc.queryForList("select id from member where id = ?", Long.class, memberId)).isEmpty();
    }

    private long saveMember() {
        return jdbc.queryForObject("insert into member (name, phone) values ('시험 회원', '01000000000') returning id", Long.class);
    }

    /** 상품 지역에 해당하는 시험 출발건의 예약을 실제 저장 메서드로 만든다. */
    private long saveReservation(RegionType region) {
        long departureId = jdbc.queryForObject("""
                select min(d.id)
                from travel_departure d join travel_product p on p.id = d.product_id
                where p.region_type = ?
                """, Long.class, region.name());
        return reservationService.saveReservation(new ReservationSaveCommand(
                "IE-261201-TERM01", departureId, PaymentPlan.FULL, "시험 예약자", "01000000000",
                "booker@example.test", 500000L, 100000L, FixedClockConfig.NOW.plusSeconds(3600), null, null, false,
                List.of(new Traveler(AgeType.ADULT, "시험 여행자", LocalDate.of(1990, 1, 1), Gender.FEMALE,
                        "01000000001", "traveler@example.test", 500000L)), 1));
    }

    /** 시험 신청에 필수인 세 판의 ID를 돌려준다. */
    private List<Long> requiredIds(RegionType region) {
        TermType travel = region == RegionType.DOMESTIC ? TermType.DOMESTIC_TRAVEL : TermType.OVERSEAS_TRAVEL;
        return List.of(currentId(TermType.SERVICE), currentId(TermType.PRIVACY_CONSENT), currentId(travel));
    }

    private List<Long> signupRequiredIds() {
        long privacyConsentId = idOf(TermType.SIGNUP_PRIVACY_CONSENT, "시험 같은 시각의 최신 판");
        return List.of(currentId(TermType.SERVICE), privacyConsentId);
    }

    /** 공통 시험 데이터의 현재 판 ID를 읽는다. */
    private long currentId(TermType type) {
        return idOf(type, "시험 현재 판");
    }

    /** 시험 약관의 특정 판 ID를 읽는다. */
    private long idOf(TermType type, String version) {
        return jdbc.queryForObject(
                "select id from terms where terms_type = ? and version = ?", Long.class, type.name(), version);
    }

    /** 예약에 실제로 기록된 약관 판 ID만 읽는다. */
    private List<Long> savedTermIds(long reservationId) {
        return jdbc.queryForList(
                "select terms_id from terms_agreement where reservation_id = ?", Long.class, reservationId);
    }

    private List<Long> savedSignupTermIds(long memberId) {
        return jdbc.queryForList("select terms_id from terms_agreement where member_id = ?", Long.class, memberId);
    }

    private void assertInvalidAgreedIds(long reservationId, RegionType region, List<Long> ids) {
        assertInvalidAgreedIds(() -> termService.recordAgreements(reservationId, region, ids));
    }

    /** API에서 400으로 보낼 약관 입력 오류인지 확인한다. */
    private void assertInvalidAgreedIds(ThrowingCallable recordAgreements) {
        assertThatThrownBy(recordAgreements)
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
                    assertThat(error.getFieldErrors()).singleElement()
                            .satisfies(field -> assertThat(field.field()).isEqualTo("agreedTermIds"));
                });
    }
}
