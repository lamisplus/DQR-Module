package org.lamisplus.modules.dqr.domain.ahd.entity;

import com.vladmihalcea.hibernate.type.json.JsonBinaryType;
import lombok.Data;
import org.hibernate.annotations.Type;
import org.hibernate.annotations.TypeDef;

import javax.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

/** An outstanding (or closed) AHD clinical action and its follow-up status (FR-CA-04). */
@Data
@Entity
@Table(name = "ahd_action")
@TypeDef(name = "jsonb", typeClass = JsonBinaryType.class)
public class AhdAction {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long facilityId;
    private String personUuid;
    private String ruleCode;
    private Integer ruleVersion;
    private String actionName;
    private String priority;
    private String criteriaLabel;
    private String triggerReason;
    @Type(type = "jsonb")
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> evidence;
    private String sourceTable;
    private String sourceRecord;
    private LocalDate triggerDate;
    private LocalDate dueDate;
    private String dedupKey;
    private Boolean active;
    private String status;
    private String assignedTo;
    private LocalDateTime assignedAt;
    private String escalationLevel;
    private LocalDate nextFollowUp;
    private LocalDateTime firstDetectedAt;
    private LocalDateTime lastDetectedAt;
    private LocalDateTime clearedAt;
    private LocalDateTime closedAt;
    private LocalDateTime updatedAt;
}
