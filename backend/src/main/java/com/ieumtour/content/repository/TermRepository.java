package com.ieumtour.content.repository;

import com.ieumtour.content.entity.Term;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface TermRepository extends Repository<Term, Long> {

    /** 종류별 최신 시행 판만 읽는다. 시행 시각이 같으면 ID가 큰 판을 고른다(erd.md 3.15). */
    @Query("""
            select term from Term term
            where term.effectiveAt <= :now
              and not exists (
                  select newer.id from Term newer
                  where newer.termsType = term.termsType and newer.effectiveAt <= :now
                    and (newer.effectiveAt > term.effectiveAt
                         or (newer.effectiveAt = term.effectiveAt and newer.id > term.id))
              )
            """)
    List<Term> findCurrentTerms(@Param("now") Instant now);
}
