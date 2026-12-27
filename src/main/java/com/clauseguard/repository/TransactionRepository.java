package com.clauseguard.repository;

import com.clauseguard.model.FinancialTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TransactionRepository extends JpaRepository<FinancialTransaction, UUID> {
    List<FinancialTransaction> findByDocumentId(UUID documentId);
}
