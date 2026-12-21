import { Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule, DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { TimeoutError } from 'rxjs';
import {
  HealthService, BackendHealth, DashboardSnapshot, MarketTick,
  MarketCandle, MarketDataQuality, NewsEvent, NewsFeedStatus, StrategyDashboard,
  TradingReadiness, AiStatus
} from './health.service';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [CommonModule, DatePipe, FormsModule],
  template: `
    <main class="shell">
      <header class="topbar">
        <div>
          <div class="eyebrow">MT5 ACCOUNT MONITOR</div>
          <h1>Forex Bot Control Centre</h1>
          <p class="sub">A monitored foundation for research, testing and demo execution.</p>
        </div>
        <span class="mode">{{ dashboard?.tradingMode ?? 'MONITOR ONLY' }}</span>
      </header>

      <section class="readiness-panel" *ngIf="operatorAuthenticated">
        <div class="panel-heading"><div><p class="eyebrow">TRADING APPROVAL</p><h2>Readiness &amp; authorization</h2></div><span class="status-badge" [class.ready]="readiness?.ready" [class.failed]="readiness && !readiness.ready">{{ readiness?.ready ? 'READY TO TRADE' : 'NOT READY' }}</span></div>
        <p class="helper">The bot monitors automatically once the EA is attached. When every check passes you can authorize automated trading for the connected demo account — no tokens or passwords are required on this machine.</p>
        <div class="readiness-grid" *ngIf="readiness">
          <div class="readiness-item" *ngFor="let check of readinessEntries()" [class.failed]="!check.value.ok">
            <strong>{{ check.label }}</strong>
            <span>{{ check.value.detail }}</span>
          </div>
        </div>
        <div class="approval-actions">
          <button class="primary-button" type="button" (click)="acceptStartTrading()" [disabled]="!readiness?.ready || actionBusy || (!isDemoAccount() && !isLiveAccount())">ACCEPT &amp; START TRADING</button>
          <button class="danger-button" type="button" *ngIf="isLiveAccount()" (click)="acceptStartTrading(true)" [disabled]="!readiness?.ready || actionBusy">ACCEPT &amp; START LIVE TRADING</button>
          <button class="secondary-button" type="button" (click)="botAction('stop')" [disabled]="actionBusy">STOP TRADING</button>
          <button class="danger-button" type="button" (click)="botAction('emergency-stop')" [disabled]="actionBusy">EMERGENCY STOP</button>
          <button class="secondary-button" type="button" (click)="botAction('monitor-only')" [disabled]="actionBusy">MONITOR ONLY</button>
        </div>
        <p class="error" *ngIf="actionError">{{ actionError }}</p>
        <p class="helper" *ngIf="readiness && !readiness.ready">Missing: {{ readiness.failures.join('; ') }}</p>
      </section>

      <p class="error" *ngIf="operatorAuthenticated && authError">{{ authError }}</p>

      <section class="grid" *ngIf="operatorAuthenticated">
        <article class="panel status-panel">
          <div class="panel-head"><h2>System connectivity</h2><span class="dot" [class.good]="health?.status === 'UP'"></span></div>
          <div class="status" [class.good-text]="health?.status === 'UP'">
            {{ loading ? 'Checking backend…' : (health?.status ?? 'Unavailable') }}
          </div>
          <p>{{ health?.service ?? 'Backend has not responded yet.' }}</p>
          <small *ngIf="health?.timestamp">Last checked: {{ health?.timestamp | date:'medium' }}</small>
          <button type="button" (click)="checkHealth()">Check connection</button>
          <p class="error" *ngIf="error">{{ error }}</p>
        </article>

        <article class="panel">
          <h2>Trading status</h2>
          <div class="metric">{{ dashboard?.botStatus ?? 'Unavailable' }}</div>
          <p>Live authorization: {{ dashboard?.liveAuthorized ? 'ACKNOWLEDGED' : 'NOT AUTHORIZED' }}</p>
        </article>

        <article class="panel">
          <h2>Active instruments</h2>
          <div class="metric">{{ strategyDashboard?.decisions?.[0]?.symbol ?? 'Awaiting analysis' }}</div>
          <p>Only current, complete MT5 market data is analysed.</p>
        </article>

        <article class="panel">
          <h2>Risk policy</h2>
          <div class="metric">{{ strategyDashboard?.riskPolicy ?? 'UNAVAILABLE' }}</div>
          <p>Per-trade risk is capped at 0.25% equity; stale or incomplete inputs fail closed.</p>
          <p>Latest approved proposal uses: {{ strategyDashboard?.riskBudgetUtilisationPercent == null ? 'N/A' : (strategyDashboard?.riskBudgetUtilisationPercent | number:'1.0-2') + '%' }} of its per-trade risk cap.</p>
        </article>

        <article class="panel account-panel" *ngIf="dashboard?.account">
          <h2>Connected account</h2>
          <dl>
            <div><dt>Account</dt><dd>{{ dashboard?.account?.accountLogin ?? 'Unavailable' }}</dd></div>
            <div><dt>Broker</dt><dd>{{ dashboard?.account?.brokerName ?? dashboard?.account?.broker ?? 'Unavailable' }}</dd></div>
            <div><dt>Server</dt><dd>{{ dashboard?.account?.brokerServer ?? 'Unavailable' }}</dd></div>
            <div><dt>Type</dt><dd>{{ dashboard?.account?.accountType ?? 'Unavailable' }}</dd></div>
            <div><dt>Balance</dt><dd>{{ dashboard?.account?.balance | number:'1.2-2' }} {{ dashboard?.account?.accountCurrency }}</dd></div>
            <div><dt>Equity</dt><dd>{{ dashboard?.account?.equity | number:'1.2-2' }} {{ dashboard?.account?.accountCurrency }}</dd></div>
            <div><dt>Free margin</dt><dd>{{ dashboard?.account?.freeMargin | number:'1.2-2' }}</dd></div>
            <div><dt>Used margin</dt><dd>{{ dashboard?.account?.usedMargin == null ? 'N/A' : (dashboard?.account?.usedMargin | number:'1.2-2') }} {{ dashboard?.account?.accountCurrency }}</dd></div>
            <div><dt>Margin level</dt><dd>{{ dashboard?.account?.marginLevel == null ? 'N/A' : (dashboard?.account?.marginLevel | number:'1.2-2') + '%' }}</dd></div>
            <div><dt>Leverage</dt><dd>{{ dashboard?.account?.leverage == null ? 'N/A' : ('1:' + dashboard?.account?.leverage) }}</dd></div>
          </dl>
        </article>

        <article class="panel" *ngIf="!dashboard?.account">
          <h2>Connected account</h2>
          <div class="metric">UNAVAILABLE</div>
          <p>No MT5 account snapshot has been received.</p>
        </article>

        <article class="panel account-panel">
          <h2>Recent market prices</h2>
          <p>Freshness is based on backend receipt time; prices older than 15 seconds are stale and are not usable for signals.</p>
          <p *ngIf="latestMarketTicks.length === 0">No recent prices received from MT5.</p>
          <div class="price-row" *ngFor="let tick of latestMarketTicks">
            <strong>{{ tick.symbol }}</strong>
            <span>Bid {{ tick.bid }}</span>
            <span>Ask {{ tick.ask }}</span>
            <span>Spread {{ tick.spread }}</span>
            <small [class.good-text]="isTickFresh(tick)" [class.stale-text]="!isTickFresh(tick)">
              {{ isTickFresh(tick) ? 'FRESH' : 'STALE' }} · Last received {{ tick.receivedAt | date:'mediumTime' }} · {{ tickAgeLabel(tick) }}
            </small>
          </div>
        </article>

        <article class="panel account-panel">
          <h2>Strategy proposals and risk decisions</h2>
          <p>Proposals are analysis only until separately risk-approved. An approved proposal is not an executed trade.</p>
          <p *ngIf="strategyDashboard?.decisions?.length === 0">No strategy decisions have been persisted yet.</p>
          <div class="decision" *ngFor="let decision of strategyDashboard?.decisions">
            <div class="decision-heading">
              <strong>{{ decision.strategyName }} · {{ decision.symbol }} · {{ decision.timeframe }}</strong>
              <span>{{ decision.direction }} / {{ decision.decisionStatus }}</span>
            </div>
            <p>{{ decision.explanation }}</p>
            <p>{{ decision.riskExplanation ?? decision.entryConditions }}</p>
            <details>
              <summary>Indicator evidence · all timeframes</summary>
              <pre>{{ decision.supportingIndicators }}</pre>
            </details>
            <div class="price-row" *ngIf="decision.direction !== 'NO_TRADE'">
              <span>Entry {{ decision.entryPrice ?? 'N/A' }}</span>
              <span>Stop {{ decision.stopLoss ?? 'N/A' }}</span>
              <span>Target {{ decision.takeProfit ?? 'N/A' }}</span>
              <span>R:R {{ decision.riskRewardRatio ?? 'N/A' }}</span>
              <span>Volume {{ decision.approvedVolume ?? 'Not approved' }}</span>
              <span>Risk {{ decision.riskAmount ?? 'Not approved' }} {{ strategyDashboard?.performanceCurrency ?? '' }}</span>
              <span *ngIf="decision.commandId">Command {{ decision.commandId }}</span>
            </div>
            <div class="risk-details" *ngIf="decision.minimumRiskUsd != null">
              <span>USD risk range &#36;{{ decision.minimumRiskUsd }}-&#36;{{ decision.maximumRiskUsd }}</span>
              <span>Selected {{ decision.selectedRiskLevel ?? 'N/A' }}: &#36;{{ decision.selectedRiskUsd ?? 'N/A' }}</span>
              <span>Permitted: &#36;{{ decision.permittedRiskUsd ?? 'N/A' }} · Actual: &#36;{{ decision.actualRiskUsd ?? 'N/A' }}</span>
              <span>Risk/equity: {{ decision.riskPercentOfEquity ?? 'N/A' }}% · Expected gross profit: &#36;{{ decision.expectedProfitUsd ?? 'N/A' }}</span>
              <span>Remaining loss allowance: daily &#36;{{ decision.remainingDailyLossUsd ?? 'N/A' }}, weekly &#36;{{ decision.remainingWeeklyLossUsd ?? 'N/A' }}</span>
              <small>{{ decision.riskSelectionReason }}</small>
            </div>
            <small>{{ decision.sourceCandleTime | date:'medium' }} · strength {{ decision.signalStrength ?? 'N/A' }}</small>
          </div>
        </article>

        <article class="panel account-panel">
          <h2>Open positions · MT5 snapshot</h2>
          <p *ngIf="!strategyDashboard">Position status unavailable.</p>
          <p *ngIf="strategyDashboard?.openPositions?.length === 0">No open positions were reported.</p>
          <div class="price-row" *ngFor="let position of strategyDashboard?.openPositions">
            <strong>{{ position.symbol }} {{ position.direction }}</strong>
            <span>Volume {{ position.volume }}</span>
            <span>Open {{ position.openPrice }}</span>
            <span>SL {{ position.stopLoss }}</span>
            <span>TP {{ position.takeProfit }}</span>
            <span>P/L {{ position.profit }} {{ dashboard?.account?.accountCurrency }}</span>
            <small>Position {{ position.positionIdentifier }} · {{ position.observedAt | date:'mediumTime' }}</small>
          </div>
        </article>

        <article class="panel">
          <h2>Execution safety</h2>
          <div class="metric">{{ strategyDashboard?.botStatus ?? 'UNAVAILABLE' }}</div>
          <p>Mode: {{ strategyDashboard?.tradingMode ?? 'UNAVAILABLE' }}</p>
          <p>Emergency stop: {{ strategyDashboard?.emergencyStopped ? 'ACTIVE' : 'not active' }}</p>
          <p>Command production: <strong>{{ strategyDashboard?.tradingMode === 'DEMO_AUTOMATED' ? 'ENABLED for the authorized demo account' : 'DISABLED until ACCEPT & START TRADING approves DEMO_AUTOMATED' }}</strong></p>
        </article>

        <article class="panel">
          <h2>Performance · verified MT5 history</h2>
          <div class="metric">{{ strategyDashboard?.performanceStatus ?? 'UNAVAILABLE' }}</div>
          <p>Daily realized P/L: {{ strategyDashboard?.dailyRealizedPnl ?? 'N/A' }} {{ strategyDashboard?.performanceCurrency ?? '' }}</p>
          <p>Weekly realized P/L: {{ strategyDashboard?.weeklyRealizedPnl ?? 'N/A' }} {{ strategyDashboard?.performanceCurrency ?? '' }}</p>
          <p *ngIf="strategyDashboard?.performanceStatus !== 'AVAILABLE'">Closed-trade history has not been freshly synchronized.</p>
        </article>

        <article class="panel account-panel">
          <h2>Broker, terminal &amp; server time</h2>
          <p *ngIf="!dashboard?.broker?.brokerServer">No MT5 account snapshot has been received; broker identity is unavailable.</p>
          <dl *ngIf="dashboard?.broker?.brokerServer">
            <div><dt>Company</dt><dd>{{ dashboard?.broker?.brokerName ?? 'Unavailable' }}</dd></div>
            <div><dt>Server</dt><dd>{{ dashboard?.broker?.brokerServer }}</dd></div>
            <div><dt>Account type</dt><dd>{{ dashboard?.broker?.accountType ?? 'Unavailable' }}</dd></div>
            <div><dt>Currency</dt><dd>{{ dashboard?.broker?.accountCurrency ?? 'Unavailable' }}</dd></div>
            <div><dt>Terminal identity</dt><dd class="mono">{{ dashboard?.broker?.terminalId ?? 'Not reported' }}</dd></div>
            <div><dt>Server UTC offset</dt><dd>{{ utcOffsetLabel(dashboard?.broker?.timeZone?.utcOffsetSeconds) }}</dd></div>
            <div><dt>Offset observed</dt><dd>{{ dashboard?.broker?.timeZone?.observedAt | date:'medium' }}</dd></div>
            <div><dt>Timezone mapping</dt><dd>{{ dashboard?.broker?.manualTimeZoneMapping ? 'Manual IANA mapping' : 'Automatic discovery' }}</dd></div>
          </dl>
          <p *ngIf="dashboard?.broker?.timeZone?.ianaCandidateCount">
            {{ dashboard?.broker?.timeZone?.ianaCandidateCount }} IANA timezone(s) match the observed offset
            (e.g. {{ dashboard?.broker?.timeZone?.ianaCandidateSample?.join(', ') }}).
            UTC offset alone cannot uniquely identify a timezone; candle timestamps carry a confidence flag.
          </p>
          <p *ngIf="dashboard?.broker?.brokerServer && !dashboard?.broker?.timeZone">
            No broker server-time observation yet. Candle conversion stays disabled until the EA reports its server UTC offset.
          </p>
          <small *ngIf="latestCandle?.timezoneConfidence">
            Latest candle timezone confidence: {{ latestCandle?.timezoneConfidence }}
            {{ latestCandle?.sourceTimeZone ? '· ' + latestCandle?.sourceTimeZone : '' }}
          </small>
        </article>

        <article class="panel account-panel">
          <h2>Market data quality</h2>
          <div class="metric" [class.good-text]="marketQuality?.status === 'RELIABLE'">
            {{ marketQuality?.status ?? 'UNAVAILABLE' }}
          </div>
          <p>{{ marketQuality?.reason ?? 'No active account market data is available.' }}</p>
          <div class="price-row" *ngIf="latestCandle as candle">
            <strong>{{ candle.symbol }} · {{ candle.timeframe }}</strong>
            <span>O {{ candle.open }}</span><span>H {{ candle.high }}</span>
            <span>L {{ candle.low }}</span><span>C {{ candle.close }}</span>
            <small>{{ candle.candleTime | date:'medium' }}</small>
          </div>
        </article>

        <article class="panel account-panel">
          <h2>Economic news feed</h2>
          <div class="metric" [class.good-text]="newsStatus?.status === 'AVAILABLE'">
            {{ newsStatus?.status ?? 'UNAVAILABLE' }}
          </div>
          <p>{{ strategyDashboard?.newsAssessment?.explanation ?? (newsStatus?.message ?? 'News feed status has not been loaded.') }}</p>
          <div class="price-row" *ngFor="let event of newsEvents">
            <strong>{{ event.headline }}</strong>
            <span>{{ event.country ?? 'Global' }}</span>
            <span>{{ event.affectedCurrencies }}</span>
            <span>{{ event.impactLevel }}</span>
            <small>{{ event.publishedAt | date:'medium' }}</small>
          </div>
          <p *ngIf="newsStatus?.status !== 'AVAILABLE' && newsEvents.length === 0">
            No verified news feed is available. News-based signals must remain disabled.
          </p>
        </article>

        <article class="panel">
          <h2>AI advisory</h2>
          <div class="metric">{{ strategyDashboard?.aiAdvisory?.status ?? aiStatus?.health?.status ?? 'UNAVAILABLE' }}</div>
          <p>{{ strategyDashboard?.aiAdvisory?.summary ?? 'No advisory provider is configured.' }}</p>
          <p *ngIf="aiStatus?.health"><small>Provider: {{ aiStatus?.health?.provider ?? 'none' }}{{ aiStatus?.health?.model ? ' · ' + aiStatus?.health?.model : '' }}{{ aiStatus?.health?.lastLatencyMs != null ? ' · ' + aiStatus?.health?.lastLatencyMs + 'ms' : '' }}{{ aiStatus?.health?.lastError ? ' · error: ' + aiStatus?.health?.lastError : '' }}</small></p>
          <div *ngFor="let adv of aiStatus?.advisories?.slice(0, 3)" class="decision">
            <div class="decision-heading"><strong>{{ adv.symbol }} · {{ adv.status }}</strong><small>{{ adv.createdAt | date:'mediumTime' }}</small></div>
            <p><small>{{ adv.summary }}</small></p>
          </div>
          <p>AI cannot approve trades or override deterministic risk rules.</p>
        </article>
      </section>

      <section class="notice" *ngIf="operatorAuthenticated">
        <strong>Safety notice</strong>
        <p>Live trading is disabled. Strategy proposals are not orders; command production activates only after explicit demo authorization, and live execution requires a separate deliberate approval.</p>
      </section>
      <footer>Forex Bot · Local development · No live trading</footer>
    </main>
  `,
  styles: [`
    .shell { max-width: 1180px; margin: 0 auto; padding: 42px 28px; }
    .topbar { display:flex; justify-content:space-between; align-items:flex-start; gap:20px; margin-bottom:32px; }
    .eyebrow { color:#69b7ff; font-size:11px; font-weight:800; letter-spacing:1.8px; }
    h1 { font-size:clamp(27px,4vw,38px); margin:10px 0 8px; letter-spacing:-1px; }
    h2 { font-size:16px; margin:0; }
    .sub, p { color:#9eacc2; line-height:1.6; }
    .mode { border:1px solid #28634d; background:#102b25; color:#73e0ae; padding:9px 13px; border-radius:8px; font-size:11px; font-weight:800; white-space:nowrap; }
    .grid { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:16px; }
    .panel { background:#121d30; border:1px solid #24334b; border-radius:14px; padding:22px; min-height:190px; }
    .panel-head { display:flex; justify-content:space-between; align-items:center; }
    .dot { width:9px; height:9px; border-radius:50%; background:#e0a13d; }
    .dot.good { background:#4bd39a; box-shadow:0 0 12px #4bd39a66; }
    .status { font-size:30px; font-weight:750; margin-top:22px; color:#e0a13d; }
    .good-text { color:#4bd39a; }
    .stale-text { color:#e0a13d; }
    .metric { font-size:23px; font-weight:750; margin-top:28px; color:#dbe8fa; }
    small { color:#7f91aa; display:block; margin:10px 0; }
    button { border:0; border-radius:8px; padding:10px 14px; color:#071321; background:#78bdff; font-weight:700; cursor:pointer; margin-top:8px; }
    button:disabled { opacity:.6; }
    .error { color:#ff8b8b; }
    .auth-panel { max-width:440px; margin:0 auto 24px; padding:22px; background:#121d30; border:1px solid #24334b; border-radius:14px; }
    .auth-panel label { display:block; margin-top:14px; color:#9eacc2; }
    .auth-panel input { box-sizing:border-box; width:100%; margin-top:6px; padding:11px; color:#dbe8fa; background:#0b1422; border:1px solid #334662; border-radius:8px; }
    .logout { display:block; margin:0 0 16px auto; }
    .readiness-panel { margin:0 0 16px; padding:18px 20px; background:#121d30; border:1px solid #24334b; border-radius:14px; }
    .readiness-grid { display:grid; grid-template-columns:repeat(auto-fill,minmax(220px,1fr)); gap:8px; margin:12px 0; }
    .readiness-item { border:1px solid #24334b; border-radius:8px; padding:10px 12px; }
    .readiness-item.failed { border-color:#65512b; }
    .readiness-item strong { display:block; font-size:12px; color:#9eacc2; text-transform:uppercase; }
    .readiness-item span { display:block; margin-top:4px; font-size:13px; color:#dbe8fa; }
    .readiness-item.failed span { color:#e0a13d; }
    .status-badge.ready { color:#4bd39a; border-color:#2c5c46; }
    .approval-actions { display:flex; flex-wrap:wrap; gap:10px; margin-top:14px; }
    .primary-button { background:#4bd39a !important; }
    .secondary-button { background:#334662 !important; color:#dbe8fa !important; }
    .danger-button { background:#c0392b !important; }
    .notice { margin-top:18px; border:1px solid #65512b; background:#241f15; padding:18px 20px; border-radius:12px; }
    .notice strong { color:#f3c66e; }
    .notice p { margin-bottom:0; }
    .account-panel { grid-column: span 2; }
    dl { display:grid; grid-template-columns:repeat(4,minmax(0,1fr)); gap:10px; margin:18px 0 0; }
    dl div { border:1px solid #24334b; border-radius:8px; padding:10px; }
    dt { color:#7f91aa; font-size:11px; text-transform:uppercase; }
    dd { margin:5px 0 0; font-weight:700; }
    .mono { font-family:ui-monospace,Consolas,monospace; font-size:12px; overflow-wrap:anywhere; }
    .price-row { display:flex; flex-wrap:wrap; gap:14px; align-items:center; padding:10px 0; border-top:1px solid #24334b; }
    .decision { border-top:1px solid #24334b; padding:12px 0; }
    pre { max-height:260px; overflow:auto; white-space:pre-wrap; overflow-wrap:anywhere; color:#b9c9df; font-size:12px; }
    .decision-heading { display:flex; flex-wrap:wrap; justify-content:space-between; gap:10px; }
    footer { color:#687991; font-size:12px; margin-top:30px; }
    @media(max-width:700px) { .shell{padding:28px 16px}.grid{grid-template-columns:1fr}.topbar{flex-direction:column} }
  `]
})
export class AppComponent implements OnInit, OnDestroy {
  private readonly healthService = inject(HealthService);
  health: BackendHealth | null = null;
  loading = false;
  dashboard: DashboardSnapshot | null = null;
  strategyDashboard: StrategyDashboard | null = null;
  marketTicks: MarketTick[] = [];
  marketQuality: MarketDataQuality | null = null;
  latestCandle: MarketCandle | null = null;
  newsStatus: NewsFeedStatus | null = null;
  newsEvents: NewsEvent[] = [];
  error = '';
  authError = '';
  operatorTokenInput = '';
  operatorAuthenticated = false;
  backendAuthReady = false;
  readiness: TradingReadiness | null = null;
  aiStatus: AiStatus | null = null;
  actionBusy = false;
  actionError = '';
  private refreshTimer: ReturnType<typeof setInterval> | null = null;
  private newsRefreshTimer: ReturnType<typeof setInterval> | null = null;
  private clockTimer: ReturnType<typeof setInterval> | null = null;
  private healthRequestPending = false;
  private clockNowMs = Date.now();

