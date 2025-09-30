import java.io.*;
import java.text.DecimalFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;


public class StockTradingSimulator {

    static final DecimalFormat df = new DecimalFormat("#0.00");
    static final DateTimeFormatter dtf = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");


    static class Stock {
        final String symbol;
        final String name;
        double price;

        public Stock(String symbol, String name, double price) {
            this.symbol = symbol.toUpperCase();
            this.name = name;
            this.price = price;
        }

        @Override
        public String toString() {
            return String.format("%-6s %-20s %8s", symbol, name, df.format(price));
        }
    }

    static class Transaction {
        final LocalDateTime time;
        final String symbol;
        final int quantity;
        final double pricePerShare;
        final double total;

        public Transaction(LocalDateTime time, String symbol, int quantity, double pricePerShare) {
            this.time = time;
            this.symbol = symbol;
            this.quantity = quantity;
            this.pricePerShare = pricePerShare;
            this.total = quantity * pricePerShare;
        }

        public String toCSV() {
            return String.join(",",
                    dtf.format(time),
                    symbol,
                    Integer.toString(quantity),
                    df.format(pricePerShare),
                    df.format(total));
        }

        @Override
        public String toString() {
            String type = quantity > 0 ? "BUY " : "SELL";
            return String.format("%s | %s %4d @ %6s => %7s",
                    dtf.format(time),
                    type, Math.abs(quantity),
                    df.format(pricePerShare),
                    df.format(total));
        }
    }

    static class PortfolioSnapshot {
        final LocalDateTime time;
        final double cash;
        final double totalValue;

        public PortfolioSnapshot(LocalDateTime time, double cash, double totalValue) {
            this.time = time;
            this.cash = cash;
            this.totalValue = totalValue;
        }

        @Override
        public String toString() {
            return String.format("%s | Cash: %8s | Total Value: %8s",
                    dtf.format(time), df.format(cash), df.format(totalValue));
        }
    }

    static class Portfolio {
        double cash;
        Map<String, Integer> holdings;
        List<Transaction> history;
        List<PortfolioSnapshot> snapshots;

        public Portfolio(double initialCash) {
            this.cash = initialCash;
            this.holdings = new TreeMap<>();
            this.history = new ArrayList<>();
            this.snapshots = new ArrayList<>();
            
            takeSnapshot();
        }

        public int getShares(String symbol) {
            return holdings.getOrDefault(symbol.toUpperCase(), 0);
        }

        public void addShares(String symbol, int qty) {
            symbol = symbol.toUpperCase();
            holdings.put(symbol, getShares(symbol) + qty);
            if (holdings.get(symbol) == 0) holdings.remove(symbol);
        }

        public void recordTransaction(Transaction tx) {
            history.add(tx);
        }
        public void takeSnapshot() {
            snapshots.add(new PortfolioSnapshot(LocalDateTime.now(), cash, cash));
        }

        public double portfolioMarketValue(Market market) {
            double v = cash;
            for (Map.Entry<String, Integer> e : holdings.entrySet()) {
                Stock s = market.getStock(e.getKey());
                if (s != null) v += s.price * e.getValue();
            }
            return v;
        }

