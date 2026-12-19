package com.shopmanagement.ledgerservice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public class CashTransferRequest {
    private LocalDate transferDate;
    private String fromAccountCode;
    private String toAccountCode;
    private BigDecimal amount;
    private String referenceNo;
    private String narration;

    public LocalDate getTransferDate() { return transferDate; }
    public void setTransferDate(LocalDate transferDate) { this.transferDate = transferDate; }
    public String getFromAccountCode() { return fromAccountCode; }
    public void setFromAccountCode(String fromAccountCode) { this.fromAccountCode = fromAccountCode; }
    public String getToAccountCode() { return toAccountCode; }
    public void setToAccountCode(String toAccountCode) { this.toAccountCode = toAccountCode; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getReferenceNo() { return referenceNo; }
    public void setReferenceNo(String referenceNo) { this.referenceNo = referenceNo; }
    public String getNarration() { return narration; }
    public void setNarration(String narration) { this.narration = narration; }
}
