package com.aped.task;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PickupTaskRepository extends JpaRepository<PickupTask, Long> {

    /** id 升序（= 原版插入序，快照/统计按此序处理）。 */
    List<PickupTask> findAllByOrderByIdAsc();

    /**
     * v_courier_load 的 load：该快递员 status IN ('待接单','已接单') 的揽收任务数
     *（派件任务不计，同原版视图定义；不建 SQL 视图，用聚合查询）。
     */
    long countByCourierIdAndStatusIn(Long courierId, Collection<String> statuses);
}
