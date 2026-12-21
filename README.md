# Forex Trading Bot — Full-Stack Foundation

This repository is a local development foundation for the project:
- `backend/`: Java 21 + Spring Boot REST API
- `frontend/`: Angular dashboard shell
- `database/`: PostgreSQL schema managed by Flyway
- `mt5/`: MQL5 Expert Advisor bridge for MT5 Desktop
- `docker-compose.yml`: local PostgreSQL service

## Important scope and safety
This is a development foundation, **not a finished or profitable trading bot**. The Java backend is the only source of strategy and risk decisions. It analyzes closed MT5 candles, evaluates five strategies, persists proposals, and applies deterministic account/instrument risk checks. Strategy scans run in `MONITOR_ONLY` by default; command production and LIVE authorization are disabled unless explicitly enabled, and unavailable news data blocks new entries by default. Neither DEMO nor LIVE execution has been verified with a broker order.

Do not use this starter for real-money trading. The guarded LIVE authorization path is not a complete or verified LIVE trading system; the internal strategy workflow creates entry commands only and does not yet generate automatic trailing-stop, partial-close, or time-based exit commands. No broker order has been submitted or reconciled. News ingestion reuses the existing push API, and `NewsProviderPoller` can poll a configured external calendar (`NEWS_PROVIDER_URL`, optional `NEWS_PROVIDER_TOKEN`, `NEWS_PROVIDER_POLL_MS`) into the same store; with no provider configured the feed honestly reports UNAVAILABLE/CONFIGURED_NOT_VERIFIED/PROVIDER_ERROR and new entries stay blocked. The AI advisory is intentionally unavailable until a provider is configured, and cannot authorize trades.

## Requirements
- JDK 21
- Maven 3.9+
- Node.js 20.19+ or 22.12+ and npm
- Angular CLI 20
- Docker Desktop (for PostgreSQL)
- MetaTrader 5 Desktop + MetaEditor

## 1. Start PostgreSQL
Create a local `.env` from `.env.example` and set `POSTGRES_PASSWORD` to the password already used by the existing database. Keep that value local; do not commit it. The Compose service keeps the existing `forexbot_postgres_data` volume and host port `55432`.

```powershell
Copy-Item .env.example .env
docker compose up -d postgres
```

Database defaults for local development:
- database: `forexbot`
- username: `forexbot`
- host port: `55432` (container port `5432`)

For a new installation, set a unique strong password before starting PostgreSQL. Do not remove or recreate the existing volume to change credentials.

## 2. Start backend
```bash
cd backend
mvn spring-boot:run
```

The backend reads the local `.env` file and binds to loopback by default. Set `FOREXBOT_BIND_ADDRESS=0.0.0.0` only for an intentional container/network deployment with appropriate authentication and firewall rules.

Health endpoint:
`http://localhost:8082/api/v1/mt5/health`

Actuator endpoint:
`http://localhost:8082/actuator/health`

Flyway applies the initial schema on startup.

## 3. Start frontend
```bash
cd frontend
npm install
npm start
```

Open `http://localhost:4200`. The Angular dev server proxies `/api` to the backend on port 8082.

## 4. Configure MT5 demo terminal
1. Open MT5 Desktop and sign in to a demo account.
2. In MT5, open Tools > Options > Expert Advisors.
3. Enable "Allow WebRequest for listed URL".
4. Add `http://127.0.0.1:8082`.
5. For a local deployment, keep the backend on the same computer as MT5 and use the default `http://127.0.0.1:8082` URL. The current EA generates and persists its terminal identity automatically; there are no `TerminalIdentity` or `BridgeToken` inputs to configure. The backend trusts loopback requests by default. Remote deployments must configure bridge authentication and local-trust settings securely before connecting MT5; do not expose an unauthenticated backend.
6. `BrokerTimeZoneId` is now optional. The EA always reports the observed broker-server UTC offset (`TimeTradeServer() - TimeGMT()`) and server-local time with every account heartbeat, candle batch, and closed-trade sync. The backend persists each observation in `broker_time_zone_observations`, reports the offset and matching IANA candidates on `/api/v1/dashboard`, and resolves candle timestamps automatically: an explicit `MT5_BROKER_TIME_ZONES` mapping still wins (HIGH confidence), then a supplied IANA zone cross-checked against the observed offset (MEDIUM), then IANA inference when all offset-matching zones agree (MEDIUM), and finally the raw observed offset marked LOW confidence because a single offset cannot reconstruct historical DST transitions. Each candle stores `timezone_confidence`; ambiguous or unavailable timezone data fails closed instead of guessing. `MT5_BROKER_TIME_ZONES` remains available as an override for brokers whose offset is ambiguous.
7. Open the workspace copy `mt5/ForexBotBridge.mq5` in MetaEditor and compile with F7, then attach the freshly compiled EA. Recompile after updating the source; an older `.ex5` can keep running outdated behavior.
8. Attach the EA to a demo chart. Execution remains disabled until an operator explicitly authorizes the freshly reported, verified DEMO account and starts demo mode.

