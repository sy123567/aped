package com.aped.customer;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GridRepository extends JpaRepository<Grid, String> {

    List<Grid> findAllByOrderByGridCodeAsc();
}
