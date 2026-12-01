package org.lamisplus.modules.dqr.domain.ahd.entity;

import com.vladmihalcea.hibernate.type.json.JsonBinaryType;
import lombok.Data;
import org.hibernate.annotations.Type;
import org.hibernate.annotations.TypeDef;

import javax.persistence.*;
import java.time.LocalDateTime;
import java.util.Map;

/** Who opened a client's AHD assessment or exported a report. Rows are only ever added. */
@Data
@Entity
@Table(name = "ahd_audit_log")
@TypeDef(name = "jsonb", typeClass = JsonBinaryType.class)
public class AhdAuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long facilityId;
    private String action;
    private String reference;
    @Type(type = "jsonb")
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> details;
    private String performedBy;
    private LocalDateTime performedAt;
}
