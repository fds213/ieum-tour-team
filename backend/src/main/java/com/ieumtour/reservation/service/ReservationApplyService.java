package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.content.service.SiteSettingService;
import com.ieumtour.content.service.TermService;
import com.ieumtour.member.service.MemberService;
import com.ieumtour.member.service.MemberService.LoginMember;
import com.ieumtour.member.service.MemberSessions;
import com.ieumtour.product.dto.SingleRoomOption;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.product.entity.Departure;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.entity.Product;
import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.entity.RegionType;
import com.ieumtour.product.service.DepartureSeatService;
import com.ieumtour.product.service.ProductErrorCode;
import com.ieumtour.product.service.ProductOptionService;
import com.ieumtour.reservation.dto.ReservationCreateRequest;
import com.ieumtour.reservation.dto.ReservationCreateRequest.ReservationOptionInput;
import com.ieumtour.reservation.dto.ReservationPriceResult;
import com.ieumtour.reservation.dto.ReservationSaveCommand;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.ReservationOption;
import com.ieumtour.reservation.repository.ReservationOptionRepository;
import com.ieumtour.reservation.repository.ReservationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ReservationApplyService {

    // 예약번호 뒤 6자리에 쓰는 글자. 헷갈리는 0·O·1·I를 뺐다(reservation.md 1.1)
    private static final String NO_CHARS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyMMdd");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<DepartureStatus> VISIBLE_DEPARTURE_STATUSES =
            Set.of(DepartureStatus.OPEN, DepartureStatus.GUARANTEED, DepartureStatus.CLOSED);

    private final DepartureSeatService departureSeatService;
    private final ReservationPriceCalculator priceCalculator;
    private final ReservationPaymentMethods methods;
    private final ReservationService reservationService;
    private final TermService termService;
    private final MemberService members;
    private final MemberSessions sessions;
    private final SiteSettingService siteSettingService;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    private final ReservationRepository reservationRepository;
    private final ReservationOptionRepository options;
    private final ProductOptionService productOptions;

    /** 신청 결과. Controller가 커밋 뒤 이 id로 조회 토큰을 발급하고, 예약번호를 응답에 담는다 */
    public record Applied(long reservationId, String reservationNo) { }

    /** 예약자 휴대폰 본인인증 결과를 확인한다(C-10). 외부 호출이 될 자리이므로 신청 트랜잭션과 좌석 점유 전에 부른다. */
    public void verifyBookerPhone(String bookerPhone) {
        // shortcut: 항상 통과, 인증 업체 확정 시 실제 확인으로 교체
    }

    /** 고객 예약 신청(C-10): 출발건 잠금 뒤 상품 재확인부터 첫 상태 이력까지 한 트랜잭션으로 처리한다 */
    @Transactional
    public Applied apply(ReservationCreateRequest request) {
        return apply(request, null);
    }

    /** 고객 예약 신청(C-10)과 인증한 회원 연결을 좌석·동의·첫 상태 이력과 한 트랜잭션으로 처리한다. */
    @Transactional
    public Applied apply(ReservationCreateRequest request, LoginMember login) {
        // 본문을 읽는 동안 로그아웃한 회원이면 출발건을 조회하거나 좌석을 잡지 않는다.
        if (login != null && !sessions.current(login)) {
            throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
        }
        // 오늘부터 보이는 출발건과 판매 중 상품만 좌석 잠금으로 넘긴다. 잠금 뒤 상품을 다시 읽어 최신 값으로 재확인한다.
        LocalDate preLockToday = Instant.now(clock).atZone(KoreaTime.ZONE).toLocalDate();
        Departure departure = reservationRepository.findDeparture(request.departureId());
        if (departure == null || !VISIBLE_DEPARTURE_STATUSES.contains(departure.getStatus())
                || departure.getDepartureDate().isBefore(preLockToday)) {
            throw new BusinessException(ProductErrorCode.DEPARTURE_NOT_FOUND);
        }
        Product product = departure.getProduct();
        checkProductOnSale(product);

        // 유아가 자리를 차지하는지는 사이트 설정을 따른다. 여기서 잡은 수를 예약에 저장해 환불·취소·행사취소에서 그대로 돌려준다(#356, #450)
        int adults = 0;
        int children = 0;
        int infants = 0;
        for (ReservationCreateRequest.TravelerInput traveler : request.travelers()) {
            switch (traveler.ageType()) {
                case ADULT -> adults++;
                case CHILD -> children++;
                case INFANT -> infants++;
            }
        }
        ReservationOptionInput selection = request.selectedOption(adults + children);
        int seats = reservationService.occupiedSeats(adults, children, infants);
        if (login != null) {
            // occupySeats는 잠금과 함께 마감·만석도 검사하므로 회원은 같은 행을 먼저 잠그고 인증을 확인한다.
            departureSeatService.lockDeparture(departure.getId());
            requireCurrentMember(login, clock.instant());
        }
        departureSeatService.occupySeats(departure.getId(), seats);

        // 출발건 잠금을 얻은 뒤 상품을 다시 읽어 공개·판매상태와 예약금 규칙을 최신 값으로 맞춘다(#396).
        reservationRepository.refreshProduct(product);
        checkProductOnSale(product);

        // 출발건 잠금 뒤 접수 시각 하나로 신청 마감·예약번호·첫 입금 시한과 결제 방식을 정한다.
        Instant requestedAt = Instant.now(clock);
        // 좌석 확보와 상품 재확인 중에 인증이 바뀌어도 잡은 좌석까지 되돌린다.
        if (login != null) {
            requireCurrentMember(login, requestedAt);
        }
        LocalDate today = requestedAt.atZone(KoreaTime.ZONE).toLocalDate();
        checkBeforeDeadline(departure, requestedAt, today);
        // DB에 저장할 때 반올림으로 신청 시각과 첫 입금 기한의 초가 어긋나지 않게 한다.
        requestedAt = requestedAt.truncatedTo(ChronoUnit.MICROS);
        int unpaidReleaseDays = siteSettingService.getUnpaidReleaseDays();

        // 성인이 포함됐는지 확인하고, 여행자 연령을 출발건 가격표와 대조한다.
        Map<AgeType, Long> unitPrices = departureSeatService.getUnitPrices(departure.getId());
        List<AgeType> ageTypes = request.travelers().stream()
                .map(ReservationCreateRequest.TravelerInput::ageType)
                .toList();
        if (!ageTypes.contains(AgeType.ADULT)) {
            throw BusinessException.invalidField("travelers", "성인이 1명 이상 있어야 합니다.");
        }
        ReservationApplyRule.checkAgeTypes(ageTypes, unitPrices.keySet());

        // 3. 연령별 인원을 세고 서버가 금액을 계산한다
        Map<AgeType, Integer> paxCounts = new EnumMap<>(AgeType.class);
        for (AgeType ageType : ageTypes) {
            paxCounts.merge(ageType, 1, Integer::sum);
        }
        SingleRoomOption option = selection == null ? null : findSelectedOption(product.getId(), selection);
        long optionAmount = option == null ? 0 : option.price() * selection.qty();
        ReservationPriceResult price = priceCalculator.calculate(
                unitPrices, paxCounts, product.getDepositType(), product.getDepositAmount(),
                product.getDepositRate(), optionAmount);

        // 화면이 본 총액과 다르면 409 RESERVATION_PRICE_CHANGED
        priceCalculator.verifyExpectedTotal(price.totalAmount(), request.expectedTotalAmount().longValueExact());

        if (request.paymentPlan() == PaymentPlan.DEPOSIT) {
            if (request.expectedDepositAmount() == null) {
                throw BusinessException.invalidField("expectedDepositAmount", "예약금을 확인해 주세요.");
            }
            // 화면이 본 예약금과 다르면 결제 방식 허용 여부보다 먼저 409 가격 변경을 알린다
            if (request.expectedDepositAmount().longValueExact() != price.depositAmount()) {
                throw new BusinessException(ReservationErrorCode.RESERVATION_PRICE_CHANGED);
            }
            // 예약금이 총액 이상이면 나눠 낼 잔금이 없다
            if (price.depositAmount() >= price.totalAmount()) {
                throw BusinessException.invalidField("paymentPlan", "이 인원은 전액 결제만 할 수 있습니다.");
            }
            // 잔금 기한이 첫 입금 기한보다 늦지 않으면 예약금 방식을 고를 수 없다
            if (!ReservationPaymentRule.canPayByDeposit(requestedAt, departure.getDepartureDate(),
                    product.getBalanceDueDays(), unpaidReleaseDays)) {
                throw BusinessException.invalidField("paymentPlan", "이 출발일은 전액 결제만 할 수 있습니다.");
            }
            // 가격이 바뀌지 않았을 때만 신청 시점의 국내 전액 결제 기준과 비교한다.
            if (product.getRegionType() == RegionType.DOMESTIC) {
                OptionalLong limit = siteSettingService.getDomesticFullPaymentLimitAmount();
                if (limit.isPresent() && price.totalAmount() <= limit.getAsLong()) {
                    throw BusinessException.invalidField("paymentPlan", "예약 총액이 기준 금액 이하여서 전액 결제만 가능합니다.");
                }
            }
        }

        PaymentMethod method = PaymentMethod.valueOf(request.paymentMethod());
        methods.check(method, request.paymentPlan(), price, request.cashReceiptRequested());

        // 4. 입금 기한을 정하고 예약·여행자를 저장한다
        LocalDate departureDate = departure.getDepartureDate();
        Instant depositDueAt = ReservationPaymentRule.depositDueAt(requestedAt, departureDate, unpaidReleaseDays);
        Instant balanceDueAt = request.paymentPlan() == PaymentPlan.DEPOSIT
                ? ReservationPaymentRule.balanceDueAt(departureDate, product.getBalanceDueDays())
                : null;

        // 여행자마다 계산에 쓴 1인 가격을 붙인다(가격 스냅샷)
        List<ReservationSaveCommand.Traveler> travelers = request.travelers().stream()
                .map(t -> new ReservationSaveCommand.Traveler(
                        t.ageType(), t.name(), t.birthDate(), t.gender(), t.phone(), t.email(),
                        price.unitPrices().get(t.ageType())))
                .toList();

        // shortcut: 예약번호가 겹치면(하루 32^6가지 중) UK 제약으로 커밋이 실패한다. 신청이 많아지면 다시 만들어 저장하게 바꾼다
        String reservationNo = newReservationNo(today);
        long reservationId = reservationService.saveReservation(new ReservationSaveCommand(
                reservationNo, departure.getId(), request.paymentPlan(),
                request.bookerName(), request.bookerPhone(), request.bookerEmail(),
                price.totalAmount(), price.depositAmount(), depositDueAt, balanceDueAt,
                request.customerRequest(), request.cashReceiptRequested(), travelers, seats), requestedAt,
                login == null ? null : login.id(), method);
        if (option != null) {
            options.save(new ReservationOption(reservationId, option.optionId(), option.name(), selection.qty(), option.price()));
        }

        // 5. 예약 ID가 필요하므로 저장 직후 같은 트랜잭션에서 약관 동의를 확인하고 기록한다.
        termService.recordAgreements(reservationId, product.getRegionType(), request.agreedTermIds());

        // 6. 첫 상태 이력
        reservationService.saveInitialStatusHistory(reservationId);
        long firstAmount = request.paymentPlan() == PaymentPlan.FULL ? price.totalAmount() : price.depositAmount();
        events.publishEvent(new ReservationAlimtalkMessage(ReservationAlimtalkMessage.Type.REQUESTED,
                request.bookerPhone(), reservationNo, firstAmount, depositDueAt));
        return new Applied(reservationId, reservationNo);
    }
    /** 잠긴 출발건에 연결된 상품의 공개 옵션을 읽고 신청 당시 단가를 검증한다. */
    private SingleRoomOption findSelectedOption(long productId, ReservationOptionInput selection) {
        SingleRoomOption option = productOptions.findSingleRoomOption(productId)
                .filter(candidate -> candidate.optionId() == selection.optionId())
                .orElseThrow(() -> BusinessException.invalidField("options", "현재 선택할 수 없는 1인실 옵션입니다."));
        if (option.price() < 0 || option.price() > 100_000_000L) {
            throw new IllegalStateException("예약에 적용할 1인실 옵션 단가가 범위를 벗어났습니다.");
        }
        return option;
    }

    /** 로그인 기한, DB의 회원 상태와 판 번호, 세션에 남은 처음 인증을 함께 확인한다. */
    private void requireCurrentMember(LoginMember login, Instant now) {
        if (!login.validAt(now) || members.active(login).isEmpty() || !sessions.current(login)) {
            throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
        }
    }

    /** 상품이 판매 중이면서 공개 상태인지 확인한다. 아니면 DEPARTURE_NOT_FOUND로 거절한다. */
    private void checkProductOnSale(Product product) {
        if (product.getStatus() != ProductStatus.ON_SALE || !product.isVisible()) {
            throw new BusinessException(ProductErrorCode.DEPARTURE_NOT_FOUND);
        }
    }

    /** 잠금 뒤 확정한 접수 시각과 한국 날짜 기준으로 출발일·마감일시 전인지 다시 확인한다(DepartureSeatService.isBookable과 같은 기준). */
    private static void checkBeforeDeadline(Departure departure, Instant requestedAt, LocalDate today) {
        boolean notDeparted = !departure.getDepartureDate().isBefore(today);
        boolean beforeDeadline = departure.getBookingDeadline() != null
                ? requestedAt.isBefore(departure.getBookingDeadline())
                : today.isBefore(departure.getDepartureDate());
        if (!notDeparted || !beforeDeadline) {
            throw new BusinessException(ProductErrorCode.DEPARTURE_NOT_BOOKABLE);
        }
    }

    /** 예약번호 IE-YYMMDD-XXXXXX를 만든다(reservation.md 1.1) */
    private String newReservationNo(LocalDate today) {
        StringBuilder no = new StringBuilder("IE-").append(today.format(NO_DATE)).append('-');
        for (int i = 0; i < 6; i++) {
            no.append(NO_CHARS.charAt(RANDOM.nextInt(NO_CHARS.length())));
        }
        return no.toString();
    }
}
