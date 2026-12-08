package com.aped.billing;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WaybillRepository extends JpaRepository<Waybill, Long> {

    Optional<Waybill> findByWaybillNo(String waybillNo);

    Optional<Waybill> findByOrderNo(String orderNo);

    List<Waybill> findAllByOrderByIdDesc();

    List<Waybill> findAllByOrderByIdAsc();
}
