package com.sepaplatform.fraud.repository;

import com.sepaplatform.fraud.domain.SanctionedIban;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SanctionedIbanRepository extends JpaRepository<SanctionedIban, String> {
}
