package com.example.customs.customer;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DedupeReviewRepository extends JpaRepository<DedupeReview, Long> {

    Page<DedupeReview> findByStatusOrderByIdDesc(String status, Pageable pageable);

    List<DedupeReview> findByCustomerAAndCustomerBAndStatus(Long a, Long b, String status);

    long countByStatus(String status);
}
