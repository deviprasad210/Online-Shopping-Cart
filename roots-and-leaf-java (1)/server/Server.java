import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Roots & Leaf — Java backend.
 *
 * Zero external dependencies: uses only classes bundled with the JDK
 * (com.sun.net.httpserver), so there is nothing to download and no
 * build tool (Maven/Gradle) required. It compiles and runs on any
 * platform that has a JDK installed (Windows, macOS, Linux) with:
 *
 *   javac Server.java
 *   java Server
 *
 * It serves the frontend (public/index.html) AND the REST API on the
 * same port, so a single running process is the whole app.
 */
public class Server {

    // ---------- Domain model ----------
    static final class Product {
        final String id, name, latin, tag, desc;
        final double price;
        final Double was; // nullable
        final int hue;
        final boolean flip;

        Product(String id, String name, String latin, double price, Double was,
                String tag, String desc, int hue, boolean flip) {
            this.id = id; this.name = name; this.latin = latin; this.price = price;
            this.was = was; this.tag = tag; this.desc = desc; this.hue = hue; this.flip = flip;
        }

        String toJson() {
            return "{"
                + "\"id\":" + q(id) + ","
                + "\"name\":" + q(name) + ","
                + "\"latin\":" + q(latin) + ","
                + "\"price\":" + price + ","
                + "\"was\":" + (was == null ? "null" : was) + ","
                + "\"tag\":" + q(tag) + ","
                + "\"desc\":" + q(desc) + ","
                + "\"hue\":" + hue + ","
                + "\"flip\":" + flip
                + "}";
        }
    }

    static final List<Product> PRODUCTS = List.of(
        new Product("monstera", "Monstera", "Monstera deliciosa", 38, null,
            "Best seller", "Big, glossy, split leaves. Grows fast and forgives an inconsistent waterer.", 0, false),
        new Product("snake", "Snake Plant", "Dracaena trifasciata", 24, null,
            "Low light OK", "Sculptural upright leaves. Nearly impossible to kill and cleans the air while you forget it.", 70, true),
        new Product("fiddle", "Fiddle Leaf Fig", "Ficus lyrata", 52, 62.0,
            "Statement piece", "Tall and dramatic with violin-shaped leaves. Wants a steady spot — no moving around.", 20, false),
        new Product("pothos", "Golden Pothos", "Epipremnum aureum", 18, null,
            "Beginner", "A trailing vine that grows in almost any light. The plant we recommend to first-timers.", 45, true),
        new Product("zz", "ZZ Plant", "Zamioculcas zamiifolia", 29, null,
            "Drought hardy", "Waxy, dark leaves on a plant built to survive weeks of neglect without complaint.", 150, false),
        new Product("peace", "Peace Lily", "Spathiphyllum wallisii", 26, 32.0,
            "Blooms indoors", "White flowers and a habit of drooping dramatically right before it needs water — hard to miss.", 200, true),
        new Product("rubber", "Rubber Plant", "Ficus elastica", 34, null,
            "Air purifying", "Thick, burgundy-green leaves with a satisfying shine. Slow, steady, low-maintenance growth.", 280, false),
        new Product("pearls", "String of Pearls", "Curio rowleyanus", 21, null,
            "Hanging", "Bead-like trailing foliage, perfect for a shelf or hook where it can spill over the edge.", 100, true)
    );

    static final Map<String, Product> BY_ID = new LinkedHashMap<>();
    static { for (Product p : PRODUCTS) BY_ID.put(p.id, p); }

    static final double TAX_RATE = 0.07;
    static final double FLAT_SHIPPING = 6.5;

    // sessionId -> (productId -> qty)
    static final Map<String, Map<String, Integer>> CARTS = new ConcurrentHashMap<>();

    public static void main(String[] args) throws IOException {
        int port = 8000;
        if (args.length > 0) {
            try { port = Integer.parseInt(args[0]); } catch (NumberFormatException ignored) {}
        }

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        server.createContext("/api/products", Server::handleProducts);
        server.createContext("/api/cart", Server::handleCart);          // GET current cart
        server.createContext("/api/cart/add", Server::handleAdd);       // POST id=...
        server.createContext("/api/cart/update", Server::handleUpdate); // POST id=...&qty=...
        server.createContext("/api/cart/remove", Server::handleRemove); // POST id=...
        server.createContext("/api/checkout", Server::handleCheckout);  // POST
        server.createContext("/", Server::handleStatic);                // static frontend

        server.setExecutor(null);
        server.start();

        System.out.println("Roots & Leaf server running at http://localhost:" + port);
        System.out.println("Open that address in your browser. Press Ctrl+C to stop.");
    }

