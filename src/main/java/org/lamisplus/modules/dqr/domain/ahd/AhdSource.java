package org.lamisplus.modules.dqr.domain.ahd;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.lamisplus.modules.dqr.domain.cbs.PatientAssessment;
import org.lamisplus.modules.dqr.domain.cbs.PatientSource;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * What the AHD engine reads for one client. The core HIV records (refills, viral loads, EAC,
 * clinic visits, tracking) come from the CBS loader and the CBS engine, so "active on ART",
 * restarts and viral load results mean exactly the same on both tabs. The lists here are the
 * extra records only AHD needs: CD4 and WHO stage history, CrAg/TB tests, TB screening,
 * cotrimoxazole, TPT and appointments.
 */
@Data
public class AhdSource {
    private PatientSource patient;
    // CBS assessment of the same client on the same date: treatment status, ART start, returns
    private PatientAssessment cbs;

    private final List<Cd4Reading> cd4Readings = new ArrayList<>();
    private final List<StageReading> stages = new ArrayList<>();
    private final List<TestResult> tests = new ArrayList<>();
    private final List<TbScreen> tbScreens = new ArrayList<>();
    private final List<Dated> ctxDispensed = new ArrayList<>();
    private final List<Dated> tptRecords = new ArrayList<>();
    private final List<Dated> tbTreatment = new ArrayList<>();
    private final List<Appointment> appointments = new ArrayList<>();

    /** A CD4 result. value is the count; below/atLeast are set for semi-quantitative (Visitect) results. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Cd4Reading {
        private String uuid;
        private String sourceTable;
        private String sourceLabel;
        private LocalDate date;
        private String raw;
        private Double value;
        // true: "<threshold"; false: ">=threshold"; null: a count or unreadable
        private Boolean semiBelow;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StageReading {
        private String uuid;
        private String sourceTable;
        private LocalDate date;
        private String raw;
        private Integer stage;
    }

    /** CrAg (serum / CSF), TB-LAM and GeneXpert results. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TestResult {
        private String uuid;
        private String testName;
        private LocalDate sampleDate;
        private LocalDate resultDate;
        private String raw;
        // POSITIVE, NEGATIVE, or null when the result can't be read (AHD-DQ-08)
        private String result;

        public LocalDate getDate() {
            return sampleDate != null ? sampleDate : resultDate;
        }

        public boolean isCrag() {
            return testName != null && testName.toLowerCase().contains("crag");
        }
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TbScreen {
        private String uuid;
        private String sourceTable;
        private LocalDate date;
        // null when the visit has no TB screening outcome
        private String outcome;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Dated {
        private String uuid;
        private String sourceTable;
        private LocalDate date;
        private String description;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Appointment {
        private String uuid;
        private String sourceTable;
        private LocalDate setOn;
        private LocalDate appointmentDate;
    }
}
