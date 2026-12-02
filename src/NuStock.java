import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * NU Stock: a small, offline, console-based inventory tracking prototype.
 * Intended for a university Java software development project.
 * Requires Java 11+. No external libraries.
 */
public class NuStock {
    private static final Scanner IN = new Scanner(System.in);
    private static final Path DATA = Paths.get("data");
    private static final Path USERS = DATA.resolve("users.tsv");
    private static final Path PRODUCTS = DATA.resolve("products.tsv");
    private static final Path MOVEMENTS = DATA.resolve("movements.tsv");
    private static final int MAX_ATTEMPTS = 3;
    private static final long LOCK_MILLIS = 60_000L;
    private static final int HASH_ITERATIONS = 120_000;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static class User {
        String name, role, salt, hash;
        int failed;
        long lockedUntil;
        User(String name, String role, String salt, String hash, int failed, long lockedUntil) {
            this.name = name; this.role = role; this.salt = salt; this.hash = hash;
            this.failed = failed; this.lockedUntil = lockedUntil;
        }
        String line() { return String.join("\t", name, role, salt, hash,
                String.valueOf(failed), String.valueOf(lockedUntil)); }
    }
    private static class Product {
        int id, quantity, min;
        String name;
        Product(int id, String name, int quantity, int min) {
            this.id = id; this.name = name; this.quantity = quantity; this.min = min;
        }
        String line() { return id + "\t" + name + "\t" + quantity + "\t" + min; }
    }

    public static void main(String[] args) {
        try {
            Files.createDirectories(DATA);
            if (!Files.exists(USERS)) Files.createFile(USERS);
            if (!Files.exists(PRODUCTS)) Files.createFile(PRODUCTS);
            if (!Files.exists(MOVEMENTS)) Files.createFile(MOVEMENTS);
            System.out.println("==================================");
            System.out.println("       NU STOCK | Inventory       ");
            System.out.println("==================================");
            if (loadUsers().isEmpty()) setupManager();
            while (true) {
                System.out.println("\n1. Log in\n0. Exit");
                int choice = readInt("Choose: ", 0, 1);
                if (choice == 0) { System.out.println("Goodbye!"); break; }
                User user = login();
                if (user != null) mainMenu(user);
            }
        } catch (IOException e) {
            System.out.println("Could not access the application data. Check folder permissions.");
        } catch (Exception e) {
            System.out.println("Unexpected application error. Please ask the administrator for help.");
        }
    }

    private static void setupManager() throws Exception {
        System.out.println("\nFIRST RUN: Create your manager account.");
        String username = readUsername("Manager username: ");
        String password = readPassword("Manager password (at least 8 characters, letters and digits): ");
        List<User> list = new ArrayList<>();
        list.add(newUser(username, "MANAGER", password));
        saveUsers(list);
        System.out.println("Manager created. Sign in to continue.");
    }

    private static User login() throws Exception {
        List<User> users = loadUsers();
        String username = readUsername("Username: ");
        User user = null;
        for (User u : users) if (u.name.equalsIgnoreCase(username)) { user = u; break; }
        System.out.print("Password: ");
        String password = IN.nextLine();
        // Same error for unknown usernames and incorrect passwords to avoid account enumeration.
        if (user == null) { System.out.println("Invalid username or password."); return null; }
        if (System.currentTimeMillis() < user.lockedUntil) {
            long seconds = (user.lockedUntil - System.currentTimeMillis() + 999) / 1000;
            System.out.println("Account temporarily locked. Try again in " + seconds + " seconds.");
            return null;
        }
        if (!verify(password, user.salt, user.hash)) {
            user.failed++;
            if (user.failed >= MAX_ATTEMPTS) {
                user.failed = 0;
                user.lockedUntil = System.currentTimeMillis() + LOCK_MILLIS;
                System.out.println("Account temporarily locked after too many attempts.");
            } else {
                System.out.println("Invalid username or password.");
            }
            saveUsers(users);
            return null;
        }
        user.failed = 0;
        user.lockedUntil = 0;
        saveUsers(users);
        System.out.println("Welcome, " + user.name + " (" + user.role + ")!");
        return user;
    }

    private static void mainMenu(User user) throws IOException {
        while (true) {
            System.out.println("\n====== NU STOCK MAIN MENU ======");
            System.out.println("1. View all stock");
            System.out.println("2. Record stock IN");
            System.out.println("3. Record stock OUT");
            System.out.println("4. View movement history");
            System.out.println("5. View low-stock alerts");
            System.out.println("6. Total stock (recursive method)");
            if (user.role.equals("MANAGER")) {
                System.out.println("7. Add a product");
                System.out.println("8. Create staff account");
                System.out.println("9. Set low-stock threshold");
            }
            System.out.println("0. Log out");
            int choice = readInt("Choose: ", 0, user.role.equals("MANAGER") ? 9 : 6);
            switch (choice) {
                case 0: System.out.println("Logged out."); return;
                case 1: showStock(); break;
                case 2: moveStock(user, true); break;
                case 3: moveStock(user, false); break;
                case 4: showHistory(); break;
                case 5: showLowStock(); break;
                case 6: totalStock(); break;
                case 7: addProduct(); break;
                case 8: createStaff(); break;
                case 9: setThreshold(); break;
                default: System.out.println("Unknown option.");
            }
        }
    }

