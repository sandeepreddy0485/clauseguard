package com.clauseguard.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "transactions")
public class FinancialTransaction {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", nullable = false)
    private Document document;

    @Column(name = "date", nullable = false)
    private LocalDate date;

    @Column(nullable = false, columnDefinition = "text")
    private String merchant;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(columnDefinition = "text")
    private String category;

    @Column(precision = 14, scale = 2)
    private BigDecimal balance;

    @Column(name = "row_order")
    private Integer rowOrder;

    protected FinancialTransaction() {
    }

    public FinancialTransaction(Document document, LocalDate date, String merchant,
                                BigDecimal amount, String category) {
        this(document, date, merchant, amount, category, null, null);
    }

    public FinancialTransaction(Document document, LocalDate date, String merchant,
                                BigDecimal amount, String category, BigDecimal balance, Integer rowOrder) {
        this.id = UUID.randomUUID();
        this.document = document;
        this.date = date;
        this.merchant = merchant;
        this.amount = amount;
        this.category = category;
        this.balance = balance;
        this.rowOrder = rowOrder;
    }

    public UUID getId() {
        return id;
    }

    public Document getDocument() {
        return document;
    }

    public LocalDate getDate() {
        return date;
    }

    public String getMerchant() {
        return merchant;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCategory() {
        return category;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public Integer getRowOrder() {
        return rowOrder;
    }
}
