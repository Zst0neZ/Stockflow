package com.stockflow.backend.inventory;

import com.stockflow.backend.product.Product;
import com.stockflow.backend.user.User;
import com.stockflow.backend.warehouse.Warehouse;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "inventory_transactions")
public class InventoryTransaction {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "request_id", nullable = false, unique = true) private UUID requestId;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "product_id", updatable = false) private Product product;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "warehouse_id", updatable = false) private Warehouse warehouse;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private TransactionType type;
    @Column(name = "change_quantity", nullable = false, precision = 19, scale = 3) private BigDecimal changeQuantity;
    @Column(name = "before_quantity", nullable = false, precision = 19, scale = 3) private BigDecimal beforeQuantity;
    @Column(name = "after_quantity", nullable = false, precision = 19, scale = 3) private BigDecimal afterQuantity;
    @Column(nullable = false, length = 200) private String reason;
    @Column(length = 500) private String note;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "operator_id", updatable = false) private User operator;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    protected InventoryTransaction() {}
    public InventoryTransaction(UUID requestId, Product product, Warehouse warehouse, TransactionType type,
            BigDecimal changeQuantity, BigDecimal beforeQuantity, BigDecimal afterQuantity,
            String reason, String note, User operator) {
        this.requestId=requestId; this.product=product; this.warehouse=warehouse; this.type=type;
        this.changeQuantity=changeQuantity; this.beforeQuantity=beforeQuantity; this.afterQuantity=afterQuantity;
        this.reason=reason; this.note=note; this.operator=operator;
    }
    @PrePersist void prePersist() { createdAt = Instant.now(); }
    public Long getId(){return id;} public UUID getRequestId(){return requestId;} public Product getProduct(){return product;}
    public Warehouse getWarehouse(){return warehouse;} public TransactionType getType(){return type;}
    public BigDecimal getChangeQuantity(){return changeQuantity;} public BigDecimal getBeforeQuantity(){return beforeQuantity;}
    public BigDecimal getAfterQuantity(){return afterQuantity;} public String getReason(){return reason;}
    public String getNote(){return note;} public User getOperator(){return operator;} public Instant getCreatedAt(){return createdAt;}
}