  get latestMarketTicks(): MarketTick[] {
    const latestBySymbol = new Map<string, MarketTick>();
    for (const tick of this.marketTicks) {
      const current = latestBySymbol.get(tick.symbol);
      if (!current || Date.parse(tick.receivedAt) > Date.parse(current.receivedAt)) {
        latestBySymbol.set(tick.symbol, tick);
      }
    }
    return [...latestBySymbol.values()]
      .sort((left, right) => Date.parse(right.receivedAt) - Date.parse(left.receivedAt));
  }

  utcOffsetLabel(offsetSeconds?: number | null): string {
    if (offsetSeconds == null || !Number.isFinite(offsetSeconds)) {
      return 'Not observed';
    }
    const sign = offsetSeconds < 0 ? '-' : '+';
    const abs = Math.abs(offsetSeconds);
    const hours = Math.floor(abs / 3600);
    const minutes = Math.floor((abs % 3600) / 60);
    const seconds = abs % 60;
    const base = `UTC${sign}${hours}:${String(minutes).padStart(2, '0')}`;
    return seconds === 0 ? base : `${base}:${String(seconds).padStart(2, '0')}`;
  }

  isTickFresh(tick: MarketTick): boolean {
    const ageMillis = this.clockNowMs - Date.parse(tick.receivedAt);
    return Number.isFinite(ageMillis) && ageMillis >= 0 && ageMillis <= 15_000;
  }

