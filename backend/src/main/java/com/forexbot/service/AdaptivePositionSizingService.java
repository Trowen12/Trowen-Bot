package com.forexbot.service;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
public class AdaptivePositionSizingService {

    private static final BigDecimal MAX_RISK_PER_TRADE = new BigDecimal("0.0025");

    public record PositionSizingRequest(
            BigDecimal equity,
            BigDecimal riskPerTrade,
            BigDecimal stopLossDistance,
            BigDecimal tickValue,
            BigDecimal tickSize,
            BigDecimal contractSize,
            BigDecimal minimumVolume,
            BigDecimal maximumVolume,
            BigDecimal volumeStep,
            BigDecimal maximumExposureVolume,
            BigDecimal availableMargin,
            BigDecimal marginPerLot
    ) {}

    public record PositionSizingResult(
            BigDecimal approvedVolume,
            boolean approved,
            String explanation
    ) {}

    public PositionSizingResult calculate(PositionSizingRequest request) {
        return calculate(request, null);
    }

    public PositionSizingResult calculate(
            PositionSizingRequest request, BigDecimal maximumRiskAmount) {
        if (request == null
                || request.equity() == null
                || request.riskPerTrade() == null
                || request.stopLossDistance() == null
                || request.tickValue() == null
                || request.tickSize() == null
                || request.contractSize() == null
                || request.minimumVolume() == null
                || request.maximumVolume() == null
                || request.volumeStep() == null
                || request.maximumExposureVolume() == null
                || request.availableMargin() == null
                || request.marginPerLot() == null
                || request.equity().signum() <= 0
                || request.riskPerTrade().signum() <= 0
                || request.riskPerTrade().compareTo(MAX_RISK_PER_TRADE) > 0
                || maximumRiskAmount != null && maximumRiskAmount.signum() <= 0
                || request.stopLossDistance().signum() <= 0
                || request.tickValue().signum() <= 0
                || request.tickSize().signum() <= 0
                || request.contractSize().signum() <= 0
                || request.minimumVolume().signum() <= 0
                || request.maximumVolume().compareTo(request.minimumVolume()) < 0
                || request.volumeStep().signum() <= 0
                || request.maximumExposureVolume().signum() <= 0
                || request.availableMargin().signum() < 0
                || request.marginPerLot().signum() <= 0) {
            return new PositionSizingResult(BigDecimal.ZERO, false,
                    "Required account or instrument values are missing or invalid");
        }

        BigDecimal percentageRiskAmount = request.equity().multiply(request.riskPerTrade());
        BigDecimal riskAmount = maximumRiskAmount == null
                ? percentageRiskAmount
                : percentageRiskAmount.min(maximumRiskAmount);
        BigDecimal ticks = request.stopLossDistance().divide(request.tickSize(), 10, RoundingMode.CEILING);
        BigDecimal riskVolume = riskAmount.divide(ticks.multiply(request.tickValue()), 10, RoundingMode.DOWN);

        BigDecimal allowed = riskVolume
                .min(request.maximumVolume())
                .min(request.maximumExposureVolume());
        BigDecimal marginVolume = request.availableMargin()
                .divide(request.marginPerLot(), 10, RoundingMode.DOWN);
        allowed = allowed.min(marginVolume);
        if (allowed.compareTo(request.minimumVolume()) < 0) {
            return new PositionSizingResult(BigDecimal.ZERO, false,
                    "Risk and available margin do not permit the broker minimum volume");
        }

        BigDecimal units = allowed.subtract(request.minimumVolume())
                .divide(request.volumeStep(), 0, RoundingMode.DOWN);
        BigDecimal rounded = request.minimumVolume().add(request.volumeStep().multiply(units));

        if (rounded.compareTo(request.minimumVolume()) < 0 || rounded.compareTo(allowed) > 0) {
            return new PositionSizingResult(BigDecimal.ZERO, false,
                    "Risk and available margin do not permit the broker minimum volume");
        }
        return new PositionSizingResult(rounded, true,
                "Volume is rounded down and capped by risk, exposure, margin, and broker limits");
    }
}
