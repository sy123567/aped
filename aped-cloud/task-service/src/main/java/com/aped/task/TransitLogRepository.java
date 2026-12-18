package com.aped.task;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransitLogRepository extends JpaRepository<TransitLog, Long> {

    /** id 升序（= 原版插入序）。 */
    List<TransitLog> findAllByOrderByIdAsc();

    /** 运单是否已有 security=1 的中转登记（供 exception-service 定责判定）。 */
    boolean existsByWaybillNoAndSecurity(String waybillNo, int security);
}