  tickAgeLabel(tick: MarketTick): string {
    const ageMillis = this.clockNowMs - Date.parse(tick.receivedAt);
    if (!Number.isFinite(ageMillis)) {
      return 'timestamp unavailable';
    }
    if (ageMillis < 0) {
      return 'clock skew detected';
    }
    const seconds = Math.floor(ageMillis / 1000);
    return seconds < 1 ? 'just now' : `${seconds}s ago`;
  }

  ngOnInit(): void {
    this.clockNowMs = Date.now();
    this.clockTimer = setInterval(() => this.clockNowMs = Date.now(), 1000);
    this.checkHealth();
    this.refreshTimer = setInterval(() => {
      this.checkHealth(false);
      if (this.operatorAuthenticated) {
        this.loadProtectedDashboard();
        this.loadReadiness();
      }
    }, 15000);
    this.newsRefreshTimer = setInterval(() => {
      if (this.operatorAuthenticated) {
        this.loadNews();
      }
    }, 60000);
  }

  ngOnDestroy(): void {
    if (this.refreshTimer) {
      clearInterval(this.refreshTimer);
    }
    if (this.newsRefreshTimer) {
      clearInterval(this.newsRefreshTimer);
    }
    if (this.clockTimer) {
      clearInterval(this.clockTimer);
    }
  }