        public void saveToFile(String filename) throws IOException {
            try (PrintWriter out = new PrintWriter(new FileWriter(filename))) {
                out.println("{");
                out.println("  \"cash\": " + cash + ",");
                out.println("  \"holdings\": {");
                int i = 0;
                for (Map.Entry<String, Integer> e : holdings.entrySet()) {
                    out.printf("    \"%s\": %d%s\n", e.getKey(), e.getValue(), (++i == holdings.size()) ? "" : ",");
                }
                out.println("  },");
                out.println("  \"history\": [");
                for (int j = 0; j < history.size(); j++) {
                    Transaction t = history.get(j);
                    out.printf("    {\"time\":\"%s\",\"symbol\":\"%s\",\"qty\":%d,\"price\":%s}%s\n",
                            dtf.format(t.time), t.symbol, t.quantity, df.format(t.pricePerShare), (j == history.size()-1) ? "" : ",");
                }
                out.println("  ]");
                out.println("}");
            }
        }
        public static Portfolio loadFromFile(String filename, double defaultCash) throws IOException {
            Portfolio p = new Portfolio(defaultCash);
            p.holdings.clear();
            p.history.clear();
            p.snapshots.clear(); 

            try (BufferedReader br = new BufferedReader(new FileReader(filename))) {
                String line;
                boolean inHoldings = false;
                boolean inHistory = false;
                while ((line = br.readLine()) != null) {
                    line = line.trim();
                    if (line.startsWith("\"cash\"")) {
                        String[] parts = line.split(":");
                        if (parts.length > 1) {
                            String val = parts[1].replaceAll("[,\\s\"]", "");
                            if (!val.isEmpty()) {
                                p.cash = Double.parseDouble(val);
                            }
                        }
                    } else if (line.startsWith("\"holdings\"")) {
                        inHoldings = true;
                    } else if (inHoldings) {
                        if (line.startsWith("}")) inHoldings = false;
                        else {
                            
                            String cleaned = line.replace("\"", "").replace(",", "").trim();
                            String[] parts = cleaned.split(":");
                            if (parts.length >= 2) {
                                String sym = parts[0].trim();
                                int q = Integer.parseInt(parts[1].trim());
                                p.holdings.put(sym.toUpperCase(), q);
                            }
                        }
                    } else if (line.startsWith("\"history\"")) {
                        inHistory = true;
                    } else if (inHistory) {
                        if (line.startsWith("]")) inHistory = false;
                        else {
                            String trimmed = line;
                        
                            trimmed = trimmed.replaceFirst("^,", "").trim();
                            if (trimmed.startsWith("{")) trimmed = trimmed.substring(1);
                            if (trimmed.endsWith("},")) trimmed = trimmed.substring(0, trimmed.length() - 2);
                            else if (trimmed.endsWith("}")) trimmed = trimmed.substring(0, trimmed.length() - 1);
                            try {
                                String timeVal = extractJsonStringValue(trimmed, "time");
                                String symbolVal = extractJsonStringValue(trimmed, "symbol");
                                String qtyVal = extractJsonNumericValue(trimmed, "qty");
                                String priceVal = extractJsonNumericValue(trimmed, "price");

                                if (timeVal != null && symbolVal != null && qtyVal != null && priceVal != null) {
                                    LocalDateTime time = LocalDateTime.parse(timeVal, dtf);
                                    int qty = Integer.parseInt(qtyVal);
                                    double price = Double.parseDouble(priceVal);
                                    Transaction t = new Transaction(time, symbolVal.toUpperCase(), qty, price);
                                    p.history.add(t);
                                }
                            } catch (Exception ex) {
                               
                            }
                        }
                    }
                }
            }
            return p;
        }
        private static String extractJsonStringValue(String source, String key) {
            String pattern = "\"" + key + "\":\"";
            int idx = source.indexOf(pattern);
            if (idx < 0) return null;
            int start = idx + pattern.length();
            int end = source.indexOf("\"", start);
            if (end < 0) return null;
            return source.substring(start, end);
        }

        private static String extractJsonNumericValue(String source, String key) {
            String pattern = "\"" + key + "\":";
            int idx = source.indexOf(pattern);
            if (idx < 0) return null;
            int start = idx + pattern.length();
            
            int end = start;
            while (end < source.length() && (Character.isDigit(source.charAt(end)) || source.charAt(end) == '.' || source.charAt(end) == '-' )) end++;
            if (end == start) return null;
            return source.substring(start, end);
        }
    }


    static class Market {
        Map<String, Stock> stocks;
        Random rnd;

        public Market() {
            stocks = new TreeMap<>();
            rnd = new Random();
        }

        public void addStock(Stock s) {
            stocks.put(s.symbol, s);
        }

        public Stock getStock(String symbol) {
            if (symbol == null) return null;
            return stocks.get(symbol.toUpperCase());
        }

        public List<Stock> listStocks() {
            return new ArrayList<>(stocks.values());
        }


        public void tick() {
            for (Stock s : stocks.values()) {
                double pct = (rnd.nextGaussian() * 0.01) + (rnd.nextDouble() - 0.5) * 0.02; 

                double vol = 0.02;
                double multiplier = 1.0 + pct * vol * 5; 
                if (multiplier <= 0) multiplier = 0.01;
                double newPrice = s.price * multiplier;
                
                if (rnd.nextDouble() < 0.01) {
                    newPrice = s.price * (1 + (rnd.nextDouble() - 0.5) * 0.2); 
                }
                
                if (newPrice < 0.01) newPrice = 0.01;
                s.price = Math.round(newPrice * 100.0) / 100.0;
            }
        }
    }
    static class Trader {
        final String name;
        final Portfolio portfolio;

        public Trader(String name, double initialCash) {
            this.name = name;
            this.portfolio = new Portfolio(initialCash);
        }

