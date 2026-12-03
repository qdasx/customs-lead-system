package com.example.customs.security;

/** 权限编码清单：代码里只引用常量，避免各处写字符串拼错。 */
public final class Permissions {

    private Permissions() {
    }

    /* 数据范围 */
    public static final String DATA_ALL = "data:all";

    /* 客户资源中心 */
    public static final String CUSTOMER_READ = "api:customer:read";
    public static final String CUSTOMER_WRITE = "api:customer:write";
    public static final String CUSTOMER_DELETE = "api:customer:delete";
    public static final String CUSTOMER_MERGE = "api:customer:merge";
    public static final String CUSTOMER_ASSIGN = "api:customer:assign";
    public static final String CUSTOMER_IMPORT = "api:customer:import";
    public static final String CUSTOMER_EXPORT = "export:customer";

    /* 字段权限 */
    public static final String FIELD_CONTACT_EMAIL = "field:contact.email";
    public static final String FIELD_CONTACT_PHONE = "field:contact.phone";

    /* 线索采集中心（海关数据） */
    public static final String TRADE_READ = "api:trade:read";
    public static final String TRADE_SEED = "api:trade:seed";

    /* 邮件营销中心 */
    public static final String MAIL_READ = "api:mail:read";
    public static final String MAIL_WRITE = "api:mail:write";
    public static final String MAIL_SEND = "api:mail:send";
    public static final String MAIL_TEMPLATE = "api:mail:template";

    /* 系统管理 */
    public static final String USER_MANAGE = "api:user:manage";
    public static final String ROLE_MANAGE = "api:role:manage";
    public static final String AUDIT_READ = "api:audit:read";
    public static final String SETTINGS_MANAGE = "api:settings:manage";

    /* 菜单 / 页面 */
    public static final String MENU_CUSTOMER = "menu:customer";
    public static final String MENU_MAIL = "menu:mail";
    public static final String MENU_SYSTEM = "menu:system";
    public static final String PAGE_CUSTOMER_LIST = "page:customer:list";
    public static final String PAGE_CAMPAIGN_LIST = "page:campaign:list";
}
