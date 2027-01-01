package com.shopmanagement.ledgerservice.freshstart;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.shopmanagement.ledgerservice.freshstart.ShopFreshStartEngine.FreshStartImpact;

@Service
public class ShopFreshStartService {

    private final ShopFreshStartEngine engine;
    private final String internalApiKey;

    public ShopFreshStartService(
            ShopFreshStartEngine engine,
            @Value("${security.jwt.internal-api-key:${SECURITY_INTERNAL_API_KEY:${SECURITY_INVITE_INTERNAL_KEY:}}}") String internalApiKey) {
        this.engine = engine;
        this.internalApiKey = internalApiKey;
    }

    public FreshStartImpact impact(String providedKey, String role, String tenantHeader, String shopHeader, FreshStartRequest request) {
        authorize(providedKey, role, tenantHeader, shopHeader, request);
        return engine.impact(request.tenantId(), request.shopId().trim(), request.singleShopTenant());
    }

    public FreshStartImpact execute(String providedKey, String role, String tenantHeader, String shopHeader, FreshStartRequest request) {
        authorize(providedKey, role, tenantHeader, shopHeader, request);
        FreshStartImpact impact = engine.impact(request.tenantId(), request.shopId().trim(), request.singleShopTenant());
        if (!impact.unknown().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Unclassified shop tables have rows: " + String.join(", ", impact.unknown()));
        }
        engine.execute(request.tenantId(), request.shopId().trim(), request.singleShopTenant());
        
        return impact;
    }

    private void authorize(String providedKey, String role, String tenantHeader, String shopHeader, FreshStartRequest request) {
        if (request == null || request.tenantId() <= 0 || request.shopId() == null || request.shopId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tenant id and shop id are required");
        }
        if (internalApiKey == null || internalApiKey.isBlank() || providedKey == null || !internalApiKey.equals(providedKey)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Forbidden");
        }
        if (!"SUPER_ADMIN".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "SUPER_ADMIN required");
        }
        if (tenantHeader == null || !tenantHeader.equals(String.valueOf(request.tenantId()))
                || shopHeader == null || !shopHeader.equals(request.shopId().trim())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tenant and shop headers must match the fresh-start request");
        }
    }

    public record FreshStartRequest(long tenantId, String shopId, boolean singleShopTenant) {
    }
}
