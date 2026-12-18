package com.aped.order;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<Order, Long> {

    List<Order> findAllByOrderByIdDesc();

    Order findByOrderNo(String orderNo);

    boolean existsByOrderNo(String orderNo);

    long countByOrderNoStartingWith(String prefix);

    long countByStatus(String status);
}
