package com.aped.billing;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BillItemRepository extends JpaRepository<BillItem, Long> {

    List<BillItem> findByBillIdOrderByIdAsc(long billId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from BillItem i where i.id = :id")
    Optional<BillItem> findForUpdate(@Param("id") long id);
}
