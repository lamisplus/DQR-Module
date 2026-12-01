package org.lamisplus.modules.dqr.repository.ahd;

import org.lamisplus.modules.dqr.domain.ahd.entity.AhdHistory;
import org.lamisplus.modules.dqr.domain.ahd.projection.AhdRows;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/** Only save() and reads are used. History rows are never updated or deleted. */
@Repository
public interface AhdHistoryRepository extends JpaRepository<AhdHistory, Long> {

    @Query(nativeQuery = true, value = "SELECT id AS id, action AS action, from_status AS fromStatus, to_status AS toStatus, " +
            "note AS note, action_date AS actionDate, CAST(details AS TEXT) AS details, performed_by AS performedBy, " +
            "performed_at AS performedAt FROM ahd_history WHERE item_type = :itemType AND item_id = :itemId ORDER BY performed_at, id")
    List<AhdRows.HistoryRow> historyFor(@Param("itemType") String itemType, @Param("itemId") Long itemId);
}
