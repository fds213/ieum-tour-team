package com.ieumtour.content.repository;

import com.ieumtour.content.dto.NoticeListItem;
import com.ieumtour.content.entity.Notice;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface NoticeRepository extends JpaRepository<Notice, Long> {

    @Query(value = """
            select new com.ieumtour.content.dto.NoticeListItem(n.id, n.title, n.pinned, n.createdAt)
            from Notice n
            where n.visible = true
            order by n.pinned desc, n.createdAt desc, n.id desc
            """, countQuery = "select count(n) from Notice n where n.visible = true")
    Page<NoticeListItem> findPublicNotices(Pageable pageable);

    long countByVisibleTrue();

    Optional<Notice> findByIdAndVisibleTrue(long id);
}
