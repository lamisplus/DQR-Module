package org.lamisplus.modules.dqr.domain.ahd.dto;

import lombok.Data;
import org.lamisplus.modules.dqr.domain.ahd.AhdAssessment;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdAction;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdFinding;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * The Client AHD Alerts & Assessment view. Criteria, classification and evidence are worked out
 * live; the actions and findings are the stored records with their follow-up status, so the counts
 * here match the client list (AC-08-02, AC-09-02).
 */
@Data
public class AhdClientDetailDto {
    private String personUuid;
    private String patientId;
    private String hospitalNumber;
    private String sex;
    private LocalDate dateOfBirth;
    private Integer ageYears;
    private String facilityName;
    private String treatmentStatus;
    private LocalDate artStartDate;
    private LocalDate restartDate;
    // "Requires Follow-up", "Monitored", "Not in AHD monitoring"
    private String monitoringStatus;
    private LocalDateTime assessedAt;
    private LocalDateTime lastRefresh;
    private AhdAssessment assessment;
    private final List<Item<AhdAction>> actions = new ArrayList<>();
    private final List<Item<AhdFinding>> findings = new ArrayList<>();
    private long openActions;
    private long openFindings;

    @Data
    public static class Item<T> {
        private T record;
        private List<?> history;
    }
}
