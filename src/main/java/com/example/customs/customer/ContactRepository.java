package com.example.customs.customer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ContactRepository extends JpaRepository<Contact, Long> {

    List<Contact> findByCustomerIdAndDeletedFalseOrderByPrimaryDescIdAsc(Long customerId);

    /** 含已软删除的行，恢复客户时用 */
    List<Contact> findByCustomerId(Long customerId);

    Optional<Contact> findByEmailNormalizedAndDeletedFalse(String emailNormalized);

    Optional<Contact> findByIdAndDeletedFalse(Long id);

    long countByCustomerIdAndDeletedFalse(Long customerId);

    List<Contact> findByCustomerIdInAndDeletedFalse(List<Long> customerIds);
}
