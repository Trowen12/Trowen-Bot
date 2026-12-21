package com.forexbot.strategy;

public interface TradingStrategy {
    String name();

    TradeProposal evaluate(MarketAnalysisContext context);
}