    private static void showStock() throws IOException {
        List<Product> products = loadProducts();
        if (products.isEmpty()) { System.out.println("No products yet. Ask a manager to add one."); return; }
        System.out.printf("%-5s %-28s %10s %10s  %s%n", "ID", "Product", "Quantity", "Minimum", "Status");
        for (Product p : products) {
            System.out.printf("%-5d %-28s %10d %10d  %s%n", p.id, p.name, p.quantity, p.min,
                    p.quantity <= p.min ? "LOW STOCK" : "OK");
        }
    }

    private static void addProduct() throws IOException {
        List<Product> products = loadProducts();
        String name = readProductName("Product name (e.g. Green Apple cases): ");
        for (Product p : products) {
            if (p.name.equalsIgnoreCase(name)) { System.out.println("That product already exists."); return; }
        }
        int quantity = readInt("Opening quantity: ", 0, 1000000);
        int minimum = readInt("Low-stock warning level: ", 0, 1000000);
        int nextId = 1;
        for (Product p : products) nextId = Math.max(nextId, p.id + 1);
        products.add(new Product(nextId, name, quantity, minimum));
        saveProducts(products);
        appendMovement("SETUP", "PRODUCT_ADDED", nextId, name, quantity, quantity, "Opening stock");
        System.out.println("Product added, ID " + nextId + ".");
    }

    private static void moveStock(User user, boolean isIn) throws IOException {
        List<Product> products = loadProducts();
        if (products.isEmpty()) { System.out.println("No products available."); return; }
        showStock();
        int id = readInt("Product ID: ", 1, 1000000);
        Product product = findProduct(products, id);
        if (product == null) { System.out.println("Product not found."); return; }
        int amount = readInt("Number of cases " + (isIn ? "received" : "taken out") + ": ", 1, 1000000);
        if (!isIn && amount > product.quantity) {
            System.out.println("Rejected: only " + product.quantity + " in stock. No changes made.");
            return;
        }
        if (isIn && (long) product.quantity + amount > 1000000) {
            System.out.println("Rejected: inventory limit exceeded."); return;
        }
        String reason = readReason("Reason (supplier, event, delivery, etc.): ");
        int before = product.quantity;
        product.quantity += isIn ? amount : -amount;
        saveProducts(products);
        appendMovement(user.name, isIn ? "IN" : "OUT", product.id, product.name, amount,
                product.quantity, reason);
        System.out.println("Saved: " + before + (isIn ? " + " : " - ") + amount + " = " + product.quantity);
        if (product.quantity <= product.min) {
            System.out.println("LOW STOCK WARNING: " + product.name + " (minimum " + product.min + ")");
        }
    }

    private static void showHistory() throws IOException {
        List<String> lines = Files.readAllLines(MOVEMENTS, StandardCharsets.UTF_8);
        if (lines.isEmpty()) { System.out.println("No movements recorded yet."); return; }
        System.out.println("\nDate | User | Type | Product | Amount | Balance | Reason");
        for (String line : lines) {
            String[] c = line.split("\t", -1);
            if (c.length == 7) System.out.printf("%s | %s | %s | %s | %s | %s | %s%n",
                    c[0], c[1], c[2], c[4], c[5], c[6], c[3]);
        }
    }

    private static void showLowStock() throws IOException {
        boolean found = false;
        for (Product p : loadProducts()) if (p.quantity <= p.min) {
            System.out.println("LOW: " + p.name + " | " + p.quantity + " remaining | warning at " + p.min);
            found = true;
        }
        if (!found) System.out.println("No products below or at their low-stock level.");
    }

    private static void totalStock() throws IOException {
        List<Product> products = loadProducts();
        System.out.println("Total units/cases recorded: " + recursiveSum(products, 0));
        System.out.println("Note: this sums all product quantities; use consistent units per product.");
    }

    /** Recursion requirement: reduces the list by one item per call until the base case. */
    private static long recursiveSum(List<Product> products, int index) {
        if (index >= products.size()) return 0; // base case
        return products.get(index).quantity + recursiveSum(products, index + 1);
    }

    private static void createStaff() throws IOException {
        try {
            List<User> users = loadUsers();
            String username = readUsername("New staff username: ");
            for (User u : users) if (u.name.equalsIgnoreCase(username)) {
                System.out.println("Username already exists."); return;
            }
            String password = readPassword("Temporary staff password (at least 8 characters): ");
            users.add(newUser(username, "STAFF", password));
            saveUsers(users);
            System.out.println("Staff account created. Give the credentials to that staff member privately.");
        } catch (Exception ex) {
            System.out.println("Could not create account. Try again.");
        }
    }

    private static void setThreshold() throws IOException {
        List<Product> products = loadProducts();
        if (products.isEmpty()) { System.out.println("No products yet."); return; }
        showStock();
        int id = readInt("Product ID: ", 1, 1000000);
        Product p = findProduct(products, id);
        if (p == null) { System.out.println("Product not found."); return; }
        p.min = readInt("New low-stock warning level: ", 0, 1000000);
        saveProducts(products);
        System.out.println("Threshold updated.");
    }

