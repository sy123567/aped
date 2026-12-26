package com.aped.task;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryTaskRepository extends JpaRepository<DeliveryTask, Long> {

    /** id 升序（= 原版插入序，快照/统计按此序处理）。 */
    List<DeliveryTask> findAllByOrderByIdAsc();

    List<DeliveryTask> findByWaybillNoAndStatusNot(String waybillNo, String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from DeliveryTask t where t.id = :id")
    Optional<DeliveryTask> findForUpdate(@Param("id") long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from DeliveryTask t where t.waybillNo = :waybillNo")
    List<DeliveryTask> findByWaybillNoForUpdate(@Param("waybillNo") String waybillNo);
}
