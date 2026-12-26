package com.aped.exception;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExceptionRepository extends JpaRepository<ExceptionRecord, Long> {

    List<ExceptionRecord> findAllByOrderByIdDesc();

    List<ExceptionRecord> findAllByOrderByIdAsc();

    List<ExceptionRecord> findByWaybillNoOrderByIdDesc(String waybillNo);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ExceptionRecord e where e.waybillNo = :waybillNo and e.status <> '已关闭' order by e.id desc")
    List<ExceptionRecord> findOpenByWaybillNoForUpdate(@Param("waybillNo") String waybillNo);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ExceptionRecord e where e.id = :id")
    Optional<ExceptionRecord> findForUpdate(@Param("id") long id);
}
