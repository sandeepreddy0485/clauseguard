package com.clauseguard.repository;

import com.clauseguard.model.Clause;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ClauseRepository extends JpaRepository<Clause, UUID> {
    List<Clause> findByDocumentId(UUID documentId);

    @Query(value = "SELECT tsv::text FROM clauses WHERE document_id = :documentId ORDER BY page_number",
            nativeQuery = true)
    List<String> findSearchVectorsByDocumentId(@Param("documentId") UUID documentId);
}
