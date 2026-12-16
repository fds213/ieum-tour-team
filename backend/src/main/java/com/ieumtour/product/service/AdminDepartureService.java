package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.product.dto.AdminDeparture;
import com.ieumtour.product.dto.AdminDepartureBulkRequest;
import com.ieumtour.product.dto.AdminDepartureBulkResponse;
import com.ieumtour.product.dto.AdminDepartureCancelRequest;
import com.ieumtour.product.dto.AdminDepartureCancelResult;
import com.ieumtour.product.dto.AdminDepartureListItem;
import com.ieumtour.product.dto.AdminDeparturePrice;
import com.ieumtour.product.dto.AdminDepartureSaveRequest;
import com.ieumtour.product.dto.AdminDepartureSaveResponse;
import com.ieumtour.product.dto.AdminDepartureStatusRequest;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.product.entity.Departure;
import com.ieumtour.product.entity.DeparturePrice;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.entity.Product;
import com.ieumtour.product.repository.DeparturePriceRepository;
import com.ieumtour.product.repository.DepartureRepository;
import com.ieumtour.product.repository.ProductRepository;
import com.ieumtour.reservation.dto.ReservationDepartureCancelResult;
import com.ieumtour.reservation.entity.Refund.ReasonType;
import com.ieumtour.reservation.service.ReservationService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 관리자 출발일 관리(A-20·A-21) 조회 (docs/api/product.md 3장). 상태·상품 노출과 상관없이 모두 다룬다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminDepartureService {

    private final ProductRepository productRepository;
    private final DepartureRepository departureRepository;
    private final DeparturePriceRepository departurePriceRepository;
    private final TransactionTemplate transactionTemplate;
    private final ReservationService reservationService;
    private final Clock clock;

    /** A-20에서 바꿀 수 있는 상태. 행사취소는 A-24로만 한다. */
    private static final Set<DepartureStatus> CHANGEABLE_TARGETS =
            EnumSet.of(DepartureStatus.OPEN, DepartureStatus.GUARANTEED, DepartureStatus.CLOSED);

    /** A-24 행사취소 사유. 직접 취소에 쓰는 고객 사정·기타는 받지 않는다. */
    private static final Set<ReasonType> CANCEL_REASONS = EnumSet.of(ReasonType.MIN_PAX_NOT_MET, ReasonType.AGENCY);

    /**
     * 한 상품의 한 달 치 출발건(A-20 목록·달력). statuses가 비면 모두, 있으면 그 상태만(지난 모객중·출발확정·예약마감은 DEPARTED로 보고 거른다).
     * 쿼리는 상품 확인·출발건·예약 가능 번호·성인 가격 네 번만 나간다.
     */
    public List<AdminDepartureListItem> getDepartures(long productId, YearMonth month, List<DepartureStatus> statuses) {
        // ① 상품이 없으면 404
        if (!productRepository.existsById(productId)) {
            throw new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND);
        }
        LocalDate today = LocalDate.now(clock);
        Instant now = Instant.now(clock);

        // ② 그 달 출발건 전부
        List<Departure> departures =
                departureRepository.findAllInRange(productId, month.atDay(1), month.atEndOfMonth());
        if (departures.isEmpty()) {
            return List.of();
        }
        List<Long> departureIds = departures.stream().map(Departure::getId).toList();

        // ③ 예약 가능한 번호, ④ 성인 가격 — 각각 한 번에
        Set<Long> bookableIds = new HashSet<>(departureRepository.findBookableIds(departureIds, today, now));
        Map<Long, Long> adultPrices = findAdultPrices(departureIds);

        // ⑤ 화면에 보일 상태(statusOn)로 거르기, ⑥ 한 줄씩 옮기기
        return departures.stream()
                .filter(departure -> statuses == null || statuses.isEmpty()
                        || statuses.contains(statusOn(departure, today)))
                .map(departure -> new AdminDepartureListItem(
                        departure.getId(),
                        departure.getDepartureCode(),
                        departure.getDepartureDate(),
                        departure.getReturnDate(),
                        departure.getStartTime(),
                        departure.getFlightInfo(),
                        statusOn(departure, today),
                        departure.getReservedPax(),
                        departure.getMinPax(),
                        departure.getMaxPax(),
                        departure.remainingPax(),
                        bookableIds.contains(departure.getId()),
                        adultPrices.get(departure.getId()),
                        KoreaTime.toApi(departure.getBookingDeadline())))
                .toList();
    }

    /** 출발건 하나(A-21 수정 양식). 상태와 상관없이 읽는다. 없으면 DEPARTURE_NOT_FOUND. */
    public AdminDeparture getDeparture(long id) {
        Departure departure = departureRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.DEPARTURE_NOT_FOUND));
        LocalDate today = LocalDate.now(clock);
        boolean bookable = !departureRepository.findBookableIds(List.of(id), today, Instant.now(clock)).isEmpty();
        Product product = departure.getProduct();   // 지연 로딩 — 트랜잭션 안이라 여기서 한 번 읽는다

        List<AdminDeparturePrice> prices = departurePriceRepository.findByDepartureIdIn(List.of(id)).stream()
                .sorted(Comparator.comparing(DeparturePrice::getAgeType))
                .map(price -> new AdminDeparturePrice(
                        price.getAgeType(), price.getPrice(), price.getListPrice(), price.getAgeRuleText()))
                .toList();

        return new AdminDeparture(
                departure.getId(),
                product.getId(),
                product.getProductCode(),
                product.getName(),
                departure.getDepartureCode(),
                departure.getDepartureDate(),
                departure.getReturnDate(),
                departure.getStartTime(),
                departure.getDeparturePlace(),
                departure.getFlightInfo(),
                departure.getMinPax(),
                departure.getMaxPax(),
                departure.getReservedPax(),
                departure.remainingPax(),
                bookable,
                KoreaTime.toApi(departure.getBookingDeadline()),
                statusOn(departure, today),
                departure.getAdminNote(),
                prices,
                KoreaTime.toApi(departure.getCreatedAt()),
                KoreaTime.toApi(departure.getUpdatedAt()));
    }

    /**
     * 출발건 상태 바꾸기(A-20). 잠가 읽은 뒤 확인하고 바꾼다 — 두 관리자가 동시에 눌러도 한 사람만 바꾼다.
     * 출발일이 지났거나, 지금 상태가 fromStatus와 다르거나, 그 방향으로 갈 수 없으면 DEPARTURE_INVALID_STATUS.
     * 이 API로 바꿀 수 없는 상태(준비중·행사취소·출발완료)를 보내면 잠그기 전에 400과 칸 이름 status(#188 후속).
     */
    @Transactional
    public void changeStatus(long id, AdminDepartureStatusRequest request) {
        if (!CHANGEABLE_TARGETS.contains(request.status())) {
            throw BusinessException.invalidField("status", "모객중·출발확정·예약마감으로만 바꿀 수 있습니다.");
        }

        // ① 잠가 읽기 — 같은 출발건을 바꾸려는 다른 트랜잭션은 여기서 기다린다
        Departure departure = departureRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.DEPARTURE_NOT_FOUND));

        // ② 확인 세 가지
        boolean departed = departure.getDepartureDate().isBefore(LocalDate.now(clock));
        boolean sameAsSeen = departure.getStatus() == request.fromStatus();
        boolean allowed = departure.getStatus().canChangeTo(request.status());
        if (departed || !sameAsSeen || !allowed) {
            throw new BusinessException(ProductErrorCode.DEPARTURE_INVALID_STATUS);
        }

        // ③ 바꾸기 — save 없이 트랜잭션이 끝날 때 UPDATE가 나간다(변경 감지)
        departure.changeStatus(request.status());
    }

    /**
     * 출발건 행사취소(A-24). 출발건을 잠가 상태·출발일을 보고, 담당자가 입력한 날짜가 출발일과 같을 때만 행사취소로 바꾼다.
     * 지금 상태가 fromStatus와 다르거나, 이미 행사취소했거나, 출발일이 오늘보다 앞이면 DEPARTURE_INVALID_STATUS(당일은 된다).
     */
    @Transactional
    public AdminDepartureCancelResult cancel(long id, AdminDepartureCancelRequest request, long adminId) {
        // ① 입력 형식 — 잠그기 전에 400
        if (!CANCEL_REASONS.contains(request.reasonType())) {
            throw BusinessException.invalidField("reasonType", "인원 미달이나 여행사 사정만 고를 수 있습니다.");
        }
        LocalDate confirmationDate = parseConfirmationDate(request.confirmationDate());

        // ② 잠가 읽기 — 같은 출발건의 예약 신청·상태 바꾸기는 여기서 기다린다(잠금 순서: 출발건 → 예약)
        Departure departure = departureRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.DEPARTURE_NOT_FOUND));

        // ③ 상태 확인 — 행사취소는 A-20의 canChangeTo와 따로 본다(준비중에서도 된다)
        boolean departed = departure.getDepartureDate().isBefore(LocalDate.now(clock));
        boolean sameAsSeen = departure.getStatus() == request.fromStatus();
        boolean cancelled = departure.getStatus() == DepartureStatus.CANCELLED;
        if (departed || !sameAsSeen || cancelled) {
            throw new BusinessException(ProductErrorCode.DEPARTURE_INVALID_STATUS);
        }

        // ④ 담당자가 입력한 날짜가 잠근 출발일과 같은지
        if (!confirmationDate.isEqual(departure.getDepartureDate())) {
            throw BusinessException.invalidField("confirmationDate", "출발일과 같은 날짜를 입력해 주세요.");
        }

        // ⑤ 행사취소로 바꾸고 소속 예약을 일괄 취소한다 — 예약 쪽이 예외를 던지면 출발건 변경도 함께 되돌아간다
        departure.changeStatus(DepartureStatus.CANCELLED);
        ReservationDepartureCancelResult result = reservationService.cancelForDeparture(id, request.reasonType(), adminId);
        return new AdminDepartureCancelResult(departure.getId(), departure.getStatus(),
                result.cancelledReservationCount(), result.pendingRefundCount());
    }

    /** A-24 확인 날짜 글을 날짜로 바꾼다. 형식이 틀리면 칸 이름 confirmationDate로 400. */
    private static LocalDate parseConfirmationDate(String text) {
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw BusinessException.invalidField("confirmationDate", "출발일을 YYYY-MM-DD 모양으로 입력해 주세요.");
        }
    }

    /**
     * 출발일 등록(A-21). 출발건과 가격을 한 트랜잭션에 저장한다 — 하나라도 실패하면 아무것도 남지 않는다.
     * 마감일시를 비우면 출발 3일 전 23:59:59(한국 시간). 최대 인원을 비우면 인원 제한 없음.
     */
    @Transactional
    public AdminDepartureSaveResponse create(AdminDepartureSaveRequest request, long adminId) {
        // ① 상품 — 등록에서는 꼭 있어야 한다(수정은 받지 않으므로 DTO에 @NotNull을 두지 않았다)
        if (request.productId() == null) {
            throw BusinessException.invalidField("productId", "상품을 골라 주세요.");
        }
        Product product = productRepository.findById(request.productId())
                .orElseThrow(() -> new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND));

        // ② 칸끼리 견주는 검사
        validate(request, "");

        // ③ 출발건 저장 → ④ 가격 줄을 한 번에 저장
        Departure departure = departureRepository.save(Departure.register(product, toInfo(request), adminId));
        departurePriceRepository.saveAll(request.prices().stream()
                .map(price -> DeparturePrice.of(
                        departure, price.ageType(), price.won(), price.listWon(), price.ageRuleText()))
                .toList());
        return new AdminDepartureSaveResponse(departure.getId());
    }

    /**
     * 출발일 수정(A-21). 좌석 메서드와 같은 줄을 저장하므로 잠가 읽는다 — 그사이 바뀐 예약 인원을 옛 값으로 덮지 않게.
     * 정원은 줄일 때만 예약 인원과 견준다(정원을 넘겨 받은 출발건도 그대로 두거나 늘릴 수 있게). 비어 있던(제한 없음) 정원에
     * 숫자를 넣는 것도 줄이는 것으로 본다(#110 (가)). 정원을 비우는 것은 늘리는 것이라 보지 않는다. 가격은 통째로 바꾼다.
     */
    @Transactional
    public void update(long id, AdminDepartureSaveRequest request, long adminId) {
        // ① 잠가 읽기
        Departure departure = departureRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.DEPARTURE_NOT_FOUND));

        // ② 고칠 수 있는 출발건인가 — 행사취소·지난 출발건, 출발 당일의 날짜 변경은 409
        LocalDate today = LocalDate.now(clock);
        boolean cancelled = departure.getStatus() == DepartureStatus.CANCELLED;
        boolean past = departure.getDepartureDate().isBefore(today);
        // 당일치기는 그날 여행완료할 수 있어, 날짜를 미루면 귀국일이 미래인 여행완료 예약이 남는다(#382)
        boolean sameDayDateChange = departure.getDepartureDate().isEqual(today)
                && (!request.departureDate().isEqual(departure.getDepartureDate())
                        || !request.returnDate().isEqual(departure.getReturnDate()));
        if (cancelled || past || sameDayDateChange) {
            throw new BusinessException(ProductErrorCode.DEPARTURE_NOT_EDITABLE);
        }

        // ③ 입력 검사(등록과 같다, productId는 보지 않는다)
        validate(request, "");

        // ④ 정원은 줄일 때만
        boolean shrinking = request.maxPeople() != null
                && (departure.getMaxPax() == null || request.maxPeople() < departure.getMaxPax());
        if (shrinking && request.maxPeople() < departure.getReservedPax()) {
            throw new BusinessException(ProductErrorCode.DEPARTURE_MAX_PAX_TOO_SMALL);
        }

        // ⑤ 칸 바꾸기(상태·예약 인원은 그대로) → ⑥ 가격 통째로 바꾸기
        departure.update(toInfo(request), adminId);
        departurePriceRepository.deleteAllOfDeparture(id);
        departurePriceRepository.saveAll(request.prices().stream()
                .map(price -> DeparturePrice.of(
                        departure, price.ageType(), price.won(), price.listWon(), price.ageRuleText()))
                .toList());
    }

    /**
     * 출발일 일괄 등록(A-22). 모두 만들거나 하나도 만들지 않는다. 같은 요청 키가 다시 오면 요청 지문을 견줘
     * 같으면 처음 만든 번호를, 다르면 409를 돌려준다. 같은 키가 동시에 와서 늦은 쪽이 (요청 키, 줄 번호) 유일 제약에
     * 걸리면 그 트랜잭션을 되돌린 뒤 새 트랜잭션에서 먼저 만든 결과와 견준다 — 그래서 이 메서드는 트랜잭션을 직접 연다.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public AdminDepartureBulkResponse createBulk(AdminDepartureBulkRequest request, long adminId) {
        try {
            return transactionTemplate.execute(status -> saveBulk(request, adminId));
        } catch (DataIntegrityViolationException e) {
            String requestHash = fingerprint(request);
            return transactionTemplate.execute(status -> findBulkResult(request.requestId(), requestHash))
                    .orElseThrow(() -> e);
        }
    }

    /** 일괄 등록 한 번(트랜잭션 안): 상품 확인 → 같은 키 확인 → 줄마다 검사 → 출발건·가격 저장. */
    private AdminDepartureBulkResponse saveBulk(AdminDepartureBulkRequest request, long adminId) {
        // ① 상품
        Product product = productRepository.findById(request.productId())
                .orElseThrow(() -> new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND));

        // ② 같은 키로 이미 만들었으면 지문만 견준다. 오늘 날짜를 보는 검사보다 먼저 해야 자정을 넘긴 재시도도 처음 번호를 받는다
        String requestHash = fingerprint(request);
        Optional<AdminDepartureBulkResponse> existing = findBulkResult(request.requestId(), requestHash);
        if (existing.isPresent()) {
            return existing.get();
        }

        // ③ 줄마다 A-21과 같은 검사(칸 이름은 departures[i].…)
        List<AdminDepartureSaveRequest> rows = request.departures();
        for (int i = 0; i < rows.size(); i++) {
            validate(rows.get(i), "departures[" + i + "].");
        }

        // ④ 출발건을 한 번에 저장 → ⑤ 가격 줄을 한 번에 저장
        boolean openNow = Boolean.TRUE.equals(request.openNow());
        List<Departure> departures = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Departure departure = Departure.register(product, toInfo(rows.get(i)), adminId);
            if (openNow) {
                departure.changeStatus(DepartureStatus.OPEN);
            }
            departure.markBulk(request.requestId(), i, requestHash);
            departures.add(departure);
        }
        departureRepository.saveAll(departures);
        List<DeparturePrice> prices = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Departure departure = departures.get(i);
            rows.get(i).prices().forEach(price -> prices.add(DeparturePrice.of(
                    departure, price.ageType(), price.won(), price.listWon(), price.ageRuleText())));
        }
        departurePriceRepository.saveAll(prices);
        return new AdminDepartureBulkResponse(departures.stream().map(Departure::getId).toList());
    }

    /** 같은 요청 키로 만든 출발건이 있으면 그 번호들을, 지문이 다르면 409를 낸다. 없으면 빈 값. */
    private Optional<AdminDepartureBulkResponse> findBulkResult(UUID requestId, String requestHash) {
        List<Departure> saved = departureRepository.findByBulkRequestIdOrderByBulkSeqAsc(requestId);
        if (saved.isEmpty()) {
            return Optional.empty();
        }
        if (!saved.getFirst().getBulkRequestHash().equals(requestHash)) {
            throw new BusinessException(ProductErrorCode.DEPARTURE_BULK_REQUEST_MISMATCH);
        }
        return Optional.of(new AdminDepartureBulkResponse(saved.stream().map(Departure::getId).toList()));
    }

    /**
     * 요청 지문: 검사·정리를 마친 요청 전체(상품, openNow, 줄마다 저장할 칸과 가격 — 가격은 연령 순)의 SHA-256(16진 64자).
     * 요청 키와 줄의 productId는 넣지 않는다. 글은 길이를 앞에 붙여 이어서 칸 경계가 섞이지 않게 한다.
     * 마감일시는 기본값을 채운 Instant로 넣어, 같은 순간을 다른 시간대로 적어도 같은 지문이 된다.
     */
    private static String fingerprint(AdminDepartureBulkRequest request) {
        StringBuilder text = new StringBuilder();
        appendPart(text, request.productId());
        appendPart(text, Boolean.TRUE.equals(request.openNow()));
        for (AdminDepartureSaveRequest row : request.departures()) {
            Departure.Info info = toInfo(row);
            appendPart(text, info.departureCode());
            appendPart(text, info.departureDate());
            appendPart(text, info.returnDate());
            appendPart(text, info.startTime());
            appendPart(text, info.departurePlace());
            appendPart(text, info.flightInfo());
            appendPart(text, info.minPax());
            appendPart(text, info.maxPax());
            appendPart(text, info.bookingDeadline());
            appendPart(text, info.adminNote());
            appendPart(text, row.prices().size());
            row.prices().stream()
                    .sorted(Comparator.comparing(AdminDepartureSaveRequest.Price::ageType))
                    .forEach(price -> {
                        appendPart(text, price.ageType());
                        appendPart(text, price.won());
                        appendPart(text, price.listWon());
                        appendPart(text, price.ageRuleText());
                    });
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 쓸 수 없다", e);
        }
    }

    /** 지문 글에 값 하나를 붙인다: 비면 {@code ~;}, 있으면 {@code 길이:값;}. */
    private static void appendPart(StringBuilder text, Object value) {
        if (value == null) {
            text.append("~;");
            return;
        }
        String part = value.toString();
        text.append(part.length()).append(':').append(part).append(';');
    }

    /**
     * 칸 하나로는 알 수 없는 입력 검사(product.md A-21 「입력 검사」). 어기면 400과 그 칸 이름.
     * fieldPrefix는 칸 이름 앞에 붙인다 — 일괄 등록(A-22)은 {@code departures[3].}, 개별 등록·수정은 빈 문자열.
     */
    private void validate(AdminDepartureSaveRequest request, String fieldPrefix) {
        if (request.returnDate().isBefore(request.departureDate())) {
            throw BusinessException.invalidField(fieldPrefix + "returnDate", "귀국일은 출발일과 같거나 뒤여야 합니다.");
        }
        if (request.departureDate().isBefore(LocalDate.now(clock))) {
            throw BusinessException.invalidField(fieldPrefix + "departureDate", "지난 날짜에는 출발건을 만들 수 없습니다.");
        }
        if (request.maxPeople() != null && request.maxPeople() < request.minPeople()) {
            throw BusinessException.invalidField(fieldPrefix + "maxPax", "최대 인원은 최소 인원보다 작을 수 없습니다.");
        }
        Instant departureStart = request.departureDate().atStartOfDay(KoreaTime.ZONE).toInstant();
        if (request.bookingDeadline() != null && !request.bookingDeadline().toInstant().isBefore(departureStart)) {
            throw BusinessException.invalidField(fieldPrefix + "bookingDeadline", "예약 마감은 출발일 0시보다 앞이어야 합니다.");
        }

        // 가격: 성인 하나, 같은 연령 두 번 없음, 정가 > 판매가
        List<AdminDepartureSaveRequest.Price> prices = request.prices();
        long adults = prices.stream().filter(price -> price.ageType() == AgeType.ADULT).count();
        if (adults != 1) {
            throw BusinessException.invalidField(fieldPrefix + "prices", "성인 가격을 꼭 하나 넣어 주세요.");
        }
        if (prices.stream().map(AdminDepartureSaveRequest.Price::ageType).distinct().count() != prices.size()) {
            throw BusinessException.invalidField(fieldPrefix + "prices", "같은 연령의 가격이 두 번 있습니다.");
        }
        for (int i = 0; i < prices.size(); i++) {
            AdminDepartureSaveRequest.Price price = prices.get(i);
            if (price.listWon() != null && price.listWon() <= price.won()) {
                throw BusinessException.invalidField(
                        fieldPrefix + "prices[" + i + "].listPrice", "정가는 판매가보다 커야 합니다. 할인이 없으면 비워 주세요.");
            }
        }
    }

    /** 요청을 엔티티 칸 묶음으로 바꾸며 기본값을 채운다. */
    private static Departure.Info toInfo(AdminDepartureSaveRequest request) {
        Instant deadline = request.bookingDeadline() != null
                ? request.bookingDeadline().toInstant()
                : request.departureDate().minusDays(3).atTime(LocalTime.of(23, 59, 59)).atZone(KoreaTime.ZONE).toInstant();
        return new Departure.Info(
                request.departureCode(),
                request.departureDate(),
                request.returnDate(),
                request.startTime(),
                request.departurePlace(),
                request.flightInfo(),
                request.minPeople(),
                request.maxPeople(),
                deadline,
                request.adminNote());
    }

    /**
     * 화면에 보일 상태: 출발일이 오늘보다 앞이고 모객중·출발확정·예약마감이면 DEPARTED(#93 리뷰 (가)).
     * 준비중·행사취소는 출발일이 지나도 칸 값 그대로 — 떠난 적이 없다.
     */
    private static DepartureStatus statusOn(Departure departure, LocalDate today) {
        boolean past = departure.getDepartureDate().isBefore(today);
        boolean ran = EnumSet.of(DepartureStatus.OPEN, DepartureStatus.GUARANTEED, DepartureStatus.CLOSED)
                .contains(departure.getStatus());
        return past && ran ? DepartureStatus.DEPARTED : departure.getStatus();
    }

    /** 출발건마다 성인 1인 가격. 출발건마다 ADULT 행은 꼭 있다(erd.md 3.6). */
    private Map<Long, Long> findAdultPrices(List<Long> departureIds) {
        return departurePriceRepository.findByDepartureIdIn(departureIds).stream()
                .filter(price -> price.getAgeType() == AgeType.ADULT)
                .collect(Collectors.toMap(price -> price.getDeparture().getId(), DeparturePrice::getPrice));
    }
}
