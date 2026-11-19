package com.stockflow.backend.inventory;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface InventoryRepository extends JpaRepository<Inventory, Long> {
    @Query(value = """
            select p.id as productId, p.sku as sku, p.name as productName, p.unit as unit,
                   w.id as warehouseId, w.code as warehouseCode, w.name as warehouseName,
                   coalesce(i.quantity, 0) as quantity, p.safety_stock as safetyStock,
                   (coalesce(i.quantity, 0) < p.safety_stock) as lowStock, i.updated_at as updatedAt
            from products p cross join warehouses w
            left join inventory i on i.product_id = p.id and i.warehouse_id = w.id
            where p.enabled = true and w.enabled = true
              and strpos(replace(regexp_replace(lower(p.sku || ' ' || p.name), '[[:space:]]', '', 'g'), '英寸', '寸'), cast(:term1 as text)) > 0
              and strpos(replace(regexp_replace(lower(p.sku || ' ' || p.name), '[[:space:]]', '', 'g'), '英寸', '寸'), cast(:term2 as text)) > 0
              and strpos(replace(regexp_replace(lower(p.sku || ' ' || p.name), '[[:space:]]', '', 'g'), '英寸', '寸'), cast(:term3 as text)) > 0
              and (cast(:warehouseId as bigint) is null or w.id = :warehouseId)
              and (:lowStock = false or coalesce(i.quantity, 0) < p.safety_stock)
            order by p.sku, w.code
            """, countQuery = """
            select count(*) from products p cross join warehouses w
            left join inventory i on i.product_id = p.id and i.warehouse_id = w.id
            where p.enabled = true and w.enabled = true
              and strpos(replace(regexp_replace(lower(p.sku || ' ' || p.name), '[[:space:]]', '', 'g'), '英寸', '寸'), cast(:term1 as text)) > 0
              and strpos(replace(regexp_replace(lower(p.sku || ' ' || p.name), '[[:space:]]', '', 'g'), '英寸', '寸'), cast(:term2 as text)) > 0
              and strpos(replace(regexp_replace(lower(p.sku || ' ' || p.name), '[[:space:]]', '', 'g'), '英寸', '寸'), cast(:term3 as text)) > 0
              and (cast(:warehouseId as bigint) is null or w.id = :warehouseId)
              and (:lowStock = false or coalesce(i.quantity, 0) < p.safety_stock)
            """, nativeQuery = true)
    Page<InventoryView> searchForAi(@Param("term1") String term1, @Param("term2") String term2,
            @Param("term3") String term3, @Param("warehouseId") Long warehouseId,
            @Param("lowStock") boolean lowStock, Pageable pageable);

    @Query(value = """
            with scored_products as (
                select p.*, (select count(*) from unnest(string_to_array(cast(:fragments as text), '|')) as fragment(value)
                    where strpos(replace(regexp_replace(lower(p.sku || ' ' || p.name), '[[:space:]]', '', 'g'), '英寸', '寸'), fragment.value) > 0) as score
                from products p where p.enabled = true
            )
            select p.id as productId, p.sku as sku, p.name as productName, p.unit as unit,
                   w.id as warehouseId, w.code as warehouseCode, w.name as warehouseName,
                   coalesce(i.quantity, 0) as quantity, p.safety_stock as safetyStock,
                   (coalesce(i.quantity, 0) < p.safety_stock) as lowStock, i.updated_at as updatedAt
            from scored_products p cross join warehouses w
            left join inventory i on i.product_id = p.id and i.warehouse_id = w.id
            where p.score >= greatest(1, ceil(cardinality(string_to_array(cast(:fragments as text), '|')) / 2.0)) and w.enabled = true
              and (cast(:warehouseId as bigint) is null or w.id = :warehouseId)
              and (:lowStock = false or coalesce(i.quantity, 0) < p.safety_stock)
            order by p.score desc, p.sku, w.code
            """, countQuery = """
            select count(*) from products p cross join warehouses w
            left join inventory i on i.product_id = p.id and i.warehouse_id = w.id
            where p.enabled = true and w.enabled = true
              and (select count(*) from unnest(string_to_array(cast(:fragments as text), '|')) as fragment(value)
                  where strpos(replace(regexp_replace(lower(p.sku || ' ' || p.name), '[[:space:]]', '', 'g'), '英寸', '寸'), fragment.value) > 0)
                  >= greatest(1, ceil(cardinality(string_to_array(cast(:fragments as text), '|')) / 2.0))
              and (cast(:warehouseId as bigint) is null or w.id = :warehouseId)
              and (:lowStock = false or coalesce(i.quantity, 0) < p.safety_stock)
            """, nativeQuery = true)
    Page<InventoryView> searchNearForAi(@Param("fragments") String fragments,
            @Param("warehouseId") Long warehouseId, @Param("lowStock") boolean lowStock, Pageable pageable);

    @Query(value = """
            select p.id as productId, p.sku as sku, p.name as productName, p.unit as unit,
                   w.id as warehouseId, w.code as warehouseCode, w.name as warehouseName,
                   coalesce(i.quantity, 0) as quantity, p.safety_stock as safetyStock,
                   (coalesce(i.quantity, 0) < p.safety_stock) as lowStock,
                   i.updated_at as updatedAt
            from products p cross join warehouses w
            left join inventory i on i.product_id = p.id and i.warehouse_id = w.id
            where p.sku = :sku and p.enabled = true and w.enabled = true
            order by w.code
            """, countQuery = """
            select count(*) from products p cross join warehouses w
            where p.sku = :sku and p.enabled = true and w.enabled = true
            """, nativeQuery = true)
    Page<InventoryView> searchByExactSku(@Param("sku") String sku, Pageable pageable);

    @Query("select i from Inventory i join fetch i.product join fetch i.warehouse")
    List<Inventory> findAllWithDetails();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Inventory i where i.product.id = :productId and i.warehouse.id = :warehouseId")
    Optional<Inventory> findForUpdate(@Param("productId") long productId, @Param("warehouseId") long warehouseId);

    Optional<Inventory> findByProductIdAndWarehouseId(Long productId, Long warehouseId);

    @Query("select count(i) > 0 from Inventory i where i.product.id = :productId and i.quantity > :quantity")
    boolean existsByProductIdAndQuantityGreaterThan(@Param("productId") long productId,
                                                     @Param("quantity") BigDecimal quantity);

    @Query("select count(i) > 0 from Inventory i where i.warehouse.id = :warehouseId and i.quantity > :quantity")
    boolean existsByWarehouseIdAndQuantityGreaterThan(@Param("warehouseId") long warehouseId,
                                                       @Param("quantity") BigDecimal quantity);

    @Query(value = """
            select p.id as productId, p.sku as sku, p.name as productName, p.unit as unit,
                   w.id as warehouseId, w.code as warehouseCode, w.name as warehouseName,
                   coalesce(i.quantity, 0) as quantity, p.safety_stock as safetyStock,
                   (coalesce(i.quantity, 0) < p.safety_stock) as lowStock,
                   i.updated_at as updatedAt
            from products p
            cross join warehouses w
            left join inventory i on i.product_id = p.id and i.warehouse_id = w.id
            where p.enabled = true and w.enabled = true
              and (:keyword is null or lower(p.sku) like lower(concat('%', cast(:keyword as text), '%'))
                   or lower(p.name) like lower(concat('%', cast(:keyword as text), '%')))
              and (:warehouseId is null or w.id = :warehouseId)
              and (:lowStock is null or :lowStock = false or coalesce(i.quantity, 0) < p.safety_stock)
            order by p.sku, w.code
            """,
            countQuery = """
            select count(*)
            from products p
            cross join warehouses w
            left join inventory i on i.product_id = p.id and i.warehouse_id = w.id
            where p.enabled = true and w.enabled = true
              and (:keyword is null or lower(p.sku) like lower(concat('%', cast(:keyword as text), '%'))
                   or lower(p.name) like lower(concat('%', cast(:keyword as text), '%')))
              and (:warehouseId is null or w.id = :warehouseId)
              and (:lowStock is null or :lowStock = false or coalesce(i.quantity, 0) < p.safety_stock)
            """, nativeQuery = true)
    Page<InventoryView> search(@Param("keyword") String keyword, @Param("warehouseId") Long warehouseId,
                               @Param("lowStock") Boolean lowStock, Pageable pageable);
}
