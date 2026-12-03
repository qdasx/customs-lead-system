package com.example.customs;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 实体 -> 接口返回体。集中一处，控制器和采集服务共用，避免字段名两处维护。
 */
public final class TradeMapper {

    private TradeMapper() {
    }

    public static Map<String, Object> company(TradeCompany c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", c.getKey());
        m.put("type", c.getType());
        m.put("name", c.getName());
        m.put("country", c.getCountry());
        m.put("countryCode", c.getCountryCode());
        m.put("address", c.getAddress());
        m.put("website", c.getWebsite());
        m.put("phone", c.getPhone());
        m.put("email", c.getEmail());
        m.put("primaryHs", c.getPrimaryHs());
        m.put("hsCodes", c.getHsCodes());
        m.put("totalShipments", c.getTotalShipments());
        m.put("mostRecentShipment", c.getMostRecentShipment());
        m.put("companies", c.getCompanies());
        m.put("updatedAt", c.getUpdatedAt() == null ? "" : c.getUpdatedAt().toString());
        return m;
    }

    public static Map<String, Object> bol(TradeBol b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("bol_number", b.getBolNumber());
        m.put("bol_type", b.getBolType());
        m.put("master_bol_number", b.getMasterBolNumber());
        m.put("arrival_date", b.getArrivalDate());
        m.put("company_name", b.getCompanyName());
        m.put("company_link", b.getCompanyKey());
        m.put("company_country_code", b.getCompanyCountryCode());
        m.put("supplier_name", b.getSupplierName());
        m.put("supplier_link", b.getSupplierKey());
        m.put("supplier_country_code", b.getSupplierCountryCode());
        m.put("entry_port", b.getEntryPort());
        m.put("exit_port", b.getExitPort());
        m.put("hs_code", b.getHsCodes());
        m.put("product_description", b.getProducts());
        m.put("weight", b.getWeight());
        m.put("teu", b.getTeu());
        return m;
    }
}