The EA reports account state, ticks, symbol specifications and closed M1/M5/M15/M30/H1/H4/D1 candles for EURUSD, GBPUSD, USDJPY, USDCHF, AUDUSD, USDCAD, NZDUSD, EURJPY, GBPJPY and EURGBP. Broker-specific prefixes and suffixes are resolved only when the canonical mapping is unambiguous. It polls for execution commands only for a connected, trading-enabled account and executes only after the backend confirms the account's explicit authorization. Never enable live execution.

Market-data identity is `accountId = brokerServer + ":" + decimal accountLogin`, plus an exact `brokerServer` match and an account profile that is both connected and active. The terminal ID is retained for execution scoping but is not part of the current symbol/tick ingestion contract. Account heartbeats explicitly reactivate the profile after deactivating prior profiles; market-data identity failures are logged with masked account IDs and are rate-limited. Symbol-specification snapshots do not synthesize ticks; tick `sourceTime` comes only from the dedicated MT5 tick report.

## Execution API contracts

Bridge endpoints use `X-MT5-Bridge-Token`; configure it through `MT5_BRIDGE_TOKEN` (Spring property `forexbot.execution.bridge-token`). Operator controls use `X-Execution-Operator-Token`; configure it through `EXECUTION_OPERATOR_TOKEN` (`forexbot.execution.operator-token`). Unconfigured tokens fail closed.

| Method and path | Purpose |
| --- | --- |
| `GET /api/v1/mt5/execution/state?accountId=…&brokerServer=…&terminalId=…` | Returns mode, status, verified DEMO/LIVE flags, LIVE authorization, entry/management permissions and emergency-stop state; all three identity fields are checked. |
| `GET /api/v1/mt5/execution/commands/next?accountId=…&brokerServer=…&terminalId=…` | Claims one unexpired command for the exact account/server/terminal; returns `204` when none is available. Expired pending commands for that identity become `EXPIRED`; claimed commands are never requeued automatically. |
| `GET /api/v1/mt5/execution/commands/{commandId}/reconciliation?accountId=…&brokerServer=…&terminalId=…` | Retrieves `commandId`, `commandStatus`, command details, `reportedResultStatus`, and broker report for an identity-matched command. Stale `DISPATCHED`, `ACCEPTED`, or `PLACED` outcomes transition to `UNKNOWN`; they are not reissued. |
| `POST /api/v1/mt5/execution/commands/{commandId}/result` | Accepts `ACCEPTED`, `PLACED`, `FILLED`, `PARTIALLY_FILLED`, `REJECTED`, or `UNKNOWN`, including submitted volume, broker retcode/order/deal/position IDs and fill volume/price. Identical reports are idempotent; only forward reconciliation transitions are accepted. |
| `POST /api/v1/mt5/execution/positions/snapshot` | Reconciles the connected, verified terminal's complete open-position snapshot; omitted positions are marked inactive. |
| `GET /api/v1/mt5/execution/positions?accountId=…&brokerServer=…&terminalId=…` | Returns active position snapshots for the exact fresh, verified terminal. |
| `POST /api/v1/bot/demo-authorize?accountId=…` | Operator-token protected; authorizes only the active, fresh, connected MT5 `DEMO` account. |
| `POST /api/v1/bot/live-authorize` | Requires `FOREXBOT_LIVE_TRADING_ENABLED=true`, operator token, exact active fresh MT5 `LIVE` account/server terminal identity, and the exact risk acknowledgement below. Authorization is volatile, audited, account/terminal-bound, and leaves the bot stopped. |
| `POST /api/v1/bot/live-revoke` | Operator-token protected; returns to `MONITOR_ONLY` and records an audit event. |
| `POST /api/v1/bot/start`, `/pause`, `/stop`, `/emergency-stop`, `/monitor-only` | Operator-token protected control actions. Starting requires a fresh verified account and explicit mode authorization. |
| `POST /api/v1/bot/emergency-stop/reset` | Requires a fresh verified active DEMO or LIVE account; clears the latch but returns to `MONITOR_ONLY`/`STOPPED` and does not authorize or start trading. |

