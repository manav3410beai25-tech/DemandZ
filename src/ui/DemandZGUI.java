package ui;

import config.DatabaseConfig;
import dao.AnalyticsDAO;
import dao.ProductDAO;
import dao.SalesDAO;
import database.DatabaseConnection;
import model.AnalyticsReport;
import model.Prediction;
import model.Product;
import model.ReorderRecommendation;
import model.Sale;
import service.AnalyticsService;
import service.PredictionService;
import service.ProductService;
import service.ReorderService;
import service.SalesService;
import storage.FileStorage;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableRowSorter;
import javax.swing.RowFilter;
import java.awt.*;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import java.util.stream.Collectors;

/** Swing inventory interface for DemandZ. Storage stays in the existing services or CSV files. */
public class DemandZGUI extends JFrame {
    private static final Color FOREST = new Color(25, 58, 47);
    private static final Color FOREST_LIGHT = new Color(39, 78, 63);
    private static final Color ORANGE = new Color(225, 119, 54);
    private static final Color CANVAS = new Color(247, 246, 241);
    private static final Color INK = new Color(39, 48, 43);
    private static final Color MUTED = new Color(112, 122, 115);
    private static final Color LINE = new Color(228, 230, 224);
    private static final Color WHITE = Color.WHITE;

    private boolean isMySqlMode;
    private ProductService productService;
    private SalesService salesService;
    private PredictionService predictionService;
    private ReorderService reorderService;
    private AnalyticsService analyticsService;
    private FileStorage fileStorage;
    private final List<Product> csvProducts = new ArrayList<>();
    private final List<Sale> csvSales = new ArrayList<>();

    private DefaultTableModel productModel;
    private DefaultTableModel salesModel;
    private JTable productTable;
    private JTable salesTable;
    private JLabel statusLabel;
    private JLabel modeLabel;
    private JLabel pageTitle;
    private JPanel content;
    private CardLayout screenLayout;
    private JPanel screens;
    private final Map<String, JButton> navButtons = new LinkedHashMap<>();
    private final Map<String, JLabel> dashboardValues = new HashMap<>();
    private JTextField productSearch;
    private JTextField salesSearch;
    private JLabel productState;
    private JLabel salesState;
    private JLabel predictionState;
    private JLabel reorderState;
    private DefaultTableModel reorderModel;
    private JPanel reorderToolbar;
    private JCheckBox reorderNeedsAttention;

    public DemandZGUI() {
        initStorage();
        initUI();
        refreshProducts();
        refreshSales();
        refreshDashboard();
    }

    private void initStorage() {
        try {
            Path configPath = Path.of("config", "db.properties");
            if (Files.exists(configPath)) {
                DatabaseConnection conn = new DatabaseConnection(DatabaseConfig.load(configPath));
                conn.checkRequiredTables();
                attachDatabase(conn);
                return;
            }
        } catch (Exception ex) {
            System.err.println("MySQL unavailable; using CSV mode: " + ex.getMessage());
        }
        isMySqlMode = false;
        try {
            fileStorage = new FileStorage(Path.of("data"));
            csvProducts.addAll(fileStorage.loadProducts());
            Set<String> ids = csvProducts.stream().map(Product::getProductId).collect(Collectors.toSet());
            csvSales.addAll(fileStorage.loadSales(ids));
        } catch (Exception ex) {
            System.err.println("Could not load initial CSV files: " + ex.getMessage());
        }
    }

    private void attachDatabase(DatabaseConnection conn) {
        ProductDAO pDao = new ProductDAO(conn);
        SalesDAO sDao = new SalesDAO(conn);
        AnalyticsDAO aDao = new AnalyticsDAO(conn);
        productService = new ProductService(pDao);
        salesService = new SalesService(productService, sDao, conn);
        predictionService = new PredictionService(productService, salesService);
        reorderService = new ReorderService(productService, predictionService);
        analyticsService = new AnalyticsService(aDao);
        isMySqlMode = true;
    }

