import java.io.BufferedReader;
import java.io.BufferedWriter;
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
    private static final java.io.Console TERMINAL = System.console();
    private static final Scanner IN = TERMINAL == null ? new Scanner(System.in) : null;
    private static WindowsInput windowsInput;
    private static final Path DATA = Paths.get("data");
    private static final Path USERS = DATA.resolve("users.tsv");
    private static final Path PRODUCTS = DATA.resolve("products.tsv");
    private static final Path MOVEMENTS = DATA.resolve("movements.tsv");
    private static final int MAX_ATTEMPTS = 5;
    private static final long LOCK_MILLIS = 600_000L;
    private static final int HASH_ITERATIONS = 120_000;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static class User {
        String name, role, salt, hash;
        String recoveryHash = "";
        int failed;
        long lockedUntil;
        User(String name, String role, String salt, String hash, int failed, long lockedUntil) {
            this.name = name; this.role = role; this.salt = salt; this.hash = hash;
            this.failed = failed; this.lockedUntil = lockedUntil;
        }
        String line() { return String.join("\t", name, role, salt, hash,
                String.valueOf(failed), String.valueOf(lockedUntil), recoveryHash); }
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
        try (WindowsInput input = WindowsInput.open()) {
            windowsInput = input;
            Files.createDirectories(DATA);
            try (java.nio.channels.FileChannel channel = java.nio.channels.FileChannel.open(
                    DATA.resolve("inventory.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 java.nio.channels.FileLock exclusive = channel.tryLock()) {
                if (exclusive == null) {
                    System.out.println("NU Stock is already open for this data folder.");
                    return;
                }
                recoverInventory();
                runApplication();
            }
        } catch (IOException e) {
            System.out.println("Could not access local data. Close other copies and check the data folder.");
        } catch (java.util.NoSuchElementException e) {
            System.out.println("Input closed.");
        } catch (Exception e) {
            System.out.println("Unexpected application error. Please ask the administrator for help.");
        }
    }

    private static void runApplication() throws Exception {
        if (!Files.exists(USERS)) Files.createFile(USERS);
        if (!Files.exists(PRODUCTS)) Files.createFile(PRODUCTS);
        if (!Files.exists(MOVEMENTS)) Files.createFile(MOVEMENTS);
        System.out.println("==================================");
        System.out.println("       NU STOCK | Inventory       ");
        System.out.println("==================================");
        if (loadUsers().isEmpty()) setupManager();
        while (true) {
            System.out.println("\n1. Log in\n2. Forgot password\n0. Exit");
            int choice = readInt("Choose: ", 0, 2);
            if (choice == 0) { System.out.println("Goodbye!"); break; }
            if (choice == 2) { resetPassword(); continue; }
            User user = login();
            if (user != null) mainMenu(user);
        }
    }

    private static void setupManager() throws Exception {
        System.out.println("\nFIRST RUN: Create your manager account.");
        String username = readUsername("Manager username: ");
        String password = readPassword("Manager password (at least 8 characters, letters and digits): ");
        List<User> list = new ArrayList<>();
        User manager = newUser(username, "MANAGER", password);
        String recoveryCode = issueRecovery(manager);
        list.add(manager);
        saveUsers(list);
        System.out.println("Manager created. Sign in to continue.");
        printRecovery(recoveryCode);
    }

    private static User login() throws Exception {
        List<User> users = loadUsers();
        String username = readUsername("Username: ");
        User user = findUser(users, username);
        System.out.print("Password: ");
        String password = passwordInput();
        // Same error for unknown usernames and incorrect passwords to avoid account enumeration.
        if (user == null || isLocked(user) || password.length() > 128 || !verify(password, user.salt, user.hash)) {
            recordFailure(users, user);
            System.out.println("Invalid username or password.");
            return null;
        }
        user.failed = 0;
        user.lockedUntil = 0;
        String recoveryCode = user.recoveryHash.isEmpty() ? issueRecovery(user) : null;
        saveUsers(users);
        System.out.println("Welcome, " + user.name + " (" + user.role + ")!");
        if (recoveryCode != null) printRecovery(recoveryCode);
        return user;
    }

    private static User findUser(List<User> users, String username) {
        for (User user : users) if (user.name.equalsIgnoreCase(username)) return user;
        return null;
    }

    private static boolean isLocked(User user) {
        return System.currentTimeMillis() < user.lockedUntil;
    }

    private static void recordFailure(List<User> users, User user) throws IOException {
        if (user == null || isLocked(user)) return;
        if (++user.failed >= MAX_ATTEMPTS) {
            user.failed = 0;
            user.lockedUntil = System.currentTimeMillis() + LOCK_MILLIS;
        }
        saveUsers(users);
    }

    private static void resetPassword() throws Exception {
        List<User> users = loadUsers();
        User user = findUser(users, readUsername("Account username: "));
        System.out.print("Saved recovery code: ");
        String code = passwordInput().trim();
        if (user == null || isLocked(user) || user.recoveryHash.isEmpty()
                || !code.matches("[A-Za-z0-9_-]{22}")
                || !MessageDigest.isEqual(Base64.getDecoder().decode(user.recoveryHash), recoveryDigest(code))) {
            recordFailure(users, user);
            System.out.println("Unable to verify recovery. Check your saved code or try again later.");
            return;
        }
        String password;
        while (true) {
            password = readPassword("New password: ");
            System.out.print("Confirm new password: ");
            if (password.equals(passwordInput())) break;
            System.out.println("The entries differ. Please re-enter the new password.");
        }
        User replacement = newUser(user.name, user.role, password);
        String nextCode = issueRecovery(replacement);
        users.set(users.indexOf(user), replacement);
        saveUsers(users);
        System.out.println("Password reset. Sign in with your new password.");
        printRecovery(nextCode);
    }

    private static String issueRecovery(User user) throws Exception {
        byte[] random = new byte[16];
        RANDOM.nextBytes(random);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        Arrays.fill(random, (byte) 0);
        user.recoveryHash = Base64.getEncoder().encodeToString(recoveryDigest(code));
        return code;
    }

    private static byte[] recoveryDigest(String code) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8));
    }

    private static void printRecovery(String code) {
        System.out.println("One-time recovery code: " + code);
        System.out.println("Save this privately. After a reset, use the replacement code.");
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
            System.out.println("10. Search stock");
            if (user.role.equals("MANAGER")) System.out.println("11. Correct physical count");
            System.out.println("0. Log out");
            int choice = readInt("Choose: ", 0, user.role.equals("MANAGER") ? 11 : 10);
            if (!user.role.equals("MANAGER") && choice >= 7 && choice <= 9) {
                System.out.println("This option requires a manager.");
                continue;
            }
            switch (choice) {
                case 0: System.out.println("Logged out."); return;
                case 1: showStock(); break;
                case 2: moveStock(user, true); break;
                case 3: moveStock(user, false); break;
                case 4: showHistory(); break;
                case 5: showLowStock(); break;
                case 6: totalStock(); break;
                case 7: addProduct(user); break;
                case 8: createStaff(); break;
                case 9: setThreshold(); break;
                case 10: searchStock(); break;
                case 11: correctCount(user); break;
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

    private static void addProduct(User user) throws IOException {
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
        commitMovement(products, user.name, "PRODUCT_ADDED", name, quantity, quantity, "Opening stock");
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
        commitMovement(products, user.name, isIn ? "IN" : "OUT", product.name, amount,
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
        System.out.println("Total units/cases recorded: " + recursiveSum(products, 0, products.size()));
        System.out.println("Note: this sums all product quantities; use consistent units per product.");
    }

    // Divide the range in half so large inventories use logarithmic stack depth.
    private static long recursiveSum(List<Product> products, int start, int end) {
        int count = end - start;
        if (count == 0) return 0;
        if (count == 1) return products.get(start).quantity;
        int middle = start + count / 2;
        return recursiveSum(products, start, middle) + recursiveSum(products, middle, end);
    }

    private static void searchStock() throws IOException {
        System.out.print("Product name or ID: ");
        String term = readLine().trim().toLowerCase(java.util.Locale.ROOT);
        boolean found = false;
        for (Product product : loadProducts()) {
            if (Integer.toString(product.id).equals(term)
                    || (term.length() >= 2 && product.name.toLowerCase(java.util.Locale.ROOT).contains(term))) {
                System.out.printf("%d | %s | %d cases | minimum %d%n", product.id, product.name, product.quantity, product.min);
                found = true;
            }
        }
        if (!found) System.out.println("No matching products.");
    }

    private static void correctCount(User user) throws IOException {
        List<Product> products = loadProducts();
        if (products.isEmpty()) { System.out.println("No products available."); return; }
        showStock();
        Product product = findProduct(products, readInt("Product ID: ", 1, 1000000));
        if (product == null) { System.out.println("Product not found."); return; }
        int counted = readInt("Verified physical count: ", 0, 1000000);
        int change = counted - product.quantity;
        if (change == 0) { System.out.println("Count already matches."); return; }
        String reason = readReason("Reason for correction: ");
        product.quantity = counted;
        commitMovement(products, user.name, "CORRECTION", product.name, change, counted, reason);
        System.out.println("Corrected balance: " + counted);
        if (counted <= product.min) System.out.println("LOW STOCK WARNING: " + product.name);
    }

    private static void createStaff() throws IOException {
        try {
            List<User> users = loadUsers();
            String username = readUsername("New staff username: ");
            for (User u : users) if (u.name.equalsIgnoreCase(username)) {
                System.out.println("Username already exists."); return;
            }
            String password = readPassword("Temporary staff password (at least 8 characters): ");
            User staff = newUser(username, "STAFF", password);
            String recoveryCode = issueRecovery(staff);
            users.add(staff);
            saveUsers(users);
            System.out.println("Staff account created. Give the credentials to that staff member privately.");
            printRecovery(recoveryCode);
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
            if (c.length != 4) throw new IOException("Invalid inventory record");
            {
                try { list.add(new Product(Integer.parseInt(c[0]), c[1],
                        Integer.parseInt(c[2]), Integer.parseInt(c[3]))); }
                catch (NumberFormatException ex) { throw new IOException("Invalid data record", ex); }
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
            if ((c.length != 6 && c.length != 7) || !(c[1].equals("MANAGER") || c[1].equals("STAFF"))) {
                throw new IOException("Invalid account record");
            }
            try {
                User user = new User(c[0], c[1], c[2], c[3], Integer.parseInt(c[4]), Long.parseLong(c[5]));
                if (c.length == 7) user.recoveryHash = c[6];
                list.add(user);
            } catch (NumberFormatException ex) {
                throw new IOException("Invalid data record", ex);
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
    private static final Path JOURNAL = DATA.resolve("inventory.pending");

    // Publish a complete inventory snapshot and the new movement as one replayable transaction.
    private static void commitMovement(List<Product> products, String username, String type,
                                       String product, int amount, int balance, String reason) throws IOException {
        String event = LocalDateTime.now().format(DATE) + "\t" + username + "\t" + type + "\t" +
                reason + "\t" + product + "\t" + amount + "\t" + balance;
        long previousHistorySize = Files.size(MOVEMENTS);
        List<String> pending = new ArrayList<>();
        pending.add(Long.toString(previousHistorySize));
        pending.add(event);
        for (Product item : products) pending.add(item.line());
        writeAtomic(JOURNAL, pending);
        recoverInventory();
    }

    private static void recoverInventory() throws IOException {
        if (!Files.exists(JOURNAL)) return;
        List<String> pending = Files.readAllLines(JOURNAL, StandardCharsets.UTF_8);
        if (pending.size() < 3) throw new IOException("Incomplete inventory transaction");
        long offset = Long.parseLong(pending.get(0));
        byte[] event = (pending.get(1) + System.lineSeparator()).getBytes(StandardCharsets.UTF_8);
        try (java.nio.channels.FileChannel history = java.nio.channels.FileChannel.open(
                MOVEMENTS, StandardOpenOption.WRITE)) {
            if (offset < 0 || history.size() < offset || history.size() > offset + event.length)
                throw new IOException("History requires review");
            writeAtomic(PRODUCTS, pending.subList(2, pending.size()));
            history.truncate(offset);
            history.position(offset);
            java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(event);
            while (buffer.hasRemaining()) history.write(buffer);
            history.force(true);
        }
        Files.delete(JOURNAL);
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
            String value = readLine().trim();
            if (value.matches("[A-Za-z0-9_]{3,24}")) return value;
            System.out.println("Use 3-24 letters, digits or underscores.");
        }
    }
    private static String readLine() {
        System.out.flush();
        if (windowsInput != null) return windowsInput.read("line");
        if (TERMINAL == null) return IN.nextLine();
        String value = TERMINAL.readLine();
        if (value == null) throw new NoSuchElementException();
        return value;
    }

    private static String passwordInput() {
        System.out.flush();
        if (windowsInput != null) return windowsInput.read("secret");
        if (TERMINAL == null) return readLine();
        char[] chars = TERMINAL.readPassword();
        if (chars == null) throw new java.util.NoSuchElementException();
        try { return new String(chars); }
        finally { java.util.Arrays.fill(chars, (char) 0); }
    }

    private static class WindowsInput implements AutoCloseable {
        private final Process process;
        private final BufferedReader answers;
        private final BufferedWriter requests;

        private WindowsInput(Process process) {
            this.process = process;
            answers = new BufferedReader(new java.io.InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
            requests = new BufferedWriter(new java.io.OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        }

        private static WindowsInput open() {
            if (TERMINAL == null || !Boolean.getBoolean("nu.windowsInput")) return null;
            try {
                Process process = new ProcessBuilder(Paths.get("out", "ConsoleInput.exe").toAbsolutePath().toString())
                        .redirectError(ProcessBuilder.Redirect.INHERIT).start();
                WindowsInput input = new WindowsInput(process);
                if ("READY".equals(input.answers.readLine())) return input;
                input.close();
            } catch (IOException ignored) { }
            System.out.println("Using standard hidden password entry for this terminal.");
            return null;
        }

        private String read(String mode) {
            try {
                requests.write(mode);
                requests.newLine();
                requests.flush();
                String line = answers.readLine();
                if (line == null) throw new NoSuchElementException();
                byte[] bytes = Base64.getDecoder().decode(line);
                try { return new String(bytes, StandardCharsets.UTF_8); }
                finally { Arrays.fill(bytes, (byte) 0); }
            } catch (IOException ex) {
                throw new NoSuchElementException("Console input closed.");
            }
        }

        @Override public void close() {
            try { requests.close(); } catch (IOException ignored) { }
            process.destroy();
        }
    }

    private static String readPassword(String prompt) {
        while (true) {
            System.out.print(prompt);
            String value = passwordInput();
            if (value.length() >= 8 && value.length() <= 128 && value.matches(".*[A-Za-z].*") &&
                    value.matches(".*[0-9].*")) return value;
            if (value.length() < 8) System.out.println("Use at least 8 characters.");
            else if (value.length() > 128) System.out.println("Please use 128 characters or fewer.");
            else if (!value.matches(".*[0-9].*")) System.out.println("Add at least one digit (0-9).");
            else System.out.println("Add at least one letter (A-Z or a-z).");
        }
    }
    private static String readProductName(String prompt) {
        while (true) {
            System.out.print(prompt);
            String s = readLine().trim();
            if (s.length() >= 2 && s.length() <= 40 && s.matches("[\\p{L}\\p{N} ._\\-]+")) return s;
            System.out.println("Use 2-40 letters, numbers, spaces, dashes or dots.");
        }
    }
    private static String readReason(String prompt) {
        while (true) {
            System.out.print(prompt);
            String s = readLine().trim();
            if (s.length() >= 2 && s.length() <= 80 && !s.contains("\t") && !s.contains("\n")) return s;
            System.out.println("Enter a short reason (2-80 characters).");
        }
    }
    private static int readInt(String prompt, int min, int max) {
        while (true) {
            System.out.print(prompt);
            String s = readLine().trim();
            try (Scanner number = new Scanner(s)) {
                if (s.matches("[+-]?[0-9]+") && number.hasNextInt()) {
                    int value = number.nextInt();
                    if (value >= min && value <= max) return value;
                }
            }
            System.out.println("Please enter a whole number from " + min + " to " + max + ".");
        }
    }
}
