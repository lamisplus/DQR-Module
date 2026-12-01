package org.lamisplus.modules.dqr.domain.ahd.entity;

import com.vladmihalcea.hibernate.type.json.JsonBinaryType;
import lombok.Data;
import org.hibernate.annotations.Type;
import org.hibernate.annotations.TypeDef;

import javax.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

/** An AHD data quality finding together with its review workflow (one record per finding). */
@Data
@Entity
@Table(name = "ahd_finding")
@TypeDef(name = "jsonb", typeClass = JsonBinaryType.class)
public class AhdFinding {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long facilityId;
    private String personUuid;
    private String ruleCode;
    private Integer ruleVersion;
    private String category;
    private String severity;
    private String affectedField;
    private String description;
    @Type(type = "jsonb")
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> evidence;
    private String sourceTable;
    private String sourceRecord;
    private LocalDate eventDate;
    private String dedupKey;
    private Boolean active;
    private String status;
    private String assignedTo;
    private LocalDateTime assignedAt;
    private LocalDate dueDate;
    private String escalationLevel;
    private String lastRevalidation;
    private LocalDateTime lastRevalidatedAt;
    private LocalDateTime firstDetectedAt;
    private LocalDateTime lastDetectedAt;
    private LocalDateTime clearedAt;
    private LocalDateTime closedAt;
    private LocalDateTime updatedAt;
}