Execution claims, expirations, results and uncertain outcomes are recorded in the additive `mt5_execution_audit_events` table. MT5 result retries and send intents are journaled under the terminal's MQL5 Files directory; uncertain commands are never resent automatically. Entry/close uncertainty is reconciled from broker history using the command comment tag. If broker history does not preserve that tag, manual reconciliation is required.

Existing reporting contracts reused by the EA are `POST /api/v1/mt5/account`, `POST /api/v1/market/tick`, `POST /api/v1/market/symbol`, `POST /api/v1/market/candle`, `POST /api/v1/market/candles/batch`, and `GET /api/v1/mt5/health`. Live tick times are converted with the current broker offset; candles send broker-local time separately from their configured IANA zone, and the backend stores resolved UTC, source local time/zone, and receipt time independently. Legacy candle requests with UTC epoch seconds remain accepted. EA candle markers are persisted per account, terminal, symbol, and timeframe; history is sent in batches of up to 200 bars, and the marker advances only after HTTP 200.

The batch candle request is `{accountId, brokerServer, candles:[{symbol, canonicalSymbol, timeframe, sourceTimeLocal, sourceTimeZone, open, high, low, close, tickVolume, realVolume}]}` and returns `acceptedCandles`. The bridge token is required. The backend checks that broker symbols resolve unambiguously to one of the ten supported canonical pairs and stores candles under that canonical symbol, so broker suffixes/prefixes cannot disconnect candle history from strategy queries. Each transaction validates account identity, candle closure and timestamps, and rejects duplicate symbol/timeframe timestamps before persistence. `GET /api/v1/market/quality` reports `RELIABLE`, `DEGRADED`, or `UNRELIABLE`; the strategy pipeline additionally requires sufficient fresh history on every configured timeframe.

Command responses use `OPEN_MARKET`, `MODIFY_STOPS`, or `CLOSE_POSITION` and include the exact account/server/terminal, `DEMO_AUTOMATED` or `LIVE_AUTOMATED` mode, symbol, direction, volume, protection prices, expiry, and (for management) both the position ticket and stable position identifier. Result requests include the same identity, status, broker IDs, `submittedVolume`, `executedVolume`, `executedPrice`, retcode, and broker comment.

There is deliberately no public command-creation endpoint. Approved commands are created only by the internal strategy/risk orchestration workflow; the EA never generates signals or makes risk decisions. This workflow has not been tested by sending an order on a verified MT5 demo account.

## Strategy, risk, and dashboard APIs

| Method and path | Purpose |
| --- | --- |
| `GET /api/v1/strategy/dashboard` | Returns persisted strategy decisions, account/terminal-scoped open positions, news and advisory status, realized P/L when closed-trade history is fresh, and risk policy/status. |
| `POST /api/v1/strategy/scan` | Operator-token protected manual scan of the active account. Scans are also scheduled when `FOREXBOT_STRATEGY_ENABLED=true`. |
| `POST /api/v1/mt5/execution/closed-trades` | Bridge-token protected, demo-identity-checked closed-deal history sync used for loss-streak controls and verified realized P/L. |

Analysis uses closed M1/M5/M15/M30/H1/H4/D1 candles and computes EMA 9/20/21/50/100/200, RSI 14, ATR 14, MACD, ADX, Bollinger bands, Stochastic 14/3, tick-volume ratio, momentum, recent support/resistance, highs/lows, trend, volatility, and spread. Longer EMAs and volume ratios are unavailable rather than fabricated when their input history is insufficient. Insufficient, stale, future, or incomplete history is rejected. Trend-following, momentum scalping, pullback scalping, range mean-reversion, and breakout strategies produce proposals only; conflicting signals do not create a command.

DEMO risk defaults are 0.25% equity maximum per trade, a minimum 1:1.5 reward-to-risk ratio, 1% daily loss, 5% weekly loss, 10% drawdown, 2 open/pending positions, and 2% aggregate open risk. The separate conservative LIVE profile defaults to 0.10% per trade, 1:1.5 reward-to-risk, 0.5% daily loss, 1% weekly loss, 5% drawdown, 1 open/pending position, and 0.10% aggregate open risk. Both modes default to a configurable USD risk range of $0.50-$2.00 (`FOREXBOT_MIN_RISK_USD` / `FOREXBOT_MAX_RISK_USD`, and separate `FOREXBOT_LIVE_MIN_RISK_USD` / `FOREXBOT_LIVE_MAX_RISK_USD`). Ordinary setups select the range minimum. Risk can rise only for signal strength of at least 0.90 with at least 20 independently linked closed MT5 positions for that strategy, positive net results, profit factor of at least 1.20, and no active loss streak. Higher selection is equity-based and remains capped by the existing percentage, daily/weekly loss, drawdown, aggregate-risk, exposure, margin, and broker-volume limits; a cap below the configured minimum is reported and the trade is rejected.

