#property copyright "Forex Bot"
#property version   "1.02"
#property description "Broker-independent MT5 account, market, and execution bridge"

input string BackendBaseUrl = "http://127.0.0.1:8082";
// Authentication is automatic for local deployments: the backend trusts
// loopback service-to-service calls, so no token input is required. BridgeToken
// remains as an internal constant for future remote deployments.
string BridgeToken = "";
// Terminal identity is generated once and persisted automatically; the
// TerminalIdentity variable stays empty so ResolveTerminalIdentity() always
// uses the stored/generated identity.
string TerminalIdentity = "";
string ActiveTerminalIdentity = "";
// Broker timezone is discovered automatically from server/GMT observations;
// "AUTO" tells the backend to use observation-based resolution.
string BrokerTimeZoneId = "AUTO";
input string MonitoredSymbols = "EURUSD,GBPUSD,USDJPY,USDCHF,AUDUSD,USDCAD,NZDUSD,EURJPY,GBPJPY,EURGBP";
input int PollIntervalSeconds = 5;
input int MinimumTickReportIntervalMs = 1000;

const int SYMBOL_REPORT_INTERVAL_MS = 60000;
const int CANDLE_HISTORY_BATCH_LIMIT = 200;
ulong LastTickReportMs = 0;
ulong NextTickAttemptMs = 0;
int TickRetryDelayMs = 1000;
ulong NextSymbolReportMs = 0;
int SymbolRetryDelayMs = 1000;
ulong LastReconcileAttemptMs = 0;
ulong LastClosedTradeSyncMs = 0;
ulong LastSyncedClosedDealTicket = 0;
ulong NextResultRetryMs = 0;
int ResultRetryDelayMs = 5000;
int NextCandleSymbolIndex = 0;
bool BackendEmergencyStopped = false;
double LastSubmittedVolume = 0;
double LastReportedBid = 0;
double LastReportedAsk = 0;
bool MissingBridgeTokenLogged = false;
bool MissingBrokerTimeZoneLogged = false;
bool MissingCandleHistoryMarkerLogged = false;

bool BridgeTokenConfigured()
{
   if(BridgeToken != "")
      return true;
   if(!MissingBridgeTokenLogged)
   {
      Print("MT5 bridge reporting and execution disabled: BridgeToken is not configured.");
      MissingBridgeTokenLogged = true;
   }
   return false;
}

string BridgeHeaders()
{
   return "Content-Type: application/json\r\n"
          + "X-MT5-Bridge-Token: " + BridgeToken + "\r\n";
}

int OnInit()
{
   if(PollIntervalSeconds < 1 || MinimumTickReportIntervalMs < 100)
   {
      Print("PollIntervalSeconds must be at least 1 and tick report interval at least 100 ms.");
      return INIT_PARAMETERS_INCORRECT;
   }

   EventSetTimer(PollIntervalSeconds);
   ActiveTerminalIdentity = ResolveTerminalIdentity();
   Print("ForexBotBridge started. Backend: ", BackendBaseUrl);
   Print("Terminal identity: ", ActiveTerminalIdentity);
   Print("Monitoring is automatic. Execution stays fail-closed until demo authorization.");
   CheckBackend();
   ReportAccount();
   ReportSymbol();
   return INIT_SUCCEEDED;
}

void OnDeinit(const int reason)
{
   EventKillTimer();
   Print("ForexBotBridge stopped. Reason: ", reason);
}

void OnTick()
{
   ReportMarketTicks();
}

void ReportMarketTicks()
{
   ulong now_ms = GetTickCount64();
   if(now_ms < NextTickAttemptMs
      || (LastTickReportMs > 0
          && now_ms - LastTickReportMs < (ulong)MinimumTickReportIntervalMs))
      return;

   string canonical_list[];
   int symbol_count = StringSplit(MonitoredSymbols, ',', canonical_list);
   if(symbol_count <= 0)
      symbol_count = 1;
   for(int i=0; i<symbol_count; i++)
   {
      string canonical = symbol_count == 1 ? MonitoredSymbols : canonical_list[i];
      StringTrimLeft(canonical);
      StringTrimRight(canonical);
      StringToUpper(canonical);
      string broker_symbol;
      string error;
      if(!ResolveBrokerSymbol(canonical, broker_symbol, error))
         continue;
      MqlTick tick;
      if(!SymbolInfoTick(broker_symbol, tick) || tick.bid <= 0 || tick.ask < tick.bid)
         continue;
      long server_offset_millis =
         (long)(TimeTradeServer() - TimeGMT()) * 1000;
      if(ReportMarketTick(broker_symbol, tick.bid, tick.ask,
                          tick.time_msc - server_offset_millis))
      {
         LastTickReportMs = now_ms;
         NextTickAttemptMs = now_ms + (ulong)MinimumTickReportIntervalMs;
         TickRetryDelayMs = 1000;
         LastReportedBid = tick.bid;
         LastReportedAsk = tick.ask;
      }
      else
      {
         NextTickAttemptMs = now_ms + (ulong)TickRetryDelayMs;
         TickRetryDelayMs = (int)MathMin(TickRetryDelayMs * 2, 30000);
      }
   }
}

bool ReportMarketTick(string report_symbol, double bid, double ask, long source_time_epoch_millis)
{
   long login = AccountInfoInteger(ACCOUNT_LOGIN);
   if(login <= 0)
      return false;

   string symbol = report_symbol;
   string canonical_symbol = CanonicalSymbol(symbol);
   int symbol_digits = (int)SymbolInfoInteger(symbol, SYMBOL_DIGITS);
   if(symbol_digits <= 0 || symbol_digits > 10)
      return false;
   string account_id =
      AccountInfoString(ACCOUNT_SERVER) + ":" + IntegerToString(login);
   string json =
      "{"
      "\"accountId\":\"" + JsonEscape(account_id) + "\","
      "\"brokerServer\":\"" + JsonEscape(AccountInfoString(ACCOUNT_SERVER)) + "\","
      "\"symbol\":\"" + JsonEscape(symbol) + "\","
      "\"canonicalSymbol\":\"" + JsonEscape(canonical_symbol) + "\","
      "\"bid\":" + DoubleToString(bid, symbol_digits) + ","
      "\"ask\":" + DoubleToString(ask, symbol_digits) + ","
      "\"sourceTimeEpochMillis\":" + IntegerToString(source_time_epoch_millis) +
      "}";

   char post[];
   char result[];
   string result_headers;
   string headers = BridgeHeaders();
   StringToCharArray(json, post, 0, WHOLE_ARRAY, CP_UTF8);
   ArrayResize(post, ArraySize(post) - 1);
   ResetLastError();
   int http_code = WebRequest(
      "POST",
      BackendBaseUrl + "/api/v1/market/tick",
      headers,
      2000,
      post,
      result,
      result_headers
   );
   if(http_code == -1)
   {
      Print("Market tick transport failure (MT5 error ", GetLastError(), ").");
      return false;
   }
   if(http_code != 200)
   {
      Print("Market tick rejected with HTTP ", http_code, ": ", CharArrayToString(result));
      return false;
   }
   return true;
}

void OnTimer()
{
   RetryPendingExecutionResults();
   ReconcileUncertainCommands();
   CheckBackend();
   ReportAccount();
   ReportSymbol();
   ReportMarketTicks();
   ReportClosedCandles();
   PollExecutionCommands();
   ReportOpenPositions();
   ReportClosedTrades();
}

void ReportOpenPositions()
{
   if(!ReportingAccountReady())
      return;

   string positions_json = "[";
   int reported_count = 0;
   for(int i=0; i<PositionsTotal(); i++)
   {
      ulong ticket = PositionGetTicket(i);
      if(ticket == 0 || !PositionSelectByTicket(ticket))
         continue;

      string symbol = PositionGetString(POSITION_SYMBOL);
      ENUM_POSITION_TYPE position_type =
         (ENUM_POSITION_TYPE)PositionGetInteger(POSITION_TYPE);
      int digits = (int)SymbolInfoInteger(symbol, SYMBOL_DIGITS);
      if(reported_count > 0)
         positions_json += ",";
      positions_json +=
         "{"
         "\"positionTicket\":" + IntegerToString((long)PositionGetInteger(POSITION_TICKET)) + ","
         "\"positionIdentifier\":" + IntegerToString((long)PositionGetInteger(POSITION_IDENTIFIER)) + ","
         "\"symbol\":\"" + JsonEscape(symbol) + "\","
         "\"direction\":\"" + (position_type == POSITION_TYPE_BUY ? "BUY" : "SELL") + "\","
         "\"volume\":" + DoubleToString(PositionGetDouble(POSITION_VOLUME), 8) + ","
         "\"openPrice\":" + DoubleToString(PositionGetDouble(POSITION_PRICE_OPEN), digits) + ","
         "\"stopLoss\":" + DoubleToString(PositionGetDouble(POSITION_SL), digits) + ","
         "\"takeProfit\":" + DoubleToString(PositionGetDouble(POSITION_TP), digits) + ","
         "\"profit\":" + DoubleToString(PositionGetDouble(POSITION_PROFIT), 8) + ","
         "\"swap\":" + DoubleToString(PositionGetDouble(POSITION_SWAP), 8) +
         "}";
      reported_count++;
   }
   positions_json += "]";

   long login = AccountInfoInteger(ACCOUNT_LOGIN);
   if(login <= 0)
      return;
   string broker_server = AccountInfoString(ACCOUNT_SERVER);
   string account_id = broker_server + ":" + IntegerToString(login);
   string json =
      "{"
      "\"accountId\":\"" + JsonEscape(account_id) + "\","
      "\"brokerServer\":\"" + JsonEscape(broker_server) + "\","
      "\"terminalId\":\"" + JsonEscape(ActiveTerminalIdentity) + "\","
      "\"positions\":" + positions_json +
      "}";
   char post[];
   char result[];
   string result_headers;
   string headers = BridgeHeaders();
   StringToCharArray(json, post, 0, WHOLE_ARRAY, CP_UTF8);
   ArrayResize(post, ArraySize(post) - 1);
   ResetLastError();
   int http_code = WebRequest(
      "POST",
      BackendBaseUrl + "/api/v1/mt5/execution/positions/snapshot",
      headers,
      3000,
      post,
      result,
      result_headers
   );
   if(http_code != 200)
      Print("Position snapshot rejected with HTTP ", http_code,
            " (MT5 error ", GetLastError(), "): ", CharArrayToString(result));
}

