package com.restaurant.repository;

import com.restaurant.entity.DiningTableEntity;
import com.restaurant.enums.TableStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DiningTableRepository extends JpaRepository<DiningTableEntity, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select t from DiningTableEntity t where t.id = ?1")
    Optional<DiningTableEntity> findForUpdate(Long id);
    Optional<DiningTableEntity> findByCode(String code);
    List<DiningTableEntity> findByStatus(TableStatus status);
    boolean existsByCode(String code);
    boolean existsByCodeAndIdNot(String code, Long id);
    long countByStatus(TableStatus status);
}
