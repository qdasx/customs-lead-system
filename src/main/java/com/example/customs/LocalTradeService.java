package com.example.customs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 自研海关数据服务：把外部数据源播种成本地资产（trade_companies / trade_bols），
 * 之后的搜索、画像、提单查询全部走本地库——"自己的 importyeti.com"。
 *
 * 本次改造要点：
 *  1. 所有列表查询分页（Page），不再 findTop100 硬截断；
 *  2. 提单多条件查询改 Specification，6 个筛选条件可任意组合；
 *  3. 公司画像/统计走 Caffeine 缓存，写入即失效；
 *  4. HS 检索改前缀匹配并落到 primary_hs 索引字段。
 */
@Service
public class LocalTradeService {

    private static final Logger log = LoggerFactory.getLogger(LocalTradeService.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final TradeCompanyRepository companyRepo;
    private final TradeBolRepository bolRepo;
    private final ImportYetiApiService iyService;
    private final QueryCache cache;

    public LocalTradeService(TradeCompanyRepository companyRepo,
                             TradeBolRepository bolRepo,
                             ImportYetiApiService iyService,
                             QueryCache cache) {
        this.companyRepo = companyRepo;
        this.bolRepo = bolRepo;
        this.iyService = iyService;
        this.cache = cache;
    }

    /* ---------------- 播种（外部数据源 -> 本地库） ---------------- */

    /** 从官方 API 播种一家公司画像并落库（自己数据资产的增量）。 */
    @Transactional
    public TradeCompany seedCompanyFromApi(String key) {
        Map<String, Object> p;
        try {
            p = iyService.profile(key);
        } catch (Exception e) {
            throw ApiException.badGateway("调用官方接口失败：" + e.getMessage());
        }
        if (p.containsKey("error")) throw ApiException.badGateway("官方未取到画像：" + p.get("error"));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("key", key.startsWith("company/") || key.startsWith("supplier/") ? key : "company/" + key);
        row.put("type", key.startsWith("supplier/") ? "supplier" : "company");
        row.put("name", p.get("name"));
        row.put("country", p.get("country"));
        row.put("countryCode", p.get("countryCode"));
        row.put("address", p.get("address"));
        row.put("website", p.get("website"));
        row.put("phone", p.get("phone"));
        Object emails = p.get("emails");
        String email = "";
        if (emails instanceof List<?> l && !l.isEmpty()) email = String.valueOf(l.get(0));
        row.put("email", email);
        row.put("hsCodes", p.get("hsCodes"));
        row.put("totalShipments", p.get("totalShipments"));
        row.put("detail", p.toString());
        return saveCompany(row);
    }

    /** 从官方 API 播种一张提单并入库。 */
    @Transactional
    public TradeBol seedBolFromApi(String number) {
        Map<String, Object> b;
        try {
            b = iyService.bol(number);
        } catch (Exception e) {
            throw ApiException.badGateway("调用官方接口失败：" + e.getMessage());
        }
        if (b.containsKey("error")) throw ApiException.badGateway("官方未取到提单：" + b.get("error"));
        Map<String, Object> row = new LinkedHashMap<>(b);
        Object containers = b.get("containers");
        if (containers instanceof List<?> l && !l.isEmpty()) {
            Object first = l.get(0);
            if (first instanceof Map<?, ?> m) {
                row.put("hs_code", String.valueOf(m.get("hs_code") == null ? "" : m.get("hs_code")));
                row.put("product_description", String.valueOf(m.get("product_description") == null ? "" : m.get("product_description")));
                row.put("weight", String.valueOf(m.get("weight_kg") == null ? "" : m.get("weight_kg")));
                row.put("teu", String.valueOf(m.get("teu") == null ? "" : m.get("teu")));
            }
            row.put("containers", containers.toString());
        }
        return saveBol(row);
    }

    /** 本地落库一家公司画像（按 key 幂等 upsert）。 */
    @Transactional
    public TradeCompany saveCompany(Map<String, Object> row) {
        String key = String.valueOf(row.getOrDefault("key", "")).trim();
        if (key.isBlank()) throw ApiException.badRequest("公司 key 不能为空");
        TradeCompany c = companyRepo.findByKey(key).orElseGet(TradeCompany::new);
        c.setKey(key);
        c.setType(String.valueOf(row.getOrDefault("type", "company")));
        c.setName(String.valueOf(row.getOrDefault("name", "")));
        c.setCountry(String.valueOf(row.getOrDefault("country", "")));
        c.setCountryCode(String.valueOf(row.getOrDefault("countryCode", "")));
        c.setAddress(String.valueOf(row.getOrDefault("address", "")));
        c.setWebsite(String.valueOf(row.getOrDefault("website", "")));
        c.setPhone(String.valueOf(row.getOrDefault("phone", "")));
        c.setEmail(String.valueOf(row.getOrDefault("email", "")));
        String hs = String.valueOf(row.getOrDefault("hsCodes", ""));
        c.setHsCodes(hs);
        c.setPrimaryHs(firstHs(hs));
        c.setTotalShipments(asLong(row.get("totalShipments")));
        c.setMostRecentShipment(String.valueOf(row.getOrDefault("mostRecentShipment", "")));
        c.setCompanies(String.valueOf(row.getOrDefault("companies", "")));
        c.setDetail(String.valueOf(row.getOrDefault("detail", "")));
        TradeCompany saved = companyRepo.save(c);
        cache.evict("company:" + key);
        cache.evict("stats");
        return saved;
    }

    /** 本地落库一张提单（按提单号幂等，重复采集不会产生重复行）。 */
    @Transactional
    public TradeBol saveBol(Map<String, Object> row) {
        String num = String.valueOf(row.getOrDefault("bol_number", "")).trim();
        if (num.isBlank()) throw ApiException.badRequest("提单号不能为空");
        TradeBol b = bolRepo.findByBolNumber(num).orElseGet(TradeBol::new);
        b.setBolNumber(num);
        b.setBolType(String.valueOf(row.getOrDefault("bol_type", "")));
        b.setMasterBolNumber(String.valueOf(row.getOrDefault("master_bol_number", "")));
        b.setArrivalDate(String.valueOf(row.getOrDefault("arrival_date", "")));
        b.setCompanyName(String.valueOf(row.getOrDefault("company_name", "")));
        b.setCompanyKey(String.valueOf(row.getOrDefault("company_key", "")));
        b.setCompanyCountryCode(String.valueOf(row.getOrDefault("company_country_code", "")));
        b.setSupplierName(String.valueOf(row.getOrDefault("supplier_name", "")));
        b.setSupplierKey(String.valueOf(row.getOrDefault("supplier_key", "")));
        b.setSupplierCountryCode(String.valueOf(row.getOrDefault("supplier_country_code", "")));
        b.setEntryPort(String.valueOf(row.getOrDefault("entry_port", "")));
        b.setExitPort(String.valueOf(row.getOrDefault("exit_port", "")));
        b.setHsCodes(String.valueOf(row.getOrDefault("hs_code", "")));
        b.setProducts(String.valueOf(row.getOrDefault("product_description", "")));
        b.setWeight(String.valueOf(row.getOrDefault("weight", "")));
        b.setTeu(String.valueOf(row.getOrDefault("teu", "")));
        TradeBol saved = bolRepo.save(b);
        cache.evict("stats");
        return saved;
    }

    /* ---------------- 查询 ---------------- */

    /** 公司搜索：关键词或 HS 编码，分页。 */
    public Page<TradeCompany> searchCompanies(String q, int page, int size) {
        String keyword = q == null ? "" : q.trim();
        if (keyword.isEmpty()) throw ApiException.badRequest("请填写关键词或 HS 编码");
        Pageable pageable = pageable(page, size, Sort.by(Sort.Direction.DESC, "updatedAt"));
        if (isHs(keyword)) {
            return companyRepo.findByPrimaryHsStartingWithOrHsCodesContaining(keyword, keyword, pageable);
        }
        return companyRepo.findByNameContainingIgnoreCase(keyword, pageable);
    }

    /**
     * 提单多条件查询：公司 / 供应商 / HS / 产品 / 到港港口 / 到港时间区间，任意组合。
     * 用 Specification 动态拼 and 条件，避免为每种组合写一个 Repository 方法。
     */
    public Page<TradeBol> searchBols(Map<String, String> params, int page, int size) {
        Map<String, String> p = params == null ? Map.of() : params;
        String company = str(p.get("company"));
        String supplier = str(p.get("supplier"));
        String hs = str(p.get("hs_code"));
        String product = str(p.get("product_description"));
        String port = str(p.get("entry_port"));
        String from = str(p.get("arrival_from"));
        String to = str(p.get("arrival_to"));
        String companyKey = str(p.get("company_key"));

        Specification<TradeBol> spec = (root, cq, cb) -> {
            List<jakarta.persistence.criteria.Predicate> ps = new ArrayList<>();
            if (!company.isEmpty()) ps.add(cb.like(cb.lower(root.get("companyName")), like(company)));
            if (!supplier.isEmpty()) ps.add(cb.like(cb.lower(root.get("supplierName")), like(supplier)));
            if (!hs.isEmpty()) ps.add(cb.like(root.get("hsCodes"), "%" + hs + "%"));
            if (!product.isEmpty()) ps.add(cb.like(cb.lower(root.get("products")), like(product)));
            if (!port.isEmpty()) ps.add(cb.like(cb.lower(root.get("entryPort")), like(port)));
            if (!from.isEmpty()) ps.add(cb.greaterThanOrEqualTo(root.get("arrivalDate"), from));
            if (!to.isEmpty()) ps.add(cb.lessThanOrEqualTo(root.get("arrivalDate"), to));
            if (!companyKey.isEmpty()) ps.add(cb.equal(root.get("companyKey"), companyKey));
            return ps.isEmpty() ? cb.conjunction() : cb.and(ps.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Sort sort = Sort.by(Sort.Order.desc("arrivalDate"), Sort.Order.desc("id"));
        return bolRepo.findAll(spec, pageable(page, size, sort));
    }

    /** 某公司的提单列表（画像页用）。 */
    public Page<TradeBol> bolsByCompany(String companyKey, int page, int size) {
        if (companyKey == null || companyKey.isBlank()) throw ApiException.badRequest("公司 key 不能为空");
        return bolRepo.findByCompanyKeyOrderByArrivalDateDesc(companyKey,
                pageable(page, size, Sort.by(Sort.Order.desc("arrivalDate"))));
    }

    public Optional<TradeCompany> companyByKey(String key) {
        if (key == null || key.isBlank()) throw ApiException.badRequest("公司 key 不能为空");
        return cache.get("company:" + key, () -> companyRepo.findByKey(key));
    }

    public TradeBol bolByNumber(String number) {
        return bolRepo.findByBolNumber(number)
                .orElseThrow(() -> ApiException.notFound("本地暂无该提单：" + number));
    }

    /** 首页统计，60 秒缓存，避免每次刷新都 count 全表。 */
    public Map<String, Object> stats() {
        return cache.get("stats", () -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("companies", companyRepo.count());
            m.put("bols", bolRepo.count());
            m.put("importers", companyRepo.countByType("company"));
            m.put("suppliers", companyRepo.countByType("supplier"));
            return m;
        });
    }

    public long companyCount() {
        return companyRepo.count();
    }

    public long bolCount() {
        return bolRepo.count();
    }

    public boolean hasOfficialKey() {
        return iyService.apiKey() != null && !iyService.apiKey().isBlank();
    }

    /* ---------------- 工具 ---------------- */

    private static Pageable pageable(int page, int size) {
        return pageable(page, size, Sort.unsorted());
    }

    private static Pageable pageable(int page, int size, Sort sort) {
        int p = Math.max(page, 1);
        int s = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return PageRequest.of(p - 1, s, sort);
    }

    private static String like(String v) {
        return "%" + v.toLowerCase() + "%";
    }

    private static String str(String v) {
        return v == null ? "" : v.trim();
    }

    /** 取多值 HS 串里的第一个编码："9405 x12, 9403 x5" -> "9405" */
    public static String firstHs(String hsCodes) {
        if (hsCodes == null || hsCodes.isBlank()) return "";
        String first = hsCodes.split(",")[0].trim();
        String code = first.split("\\s+")[0];
        return code.length() > 12 ? code.substring(0, 12) : code;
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

    private static boolean isHs(String q) {
        if (q == null || q.isBlank()) return false;
        String digits = q.replaceAll("[^0-9]", "");
        return digits.length() >= 4 && digits.length() <= 10
                && !q.matches(".*[a-zA-Z\u4e00-\u9fa5].*");
    }

    /** 供定时任务使用：更新过旧的公司列表。 */
    public List<TradeCompany> stale(int limit) {
        return companyRepo.findAll(PageRequest.of(0, Math.max(limit, 1),
                Sort.by(Sort.Direction.ASC, "updatedAt"))).getContent();
    }

    public LocalDateTime now() {
        return LocalDateTime.now();
    }

    @SuppressWarnings("unused")
    private static void logQuiet(String msg) {
        log.debug(msg);
    }
}
