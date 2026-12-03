package com.example.customs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 免费公开美国海运提单数据源：kirchnerdata.com（免 key、免认证、500 次/日/IP）。
 * 2014-至今 美国海运提单，按公司名取画像：HS 编码、供应商、港口、提单、船司、月度趋势。
 * 作为自建数据站的播种主源（无需 ImportYeti 官方 key）。
 *
 * 健壮性：CurlHttp 内部已做 3 次重试 + 退避；这里再兜一层"空响应/结构异常"。
 */
@Service
public class KirchnerSource {

    private static final Logger log = LoggerFactory.getLogger(KirchnerSource.class);
    private static final String BASE = "https://www.kirchnerdata.com/api";
    private static final int MAX_BOLS_PER_SEED = 50;

    private final AppProxy appProxy;
    private static final ObjectMapper mapper = new ObjectMapper();

    public KirchnerSource(AppProxy appProxy) {
        this.appProxy = appProxy;
    }

    /** 按贸易公司名取画像（最近 N 年）。 */
    public Map<String, Object> companyProfile(String name, int fromYear, int toYear) throws Exception {
        String q = URLEncoder.encode(name.trim(), StandardCharsets.UTF_8);
        String url = BASE + "/company-profile/" + q + "/" + fromYear + "/" + toYear;
        String body = CurlHttp.get(url, 40, appProxy.curlArg(), null);
        if (body == null || body.isBlank()) throw ApiException.badGateway("公开源无响应，请稍后重试");
        JsonNode root = mapper.readTree(body);
        if (root.path("name").isMissingNode()) {
            throw ApiException.badGateway("公开源未取到画像：" + root.path("message").asText("该公司暂无提单记录"));
        }
        return toMap(root);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> toMap(JsonNode node) {
        if (node == null || node.isNull()) return new LinkedHashMap<>();
        return mapper.convertValue(node, Map.class);
    }

    /** 把免费源画像拆成"本公司一份 + 最近提单各一份"，直接落本地库。 */
    public Map<String, Object> ingestCompany(String name, int fromYear, int toYear,
                                             LocalTradeService local) throws Exception {
        Map<String, Object> p = companyProfile(name, fromYear, toYear);
        Map<String, Object> result = new LinkedHashMap<>();
        String companyName = String.valueOf(p.getOrDefault("name", name));
        String slug = (companyName == null || companyName.isBlank() ? name : companyName)
                .toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        if (slug.isBlank()) slug = "company-" + System.currentTimeMillis();

        // 本公司画像：把 top_products 归一成 "9405 x12, 9403 x5"，primary_hs 取第一个
        StringBuilder hs = new StringBuilder();
        JsonNode topProducts = mapper.valueToTree(p.get("top_products"));
        if (topProducts.isArray()) {
            for (JsonNode t : topProducts) {
                String code = t.path("hs_code").asText("");
                if (code.isBlank()) continue;
                if (hs.length() > 0) hs.append(", ");
                hs.append(code).append(" x").append(t.path("count").asLong(0));
            }
        }
        StringBuilder suppliersStr = new StringBuilder();
        JsonNode topS = mapper.valueToTree(p.get("top_suppliers"));
        if (topS.isArray()) {
            for (JsonNode s : topS) {
                if (suppliersStr.length() > 0) suppliersStr.append("; ");
                suppliersStr.append(s.path("name").asText("")).append(" x").append(s.path("count").asLong(0));
            }
        }
        Long total = asLong(p.get("total_shipments"));

        Map<String, Object> companyRow = new LinkedHashMap<>();
        companyRow.put("key", "company/" + slug);
        companyRow.put("type", "company");
        companyRow.put("name", companyName);
        companyRow.put("country", firstCountry(p.get("country")));
        companyRow.put("countryCode", "US");
        companyRow.put("hsCodes", hs.toString());
        companyRow.put("totalShipments", total == null ? 0 : total);
        companyRow.put("mostRecentShipment", String.valueOf(p.getOrDefault("newest_record_month", "")));
        companyRow.put("companies", suppliersStr.toString());
        companyRow.put("website", "");
        companyRow.put("email", "");
        companyRow.put("phone", "");
        companyRow.put("detail", abbreviate(p, 8000));
        TradeCompany c = local.saveCompany(companyRow);
        result.put("companyKey", c == null ? "" : c.getKey());
        result.put("companyName", c == null ? companyName : c.getName());

        // 最近提单批量落库：saveBol 按提单号幂等，重复播种不会重复插入
        JsonNode latest = mapper.valueToTree(p.get("latest_shipments"));
        int bolsDone = 0;
        int seen = 0;
        if (latest.isArray()) {
            for (JsonNode b : latest) {
                if (seen++ >= MAX_BOLS_PER_SEED) break;
                String bolNumber = b.path("bill_of_lading").asText("");
                if (bolNumber.isBlank()) continue;
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("bol_number", bolNumber);
                row.put("company_name", companyName);
                row.put("company_key", "company/" + slug);
                row.put("company_country_code", "US");
                row.put("supplier_name", b.path("shipper_name").asText(""));
                row.put("supplier_key", "");
                row.put("arrival_date", normalizeDate(b.path("actual_arrival_date").asText("")));
                row.put("product_description", stripTags(b.path("product_desc").asText("")));
                row.put("hs_code", hs.toString());
                row.put("entry_port", b.path("carrier_sasc_code").asText(""));
                row.put("weight", "");
                row.put("teu", "");
                row.put("containers", "");
                local.saveBol(row);
                bolsDone++;
            }
        }
        result.put("bols", bolsDone);
        log.info("播种完成 company={} bols={}", companyName, bolsDone);
        return result;
    }

    private static String firstCountry(Object c) {
        if (c == null) return "";
        String[] parts = String.valueOf(c).split(",");
        return parts.length >= 2 ? parts[0].trim() : String.valueOf(c).trim();
    }

    private static String normalizeDate(String v) {
        if (v == null) return "";
        String t = v.trim();
        if (t.length() == 8 && t.matches("\\d{8}")) {
            return t.substring(0, 4) + "-" + t.substring(4, 6) + "-" + t.substring(6, 8);
        }
        return t;
    }

    private static String stripTags(String v) {
        if (v == null) return "";
        return v.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
    }

    private static String abbreviate(Map<String, Object> p, int max) {
        try {
            String s = new ObjectMapper().writeValueAsString(p);
            return s.length() > max ? s.substring(0, max) : s;
        } catch (Exception e) {
            return "";
        }
    }

    private static Long asLong(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.longValue();
        try {
            return Long.parseLong(String.valueOf(o));
        } catch (Exception e) {
            return null;
        }
    }
}