void ReportClosedTrades()
{
   ulong now_ms = GetTickCount64();
   if(LastClosedTradeSyncMs > 0
      && now_ms - LastClosedTradeSyncMs < 60000)
      return;
   if(ActiveTerminalIdentity == "" || !ReportingAccountReady())
      return;

   datetime now_server = TimeTradeServer();
   if(now_server <= 0 || !HistorySelect(now_server - 365 * 86400, now_server))
   {
      Print("Closed-trade history unavailable for risk synchronization (MT5 error ",
            GetLastError(), ").");
      return;
   }

   string trades_json = "[";
   int included = 0;
   string sync_key =
      "ForexBot.ClosedDeal." + AccountInfoString(ACCOUNT_SERVER) + "."
      + IntegerToString((long)AccountInfoInteger(ACCOUNT_LOGIN)) + "."
      + ActiveTerminalIdentity;
   if(LastSyncedClosedDealTicket == 0 && GlobalVariableCheck(sync_key))
      LastSyncedClosedDealTicket = (ulong)GlobalVariableGet(sync_key);
   ulong highest_synced = LastSyncedClosedDealTicket;
   for(int i=HistoryDealsTotal()-1; i>=0 && included<100; i--)
   {
      ulong deal = HistoryDealGetTicket(i);
      if(deal == 0)
         continue;
      if(deal <= LastSyncedClosedDealTicket)
         continue;
      if(deal > highest_synced)
         highest_synced = deal;
      ENUM_DEAL_ENTRY entry =
         (ENUM_DEAL_ENTRY)HistoryDealGetInteger(deal, DEAL_ENTRY);
      if(entry != DEAL_ENTRY_OUT && entry != DEAL_ENTRY_OUT_BY)
         continue;

      long position_identifier = HistoryDealGetInteger(deal, DEAL_POSITION_ID);
      datetime close_time = (datetime)HistoryDealGetInteger(deal, DEAL_TIME);
      string symbol = HistoryDealGetString(deal, DEAL_SYMBOL);
      double realized_pnl =
         HistoryDealGetDouble(deal, DEAL_PROFIT)
         + HistoryDealGetDouble(deal, DEAL_SWAP)
         + HistoryDealGetDouble(deal, DEAL_COMMISSION)
         + HistoryDealGetDouble(deal, DEAL_FEE);
      if(deal == 0 || position_identifier <= 0 || close_time <= 0 || symbol == "")
         continue;

      string source_time_local = TimeToString(close_time, TIME_DATE|TIME_SECONDS);
      StringReplace(source_time_local, ".", "-");
      StringReplace(source_time_local, " ", "T");
      if(included > 0)
         trades_json += ",";
      trades_json +=
         "{"
         "\"dealTicket\":" + IntegerToString((long)deal) + ","
         "\"positionIdentifier\":" + IntegerToString(position_identifier) + ","
         "\"symbol\":\"" + JsonEscape(symbol) + "\","
         "\"realizedPnl\":" + DoubleToString(realized_pnl, 8) + ","
         "\"sourceTimeLocal\":\"" + JsonEscape(source_time_local) + "\","
         "\"sourceTimeZone\":\"" + JsonEscape(
            BrokerTimeZoneId == "" ? "AUTO" : BrokerTimeZoneId) + "\""
         "}";
      included++;
   }
   trades_json += "]";

   long login = AccountInfoInteger(ACCOUNT_LOGIN);
   if(login <= 0)
      return;
   string broker_server = AccountInfoString(ACCOUNT_SERVER);
   string account_id = broker_server + ":" + IntegerToString(login);
   string json =
      "{"
      "\"accountId\":\"" + JsonEscape(account_id) + "\","
      "\"brokerServer\":\"" + JsonEscape(broker_server) + "\","
      "\"terminalId\":\"" + JsonEscape(ActiveTerminalIdentity) + "\","
      "\"serverUtcOffsetSeconds\":" + IntegerToString(BrokerServerUtcOffsetSeconds()) + ","
      "\"serverTimeLocal\":\"" + JsonEscape(BrokerServerTimeLocal()) + "\","
      "\"trades\":" + trades_json +
      "}";
   char post[];
   char result[];
   string result_headers;
   string headers = BridgeHeaders();
   StringToCharArray(json, post, 0, WHOLE_ARRAY, CP_UTF8);
   ArrayResize(post, ArraySize(post) - 1);
   ResetLastError();
   int http_code = WebRequest(
      "POST",
      BackendBaseUrl + "/api/v1/mt5/execution/closed-trades",
      headers,
      5000,
      post,
      result,
      result_headers
   );
   if(http_code != 200)
   {
      Print("Closed-trade synchronization failed with HTTP ", http_code,
            " (MT5 error ", GetLastError(), "): ", CharArrayToString(result));
      return;
   }
   LastClosedTradeSyncMs = now_ms;
   if(included > 0)
   {
      LastSyncedClosedDealTicket = highest_synced;
      if(GlobalVariableSet(sync_key, (double)highest_synced) == 0)
         Print("Closed-trade sync marker could not be persisted.");
   }
   Print("Synchronized ", included, " closed MT5 deal(s) for risk controls.");
}

void ReportClosedCandles()
{
   if(!ReportingAccountReady())
      return;

   string canonical_list[];
   int symbol_count = StringSplit(MonitoredSymbols, ',', canonical_list);
   if(symbol_count <= 0)
   {
      ReportClosedCandlesForSymbol(_Symbol);
      return;
   }

   if(NextCandleSymbolIndex >= symbol_count)
      NextCandleSymbolIndex = 0;
   int index = NextCandleSymbolIndex;
   NextCandleSymbolIndex = (NextCandleSymbolIndex + 1) % symbol_count;
   string canonical = canonical_list[index];
   StringTrimLeft(canonical);
   StringTrimRight(canonical);
   StringToUpper(canonical);
   string broker_symbol;
   string error;
   if(ResolveBrokerSymbol(canonical, broker_symbol, error))
      ReportClosedCandlesForSymbol(broker_symbol);
   else
   {
      Print("Could not resolve symbol for candle reporting: ", canonical, " (", error, ").");
   }
}

void ReportClosedCandlesForSymbol(string symbol)
{
   ENUM_TIMEFRAMES timeframes[] =
      {PERIOD_M1, PERIOD_M5, PERIOD_M15, PERIOD_M30, PERIOD_H1, PERIOD_H4, PERIOD_D1};
   string timeframe_names[] = {"M1", "M5", "M15", "M30", "H1", "H4", "D1"};
   long login = AccountInfoInteger(ACCOUNT_LOGIN);
   if(login <= 0)
      return;

   string canonical_symbol = CanonicalSymbol(symbol);
   string account_id =
      AccountInfoString(ACCOUNT_SERVER) + ":" + IntegerToString(login);
   string reported_zone = BrokerTimeZoneId == "" ? "AUTO" : BrokerTimeZoneId;
   long server_offset_seconds = BrokerServerUtcOffsetSeconds();
   int symbol_digits = (int)SymbolInfoInteger(symbol, SYMBOL_DIGITS);
   for(int i=0; i<ArraySize(timeframes); i++)
   {
      datetime latest_closed_time = iTime(symbol, timeframes[i], 1);
      if(latest_closed_time <= 0)
         continue;
      string state_key = CandleStateKey(symbol, timeframe_names[i]);
      datetime last_reported_time = 0;
      if(GlobalVariableCheck(state_key))
         last_reported_time = (datetime)GlobalVariableGet(state_key);

      int start_position = 1;
      int batch_count = CANDLE_HISTORY_BATCH_LIMIT;
      if(last_reported_time > 0)
      {
         int marker_position = iBarShift(
            symbol, timeframes[i], last_reported_time, true);
         if(marker_position < 0)
         {
            if(!MissingCandleHistoryMarkerLogged)
            {
               Print("Stored candle marker is absent from broker history for ",
                     symbol, " ", timeframe_names[i],
                     "; refusing to skip an unreconciled history gap.");
               MissingCandleHistoryMarkerLogged = true;
            }
            continue;
         }
         int bars_after_marker = marker_position - 1;
         if(bars_after_marker <= 0)
            continue;
         batch_count = (int)MathMin(CANDLE_HISTORY_BATCH_LIMIT, bars_after_marker);
         start_position = bars_after_marker - batch_count + 1;
      }

      MqlRates rates[];
      ArraySetAsSeries(rates, false);
      int copied = CopyRates(
         symbol, timeframes[i], start_position, batch_count, rates);
      if(copied <= 0)
         continue;

      string candles_json = "[";
      int candles_count = 0;
      datetime highest_reported_time = last_reported_time;
      for(int j=0; j<copied; j++)
      {
         if(rates[j].time <= last_reported_time
            || rates[j].time > latest_closed_time)
            continue;
         string source_time_local =
            TimeToString(rates[j].time, TIME_DATE|TIME_SECONDS);
         StringReplace(source_time_local, ".", "-");
         StringReplace(source_time_local, " ", "T");
         if(candles_count > 0)
            candles_json += ",";
         candles_json +=
            "{"
            "\"symbol\":\"" + JsonEscape(symbol) + "\","
            "\"canonicalSymbol\":\"" + JsonEscape(canonical_symbol) + "\","
            "\"timeframe\":\"" + timeframe_names[i] + "\","
            "\"sourceTimeLocal\":\"" + JsonEscape(source_time_local) + "\","
            "\"sourceTimeZone\":\"" + JsonEscape(reported_zone) + "\","
            "\"serverUtcOffsetSeconds\":" + IntegerToString(server_offset_seconds) + ","
            "\"open\":" + DoubleToString(rates[j].open, symbol_digits) + ","
            "\"high\":" + DoubleToString(rates[j].high, symbol_digits) + ","
            "\"low\":" + DoubleToString(rates[j].low, symbol_digits) + ","
            "\"close\":" + DoubleToString(rates[j].close, symbol_digits) + ","
            "\"tickVolume\":" + IntegerToString((long)rates[j].tick_volume) + ","
            "\"realVolume\":" + IntegerToString((long)rates[j].real_volume) +
            "}";
         candles_count++;
         highest_reported_time = rates[j].time;
      }
      if(candles_count == 0)
         continue;
      candles_json += "]";
      string json =
         "{"
         "\"accountId\":\"" + JsonEscape(account_id) + "\","
         "\"brokerServer\":\"" + JsonEscape(AccountInfoString(ACCOUNT_SERVER)) + "\","
         "\"serverUtcOffsetSeconds\":" + IntegerToString(server_offset_seconds) + ","
         "\"candles\":" + candles_json +
         "}";

      char post[];
      char result[];
      string result_headers;
      string headers = BridgeHeaders();
      StringToCharArray(json, post, 0, WHOLE_ARRAY, CP_UTF8);
      ArrayResize(post, ArraySize(post) - 1);
      ResetLastError();
      int http_code = WebRequest(
         "POST",
         BackendBaseUrl + "/api/v1/market/candles/batch",
         headers,
         5000,
         post,
         result,
         result_headers
      );
      if(http_code == -1)
      {
         Print(timeframe_names[i], " candle batch transport failure for ", symbol,
               " (MT5 error ", GetLastError(), ").");
      }
      else if(http_code != 200)
      {
         Print(timeframe_names[i], " candle rejected with HTTP ", http_code,
               ": ", CharArrayToString(result));
      }
      else
      {
         if(GlobalVariableSet(state_key, (double)highest_reported_time) == 0)
            Print("Candle was accepted but its local deduplication marker could not be persisted.");
      }
   }
}

string CandleStateKey(string symbol, string timeframe)
{
   string value = AccountInfoString(ACCOUNT_SERVER) + "|"
      + IntegerToString((long)AccountInfoInteger(ACCOUNT_LOGIN)) + "|"
      + ActiveTerminalIdentity + "|" + symbol + "|" + timeframe;
   uint hash = 2166136261;
   for(int i=0; i<StringLen(value); i++)
   {
      hash ^= (uint)StringGetCharacter(value, i);
      hash *= 16777619;
   }
   return "ForexBot.Candle." + IntegerToString((long)hash);
}

void ReportSymbol()
{
   ulong now_ms = GetTickCount64();
   if(now_ms < NextSymbolReportMs)
      return;

   bool all_reports_succeeded = true;
   int reports_attempted = 0;
   string canonical_list[];
   int symbol_count = StringSplit(MonitoredSymbols, ',', canonical_list);
   if(symbol_count <= 0)
   {
      reports_attempted = 1;
      all_reports_succeeded = ReportSymbolForSymbol(_Symbol);
   }
   else
   {
      for(int i=0; i<symbol_count; i++)
      {
         string canonical = canonical_list[i];
         StringTrimLeft(canonical);
         StringTrimRight(canonical);
         StringToUpper(canonical);
         string broker_symbol;
         string error;
         if(!ResolveBrokerSymbol(canonical, broker_symbol, error))
         {
            Print("Could not resolve symbol for reporting: ", canonical, " (", error, ").");
            all_reports_succeeded = false;
            continue;
         }
         reports_attempted++;
         if(!ReportSymbolForSymbol(broker_symbol))
         {
            all_reports_succeeded = false;
            break;
         }
      }
   }

   if(all_reports_succeeded && reports_attempted > 0)
   {
      NextSymbolReportMs = now_ms + (ulong)SYMBOL_REPORT_INTERVAL_MS;
      SymbolRetryDelayMs = 1000;
   }
   else
   {
      NextSymbolReportMs = now_ms + (ulong)SymbolRetryDelayMs;
      SymbolRetryDelayMs = (int)MathMin(SymbolRetryDelayMs * 2, 30000);
   }
}

