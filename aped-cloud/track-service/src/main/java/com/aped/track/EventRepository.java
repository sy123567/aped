package com.aped.track;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventRepository extends JpaRepository<Event, Long> {

    List<Event> findByWaybillNoOrderByIdAsc(String waybillNo);

    List<Event> findByOrderNoOrderByIdAsc(String orderNo);

    List<Event> findByWaybillNoOrOrderNoOrderByIdAsc(String waybillNo, String orderNo);

    boolean existsByEventId(String eventId);
}
