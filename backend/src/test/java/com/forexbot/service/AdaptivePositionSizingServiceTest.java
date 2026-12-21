package com.forexbot.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class AdaptivePositionSizingServiceTest {
    private final AdaptivePositionSizingService service =
            new AdaptivePositionSizingService();

    @Test
    void roundsDownToBrokerVolumeStep() {
        AdaptivePositionSizingService.PositionSizingRequest request =
                new AdaptivePositionSizingService.PositionSizingRequest(
                        new BigDecimal("10000"),
                        new BigDecimal("0.0025"),
                        new BigDecimal("0.0020"),
                        new BigDecimal("10"),
                        new BigDecimal("0.00001"),
                        new BigDecimal("100000"),
                        new BigDecimal("0.01"),
                        new BigDecimal("100"),
                        new BigDecimal("0.01"),
                        new BigDecimal("5"),
                        new BigDecimal("10000"),
                        new BigDecimal("1000")
                );

        var result = service.calculate(request);

        assertTrue(result.approved());
        assertEquals(new BigDecimal("0.01"), result.approvedVolume());
    }

    @Test
    void rejectsVolumeBelowMinimum() {
        AdaptivePositionSizingService.PositionSizingRequest request =
                new AdaptivePositionSizingService.PositionSizingRequest(
                        new BigDecimal("100"),
                        new BigDecimal("0.001"),
                        new BigDecimal("1"),
                        new BigDecimal("10"),
                        new BigDecimal("0.00001"),
                        new BigDecimal("100000"),
                        new BigDecimal("0.10"),
                        new BigDecimal("10"),
                        new BigDecimal("0.01"),
                        new BigDecimal("1"),
                        new BigDecimal("1000"),
                        BigDecimal.ZERO
                );

        var result = service.calculate(request);

        assertFalse(result.approved());
        assertEquals(BigDecimal.ZERO, result.approvedVolume());
    }

    @Test
    void rejectsRiskBudgetJustBelowBrokerMinimumWithoutRoundingUp() {
        var request = new AdaptivePositionSizingService.PositionSizingRequest(
                new BigDecimal("10000"),
                new BigDecimal("0.0025"),
                new BigDecimal("0.5"),
                BigDecimal.ONE,
                new BigDecimal("0.0001"),
                new BigDecimal("100000"),
                new BigDecimal("0.01"),
                new BigDecimal("100"),
                new BigDecimal("0.01"),
                new BigDecimal("100"),
                new BigDecimal("100000"),
                new BigDecimal("1000"));

        var result = service.calculate(request);

        assertFalse(result.approved());
        assertEquals(BigDecimal.ZERO, result.approvedVolume());
        assertTrue(result.explanation().contains("broker minimum volume"));
    }

    @Test
    void rejectsMissingPriceData() {
        AdaptivePositionSizingService.PositionSizingRequest request =
                new AdaptivePositionSizingService.PositionSizingRequest(
                        BigDecimal.ZERO, BigDecimal.ONE, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ZERO
                );

        assertFalse(service.calculate(request).approved());
    }

    @Test
    void capsRiskAtQuarterPercent() {
        AdaptivePositionSizingService.PositionSizingRequest request =
                new AdaptivePositionSizingService.PositionSizingRequest(
                        new BigDecimal("100000"), new BigDecimal("0.01"),
                        new BigDecimal("0.001"), new BigDecimal("1"),
                        new BigDecimal("0.00001"), new BigDecimal("100000"),
                        new BigDecimal("0.01"), new BigDecimal("100"),
                        new BigDecimal("0.01"), new BigDecimal("100"),
                        new BigDecimal("100000"), new BigDecimal("1000")
                );

        assertFalse(service.calculate(request).approved());
    }

    @Test
    void capsVolumeByAvailableMargin() {
        AdaptivePositionSizingService.PositionSizingRequest request =
                new AdaptivePositionSizingService.PositionSizingRequest(
                        new BigDecimal("10000"), new BigDecimal("0.0025"),
                        new BigDecimal("0.0001"), new BigDecimal("1"),
                        new BigDecimal("0.00001"), new BigDecimal("100000"),
                        new BigDecimal("0.01"), new BigDecimal("100"),
                        new BigDecimal("0.01"), new BigDecimal("100"),
                        new BigDecimal("250"), new BigDecimal("1000")
                );

        var result = service.calculate(request);

        assertTrue(result.approved());
        assertEquals(new BigDecimal("0.25"), result.approvedVolume());
    }

    @Test
    void roundsVolumeStepsFromTheBrokerMinimumRatherThanZero() {
        var request = new AdaptivePositionSizingService.PositionSizingRequest(
                new BigDecimal("10000"),
                new BigDecimal("0.0025"),
                new BigDecimal("0.001"),
                new BigDecimal("10"),
                new BigDecimal("0.0001"),
                new BigDecimal("100000"),
                new BigDecimal("0.03"),
                new BigDecimal("100"),
                new BigDecimal("0.02"),
                new BigDecimal("0.24"),
                new BigDecimal("5000"),
                new BigDecimal("1000"));

        var result = service.calculate(request);

        assertTrue(result.approved());
        assertEquals(0, result.approvedVolume().compareTo(new BigDecimal("0.23")));
    }

    @Test
    void respectsExplicitDollarBudgetWithBrokerTickValue() {
        var request = new AdaptivePositionSizingService.PositionSizingRequest(
                new BigDecimal("1000"),
                new BigDecimal("0.0025"),
                new BigDecimal("0.001"),
                new BigDecimal("10"),
                new BigDecimal("0.0001"),
                new BigDecimal("100000"),
                new BigDecimal("0.01"),
                new BigDecimal("100"),
                new BigDecimal("0.01"),
                new BigDecimal("100"),
                new BigDecimal("5000"),
                new BigDecimal("1000"));

        var result = service.calculate(request, new BigDecimal("2.00"));

        assertTrue(result.approved());
        assertEquals(0, result.approvedVolume().compareTo(new BigDecimal("0.02")));
    }

    @Test
    void doesNotRoundVolumeUpToMeetTheDollarBudget() {
        var request = new AdaptivePositionSizingService.PositionSizingRequest(
                new BigDecimal("1000"),
                new BigDecimal("0.0025"),
                new BigDecimal("0.001"),
                new BigDecimal("100"),
                new BigDecimal("0.0001"),
                new BigDecimal("100000"),
                new BigDecimal("0.01"),
                new BigDecimal("100"),
                new BigDecimal("0.01"),
                new BigDecimal("100"),
                new BigDecimal("5000"),
                new BigDecimal("1000"));

        var result = service.calculate(request, new BigDecimal("0.50"));

        assertFalse(result.approved());
        assertEquals(BigDecimal.ZERO, result.approvedVolume());
        assertTrue(result.explanation().contains("broker minimum volume"));
    }
}