bool ReportSymbolForSymbol(string chart_symbol)
{
   if(chart_symbol == "" || !ReportingAccountReady())
      return false;

   if(!SymbolSelect(chart_symbol, true))
   {
      Print("Could not select chart symbol: ", chart_symbol);
      return false;
   }

   long login = AccountInfoInteger(ACCOUNT_LOGIN);
   if(login <= 0)
      return false;

   string account_id =
      AccountInfoString(ACCOUNT_SERVER) + ":" + IntegerToString(login);
   double bid = SymbolInfoDouble(chart_symbol, SYMBOL_BID);
   double ask = SymbolInfoDouble(chart_symbol, SYMBOL_ASK);
   double tick_size = SymbolInfoDouble(chart_symbol, SYMBOL_TRADE_TICK_SIZE);
   double tick_value = SymbolInfoDouble(chart_symbol, SYMBOL_TRADE_TICK_VALUE);
   double contract_size = SymbolInfoDouble(chart_symbol, SYMBOL_TRADE_CONTRACT_SIZE);
   double spread = ask - bid;
   string canonical_symbol = CanonicalSymbol(chart_symbol);

   string json =
      "{"
      "\"accountId\":\"" + JsonEscape(account_id) + "\","
      "\"brokerServer\":\"" + JsonEscape(AccountInfoString(ACCOUNT_SERVER)) + "\","
      "\"symbol\":\"" + JsonEscape(chart_symbol) + "\","
      "\"canonicalSymbol\":\"" + JsonEscape(canonical_symbol) + "\","
      "\"digits\":" + IntegerToString((int)SymbolInfoInteger(chart_symbol, SYMBOL_DIGITS)) + ","
      "\"tickSize\":" + DoubleToString(tick_size, 10) + ","
      "\"tickValue\":" + DoubleToString(tick_value, 10) + ","
      "\"contractSize\":" + DoubleToString(contract_size, 10) + ","
      "\"minimumVolume\":" + DoubleToString(SymbolInfoDouble(chart_symbol, SYMBOL_VOLUME_MIN), 8) + ","
      "\"maximumVolume\":" + DoubleToString(SymbolInfoDouble(chart_symbol, SYMBOL_VOLUME_MAX), 8) + ","
      "\"volumeStep\":" + DoubleToString(SymbolInfoDouble(chart_symbol, SYMBOL_VOLUME_STEP), 8) + ","
      "\"stopLevelPoints\":" + IntegerToString((int)SymbolInfoInteger(chart_symbol, SYMBOL_TRADE_STOPS_LEVEL)) + ","
      "\"freezeLevelPoints\":" + IntegerToString((int)SymbolInfoInteger(chart_symbol, SYMBOL_TRADE_FREEZE_LEVEL)) + ","
      "\"spread\":" + DoubleToString(spread, 10) + ","
      "\"tradeAllowed\":" + (SymbolInfoInteger(chart_symbol, SYMBOL_TRADE_MODE) != SYMBOL_TRADE_MODE_DISABLED ? "true" : "false") + ","
      "\"fillingMode\":" + IntegerToString((int)SymbolInfoInteger(chart_symbol, SYMBOL_FILLING_MODE)) + ","
      "\"orderMode\":" + IntegerToString((int)SymbolInfoInteger(chart_symbol, SYMBOL_TRADE_MODE)) + ","
      "\"marginInitial\":" + DoubleToString(SymbolInfoDouble(chart_symbol, SYMBOL_MARGIN_INITIAL), 10) + ","
      "\"marginMaintenance\":" + DoubleToString(SymbolInfoDouble(chart_symbol, SYMBOL_MARGIN_MAINTENANCE), 10) + ","
      "\"bid\":" + DoubleToString(bid, 10) + ","
      "\"ask\":" + DoubleToString(ask, 10) + ","
      "\"capturedAt\":\"" + UtcTimestamp(TimeGMT()) + "\""
      "}";

   char post[];
   char result[];
   string result_headers;
   string headers = BridgeHeaders();
   StringToCharArray(json, post, 0, WHOLE_ARRAY, CP_UTF8);
   ArrayResize(post, ArraySize(post) - 1);
   ResetLastError();
   int http_code = WebRequest(
      "POST",
      BackendBaseUrl + "/api/v1/market/symbol",
      headers,
      3000,
      post,
      result,
      result_headers
   );
   if(http_code == -1)
   {
      Print("Symbol report transport failure for ", chart_symbol,
            " (MT5 error ", GetLastError(), ").");
      return false;
   }
   if(http_code != 200)
   {
      Print("Symbol report rejected with HTTP ", http_code, ": ", CharArrayToString(result));
      return false;
   }
   return true;
}

string TerminalIdentityFileName()
{
   return "ForexBotBridge_TerminalId.txt";
}

string GenerateTerminalIdentity()
{
   // 128-bit random-looking identifier; collisions across terminals are
   // practically impossible and the value is persisted, never regenerated.
   string hex = "0123456789abcdef";
   string id = "";
   ulong seed = (ulong)TimeGMT() * 1000003 + (ulong)GetTickCount64();
   for(int i=0; i<32; i++)
   {
      seed = seed * 6364136223846793005 + 1442695040888963407;
      id += StringSubstr(hex, (int)((seed >> 33) & 15), 1);
   }
   return id;
}

// Returns a stable per-terminal identity. An explicit TerminalIdentity input
// always wins; otherwise the identity is generated once and persisted in the
// terminal's own MQL5 Files directory together with the account binding, so it
// survives EA restarts and terminal reboots without ever changing per tick.
string ResolveTerminalIdentity()
{
   if(TerminalIdentity != "")
      return TerminalIdentity;

   string file_name = TerminalIdentityFileName();
   string stored_id = "";
   string stored_binding = "";
   int handle = FileOpen(file_name, FILE_READ|FILE_TXT|FILE_ANSI, '\t', CP_UTF8);
   if(handle != INVALID_HANDLE)
   {
      while(!FileIsEnding(handle))
      {
         string line = FileReadString(handle);
         while(StringLen(line) > 0)
         {
            ushort last = StringGetCharacter(line, StringLen(line) - 1);
            if(last == '\r' || last == '\n')
               line = StringSubstr(line, 0, StringLen(line) - 1);
            else
               break;
         }
         if(StringFind(line, "id=") == 0)
            stored_id = StringSubstr(line, 3);
         else if(StringFind(line, "bind=") == 0)
            stored_binding = StringSubstr(line, 5);
      }
      FileClose(handle);
   }

   string binding = AccountInfoString(ACCOUNT_SERVER) + ":"
                    + IntegerToString((long)AccountInfoInteger(ACCOUNT_LOGIN))
                    + ":" + AccountInfoString(ACCOUNT_COMPANY);
   if(stored_id == "")
      stored_id = GenerateTerminalIdentity();

   // Persist (or refresh) the identity plus the account/server binding. The id
   // itself never changes for this terminal installation; only the binding is
   // updated when the operator switches accounts or servers.
   handle = FileOpen(file_name, FILE_WRITE|FILE_TXT|FILE_ANSI, '\t', CP_UTF8);
   if(handle == INVALID_HANDLE)
   {
      Print("Terminal identity could not be persisted (MT5 error ",
            GetLastError(), "); execution stays disabled this session.");
      return "";
   }
   FileWriteString(handle, "id=" + stored_id + "\r\n");
   FileWriteString(handle, "bind=" + binding + "\r\n");
   FileWriteString(handle, "created=" + UtcTimestamp(TimeGMT()) + "\r\n");
   FileFlush(handle);
   FileClose(handle);

   if(stored_binding != "" && stored_binding != binding)
      Print("Terminal identity ", stored_id,
            " retained across account/server change: ", stored_binding,
            " -> ", binding);
   return stored_id;
}

long BrokerServerUtcOffsetSeconds()
{
   return (long)(TimeTradeServer() - TimeGMT());
}

string BrokerServerTimeLocal()
{
   string value = TimeToString(TimeTradeServer(), TIME_DATE|TIME_SECONDS);
   StringReplace(value, ".", "-");
   StringReplace(value, " ", "T");
   return value;
}

string JsonEscape(string value)
{
   string escaped = "";
   for(int i=0; i<StringLen(value); i++)
   {
      ushort character = StringGetCharacter(value, i);
      if(character == '\\') escaped += "\\\\";
      else if(character == '"') escaped += "\\\"";
      else if(character == 8 || character == 12)
         escaped += StringFormat("\\u%04X", character);
      else if(character == '\n') escaped += "\\n";
      else if(character == '\r') escaped += "\\r";
      else if(character == '\t') escaped += "\\t";
      else if(character < 32) escaped += StringFormat("\\u%04X", character);
      else escaped += ShortToString(character);
   }
   return escaped;
}

void JsonSkipWhitespace(const string &json, int &position)
{
   while(position < StringLen(json) && StringGetCharacter(json, position) <= 32)
      position++;
}

bool JsonSkipString(const string &json, int &position)
{
   if(position >= StringLen(json) || StringGetCharacter(json, position) != '"')
      return false;
   position++;
   while(position < StringLen(json))
   {
      ushort character = StringGetCharacter(json, position++);
      if(character == '"')
         return true;
      if(character < 32)
         return false;
      if(character == '\\')
      {
         if(position >= StringLen(json))
            return false;
         ushort escaped = StringGetCharacter(json, position++);
         if(escaped == 'u')
         {
            if(position + 4 > StringLen(json))
               return false;
            for(int i=0; i<4; i++)
            {
               ushort digit = StringGetCharacter(json, position++);
               if(!((digit >= '0' && digit <= '9')
                    || (digit >= 'a' && digit <= 'f')
                    || (digit >= 'A' && digit <= 'F')))
                  return false;
            }
         }
         else if(escaped != '"' && escaped != '\\' && escaped != '/'
                 && escaped != 'b' && escaped != 'f' && escaped != 'n'
                 && escaped != 'r' && escaped != 't')
            return false;
      }
   }
   return false;
}

bool JsonReadString(const string &json, int &position, string &value)
{
   value = "";
   if(position >= StringLen(json) || StringGetCharacter(json, position) != '"')
      return false;
   position++;
   while(position < StringLen(json))
   {
      ushort character = StringGetCharacter(json, position++);
      if(character == '"')
         return true;
      if(character < 32)
         return false;
      if(character != '\\')
      {
         value += ShortToString(character);
         continue;
      }
      if(position >= StringLen(json))
         return false;
      ushort escaped = StringGetCharacter(json, position++);
      if(escaped == '"' || escaped == '\\' || escaped == '/')
         value += ShortToString(escaped);
      else if(escaped == 'b') value += ShortToString(8);
      else if(escaped == 'f') value += ShortToString(12);
      else if(escaped == 'n') value += "\n";
      else if(escaped == 'r') value += "\r";
      else if(escaped == 't') value += "\t";
      else if(escaped == 'u')
      {
         if(position + 4 > StringLen(json))
            return false;
         int code = 0;
         for(int i=0; i<4; i++)
         {
            ushort digit = StringGetCharacter(json, position++);
            int value_digit = -1;
            if(digit >= '0' && digit <= '9') value_digit = digit - '0';
            else if(digit >= 'a' && digit <= 'f') value_digit = digit - 'a' + 10;
            else if(digit >= 'A' && digit <= 'F') value_digit = digit - 'A' + 10;
            if(value_digit < 0)
               return false;
            code = code * 16 + value_digit;
         }
         value += ShortToString((ushort)code);
      }
      else
         return false;
   }
   return false;
}

