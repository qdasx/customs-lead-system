package com.example.customs.customer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CustomerSocialRepository extends JpaRepository<CustomerSocial, Long> {

    List<CustomerSocial> findByCustomerId(Long customerId);
}
