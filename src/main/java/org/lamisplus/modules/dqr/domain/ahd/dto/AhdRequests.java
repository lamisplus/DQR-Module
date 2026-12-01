package org.lamisplus.modules.dqr.domain.ahd.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.PastOrPresent;
import java.time.LocalDate;

/** Request bodies for the follow-up workflow on clinical actions and DQ findings. */
public final class AhdRequests {
    private AhdRequests() {
    }

    @Data
    public static class Assign {
        @NotBlank(message = "Choose who to assign this to")
        private String assignedTo;
    }

    // used for closing by approved exception, where the note is the approver's justification
    @Data
    public static class Note {
        @NotBlank(message = "Enter the justification for the exception")
        private String note;
    }

    /**
     * A follow-up entry (AC-12-01). For an action, completed = true records that the activity was
     * done and sends it for verification. For a finding, completed = true records the correction
     * made in the source module and asks for revalidation; false means a correction is still pending.
     */
    @Data
    public static class FollowUp {
        @NotBlank(message = "Describe the action taken")
        private String note;

        @NotNull(message = "Enter the date of the action")
        @PastOrPresent(message = "The action date can't be in the future")
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate actionDate;

        // e.g. the clinic visit, lab result or corrected record in the source module
        private String evidenceReference;

        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate nextFollowUp;

        private boolean completed;
    }

    @Data
    public static class Escalate {
        @NotBlank(message = "Choose the escalation level")
        private String level;

        private String recipient;

        @NotBlank(message = "Enter the reason for escalation")
        private String note;
    }
}