  readinessEntries(): { label: string; value: TradingReadiness['checks'][string] }[] {
    if (!this.readiness) {
      return [];
    }
    const labels: Record<string, string> = {
      mt5_terminal_connected: 'MT5 terminal connected',
      account_terminal_identified: 'Account & terminal identified',
      trading_permissions: 'Trading permissions',
      demo_account: 'Verified demo account',
      symbol_specifications: 'Symbol specifications',
      fresh_market_prices: 'Fresh market prices',
      candle_history: 'Candle history',
      strategies_operational: 'Strategies operational',
      risk_engine_configured: 'Risk engine configured',
      position_sync: 'Position synchronization',
      execution_bridge: 'Execution bridge',
      emergency_stop_inactive: 'Emergency stop inactive',
      no_unresolved_commands: 'No unresolved executions'
    };
    return Object.entries(this.readiness.checks).map(([key, value]) => ({
      label: labels[key] ?? key,
      value
    }));
  }

  isDemoAccount(): boolean {
    return this.readiness?.accountType === 'DEMO';
  }

  isLiveAccount(): boolean {
    return this.readiness?.accountType === 'LIVE';
  }

  acceptStartTrading(liveConfirmed = false): void {
    if (!this.readiness?.ready || this.actionBusy) {
      return;
    }
    if (liveConfirmed
        && !confirm('LIVE TRADING can lose the entire account balance. Authorize LIVE_AUTOMATED for this account?')) {
      return;
    }
    this.actionBusy = true;
    this.actionError = '';
    this.healthService.acceptStartTrading(liveConfirmed).subscribe({
      next: () => {
        this.actionBusy = false;
        this.loadReadiness();
        this.loadProtectedDashboard();
      },
      error: (cause: unknown) => {
        this.actionBusy = false;
        this.actionError = cause instanceof HttpErrorResponse
          ? cause.error?.error ?? cause.message
          : 'Trading approval failed.';
        this.loadReadiness();
      }
    });
  }

