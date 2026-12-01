package org.lamisplus.modules.dqr.domain.ahd;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Outcome and workflow values used across the AHD screens, stored and sent to the UI as they are. */
public final class AhdStatus {
    private AhdStatus() {
    }

    // Criterion assessment (SEL-01..05)
    public static final String QUALIFIES = "QUALIFIES";
    public static final String DOES_NOT_QUALIFY = "DOES_NOT_QUALIFY";
    public static final String UNABLE_TO_ASSESS = "UNABLE_TO_ASSESS";

    // AHD classification (CLS-01)
    public static final String AHD_YES = "YES";
    public static final String AHD_NO = "NO";
    public static final String UNABLE_TO_DETERMINE = "UNABLE_TO_DETERMINE";

    // Clinical action rule evaluation (FR-CA-02)
    public static final String ACTION_REQUIRED = "ACTION_REQUIRED";
    public static final String COMPLETED = "COMPLETED";
    public static final String NOT_APPLICABLE = "NOT_APPLICABLE";
    public static final String REQUIRES_VERIFICATION = "REQUIRES_VERIFICATION";

    // Clinical action workflow (Table 10)
    public static final String ACTION_PENDING = "PENDING";
    public static final String ACTION_IN_PROGRESS = "IN_PROGRESS";
    public static final String ACTION_PENDING_VERIFICATION = "PENDING_VERIFICATION";
    public static final String ACTION_ESCALATED = "ESCALATED";
    public static final String ACTION_COMPLETED = "COMPLETED";
    // no longer indicated (for example the client stopped qualifying); not counted as completed care
    public static final String ACTION_NOT_APPLICABLE = "NO_LONGER_APPLICABLE";
    public static final String ACTION_CLOSED_EXCEPTION = "CLOSED_EXCEPTION";

    // DQ finding workflow (Table 4 "DQ Flags" statuses)
    public static final String DQ_OPEN = "OPEN";
    public static final String DQ_ASSIGNED = "ASSIGNED";
    public static final String DQ_UNDER_REVIEW = "UNDER_REVIEW";
    public static final String DQ_ACTION_PENDING = "ACTION_PENDING";
    public static final String DQ_ESCALATED = "ESCALATED";
    public static final String DQ_PENDING_REVALIDATION = "PENDING_REVALIDATION";
    public static final String DQ_RESOLVED = "RESOLVED";
    public static final String DQ_CLOSED_EXCEPTION = "CLOSED_EXCEPTION";

    public static final Set<String> ACTION_CLOSED = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            ACTION_COMPLETED, ACTION_NOT_APPLICABLE, ACTION_CLOSED_EXCEPTION)));
    public static final Set<String> DQ_CLOSED = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            DQ_RESOLVED, DQ_CLOSED_EXCEPTION)));

    // SQL fragments for "still outstanding"
    public static final String ACTION_CLOSED_SQL = "('COMPLETED', 'NO_LONGER_APPLICABLE', 'CLOSED_EXCEPTION')";
    public static final String DQ_CLOSED_SQL = "('RESOLVED', 'CLOSED_EXCEPTION')";

    public static final String ITEM_ACTION = "ACTION";
    public static final String ITEM_FINDING = "FINDING";
}
