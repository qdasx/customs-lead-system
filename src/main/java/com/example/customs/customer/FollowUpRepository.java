package com.example.customs.customer;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface FollowUpRepository extends JpaRepository<FollowUp, Long> {

    Page<FollowUp> findByCustomerIdOrderByCreatedAtDesc(Long customerId, Pageable pageable);

    List<FollowUp> findByNextFollowAtBetweenAndCustomerIdInOrderByNextFollowAtAsc(
            LocalDateTime from, LocalDateTime to, List<Long> customerIds);
}