        public boolean buy(Market market, String sym, int qty) {
            Stock s = market.getStock(sym);
            if (s == null) {
                System.out.println("Stock not found: " + sym);
                return false;
            }
            if (qty <= 0) {
                System.out.println("Quantity must be positive.");
                return false;
            }
            double cost = qty * s.price;
            if (cost > portfolio.cash + 1e-9) {
                System.out.println("Insufficient cash. Need " + df.format(cost) + " but have " + df.format(portfolio.cash));
                return false;
            }
            portfolio.cash -= cost;
            portfolio.addShares(s.symbol, qty);
            Transaction tx = new Transaction(LocalDateTime.now(), s.symbol, qty, s.price);
            portfolio.recordTransaction(tx);
            System.out.println("Bought " + qty + " " + s.symbol + " @ " + df.format(s.price));
            return true;
        }

        public boolean sell(Market market, String sym, int qty) {
            Stock s = market.getStock(sym);
            if (s == null) {
                System.out.println("Stock not found: " + sym);
                return false;
            }
            if (qty <= 0) {
                System.out.println("Quantity must be positive.");
                return false;
            }
            int have = portfolio.getShares(s.symbol);
            if (qty > have) {
                System.out.println("Insufficient shares. You have " + have);
                return false;
            }
            double proceeds = qty * s.price;
            portfolio.cash += proceeds;
            portfolio.addShares(s.symbol, -qty);
            Transaction tx = new Transaction(LocalDateTime.now(), s.symbol, -qty, s.price);
            portfolio.recordTransaction(tx);
            System.out.println("Sold " + qty + " " + s.symbol + " @ " + df.format(s.price));
            return true;
        }
        public void takeSnapshot(Market market) {
            double total = portfolio.portfolioMarketValue(market);
            portfolio.snapshots.add(new PortfolioSnapshot(LocalDateTime.now(), portfolio.cash, total));
        }
    }
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        Market market = buildSampleMarket();
        System.out.println("Welcome to the simple Stock Trading Simulator (demo).");
        System.out.print("Enter your name: ");
        String name = sc.nextLine().trim();
        if (name.isEmpty()) name = "Trader";
        Trader trader = new Trader(name, 10000.0);
        trader.takeSnapshot(market);

