package com.example.customs;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 自研海关数据 API（importyeti 形状，数据 100% 本地）：
 *   GET  /api/local/trade/search?q=&page=&size=          公司搜索（名称 / HS，分页）
 *   GET  /api/local/trade/company?key=                   公司画像
 *   GET  /api/local/trade/company/bols?key=&page=&size=  公司提单列表（时间线）
 *   GET  /api/local/trade/bol/{number}                   提单详情
 *   POST /api/local/trade/powerquery/bols                提单多条件查询（分页）
 *   GET  /api/local/trade/export/bols                    当前筛选条件导出 CSV
 *   GET  /api/local/trade/stats                          本地资产统计
 *   POST /api/local/trade/seed/kirchner/{name}           按公司名从公开源播种
 *   POST /api/local/trade/seed/batch                     批量播种（最多 20 个公司名）
 *   POST /api/local/trade/seed/company?key=              从官方 API 播种画像
 *   POST /api/local/trade/seed/bol/{number}              从官方 API 播种提单
 */
@RestController
@RequestMapping("/api/local/trade")
public class LocalTradeController {

    private static final int MAX_BATCH = 20;

    private final LocalTradeService service;
    private final KirchnerSource kirchner;
    private final SettingsService settings;

    public LocalTradeController(LocalTradeService service, KirchnerSource kirchner, SettingsService settings) {
        this.service = service;
        this.kirchner = kirchner;
        this.settings = settings;
    }

    /* ---------------- 查询 ---------------- */

