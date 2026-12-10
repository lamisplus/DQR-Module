package org.lamisplus.modules.dqr.domain.ahd.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import javax.persistence.*;
import java.io.Serializable;
import java.time.LocalDate;

/**
 * Per-client result of the last AHD refresh, so the dashboard and lists load quickly.
 * Written in bulk by AhdStore; the client assessment screen never reads it (always live).
 */
@Data
@Entity
@Table(name = "ahd_client_summary")
@IdClass(AhdClientSummary.Key.class)
public class AhdClientSummary {
    @Id
    private Long facilityId;
    @Id
    private String personUuid;
    private String patientId;
    private String hospitalNumber;
    private String sex;
    private LocalDate dateOfBirth;
    private Integer ageYears;
    private String treatmentStatus;
    private String selRecentArt;
    private LocalDate selRecentArtDate;
    private String selUnderFive;
    private LocalDate selUnderFiveDate;
    private String selUnsuppressed;
    private LocalDate selUnsuppressedDate;
    private String selLowLevel;
    private LocalDate selLowLevelDate;
    private String selRestarted;
    private LocalDate selRestartedDate;
    private String criteriaLabel;
    private String classification;
    private String classificationBasis;
    private Integer openFlags;
    private Integer openActions;
    private LocalDate asOfDate;
    private Long runId;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private Long facilityId;
        private String personUuid;
    }
}