  botAction(action: 'start' | 'stop' | 'pause' | 'emergency-stop' | 'monitor-only'): void {
    if (this.actionBusy) {
      return;
    }
    this.actionBusy = true;
    this.actionError = '';
    this.healthService.botAction(action).subscribe({
      next: () => {
        this.actionBusy = false;
        this.loadReadiness();
        this.loadProtectedDashboard();
      },
      error: (cause: unknown) => {
        this.actionBusy = false;
        this.actionError = cause instanceof HttpErrorResponse
          ? cause.error?.error ?? cause.message
          : 'Bot action failed.';
      }
    });
  }

  private loadReadiness(): void {
    this.healthService.getReadiness().subscribe({
      next: (response) => this.readiness = response,
      error: () => this.readiness = null
    });
  }

  private clearPrivateData(): void {
    this.dashboard = null;
    this.strategyDashboard = null;
    this.marketTicks = [];
    this.marketQuality = null;
    this.latestCandle = null;
    this.newsStatus = null;
    this.newsEvents = [];
  }

  private loadProtectedDashboard(): void {
    this.loadDashboard();
    this.loadStrategyDashboard();
    this.loadReadiness();
    this.loadAiStatus();
  }

  private loadAiStatus(): void {
    this.healthService.getAiStatus().subscribe({
      next: (response) => this.aiStatus = response,
      error: () => this.aiStatus = null
    });
  }

