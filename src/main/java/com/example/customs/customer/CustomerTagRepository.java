package com.example.customs.customer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CustomerTagRepository extends JpaRepository<CustomerTag, Long> {

    List<CustomerTag> findByCustomerId(Long customerId);

    List<CustomerTag> findByTag(String tag);

    void deleteByCustomerIdAndTag(Long customerId, String tag);

    void deleteByCustomerId(Long customerId);
}
