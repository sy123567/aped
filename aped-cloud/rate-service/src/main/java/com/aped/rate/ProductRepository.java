package com.aped.rate;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<RateProduct, String> {

    List<RateProduct> findAllByOrderBySortAsc();
}