The EA reports MT5 tick value (in account currency), tick size, and broker volume bounds/step. Dollar budgets are converted using a fresh USD/account-currency quote, lot size is rounded down using the actual reported tick value and stop distance, and a broker minimum lot that exceeds permitted risk is rejected. The dashboard displays selected, permitted, and actual USD risk, risk as a percentage of equity, gross target profit, and remaining daily/weekly loss allowance. The minimum reward-to-risk is independently configurable for DEMO and LIVE and defaults to 1:1.5 in both profiles. Missing/stale account, instrument, conversion, position, or closed-trade history fails closed. Configure controls with the `FOREXBOT_*` variables in `backend/src/main/resources/application.yml`.

Flyway V19 additively stores the selected, permitted, and actual USD risk details for each strategy decision. Existing applied migrations are unchanged. The schema migration runs on backend startup; preserve the existing PostgreSQL volume and verify migration status before deployment.

Command production remains disabled by default (`FOREXBOT_COMMAND_PRODUCTION_ENABLED=false`); LIVE authorization is separately disabled by default (`FOREXBOT_LIVE_TRADING_ENABLED=false`). To authorize LIVE, first deliberately enable the environment flag, then submit an operator-token-protected JSON request to `/api/v1/bot/live-authorize`:

```json
{
  "accountId": "the-active-account-id",
  "brokerServer": "the-active-broker-server",
  "terminalId": "the-active-terminal-id",
  "riskAcknowledgement": "I ACCEPT THAT LIVE TRADING CAN LOSE THE ENTIRE ACCOUNT BALANCE"
}
```

The backend validates the active account's MT5 metadata, `LIVE` type, trade mode, trading permission, terminal identity, and heartbeat. Authorization is lost on restart, identity changes, emergency stop, or monitor-only transition; the bot remains stopped until a separate operator start request. LIVE/DEMO commands still require strategy command production to be enabled and a passing risk assessment. These gates do not make the product a complete LIVE lifecycle: backend-generated trailing-stop, partial-close, and automatic-exit commands are not implemented. The dashboard distinguishes persisted proposals and approved decisions from commands and executed positions; indicator evidence is available per strategy decision. Dashboard P/L is shown only while history and account snapshots are fresh.

## Project layout
```text
forex-trading-bot/
├── backend/
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/forexbot/
│       │   ├── ForexBotApplication.java
│       │   ├── config/CorsConfig.java
│       │   ├── controller/Mt5HealthController.java
│       │   └── dto/HealthResponse.java
│       └── resources/
│           ├── application.yml
│           └── db/migration/V1__initial_schema.sql
├── frontend/
│   ├── package.json
│   ├── angular.json
│   ├── tsconfig*.json
│   └── src/
│       ├── index.html
│       ├── main.ts
│       ├── styles.scss
│       └── app/
├── database/README.md
├── mt5/ForexBotBridge.mq5
└── docker-compose.yml
```

## Security boundary

The local development backend binds to `127.0.0.1` by default, and CORS is limited to the local Angular origins. Dashboard, market-read, strategy-read and news-read APIs require `X-Execution-Operator-Token`; the Angular page prompts for this token and holds it in tab-scoped session storage. Before sending the token, the page requires the public health endpoint to advertise operator authentication as required and configured, so an older permissive backend stays locked. MT5 ingestion uses `X-MT5-Bridge-Token`, news ingestion uses its separate token, and only the health endpoint is public. All tokens fail closed when unconfigured. These are shared-token local controls, not user accounts or full RBAC; there is no TLS, rate limiting, or token rotation. Do not expose the API to a network by changing `FOREXBOT_BIND_ADDRESS` until those controls are deployed.

## Safe verification

From `backend/`, run `mvn clean verify`; from `frontend/`, run `npm run build`. Compile `mt5/ForexBotBridge.mq5` in MetaEditor. Automated tests use simulated data and do not send broker orders. Keep the system in `MONITOR_ONLY` until the complete pipeline and a deliberately authorized demo workflow have been reviewed. Do not enable live trading.

Never allow a market-condition multiplier or AI output to override account-level risk ceilings. If calculated volume is below the broker's minimum, reject the trade rather than rounding volume upward.
