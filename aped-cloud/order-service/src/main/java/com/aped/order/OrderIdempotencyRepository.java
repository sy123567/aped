package com.aped.order;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderIdempotencyRepository extends JpaRepository<OrderIdempotency, Long> {

    Optional<OrderIdempotency> findByUserIdAndIdemKey(String userId, String idemKey);
}
