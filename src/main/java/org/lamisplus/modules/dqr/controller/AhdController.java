package org.lamisplus.modules.dqr.controller;

import lombok.RequiredArgsConstructor;
import org.lamisplus.modules.dqr.domain.ahd.dto.*;
import org.lamisplus.modules.dqr.domain.ahd.projection.AhdRows;
import org.lamisplus.modules.dqr.domain.cbs.projection.CbsSourceRows;
import org.lamisplus.modules.dqr.service.ahd.AhdAccess;
import org.lamisplus.modules.dqr.service.ahd.AhdExportService;
import org.lamisplus.modules.dqr.service.ahd.AhdQueryService;
import org.lamisplus.modules.dqr.service.ahd.AhdWorkflowService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.List;

/**
 * AHD Alert Monitoring API. Same style as CbsController: each method checks permission with
 * AhdAccess and calls a service; Core's RestExceptionHandler turns errors into responses.
 * GET /clients/{personUuid} is also the endpoint the Patient Dashboard's AHD Alerts tab can call.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/dqr/ahd")
public class AhdController {

    private final AhdAccess access;
    private final AhdQueryService queryService;
    private final AhdWorkflowService workflow;
    private final AhdExportService exportService;

    @GetMapping("/permissions")
    public ResponseEntity<AhdPermissionsDto> getPermissions() {
        return ResponseEntity.ok(access.permissions());
    }

    // Overview and refresh
    @GetMapping("/overview")
    public ResponseEntity<AhdOverviewDto> getOverview(@RequestParam(required = false) String from,
                                                      @RequestParam(required = false) String to) {
        access.requireView();
        return ResponseEntity.ok(queryService.overview(from, to));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AhdRefreshResponse> refresh() {
        access.requireView();
        return ResponseEntity.ok(queryService.startRefresh());
    }

    @GetMapping("/refresh/status")
    public ResponseEntity<AhdContextDto> getRefreshStatus() {
        access.requireView();
        return ResponseEntity.ok(queryService.context());
    }

    @GetMapping("/rules")
    public ResponseEntity<AhdRulesDto> getRules() {
        access.requireView();
        return ResponseEntity.ok(queryService.rules());
    }

    // Client list and client assessment
    @GetMapping("/clients")
    public ResponseEntity<AhdPage<AhdRows.ClientRow>> getClients(AhdClientFilter filter) {
        access.requireClientView();
        return ResponseEntity.ok(queryService.clients(filter));
    }

    @GetMapping("/clients/{personUuid}")
    public ResponseEntity<AhdClientDetailDto> getClient(@PathVariable String personUuid) {
        access.requireClientView();
        return ResponseEntity.ok(queryService.client(personUuid));
    }

    // Monitoring & Follow-up worklists
    @GetMapping("/items")
    public ResponseEntity<AhdPage<AhdRows.ItemRow>> getItems(AhdItemFilter filter) {
        access.requireClientView();
        return ResponseEntity.ok(queryService.items(filter));
    }

    @GetMapping("/users")
    public ResponseEntity<List<CbsSourceRows.User>> getAssignableUsers() {
        access.requireManage();
        return ResponseEntity.ok(queryService.assignableUsers());
    }

    @GetMapping("/assignees")
    public ResponseEntity<List<String>> getAssignees() {
        access.requireClientView();
        return ResponseEntity.ok(queryService.assignees());
    }

    // Clinical actions
    @GetMapping("/actions/{id}")
    public ResponseEntity<AhdItemDetailDto> getAction(@PathVariable long id) {
        access.requireClientView();
        return ResponseEntity.ok(queryService.action(id));
    }

    @PostMapping("/actions/{id}/assign")
    public ResponseEntity<AhdItemDetailDto> assignAction(@PathVariable long id, @Valid @RequestBody AhdRequests.Assign request) {
        access.requireManage();
        return ResponseEntity.ok(workflow.assignAction(id, request));
    }

    @PostMapping("/actions/{id}/follow-up")
    public ResponseEntity<AhdItemDetailDto> followUpAction(@PathVariable long id, @Valid @RequestBody AhdRequests.FollowUp request) {
        access.requireManage();
        return ResponseEntity.ok(workflow.followUpAction(id, request));
    }

    @PostMapping("/actions/{id}/verify")
    public ResponseEntity<AhdItemDetailDto> verifyAction(@PathVariable long id) {
        access.requireManage();
        return ResponseEntity.ok(workflow.verifyAction(id));
    }

    @PostMapping("/actions/{id}/escalate")
    public ResponseEntity<AhdItemDetailDto> escalateAction(@PathVariable long id, @Valid @RequestBody AhdRequests.Escalate request) {
        access.requireManage();
        return ResponseEntity.ok(workflow.escalateAction(id, request));
    }

    @PostMapping("/actions/{id}/close-exception")
    public ResponseEntity<AhdItemDetailDto> closeAction(@PathVariable long id, @Valid @RequestBody AhdRequests.Note request) {
        access.requireApprove();
        return ResponseEntity.ok(workflow.closeActionByException(id, request));
    }

    // DQ findings
    @GetMapping("/findings/{id}")
    public ResponseEntity<AhdItemDetailDto> getFinding(@PathVariable long id) {
        access.requireClientView();
        return ResponseEntity.ok(queryService.finding(id));
    }

    @PostMapping("/findings/{id}/assign")
    public ResponseEntity<AhdItemDetailDto> assignFinding(@PathVariable long id, @Valid @RequestBody AhdRequests.Assign request) {
        access.requireManage();
        return ResponseEntity.ok(workflow.assignFinding(id, request));
    }

    @PostMapping("/findings/{id}/start-review")
    public ResponseEntity<AhdItemDetailDto> startReview(@PathVariable long id) {
        access.requireManage();
        return ResponseEntity.ok(workflow.startFindingReview(id));
    }

    @PostMapping("/findings/{id}/correction")
    public ResponseEntity<AhdItemDetailDto> recordCorrection(@PathVariable long id, @Valid @RequestBody AhdRequests.FollowUp request) {
        access.requireManage();
        return ResponseEntity.ok(workflow.recordCorrection(id, request));
    }

    @PostMapping("/findings/{id}/revalidate")
    public ResponseEntity<AhdItemDetailDto> revalidate(@PathVariable long id) {
        access.requireManage();
        return ResponseEntity.ok(workflow.revalidate(id));
    }

    @PostMapping("/findings/{id}/escalate")
    public ResponseEntity<AhdItemDetailDto> escalateFinding(@PathVariable long id, @Valid @RequestBody AhdRequests.Escalate request) {
        access.requireManage();
        return ResponseEntity.ok(workflow.escalateFinding(id, request));
    }

    @PostMapping("/findings/{id}/close-exception")
    public ResponseEntity<AhdItemDetailDto> closeFinding(@PathVariable long id, @Valid @RequestBody AhdRequests.Note request) {
        access.requireApprove();
        return ResponseEntity.ok(workflow.closeFindingByException(id, request));
    }

    // Reports & Exports
    @GetMapping("/reports/summary")
    public ResponseEntity<AhdReportDto> getReport(AhdItemFilter filter) {
        access.requireView();
        return ResponseEntity.ok(queryService.report(filter));
    }

    @GetMapping("/reports/export")
    public ResponseEntity<byte[]> export(@RequestParam String report, AhdItemFilter filter) {
        access.requireExport();
        return exportService.export(report, filter);
    }
}
