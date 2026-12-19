package com.shopmanagement.ledgerservice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public class OtherIncomeRequest {
    private LocalDate entryDate;
    private String incomeTypeCode;
    private BigDecimal amount;
    private String paymentMode;
    private String cashAccountCode;
    private String payerName;
    private String narration;
    private Long branchId;
    private String referenceNo;
    private String notes;
    private String chequeNo;
    private LocalDate chequeDate;
    private String attachmentUri;

    public LocalDate getEntryDate() { return entryDate; }
    public void setEntryDate(LocalDate entryDate) { this.entryDate = entryDate; }
    public String getIncomeTypeCode() { return incomeTypeCode; }
    public void setIncomeTypeCode(String incomeTypeCode) { this.incomeTypeCode = incomeTypeCode; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getPaymentMode() { return paymentMode; }
    public void setPaymentMode(String paymentMode) { this.paymentMode = paymentMode; }
    public String getCashAccountCode() { return cashAccountCode; }
    public void setCashAccountCode(String cashAccountCode) { this.cashAccountCode = cashAccountCode; }
    public String getPayerName() { return payerName; }
    public void setPayerName(String payerName) { this.payerName = payerName; }
    public String getNarration() { return narration; }
    public void setNarration(String narration) { this.narration = narration; }
    public Long getBranchId() { return branchId; }
    public void setBranchId(Long branchId) { this.branchId = branchId; }
    public String getReferenceNo() { return referenceNo; }
    public void setReferenceNo(String referenceNo) { this.referenceNo = referenceNo; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public String getChequeNo() { return chequeNo; }
    public void setChequeNo(String chequeNo) { this.chequeNo = chequeNo; }
    public LocalDate getChequeDate() { return chequeDate; }
    public void setChequeDate(LocalDate chequeDate) { this.chequeDate = chequeDate; }
    public String getAttachmentUri() { return attachmentUri; }
    public void setAttachmentUri(String attachmentUri) { this.attachmentUri = attachmentUri; }
}
