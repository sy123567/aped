package com.aped.report;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KpiWeightRepository extends JpaRepository<KpiWeight, String> {

    /** 对应原版 kpi.js getWeights()：ORDER BY weight DESC。 */
    List<KpiWeight> findAllByOrderByWeightDesc();
}