bool JsonValidNumber(const string value)
{
   int length = StringLen(value);
   int position = 0;
   if(length == 0)
      return false;
   if(StringGetCharacter(value, position) == '-')
      position++;
   if(position >= length)
      return false;
   if(StringGetCharacter(value, position) == '0')
      position++;
   else
   {
      if(StringGetCharacter(value, position) < '1'
         || StringGetCharacter(value, position) > '9')
         return false;
      while(position < length && StringGetCharacter(value, position) >= '0'
            && StringGetCharacter(value, position) <= '9')
         position++;
   }
   if(position < length && StringGetCharacter(value, position) == '.')
   {
      position++;
      int fraction_start = position;
      while(position < length && StringGetCharacter(value, position) >= '0'
            && StringGetCharacter(value, position) <= '9')
         position++;
      if(position == fraction_start)
         return false;
   }
   if(position < length && (StringGetCharacter(value, position) == 'e'
                           || StringGetCharacter(value, position) == 'E'))
   {
      position++;
      if(position < length && (StringGetCharacter(value, position) == '+'
                              || StringGetCharacter(value, position) == '-'))
         position++;
      int exponent_start = position;
      while(position < length && StringGetCharacter(value, position) >= '0'
            && StringGetCharacter(value, position) <= '9')
         position++;
      if(position == exponent_start)
         return false;
   }
   return position == length;
}

bool JsonSkipValue(const string &json, int &position)
{
   JsonSkipWhitespace(json, position);
   if(position >= StringLen(json))
      return false;
   ushort first = StringGetCharacter(json, position);
   if(first == '"')
      return JsonSkipString(json, position);
   if(first != '{' && first != '[')
   {
      int start = position;
      while(position < StringLen(json)
            && StringGetCharacter(json, position) != ','
            && StringGetCharacter(json, position) != '}'
            && StringGetCharacter(json, position) != ']')
         position++;
      string token = StringSubstr(json, start, position - start);
      StringTrimLeft(token);
      StringTrimRight(token);
      return token == "true" || token == "false" || token == "null"
             || JsonValidNumber(token);
   }

   position++;
   JsonSkipWhitespace(json, position);
   if(first == '{')
   {
      if(position < StringLen(json) && StringGetCharacter(json, position) == '}')
      {
         position++;
         return true;
      }
      while(position < StringLen(json))
      {
         if(!JsonSkipString(json, position))
            return false;
         JsonSkipWhitespace(json, position);
         if(position >= StringLen(json) || StringGetCharacter(json, position++) != ':')
            return false;
         if(!JsonSkipValue(json, position))
            return false;
         JsonSkipWhitespace(json, position);
         if(position >= StringLen(json))
            return false;
         ushort separator = StringGetCharacter(json, position++);
         if(separator == '}')
            return true;
         if(separator != ',')
            return false;
         JsonSkipWhitespace(json, position);
      }
      return false;
   }

   if(position < StringLen(json) && StringGetCharacter(json, position) == ']')
   {
      position++;
      return true;
   }
   while(position < StringLen(json))
   {
      if(!JsonSkipValue(json, position))
         return false;
      JsonSkipWhitespace(json, position);
      if(position >= StringLen(json))
         return false;
      ushort separator = StringGetCharacter(json, position++);
      if(separator == ']')
         return true;
      if(separator != ',')
         return false;
      JsonSkipWhitespace(json, position);
   }
   return false;
}

bool JsonGetField(const string &json, const string key, string &value, int &kind)
{
   value = "";
   kind = 0;
   int position = 0;
   JsonSkipWhitespace(json, position);
   if(position >= StringLen(json) || StringGetCharacter(json, position++) != '{')
      return false;
   bool found = false;
   JsonSkipWhitespace(json, position);
   if(position < StringLen(json) && StringGetCharacter(json, position) == '}')
      return false;
   while(position < StringLen(json))
   {
      JsonSkipWhitespace(json, position);
      string field_name;
      if(!JsonReadString(json, position, field_name))
         return false;
      JsonSkipWhitespace(json, position);
      if(position >= StringLen(json) || StringGetCharacter(json, position++) != ':')
         return false;
      JsonSkipWhitespace(json, position);
      string field_value = "";
      int field_kind = 0;
      if(position < StringLen(json) && StringGetCharacter(json, position) == '"')
      {
         if(!JsonReadString(json, position, field_value))
            return false;
         field_kind = 1;
      }
      else if(position < StringLen(json)
              && (StringGetCharacter(json, position) == '{'
                  || StringGetCharacter(json, position) == '['))
      {
         field_kind = 5;
         if(!JsonSkipValue(json, position))
            return false;
      }
      else
      {
         int start = position;
         if(!JsonSkipValue(json, position))
            return false;
         field_value = StringSubstr(json, start, position - start);
         StringTrimLeft(field_value);
         StringTrimRight(field_value);
         field_kind = (field_value == "true" || field_value == "false") ? 3
                      : field_value == "null" ? 4 : 2;
      }
      if(field_name == key)
      {
         if(found)
            return false;
         found = true;
         value = field_value;
         kind = field_kind;
      }
      JsonSkipWhitespace(json, position);
      if(position >= StringLen(json))
         return false;
      ushort separator = StringGetCharacter(json, position++);
      if(separator == '}')
      {
         JsonSkipWhitespace(json, position);
         return found && position == StringLen(json) && kind != 5;
      }
      if(separator != ',')
         return false;
   }
   return false;
}

string JsonValue(string json, string key)
{
   string value;
   int kind;
   if(!JsonGetField(json, key, value, kind))
      return "";
   return value;
}

bool JsonStringField(const string &json, const string key, string &value)
{
   int kind;
   return JsonGetField(json, key, value, kind) && kind == 1;
}

bool JsonBooleanField(const string &json, const string key, bool &value)
{
   string parsed;
   int kind;
   if(!JsonGetField(json, key, parsed, kind) || kind != 3)
      return false;
   value = parsed == "true";
   return true;
}

bool JsonNumberField(const string &json, const string key, double &value)
{
   string parsed;
   int kind;
   if(!JsonGetField(json, key, parsed, kind) || kind != 2)
      return false;
   value = StringToDouble(parsed);
   return MathIsValidNumber(value);
}

bool JsonNullableNumberField(const string &json, const string key, double &value)
{
   string parsed;
   int kind;
   if(!JsonGetField(json, key, parsed, kind))
      return false;
   if(kind == 4)
   {
      value = 0;
      return true;
   }
   if(kind != 2)
      return false;
   value = StringToDouble(parsed);
   return MathIsValidNumber(value);
}

bool JsonIntegerField(const string &json, const string key, long &value)
{
   string parsed;
   int kind;
   if(!JsonGetField(json, key, parsed, kind) || kind != 2
      || StringFind(parsed, ".") >= 0
      || StringFind(parsed, "e") >= 0
      || StringFind(parsed, "E") >= 0)
      return false;
   value = StringToInteger(parsed);
   return IntegerToString(value) == parsed;
}

bool JsonNullableIntegerField(const string &json, const string key, long &value)
{
   string parsed;
   int kind;
   if(!JsonGetField(json, key, parsed, kind))
      return false;
   if(kind == 4)
   {
      value = 0;
      return true;
   }
   if(kind != 2 || StringFind(parsed, ".") >= 0
      || StringFind(parsed, "e") >= 0 || StringFind(parsed, "E") >= 0)
      return false;
   value = StringToInteger(parsed);
   return IntegerToString(value) == parsed;
}

string UrlEncode(string value)
{
   char bytes[];
   StringToCharArray(value, bytes, 0, WHOLE_ARRAY, CP_UTF8);
   string encoded = "";
   string hex = "0123456789ABCDEF";
   for(int i=0; i<ArraySize(bytes)-1; i++)
   {
      uchar byte_value = (uchar)bytes[i];
      if((byte_value >= 'A' && byte_value <= 'Z')
         || (byte_value >= 'a' && byte_value <= 'z')
         || (byte_value >= '0' && byte_value <= '9')
         || byte_value == '-' || byte_value == '_' || byte_value == '.'
         || byte_value == '~')
         encoded += CharToString(byte_value);
      else
         encoded += "%" + StringSubstr(hex, byte_value >> 4, 1)
                    + StringSubstr(hex, byte_value & 15, 1);
   }
   return encoded;
}

bool ReportingAccountReady()
{
   return AccountInfoInteger(ACCOUNT_LOGIN) > 0
          && TerminalInfoInteger(TERMINAL_CONNECTED) != 0
          && ActiveTerminalIdentity != "";
}

string LocalTradingGateStatus()
{
   long mode = AccountInfoInteger(ACCOUNT_TRADE_MODE);
   string mode_name = "OTHER";
   if(mode == ACCOUNT_TRADE_MODE_DEMO)
      mode_name = "DEMO";
   else if(mode == ACCOUNT_TRADE_MODE_REAL)
      mode_name = "REAL";
   else if(mode == ACCOUNT_TRADE_MODE_CONTEST)
      mode_name = "CONTEST";

   return "mode=" + mode_name
          + ", accountTradeAllowed=" + IntegerToString((int)AccountInfoInteger(ACCOUNT_TRADE_ALLOWED))
          + ", expertTradingAllowed=" + IntegerToString((int)AccountInfoInteger(ACCOUNT_TRADE_EXPERT))
          + ", terminalAlgoTradingAllowed=" + IntegerToString((int)TerminalInfoInteger(TERMINAL_TRADE_ALLOWED))
          + ", eaTradingAllowed=" + IntegerToString((int)MQLInfoInteger(MQL_TRADE_ALLOWED))
          + ", terminalConnected=" + IntegerToString((int)TerminalInfoInteger(TERMINAL_CONNECTED))
          + ", accountLoginPresent=" + (AccountInfoInteger(ACCOUNT_LOGIN) > 0 ? "true" : "false")
          + ", terminalIdentityPresent=" + (ActiveTerminalIdentity != "" ? "true" : "false");
}

bool VerifiedLocalTradingAccount()
{
   long mode = AccountInfoInteger(ACCOUNT_TRADE_MODE);
   return (mode == ACCOUNT_TRADE_MODE_DEMO || mode == ACCOUNT_TRADE_MODE_REAL)
          && AccountInfoInteger(ACCOUNT_TRADE_ALLOWED) != 0
          && AccountInfoInteger(ACCOUNT_TRADE_EXPERT) != 0
          && TerminalInfoInteger(TERMINAL_TRADE_ALLOWED) != 0
          && MQLInfoInteger(MQL_TRADE_ALLOWED) != 0
          && TerminalInfoInteger(TERMINAL_CONNECTED) != 0
          && AccountInfoInteger(ACCOUNT_LOGIN) > 0
          && ActiveTerminalIdentity != "";
}

string LocalExecutionMode()
{
   return AccountInfoInteger(ACCOUNT_TRADE_MODE) == ACCOUNT_TRADE_MODE_REAL
          ? "LIVE_AUTOMATED" : "DEMO_AUTOMATED";
}

