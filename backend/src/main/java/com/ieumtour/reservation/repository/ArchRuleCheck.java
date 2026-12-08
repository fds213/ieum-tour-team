package com.ieumtour.reservation.repository;

import com.ieumtour.product.repository.ProductRepository;
import org.springframework.transaction.annotation.Transactional;

// 시험: ArchUnit 시험이 실패하는지 보려고 일부러 규칙을 어긴 클래스(다음 커밋에서 되돌림)
public class ArchRuleCheck {

    private ProductRepository productRepository;

    // 다른 영역의 repository를 쓰고, Service 밖에 @Transactional을 붙인다.
    @Transactional
    public void check() {
        productRepository.count();
    }
}
