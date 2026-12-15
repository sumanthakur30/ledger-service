package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import com.shopmanagement.ledgerservice.dto.AccountingSettingsResponse;
import com.shopmanagement.ledgerservice.dto.UpdateAccountingSettingsRequest;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.ShopAccountingSettings;
import com.shopmanagement.ledgerservice.repository.ShopAccountingSettingsRepository;

class AccountingSettingsServiceTest {

    private ShopAccountingSettingsRepository repository;
    private AccountingSettingsService service;

    @BeforeEach
    void setUp() {
        repository = mock(ShopAccountingSettingsRepository.class);
        service = new AccountingSettingsService(repository);
        threadLocal("currentTenantId").set(1L);
        threadLocal("currentShopId").set("SHOP-1");
        threadLocal("currentRole").set("SHOP_OWNER");
        threadLocal("currentPermissions").set(List.of("MANAGE_FINANCE"));
    }

    @AfterEach
    void tearDown() {
        threadLocal("currentTenantId").remove();
        threadLocal("currentShopId").remove();
        threadLocal("currentRole").remove();
        threadLocal("currentPermissions").remove();
    }

    @Test
    void getSettingsDefaultsToWavgAndBuiltInAccountMapWhenNoRow() {
        when(repository.findByTenantIdAndShopId(1L, "SHOP-1")).thenReturn(Optional.empty());

        AccountingSettingsResponse response = service.getSettings();

        assertEquals(AccountingSettingsService.VALUATION_WAVG, response.getInventoryValuationMethod());
        assertTrue(response.getAccountMapOverrides().isEmpty());
        assertEquals("1200", response.getAccountMap().get(GlobalAccountMap.KEY_INVENTORY));
        assertEquals("5300", response.getAccountMap().get(GlobalAccountMap.KEY_COGS));
        assertEquals("4000", response.getAccountMap().get(GlobalAccountMap.KEY_SALES));
        assertEquals("1100", response.getAccountMap().get(GlobalAccountMap.KEY_AR));
        assertEquals("2000", response.getAccountMap().get(GlobalAccountMap.KEY_AP));
    }

    @Test
    void effectiveAccountMapAppliesOverrides() {
        ShopAccountingSettings row = new ShopAccountingSettings();
        row.setTenantId(1L);
        row.setShopId("SHOP-1");
        row.setInventoryValuationMethod(AccountingSettingsService.VALUATION_FIFO);
        Map<String, String> overrides = new LinkedHashMap<>();
        overrides.put(GlobalAccountMap.KEY_SALES, "4050");
        row.setAccountMapOverrides(overrides);
        when(repository.findByTenantIdAndShopId(1L, "SHOP-1")).thenReturn(Optional.of(row));

        Map<String, String> map = service.effectiveAccountMap();

        assertEquals("4050", map.get(GlobalAccountMap.KEY_SALES));
        assertEquals("1200", map.get(GlobalAccountMap.KEY_INVENTORY));
    }

    @Test
    void updatePersistsFifoAndOverrides() {
        when(repository.findByTenantIdAndShopId(1L, "SHOP-1")).thenReturn(Optional.empty());
        when(repository.save(any(ShopAccountingSettings.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateAccountingSettingsRequest request = new UpdateAccountingSettingsRequest();
        request.setInventoryValuationMethod("fifo");
        Map<String, String> overrides = new LinkedHashMap<>();
        overrides.put(GlobalAccountMap.KEY_COGS, "5310");
        request.setAccountMapOverrides(overrides);

        AccountingSettingsResponse response = service.update(request);

        assertEquals(AccountingSettingsService.VALUATION_FIFO, response.getInventoryValuationMethod());
        assertEquals("5310", response.getAccountMap().get(GlobalAccountMap.KEY_COGS));
        ArgumentCaptor<ShopAccountingSettings> captor = ArgumentCaptor.forClass(ShopAccountingSettings.class);
        verify(repository).save(captor.capture());
        assertEquals(AccountingSettingsService.VALUATION_FIFO, captor.getValue().getInventoryValuationMethod());
        assertEquals("5310", captor.getValue().getAccountMapOverrides().get(GlobalAccountMap.KEY_COGS));
    }

    @Test
    void updateRejectsUnknownValuationMethod() {
        UpdateAccountingSettingsRequest request = new UpdateAccountingSettingsRequest();
        request.setInventoryValuationMethod("LIFO");
        assertThrows(IllegalArgumentException.class, () -> service.update(request));
    }

    @SuppressWarnings("unchecked")
    private <T> ThreadLocal<T> threadLocal(String fieldName) {
        return (ThreadLocal<T>) ReflectionTestUtils.getField(RequestIdFilter.class, fieldName);
    }
}