bool GetExecutionState(bool &allow_entries, bool &allow_management)
{
   allow_entries = false;
   allow_management = false;
   if(!VerifiedLocalTradingAccount())
   {
      Print("Trade command polling disabled; local gate status: ", LocalTradingGateStatus());
      return false;
   }

   string account_id = AccountInfoString(ACCOUNT_SERVER) + ":"
                       + IntegerToString(AccountInfoInteger(ACCOUNT_LOGIN));
   string query = "?accountId=" + UrlEncode(account_id)
                  + "&brokerServer=" + UrlEncode(AccountInfoString(ACCOUNT_SERVER))
                  + "&terminalId=" + UrlEncode(ActiveTerminalIdentity);
   string headers = "X-MT5-Bridge-Token: " + BridgeToken + "\r\n";
   char request[];
   char response[];
   string response_headers;
   ResetLastError();
   int http_code = WebRequest(
      "GET",
      BackendBaseUrl + "/api/v1/mt5/execution/state" + query,
      headers,
      3000,
      request,
      response,
      response_headers
   );
   if(http_code != 200)
   {
      Print("Execution state request failed with HTTP ", http_code,
            " (MT5 error ", GetLastError(), ").");
      return false;
   }

   string json = CharArrayToString(response);
   string state_account;
   string state_server;
   string state_terminal;
   string state_mode;
   bool verified_demo = false;
   bool verified_live = false;
   bool live_authorized = false;
   bool emergency_stopped = true;
   string expected_mode = LocalExecutionMode();
   if(!JsonStringField(json, "accountId", state_account)
      || !JsonStringField(json, "brokerServer", state_server)
      || !JsonStringField(json, "terminalId", state_terminal)
      || !JsonStringField(json, "tradingMode", state_mode)
      || !JsonBooleanField(json, "verifiedDemo", verified_demo)
      || !JsonBooleanField(json, "verifiedLive", verified_live)
      || !JsonBooleanField(json, "liveAuthorized", live_authorized)
      || !JsonBooleanField(json, "emergencyStopped", emergency_stopped)
      || state_account != account_id
      || state_server != AccountInfoString(ACCOUNT_SERVER)
      || state_terminal != ActiveTerminalIdentity
      || state_mode != expected_mode
      || (expected_mode == "DEMO_AUTOMATED" && !verified_demo)
      || (expected_mode == "LIVE_AUTOMATED" && !verified_live)
      || (expected_mode == "LIVE_AUTOMATED" && !live_authorized && !emergency_stopped))
   {
      Print("Execution state identity, account type, or authorization failed; commands remain disabled.");
      return false;
   }
   if(!JsonBooleanField(json, "allowNewEntries", allow_entries)
      || !JsonBooleanField(json, "allowPositionManagement", allow_management))
   {
      Print("Execution state response is malformed; commands remain disabled.");
      return false;
   }
   BackendEmergencyStopped = emergency_stopped;
   return allow_entries || allow_management;
}

void PollExecutionCommands()
{
   bool allow_entries = false;
   bool allow_management = false;
   if(!GetExecutionState(allow_entries, allow_management))
      return;

   string account_id = AccountInfoString(ACCOUNT_SERVER) + ":"
                       + IntegerToString(AccountInfoInteger(ACCOUNT_LOGIN));
   string broker_server = AccountInfoString(ACCOUNT_SERVER);
   string query = "?accountId=" + UrlEncode(account_id)
                  + "&brokerServer=" + UrlEncode(broker_server)
                  + "&terminalId=" + UrlEncode(ActiveTerminalIdentity);
   string headers = "X-MT5-Bridge-Token: " + BridgeToken + "\r\n";
   char request[];
   char response[];
   string response_headers;
   ResetLastError();
   int http_code = WebRequest(
      "GET",
      BackendBaseUrl + "/api/v1/mt5/execution/commands/next" + query,
      headers,
      3000,
      request,
      response,
      response_headers
   );
   if(http_code == 204)
      return;
   if(http_code != 200)
   {
      Print("Trade command poll failed with HTTP ", http_code,
            " (MT5 error ", GetLastError(), ").");
      return;
   }

   string command_json = CharArrayToString(response);
   string command_id;
   if(!JsonStringField(command_json, "id", command_id))
      command_id = "";
   if(!IsValidCommandId(command_id))
   {
      Print("Ignoring malformed trade command with invalid UUID.");
      return;
   }
   if(GlobalVariableCheck("ForexBot.Command." + command_id))
   {
      Print("Duplicate command delivery refused: ", command_id,
            ". Reconcile the previous result before retrying.");
      return;
   }
   if(FileIsExist(CommandIntentFile(command_id)))
   {
      Print("Command ", command_id,
            " already has a durable send intent; refusing duplicate execution.");
      return;
   }
   ExecuteTradeCommand(command_json, account_id, broker_server, allow_entries,
                       allow_management);
}

void ExecuteTradeCommand(string command_json, string account_id,
                         string broker_server, bool allow_entries,
                         bool allow_management)
{
   LastSubmittedVolume = 0;
   string command_id = JsonValue(command_json, "id");
   string command_type;
   string direction;
   string symbol;
   string command_account;
   string command_server;
   string command_terminal;
   string mode;
   double approved_volume = 0;
   double reference_price = 0;
   double stop_loss = 0;
   double take_profit = 0;
   long max_slippage_ticks = 0;
   long target_position = 0;
   long target_position_identifier = 0;
   long expires_at_ms = 0;
   if(!IsValidCommandId(command_id)
      || !JsonStringField(command_json, "commandType", command_type)
      || !JsonStringField(command_json, "direction", direction)
      || !JsonStringField(command_json, "symbol", symbol)
      || !JsonStringField(command_json, "accountId", command_account)
      || !JsonStringField(command_json, "brokerServer", command_server)
      || !JsonStringField(command_json, "terminalId", command_terminal)
      || !JsonStringField(command_json, "executionMode", mode)
      || !JsonNumberField(command_json, "volume", approved_volume)
      || !JsonNullableNumberField(command_json, "referencePrice", reference_price)
      || !JsonNullableIntegerField(command_json, "maxSlippageTicks", max_slippage_ticks)
      || !JsonNullableNumberField(command_json, "stopLoss", stop_loss)
      || !JsonNullableNumberField(command_json, "takeProfit", take_profit)
      || !JsonNullableIntegerField(command_json, "targetPositionTicket", target_position)
      || !JsonNullableIntegerField(command_json, "targetPositionIdentifier", target_position_identifier)
      || !JsonIntegerField(command_json, "expiresAtEpochMillis", expires_at_ms)
      || approved_volume <= 0
      || target_position < 0
      || target_position_identifier < 0 || expires_at_ms <= 0)
   {
      Print("Rejected malformed or mistyped execution command; no order was sent.");
      return;
   }
   if(command_type == "OPEN_MARKET"
      && (reference_price <= 0 || max_slippage_ticks <= 0 || max_slippage_ticks > 100))
   {
      Print("Entry command is missing a valid reference price or slippage authorization.");
      return;
   }
   if(command_account != account_id || command_server != broker_server
      || command_terminal != ActiveTerminalIdentity || mode != LocalExecutionMode()
      || expires_at_ms <= 0 || (long)TimeGMT() * 1000 > expires_at_ms)
   {
      ReportExecutionResult(command_id, "REJECTED", 0, 0, 0, 0, 0, 0,
                            "Command identity, mode, or expiry validation failed");
      return;
   }
   if(command_type == "OPEN_MARKET" && !allow_entries)
   {
      ReportExecutionResult(command_id, "REJECTED", 0, 0, 0, 0, 0, 0,
                            "Backend does not currently authorize new entries");
      return;
   }
   if(BackendEmergencyStopped && command_type != "CLOSE_POSITION")
   {
      ReportExecutionResult(command_id, "REJECTED", 0, 0, 0, 0, 0, 0,
                            "Emergency stop permits closure only");
      return;
   }
   if(command_type != "OPEN_MARKET" && !allow_management)
   {
      ReportExecutionResult(command_id, "REJECTED", 0, 0, 0, 0, 0, 0,
                            "Backend does not currently authorize position management");
      return;
   }

   string validation_error = "";
   string execution_symbol = "";
   MqlTradeRequest request;
   MqlTradeCheckResult check;
   MqlTradeResult result;
   ZeroMemory(request);
   ZeroMemory(check);
   ZeroMemory(result);
   if(!ResolveBrokerSymbol(symbol, execution_symbol, validation_error))
   {
      ReportExecutionResult(command_id, "REJECTED", 0, 0, 0, 0, 0, 0,
                            validation_error);
      return;
   }
   bool valid = false;
   if(command_type == "OPEN_MARKET")
      valid = PrepareEntryRequest(execution_symbol, direction, approved_volume,
                                  reference_price, (int)max_slippage_ticks,
                                  stop_loss, take_profit, request, validation_error);
   else if(command_type == "MODIFY_STOPS")
      valid = PrepareStopModification(execution_symbol, target_position,
                                      target_position_identifier, stop_loss,
                                      take_profit, request, validation_error);
   else if(command_type == "CLOSE_POSITION")
      valid = PreparePositionClose(execution_symbol, target_position,
                                   target_position_identifier, approved_volume,
                                   request, validation_error);
   else
      validation_error = "Unsupported command type";

   if(!valid)
   {
      ReportExecutionResult(command_id, "REJECTED", 0, 0, 0, 0, 0, 0,
                            validation_error);
      return;
   }
   if(!OrderCheck(request, check)
      || (check.retcode != 0 && check.retcode != TRADE_RETCODE_DONE))
   {
      ReportExecutionResult(command_id, "REJECTED", check.retcode, 0, 0, 0,
                            0, 0, "OrderCheck retcode "
                            + IntegerToString((int)check.retcode) + ": " + check.comment);
      return;
   }

   if(!VerifiedLocalTradingAccount())
   {
      ReportExecutionResult(command_id, "REJECTED", 0, 0, 0, 0, 0, 0,
                            "Terminal/account trading permission changed before send");
      return;
   }
   request.comment = "FB-" + StringSubstr(command_id, 0, 28);
   if(GlobalVariableSet("ForexBot.Command." + command_id, (double)TimeLocal()) == 0)
   {
      ReportExecutionResult(command_id, "REJECTED", 0, 0, 0, 0, 0, 0,
                            "Could not persist duplicate-execution guard");
      return;
   }
   if(!PersistCommandIntent(command_id))
   {
      ReportExecutionResult(command_id, "REJECTED", 0, 0, 0, 0, 0, 0,
                            "Could not persist durable command send intent");
      return;
   }
   LastSubmittedVolume = request.volume;
   ResetLastError();
   bool sent = OrderSend(request, result);
   string result_status = "REJECTED";
   if(sent && result.retcode == TRADE_RETCODE_DONE)
      result_status = command_type == "MODIFY_STOPS" ? "ACCEPTED" : "FILLED";
   else if(sent && result.retcode == TRADE_RETCODE_DONE_PARTIAL)
      result_status = "PARTIALLY_FILLED";
   else if(result.retcode == TRADE_RETCODE_TIMEOUT
           || result.retcode == TRADE_RETCODE_CONNECTION
           || !sent)
      result_status = "UNKNOWN";
   else if(sent && result.retcode == TRADE_RETCODE_PLACED)
      result_status = "PLACED";
   else if(!sent && GetLastError() != 0)
      Print("OrderSend transport/local error ", GetLastError(), " for command ", command_id);

   Print("Command ", command_id, " result ", result_status,
         " retcode ", result.retcode, " (", TradeRetcodeName(result.retcode), ")");
   ReportExecutionResult(
      command_id,
      result_status,
      result.retcode,
      result.order,
      result.deal,
      PositionIdentifierForDeal(result.deal),
      result.volume,
      result.price,
      result.comment
   );
}

