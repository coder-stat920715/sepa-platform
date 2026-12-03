package com.sepaplatform.fraud.repository;

import com.sepaplatform.fraud.domain.ScreeningDecision;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ScreeningDecisionRepository extends JpaRepository<ScreeningDecision, UUID> {
}
