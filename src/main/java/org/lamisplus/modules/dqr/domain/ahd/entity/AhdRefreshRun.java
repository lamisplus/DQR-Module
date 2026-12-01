package org.lamisplus.modules.dqr.domain.ahd.entity;

import lombok.Data;

import javax.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** One AHD refresh of a facility. The latest COMPLETED run is the "last successful refresh". */
@Data
@Entity
@Table(name = "ahd_refresh_run")
public class AhdRefreshRun {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long facilityId;
    private LocalDate asOfDate;
    private String status;
    private String triggeredBy;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private Integer clientsAssessed;
    private Integer clientsQualifying;
    private Integer findingsActive;
    private Integer actionsActive;
    private String errorMessage;
}
