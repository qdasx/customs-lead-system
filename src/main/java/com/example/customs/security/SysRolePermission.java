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
 * 角色-权限关联。用 permission_code 而不是 permission_id，
 * 是为了让权限清单（代码里维护）升级时不用同步改数据行。
 */
@Entity
@Table(name = "sys_role_permission", indexes = {
        @Index(name = "uk_role_perm", columnList = "role_id,permission_code", unique = true)
})
@Getter
@Setter
@NoArgsConstructor
public class SysRolePermission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "role_id", nullable = false)
    private Long roleId;

    @Column(name = "permission_code", length = 100, nullable = false)
    private String permissionCode;

    public SysRolePermission(Long roleId, String permissionCode) {
        this.roleId = roleId;
        this.permissionCode = permissionCode;
    }
}
