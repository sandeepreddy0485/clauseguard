package com.clauseguard.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "clauses")
public class Clause {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", nullable = false)
    private Document document;

    @Column(name = "page_number", nullable = false)
    private int pageNumber;

    @Column(name = "text", nullable = false, columnDefinition = "text")
    private String text;

    @Column(name = "tsv", nullable = false, insertable = false, updatable = false,
            columnDefinition = "tsvector")
    private String tsv;

    protected Clause() {
    }

    public Clause(Document document, int pageNumber, String text) {
        this.id = UUID.randomUUID();
        this.document = document;
        this.pageNumber = pageNumber;
        this.text = text;
    }

    public UUID getId() {
        return id;
    }

    public Document getDocument() {
        return document;
    }

    public int getPageNumber() {
        return pageNumber;
    }

    public String getText() {
        return text;
    }

    public String getTsv() {
        return tsv;
    }
}
