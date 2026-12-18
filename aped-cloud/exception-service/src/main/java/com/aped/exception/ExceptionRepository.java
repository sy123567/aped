package com.aped.exception;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExceptionRepository extends JpaRepository<ExceptionRecord, Long> {

    List<ExceptionRecord> findAllByOrderByIdDesc();

    List<ExceptionRecord> findAllByOrderByIdAsc();

    List<ExceptionRecord> findByWaybillNoOrderByIdDesc(String waybillNo);
}
