package com.forexbot.strategy;

import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

@Component
public class StrategySignalResolver {
    public Resolution resolve(List<TradeProposal> proposals) {
        List<TradeProposal> directional = proposals.stream()
                .filter(TradeProposal::isTrade)
                .toList();
        long directionCount = directional.stream()
                .map(TradeProposal::direction)
                .distinct()
                .count();
        if (directionCount > 1) {
            return new Resolution(true, null, directional);
        }
        TradeProposal selected = directional.stream()
                .max(Comparator.comparing(TradeProposal::signalStrength)
                        .thenComparing(TradeProposal::strategyName))
                .orElse(null);
        List<TradeProposal> corroborating = directional.stream()
                .filter(proposal -> proposal != selected)
                .toList();
        return new Resolution(false, selected, corroborating);
    }

    public record Resolution(
            boolean conflicting,
            TradeProposal selected,
            List<TradeProposal> corroborating
    ) {}
}
