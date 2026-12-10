package org.lamisplus.modules.dqr.domain.ahd.entity;

import com.vladmihalcea.hibernate.type.json.JsonBinaryType;
import lombok.Data;
import org.hibernate.annotations.Type;
import org.hibernate.annotations.TypeDef;

import javax.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

/** Follow-up history of a clinical action or DQ finding. Rows are added, never edited or deleted. */
@Data
@Entity
@Table(name = "ahd_history")
@TypeDef(name = "jsonb", typeClass = JsonBinaryType.class)
public class AhdHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String itemType;
    private Long itemId;
    private String action;
    private String fromStatus;
    private String toStatus;
    private String note;
    private LocalDate actionDate;
    @Type(type = "jsonb")
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> details;
    private String performedBy;
    private LocalDateTime performedAt;
}
