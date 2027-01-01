package com.shopmanagement.ledgerservice.freshstart;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.shopmanagement.ledgerservice.freshstart.ShopFreshStartEngine.FreshStartImpact;
import com.shopmanagement.ledgerservice.freshstart.ShopFreshStartService.FreshStartRequest;

@RestController
@RequestMapping("/ledger/admin/fresh-start")
public class ShopFreshStartController {

    private final ShopFreshStartService freshStartService;

    public ShopFreshStartController(ShopFreshStartService freshStartService) {
        this.freshStartService = freshStartService;
    }

    @PostMapping("/impact")
    public FreshStartImpact impact(
            @RequestHeader(value = "X-Internal-Api-Key", required = false) String internalKey,
            @RequestHeader(value = "X-Auth-Role", required = false) String role,
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantHeader,
            @RequestHeader(value = "X-Shop-Id", required = false) String shopHeader,
            @RequestBody FreshStartRequest request) {
        return freshStartService.impact(internalKey, role, tenantHeader, shopHeader, request);
    }

    @PostMapping("/execute")
    public FreshStartImpact execute(
            @RequestHeader(value = "X-Internal-Api-Key", required = false) String internalKey,
            @RequestHeader(value = "X-Auth-Role", required = false) String role,
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantHeader,
            @RequestHeader(value = "X-Shop-Id", required = false) String shopHeader,
            @RequestBody FreshStartRequest request) {
        return freshStartService.execute(internalKey, role, tenantHeader, shopHeader, request);
    }
}
