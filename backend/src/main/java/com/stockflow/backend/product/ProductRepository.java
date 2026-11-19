package com.stockflow.backend.product;

import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ProductRepository extends JpaRepository<Product, Long> {
    @Query("""
            select p from Product p where lower(p.sku) = lower(:reference)
              or locate(lower(:reference), lower(p.name)) > 0
              or locate(lower(p.name), lower(:reference)) > 0
            order by p.id
            """)
    java.util.List<Product> findDraftMatches(@Param("reference") String reference, Pageable pageable);
    Optional<Product> findBySku(String sku);
    boolean existsBySku(String sku);
    boolean existsBySkuAndIdNot(String sku, Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") long id);

    @Query("""
            select p from Product p
            where (lower(p.sku) like lower(concat('%', :keyword, '%'))
                or lower(p.name) like lower(concat('%', :keyword, '%')))
              and (:enabled is null or p.enabled = :enabled)
            """)
    Page<Product> search(@Param("keyword") String keyword, @Param("enabled") Boolean enabled, Pageable pageable);
}
