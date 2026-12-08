package com.ieumtour.content.repository;

import com.ieumtour.content.entity.TermAgreement;
import java.util.List;
import org.springframework.data.repository.Repository;

public interface TermAgreementRepository extends Repository<TermAgreement, Long> {

    /** 검증된 약관 동의 기록을 저장한다. */
    <S extends TermAgreement> List<S> saveAll(Iterable<S> agreements);
}
