package com.aped.task;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryTaskRepository extends JpaRepository<DeliveryTask, Long> {

    /** id 升序（= 原版插入序，快照/统计按此序处理）。 */
    List<DeliveryTask> findAllByOrderByIdAsc();
}