        boolean running = true;
        while (running) {
            printMenu();
            System.out.print("Choice> ");
            String choice = sc.nextLine().trim();
            switch (choice) {
                case "1": 
                    showMarket(market);
                    break;
                case "2": 
                    doBuy(sc, market, trader);
                    break;
                case "3": 
                    doSell(sc, market, trader);
                    break;
                case "4": 
                    showPortfolio(market, trader);
                    break;
                case "5": 
                    showHistory(trader);
                    break;
                case "6": 
                    market.tick();
                    System.out.println("Market advanced one tick.");
                    trader.takeSnapshot(market);
                    break;
                case "7": 
                    simulateTicks(sc, market, trader);
                    break;
                case "8": 
                    savePortfolio(sc, trader);
                    break;
                case "9": 
                    loadPortfolio(sc, trader);
                    break;
                case "0":
                    running = false;
                    break;
                default:
                    System.out.println("Unknown option.");
            }
        }
        System.out.println("Goodbye!");
        sc.close();
    }

    static void printMenu() {
        System.out.println("\n--- MENU ---");
        System.out.println("1) Show market data");
        System.out.println("2) Buy stock");
        System.out.println("3) Sell stock");
        System.out.println("4) Show portfolio & performance");
        System.out.println("5) Show transaction history");
        System.out.println("6) Advance market by 1 tick");
        System.out.println("7) Simulate N ticks");
        System.out.println("8) Save portfolio to file");
        System.out.println("9) Load portfolio from file");
        System.out.println("0) Exit");
    }

    static Market buildSampleMarket() {
        Market m = new Market();
        m.addStock(new Stock("AAPL", "Apple Inc.", 172.30));
        m.addStock(new Stock("GOOG", "Alphabet Inc.", 134.50));
        m.addStock(new Stock("TSLA", "Tesla, Inc.", 285.40));
        m.addStock(new Stock("MSFT", "Microsoft Corp.", 330.10));
        m.addStock(new Stock("INFY", "Infosys Ltd", 18.75));
        m.addStock(new Stock("RELI", "Reliance Ind.", 18.60));
        m.addStock(new Stock("AMZN", "Amazon.com Inc.", 142.12));
        return m;
    }

    static void showMarket(Market market) {
        System.out.println("\nSymbol  Name                 Price");
        System.out.println("------  -------------------- -------");
        for (Stock s : market.listStocks()) {
            System.out.println(s);
        }
    }

    static void doBuy(Scanner sc, Market market, Trader trader) {
        System.out.print("Enter symbol to BUY: ");
        String sym = sc.nextLine().trim().toUpperCase();
        Stock s = market.getStock(sym);
        if (s == null) {
            System.out.println("No such stock.");
            return;
        }
        System.out.println("Current price: " + df.format(s.price));
        System.out.print("Quantity: ");
        int qty = parseIntSafe(sc.nextLine().trim());
        if (qty <= 0) {
            System.out.println("Invalid qty.");
            return;
        }
        trader.buy(market, sym, qty);
        trader.takeSnapshot(market);
    }

    static void doSell(Scanner sc, Market market, Trader trader) {
        System.out.print("Enter symbol to SELL: ");
        String sym = sc.nextLine().trim().toUpperCase();
        Stock s = market.getStock(sym);
        if (s == null) {
            System.out.println("No such stock.");
            return;
        }
        int have = trader.portfolio.getShares(sym);
        System.out.println("You have: " + have + " shares. Current price: " + df.format(s.price));
        System.out.print("Quantity: ");
        int qty = parseIntSafe(sc.nextLine().trim());
        if (qty <= 0) {
            System.out.println("Invalid qty.");
            return;
        }
        trader.sell(market, sym, qty);
        trader.takeSnapshot(market);
    }

    static void showPortfolio(Market market, Trader trader) {
        System.out.println("\n--- Portfolio for " + trader.name + " ---");
        System.out.println("Cash: " + df.format(trader.portfolio.cash));
        System.out.println("Holdings:");
        if (trader.portfolio.holdings.isEmpty()) {
            System.out.println("  (none)");
        } else {
            System.out.println("Symbol  Shares   Price    Value");
            for (Map.Entry<String, Integer> e : trader.portfolio.holdings.entrySet()) {
                Stock s = market.getStock(e.getKey());
                double price = s != null ? s.price : 0.0;
                double value = price * e.getValue();
                System.out.printf("%-6s  %6d  %7s  %8s\n", e.getKey(), e.getValue(), df.format(price), df.format(value));
            }
        }
        double total = trader.portfolio.portfolioMarketValue(market);
        System.out.println("Total portfolio value (cash + holdings): " + df.format(total));
        if (!trader.portfolio.snapshots.isEmpty()) {
            PortfolioSnapshot first = trader.portfolio.snapshots.get(0);
            PortfolioSnapshot last = trader.portfolio.snapshots.get(trader.portfolio.snapshots.size()-1);
            double start = first.totalValue;
            double now = last.totalValue;
            double pct = (now - start) / start * 100.0;
            System.out.println("Performance since start: " + df.format(pct) + "% (start " + df.format(start) + " -> now " + df.format(now) + ")");
        }
    }

    static void showHistory(Trader trader) {
        System.out.println("\n--- Transaction History ---");
        if (trader.portfolio.history.isEmpty()) System.out.println("(none)");
        else {
            for (Transaction t : trader.portfolio.history) System.out.println(t);
        }
        System.out.println("\n--- Snapshots ---");
        if (trader.portfolio.snapshots.isEmpty()) System.out.println("(none)");
        else {
            for (PortfolioSnapshot s : trader.portfolio.snapshots) System.out.println(s);
        }
    }

    static void simulateTicks(Scanner sc, Market market, Trader trader) {
        System.out.print("Number of ticks to simulate: ");
        int n = parseIntSafe(sc.nextLine().trim());
        if (n <= 0) {
            System.out.println("Invalid number.");
            return;
        }
        for (int i = 0; i < n; i++) {
            market.tick();
            trader.takeSnapshot(market);
        }
        System.out.println("Simulated " + n + " ticks.");
    }

    static void savePortfolio(Scanner sc, Trader trader) {
        System.out.print("Filename to save (e.g. my_portfolio.json): ");
        String fn = sc.nextLine().trim();
        if (fn.isEmpty()) {
            System.out.println("Cancelled.");
            return;
        }
        try {
            trader.portfolio.saveToFile(fn);
            System.out.println("Saved to " + fn);
        } catch (IOException ex) {
            System.out.println("Error saving: " + ex.getMessage());
        }
    }

    static void loadPortfolio(Scanner sc, Trader trader) {
        System.out.print("Filename to load: ");
        String fn = sc.nextLine().trim();
        if (fn.isEmpty()) {
            System.out.println("Cancelled.");
            return;
        }
        try {
        
            Portfolio p = Portfolio.loadFromFile(fn, trader.portfolio.cash);
            trader.portfolio.cash = p.cash;
            trader.portfolio.holdings = p.holdings;
            trader.portfolio.history = p.history;
            trader.portfolio.snapshots = p.snapshots;
            System.out.println("Loaded from " + fn);
        } catch (IOException ex) {
            System.out.println("Error loading: " + ex.getMessage());
        }
    }

    static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return -1;
        }
    }
}