    private void initUI() {
        setTitle("DemandX | Inventory Management");
        setMinimumSize(new Dimension(980, 650));
        setSize(1200, 780);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        getContentPane().setBackground(CANVAS);
        setLayout(new BorderLayout());

        JPanel sidebar = new JPanel();
        sidebar.setBackground(FOREST);
        sidebar.setPreferredSize(new Dimension(224, 0));
        sidebar.setBorder(new EmptyBorder(24, 16, 18, 16));
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        JLabel brand = new JLabel("DemandX");
        brand.setFont(new Font("SansSerif", Font.BOLD, 24));
        brand.setForeground(WHITE);
        brand.setAlignmentX(Component.LEFT_ALIGNMENT);
        sidebar.add(brand);
        JLabel subbrand = new JLabel("INVENTORY MANAGEMENT");
        subbrand.setFont(new Font("SansSerif", Font.BOLD, 9));
        subbrand.setForeground(new Color(181, 205, 190));
        subbrand.setBorder(new EmptyBorder(5, 1, 30, 0));
        subbrand.setAlignmentX(Component.LEFT_ALIGNMENT);
        sidebar.add(subbrand);

        addNav(sidebar, "Dashboard", "⌂");
        addNav(sidebar, "Products", "▦");
        addNav(sidebar, "Sales", "↗");
        addNav(sidebar, "Predictions", "⌁");
        addNav(sidebar, "Reorder", "↻");
        addNav(sidebar, "Analytics", "▤");
        sidebar.add(Box.createVerticalGlue());
        JButton setup = new JButton("⚙  MySQL Setup");
        styleNav(setup, false);
        setup.setAlignmentX(Component.LEFT_ALIGNMENT);
        setup.addActionListener(e -> showDatabaseConfigDialog());
        sidebar.add(setup);
        add(sidebar, BorderLayout.WEST);

        JPanel workspace = new JPanel(new BorderLayout());
        workspace.setBackground(CANVAS);
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.setBorder(new EmptyBorder(22, 30, 12, 30));
        pageTitle = new JLabel("Dashboard");
        pageTitle.setFont(new Font("SansSerif", Font.BOLD, 25));
        pageTitle.setForeground(INK);
        top.add(pageTitle, BorderLayout.WEST);
        JPanel status = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 2));
        status.setOpaque(false);
        statusLabel = new JLabel("Ready");
        statusLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));
        statusLabel.setForeground(MUTED);
        modeLabel = new JLabel();
        modeLabel.setOpaque(true);
        modeLabel.setBorder(new EmptyBorder(6, 10, 6, 10));
        modeLabel.setFont(new Font("SansSerif", Font.BOLD, 11));
        updateModeBadge();
        status.add(statusLabel);
        status.add(modeLabel);
        top.add(status, BorderLayout.EAST);
        workspace.add(top, BorderLayout.NORTH);

        screenLayout = new CardLayout();
        screens = new JPanel(screenLayout);
        screens.setOpaque(false);
        screens.setBorder(new EmptyBorder(8, 30, 24, 30));
        screens.add(createDashboard(), "Dashboard");
        screens.add(createProducts(), "Products");
        screens.add(createSales(), "Sales");
        screens.add(createPredictions(), "Predictions");
        screens.add(createReorders(), "Reorder");
        screens.add(createAnalytics(), "Analytics");
        workspace.add(screens, BorderLayout.CENTER);
        add(workspace, BorderLayout.CENTER);
        showScreen("Dashboard");
    }

    private void addNav(JPanel sidebar, String label, String icon) {
        JButton button = new JButton(icon + "   " + label);
        styleNav(button, false);
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.addActionListener(e -> showScreen(label));
        navButtons.put(label, button);
        sidebar.add(button);
        sidebar.add(Box.createVerticalStrut(5));
    }

    private void styleNav(JButton button, boolean selected) {
        button.setUI(new BasicButtonUI());
        button.setFont(new Font("SansSerif", Font.BOLD, 14));
        button.setForeground(WHITE);
        button.setBackground(selected ? FOREST_LIGHT : FOREST);
        button.setOpaque(true);
        button.setContentAreaFilled(true);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setBorder(new EmptyBorder(12, 12, 12, 8));
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private void showScreen(String name) {
        screenLayout.show(screens, name);
        pageTitle.setText(name.equals("Reorder") ? "Reorder Recommendations" : name);
        navButtons.forEach((key, button) -> styleNav(button, key.equals(name)));
        if (name.equals("Predictions")) loadPredictionTable(30);
        if (name.equals("Reorder")) loadReorderTable(30);
        if (name.equals("Analytics")) loadAnalytics();
    }

    private JPanel createDashboard() {
        JPanel page = new JPanel(new BorderLayout(0, 18));
        page.setOpaque(false);
        JPanel intro = new JPanel(new BorderLayout()); intro.setOpaque(false);
        JLabel heading = new JLabel("Inventory at a glance");
        heading.setFont(new Font("SansSerif", Font.BOLD, 19)); heading.setForeground(INK);
        JLabel hint = new JLabel("A live summary of your current catalog and stock position.");
        hint.setFont(new Font("SansSerif", Font.PLAIN, 13)); hint.setForeground(MUTED);
        JPanel titles = new JPanel(); titles.setOpaque(false); titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        titles.add(heading); titles.add(Box.createVerticalStrut(5)); titles.add(hint);
        intro.add(titles, BorderLayout.WEST);
        JButton refresh = secondaryButton("Refresh data"); refresh.addActionListener(e -> refreshAll());
        intro.add(refresh, BorderLayout.EAST);
        page.add(intro, BorderLayout.NORTH);

        JPanel cards = new JPanel(new GridLayout(1, 4, 14, 0)); cards.setOpaque(false);
        addMetric(cards, "TOTAL PRODUCTS", "products", "Across your catalog", new Color(54, 111, 83));
        addMetric(cards, "TOTAL STOCK", "stock", "Units currently on hand", new Color(56, 116, 132));
        addMetric(cards, "LOW STOCK", "low", "At or below minimum level", new Color(209, 137, 52));
        addMetric(cards, "REORDER ALERTS", "alerts", "Products needing attention", ORANGE);

        JPanel lower = new JPanel(new GridLayout(1, 2, 14, 0)); lower.setOpaque(false);
        JPanel quick = cardPanel(); quick.setLayout(new BorderLayout(0, 8));
        quick.add(sectionTitle("Quick actions"), BorderLayout.NORTH);
        JPanel actions = new JPanel(new GridLayout(1, 2, 10, 0)); actions.setOpaque(false);
        JButton products = primaryButton("＋  Add product"); products.addActionListener(e -> showAddProductDialog());
        JButton sale = secondaryButton("＋  Record sale"); sale.addActionListener(e -> showRecordSaleDialog());
        actions.add(products); actions.add(sale); quick.add(actions, BorderLayout.CENTER);
        JPanel summary = cardPanel(); summary.setLayout(new BorderLayout(0, 8));
        summary.add(sectionTitle("Storage status"), BorderLayout.NORTH);
        JLabel modeInfo = new JLabel(isMySqlMode ? "Connected to your MySQL inventory." : "Working locally with CSV files.");
        modeInfo.setFont(new Font("SansSerif", Font.PLAIN, 13)); modeInfo.setForeground(MUTED);
        summary.add(modeInfo, BorderLayout.CENTER);
        lower.add(quick); lower.add(summary);
        JPanel center = new JPanel(new BorderLayout(0, 18)); center.setOpaque(false);
        center.add(cards, BorderLayout.NORTH); center.add(lower, BorderLayout.CENTER);
        page.add(center, BorderLayout.CENTER);
        return page;
    }

    private void addMetric(JPanel parent, String label, String key, String note, Color accent) {
        JPanel card = cardPanel(); card.setLayout(new BorderLayout(0, 10));
        JPanel top = new JPanel(new BorderLayout()); top.setOpaque(false);
        JLabel title = new JLabel(label); title.setFont(new Font("SansSerif", Font.BOLD, 10)); title.setForeground(MUTED);
        JLabel dot = new JLabel("●"); dot.setForeground(accent); top.add(title, BorderLayout.WEST); top.add(dot, BorderLayout.EAST);
        JLabel value = new JLabel("—"); value.setFont(new Font("SansSerif", Font.BOLD, 29)); value.setForeground(INK);
        JLabel foot = new JLabel(note); foot.setFont(new Font("SansSerif", Font.PLAIN, 11)); foot.setForeground(MUTED);
        card.add(top, BorderLayout.NORTH); card.add(value, BorderLayout.CENTER); card.add(foot, BorderLayout.SOUTH);
        dashboardValues.put(key, value); parent.add(card);
    }

    private JPanel createProducts() {
        JPanel page = new JPanel(new BorderLayout(0, 14)); page.setOpaque(false);
        JPanel toolbar = new JPanel(new BorderLayout(10, 0)); toolbar.setOpaque(false);
        productSearch = searchField("Search by ID, name, category or supplier"); toolbar.add(productSearch, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0)); actions.setOpaque(false);
        JButton add = primaryButton("＋ Add product"); add.addActionListener(e -> showAddProductDialog());
        JButton edit = secondaryButton("Edit"); edit.addActionListener(e -> editSelectedProduct());
        JButton delete = secondaryButton("Delete"); delete.addActionListener(e -> deleteSelectedProduct());
        JButton refresh = secondaryButton("Refresh"); refresh.addActionListener(e -> refreshProducts());
        actions.add(add); actions.add(edit); actions.add(delete); actions.add(refresh); toolbar.add(actions, BorderLayout.EAST);
        page.add(toolbar, BorderLayout.NORTH);
        productModel = model("ID", "Product", "Category", "Stock", "Min. stock", "Unit price", "Supplier", "Lead days");
        productTable = styledTable(productModel); installSearch(productSearch, productTable);
        JPanel tableCard = cardPanel(); tableCard.setLayout(new BorderLayout());
        tableCard.add(new JScrollPane(productTable), BorderLayout.CENTER);
        productState = stateLabel("Loading products…"); tableCard.add(productState, BorderLayout.SOUTH);
        page.add(tableCard, BorderLayout.CENTER);
        return page;
    }

    private JPanel createSales() {
        JPanel page = new JPanel(new BorderLayout(0, 14)); page.setOpaque(false);
        JPanel toolbar = new JPanel(new BorderLayout(10, 0)); toolbar.setOpaque(false);
        salesSearch = searchField("Search by sale ID or product ID"); toolbar.add(salesSearch, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0)); actions.setOpaque(false);
        JButton record = primaryButton("＋ Record sale"); record.addActionListener(e -> showRecordSaleDialog());
        JButton refresh = secondaryButton("Refresh"); refresh.addActionListener(e -> refreshSales());
        actions.add(record); actions.add(refresh); toolbar.add(actions, BorderLayout.EAST);
        page.add(toolbar, BorderLayout.NORTH);
        salesModel = model("Sale ID", "Product ID", "Quantity", "Sale date");
        salesTable = styledTable(salesModel); installSearch(salesSearch, salesTable);
        JPanel tableCard = cardPanel(); tableCard.setLayout(new BorderLayout());
        tableCard.add(new JScrollPane(salesTable), BorderLayout.CENTER);
        salesState = stateLabel("Loading sales…"); tableCard.add(salesState, BorderLayout.SOUTH);
        page.add(tableCard, BorderLayout.CENTER);
        return page;
    }

    private JPanel createPredictions() {
        JPanel page = new JPanel(new BorderLayout(0, 14)); page.setOpaque(false);
        JPanel toolbar = analysisToolbar("Demand estimates and stockout risk");
        page.add(toolbar, BorderLayout.NORTH);
        DefaultTableModel model = model("ID", "Product", "Stock", "Units sold", "Avg / day", "Days left", "Risk");
        JTable table = styledTable(model); predictionState = stateLabel("Run an analysis to view predictions."); page.add(tableCard(table, predictionState), BorderLayout.CENTER);
        toolbar.putClientProperty("model", model);
        wireAnalysisToolbar(toolbar, false);
        return page;
    }

    private JPanel createReorders() {
        JPanel page = new JPanel(new BorderLayout(0, 14)); page.setOpaque(false);
        JPanel toolbar = analysisToolbar("Suggested quantities based on recent demand");
        reorderToolbar = toolbar;
        ((JButton) toolbar.getClientProperty("run")).setText("Refresh");
        JCheckBox urgentOnly = new JCheckBox("Needs attention only"); urgentOnly.setOpaque(false); urgentOnly.setForeground(INK); urgentOnly.setFont(new Font("SansSerif", Font.BOLD, 12));
        reorderNeedsAttention = urgentOnly;
        toolbar.add(urgentOnly, BorderLayout.EAST);
        reorderModel = model("ID", "Product", "Stock", "Avg / day", "Lead days", "Safety stock", "Reorder point", "Target stock", "Suggested order", "Days left", "Status");
        JTable table = styledTable(reorderModel); reorderState = stateLabel("Loading recommendations…"); page.add(tableCard(table, reorderState), BorderLayout.CENTER);
        urgentOnly.addActionListener(e -> loadReorderTable(selectedDays(reorderToolbar)));
        ((JButton) toolbar.getClientProperty("run")).addActionListener(e -> refreshReorderData());
        return page;
    }

    private void wireAnalysisToolbar(JPanel toolbar, boolean reorder) {
        JButton run = (JButton) toolbar.getClientProperty("run");
        run.addActionListener(e -> {
            int days = selectedDays(toolbar);
            if (reorder) loadReorderTable(days); else loadPredictionTable(days);
        });
    }

    private int selectedDays(JPanel toolbar) {
        return (Integer) ((JComboBox<?>) toolbar.getClientProperty("days")).getSelectedItem();
    }

    private JPanel analysisToolbar(String description) {
        JPanel bar = new JPanel(new BorderLayout(10, 0)); bar.setOpaque(false);
        JLabel label = new JLabel(description); label.setFont(new Font("SansSerif", Font.PLAIN, 13)); label.setForeground(MUTED);
        bar.add(label, BorderLayout.WEST);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0)); controls.setOpaque(false);
        JLabel daysLabel = new JLabel("Period"); daysLabel.setForeground(MUTED);
        JComboBox<Integer> days = new JComboBox<>(new Integer[]{7, 30, 90}); days.setSelectedItem(30);
        days.setFont(new Font("SansSerif", Font.BOLD, 12));
        days.setForeground(INK);
        days.setBackground(WHITE);
        JButton run = primaryButton("Update");
        controls.add(daysLabel); controls.add(days); controls.add(run); bar.add(controls, BorderLayout.CENTER);
        bar.putClientProperty("days", days); bar.putClientProperty("run", run);
        return bar;
    }

    private JPanel createAnalytics() {
        JPanel page = new JPanel(new BorderLayout(0, 14)); page.setOpaque(false);
        JPanel header = new JPanel(new BorderLayout()); header.setOpaque(false);
        JLabel desc = new JLabel("Inventory and sales summary calculated from your current data."); desc.setFont(new Font("SansSerif", Font.PLAIN, 13)); desc.setForeground(MUTED);
        JButton refresh = secondaryButton("Generate report"); refresh.addActionListener(e -> loadAnalytics());
        header.add(desc, BorderLayout.WEST); header.add(refresh, BorderLayout.EAST); page.add(header, BorderLayout.NORTH);
        JTextArea report = new JTextArea(); report.setEditable(false); report.setFont(new Font("Monospaced", Font.PLAIN, 13)); report.setForeground(INK); report.setBackground(WHITE); report.setBorder(new EmptyBorder(18, 18, 18, 18));
        JScrollPane scroll = new JScrollPane(report); scroll.setBorder(BorderFactory.createLineBorder(LINE));
        JPanel card = cardPanel(); card.setLayout(new BorderLayout()); card.add(scroll, BorderLayout.CENTER); card.putClientProperty("report", report);
        page.add(card, BorderLayout.CENTER); page.putClientProperty("analyticsCard", card);
        return page;
    }

    private JPanel tableCard(JTable table) {
        JPanel card = cardPanel(); card.setLayout(new BorderLayout()); card.add(new JScrollPane(table), BorderLayout.CENTER);
        JLabel state = stateLabel("Ready"); card.add(state, BorderLayout.SOUTH); return card;
    }

    private JPanel tableCard(JTable table, JLabel state) {
        JPanel card = cardPanel(); card.setLayout(new BorderLayout()); card.add(new JScrollPane(table), BorderLayout.CENTER);
        card.add(state, BorderLayout.SOUTH); return card;
    }

    private void loadPredictionTable(int days) {
        JPanel page = (JPanel) screens.getComponent(3);
        JPanel bar = (JPanel) page.getComponent(0);
        DefaultTableModel model = (DefaultTableModel) bar.getClientProperty("model");
        model.setRowCount(0);
        predictionState.setText("Loading predictions…");
        try {
            List<Prediction> rows;
            if (isMySqlMode && predictionService != null) rows = predictionService.getRankedPredictions(days);
            else rows = getProducts().stream().map(p -> csvPrediction(p, days)).sorted(Comparator.comparingInt(p -> p.getRiskLevel().ordinal())).toList();
            for (Prediction p : rows) model.addRow(new Object[]{p.getProductId(), p.getProductName(), p.getCurrentStock(), p.getTotalUnitsSold(), fmt(p.getAverageDailySales()), fmt(p.getDaysUntilStockout()), p.getRiskLevel()});
            predictionState.setText(rows.isEmpty() ? "No products available to analyze." : rows.size() + " products · " + days + " day analysis");
            statusLabel.setText(rows.isEmpty() ? "No products available for prediction." : "Predictions updated.");
        } catch (Exception ex) { predictionState.setText("Could not load predictions: " + ex.getMessage()); showDataError("Could not load predictions", ex); }
    }

    private void loadReorderTable(int days) {
        DefaultTableModel model = reorderModel;
        if (model == null || reorderState == null) return;
        model.setRowCount(0);
        JCheckBox urgent = reorderNeedsAttention;
        reorderState.setText("Loading recommendations…");
        try {
            List<ReorderRecommendation> rows;
            if (isMySqlMode && reorderService != null) rows = reorderService.getRankedRecommendations(days);
            else rows = getProducts().stream().map(p -> csvRecommendation(p, days)).sorted(Comparator.comparingInt(r -> switch (r.getStatus()) { case ORDER_NOW -> 0; case NO_DATA -> 1; case SUFFICIENT_STOCK -> 2; })).toList();
            for (ReorderRecommendation r : rows) {
                if (urgent.isSelected() && !r.needsImmediateAttention()) continue;
                model.addRow(new Object[]{r.getProductId(), r.getProductName(), r.getCurrentStock(),
                        fmt(r.getAverageDailySales()), r.getSupplierLeadTimeDays(), fmt(r.getSafetyStock()),
                        fmt(r.getReorderPoint()), fmt(r.getTargetStock()),
                        r.getSuggestedOrderQuantity() == null ? "—" : r.getSuggestedOrderQuantity(),
                        fmt(r.getEstimatedDaysUntilStockout()), r.getStatus()});
            }
            reorderState.setText(rows.isEmpty() ? "No products available for recommendations."
                    : model.getRowCount() == 0 && urgent.isSelected() ? "No products currently need attention."
                    : model.getRowCount() + " of " + rows.size() + " products · " + days + " day analysis");
            statusLabel.setText(rows.isEmpty() ? "No products available for recommendations." : "Recommendations updated.");
        } catch (Exception ex) { reorderState.setText("Could not load recommendations: " + ex.getMessage()); showDataError("Could not load reorder recommendations", ex); }
    }

    /** Reloads offline CSV data from disk before rebuilding every recommendation row. */
    private void refreshReorderData() {
        reorderState.setText("Refreshing products and sales…");
        try {
            if (!isMySqlMode && fileStorage != null) {
                List<Product> products = fileStorage.loadProducts();
                Set<String> productIds = products.stream().map(Product::getProductId).collect(Collectors.toSet());
                List<Sale> sales = fileStorage.loadSales(productIds);
                csvProducts.clear(); csvProducts.addAll(products);
                csvSales.clear(); csvSales.addAll(sales);
                refreshDashboard();
            }
            loadReorderTable(selectedDays(reorderToolbar));
        } catch (Exception ex) {
            reorderModel.setRowCount(0);
            reorderState.setText("Could not refresh product or sales data: " + ex.getMessage());
            showDataError("Could not refresh reorder data", ex);
        }
    }

    private void loadAnalytics() {
        JPanel page = (JPanel) screens.getComponent(5); JPanel card = (JPanel) page.getClientProperty("analyticsCard");
        JTextArea report = (JTextArea) ((JScrollPane) card.getComponent(0)).getViewport().getView();
        report.setText("Loading report…");
        try {
            List<Product> products = getProducts(); List<Sale> sales = getSales();
            long stock = products.stream().mapToLong(Product::getCurrentStock).sum();
            BigDecimal value = products.stream().map(p -> BigDecimal.valueOf(p.getCurrentStock()).multiply(BigDecimal.valueOf(p.getUnitPrice()))).reduce(BigDecimal.ZERO, BigDecimal::add);
            long low = products.stream().filter(p -> p.getCurrentStock() > 0 && p.getCurrentStock() <= p.getMinimumStockLevel()).count();
            long out = products.stream().filter(p -> p.getCurrentStock() == 0).count();
            long units = sales.stream().mapToLong(Sale::getQuantitySold).sum();
            Map<String, Long> best = new HashMap<>(); sales.forEach(s -> best.merge(s.getProductId(), (long) s.getQuantitySold(), Long::sum));
            StringBuilder text = new StringBuilder("INVENTORY OVERVIEW\n\n")
                    .append(String.format("Total products      %d%nUnits in stock      %d%nInventory value    ₹%s%nLow stock           %d%nOut of stock        %d%n", products.size(), stock, value.setScale(2, RoundingMode.HALF_UP), low, out))
                    .append("\nSALES OVERVIEW\n\n")
                    .append(String.format("Transactions        %d%nUnits sold          %d%n", sales.size(), units))
                    .append("\nTOP PRODUCTS BY UNITS SOLD\n\n");
            if (best.isEmpty()) text.append("No sales recorded yet.\n");
            else best.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(5).forEach(e -> {
                String name = products.stream().filter(p -> p.getProductId().equals(e.getKey())).map(Product::getName).findFirst().orElse(e.getKey());
                text.append(String.format("%-28s %d units%n", name, e.getValue()));
            });
            report.setText(text.toString()); report.setCaretPosition(0); statusLabel.setText(products.isEmpty() && sales.isEmpty() ? "No data available for analytics." : "Report generated from current application data.");
        } catch (Exception ex) { report.setText("Unable to load analytics.\n\n" + ex.getMessage()); showDataError("Could not load analytics", ex); }
    }

    private Prediction csvPrediction(Product p, int days) {
        long sold = getSales().stream().filter(s -> s.getProductId().equals(p.getProductId()) && !s.getSaleDate().isBefore(LocalDate.now().minusDays(days - 1L)) && !s.getSaleDate().isAfter(LocalDate.now())).mapToLong(Sale::getQuantitySold).sum();
        Double avg = sold == 0 ? null : (double) sold / days;
        Double left;
        if (avg == null) {
            left = p.getCurrentStock() == 0 ? Double.valueOf(0.0) : null;
        } else {
            left = p.getCurrentStock() / avg;
        }
        Prediction.RiskLevel risk;
        if (p.getCurrentStock() == 0 || left != null && left <= p.getSupplierLeadTimeDays()) risk = Prediction.RiskLevel.CRITICAL;
        else if (left == null) risk = Prediction.RiskLevel.NO_DATA;
        else if (left <= p.getSupplierLeadTimeDays() + 3.0) risk = Prediction.RiskLevel.HIGH;
        else if (left <= p.getSupplierLeadTimeDays() + 7.0) risk = Prediction.RiskLevel.MEDIUM;
        else risk = Prediction.RiskLevel.LOW;
        return new Prediction(p.getProductId(), p.getName(), p.getCurrentStock(), sold, avg, left, p.getSupplierLeadTimeDays(), avg == null ? null : avg * p.getSupplierLeadTimeDays(), risk);
    }

    private ReorderRecommendation csvRecommendation(Product p, int days) {
        Prediction pred = csvPrediction(p, days);
        if (pred.getAverageDailySales() == null) return new ReorderRecommendation(p.getProductId(), p.getName(), p.getCurrentStock(), null, p.getSupplierLeadTimeDays(), null, null, null, null, ReorderRecommendation.Status.NO_DATA, pred.getDaysUntilStockout());
        double avg = pred.getAverageDailySales(); double safety = avg * 7; double point = avg * p.getSupplierLeadTimeDays() + safety; double target = avg * (p.getSupplierLeadTimeDays() + 14) + safety;
        boolean order = p.getCurrentStock() <= point; long qty = order ? (long) Math.ceil(Math.max(0, target - p.getCurrentStock())) : 0;
        return new ReorderRecommendation(p.getProductId(), p.getName(), p.getCurrentStock(), avg, p.getSupplierLeadTimeDays(), safety, point, target, qty, order ? ReorderRecommendation.Status.ORDER_NOW : ReorderRecommendation.Status.SUFFICIENT_STOCK, pred.getDaysUntilStockout());
    }

    private void refreshAll() { refreshProducts(); refreshSales(); refreshDashboard(); }
    private List<Product> getProducts() { return isMySqlMode ? productService.getAllProducts() : csvProducts; }
    private List<Sale> getSales() { return isMySqlMode ? salesService.getAllSales() : csvSales; }

    private void refreshProducts() {
        if (productModel == null) return;
        try {
            productModel.setRowCount(0); List<Product> products = getProducts();
            for (Product p : products) productModel.addRow(new Object[]{p.getProductId(), p.getName(), p.getCategory(), p.getCurrentStock(), p.getMinimumStockLevel(), String.format("₹%.2f", p.getUnitPrice()), p.getSupplierName(), p.getSupplierLeadTimeDays()});
            productState.setText(products.isEmpty() ? "No products yet. Add a product to start managing inventory." : products.size() + " products");
            refreshDashboard();
        } catch (Exception ex) { productState.setText("Could not load products: " + ex.getMessage()); showDataError("Could not load products", ex); }
    }

    private void refreshSales() {
        if (salesModel == null) return;
        try {
            salesModel.setRowCount(0); List<Sale> sales = getSales();
            for (Sale s : sales) salesModel.addRow(new Object[]{s.getSaleId(), s.getProductId(), s.getQuantitySold(), s.getSaleDate()});
            salesState.setText(sales.isEmpty() ? "No sales recorded yet." : sales.size() + " sales");
            refreshDashboard();
        } catch (Exception ex) { salesState.setText("Could not load sales: " + ex.getMessage()); showDataError("Could not load sales", ex); }
    }

    private void refreshDashboard() {
        if (dashboardValues.isEmpty()) return;
        try {
            List<Product> products = getProducts();
            dashboardValues.get("products").setText(String.valueOf(products.size()));
            dashboardValues.get("stock").setText(String.valueOf(products.stream().mapToLong(Product::getCurrentStock).sum()));
            dashboardValues.get("low").setText(String.valueOf(products.stream().filter(p -> p.getCurrentStock() <= p.getMinimumStockLevel()).count()));
            long alerts = isMySqlMode && reorderService != null
                    ? reorderService.getProductsRequiringImmediateReorder(30).size()
                    : products.stream().map(p -> csvRecommendation(p, 30)).filter(ReorderRecommendation::needsImmediateAttention).count();
            dashboardValues.get("alerts").setText(String.valueOf(alerts));
        } catch (Exception ex) { dashboardValues.values().forEach(v -> v.setText("—")); statusLabel.setText("Unable to calculate dashboard: " + ex.getMessage()); }
    }

    private void showAddProductDialog() {
        JTextField id = new JTextField(), name = new JTextField(), cat = new JTextField(), stock = new JTextField("0"), min = new JTextField("0"), price = new JTextField("0"), supplier = new JTextField(), lead = new JTextField("0");
        Object[] fields = {"Product ID *", id, "Name *", name, "Category *", cat, "Current stock *", stock, "Minimum stock *", min, "Unit price (₹) *", price, "Supplier *", supplier, "Lead time (days) *", lead};
        if (JOptionPane.showConfirmDialog(this, fields, "Add product", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        try {
            Product p = new Product(id.getText().trim(), name.getText().trim(), cat.getText().trim(), Integer.parseInt(stock.getText().trim()), Integer.parseInt(min.getText().trim()), Double.parseDouble(price.getText().trim()), supplier.getText().trim(), Integer.parseInt(lead.getText().trim()), LocalDate.now());
            if (isMySqlMode) productService.addProduct(p);
            else { if (csvProducts.stream().anyMatch(x -> x.getProductId().equals(p.getProductId()))) throw new IllegalArgumentException("Product ID already exists."); csvProducts.add(p); if (fileStorage != null) fileStorage.saveProducts(csvProducts); }
            refreshProducts(); statusLabel.setText("Product added successfully.");
        } catch (Exception ex) { showDataError("Could not add product", ex); }
    }

    private void editSelectedProduct() {
        int row = productTable.getSelectedRow(); if (row < 0) { showInfo("Select a product to edit."); return; }
        int modelRow = productTable.convertRowIndexToModel(row); String id = String.valueOf(productModel.getValueAt(modelRow, 0));
        Product p = getProducts().stream().filter(x -> x.getProductId().equals(id)).findFirst().orElse(null); if (p == null) return;
        JTextField name = new JTextField(p.getName()), cat = new JTextField(p.getCategory()), stock = new JTextField(String.valueOf(p.getCurrentStock())), min = new JTextField(String.valueOf(p.getMinimumStockLevel())), price = new JTextField(String.valueOf(p.getUnitPrice())), supplier = new JTextField(p.getSupplierName()), lead = new JTextField(String.valueOf(p.getSupplierLeadTimeDays()));
        Object[] fields = {"Name", name, "Category", cat, "Current stock", stock, "Minimum stock", min, "Unit price (₹)", price, "Supplier", supplier, "Lead time (days)", lead};
        if (JOptionPane.showConfirmDialog(this, fields, "Edit product · " + id, JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        try {
            int stockValue = Integer.parseInt(stock.getText().trim()), minValue = Integer.parseInt(min.getText().trim()), leadValue = Integer.parseInt(lead.getText().trim()); double priceValue = Double.parseDouble(price.getText().trim());
            if (isMySqlMode) productService.updateProduct(id, name.getText().trim(), cat.getText().trim(), stockValue, minValue, priceValue, supplier.getText().trim(), leadValue);
            else { Product updated = new Product(id, name.getText().trim(), cat.getText().trim(), stockValue, minValue, priceValue, supplier.getText().trim(), leadValue, p.getDateAdded()); csvProducts.set(csvProducts.indexOf(p), updated); if (fileStorage != null) fileStorage.saveProducts(csvProducts); }
            refreshProducts();
        } catch (Exception ex) { showDataError("Could not update product", ex); }
    }

    private void deleteSelectedProduct() {
        int row = productTable.getSelectedRow(); if (row < 0) { showInfo("Select a product to delete."); return; }
        int mr = productTable.convertRowIndexToModel(row); String id = String.valueOf(productModel.getValueAt(mr, 0));
        if (JOptionPane.showConfirmDialog(this, "Delete product " + id + "?", "Confirm delete", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try {
            if (isMySqlMode) productService.deleteProduct(id);
            else { if (csvSales.stream().anyMatch(s -> s.getProductId().equals(id))) throw new IllegalArgumentException("This product has sales history and cannot be deleted."); csvProducts.removeIf(p -> p.getProductId().equals(id)); if (fileStorage != null) fileStorage.saveProducts(csvProducts); }
            refreshAll();
        } catch (Exception ex) { showDataError("Could not delete product", ex); }
    }

    private void showRecordSaleDialog() {
        JTextField id = new JTextField("S" + (System.currentTimeMillis() % 10000)), pid = new JTextField(), qty = new JTextField("1");
        Object[] fields = {"Sale ID *", id, "Product ID *", pid, "Quantity *", qty};
        if (JOptionPane.showConfirmDialog(this, fields, "Record sale", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        try {
            String saleId = id.getText().trim(), productId = pid.getText().trim(); int quantity = Integer.parseInt(qty.getText().trim());
            if (isMySqlMode) salesService.recordSale(saleId, productId, quantity, LocalDate.now());
            else {
                Product match = csvProducts.stream().filter(p -> p.getProductId().equalsIgnoreCase(productId)).findFirst().orElseThrow(() -> new IllegalArgumentException("Product ID not found."));
                if (quantity <= 0) throw new IllegalArgumentException("Quantity must be greater than zero.");
                if (match.getCurrentStock() < quantity) throw new IllegalArgumentException("Insufficient stock. Available: " + match.getCurrentStock());
                if (csvSales.stream().anyMatch(s -> s.getSaleId().equals(saleId))) throw new IllegalArgumentException("Sale ID already exists.");
                match.reduceStock(quantity); csvSales.add(new Sale(saleId, match.getProductId(), quantity, LocalDate.now()));
                if (fileStorage != null) { fileStorage.saveProducts(csvProducts); fileStorage.saveSales(csvSales); }
            }
            refreshAll(); statusLabel.setText("Sale recorded successfully.");
        } catch (Exception ex) { showDataError("Could not record sale", ex); }
    }

    private void showDatabaseConfigDialog() {
        JTextField url = new JTextField("jdbc:mysql://localhost:3306/demandz?serverTimezone=UTC", 25), user = new JTextField("root", 25); JPasswordField pass = new JPasswordField(25);
        Path path = Path.of("config", "db.properties");
        if (Files.exists(path)) try { Properties p = new Properties(); try (var reader = Files.newBufferedReader(path)) { p.load(reader); } if (p.getProperty("database.url") != null) url.setText(p.getProperty("database.url")); if (p.getProperty("database.username") != null) user.setText(p.getProperty("database.username")); } catch (Exception ignored) { }
        JPanel form = new JPanel(new GridLayout(3, 2, 8, 8)); form.add(new JLabel("MySQL URL")); form.add(url); form.add(new JLabel("Username")); form.add(user); form.add(new JLabel("Password")); form.add(pass);
        if (JOptionPane.showConfirmDialog(this, form, "Configure MySQL", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        try {
            Files.createDirectories(path.getParent()); Properties p = new Properties(); p.setProperty("database.url", url.getText().trim()); p.setProperty("database.username", user.getText().trim()); p.setProperty("database.password", new String(pass.getPassword()));
            try (OutputStream out = Files.newOutputStream(path)) { p.store(out, "DemandX Database Settings"); }
            DatabaseConnection conn = new DatabaseConnection(DatabaseConfig.load(path)); conn.checkRequiredTables(); attachDatabase(conn);
            updateModeBadge(); statusLabel.setText("Connected to MySQL database."); refreshAll(); showScreen("Dashboard");
        } catch (Exception ex) { showDataError("Could not connect to MySQL", ex); }
    }

    private void installSearch(JTextField field, JTable table) {
        TableRowSorter<?> sorter = new TableRowSorter<>(table.getModel()); table.setRowSorter(sorter);
        field.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void apply() { String text = field.getText().trim(); sorter.setRowFilter(text.isEmpty() ? null : RowFilter.regexFilter("(?i)" + java.util.regex.Pattern.quote(text))); }
            public void insertUpdate(javax.swing.event.DocumentEvent e) { apply(); } public void removeUpdate(javax.swing.event.DocumentEvent e) { apply(); } public void changedUpdate(javax.swing.event.DocumentEvent e) { apply(); }
        });
    }

    private DefaultTableModel model(String... columns) { return new DefaultTableModel(columns, 0) { @Override public boolean isCellEditable(int row, int col) { return false; } }; }
    private JTable styledTable(DefaultTableModel model) {
        JTable table = new JTable(model); table.setFont(new Font("SansSerif", Font.PLAIN, 13)); table.setForeground(INK); table.setBackground(WHITE); table.setRowHeight(38); table.setShowVerticalLines(false); table.setShowHorizontalLines(true); table.setGridColor(LINE); table.setIntercellSpacing(new Dimension(10, 0)); table.setSelectionBackground(new Color(232, 241, 234)); table.setSelectionForeground(INK); table.setFillsViewportHeight(true);
        JTableHeader header = table.getTableHeader(); header.setFont(new Font("SansSerif", Font.BOLD, 11)); header.setForeground(MUTED); header.setBackground(new Color(250, 250, 247)); header.setPreferredSize(new Dimension(0, 40)); header.setReorderingAllowed(false);
        return table;
    }
    private JPanel cardPanel() { JPanel p = new JPanel(); p.setBackground(WHITE); p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE), new EmptyBorder(16, 16, 16, 16))); return p; }
    private JLabel sectionTitle(String text) { JLabel l = new JLabel(text); l.setFont(new Font("SansSerif", Font.BOLD, 15)); l.setForeground(INK); return l; }
    private JLabel stateLabel(String text) { JLabel l = new JLabel(text); l.setForeground(MUTED); l.setFont(new Font("SansSerif", Font.PLAIN, 12)); l.setBorder(new EmptyBorder(10, 4, 2, 4)); return l; }
    private JTextField searchField(String placeholder) { JTextField f = new JTextField(); f.putClientProperty("JTextField.placeholderText", placeholder); f.setToolTipText(placeholder); f.setFont(new Font("SansSerif", Font.PLAIN, 13)); f.setForeground(INK); f.setCaretColor(INK); f.setBackground(WHITE); f.setOpaque(true); f.setPreferredSize(new Dimension(240, 38)); f.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE), new EmptyBorder(6, 10, 6, 10))); return f; }
    private JButton primaryButton(String text) { JButton b = new JButton(text); b.setUI(new BasicButtonUI()); b.setFont(new Font("SansSerif", Font.BOLD, 12)); b.setForeground(WHITE); b.setBackground(ORANGE); b.setOpaque(true); b.setContentAreaFilled(true); b.setBorderPainted(false); b.setFocusPainted(false); b.setBorder(new EmptyBorder(10, 14, 10, 14)); b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); return b; }
    private JButton secondaryButton(String text) { JButton b = new JButton(text); b.setUI(new BasicButtonUI()); b.setFont(new Font("SansSerif", Font.BOLD, 12)); b.setForeground(INK); b.setBackground(WHITE); b.setOpaque(true); b.setContentAreaFilled(true); b.setBorderPainted(true); b.setFocusPainted(false); b.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE), new EmptyBorder(9, 13, 9, 13))); b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); return b; }
    private String fmt(Number n) { return n == null ? "—" : String.format("%.1f", n.doubleValue()); }
    private void showInfo(String message) { JOptionPane.showMessageDialog(this, message, "DemandX", JOptionPane.INFORMATION_MESSAGE); }
    private void showDataError(String title, Exception ex) { statusLabel.setText(title + ": " + ex.getMessage()); JOptionPane.showMessageDialog(this, ex.getMessage(), title, JOptionPane.ERROR_MESSAGE); }
    private void updateModeBadge() { if (modeLabel == null) return; modeLabel.setText(isMySqlMode ? "MYSQL" : "CSV OFFLINE"); modeLabel.setForeground(isMySqlMode ? FOREST : new Color(148, 86, 29)); modeLabel.setBackground(isMySqlMode ? new Color(228, 241, 230) : new Color(250, 237, 218)); }

    public static void main(String[] args) { launch(args); }
    public static void launch(String[] args) {
        SwingUtilities.invokeLater(() -> { try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception ignored) { } new DemandZGUI().setVisible(true); });
    }
}
