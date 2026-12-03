package com.example.customs.security;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 权限点。type 覆盖规范要求的六层：
 *   MENU   菜单可见性
 *   PAGE   页面/路由可见性
 *   API    接口访问（apiPattern + method 匹配）
 *   DATA   数据范围（data:all / data:own）
 *   FIELD  字段可见性（field:contact.email 等，无权限则脱敏）
 *   EXPORT 导出许可
 */
@Entity
@Table(name = "sys_permission", indexes = {
        @Index(name = "uk_perm_code", columnList = "code", unique = true),
        @Index(name = "idx_perm_type", columnList = "type")
})
@Getter
@Setter
@NoArgsConstructor
public class SysPermission {

    public static final String MENU = "MENU";
    public static final String PAGE = "PAGE";
    public static final String API = "API";
    public static final String DATA = "DATA";
    public static final String FIELD = "FIELD";
    public static final String EXPORT = "EXPORT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 100, nullable = false)
    private String code;

    @Column(length = 50)
    private String name;

    @Column(length = 20, nullable = false)
    private String type;

    /** API 权限用：/api/customer/** 这种 Ant 风格路径 */
    @Column(name = "api_pattern", length = 200)
    private String apiPattern;

    /** API 权限用：GET/POST/...；空表示不限方法 */
    @Column(length = 10)
    private String method;

    @Column(name = "parent_code", length = 100)
    private String parentCode;

    private Integer sort = 0;
}
