import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Observable, timeout } from 'rxjs';

export interface BackendHealth {
  status: string;
  service: string;
  mode: string;
  timestamp: string;
  operatorAuthenticationRequired: boolean;
  operatorAuthenticationConfigured: boolean;
}

export interface AccountSnapshot {
  id: number;
  broker: string;
  brokerName?: string;
  brokerServer?: string;
  accountLogin?: string;
  accountCurrency?: string;
  balance?: number;
  equity?: number;
  freeMargin?: number;
  usedMargin?: number;
  marginLevel?: number;
  leverage?: number;
  stopOutLevel?: number;
  tradingAllowed?: boolean;
  accountType: string;
  terminalId?: string;
  capturedAt: string;
}

export interface BrokerTimeZoneInfo {
  utcOffsetSeconds: number;
  observedAt: string;
  serverTimeLocal?: string | null;
  ianaCandidateCount: number;
  ianaCandidateSample?: string[] | null;
}

export interface BrokerStatus {
  brokerName?: string | null;
  brokerServer?: string | null;
  accountCurrency?: string | null;
  accountType?: string | null;
  terminalId?: string | null;
  manualTimeZoneMapping?: boolean;
  timeZone?: BrokerTimeZoneInfo | null;
}

export interface DashboardSnapshot {
  account: AccountSnapshot | null;
  botStatus: string;
  tradingMode: string;
  liveAuthorized: boolean;
  broker?: BrokerStatus | null;
}

export interface StrategyDecision {
  id: string;
  symbol: string;
  brokerSymbol: string;
  timeframe: string;
  strategyName: string;
  direction: string;
  entryPrice: number | null;
  stopLoss: number | null;
  takeProfit: number | null;
  riskRewardRatio: number | null;
  signalStrength: number | null;
  supportingIndicators: string;
  entryConditions: string;
  explanation: string;
  dataStatus: string;
  decisionStatus: string;
  riskAmount: number | null;
  approvedVolume: number | null;
  riskExplanation: string | null;
  minimumRiskUsd: number | null;
  maximumRiskUsd: number | null;
  selectedRiskUsd: number | null;
  permittedRiskUsd: number | null;
  actualRiskUsd: number | null;
  riskPercentOfEquity: number | null;
  selectedRiskLevel: string | null;
  riskSelectionReason: string | null;
  expectedProfitUsd: number | null;
  remainingDailyLossUsd: number | null;
  remainingWeeklyLossUsd: number | null;
  commandId: string | null;
  sourceCandleTime: string;
  evaluatedAt: string;
}

export interface OpenPosition {
  positionTicket: number;
  positionIdentifier: number;
  symbol: string;
  direction: string;
  volume: number;
  openPrice: number;
  stopLoss: number;
  takeProfit: number;
  profit: number;
  swap: number;
  observedAt: string;
}

export interface StrategyDashboard {
  accountId: string | null;
  brokerServer: string | null;
  terminalId: string | null;
  tradingMode: string;
  botStatus: string;
  emergencyStopped: boolean;
  riskPolicy: string;
  newsStatus: NewsFeedStatus;
  newsAssessment: {
    status: string;
    permitsNewEntry: boolean;
    explanation: string;
    events: Array<{ headline: string; category: string | null; impactLevel: string; publishedAt: string }>;
  } | null;
  aiAdvisory: { status: string; summary: string };
  performanceStatus: string;
  performanceCurrency: string | null;
  dailyRealizedPnl: string | null;
  weeklyRealizedPnl: string | null;
  latestApprovedRiskAmount: number | null;
  riskBudgetUtilisationPercent: number | null;
  maximumOpenPositions: number;
  maximumAggregateOpenRisk: number;
  openPositions: OpenPosition[];
  decisions: StrategyDecision[];
  generatedAt: string;
}

export interface MarketTick {
  id: number;
  accountId: string;
  symbol: string;
  canonicalSymbol: string;
  bid: number;
  ask: number;
  spread: number;
  receivedAt: string;
  sourceTime: string;
}

export interface MarketCandle {
  id: number;
  symbol: string;
  timeframe: string;
  candleTime: string;
  open: number;
  high: number;
  low: number;
  close: number;
  sourceTimeZone?: string | null;
  timezoneConfidence?: string | null;
}

export interface MarketDataQuality {
  status: string;
  reason: string;
  lastTickAt: string | null;
  lastCandleAt: string | null;
  tickAgeSeconds: number | null;
}

export interface NewsFeedStatus {
  status: string;
  provider: string;
  message: string;
  checkedAt: string;
  providerLastPollAt?: string | null;
  providerLastPollStatus?: string | null;
  providerLastPollError?: string | null;
}

