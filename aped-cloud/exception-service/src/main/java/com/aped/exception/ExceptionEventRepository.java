package com.aped.exception;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExceptionEventRepository extends JpaRepository<ExceptionEvent, Long> {

    List<ExceptionEvent> findByWaybillNoOrderByIdAsc(String waybillNo);
}
