package com.example.customs.mail;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SuppressionRepository extends JpaRepository<Suppression, Long> {

    Optional<Suppression> findByEmailNormalized(String emailNormalized);

    boolean existsByEmailNormalized(String emailNormalized);

    List<Suppression> findByDomain(String domain);

    void deleteByEmailNormalized(String emailNormalized);
}
