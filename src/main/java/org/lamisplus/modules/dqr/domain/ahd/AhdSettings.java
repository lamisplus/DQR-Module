package org.lamisplus.modules.dqr.domain.ahd;

import lombok.Data;

import java.util.Map;

/** Thresholds read from ahd_setting. Defaults match the installer and the values proposed to the BA. */
@Data
public class AhdSettings {
    private int recentArtMonths = 6;
    private int underFiveYears = 5;
    private double vlUnsuppressedCopies = 1000;
    private int eacMinSessions = 3;
    private double llvMinCopies = 50;
    private double llvMaxCopies = 999;
    private int llvMinGapDays = 90;
    private int restartMonths = 6;
    private double cd4Threshold = 200;
    // CD4 exactly on the threshold isn't defined by the spec (T11): UNABLE until the BA decides
    private String cd4EqualThresholdRule = AhdStatus.UNABLE_TO_DETERMINE;
    private int cd4WindowMonths = 12;
    private boolean useSemiQuantitativeCd4 = true;
    private int cragMinAge = 10;
    private int ctxLookbackMonths = 3;
    private int postRestartVisitDays = 28;
    private int missedAppointmentDays = 28;
    private int actionDueDaysUrgent = 2;
    private int actionDueDaysRoutine = 14;
    private int dqDueDays = 14;
    private int unassignedDays = 7;
    private int staleHours = 24;

    public static AhdSettings from(Map<String, String> v) {
        AhdSettings s = new AhdSettings();
        s.recentArtMonths = intValue(v, "recent_art_months", s.recentArtMonths);
        s.underFiveYears = intValue(v, "under_five_years", s.underFiveYears);
        s.vlUnsuppressedCopies = intValue(v, "vl_unsuppressed_copies", (int) s.vlUnsuppressedCopies);
        s.eacMinSessions = intValue(v, "eac_min_sessions", s.eacMinSessions);
        s.llvMinCopies = intValue(v, "llv_min_copies", (int) s.llvMinCopies);
        s.llvMaxCopies = intValue(v, "llv_max_copies", (int) s.llvMaxCopies);
        s.llvMinGapDays = intValue(v, "llv_min_gap_days", s.llvMinGapDays);
        s.restartMonths = intValue(v, "restart_months", s.restartMonths);
        s.cd4Threshold = intValue(v, "cd4_threshold", (int) s.cd4Threshold);
        String equal = v.get("cd4_equal_threshold_rule");
        if ("YES".equalsIgnoreCase(trim(equal))) {
            s.cd4EqualThresholdRule = AhdStatus.AHD_YES;
        } else if ("NO".equalsIgnoreCase(trim(equal))) {
            s.cd4EqualThresholdRule = AhdStatus.AHD_NO;
        }
        s.cd4WindowMonths = intValue(v, "cd4_window_months", s.cd4WindowMonths);
        if (v.get("use_semi_quantitative_cd4") != null) {
            s.useSemiQuantitativeCd4 = "true".equalsIgnoreCase(trim(v.get("use_semi_quantitative_cd4")));
        }
        s.cragMinAge = intValue(v, "crag_min_age", s.cragMinAge);
        s.ctxLookbackMonths = intValue(v, "ctx_lookback_months", s.ctxLookbackMonths);
        s.postRestartVisitDays = intValue(v, "post_restart_visit_days", s.postRestartVisitDays);
        s.missedAppointmentDays = intValue(v, "missed_appointment_days", s.missedAppointmentDays);
        s.actionDueDaysUrgent = intValue(v, "action_due_days_urgent", s.actionDueDaysUrgent);
        s.actionDueDaysRoutine = intValue(v, "action_due_days_routine", s.actionDueDaysRoutine);
        s.dqDueDays = intValue(v, "dq_due_days", s.dqDueDays);
        s.unassignedDays = intValue(v, "unassigned_days", s.unassignedDays);
        s.staleHours = intValue(v, "stale_hours", s.staleHours);
        return s;
    }

    public int actionDueDays(String priority) {
        return "Urgent".equals(priority) ? actionDueDaysUrgent : actionDueDaysRoutine;
    }

    private static String trim(String s) {
        return s == null ? null : s.trim();
    }

    private static int intValue(Map<String, String> values, String key, int fallback) {
        try {
            String v = values.get(key);
            return v == null ? fallback : Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
