package com.aped.billing;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WaybillRepository extends JpaRepository<Waybill, Long> {

    Optional<Waybill> findByWaybillNo(String waybillNo);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Waybill w where w.waybillNo = :no")
    Optional<Waybill> findByWaybillNoForUpdate(@Param("no") String no);

    Optional<Waybill> findByOrderNo(String orderNo);

    Optional<Waybill> findByOrderId(Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Waybill w where w.orderId = :orderId")
    Optional<Waybill> findByOrderIdForUpdate(@Param("orderId") Long orderId);

    List<Waybill> findAllByOrderByIdDesc();

    List<Waybill> findAllByOrderByIdAsc();
}