    @GetMapping("/search")
    public PageResult<Map<String, Object>> search(@RequestParam String q,
                                                  @RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "20") int size,
                                                  @RequestParam(required = false) Integer max) {
        // 兼容旧前端 ?max=N
        int pageSize = max != null ? max : size;
        return PageResult.of(service.searchCompanies(q, page, pageSize), Math.max(page, 1))
                .map(TradeMapper::company);
    }

    @GetMapping("/company")
    public Map<String, Object> company(@RequestParam String key) {
        TradeCompany c = service.companyByKey(key)
                .orElseThrow(() -> ApiException.notFound("本地暂无该公司画像：" + key));
        Map<String, Object> m = TradeMapper.company(c);
        m.put("bolCount", service.bolsByCompany(key, 1, 1).getTotalElements());
        return m;
    }

    @GetMapping("/company/bols")
    public PageResult<Map<String, Object>> companyBols(@RequestParam String key,
                                                       @RequestParam(defaultValue = "1") int page,
                                                       @RequestParam(defaultValue = "10") int size) {
        return PageResult.of(service.bolsByCompany(key, page, size), Math.max(page, 1))
                .map(TradeMapper::bol);
    }

    @GetMapping("/bol/{number}")
    public Map<String, Object> bol(@PathVariable String number) {
        return TradeMapper.bol(service.bolByNumber(number));
    }

    @PostMapping("/powerquery/bols")
    public PageResult<Map<String, Object>> powerQuery(@RequestBody(required = false) Map<String, String> params,
                                                      @RequestParam(defaultValue = "1") int page,
                                                      @RequestParam(defaultValue = "20") int size) {
        return PageResult.of(service.searchBols(params, page, size), Math.max(page, 1))
                .map(TradeMapper::bol);
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return service.stats();
    }

    /** 按当前筛选条件导出提单 CSV（带 BOM，Excel 直接打开不乱码）。 */
    @GetMapping("/export/bols")
    public void exportBols(@RequestParam(required = false) Map<String, String> params,
                           HttpServletResponse response) throws IOException {
        List<TradeBol> rows = service.searchBols(params, 1, 100).getContent();

        StringBuilder sb = new StringBuilder();
        sb.append("提单号,到港日期,进口商,进口商国家,供应商,供应商国家,进口港口,出口港口,HS编码,产品描述,重量,TEU\n");
        for (TradeBol b : rows) {
            sb.append(csv(b.getBolNumber())).append(',')
                    .append(csv(b.getArrivalDate())).append(',')
                    .append(csv(b.getCompanyName())).append(',')
                    .append(csv(b.getCompanyCountryCode())).append(',')
                    .append(csv(b.getSupplierName())).append(',')
                    .append(csv(b.getSupplierCountryCode())).append(',')
                    .append(csv(b.getEntryPort())).append(',')
                    .append(csv(b.getExitPort())).append(',')
                    .append(csv(b.getHsCodes())).append(',')
                    .append(csv(b.getProducts())).append(',')
                    .append(csv(b.getWeight())).append(',')
                    .append(csv(b.getTeu())).append('\n');
        }
        writeCsv(response, "bols.csv", sb.toString());
    }

    /* ---------------- 播种 ---------------- */

    @PostMapping("/seed/kirchner/{name}")
    public Map<String, Object> seedKirchner(@PathVariable String name,
                                            @RequestParam(defaultValue = "2024") int fromYear,
                                            @RequestParam(defaultValue = "2026") int toYear) {
        requireSeedSlot();
        try {
            Map<String, Object> r = kirchner.ingestCompany(name, fromYear, toYear, service);
            r.put("source", "kirchnerdata(免费公开源)");
            return r;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw ApiException.badGateway("播种失败：" + e.getMessage());
        }
    }

    /** 批量播种：一次贴多个公司名，逐个执行，返回每个的成败，避免一个失败全批中断。 */
    @PostMapping("/seed/batch")
    public Map<String, Object> seedBatch(@RequestBody Map<String, Object> body) {
        List<String> names = new ArrayList<>();
        Object raw = body.get("names");
        if (raw instanceof List<?> l) {
            for (Object o : l) {
                if (o != null && !o.toString().isBlank()) names.add(o.toString().trim());
            }
        }
        if (names.isEmpty()) throw ApiException.badRequest("names 不能为空");
        if (names.size() > MAX_BATCH) throw ApiException.badRequest("单次最多 " + MAX_BATCH + " 个公司名");

        int fromYear = intOr(body.get("fromYear"), 2024);
        int toYear = intOr(body.get("toYear"), 2026);

        List<Map<String, Object>> results = new ArrayList<>();
        int ok = 0;
        for (String name : names) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("name", name);
            try {
                requireSeedSlot();
                Map<String, Object> r = kirchner.ingestCompany(name, fromYear, toYear, service);
                one.put("ok", true);
                one.put("companyKey", r.get("companyKey"));
                one.put("bols", r.get("bols"));
                ok++;
            } catch (Exception e) {
                one.put("ok", false);
                one.put("message", e.getMessage());
            }
            results.add(one);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", names.size());
        out.put("success", ok);
        out.put("results", results);
        return out;
    }

    @PostMapping("/seed/company")
    public Map<String, Object> seedCompany(@RequestParam String key) {
        if (!service.hasOfficialKey()) throw ApiException.badRequest("未配置 ImportYeti 官方 Key，无法播种");
        requireSeedSlot();
        return TradeMapper.company(service.seedCompanyFromApi(key));
    }

    @PostMapping("/seed/bol/{number}")
    public Map<String, Object> seedBol(@PathVariable String number) {
        if (!service.hasOfficialKey()) throw ApiException.badRequest("未配置 ImportYeti 官方 Key，无法播种");
        requireSeedSlot();
        return TradeMapper.bol(service.seedBolFromApi(number));
    }

    /* ---------------- 工具 ---------------- */

    /** 采集配额：公开源 500 次/日/IP，超了直接 429，别把 IP 打进黑名单。 */
    private void requireSeedSlot() {
        if (!settings.acquireSeedSlot()) {
            throw ApiException.tooManyRequests("今日采集次数已达上限（" + settings.seedDailyLimit() + " 次），请明日再试");
        }
    }

    private static int intOr(Object o, int def) {
        if (o instanceof Number n) return n.intValue();
        try {
            return o == null ? def : Integer.parseInt(o.toString().trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static String csv(String v) {
        if (v == null) return "";
        String s = v.replace("\r", " ").replace("\n", " ").trim();
        if (s.contains(",") || s.contains("\"")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    static void writeCsv(HttpServletResponse response, String filename, String content) throws IOException {
        byte[] bom = "\uFEFF".getBytes(StandardCharsets.UTF_8);
        byte[] data = content.getBytes(StandardCharsets.UTF_8);
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition",
                "attachment; filename*=UTF-8''" + URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20"));
        response.getOutputStream().write(bom);
        response.getOutputStream().write(data);
    }
}
