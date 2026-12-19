package com.shopmanagement.ledgerservice.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopmanagement.ledgerservice.model.CashbookAuditLog;
import com.shopmanagement.ledgerservice.repository.CashbookAuditLogRepository;

@Service
public class CashbookAuditService {

    private final CashbookAuditLogRepository repository;
    private final ObjectMapper objectMapper;

    public CashbookAuditService(CashbookAuditLogRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void record(String entityType, Long entityId, String action, Object oldValues, Object newValues, String reason) {
        CashbookAuditLog row = new CashbookAuditLog();
        row.setTenantId(FinanceAccess.requireTenantId());
        row.setShopId(FinanceAccess.requireShopId());
        row.setEntityType(entityType);
        row.setEntityId(entityId);
        row.setAction(action);
        row.setActor(FinanceAccess.currentUsername());
        row.setOldValues(write(oldValues));
        row.setNewValues(write(newValues));
        row.setReason(reason);
        repository.save(row);
    }

    @Transactional(readOnly = true)
    public List<CashbookAuditLog> history(String entityType, Long entityId) {
        FinanceAccess.requireFinanceAccess();
        return repository.findByTenantIdAndShopIdAndEntityTypeAndEntityIdOrderByIdDesc(
                FinanceAccess.requireTenantId(), FinanceAccess.requireShopId(), entityType, entityId);
    }

    private String write(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return String.valueOf(value);
        }
    }
}
