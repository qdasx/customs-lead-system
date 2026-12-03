package com.example.customs.customer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomerDomainRepository extends JpaRepository<CustomerDomain, Long> {

    Optional<CustomerDomain> findByDomain(String domain);

    List<CustomerDomain> findByCustomerId(Long customerId);

    void deleteByCustomerId(Long customerId);
}
