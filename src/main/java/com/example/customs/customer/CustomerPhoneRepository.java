package com.example.customs.customer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CustomerPhoneRepository extends JpaRepository<CustomerPhone, Long> {

    List<CustomerPhone> findByCustomerId(Long customerId);
}