    private static Product findProduct(List<Product> products, int id) {
        for (Product p : products) if (p.id == id) return p;
        return null;
    }

    private static List<Product> loadProducts() throws IOException {
        List<Product> list = new ArrayList<>();
        for (String line : Files.readAllLines(PRODUCTS, StandardCharsets.UTF_8)) {
            String[] c = line.split("\t", -1);
            if (c.length == 4) {
                try { list.add(new Product(Integer.parseInt(c[0]), c[1],
                        Integer.parseInt(c[2]), Integer.parseInt(c[3]))); }
                catch (NumberFormatException ignored) { /* ignore corrupted record */ }
            }
        }
        return list;
    }
    private static void saveProducts(List<Product> list) throws IOException {
        List<String> lines = new ArrayList<>();
        for (Product p : list) lines.add(p.line());
        writeAtomic(PRODUCTS, lines);
    }
    private static List<User> loadUsers() throws IOException {
        List<User> list = new ArrayList<>();
        for (String line : Files.readAllLines(USERS, StandardCharsets.UTF_8)) {
            String[] c = line.split("\t", -1);
            if (c.length == 6) {
                try { list.add(new User(c[0], c[1], c[2], c[3], Integer.parseInt(c[4]),
                        Long.parseLong(c[5]))); }
                catch (NumberFormatException ignored) { /* ignore corrupted record */ }
            }
        }
        return list;
    }
    private static void saveUsers(List<User> list) throws IOException {
        List<String> lines = new ArrayList<>();
        for (User u : list) lines.add(u.line());
        writeAtomic(USERS, lines);
    }
    private static void writeAtomic(Path destination, List<String> lines) throws IOException {
        Path temp = Files.createTempFile(DATA, "update-", ".tmp");
        Files.write(temp, lines, StandardCharsets.UTF_8);
        try { Files.move(temp, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException e) { Files.move(temp, destination, StandardCopyOption.REPLACE_EXISTING); }
    }
    private static void appendMovement(String username, String type, int id, String product,
                                       int amount, int balance, String reason) throws IOException {
        String line = LocalDateTime.now().format(DATE) + "\t" + username + "\t" + type + "\t" +
                reason + "\t" + product + "\t" + amount + "\t" + balance + System.lineSeparator();
        Files.writeString(MOVEMENTS, line, StandardCharsets.UTF_8, StandardOpenOption.APPEND);
    }
    private static User newUser(String name, String role, String password) throws Exception {
        byte[] salt = new byte[16]; RANDOM.nextBytes(salt);
        String encodedSalt = Base64.getEncoder().encodeToString(salt);
        return new User(name, role, encodedSalt, derive(password, salt), 0, 0L);
    }
    private static String derive(String password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, HASH_ITERATIONS, 256);
        try {
            byte[] hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(hash);
        } finally { spec.clearPassword(); }
    }
    private static boolean verify(String password, String encodedSalt, String encodedHash) throws Exception {
        byte[] actual = Base64.getDecoder().decode(derive(password, Base64.getDecoder().decode(encodedSalt)));
        byte[] expected = Base64.getDecoder().decode(encodedHash);
        return MessageDigest.isEqual(actual, expected);
    }
    private static String readUsername(String prompt) {
        while (true) {
            System.out.print(prompt);
            String value = IN.nextLine().trim();
            if (value.matches("[A-Za-z0-9_]{3,24}")) return value;
            System.out.println("Use 3-24 letters, digits or underscores.");
        }
    }
    private static String readPassword(String prompt) {
        while (true) {
            System.out.print(prompt);
            String value = IN.nextLine();
            if (value.length() >= 8 && value.length() <= 128 && value.matches(".*[A-Za-z].*") &&
                    value.matches(".*[0-9].*")) return value;
            System.out.println("Use 8-128 characters, including at least one letter and one digit.");
        }
    }
    private static String readProductName(String prompt) {
        while (true) {
            System.out.print(prompt);
            String s = IN.nextLine().trim();
            if (s.length() >= 2 && s.length() <= 40 && s.matches("[\\p{L}\\p{N} ._\\-]+")) return s;
            System.out.println("Use 2-40 letters, numbers, spaces, dashes or dots.");
        }
    }
    private static String readReason(String prompt) {
        while (true) {
            System.out.print(prompt);
            String s = IN.nextLine().trim();
            if (s.length() >= 2 && s.length() <= 80 && !s.contains("\t") && !s.contains("\n")) return s;
            System.out.println("Enter a short reason (2-80 characters).");
        }
    }
    private static int readInt(String prompt, int min, int max) {
        while (true) {
            System.out.print(prompt);
            String s = IN.nextLine().trim();
            try {
                int value = Integer.parseInt(s);
                if (value >= min && value <= max) return value;
            } catch (NumberFormatException ignored) { }
            System.out.println("Please enter a whole number from " + min + " to " + max + ".");
        }
    }
}
