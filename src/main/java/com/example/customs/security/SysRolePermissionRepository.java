package com.example.customs.security;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface SysRolePermissionRepository extends JpaRepository<SysRolePermission, Long> {

    List<SysRolePermission> findByRoleIdIn(Collection<Long> roleIds);

    void deleteByRoleId(Long roleId);
}