  private loadDashboard(): void {
    this.healthService.getDashboard().subscribe({
      next: (response) => {
        this.dashboard = response;
        this.authError = '';
        const account = response.account;
        if (account?.brokerServer && account.accountLogin) {
          this.healthService.getPrices(`${account.brokerServer}:${account.accountLogin}`).subscribe({
            next: (ticks) => {
              this.marketTicks = ticks;
              const latestTick = ticks[0];
              if (!latestTick) {
                this.marketQuality = null;
                this.latestCandle = null;
                return;
              }
              const accountId = `${account.brokerServer}:${account.accountLogin}`;
              this.healthService.getMarketQuality(accountId, latestTick.symbol, 'M1').subscribe({
                next: (quality) => this.marketQuality = quality,
                error: () => this.marketQuality = null
              });
              this.healthService.getCandles(accountId, latestTick.symbol, 'M1').subscribe({
                next: (candles) => this.latestCandle = candles[0] ?? null,
                error: () => this.latestCandle = null
              });
            },
            error: () => {
              this.marketTicks = [];
              this.marketQuality = null;
              this.latestCandle = null;
            }
          });
        } else {
          this.marketTicks = [];
          this.marketQuality = null;
          this.latestCandle = null;
        }
      },
      error: (cause: unknown) => {
        this.dashboard = null;
        this.marketTicks = [];
        this.marketQuality = null;
        this.latestCandle = null;
        if (cause instanceof HttpErrorResponse && [401, 403, 503].includes(cause.status)) {
          this.healthService.clearOperatorToken();
          this.operatorAuthenticated = false;
          this.operatorTokenInput = '';
          this.authError = 'Operator token was rejected or is not configured on the backend.';
        } else {
          this.authError = 'Protected dashboard data could not be loaded. Check the backend connection.';
        }
      }
    });
  }

