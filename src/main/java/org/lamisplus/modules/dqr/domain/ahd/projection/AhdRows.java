package org.lamisplus.modules.dqr.domain.ahd.projection;

import java.util.Date;

/** Row shapes for the extra clinical reads in AhdClinicalRepository and for the AHD list screens. */
public final class AhdRows {
    private AhdRows() {
    }

    // Clinical source rows

    public interface ClinicDetail {
        String getUuid();
        String getPersonUuid();
        Date getVisitDate();
        String getCd4();
        String getWhoStage();
        String getTbStatus();
        Date getNextAppointment();
    }

    public interface LabResult {
        String getUuid();
        String getPersonUuid();
        String getTestName();
        Date getSampleDate();
        Date getResultDate();
        String getResultReported();
    }

    public interface PharmacyDetail {
        String getUuid();
        String getPersonUuid();
        Date getVisitDate();
        Date getNextAppointment();
        Boolean getHasCtx();
        Boolean getHasTpt();
    }

    public interface ChronicCare {
        String getUuid();
        String getPersonUuid();
        Date getObservationDate();
        String getTbStatus();
        String getTbTreatment();
        String getTptDecision();
    }

    // Screen rows

    public interface ClientRow {
        String getPersonUuid();
        String getPatientId();
        String getHospitalNumber();
        String getFacilityName();
        String getSex();
        Integer getAgeYears();
        String getTreatmentStatus();
        String getCriteriaLabel();
        String getClassification();
        Date getCriterionDate();
        Integer getOpenFlags();
        Integer getOpenActions();
        Date getAsOfDate();
    }

    public interface OverviewCounts {
        Long getAhdClients();
        Long getClientsWithFlags();
        Long getClientsWithActions();
        Long getRecentArt();
        Long getUnderFive();
        Long getUnsuppressed();
        Long getLowLevel();
        Long getRestarted();
        Long getAhdYes();
        Long getAhdNo();
        Long getAhdUnable();
    }

    public interface ItemRow {
        String getItemType();
        Long getId();
        String getPersonUuid();
        String getPatientId();
        String getHospitalNumber();
        String getRuleCode();
        String getTitle();
        String getDetail();
        String getPriority();
        String getCriteriaLabel();
        Date getDateIdentified();
        Date getDueDate();
        String getAssignedTo();
        String getStatus();
        String getEscalationLevel();
        Boolean getOverdue();
        Boolean getUnassignedTooLong();
        String getLastRevalidation();
        Date getLastFollowUp();
    }

    public interface HistoryRow {
        Long getId();
        String getAction();
        String getFromStatus();
        String getToStatus();
        String getNote();
        Date getActionDate();
        String getDetails();
        String getPerformedBy();
        Date getPerformedAt();
    }

    public interface NameCount {
        String getName();
        Long getCount();
    }
}
