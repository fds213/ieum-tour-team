package com.ieumtour.content.repository;

import com.ieumtour.content.dto.CompanyHistoryResponse;
import com.ieumtour.content.entity.CompanyHistory;
import java.util.List;
import org.springframework.data.repository.Repository;

public interface CompanyHistoryRepository extends Repository<CompanyHistory, Long> {

    List<CompanyHistoryResponse> findAllByOrderByDisplayOrderAscIdAsc();
}
