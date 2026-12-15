package com.shopmanagement.ledgerservice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Go-live opening trial balance. Amounts are NUMERIC-scale ({@link BigDecimal});
 * the posted voucher still stores line money as DOUBLE until a future migration.
 */
public class OpeningBalanceRequest {

    /** Defaults to the fiscal year start date when null. */
    private LocalDate asOf;
    private String narration;
    private List<OpeningBalanceLine> lines = new ArrayList<>();

    public LocalDate getAsOf() {
        return asOf;
    }

    public void setAsOf(LocalDate asOf) {
        this.asOf = asOf;
    }

    public String getNarration() {
        return narration;
    }

    public void setNarration(String narration) {
        this.narration = narration;
    }

    public List<OpeningBalanceLine> getLines() {
        return lines;
    }

    public void setLines(List<OpeningBalanceLine> lines) {
        this.lines = lines != null ? lines : new ArrayList<>();
    }

    public static class OpeningBalanceLine {
        private Long accountId;
        private String accountCode;
        private BigDecimal debit;
        private BigDecimal credit;
        private String lineNarration;
        private Long partyId;
        private String partyType;

        public Long getAccountId() {
            return accountId;
        }

        public void setAccountId(Long accountId) {
            this.accountId = accountId;
        }

        public String getAccountCode() {
            return accountCode;
        }

        public void setAccountCode(String accountCode) {
            this.accountCode = accountCode;
        }

        public BigDecimal getDebit() {
            return debit;
        }

        public void setDebit(BigDecimal debit) {
            this.debit = debit;
        }

        public BigDecimal getCredit() {
            return credit;
        }

        public void setCredit(BigDecimal credit) {
            this.credit = credit;
        }

        public String getLineNarration() {
            return lineNarration;
        }

        public void setLineNarration(String lineNarration) {
            this.lineNarration = lineNarration;
        }

        public Long getPartyId() {
            return partyId;
        }

        public void setPartyId(Long partyId) {
            this.partyId = partyId;
        }

        public String getPartyType() {
            return partyType;
        }

        public void setPartyType(String partyType) {
            this.partyType = partyType;
        }
    }
}
