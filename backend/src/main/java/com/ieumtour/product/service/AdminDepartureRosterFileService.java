package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.product.dto.DepartureRosterFileRow;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.product.entity.Departure;
import com.ieumtour.product.entity.ProductItinerary;
import com.ieumtour.product.repository.DepartureRepository;
import com.ieumtour.product.repository.DepartureRosterRepository;
import com.ieumtour.product.repository.ProductItineraryRepository;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.entity.ReservationTraveler.Gender;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** A-25 명단 파일. 출발건과 여행자, 일정을 A-23처럼 한 시점의 자료로 읽는다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdminDepartureRosterFileService {

    private static final Map<ReservationStatus, String> STATUS = Map.of(
            ReservationStatus.REQUESTED, "예약접수", ReservationStatus.CONFIRMED, "예약확정",
            ReservationStatus.CANCEL_REQUESTED, "취소요청", ReservationStatus.COMPLETED, "여행완료");
    private static final Map<AgeType, String> AGE = Map.of(
            AgeType.ADULT, "성인", AgeType.CHILD, "아동", AgeType.INFANT, "유아");
    private static final Map<Gender, String> GENDER = Map.of(Gender.MALE, "남", Gender.FEMALE, "여");

    private final DepartureRepository departureRepository;
    private final DepartureRosterRepository rosterRepository;
    private final ProductItineraryRepository itineraryRepository;
    private final Clock clock;

    /** 줄 수는 머리글을 뺀 여행자 수다. */
    public record RosterFile(String filename, byte[] content, int rowCount) {}

    /** 출발건 하나의 명단을 메모리에서 만든다. 상품코드는 파일 이름에서만 다듬는다. */
    public RosterFile createFile(long id, String format) throws IOException {
        Departure departure = departureRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.DEPARTURE_NOT_FOUND));
        String code = departure.getProduct().getProductCode().replaceAll("[^a-zA-Z0-9\\p{IsHangul}_-]", "_");
        String day = departure.getDepartureDate().format(DateTimeFormatter.BASIC_ISO_DATE);
        String filename = "명단_" + code + "_" + day + "." + format;
        var travelers = rosterRepository.findFileTravelers(id, AdminDepartureRosterService.INACTIVE);
        if (format.equals("csv")) {
            var csv = new DepartureRosterCsv();
            writeRoster(travelers, csv::addRow);
            return new RosterFile(filename, csv.bytes(), travelers.size());
        }
        return new RosterFile(filename, workbook(departure, travelers), travelers.size());
    }

    /** 두 형식에 같은 13칸을 쓰고 일행 수를 돌려준다. 같은 예약의 여행자는 조회 순서상 붙어 있다. */
    private static int writeRoster(List<DepartureRosterFileRow> travelers, Consumer<Object[]> write) {
        write.accept(new Object[]{"번호", "일행", "예약상태", "이름", "구분", "생년월일", "성별",
                "휴대폰", "예약자", "예약자 휴대폰", "요청사항", "객실", "1인실"});
        int group = 0;
        for (int i = 0; i < travelers.size(); i++) {
            var t = travelers.get(i);
            if (i == 0 || travelers.get(i - 1).reservationId() != t.reservationId()) {
                group++;
            }
            write.accept(new Object[]{i + 1, group, STATUS.get(t.status()), t.name(), AGE.get(t.ageType()),
                    t.birthDate(), GENDER.get(t.gender()), phone(t.phone()), t.bookerName(),
                    phone(t.bookerPhone()), t.customerRequest(), null, t.singleRoomQty()});
        }
        return group;
    }

    /** 10자리와 11자리 모두 앞 3자리와 뒤 4자리를 하이픈으로 나눈다. */
    private static String phone(String digits) {
        if (digits == null) return null;
        int end = digits.length() - 4;
        return digits.substring(0, 3) + "-" + digits.substring(3, end) + "-" + digits.substring(end);
    }

    /** 임시 파일을 쓰지 않는 XSSFWorkbook으로 명단과 출발·숙소 시트를 만든다. */
    private byte[] workbook(Departure departure, List<DepartureRosterFileRow> travelers) throws IOException {
        try (var book = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            CellStyle date = book.createCellStyle();
            date.setDataFormat(book.createDataFormat().getFormat("yyyy-mm-dd"));
            Sheet roster = book.createSheet("명단");
            roster.createFreezePane(0, 1);
            widths(roster, 8, 8, 14, 16, 9, 15, 8, 18, 16, 18, 42, 16, 10);
            int groups = writeRoster(travelers, values -> append(roster, date, values));

            Sheet info = book.createSheet("출발·숙소");
            widths(info, 18, 28, 28, 28, 18, 18, 18);
            append(info, date, "상품명", departure.getProduct().getName());
            append(info, date, "상품코드", departure.getProduct().getProductCode());
            append(info, date, "출발일", departure.getDepartureDate());
            append(info, date, "귀국일", departure.getReturnDate());
            append(info, date, "항공·교통", departure.getFlightInfo());
            append(info, date, "활성 예약 수", groups);
            append(info, date, "여행자 수", travelers.size());
            append(info, date, "받은 시각", LocalDateTime.now(clock).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
            append(info, date);
            append(info, date, "일차", "날짜", "제목", "숙소", "아침", "점심", "저녁");
            for (ProductItinerary day : itineraryRepository.findByProductIdOrderByDayNo(departure.getProduct().getId())) {
                append(info, date, day.getDayNo(), departure.getDepartureDate().plusDays(day.getDayNo() - 1L),
                        day.getTitle(), day.getHotel(), day.getMealBreakfast(), day.getMealLunch(), day.getMealDinner());
            }
            book.write(output);
            return output.toByteArray();
        }
    }

    /** 빈 값은 빈 셀로 남기고, 글은 수식 기호로 시작해도 문자열 셀로만 쓴다. */
    private static void append(Sheet sheet, CellStyle date, Object... values) {
        Row row = sheet.createRow(sheet.getPhysicalNumberOfRows());
        for (int i = 0; i < values.length; i++) {
            Cell cell = row.createCell(i);
            switch (values[i]) {
                case null -> cell.setBlank();
                case Integer number -> cell.setCellValue(number);
                case LocalDate day -> {
                    cell.setCellValue(day);
                    cell.setCellStyle(date);
                }
                default -> cell.setCellValue(values[i].toString());
            }
        }
    }

    /** 날짜와 휴대폰이 잘리지 않도록 글자 수로 열 너비를 지정한다. */
    private static void widths(Sheet sheet, int... widths) {
        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, widths[i] * 256);
        }
    }
}
