package com.example.customs.customer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomerShareRepository extends JpaRepository<CustomerShare, Long> {

    Optional<CustomerShare> findByCustomerIdAndUserId(Long customerId, Long userId);

    List<CustomerShare> findByUserId(Long userId);

    List<CustomerShare> findByCustomerId(Long customerId);

    void deleteByCustomerIdAndUserId(Long customerId, Long userId);
}
