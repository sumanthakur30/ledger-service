package com.shopmanagement.ledgerservice.freshstart;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ShopFreshStartEngine {

    private static final Pattern IDENT = Pattern.compile("^[a-z][a-z0-9_]*$");

    private final JdbcTemplate jdbc;
    private final ShopFreshStartCatalog catalog;

    public ShopFreshStartEngine(JdbcTemplate jdbc, ShopFreshStartCatalog catalog) {
        this.jdbc = jdbc;
        this.catalog = catalog;
    }

    public FreshStartImpact impact(long tenantId, String shopId, boolean singleShopTenant) {
        return inspect(tenantId, shopId, singleShopTenant);
    }

    @Transactional
    public FreshStartImpact execute(long tenantId, String shopId, boolean singleShopTenant) {
        FreshStartImpact before = inspect(tenantId, shopId, singleShopTenant);
        if (!before.unknown().isEmpty()) {
            throw new IllegalStateException("Unclassified shop tables have rows: " + String.join(", ", before.unknown()));
        }
        catalog.beforeDelete(jdbc, tenantId, shopId, singleShopTenant);
        for (FreshStartTable table : deleteOrder(before.tables())) {
            if (!"WIPE".equals(table.action()) || table.rowCount() <= 0) {
                continue;
            }
            jdbc.update("DELETE FROM " + ident(table.tableName()) + " WHERE " + table.whereSql());
            Long leftover = jdbc.queryForObject(
                    "SELECT count(*) FROM " + ident(table.tableName()) + " WHERE " + table.whereSql(),
                    Long.class);
            if (leftover != null && leftover > 0) {
                throw new IllegalStateException(table.tableName() + " leftover=" + leftover);
            }
        }
        catalog.afterDelete(jdbc, tenantId, shopId);
        FreshStartImpact after = inspect(tenantId, shopId, singleShopTenant);
        if (after.wipeRows() != 0) {
            throw new IllegalStateException("Fresh start left " + after.wipeRows() + " wipe rows");
        }
        return before;
    }

    private FreshStartImpact inspect(long tenantId, String shopId, boolean singleShopTenant) {
        Map<String, Map<String, String>> columns = loadColumns();
        Set<String> tables = columns.keySet();
        List<FreshStartTable> planned = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        Set<String> seenWipe = new LinkedHashSet<>();

        for (String table : tables.stream().sorted().toList()) {
            Map<String, String> cols = columns.get(table);
            if (shopScoped(cols)) {
                String where = shopWhere(tenantId, shopId);
                if (catalog.customerUsersOnly() && "users".equals(table)) {
                    long staff = count(table, where + " AND role <> 'CUSTOMER'");
                    long customers = count(table, where + " AND role = 'CUSTOMER'");
                    if (staff > 0) {
                        planned.add(new FreshStartTable(table, "KEEP", staff, where + " AND role <> 'CUSTOMER'"));
                    }
                    if (customers > 0) {
                        planned.add(new FreshStartTable(table, "WIPE", customers, where + " AND role = 'CUSTOMER'"));
                        seenWipe.add(table);
                    }
                    continue;
                }
                long n = count(table, where);
                if (n == 0) {
                    continue;
                }
                if (catalog.keep().contains(table)) {
                    planned.add(new FreshStartTable(table, "KEEP", n, where));
                } else if (catalog.wipe().contains(table)) {
                    planned.add(new FreshStartTable(table, "WIPE", n, where));
                    seenWipe.add(table);
                } else {
                    unknown.add(table + "=" + n);
                }
            } else if (singleShopTenant && cols.containsKey("tenant_id") && !cols.containsKey("shop_id")) {
                String where = "tenant_id = " + tenantId;
                long n = count(table, where);
                if (n == 0) {
                    continue;
                }
                if (catalog.keep().contains(table)) {
                    planned.add(new FreshStartTable(table, "KEEP", n, where));
                } else if (catalog.wipe().contains(table)) {
                    planned.add(new FreshStartTable(table, "WIPE", n, where));
                    seenWipe.add(table);
                } else {
                    unknown.add(table + "=" + n);
                }
            }
        }

        for (ChildLink child : catalog.children()) {
            if (!tables.contains(child.child()) || !tables.contains(child.parent())) {
                continue;
            }
            if (seenWipe.contains(child.child()) || catalog.keep().contains(child.child())) {
                continue;
            }
            String parentSql = parentIdsSql(columns.get(child.parent()), child.parent(), tenantId, shopId, singleShopTenant);
            if (parentSql == null) {
                continue;
            }
            String where = ident(child.childColumn()) + " IN (" + parentSql + ")";
            long n = count(child.child(), where);
            if (n > 0) {
                planned.add(new FreshStartTable(child.child(), "WIPE", n, where));
                seenWipe.add(child.child());
            }
        }

        for (Fk fk : loadForeignKeys()) {
            if (!seenWipe.contains(fk.parent()) || catalog.keep().contains(fk.child()) || seenWipe.contains(fk.child())) {
                continue;
            }
            if (!"id".equals(fk.parentColumn()) || !tables.contains(fk.child())) {
                continue;
            }
            String parentSql = parentIdsSql(columns.get(fk.parent()), fk.parent(), tenantId, shopId, singleShopTenant);
            if (parentSql == null && columns.getOrDefault(fk.parent(), Map.of()).containsKey("tenant_id")) {
                parentSql = "SELECT id FROM " + ident(fk.parent()) + " WHERE tenant_id = " + tenantId;
            }
            if (parentSql == null) {
                continue;
            }
            String where = ident(fk.childColumn()) + " IN (" + parentSql + ")";
            long n = count(fk.child(), where);
            if (n > 0) {
                planned.add(new FreshStartTable(fk.child(), "WIPE", n, where));
                seenWipe.add(fk.child());
            }
        }

        long wipeRows = planned.stream().filter(row -> "WIPE".equals(row.action())).mapToLong(FreshStartTable::rowCount).sum();
        long keepRows = planned.stream().filter(row -> "KEEP".equals(row.action())).mapToLong(FreshStartTable::rowCount).sum();
        return new FreshStartImpact(catalog.source(), wipeRows, keepRows, planned, unknown);
    }

    private List<FreshStartTable> deleteOrder(List<FreshStartTable> tables) {
        List<FreshStartTable> wipe = tables.stream().filter(row -> "WIPE".equals(row.action())).toList();
        Map<String, Set<String>> dependents = new LinkedHashMap<>();
        for (FreshStartTable row : wipe) {
            dependents.put(row.tableName(), new LinkedHashSet<>());
        }
        for (Fk fk : loadForeignKeys()) {
            if (dependents.containsKey(fk.parent()) && dependents.containsKey(fk.child()) && !fk.parent().equals(fk.child())) {
                dependents.get(fk.parent()).add(fk.child());
            }
        }
        for (ChildLink child : catalog.children()) {
            if (dependents.containsKey(child.parent()) && dependents.containsKey(child.child())) {
                dependents.get(child.parent()).add(child.child());
            }
        }
        List<FreshStartTable> ordered = new ArrayList<>();
        Set<String> remaining = new LinkedHashSet<>(dependents.keySet());
        while (!remaining.isEmpty()) {
            List<String> ready = remaining.stream()
                    .filter(table -> dependents.get(table).stream().noneMatch(remaining::contains))
                    .sorted()
                    .toList();
            if (ready.isEmpty()) {
                ready = remaining.stream().sorted().toList();
            }
            for (String table : ready) {
                remaining.remove(table);
                wipe.stream().filter(row -> row.tableName().equals(table)).forEach(ordered::add);
            }
        }
        return ordered;
    }

    private Map<String, Map<String, String>> loadColumns() {
        Map<String, Map<String, String>> columns = new LinkedHashMap<>();
        jdbc.query(
                "SELECT table_name, column_name, data_type FROM information_schema.columns WHERE table_schema = current_schema()",
                rs -> {
                    String table = rs.getString(1).toLowerCase(Locale.ROOT);
                    String column = rs.getString(2).toLowerCase(Locale.ROOT);
                    String type = rs.getString(3).toLowerCase(Locale.ROOT);
                    columns.computeIfAbsent(table, key -> new LinkedHashMap<>()).put(column, type);
                });
        return columns;
    }

    private List<Fk> loadForeignKeys() {
        List<Fk> fks = new ArrayList<>();
        jdbc.query(
                """
                SELECT tc.table_name, kcu.column_name, ccu.table_name, ccu.column_name
                  FROM information_schema.table_constraints tc
                  JOIN information_schema.key_column_usage kcu
                    ON tc.constraint_name = kcu.constraint_name
                   AND tc.table_schema = kcu.table_schema
                  JOIN information_schema.constraint_column_usage ccu
                    ON ccu.constraint_name = tc.constraint_name
                   AND ccu.table_schema = tc.table_schema
                 WHERE tc.constraint_type = 'FOREIGN KEY'
                   AND tc.table_schema = current_schema()
                """,
                rs -> {
                    fks.add(new Fk(
                            rs.getString(1).toLowerCase(Locale.ROOT),
                            rs.getString(2).toLowerCase(Locale.ROOT),
                            rs.getString(3).toLowerCase(Locale.ROOT),
                            rs.getString(4).toLowerCase(Locale.ROOT)));
                });
        return fks;
    }

    private boolean shopScoped(Map<String, String> cols) {
        if (!cols.containsKey("shop_id") || !cols.containsKey("tenant_id")) {
            return false;
        }
        String type = cols.get("shop_id");
        return type.contains("char") || type.contains("text");
    }

    private String parentIdsSql(Map<String, String> cols, String parent, long tenantId, String shopId, boolean singleShopTenant) {
        if (cols == null) {
            return null;
        }
        if (shopScoped(cols)) {
            return "SELECT id FROM " + ident(parent) + " WHERE " + shopWhere(tenantId, shopId);
        }
        if (singleShopTenant && cols.containsKey("tenant_id") && !cols.containsKey("shop_id")) {
            return "SELECT id FROM " + ident(parent) + " WHERE tenant_id = " + tenantId;
        }
        return null;
    }

    private long count(String table, String where) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM " + ident(table) + " WHERE " + where, Long.class);
        return n == null ? 0 : n;
    }

    private static String shopWhere(long tenantId, String shopId) {
        return "shop_id = '" + shopId.replace("'", "''") + "' AND tenant_id = " + tenantId;
    }

    private static String ident(String name) {
        if (name == null || !IDENT.matcher(name).matches()) {
            throw new IllegalArgumentException("Unsafe identifier");
        }
        return name;
    }

    public record FreshStartImpact(String source, long wipeRows, long keepRows, List<FreshStartTable> tables, List<String> unknown) {
    }

    public record FreshStartTable(String tableName, String action, long rowCount, String whereSql) {
    }

    private record Fk(String child, String childColumn, String parent, String parentColumn) {
    }

    public record ChildLink(String child, String childColumn, String parent) {
    }
}
