package com.example.customs.customer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customer, Long>, JpaSpecificationExecutor<Customer> {

    Optional<Customer> findByIdAndDeletedFalse(Long id);

    List<Customer> findByNormalizedNameAndDeletedFalse(String normalizedName);

    long countByDeletedFalse();

    long countByOwnerIdAndDeletedFalse(Long ownerId);
}
