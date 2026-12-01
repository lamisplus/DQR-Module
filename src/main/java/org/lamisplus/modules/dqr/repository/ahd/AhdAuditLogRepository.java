package org.lamisplus.modules.dqr.repository.ahd;

import org.lamisplus.modules.dqr.domain.ahd.entity.AhdAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AhdAuditLogRepository extends JpaRepository<AhdAuditLog, Long> {
}
