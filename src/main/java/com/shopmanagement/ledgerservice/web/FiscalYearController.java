package com.shopmanagement.ledgerservice.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.shopmanagement.ledgerservice.dto.CreateFiscalYearRequest;
import com.shopmanagement.ledgerservice.dto.FiscalYearResponse;
import com.shopmanagement.ledgerservice.dto.OpeningBalanceRequest;
import com.shopmanagement.ledgerservice.dto.OpeningBalanceResponse;
import com.shopmanagement.ledgerservice.service.FiscalYearService;
import com.shopmanagement.ledgerservice.service.OpeningBalanceService;

@RestController
@RequestMapping("/api/v1/ledger/fiscal-years")
public class FiscalYearController {

    private final FiscalYearService fiscalYearService;
    private final OpeningBalanceService openingBalanceService;

    public FiscalYearController(
            FiscalYearService fiscalYearService,
            OpeningBalanceService openingBalanceService) {
        this.fiscalYearService = fiscalYearService;
        this.openingBalanceService = openingBalanceService;
    }

    @GetMapping
    public List<FiscalYearResponse> list() {
        return fiscalYearService.list();
    }

    @GetMapping("/current")
    public FiscalYearResponse current() {
        return fiscalYearService.current();
    }

    @GetMapping("/{id:\\d+}")
    public FiscalYearResponse get(@PathVariable Long id) {
        return fiscalYearService.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FiscalYearResponse create(@RequestBody CreateFiscalYearRequest request) {
        return fiscalYearService.create(request);
    }

    @PostMapping("/{id:\\d+}/close")
    public FiscalYearResponse close(@PathVariable Long id) {
        return fiscalYearService.close(id);
    }

    /**
     * Go-live opening balances for an OPEN fiscal year. Posts a balanced {@code OPENING}
     * voucher (source {@code OPENING_BALANCE}) and sets {@code opening_transferred=true}.
     * Idempotent — re-post returns the existing voucher without rewriting lines.
     */
    @PostMapping("/{id:\\d+}/opening-balances")
    @ResponseStatus(HttpStatus.CREATED)
    public OpeningBalanceResponse postOpeningBalances(
            @PathVariable Long id,
            @RequestBody OpeningBalanceRequest request) {
        return openingBalanceService.post(id, request);
    }

    /** Returns the go-live opening balance voucher for the fiscal year, if posted. */
    @GetMapping("/{id:\\d+}/opening-balances")
    public OpeningBalanceResponse getOpeningBalances(@PathVariable Long id) {
        return openingBalanceService.get(id);
    }
}