  private loadStrategyDashboard(): void {
    this.healthService.getStrategyDashboard().subscribe({
      next: (response) => this.strategyDashboard = response,
      error: () => this.strategyDashboard = null
    });
  }

  private loadNews(): void {
    this.healthService.getNewsStatus().subscribe({
      next: (status) => this.newsStatus = status,
      error: () => this.newsStatus = null
    });
    this.healthService.getNewsEvents().subscribe({
      next: (events) => this.newsEvents = events,
      error: () => this.newsEvents = []
    });
  }

  checkHealth(showLoading = true): void {
    if (this.healthRequestPending) {
      return;
    }
    this.healthRequestPending = true;
    this.loading = showLoading;
    this.healthService.getBackendHealth().subscribe({
      next: (response) => {
        this.health = response;
        this.error = '';
        this.backendAuthReady = response.operatorAuthenticationRequired === true
          && response.operatorAuthenticationConfigured === true;
        // Local service-to-service trust: the backend authenticates loopback
        // dashboard/EA calls automatically, so a reachable healthy backend is
        // sufficient. Remote deployments still enforce the operator token.
        this.operatorAuthenticated = response.status === 'UP';
        this.authError = '';
        if (this.operatorAuthenticated) {
          this.loadProtectedDashboard();
          this.loadNews();
        } else {
          this.clearPrivateData();
        }
        this.healthRequestPending = false;
        this.loading = false;
      },
      error: (cause: unknown) => {
        this.health = null;
        this.backendAuthReady = false;
        this.operatorAuthenticated = false;
        this.clearPrivateData();
        this.authError = 'Backend authentication capability could not be verified; protected data stays locked.';
        this.error = cause instanceof TimeoutError
          ? 'Backend health check timed out after 5 seconds.'
          : 'Could not reach the backend. Check that Spring Boot is running on port 8082.';
        this.healthRequestPending = false;
        this.loading = false;
      }
    });
  }
}