export interface ReadinessCheck {
  ok: boolean;
  detail: string;
}

export interface TradingReadiness {
  ready: boolean;
  failures: string[];
  checks: Record<string, ReadinessCheck>;
  accountId: string | null;
  brokerServer: string | null;
  terminalId: string | null;
  accountType: string | null;
  tradingMode: string;
  botStatus: string;
  evaluatedAt: string;
}

export interface AiProviderHealth {
  status: string;
  provider: string | null;
  model: string | null;
  lastLatencyMs: number | null;
  lastError: string | null;
}

export interface AiAdvisoryRecord {
  symbol: string;
  status: string;
  provider: string | null;
  model: string | null;
  latencyMs: number | null;
  summary: string | null;
  createdAt: string | null;
}

export interface AiStatus {
  health: AiProviderHealth;
  advisories: AiAdvisoryRecord[];
}

export interface NewsEvent {
  id: number;
  headline: string;
  affectedCurrencies: string;
  impactLevel: string;
  publishedAt: string;
  country: string | null;
}

@Injectable({ providedIn: 'root' })
export class HealthService {
  private readonly http = inject(HttpClient);
  private readonly operatorTokenKey = 'forexbot.operatorToken';

  hasOperatorToken(): boolean {
    return this.getOperatorToken().length > 0;
  }

  setOperatorToken(token: string): void {
    if (typeof sessionStorage !== 'undefined') {
      sessionStorage.setItem(this.operatorTokenKey, token);
    }
  }

  clearOperatorToken(): void {
    if (typeof sessionStorage !== 'undefined') {
      sessionStorage.removeItem(this.operatorTokenKey);
    }
  }

  private getOperatorToken(): string {
    return typeof sessionStorage === 'undefined'
      ? ''
      : sessionStorage.getItem(this.operatorTokenKey) ?? '';
  }

  private operatorHeaders(): HttpHeaders {
    return new HttpHeaders({
      'X-Execution-Operator-Token': this.getOperatorToken()
    });
  }

  getBackendHealth(): Observable<BackendHealth> {
    return this.http.get<BackendHealth>('/api/v1/mt5/health').pipe(timeout(5000));
  }

  getDashboard(): Observable<DashboardSnapshot> {
    return this.http.get<DashboardSnapshot>('/api/v1/dashboard', {
      headers: this.operatorHeaders()
    });
  }

  getStrategyDashboard(): Observable<StrategyDashboard> {
    return this.http.get<StrategyDashboard>('/api/v1/strategy/dashboard', {
      headers: this.operatorHeaders()
    });
  }

  getPrices(accountId: string): Observable<MarketTick[]> {
    return this.http.get<MarketTick[]>('/api/v1/market/prices', {
      params: { accountId },
      headers: this.operatorHeaders()
    });
  }

  getMarketQuality(accountId: string, symbol: string, timeframe: string): Observable<MarketDataQuality> {
    return this.http.get<MarketDataQuality>('/api/v1/market/quality', {
      params: { accountId, symbol, timeframe },
      headers: this.operatorHeaders()
    });
  }

  getCandles(accountId: string, symbol: string, timeframe: string): Observable<MarketCandle[]> {
    return this.http.get<MarketCandle[]>('/api/v1/market/candles', {
      params: { accountId, symbol, timeframe },
      headers: this.operatorHeaders()
    });
  }

  getNewsStatus(): Observable<NewsFeedStatus> {
    return this.http.get<NewsFeedStatus>('/api/v1/news/status', {
      headers: this.operatorHeaders()
    });
  }

  getNewsEvents(): Observable<NewsEvent[]> {
    return this.http.get<NewsEvent[]>('/api/v1/news/events', {
      headers: this.operatorHeaders()
    });
  }

  getReadiness(): Observable<TradingReadiness> {
    return this.http.get<TradingReadiness>('/api/v1/bot/readiness', {
      headers: this.operatorHeaders()
    });
  }

  acceptStartTrading(liveConfirmed = false): Observable<Record<string, string>> {
    return this.http.post<Record<string, string>>(
        `/api/v1/bot/accept-start?liveConfirmed=${liveConfirmed}`, {}, {
      headers: this.operatorHeaders()
    });
  }

  getAiStatus(): Observable<AiStatus> {
    return this.http.get<AiStatus>('/api/v1/ai/status', {
      headers: this.operatorHeaders()
    });
  }

  botAction(action: 'start' | 'stop' | 'pause' | 'emergency-stop' | 'monitor-only'): Observable<unknown> {
    return this.http.post(`/api/v1/bot/${action}`, {}, {
      headers: this.operatorHeaders()
    });
  }
}