bool IsValidCommandId(string command_id)
{
   if(StringLen(command_id) != 36)
      return false;
   for(int i=0; i<36; i++)
   {
      ushort character = StringGetCharacter(command_id, i);
      if(i == 8 || i == 13 || i == 18 || i == 23)
      {
         if(character != '-')
            return false;
      }
      else if(!((character >= '0' && character <= '9')
                || (character >= 'a' && character <= 'f')
                || (character >= 'A' && character <= 'F')))
         return false;
   }
   return true;
}

bool ResolveBrokerSymbol(string requested_symbol, string &resolved_symbol,
                         string &error)
{
   if(requested_symbol == "")
   {
      error = "Command symbol is empty";
      return false;
   }
   string canonical = CanonicalSymbol(requested_symbol);
   if(!IsSupportedCanonicalSymbol(canonical))
   {
      error = "Command symbol is outside the ten supported currency pairs";
      return false;
   }
   if(SymbolSelect(requested_symbol, true)
      && CanonicalSymbol(requested_symbol) == canonical)
   {
      resolved_symbol = requested_symbol;
      return true;
   }
   string match = "";
   int match_count = 0;
   int total_symbols = SymbolsTotal(false);
   for(int i=0; i<total_symbols; i++)
   {
      string candidate = SymbolName(i, false);
      if(CanonicalSymbol(candidate) == canonical)
      {
         match = candidate;
         match_count++;
      }
   }
   if(match_count != 1)
   {
      error = match_count == 0
              ? "No broker symbol matches the command's canonical symbol"
              : "Multiple broker symbols match the command's canonical symbol";
      return false;
   }
   if(!SymbolSelect(match, true))
   {
      error = "Matching broker symbol could not be selected";
      return false;
   }
   resolved_symbol = match;
   return true;
}

bool IsSupportedCanonicalSymbol(string symbol)
{
   string supported_pairs[] =
      {"EURUSD","GBPUSD","USDJPY","USDCHF","AUDUSD","USDCAD",
       "NZDUSD","EURJPY","GBPJPY","EURGBP"};
   for(int i=0; i<ArraySize(supported_pairs); i++)
   {
      if(symbol == supported_pairs[i])
         return true;
   }
   return false;
}

long PositionIdentifierForDeal(ulong deal_ticket)
{
   if(deal_ticket == 0 || !HistoryDealSelect(deal_ticket))
      return 0;
   return HistoryDealGetInteger(deal_ticket, DEAL_POSITION_ID);
}

bool PrepareEntryRequest(string symbol, string direction, double approved_volume,
                         double reference_price, int max_slippage_ticks,
                         double stop_loss, double take_profit,
                         MqlTradeRequest &request, string &error)
{
   if(direction != "BUY" && direction != "SELL")
   {
      error = "Direction must be BUY or SELL";
      return false;
   }
   if(approved_volume <= 0 || reference_price <= 0 || max_slippage_ticks <= 0
      || max_slippage_ticks > 100 || stop_loss <= 0 || take_profit <= 0)
   {
      error = "Entry requires positive backend-approved volume, stop-loss, and take-profit";
      return false;
   }
   if(!SymbolSelect(symbol, true) || SymbolInfoInteger(symbol, SYMBOL_TRADE_MODE) == SYMBOL_TRADE_MODE_DISABLED)
   {
      error = "Symbol is unavailable or trading is disabled";
      return false;
   }
   long trade_mode = SymbolInfoInteger(symbol, SYMBOL_TRADE_MODE);
   if((direction == "BUY" && trade_mode == SYMBOL_TRADE_MODE_SHORTONLY)
      || (direction == "SELL" && trade_mode == SYMBOL_TRADE_MODE_LONGONLY))
   {
      error = "Broker symbol mode disallows the requested direction";
      return false;
   }

   double min_volume = SymbolInfoDouble(symbol, SYMBOL_VOLUME_MIN);
   double max_volume = SymbolInfoDouble(symbol, SYMBOL_VOLUME_MAX);
   double volume_step = SymbolInfoDouble(symbol, SYMBOL_VOLUME_STEP);
   if(min_volume <= 0 || max_volume < min_volume || volume_step <= 0)
   {
      error = "Broker volume specifications are invalid";
      return false;
   }
   if(approved_volume < min_volume)
   {
      error = "Backend-approved volume is below broker minimum; volume is never rounded up";
      return false;
   }
   double bounded_volume = MathMin(approved_volume, max_volume);
   double step_count = MathFloor((bounded_volume - min_volume) / volume_step);
   double volume = min_volume + step_count * volume_step;
   volume = NormalizeDouble(volume, 8);
   while(volume > approved_volume && volume >= min_volume + volume_step)
      volume = NormalizeDouble(volume - volume_step, 8);
   if(volume < min_volume || volume > approved_volume)
   {
      error = "Approved risk volume is below broker minimum or invalid after rounding down";
      return false;
   }

   MqlTick tick;
   if(!SymbolInfoTick(symbol, tick) || tick.bid <= 0 || tick.ask < tick.bid)
   {
      error = "No valid current quote is available";
      return false;
   }
   double point = SymbolInfoDouble(symbol, SYMBOL_POINT);
   double tick_size = SymbolInfoDouble(symbol, SYMBOL_TRADE_TICK_SIZE);
   int digits = (int)SymbolInfoInteger(symbol, SYMBOL_DIGITS);
   double execution_price = direction == "BUY" ? tick.ask : tick.bid;
   if(tick_size <= 0 || !IsPriceTickAligned(execution_price, tick_size, digits)
      || !IsPriceTickAligned(stop_loss, tick_size, digits)
      || !IsPriceTickAligned(take_profit, tick_size, digits))
   {
      error = "Entry price, stop-loss, or take-profit is not aligned to broker tick size";
      return false;
   }
   if(MathAbs(execution_price - reference_price) / tick_size > max_slippage_ticks)
   {
      error = "Current market price exceeds the backend-approved slippage limit";
      return false;
   }
   double minimum_stop_distance = SymbolInfoInteger(symbol, SYMBOL_TRADE_STOPS_LEVEL) * point;
   if(direction == "BUY")
   {
      if(stop_loss >= tick.bid || take_profit <= tick.ask
         || tick.bid - stop_loss < minimum_stop_distance
         || take_profit - tick.ask < minimum_stop_distance)
      {
         error = "BUY stop-loss/take-profit are invalid or inside broker stop distance";
         return false;
      }
   }
   else if(stop_loss <= tick.ask || take_profit >= tick.bid
           || stop_loss - tick.ask < minimum_stop_distance
           || tick.bid - take_profit < minimum_stop_distance)
   {
      error = "SELL stop-loss/take-profit are invalid or inside broker stop distance";
      return false;
   }

   request.action = TRADE_ACTION_DEAL;
   request.symbol = symbol;
   request.volume = volume;
   request.type = direction == "BUY" ? ORDER_TYPE_BUY : ORDER_TYPE_SELL;
   request.price = execution_price;
   request.sl = stop_loss;
   request.tp = take_profit;
   request.deviation = (ulong)MathMax(1,
      MathCeil(max_slippage_ticks * tick_size / point));
   request.type_time = ORDER_TIME_GTC;
   return SelectFillingMode(symbol, request.type_filling, error);
}

bool PrepareStopModification(string symbol, long ticket, long position_identifier,
                             double stop_loss,
                             double take_profit, MqlTradeRequest &request,
                             string &error)
{
   if(ticket <= 0 || !PositionSelectByTicket((ulong)ticket))
   {
      error = "Target position does not exist";
      return false;
   }
   if(PositionGetString(POSITION_SYMBOL) != symbol
      || PositionGetInteger(POSITION_IDENTIFIER) != position_identifier
      || stop_loss <= 0)
   {
      error = "Stop modification target identity or stop-loss is invalid";
      return false;
   }
   ENUM_POSITION_TYPE type = (ENUM_POSITION_TYPE)PositionGetInteger(POSITION_TYPE);
   double old_stop = PositionGetDouble(POSITION_SL);
   double current_tp = PositionGetDouble(POSITION_TP);
   MqlTick tick;
   if(!SymbolInfoTick(symbol, tick) || tick.bid <= 0 || tick.ask < tick.bid)
   {
      error = "No valid quote for stop modification";
      return false;
   }
   if(type == POSITION_TYPE_BUY
      && ((old_stop > 0 && stop_loss < old_stop) || stop_loss >= tick.bid))
   {
      error = "BUY stop modification may not widen risk and must remain below market";
      return false;
   }
   if(type == POSITION_TYPE_SELL
      && ((old_stop > 0 && stop_loss > old_stop) || stop_loss <= tick.ask))
   {
      error = "SELL stop modification may not widen risk and must remain above market";
      return false;
   }
   if(take_profit <= 0)
      take_profit = current_tp;
   double point = SymbolInfoDouble(symbol, SYMBOL_POINT);
   double tick_size = SymbolInfoDouble(symbol, SYMBOL_TRADE_TICK_SIZE);
   int digits = (int)SymbolInfoInteger(symbol, SYMBOL_DIGITS);
   double required_distance = MathMax(
      SymbolInfoInteger(symbol, SYMBOL_TRADE_STOPS_LEVEL),
      SymbolInfoInteger(symbol, SYMBOL_TRADE_FREEZE_LEVEL)) * point;
   if(tick_size <= 0 || !IsPriceTickAligned(stop_loss, tick_size, digits)
      || (take_profit > 0 && !IsPriceTickAligned(take_profit, tick_size, digits)))
   {
      error = "Modified stop prices are not aligned to broker tick size";
      return false;
   }
   if(type == POSITION_TYPE_BUY)
   {
      if(take_profit > 0 && take_profit <= tick.ask)
      {
         error = "BUY take-profit must be above the current market";
         return false;
      }
      if(tick.bid - stop_loss < required_distance
         || (take_profit > 0 && take_profit - tick.ask < required_distance))
      {
         error = "BUY stop modification violates broker stop or freeze distance";
         return false;
      }
   }
   else if(stop_loss - tick.ask < required_distance
           || (take_profit > 0
               && (take_profit >= tick.bid || tick.bid - take_profit < required_distance)))
   {
      error = "SELL stop modification violates broker stop or freeze distance";
      return false;
   }
   request.action = TRADE_ACTION_SLTP;
   request.position = (ulong)ticket;
   request.symbol = symbol;
   request.sl = stop_loss;
   request.tp = take_profit;
   return true;
}

bool PreparePositionClose(string symbol, long ticket, long position_identifier,
                          double approved_volume,
                          MqlTradeRequest &request,
                          string &error)
{
   if(ticket <= 0 || !PositionSelectByTicket((ulong)ticket))
   {
      error = "Target position does not exist";
      return false;
   }
   if(PositionGetString(POSITION_SYMBOL) != symbol
      || PositionGetInteger(POSITION_IDENTIFIER) != position_identifier)
   {
      error = "Position symbol or stable identifier does not match the authorized command";
      return false;
   }
   double volume = PositionGetDouble(POSITION_VOLUME);
   double min_volume = SymbolInfoDouble(symbol, SYMBOL_VOLUME_MIN);
   double max_volume = SymbolInfoDouble(symbol, SYMBOL_VOLUME_MAX);
   double step = SymbolInfoDouble(symbol, SYMBOL_VOLUME_STEP);
   if(volume <= 0 || approved_volume <= 0 || min_volume <= 0 || step <= 0
      || approved_volume > volume || approved_volume > max_volume
      || approved_volume < min_volume)
   {
      error = "Close volume exceeds the backend-approved amount or broker limits";
      return false;
   }
   double close_steps = MathRound((approved_volume - min_volume) / step);
   double normalized_volume = NormalizeDouble(min_volume + close_steps * step, 8);
   if(MathAbs(normalized_volume - approved_volume) > step * 1e-7)
   {
      error = "Backend-approved close volume is not aligned to broker volume step";
      return false;
   }
   ENUM_POSITION_TYPE type = (ENUM_POSITION_TYPE)PositionGetInteger(POSITION_TYPE);
   MqlTick tick;
   if(!SymbolInfoTick(symbol, tick) || tick.bid <= 0 || tick.ask < tick.bid)
   {
      error = "No valid quote for position close";
      return false;
   }
   request.action = TRADE_ACTION_DEAL;
   request.position = (ulong)ticket;
   request.symbol = symbol;
   request.volume = approved_volume;
   request.type = type == POSITION_TYPE_BUY ? ORDER_TYPE_SELL : ORDER_TYPE_BUY;
   request.price = type == POSITION_TYPE_BUY ? tick.bid : tick.ask;
   double tick_size = SymbolInfoDouble(symbol, SYMBOL_TRADE_TICK_SIZE);
   int digits = (int)SymbolInfoInteger(symbol, SYMBOL_DIGITS);
   if(tick_size <= 0 || !IsPriceTickAligned(request.price, tick_size, digits))
   {
      error = "Position close price is not aligned to broker tick size";
      return false;
   }
   request.deviation = 20;
   request.type_time = ORDER_TIME_GTC;
   return SelectFillingMode(symbol, request.type_filling, error);
}

