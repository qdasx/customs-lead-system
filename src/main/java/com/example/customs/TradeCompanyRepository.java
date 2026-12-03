package com.example.customs;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface TradeCompanyRepository extends JpaRepository<TradeCompany, Long>,
        JpaSpecificationExecutor<TradeCompany> {

    Optional<TradeCompany> findByKey(String key);

    /** 公司名模糊查询（分页） */
    Page<TradeCompany> findByNameContainingIgnoreCase(String name, Pageable pageable);

    /** HS 检索：主 HS 前缀命中索引，或历史多值字段兜底包含匹配 */
    Page<TradeCompany> findByPrimaryHsStartingWithOrHsCodesContaining(String primaryHs, String hsCodes,
                                                                     Pageable pageable);

    List<TradeCompany> findByType(String type, Pageable pageable);

    long countByType(String type);

    /** 老数据没有 primary_hs，启动时补一次，HS 前缀检索才能命中索引 */
    Page<TradeCompany> findByPrimaryHsIsNull(Pageable pageable);

    Page<TradeCompany> findByPrimaryHs(String primaryHs, Pageable pageable);
}
