package com.shopmanagement.ledgerservice.web;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.shopmanagement.ledgerservice.dto.CashClosingRequest;
import com.shopmanagement.ledgerservice.dto.CashTransferRequest;
import com.shopmanagement.ledgerservice.dto.CashbookDashboardResponse;
import com.shopmanagement.ledgerservice.dto.VoidReasonRequest;
import com.shopmanagement.ledgerservice.model.CashClosing;
import com.shopmanagement.ledgerservice.model.CashTransfer;
import com.shopmanagement.ledgerservice.model.CashbookAuditLog;
import com.shopmanagement.ledgerservice.service.CashClosingService;
import com.shopmanagement.ledgerservice.service.CashTransferService;
import com.shopmanagement.ledgerservice.service.CashbookAuditService;
import com.shopmanagement.ledgerservice.service.CashbookDashboardService;

@RestController
@RequestMapping("/api/v1/ledger/cashbook")
public class CashbookOpsController {

    private final CashbookDashboardService dashboardService;
    private final CashTransferService transferService;
    private final CashClosingService closingService;
    private final CashbookAuditService auditService;

    public CashbookOpsController(
            CashbookDashboardService dashboardService,
            CashTransferService transferService,
            CashClosingService closingService,
            CashbookAuditService auditService) {
        this.dashboardService = dashboardService;
        this.transferService = transferService;
        this.closingService = closingService;
        this.auditService = auditService;
    }

    @GetMapping("/dashboard")
    public CashbookDashboardResponse dashboard(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return dashboardService.dashboard(from, to);
    }

    @GetMapping("/transfers")
    public List<CashTransfer> listTransfers(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return transferService.list(from, to);
    }

    @GetMapping("/transfers/{id:\\d+}")
    public CashTransfer getTransfer(@PathVariable Long id) {
        return transferService.get(id);
    }

    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public CashTransfer createTransfer(@RequestBody CashTransferRequest request) {
        return transferService.create(request);
    }

    @PostMapping("/transfers/{id:\\d+}/void")
    public CashTransfer voidTransfer(
            @PathVariable Long id,
            @RequestBody(required = false) VoidReasonRequest request) {
        return transferService.voidTransfer(id, request != null ? request.getReason() : null);
    }

    @GetMapping("/closing/preview")
    public Map<String, Object> previewClosing(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return closingService.preview(date);
    }

    @GetMapping("/closings")
    public List<CashClosing> listClosings(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return closingService.list(from, to);
    }

    @PostMapping("/closing")
    public CashClosing closeDay(@RequestBody CashClosingRequest request) {
        return closingService.close(request);
    }

    @PostMapping("/closing/reopen")
    public CashClosing reopenDay(@RequestBody CashClosingRequest request) {
        return closingService.reopen(
                request != null ? request.getCloseDate() : null,
                request != null ? request.getReason() : null);
    }

    @GetMapping("/audit")
    public List<CashbookAuditLog> audit(
            @RequestParam String entityType,
            @RequestParam Long entityId) {
        return auditService.history(entityType, entityId);
    }
}
