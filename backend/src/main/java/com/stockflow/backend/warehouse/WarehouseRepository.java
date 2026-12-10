package com.stockflow.backend.warehouse;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface WarehouseRepository extends JpaRepository<Warehouse, Long> {
    @Query("""
            select w from Warehouse w where lower(w.code) = lower(:reference)
              or locate(lower(:reference), lower(w.name)) > 0
              or locate(lower(w.name), lower(:reference)) > 0
            order by w.id
            """)
    java.util.List<Warehouse> findDraftMatches(@Param("reference") String reference, Pageable pageable);
    java.util.Optional<Warehouse> findByCode(String code);
    boolean existsByCode(String code);
    boolean existsByCodeAndIdNot(String code, Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Warehouse w where w.id = :id")
    Optional<Warehouse> findByIdForUpdate(@Param("id") long id);

    @Query("""
            select w from Warehouse w
            where (lower(w.code) like lower(concat('%', :keyword, '%'))
                or lower(w.name) like lower(concat('%', :keyword, '%'))
                or lower(w.address) like lower(concat('%', :keyword, '%')))
              and (:enabled is null or w.enabled = :enabled)
            """)
    Page<Warehouse> search(@Param("keyword") String keyword, @Param("enabled") Boolean enabled, Pageable pageable);
}
