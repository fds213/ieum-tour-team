package com.ieumtour.content.service;

import com.ieumtour.content.dto.CompanyHistoryResponse;
import com.ieumtour.content.repository.CompanyHistoryRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CompanyHistoryService {

    private final CompanyHistoryRepository repository;

    @Transactional(readOnly = true)
    public List<CompanyHistoryResponse> getCompanyHistories() {
        return repository.findAllByOrderByDisplayOrderAscIdAsc();
    }
}
