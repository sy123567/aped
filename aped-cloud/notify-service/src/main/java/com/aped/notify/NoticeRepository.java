package com.aped.notify;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NoticeRepository extends JpaRepository<Notice, Long> {

    List<Notice> findAllByOrderByIdDesc();

    List<Notice> findByRefNoOrderByIdDesc(String refNo);

    boolean existsByEventId(String eventId);
}
