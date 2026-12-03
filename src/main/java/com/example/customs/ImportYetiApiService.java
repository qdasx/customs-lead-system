package com.example.customs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ImportYeti 官方 API 直连（data.importyeti.com/v1.0）。
 *
 * 数据源头是美国 CBP 上报的海运提单公开记录（ImportYeti 经 FOIA 获取后整理成搜索产品）。
 * 与 Parse.bot 中转层（FreeCustomsService）同一底层数据，但官方直连可拿到
 * 带邮箱/电话/官网/HS 编码的完整公司画像，且不受中转方每月次数限制。
 *
 * 认证：注册 https://data.importyeti.com 拿 API Key，请求头 IYApiKey。
 * 若未配置 Key，搜索/详情回落到 Parse.bot（现有 FreeCustomsService）。
 *
 * 端点（官方 Swagger）：
 *   GET /v1.0/company/search?name={q}&page_size=N
 *   GET /v1.0/company/{slug}                      公司画像（含邮箱/电话/官网/HS/供应商）
 *   GET /v1.0/supplier/search?name={q}&page_size=N
 *   GET /v1.0/supplier/{slug}                     供应商画像
 *   GET /v1.0/product/{hs}/suppliers?page_size=N  按 HS 编码搜供应商
 *   GET /v1.0/product/{hs}/companies?page_size=N  按 HS 编码搜进口商
 *   GET /v1.0/company/{slug}/bols                 公司提单列表
 */
@Service
public class ImportYetiApiService {

    private static final Logger log = LoggerFactory.getLogger(ImportYetiApiService.class);
    private static final String BASE = "https://data.importyeti.com/v1.0";

    private final SettingsService settings;
    private final AppProxy appProxy;
    private final ObjectMapper mapper = new ObjectMapper();

    public ImportYetiApiService(SettingsService settings, AppProxy appProxy) {
        this.settings = settings;
        this.appProxy = appProxy;
    }

    /** 是否配置了官方 API Key。 */
    public boolean configured() {
        return settings.importyetiApiKey() != null && !settings.importyetiApiKey().isBlank();
    }

    /** 官方 key。 */
    public String apiKey() {
        return settings.importyetiApiKey();
    }

    /** 测试 Key：调用一个轻量端点验证有效性。 */
    public Map<String, Object> test(String key) {
        Map<String, Object> r = new LinkedHashMap<>();
        if (key == null || key.isBlank()) {
            r.put("ok", false);
            r.put("message", "请先填写 ImportYeti API Key");
            return r;
        }
        try {
            String body = get("/company/search?name=apple&page_size=1", key);
            JsonNode root = mapper.readTree(body);
            String msg = root.path("message").asText("");
            if (root.has("statusCode") || !msg.isBlank()) {
                r.put("ok", false);
                r.put("message", "接口错误(" + root.path("statusCode").asText("") + ")：" + msg);
                return r;
            }
            JsonNode data = root.path("data");
            int n = data.isArray() ? data.size() : 0;
            r.put("ok", true);
            r.put("message", "API Key 有效（credits=" + root.path("creditsRemaining").asText("?") + "，返回 " + n + " 条）");
        } catch (Exception e) {
            r.put("ok", false);
            r.put("message", "测试失败：" + e.getMessage());
        }
        return r;
    }

