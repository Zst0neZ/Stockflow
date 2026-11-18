package com.stockflow.backend.inventory;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;

public interface InventoryTransactionRepository extends JpaRepository<InventoryTransaction, Long> {
    @EntityGraph(attributePaths = {"product", "warehouse", "operator"})
    List<InventoryTransaction> findAllByOrderByCreatedAtDesc();
    @EntityGraph(attributePaths = {"product", "warehouse", "operator"})
    Optional<InventoryTransaction> findByRequestId(UUID requestId);
    boolean existsByProductId(Long productId);
    long countByProductIdAndWarehouseId(Long productId, Long warehouseId);
    @Modifying
    @Transactional
    void deleteByProductId(Long productId);

    @Query(value = """
            select hashtextextended(cast(:requestId as text), 0)
            where pg_advisory_xact_lock(hashtextextended(cast(:requestId as text), 0)) is null
            """, nativeQuery = true)
    Long lockRequestId(@Param("requestId") UUID requestId);

    @EntityGraph(attributePaths = {"product", "warehouse", "operator"})
    @Query("""
            select t from InventoryTransaction t
            where (:type is null or t.type = :type)
              and (:productId is null or t.product.id = :productId)
              and (:warehouseId is null or t.warehouse.id = :warehouseId)
              and (:operatorId is null or t.operator.id = :operatorId)
              and t.createdAt >= :fromTime
              and t.createdAt < :toTime
            """)
    Page<InventoryTransaction> search(@Param("type") TransactionType type,
            @Param("productId") Long productId, @Param("warehouseId") Long warehouseId,
            @Param("operatorId") Long operatorId, @Param("fromTime") Instant fromTime,
            @Param("toTime") Instant toTime, Pageable pageable);
}
