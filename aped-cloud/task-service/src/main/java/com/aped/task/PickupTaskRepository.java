package com.aped.task;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PickupTaskRepository extends JpaRepository<PickupTask, Long> {

    /** id 升序（= 原版插入序，快照/统计按此序处理）。 */
    List<PickupTask> findAllByOrderByIdAsc();

    /**
     * v_courier_load 的 load：该快递员 status IN ('待接单','已接单') 的揽收任务数
     *（派件任务不计，同原版视图定义；不建 SQL 视图，用聚合查询）。
     */
    long countByCourierIdAndStatusIn(Long courierId, Collection<String> statuses);

    List<PickupTask> findByOrderIdAndStatusIn(long orderId, Collection<String> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PickupTask t where t.id = :id")
    Optional<PickupTask> findForUpdate(@Param("id") long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PickupTask t where t.orderId = :orderId")
    List<PickupTask> findByOrderIdForUpdate(@Param("orderId") long orderId);
}