bool IsPriceTickAligned(double price, double tick_size, int digits)
{
   if(price <= 0 || tick_size <= 0 || !MathIsValidNumber(price))
      return false;
   double aligned = NormalizeDouble(MathRound(price / tick_size) * tick_size, digits);
   return MathAbs(aligned - price) <= MathMax(tick_size * 1e-7, 1e-12);
}

bool SelectFillingMode(string symbol, ENUM_ORDER_TYPE_FILLING &filling,
                       string &error)
{
   long modes = SymbolInfoInteger(symbol, SYMBOL_FILLING_MODE);
   if((modes & SYMBOL_FILLING_IOC) == SYMBOL_FILLING_IOC)
      filling = ORDER_FILLING_IOC;
   else if((modes & SYMBOL_FILLING_FOK) == SYMBOL_FILLING_FOK)
      filling = ORDER_FILLING_FOK;
   else if(SymbolInfoInteger(symbol, SYMBOL_TRADE_EXEMODE) != SYMBOL_TRADE_EXECUTION_MARKET)
      filling = ORDER_FILLING_RETURN;
   else
   {
      error = "Broker provides no supported market-order filling mode";
      return false;
   }
   return true;
}

string TradeRetcodeName(uint retcode)
{
   switch(retcode)
   {
      case TRADE_RETCODE_DONE: return "DONE";
      case TRADE_RETCODE_DONE_PARTIAL: return "DONE_PARTIAL";
      case TRADE_RETCODE_REQUOTE: return "REQUOTE";
      case TRADE_RETCODE_PRICE_CHANGED: return "PRICE_CHANGED";
      case TRADE_RETCODE_PRICE_OFF: return "PRICE_OFF";
      case TRADE_RETCODE_MARKET_CLOSED: return "MARKET_CLOSED";
      case TRADE_RETCODE_NO_MONEY: return "NO_MONEY";
      case TRADE_RETCODE_INVALID_PRICE: return "INVALID_PRICE";
      case TRADE_RETCODE_INVALID: return "INVALID_REQUEST";
      case TRADE_RETCODE_INVALID_STOPS: return "INVALID_STOPS";
      case TRADE_RETCODE_INVALID_VOLUME: return "INVALID_VOLUME";
      case TRADE_RETCODE_TRADE_DISABLED: return "TRADE_DISABLED";
      case TRADE_RETCODE_REJECT: return "REJECTED";
      case TRADE_RETCODE_CANCEL: return "CANCELLED";
      case TRADE_RETCODE_CONNECTION: return "CONNECTION";
      case TRADE_RETCODE_TIMEOUT: return "TIMEOUT";
      case TRADE_RETCODE_TOO_MANY_REQUESTS: return "TOO_MANY_REQUESTS";
      case TRADE_RETCODE_FROZEN: return "FROZEN";
      default: return "BROKER_RETCODE";
   }
}

void ReportExecutionResult(string command_id, string result_status,
                           int retcode, long order_id, long deal_id,
                           long position_id, double executed_volume,
                           double executed_price, string broker_comment)
{
   if(command_id == "")
      return;
   string account_id = AccountInfoString(ACCOUNT_SERVER) + ":"
                       + IntegerToString(AccountInfoInteger(ACCOUNT_LOGIN));
   string json =
      "{"
      "\"accountId\":\"" + JsonEscape(account_id) + "\","
      "\"brokerServer\":\"" + JsonEscape(AccountInfoString(ACCOUNT_SERVER)) + "\","
      "\"terminalId\":\"" + JsonEscape(ActiveTerminalIdentity) + "\","
      "\"resultStatus\":\"" + JsonEscape(result_status) + "\","
      "\"brokerRetcode\":" + IntegerToString(retcode) + ","
      "\"brokerOrderId\":" + IntegerToString(order_id) + ","
      "\"brokerDealId\":" + IntegerToString(deal_id) + ","
      "\"brokerPositionId\":" + IntegerToString(position_id) + ","
      "\"submittedVolume\":" + DoubleToString(LastSubmittedVolume, 8) + ","
      "\"executedVolume\":" + DoubleToString(executed_volume, 8) + ","
      "\"executedPrice\":" + DoubleToString(executed_price, _Digits) + ","
      "\"brokerComment\":\"" + JsonEscape(broker_comment) + "\""
      "}";
   if(!PersistExecutionResult(command_id, json))
   {
      Print("CRITICAL: could not durably persist execution result for command ",
            command_id, "; do not retry this order manually until broker history is reconciled.");
      return;
   }
   SendExecutionResult(command_id, json);
}

string ExecutionResultFile(string command_id)
{
   return "ForexBotResult_" + command_id + ".json";
}

string CommandIntentFile(string command_id)
{
   return "ForexBotIntent_" + command_id + ".intent";
}

bool PersistCommandIntent(string command_id)
{
   string file_name = CommandIntentFile(command_id);
   if(FileIsExist(file_name))
      return false;
   ResetLastError();
   int file_handle = FileOpen(file_name, FILE_WRITE|FILE_TXT|FILE_ANSI, '\t', CP_UTF8);
   if(file_handle == INVALID_HANDLE)
   {
      Print("Command intent journal open failed (MT5 error ", GetLastError(), ").");
      return false;
   }
   FileWriteString(file_handle, command_id);
   FileFlush(file_handle);
   bool persisted = FileSize(file_handle) > 0;
   FileClose(file_handle);
   return persisted;
}

bool PersistExecutionResult(string command_id, string json)
{
   ResetLastError();
   int file_handle = FileOpen(
      ExecutionResultFile(command_id), FILE_WRITE|FILE_TXT|FILE_ANSI, '\t', CP_UTF8);
   if(file_handle == INVALID_HANDLE)
   {
      Print("Execution result journal open failed (MT5 error ", GetLastError(), ").");
      return false;
   }
   FileWriteString(file_handle, json);
   FileFlush(file_handle);
   bool persisted = FileSize(file_handle) > 0;
   FileClose(file_handle);
   return persisted;
}

bool ReadExecutionResult(string file_name, string &json)
{
   json = "";
   int file_handle = FileOpen(file_name, FILE_READ|FILE_TXT|FILE_ANSI, '\t', CP_UTF8);
   if(file_handle == INVALID_HANDLE)
      return false;
   int size = (int)FileSize(file_handle);
   if(size <= 0 || size > 65536)
   {
      FileClose(file_handle);
      return false;
   }
   json = FileReadString(file_handle);
   FileClose(file_handle);
   return StringLen(json) > 0;
}

bool SendExecutionResult(string command_id, string json)
{
   if(command_id == "")
      return false;
   char post[];
   char response[];
   string response_headers;
   string headers = "Content-Type: application/json\r\n"
                    + "X-MT5-Bridge-Token: " + BridgeToken + "\r\n";
   StringToCharArray(json, post, 0, WHOLE_ARRAY, CP_UTF8);
   ArrayResize(post, ArraySize(post) - 1);
   ResetLastError();
   int http_code = WebRequest(
      "POST",
      BackendBaseUrl + "/api/v1/mt5/execution/commands/"
      + command_id + "/result",
      headers,
      3000,
      post,
      response,
      response_headers
   );
   if(http_code != 200)
   {
      Print("Execution result report failed for command ", command_id,
            " with HTTP ", http_code, " (MT5 error ", GetLastError(), ").");
      return false;
   }
   string result_status = JsonValue(json, "resultStatus");
   FileDelete(ExecutionResultFile(command_id));
   if(result_status != "UNKNOWN" && result_status != "ACCEPTED"
      && result_status != "PLACED")
      FileDelete(CommandIntentFile(command_id));
   return true;
}

void RetryPendingExecutionResults()
{
   ulong now_ms = GetTickCount64();
   if(now_ms < NextResultRetryMs)
      return;
   string file_name;
   long search_handle = FileFindFirst("ForexBotResult_*.json", file_name);
   if(search_handle == INVALID_HANDLE)
   {
      ResultRetryDelayMs = 5000;
      NextResultRetryMs = now_ms + 5000;
      return;
   }
   bool failed = false;
   do
   {
      string json;
      if(!ReadExecutionResult(file_name, json))
      {
         Print("Unreadable execution result journal retained: ", file_name);
         failed = true;
         continue;
      }
      string command_id = JsonValue(json, "commandId");
      if(!IsValidCommandId(command_id))
      {
         string prefix = "ForexBotResult_";
         command_id = StringSubstr(file_name, StringLen(prefix), 36);
      }
      if(IsValidCommandId(command_id))
      {
         if(!SendExecutionResult(command_id, json))
            failed = true;
      }
      else
      {
         Print("Invalid command id in result journal retained: ", file_name);
         failed = true;
      }
   }
   while(FileFindNext(search_handle, file_name));
   FileFindClose(search_handle);
   if(failed)
   {
      NextResultRetryMs = now_ms + (ulong)ResultRetryDelayMs;
      ResultRetryDelayMs = (int)MathMin(ResultRetryDelayMs * 2, 60000);
   }
   else
   {
      ResultRetryDelayMs = 5000;
      NextResultRetryMs = now_ms + 5000;
   }
}

void ReconcileUncertainCommands()
{
   if(!VerifiedLocalTradingAccount())
      return;
   ulong now_ms = GetTickCount64();
   if(now_ms - LastReconcileAttemptMs < 30000)
      return;
   LastReconcileAttemptMs = now_ms;

   string file_name;
   long search_handle = FileFindFirst("ForexBotIntent_*.intent", file_name);
   if(search_handle == INVALID_HANDLE)
      return;
   string account_id = AccountInfoString(ACCOUNT_SERVER) + ":"
                       + IntegerToString(AccountInfoInteger(ACCOUNT_LOGIN));
   string broker_server = AccountInfoString(ACCOUNT_SERVER);
   string headers = "X-MT5-Bridge-Token: " + BridgeToken + "\r\n";
   do
   {
      string command_id = StringSubstr(file_name, StringLen("ForexBotIntent_"), 36);
      if(!IsValidCommandId(command_id))
         continue;
      string query = "?accountId=" + UrlEncode(account_id)
                     + "&brokerServer=" + UrlEncode(broker_server)
                     + "&terminalId=" + UrlEncode(ActiveTerminalIdentity);
      char request[];
      char response[];
      string response_headers;
      ResetLastError();
      int http_code = WebRequest(
         "GET",
         BackendBaseUrl + "/api/v1/mt5/execution/commands/"
         + command_id + "/reconciliation" + query,
         headers,
         3000,
         request,
         response,
         response_headers);
      if(http_code != 200)
      {
         Print("Reconciliation lookup failed for ", command_id,
               " with HTTP ", http_code, " (MT5 error ", GetLastError(), ").");
         continue;
      }
      string response_json = CharArrayToString(response);
      string command_status = JsonValue(response_json, "commandStatus");
      Print("Command ", command_id, " reconciliation state: ", command_status,
            ". It will not be automatically resent.");
      if(FileIsExist(ExecutionResultFile(command_id)))
         continue;
      if(command_status == "DISPATCHED" || command_status == "UNKNOWN"
         || command_status == "ACCEPTED" || command_status == "PLACED")
         RecoverBrokerOutcome(command_id, response_json);
   }
   while(FileFindNext(search_handle, file_name));
   FileFindClose(search_handle);
}

