package com.aped.billing;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BillRepository extends JpaRepository<Bill, Long> {

    List<Bill> findAllByOrderByIdDesc();

    List<Bill> findAllByOrderByIdAsc();

    Optional<Bill> findByCustomerIdAndPeriod(long customerId, String period);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Bill b where b.id = :id")
    Optional<Bill> findForUpdate(@Param("id") long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Bill b where b.customerId = :customerId and b.period = :period")
    Optional<Bill> findByCustomerIdAndPeriodForUpdate(@Param("customerId") long customerId,
                                                      @Param("period") String period);
}
