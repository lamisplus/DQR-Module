package org.lamisplus.modules.dqr.service.ahd;

import lombok.RequiredArgsConstructor;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdAuditLog;
import org.lamisplus.modules.dqr.repository.ahd.AhdAuditLogRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;

/** Records who opened a client's AHD assessment and every export attempt (AC-18-02). */
@Service
@RequiredArgsConstructor
public class AhdAuditService {

    private final AhdAuditLogRepository repository;

    public void record(Long facilityId, String action, String reference, Map<String, Object> details, String user) {
        AhdAuditLog log = new AhdAuditLog();
        log.setFacilityId(facilityId);
        log.setAction(action);
        log.setReference(reference);
        log.setDetails(details);
        log.setPerformedBy(user);
        log.setPerformedAt(LocalDateTime.now());
        repository.save(log);
    }
}
