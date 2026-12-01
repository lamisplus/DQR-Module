package org.lamisplus.modules.dqr.service.ahd;

import lombok.RequiredArgsConstructor;
import org.lamisplus.modules.base.controller.apierror.AccessDeniedException;
import org.lamisplus.modules.dqr.domain.ahd.dto.AhdPermissionsDto;
import org.lamisplus.modules.dqr.service.CurrentUserOrganizationService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Permission and facility checks for every AHD request (AC-18-01), done in code for the same
 * reason as CbsAccess. Roles with all_permission pass every check.
 */
@Component
@RequiredArgsConstructor
public class AhdAccess {

    // Declared in module.yml so they show on the role screen
    public static final String VIEW = "ahd_view";
    public static final String VIEW_CLIENT = "ahd_view_client";
    public static final String MANAGE = "ahd_manage";
    public static final String APPROVE = "ahd_approve";
    public static final String EXPORT = "ahd_export";
    private static final String ALL = "all_permission";

    private final CurrentUserOrganizationService organizationService;

    public Long facilityId() {
        Long facilityId = organizationService.getCurrentUserOrganization();
        if (facilityId == null) {
            throw new AccessDeniedException(AhdAccess.class, "facility", "none selected");
        }
        return facilityId;
    }

    public String userName() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? "unknown" : auth.getName();
    }

    /** Dashboard and reports: any AHD permission is enough. */
    public void requireView() {
        require(VIEW, VIEW_CLIENT, MANAGE, APPROVE);
    }

    /** Anything that shows client-level records. */
    public void requireClientView() {
        require(VIEW_CLIENT, MANAGE, APPROVE);
    }

    public void requireManage() {
        require(MANAGE);
    }

    public void requireApprove() {
        require(APPROVE);
    }

    public void requireExport() {
        require(EXPORT);
    }

    public boolean canViewClients() {
        return hasAny(VIEW_CLIENT, MANAGE, APPROVE);
    }

    public AhdPermissionsDto permissions() {
        return new AhdPermissionsDto(hasAny(VIEW, VIEW_CLIENT, MANAGE, APPROVE), canViewClients(), hasAny(MANAGE),
                hasAny(APPROVE), hasAny(EXPORT));
    }

    private void require(String... permissions) {
        if (!hasAny(permissions)) {
            throw new AccessDeniedException(AhdAccess.class, "permission", String.join(" or ", permissions));
        }
    }

    private boolean hasAny(String... permissions) {
        Set<String> mine = authorities();
        return mine.contains(ALL) || Arrays.stream(permissions).anyMatch(mine::contains);
    }

    private Set<String> authorities() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return Collections.emptySet();
        }
        return auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }
}
