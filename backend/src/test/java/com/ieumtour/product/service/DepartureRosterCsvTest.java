package com.ieumtour.product.service;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DepartureRosterCsvTest {

    @Test
    @DisplayName("맨 앞의 제어 문자와 공백 뒤의 일반·전각 수식 기호를 막고 원래 공백은 남긴다")
    void formulaPrefixes() {
        var csv = new DepartureRosterCsv();
        csv.addRow("=1+1", "  =2", "+3", "-4", "@5", "\t가", "\r나", "\n=6");
        csv.addRow("＝7", "　＋8", " 　－9", "＠가", "가=나", null);
        assertThat(new String(csv.bytes(), UTF_8)).isEqualTo(
                "\uFEFF'=1+1,'  =2,'+3,'-4,'@5,'\t가,\"'\r나\",\"'\n=6\"\r\n"
                        + "'＝7,'　＋8,' 　－9,'＠가,가=나,\r\n");
    }

    @Test
    @DisplayName("작은따옴표를 붙인 뒤 쉼표·큰따옴표·줄바꿈이 있는 값 전체를 감싼다")
    void quoteAfterProtection() {
        var csv = new DepartureRosterCsv();
        csv.addRow(" =\"가,나\"", "가,나", "가\"나", "가\r\n=나");
        assertThat(new String(csv.bytes(), UTF_8))
                .isEqualTo("\uFEFF\"' =\"\"가,나\"\"\",\"가,나\",\"가\"\"나\",\"가\r\n=나\"\r\n");
    }
}
