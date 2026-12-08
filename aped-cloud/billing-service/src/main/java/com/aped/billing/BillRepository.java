package com.aped.billing;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BillRepository extends JpaRepository<Bill, Long> {

    List<Bill> findAllByOrderByIdDesc();

    List<Bill> findAllByOrderByIdAsc();

    Optional<Bill> findByCustomerIdAndPeriod(long customerId, String period);
}