    // ---------- API handlers ----------

    static void handleProducts(HttpExchange ex) throws IOException {
        if (!ex.getRequestMethod().equalsIgnoreCase("GET")) { sendText(ex, 405, "Method not allowed"); return; }
        String json = "[" + PRODUCTS.stream().map(Product::toJson).collect(Collectors.joining(",")) + "]";
        sendJson(ex, 200, json);
    }

    static void handleCart(HttpExchange ex) throws IOException {
        if (!ex.getRequestMethod().equalsIgnoreCase("GET")) { sendText(ex, 405, "Method not allowed"); return; }
        String sessionId = getOrCreateSession(ex);
        sendJson(ex, 200, cartJson(sessionId));
    }

    static void handleAdd(HttpExchange ex) throws IOException {
        if (!ex.getRequestMethod().equalsIgnoreCase("POST")) { sendText(ex, 405, "Method not allowed"); return; }
        String sessionId = getOrCreateSession(ex);
        Map<String, String> params = parseFormBody(ex);
        String id = params.get("id");
        if (id == null || !BY_ID.containsKey(id)) { sendJson(ex, 400, "{\"error\":\"unknown product\"}"); return; }
        Map<String, Integer> cart = CARTS.computeIfAbsent(sessionId, k -> new LinkedHashMap<>());
        synchronized (cart) { cart.merge(id, 1, Integer::sum); }
        sendJson(ex, 200, cartJson(sessionId));
    }

    static void handleUpdate(HttpExchange ex) throws IOException {
        if (!ex.getRequestMethod().equalsIgnoreCase("POST")) { sendText(ex, 405, "Method not allowed"); return; }
        String sessionId = getOrCreateSession(ex);
        Map<String, String> params = parseFormBody(ex);
        String id = params.get("id");
        String qtyStr = params.get("qty");
        if (id == null || !BY_ID.containsKey(id) || qtyStr == null) { sendJson(ex, 400, "{\"error\":\"bad request\"}"); return; }
        int qty;
        try { qty = Integer.parseInt(qtyStr); } catch (NumberFormatException e) { sendJson(ex, 400, "{\"error\":\"bad qty\"}"); return; }
        Map<String, Integer> cart = CARTS.computeIfAbsent(sessionId, k -> new LinkedHashMap<>());
        synchronized (cart) {
            if (qty <= 0) cart.remove(id); else cart.put(id, qty);
        }
        sendJson(ex, 200, cartJson(sessionId));
    }

    static void handleRemove(HttpExchange ex) throws IOException {
        if (!ex.getRequestMethod().equalsIgnoreCase("POST")) { sendText(ex, 405, "Method not allowed"); return; }
        String sessionId = getOrCreateSession(ex);
        Map<String, String> params = parseFormBody(ex);
        String id = params.get("id");
        Map<String, Integer> cart = CARTS.computeIfAbsent(sessionId, k -> new LinkedHashMap<>());
        synchronized (cart) { cart.remove(id); }
        sendJson(ex, 200, cartJson(sessionId));
    }

    static void handleCheckout(HttpExchange ex) throws IOException {
        if (!ex.getRequestMethod().equalsIgnoreCase("POST")) { sendText(ex, 405, "Method not allowed"); return; }
        String sessionId = getOrCreateSession(ex);
        Map<String, Integer> cart = CARTS.computeIfAbsent(sessionId, k -> new LinkedHashMap<>());
        String orderId;
        synchronized (cart) {
            if (cart.isEmpty()) { sendJson(ex, 400, "{\"error\":\"cart is empty\"}"); return; }
            orderId = "RL-" + (100000 + new Random().nextInt(900000));
            cart.clear();
        }
        sendJson(ex, 200, "{\"orderId\":" + q(orderId) + "}");
    }

    // ---------- Static file serving ----------

    static void handleStatic(HttpExchange ex) throws IOException {
        if (!ex.getRequestMethod().equalsIgnoreCase("GET")) { sendText(ex, 405, "Method not allowed"); return; }
        String path = ex.getRequestURI().getPath();
        if (path.equals("/") || path.isEmpty()) path = "/index.html";

        Path publicDir = Path.of("public").toAbsolutePath().normalize();
        Path file = publicDir.resolve(path.substring(1)).normalize();

        // prevent path traversal outside the public/ directory
        if (!file.startsWith(publicDir) || !Files.exists(file) || Files.isDirectory(file)) {
            sendText(ex, 404, "Not found");
            return;
        }

        byte[] bytes = Files.readAllBytes(file);
        String contentType = guessContentType(file.toString());
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
    }