void RecoverBrokerOutcome(string command_id, string reconciliation_json)
{
   string command_type;
   string command_symbol;
   double requested_volume = 0;
   if(!JsonStringField(reconciliation_json, "commandType", command_type)
      || !JsonStringField(reconciliation_json, "symbol", command_symbol)
      || !JsonNumberField(reconciliation_json, "requestedVolume", requested_volume)
      || requested_volume <= 0)
   {
      Print("Reconciliation response lacks valid command details for ", command_id);
      return;
   }
   if(command_type == "MODIFY_STOPS")
      return;
   string previously_reported = JsonValue(reconciliation_json, "reportedResultStatus");
   if(previously_reported == "FILLED"
      || previously_reported == "PARTIALLY_FILLED"
      || previously_reported == "REJECTED")
      return;

   string tag = "FB-" + StringSubstr(command_id, 0, 28);
   if(!HistorySelect(0, TimeCurrent()))
   {
      Print("Broker history is unavailable while reconciling ", command_id,
            " (MT5 error ", GetLastError(), ").");
      return;
   }

   ulong matched_order = 0;
   int matching_orders = 0;
   long history_orders = HistoryOrdersTotal();
   for(long i=0; i<history_orders; i++)
   {
      ulong ticket = HistoryOrderGetTicket((int)i);
      if(ticket == 0)
         continue;
      string comment = HistoryOrderGetString(ticket, ORDER_COMMENT);
      if(StringFind(comment, tag) >= 0)
      {
         matched_order = ticket;
         matching_orders++;
      }
   }

   for(int i=0; i<OrdersTotal(); i++)
   {
      ulong ticket = OrderGetTicket(i);
      if(ticket == 0)
         continue;
      string comment = OrderGetString(ORDER_COMMENT);
      if(StringFind(comment, tag) >= 0)
      {
         if(matched_order != 0 && matched_order != ticket)
         {
            matching_orders++;
            continue;
         }
         matched_order = ticket;
         if(matching_orders == 0)
            matching_orders++;
      }
   }
   if(matching_orders > 1)
   {
      Print("Ambiguous broker history match for command ", command_id,
            "; manual reconciliation is required.");
      return;
   }
   if(matched_order == 0)
      return;
   string resolved_symbol = HistoryOrderGetString(matched_order, ORDER_SYMBOL);
   if(resolved_symbol == "" && OrderSelect(matched_order))
      resolved_symbol = OrderGetString(ORDER_SYMBOL);
   if(resolved_symbol == "" || CanonicalSymbol(resolved_symbol)
      != CanonicalSymbol(command_symbol))
   {
      Print("Broker history symbol does not match command ", command_id,
            "; manual reconciliation is required.");
      return;
   }
   LastSubmittedVolume = HistoryOrderGetDouble(matched_order, ORDER_VOLUME_INITIAL);
   if(LastSubmittedVolume <= 0 && OrderSelect(matched_order))
      LastSubmittedVolume = OrderGetDouble(ORDER_VOLUME_INITIAL);

   double executed_volume = 0;
   double weighted_price = 0;
   ulong latest_deal = 0;
   long position_id = 0;
   long history_deals = HistoryDealsTotal();
   for(long i=0; i<history_deals; i++)
   {
      ulong deal = HistoryDealGetTicket((int)i);
      if(deal == 0
         || (ulong)HistoryDealGetInteger(deal, DEAL_ORDER) != matched_order)
         continue;
      double deal_volume = HistoryDealGetDouble(deal, DEAL_VOLUME);
      double deal_price = HistoryDealGetDouble(deal, DEAL_PRICE);
      if(deal_volume <= 0 || deal_price <= 0)
         continue;
      executed_volume += deal_volume;
      weighted_price += deal_volume * deal_price;
      latest_deal = deal;
      position_id = HistoryDealGetInteger(deal, DEAL_POSITION_ID);
   }

   if(executed_volume > 0)
   {
      string symbol = resolved_symbol;
      int digits = (int)SymbolInfoInteger(symbol, SYMBOL_DIGITS);
      double average_price = weighted_price / executed_volume;
      string status = executed_volume + 1e-8 >= requested_volume
                      ? "FILLED" : "PARTIALLY_FILLED";
      if(status == previously_reported)
         return;
      ReportExecutionResult(
         command_id, status,
         status == "FILLED" ? TRADE_RETCODE_DONE : TRADE_RETCODE_DONE_PARTIAL,
         (long)matched_order, (long)latest_deal, position_id,
         executed_volume, NormalizeDouble(average_price, digits),
         "Recovered from broker history");
      return;
   }

   long order_state = HistoryOrderGetInteger(matched_order, ORDER_STATE);
   if(order_state == ORDER_STATE_REJECTED || order_state == ORDER_STATE_CANCELED
      || order_state == ORDER_STATE_EXPIRED)
   {
      if(previously_reported == "REJECTED")
         return;
      ReportExecutionResult(
         command_id, "REJECTED", 0, (long)matched_order, 0, 0,
         0, 0, "Broker history reports order state "
         + IntegerToString((int)order_state));
   }
   else
   {
      if(previously_reported == "PLACED")
         return;
      ReportExecutionResult(
         command_id, "PLACED", TRADE_RETCODE_PLACED, (long)matched_order,
         0, 0, 0, 0, "Recovered pending order from broker history");
   }
}

string CanonicalSymbol(string broker_symbol)
{
   string upper_symbol = broker_symbol;
   StringToUpper(upper_symbol);
   string supported_pairs[] =
      {"EURUSD","GBPUSD","USDJPY","USDCHF","AUDUSD","USDCAD",
       "NZDUSD","EURJPY","GBPJPY","EURGBP"};
   string matched_symbol = "";
   for(int i=0; i<ArraySize(supported_pairs); i++)
   {
      int first_match = StringFind(upper_symbol, supported_pairs[i]);
      if(first_match < 0)
         continue;
      if(StringFind(upper_symbol, supported_pairs[i], first_match + 1) >= 0
         || matched_symbol != "")
         return broker_symbol;
      matched_symbol = supported_pairs[i];
   }
   return matched_symbol == "" ? broker_symbol : matched_symbol;
}

string UtcTimestamp(datetime utc_time)
{
   string value = TimeToString(utc_time, TIME_DATE|TIME_SECONDS);
   StringReplace(value, ".", "-");
   StringReplace(value, " ", "T");
   return value + "Z";
}

void ReportAccount()
{
   long login = AccountInfoInteger(ACCOUNT_LOGIN);
   if(login <= 0)
   {
      Print("MT5 account is not connected.");
      return;
   }

   int trade_mode = (int)AccountInfoInteger(ACCOUNT_TRADE_MODE);
   string account_type = "UNKNOWN";
   int account_trade_mode = trade_mode;
   if(trade_mode == ACCOUNT_TRADE_MODE_DEMO)
      account_type = "DEMO";
   else if(trade_mode == ACCOUNT_TRADE_MODE_REAL)
      account_type = "LIVE";
   else if(trade_mode == ACCOUNT_TRADE_MODE_CONTEST)
      account_type = "CONTEST";

   double margin = AccountInfoDouble(ACCOUNT_MARGIN);
   double stop_out_level = AccountInfoDouble(ACCOUNT_MARGIN_SO_SO);
   int stop_out_mode = (int)AccountInfoInteger(ACCOUNT_MARGIN_SO_MODE);
   string terminal_id = ActiveTerminalIdentity;
   string json =
      "{"
      "\"accountLogin\":" + IntegerToString(login) + ","
      "\"brokerName\":\"" + JsonEscape(AccountInfoString(ACCOUNT_COMPANY)) + "\","
      "\"brokerServer\":\"" + JsonEscape(AccountInfoString(ACCOUNT_SERVER)) + "\","
      "\"currency\":\"" + JsonEscape(AccountInfoString(ACCOUNT_CURRENCY)) + "\","
      "\"balance\":" + DoubleToString(AccountInfoDouble(ACCOUNT_BALANCE), 8) + ","
      "\"equity\":" + DoubleToString(AccountInfoDouble(ACCOUNT_EQUITY), 8) + ","
      "\"margin\":" + DoubleToString(margin, 8) + ","
      "\"freeMargin\":" + DoubleToString(AccountInfoDouble(ACCOUNT_MARGIN_FREE), 8) + ","
      "\"leverage\":" + IntegerToString((int)AccountInfoInteger(ACCOUNT_LEVERAGE)) + ","
      "\"tradingAllowed\":" + (AccountInfoInteger(ACCOUNT_TRADE_ALLOWED) != 0 ? "true" : "false") + ","
      "\"tradeAllowed\":" + (AccountInfoInteger(ACCOUNT_TRADE_ALLOWED) != 0 ? "true" : "false") + ","
      "\"accountType\":\"" + account_type + "\","
      "\"accountTradeMode\":" + IntegerToString(account_trade_mode) + ","
      "\"stopOutMode\":" + IntegerToString(stop_out_mode) + ","
      "\"stopOutLevel\":" + DoubleToString(stop_out_level, 8) + ","
      "\"terminalId\":\"" + JsonEscape(terminal_id) + "\","
      "\"serverUtcOffsetSeconds\":" + IntegerToString(BrokerServerUtcOffsetSeconds()) + ","
      "\"serverTimeLocal\":\"" + JsonEscape(BrokerServerTimeLocal()) + "\","
      "\"capturedAt\":\"" + UtcTimestamp(TimeGMT()) + "\""
      "}";

   char post[];
   char result[];
   string result_headers;
   string headers = BridgeHeaders();
   StringToCharArray(json, post, 0, WHOLE_ARRAY, CP_UTF8);
   ArrayResize(post, ArraySize(post) - 1);

   ResetLastError();
   int http_code = WebRequest(
      "POST",
      BackendBaseUrl + "/api/v1/mt5/account",
      headers,
      3000,
      post,
      result,
      result_headers
   );

   if(http_code == -1)
   {
      Print("Account report failed. MT5 error: ", GetLastError());
      return;
   }
   if(http_code != 200)
      Print("Account report rejected with HTTP ", http_code, ": ", CharArrayToString(result));
}

void CheckBackend()
{
   string url = BackendBaseUrl + "/api/v1/mt5/health";
   char data[];
   char result[];
   string result_headers;
   string headers = "";
   int timeout_ms = 3000;

   ResetLastError();
   int http_code = WebRequest(
      "GET",
      url,
      headers,
      timeout_ms,
      data,
      result,
      result_headers
   );

   if(http_code == -1)
   {
      Print("Backend request failed. MT5 error: ", GetLastError(),
            ". Check that Spring Boot is running and URL is allowed in MT5 options.");
      return;
   }

   string response = CharArrayToString(result);
   if(http_code == 200)
      Print("Backend reachable (HTTP 200): ", response);
   else
      Print("Backend returned HTTP ", http_code, ": ", response);
}
