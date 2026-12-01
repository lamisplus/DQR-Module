package org.lamisplus.modules.dqr.domain.ahd.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** What the current user may do on the AHD screens; the server checks again on every request. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AhdPermissionsDto {
    private boolean view;
    private boolean viewClient;
    private boolean manage;
    private boolean approve;
    private boolean export;
}