    static String guessContentType(String filename) {
        if (filename.endsWith(".html")) return "text/html; charset=utf-8";
        if (filename.endsWith(".css")) return "text/css; charset=utf-8";
        if (filename.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (filename.endsWith(".svg")) return "image/svg+xml";
        if (filename.endsWith(".png")) return "image/png";
        if (filename.endsWith(".json")) return "application/json; charset=utf-8";
        return "application/octet-stream";
    }

    // ---------- Cart JSON assembly ----------

    static String cartJson(String sessionId) {
        Map<String, Integer> cart = CARTS.computeIfAbsent(sessionId, k -> new LinkedHashMap<>());
        double subtotal = 0;
        StringBuilder items = new StringBuilder("[");
        boolean first = true;
        Map<String, Integer> snapshot;
        synchronized (cart) { snapshot = new LinkedHashMap<>(cart); }
        for (Map.Entry<String, Integer> e : snapshot.entrySet()) {
            Product p = BY_ID.get(e.getKey());
            if (p == null) continue;
            int qty = e.getValue();
            double lineTotal = p.price * qty;
            subtotal += lineTotal;
            if (!first) items.append(",");
            first = false;
            items.append("{")
                .append("\"id\":").append(q(p.id)).append(",")
                .append("\"name\":").append(q(p.name)).append(",")
                .append("\"price\":").append(p.price).append(",")
                .append("\"hue\":").append(p.hue).append(",")
                .append("\"flip\":").append(p.flip).append(",")
                .append("\"qty\":").append(qty).append(",")
                .append("\"lineTotal\":").append(round2(lineTotal))
                .append("}");
        }
        items.append("]");

        double shipping = subtotal > 0 ? FLAT_SHIPPING : 0;
        double tax = subtotal * TAX_RATE;
        double total = subtotal + shipping + tax;

        return "{"
            + "\"items\":" + items + ","
            + "\"subtotal\":" + round2(subtotal) + ","
            + "\"shipping\":" + round2(shipping) + ","
            + "\"tax\":" + round2(tax) + ","
            + "\"total\":" + round2(total)
            + "}";
    }

    static double round2(double v) { return Math.round(v * 100.0) / 100.0; }

    // ---------- Session handling (simple cookie-based) ----------

    static String getOrCreateSession(HttpExchange ex) {
        String cookieHeader = ex.getRequestHeaders().getFirst("Cookie");
        String sessionId = null;
        if (cookieHeader != null) {
            for (String part : cookieHeader.split(";")) {
                String[] kv = part.trim().split("=", 2);
                if (kv.length == 2 && kv[0].equals("SESSIONID")) sessionId = kv[1];
            }
        }
        if (sessionId == null || sessionId.isBlank()) {
            sessionId = UUID.randomUUID().toString();
            ex.getResponseHeaders().add("Set-Cookie", "SESSIONID=" + sessionId + "; Path=/; HttpOnly; SameSite=Lax");
        }
        return sessionId;
    }

    // ---------- Body / query parsing ----------

    static Map<String, String> parseFormBody(HttpExchange ex) throws IOException {
        String contentType = ex.getRequestHeaders().getFirst("Content-Type");
        String body;
        try (InputStream is = ex.getRequestBody()) {
            body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
        // Support both application/x-www-form-urlencoded bodies and a raw query string fallback.
        if (body.isBlank()) {
            body = ex.getRequestURI().getRawQuery();
            if (body == null) body = "";
        }
        return parseQueryString(body);
    }

    static Map<String, String> parseQueryString(String query) {
        Map<String, String> result = new HashMap<>();
        if (query == null || query.isBlank()) return result;
        for (String pair : query.split("&")) {
            String[] kv = pair.split("=", 2);
            String key = URLDecoder.decode(kv[0], StandardCharsets.UTF_8);
            String value = kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "";
            result.put(key, value);
        }
        return result;
    }

    // ---------- Response helpers ----------

    static void sendJson(HttpExchange ex, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
    }

    static void sendText(HttpExchange ex, int status, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
    }

    static String q(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        sb.append("\"");
        return sb.toString();
    }
}
