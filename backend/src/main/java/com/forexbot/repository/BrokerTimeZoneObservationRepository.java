package com.forexbot.repository;

import com.forexbot.entity.BrokerTimeZoneObservation;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BrokerTimeZoneObservationRepository
        extends JpaRepository<BrokerTimeZoneObservation, String> {
}
