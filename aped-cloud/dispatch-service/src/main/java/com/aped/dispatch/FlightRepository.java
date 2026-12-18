package com.aped.dispatch;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FlightRepository extends JpaRepository<Flight, String> {

    List<Flight> findAllByOrderByFlightNoAsc();
}