    /** 搜索进口商（company）或供应商，关键词即公司名片段。 */
    public List<Map<String, Object>> search(String keyword, int max) throws Exception {
        String key = apiKey();
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("未配置 ImportYeti 官方 API Key");
        }
        int cap = Math.min(Math.max(max, 1), 100);
        List<Map<String, Object>> out = new ArrayList<>();
        // company + supplier 各查一半，保证两类客户都覆盖
        fetchSerp("/v1.0/company/search", keyword, (cap + 1) / 2, key, out);
        if (out.size() < cap) {
            fetchSerp("/v1.0/supplier/search", keyword, cap - out.size(), key, out);
        }
        return out;
    }

    private void fetchSerp(String pathTpl, String keyword, int size, String key, List<Map<String, Object>> out)
            throws Exception {
        String q = URLEncoder.encode(keyword.trim(), StandardCharsets.UTF_8);
        String body = get(pathTpl + (pathTpl.contains("?") ? "&" : "?") + "name=" + q + "&page_size=" + size, key);
        JsonNode root = mapper.readTree(body);
        JsonNode data = root.path("data");
        if (!data.isArray()) {
            log.warn("ImportYeti 搜索无 data：{}", root.path("message").asText(""));
            return;
        }
        for (JsonNode s : data) {
            if (out.size() >= size) break;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", s.path("title").asText(""));
            row.put("countryCode", s.path("countryCode").asText(""));
            row.put("type", s.path("type").asText(""));
            row.put("address", s.path("address").asText(""));
            row.put("totalShipments", s.path("totalShipments").asLong(0));
            row.put("mostRecentShipment", s.path("mostRecentShipment").asText(""));
            row.put("key", s.path("key").asText(""));
            row.put("topSuppliers", s.path("topSuppliers").toString());
            row.put("topCustomers", s.path("topCompanies").toString());
            row.put("url", "https://www.importyeti.com/" + s.path("key").asText(""));
            out.add(row);
        }
    }

    /** 按 HS 编码搜进口商/供应商（官方 Product 端点）。 */
    public List<Map<String, Object>> searchByHs(String hs, int max) throws Exception {
        String key = apiKey();
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("未配置 ImportYeti 官方 API Key");
        }
        int cap = Math.min(Math.max(max, 1), 100);
        List<Map<String, Object>> out = new ArrayList<>();
        fetchProduct("/companies", hs, (cap + 1) / 2, key, out);
        if (out.size() < cap) {
            fetchProduct("/suppliers", hs, cap - out.size(), key, out);
        }
        return out;
    }

    private void fetchProduct(String suffix, String hs, int size, String key, List<Map<String, Object>> out)
            throws Exception {
        if (size <= 0) return;
        String body = get("/product/" + URLEncoder.encode(hs.trim(), StandardCharsets.UTF_8)
                + suffix + "?page_size=" + size, key);
        JsonNode root = mapper.readTree(body);
        JsonNode data = root.path("data");
        if (!data.isArray()) {
            log.warn("ImportYeti HS 搜索无异常：{}", root.path("message").asText(""));
            return;
        }
        for (JsonNode s : data) {
            if (out.size() >= size) break;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", s.path("title").asText(""));
            row.put("countryCode", s.path("countryCode").asText(""));
            row.put("type", "supplier".equalsIgnoreCase(suffix) ? "supplier" : "company");
            row.put("address", s.path("address").asText(""));
            row.put("totalShipments", s.path("totalShipments").asLong(0));
            row.put("mostRecentShipment", s.path("mostRecentShipment").asText(""));
            row.put("key", s.path("key").asText(""));
            row.put("url", "https://www.importyeti.com/" + s.path("key").asText(""));
            row.put("topSuppliers", s.path("topCompanies").toString());
            row.put("topCustomers", s.path("topSuppliers").toString());
            out.add(row);
        }
    }

    /**
     * 公司/供应商画像：返回官网、邮箱、电话、HS 编码列表、供应商/客户、提单片段。
     * slug 形如 company/ikea-supply 或 supplier/damco-india；key 形如 'supplier/damco-india'。
     */
    public Map<String, Object> profile(String key) throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        if (key == null || key.isBlank()) return result;
        String segment = key.startsWith("company/") || key.startsWith("supplier/") ? key : ("company/" + key);
        String body = get("/" + segment, apiKey());
        JsonNode root = mapper.readTree(body);
        JsonNode d = root.path("data");
        if (d.isMissingNode() || d.isNull()) {
            String msg = root.path("message").asText("");
            result.put("error", msg.isBlank() ? "无数据" : msg);
            return result;
        }
        result.put("name", d.path("title").asText(""));
        result.put("address", d.path("address").asText(""));
        result.put("country", d.path("country").asText(""));
        result.put("countryCode", d.path("country_code").asText(""));
        result.put("website", d.path("website").asText(""));
        result.put("phone", d.path("phone_number").asText(""));
        result.put("totalShipments", d.path("total_shipments").asLong(0));

        // 收集邮箱与电话（主画像 + 其它地址的联系信息）
        java.util.LinkedHashSet<String> emails = new java.util.LinkedHashSet<>();
        java.util.LinkedHashSet<String> phones = new java.util.LinkedHashSet<>();
        if (!d.path("contact_info").isMissingNode() && d.path("contact_info").isObject()) {
            addAll(emails, d.path("contact_info").path("emails"));
            addAll(phones, d.path("contact_info").path("phone_numbers"));
        }
        for (JsonNode addr : d.path("other_addresses_contact_info")) {
            addAll(emails, addr.path("contact_info_data").path("emails"));
            addAll(phones, addr.path("contact_info_data").path("phone_numbers"));
        }
        result.put("emails", new ArrayList<>(emails));
        result.put("phones", new ArrayList<>(phones));

        // HS 编码分组（二级）
        StringBuilder hs = new StringBuilder();
        Map<String, Long> hsCounts = new LinkedHashMap<>();
        for (JsonNode h : d.path("hs_codes")) {
            String code = h.path("hs_code").asText("");
            if (code.isBlank()) continue;
            appendHs(code, h.path("description").asText(""), h.path("shipments").asLong(0), hs, hsCounts);
            for (JsonNode child : h.path("children")) {
                String cc = child.path("hs_code").asText("");
                if (cc.isBlank()) continue;
                appendHs(cc, child.path("description").asText(""), child.path("shipments").asLong(0), hs, hsCounts);
            }
        }
        result.put("hsCodes", hs.toString().trim());
        result.put("hsCounts", hsCounts);

        // 供应商
        List<Map<String, Object>> suppliers = new ArrayList<>();
        for (JsonNode s : d.path("suppliers_table")) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", s.path("supplier_name").asText(""));
            row.put("address", s.path("supplier_address").asText(""));
            row.put("country", s.path("supplier_address_country").asText(""));
            row.put("countryCode", s.path("country_code").asText(""));
            row.put("totalShipments", s.path("total_shipments_supplier").asLong(0));
            row.put("recent", s.path("most_recent_shipment").asText(""));
            row.put("key", s.path("key").asText(""));
            suppliers.add(row);
        }
        result.put("suppliers", suppliers);

        // 最近提单
        List<Map<String, Object>> bols = new ArrayList<>();
        for (JsonNode b : d.path("recent_bols")) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", b.path("date_formatted").asText(""));
            row.put("number", b.path("Bill_of_Lading").asText(""));
            row.put("country", b.path("Country").asText(""));
            row.put("weight", b.path("Weight_in_KG").asText(""));
            row.put("teu", b.path("TEU").asText(""));
            row.put("shipper", b.path("Shipper_Name").asText(""));
            row.put("consignee", b.path("Consignee_Name").asText(""));
            row.put("hs", b.path("HS_Code").asText(""));
            bols.add(row);
        }
        result.put("bols", bols);
        return result;
    }

    /**
     * 提单详情：GET /v1.0/bol/{number}
     * 返回官方原始 BOL 字段（公司/供应商/集装箱/商品/HS 等），credit 0.1/条。
     */
    public Map<String, Object> bol(String number) throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        if (number == null || number.isBlank()) return result;
        String body = get("/bol/" + URLEncoder.encode(number.trim(), StandardCharsets.UTF_8), apiKey());
        JsonNode root = mapper.readTree(body);
        JsonNode d = root.path("data");
        if (d.isMissingNode() || d.isNull()) {
            result.put("error", root.path("message").asText("无数据"));
            return result;
        }
        result.put("bol_number", d.path("bol_number").asText(""));
        result.put("bol_type", d.path("bol_type").asText(""));
        result.put("master_bol_number", d.path("master_bol_number").asText(""));
        result.put("arrival_date", d.path("arrival_date").asText(""));
        result.put("company_name", d.path("company_name").asText(""));
        result.put("company_basename", d.path("company_basename").asText(""));
        result.put("company_address", d.path("company_address").asText(""));
        result.put("company_country_code", d.path("company_country_code").asText(""));
        result.put("company_link", d.path("company_link").asText(""));
        result.put("company_total_shipments", d.path("company_total_shipments").asLong(0));
        result.put("company_website", d.path("company_website").asText(""));
        result.put("supplier_name", d.path("supplier_name").asText(""));
        result.put("supplier_basename", d.path("supplier_basename").asText(""));
        result.put("supplier_address", d.path("supplier_address").asText(""));
        result.put("supplier_country_code", d.path("supplier_country_code").asText(""));
        result.put("supplier_link", d.path("supplier_link").asText(""));
        result.put("supplier_total_shipments", d.path("supplier_total_shipments").asLong(0));
        result.put("entry_port", d.path("entry_port").asText(""));
        result.put("exit_port", d.path("exit_port").asText(""));
        result.put("arrival_date", d.path("arrival_date").asText(""));
        result.put("containers_count", d.path("containers_count").asLong(0));

        // 集装箱明细
        List<Map<String, Object>> containers = new ArrayList<>();
        for (JsonNode ct : d.path("containers")) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("container_id", ct.path("container_id").asText(""));
            row.put("weight_kg", ct.path("weight").asText(""));
            row.put("teu", ct.path("teu").asText(""));
            row.put("hs_code", ct.path("hs_code").asText(""));
            row.put("product_description", ct.path("product_description").asText(""));
            row.put("shipper_name", ct.path("shipper_name").asText(""));
            row.put("consignee_name", ct.path("consignee_name").asText(""));
            row.put("notify_party", ct.path("notify_party").asText(""));
            containers.add(row);
        }
        result.put("containers", containers);

        // 邮箱/电话（若官方给出）
        java.util.LinkedHashSet<String> emails = new java.util.LinkedHashSet<>();
        java.util.LinkedHashSet<String> phones = new java.util.LinkedHashSet<>();
        JsonNode ci = d.path("company_contact_info");
        if (ci.isObject()) {
            addAll(emails, ci.path("emails"));
            addAll(phones, ci.path("phone_numbers"));
        }
        result.put("emails", new ArrayList<>(emails));
        result.put("phones", new ArrayList<>(phones));
        return result;
    }

    /**
     * Power Query 提单搜索：GET /v1.0/powerquery/us-import/bols
     * 所有过滤均走 query 参数，支持布尔/通配/区间。params 的 key 为官方字段名
     * （product_description / hs_code / company / supplier / page_size / offset / start_date / end_date ...）。
     */
    public Map<String, Object> powerQuery(Map<String, String> params) throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        StringBuilder qs = new StringBuilder("/powerquery/us-import/bols");
        StringBuilder sep = new StringBuilder("?");
        if (params != null) {
            for (Map.Entry<String, String> e : params.entrySet()) {
                String v = e.getValue();
                if (v == null || v.isBlank()) continue;
                qs.append(sep).append(e.getKey()).append("=").append(URLEncoder.encode(v, StandardCharsets.UTF_8));
                sep.setLength(0);
                sep.append("&");
            }
        }
        String body = get(qs.toString(), apiKey());
        JsonNode root = mapper.readTree(body);
        result.put("requestCost", root.path("requestCost").asDouble(0));
        result.put("creditsRemaining", root.path("creditsRemaining").asLong(0));
        JsonNode data = root.path("data");
        List<Map<String, Object>> rows = new ArrayList<>();
        if (data.isArray()) {
            for (JsonNode b : data) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("bol_number", b.path("bol_number").asText(""));
                row.put("arrival_date", b.path("arrival_date").asText(""));
                row.put("company_name", b.path("company_name").asText(""));
                row.put("company_link", b.path("company_link").asText(""));
                row.put("supplier_name", b.path("supplier_name").asText(""));
                row.put("supplier_link", b.path("supplier_link").asText(""));
                row.put("entry_port", b.path("entry_port").asText(""));
                row.put("exit_port", b.path("exit_port").asText(""));
                row.put("weight", b.path("weight").asText(""));
                row.put("teu", b.path("teu").asText(""));
                row.put("hs_code", b.path("hs_code").asText(""));
                row.put("product_description", b.path("product_description").asText(""));
                row.put("company_country_code", b.path("company_country_code").asText(""));
                row.put("supplier_country_code", b.path("supplier_country_code").asText(""));
                rows.add(row);
            }
        }
        result.put("data", rows);
        return result;
    }

    private void appendHs(String code, String desc, long n, StringBuilder sb, Map<String, Long> counts) {
        if (sb.length() > 0) sb.append(", ");
        sb.append(code);
        if (!desc.isBlank()) sb.append(" ").append(desc.length() > 90 ? desc.substring(0, 90) : desc);
        counts.merge(code, n, Long::sum);
    }

    private void addAll(java.util.Set<String> set, JsonNode node) {
        if (node == null || node.isMissingNode() || !node.isArray()) return;
        for (JsonNode x : node) {
            String v = x.asText("").trim();
            if (!v.isBlank() && v.contains("@")) set.add(v.toLowerCase());
        }
    }

    private String get(String path, String key) throws Exception {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("IYApiKey", key == null ? "" : key);
        headers.put("Accept", "application/json");
        return CurlHttp.get(BASE + path, 25, appProxy.curlArg(), headers);
    }
}