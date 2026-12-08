package com.aped.task;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoutingHubRepository extends JpaRepository<RoutingHub, String> {

    /** code 升序（= 原版 getHubs 的 ORDER BY code，RoutingEngine 按此序命中枢纽）。 */
    List<RoutingHub> findAllByOrderByCodeAsc();
}
