package com.forexbot.dto;

import java.time.Instant;

public record Mt5ClosedTradesResponse(int acceptedTrades, Instant syncedAt) {}
