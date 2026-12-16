package com.ieumtour.member.service;

import com.ieumtour.common.exception.BusinessException;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class MemberSignupAgreements {
    /** #468의 TermService.recordSignupAgreements 연결 전에는 회원 저장도 허용하지 않는다. */
    public void record(long memberId, List<Long> agreedTermIds) {
        throw BusinessException.invalidField("agreedTermIds", "가입 약관을 다시 확인해 주세요.");
    }
}
