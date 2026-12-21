package com.forexbot.dto;

import java.time.Instant;

public record Mt5PositionSnapshotResponse(int acceptedPositions, Instant observedAt) {}
