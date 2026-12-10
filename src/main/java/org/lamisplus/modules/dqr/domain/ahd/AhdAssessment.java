package org.lamisplus.modules.dqr.domain.ahd;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import org.lamisplus.modules.dqr.domain.cbs.CbsEvent;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** What the AHD engine works out for one client on one date. */
@Data
public class AhdAssessment {
    private String personUuid;
    private LocalDate asOfDate;
    private Integer ageYears;
    private String treatmentStatus;
    private LocalDate artStartDate;
    private LocalDate restartDate;

    private final List<Criterion> criteria = new ArrayList<>();
    private Classification classification;
    private final List<ActionResult> actions = new ArrayList<>();
    private final List<FindingResult> findings = new ArrayList<>();

    // Clinical Evidence tab
    private final List<CbsEvent> artHistory = new ArrayList<>();
    private final List<Map<String, Object>> viralLoads = new ArrayList<>();
    private final List<AhdSource.Cd4Reading> cd4Readings = new ArrayList<>();
    private final List<AhdSource.StageReading> stages = new ArrayList<>();
    private final List<AhdSource.TestResult> tests = new ArrayList<>();
    private final List<AhdSource.TbScreen> tbScreens = new ArrayList<>();
    private final List<AhdSource.Dated> preventiveTherapy = new ArrayList<>();
    private int eacSessions;

    public boolean qualifies() {
        return criteria.stream().anyMatch(c -> AhdStatus.QUALIFIES.equals(c.getOutcome()));
    }

    public Criterion criterion(AhdRule rule) {
        return criteria.stream().filter(c -> c.getRuleCode().equals(rule.getCode())).findFirst().orElse(null);
    }

    public boolean qualifiesFor(AhdRule rule) {
        Criterion c = criterion(rule);
        return c != null && AhdStatus.QUALIFIES.equals(c.getOutcome());
    }

    /** "Recently on ART, Restarted on ART": the qualifying criteria as shown in the lists. */
    public String criteriaLabel() {
        return criteria.stream().filter(c -> AhdStatus.QUALIFIES.equals(c.getOutcome()))
                .map(Criterion::getTitle).collect(Collectors.joining(", "));
    }

    @Data
    public static class Criterion {
        private String ruleCode;
        private int ruleVersion;
        private String title;
        private String outcome;
        private String reason;
        private LocalDate evidenceDate;
        private final Map<String, Object> evidence = new LinkedHashMap<>();

        public Criterion put(String key, Object value) {
            if (value != null) {
                evidence.put(key, value);
            }
            return this;
        }
    }

    @Data
    public static class Classification {
        private String ruleCode = AhdRule.CLS_01.getCode();
        private int ruleVersion = AhdRule.CLS_01.getVersion();
        private String outcome;
        private String basis;
        // the missing or unresolved item when the outcome is Unable to Determine
        private String reason;
        private Integer ageYears;
        private String cd4;
        private LocalDate cd4Date;
        private String cd4Source;
        private Integer whoStage;
        private LocalDate whoStageDate;
        private String whoStageSource;
    }

    /** One clinical action rule evaluated for the client (FR-CA-02). */
    @Data
    public static class ActionResult {
        @JsonIgnore
        private AhdRule rule;
        private String outcome;
        private String reason;
        private LocalDate triggerDate;
        private String dedupKey;
        private String sourceTable;
        private String sourceRecord;
        private final Map<String, Object> evidence = new LinkedHashMap<>();

        public String getRuleCode() {
            return rule.getCode();
        }

        public int getRuleVersion() {
            return rule.getVersion();
        }

        public String getTitle() {
            return rule.getTitle();
        }

        public String getPriority() {
            return rule.getGroup();
        }

        public ActionResult put(String key, Object value) {
            if (value != null) {
                evidence.put(key, value);
            }
            return this;
        }
    }

    @Data
    public static class FindingResult {
        @JsonIgnore
        private AhdRule rule;
        private String affectedField;
        private String description;
        private String sourceTable;
        private String sourceRecord;
        private LocalDate eventDate;
        private String dedupKey;
        private final Map<String, Object> evidence = new LinkedHashMap<>();

        public String getRuleCode() {
            return rule.getCode();
        }

        public FindingResult put(String key, Object value) {
            if (value != null) {
                evidence.put(key, value);
            }
            return this;
        }
    }
}
