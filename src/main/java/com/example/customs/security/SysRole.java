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

/** 角色：ADMIN / SALES / VIEWER 等，权限通过 sys_role_permission 挂载。 */
@Entity
@Table(name = "sys_role", indexes = {
        @Index(name = "uk_role_code", columnList = "code", unique = true)
})
@Getter
@Setter
@NoArgsConstructor
public class SysRole {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 50, nullable = false)
    private String code;

    @Column(length = 50)
    private String name;

    @Column(length = 200)
    private String description;
}
