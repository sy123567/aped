package com.aped.task;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {

    /** id 升序（= 原版 employees 表序，kpi-rows 等按此序出 courier 行）。 */
    List<Employee> findAllByOrderByIdAsc();
}
