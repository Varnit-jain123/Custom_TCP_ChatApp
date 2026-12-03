package chatapp.server;

import chatapp.shared.CryptoUtil;
import chatapp.shared.Message;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

/**
 * Shared MySQL-backed user store for authenticating and registering chat users.
 */
public class UserStore {
    private final String host;
    private final String port;
    private final String dbName;
    private final String user;
    private final String password;

    public UserStore() {
        Properties props = loadProperties();
        this.host = getConfig("DB_HOST", props, "db.host", "localhost");
        this.port = getConfig("DB_PORT", props, "db.port", "3306");
        this.dbName = getConfig("DB_NAME", props, "db.name", "chatapp");
        this.user = getConfig("DB_USER", props, "db.user", "root");
        this.password = getConfig("DB_PASSWORD", props, "db.password", "");
    }

    private Properties loadProperties() {
        Properties props = new Properties();
        File f = new File("db.properties");
        if (f.exists()) {
            try (FileInputStream fis = new FileInputStream(f)) {
                props.load(fis);
            } catch (Exception e) {
                System.err.println("Warning: could not read db.properties: " + e.getMessage());
            }
        }
        return props;
    }

    private String getConfig(String envKey, Properties props, String propKey, String defaultVal) {
        String env = System.getenv(envKey);
        if (env != null && !env.trim().isEmpty()) {
            return env.trim();
        }
        String prop = props.getProperty(propKey);
        if (prop != null) {
            return prop.trim();
        }
        return defaultVal;
    }

    private String baseUrl() {
        return "jdbc:mysql://" + host + ":" + port + "/?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    }

    private String dbUrl() {
        return "jdbc:mysql://" + host + ":" + port + "/" + dbName + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    }

    /**
     * Ensures the database and users table exist, and seeds from data.d if the table is empty.
     * Retries briefly so Docker containers starting alongside MySQL connect cleanly.
     */
    public void init() {
        int maxAttempts = 10;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                Class.forName("com.mysql.cj.jdbc.Driver");
                try (Connection conn = DriverManager.getConnection(baseUrl(), user, password);
                     Statement stmt = conn.createStatement()) {
                    stmt.executeUpdate("CREATE DATABASE IF NOT EXISTS `" + dbName + "`");
                }
                try (Connection conn = DriverManager.getConnection(dbUrl(), user, password);
                     Statement stmt = conn.createStatement()) {
                    stmt.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS users (" +
                        "id INT AUTO_INCREMENT PRIMARY KEY, " +
                        "username VARCHAR(64) NOT NULL UNIQUE, " +
                        "password VARCHAR(255) NOT NULL, " +
                        "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)"
                    );
                    stmt.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS messages (" +
                        "id INT AUTO_INCREMENT PRIMARY KEY, " +
                        "sender VARCHAR(64) NOT NULL, " +
                        "recipient VARCHAR(64) NOT NULL, " +
                        "content TEXT NOT NULL, " +
                        "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)"
                    );
                    seedIfEmpty(conn);
                }
                System.out.println("MySQL UserStore initialized (" + host + ":" + port + "/" + dbName + ").");
                return;
            } catch (Exception e) {
                if (attempt == maxAttempts) {
                    System.err.println("Failed to initialize MySQL UserStore: " + e.getMessage());
                    return;
                }
                System.out.println("Waiting for MySQL (" + attempt + "/" + maxAttempts + ")...");
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    private void seedIfEmpty(Connection conn) {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM users")) {
            if (rs.next() && rs.getInt(1) > 0) {
                return;
            }
        } catch (Exception ignored) {
            return;
        }

        File f = new File("chatapp/data.d");
        if (!f.exists()) f = new File("data.d");
        if (!f.exists()) return;

        int count = 0;
        String sql = "INSERT IGNORE INTO users (username, password) VALUES (?, ?)";
        try (BufferedReader br = new BufferedReader(new FileReader(f));
             PreparedStatement ps = conn.prepareStatement(sql)) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;
                String[] parts = line.split(",");
                if (parts.length == 2) {
                    ps.setString(1, parts[0].trim());
                    ps.setString(2, CryptoUtil.hashPassword(parts[1].trim()));
                    count += ps.executeUpdate();
                }
            }
            if (count > 0) {
                System.out.println("Seeded " + count + " initial users from data.d into MySQL.");
            }
        } catch (Exception e) {
            System.err.println("Warning: could not seed users from data.d: " + e.getMessage());
        }
    }

    public boolean authenticate(String username, String pass) {
        if (username == null || pass == null) return false;
        String sql = "SELECT password FROM users WHERE username = ?";
        try (Connection conn = DriverManager.getConnection(dbUrl(), user, password);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String stored = rs.getString("password");
                    return stored.equals(CryptoUtil.hashPassword(pass)) || stored.equals(pass);
                }
            }
        } catch (Exception e) {
            System.err.println("Database error during login: " + e.getMessage());
        }
        return false;
    }

    /**
     * Registers a new user. Returns null on success, or an error message on failure.
     */
    public String registerUser(String username, String pass) {
        if (username == null || username.trim().isEmpty() || pass == null || pass.trim().isEmpty()) {
            return "Username and password are required";
        }
        String cleanUser = username.trim();
        if (cleanUser.length() > 64) {
            return "Username must be 64 characters or fewer";
        }

        String sql = "INSERT INTO users (username, password) VALUES (?, ?)";
        try (Connection conn = DriverManager.getConnection(dbUrl(), user, password);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, cleanUser);
            ps.setString(2, CryptoUtil.hashPassword(pass));
            ps.executeUpdate();
            System.out.println("Registered new user: " + cleanUser);
            return null;
        } catch (SQLIntegrityConstraintViolationException dup) {
            return "Username already exists";
        } catch (Exception e) {
            return "Database error: " + e.getMessage();
        }
    }

    /**
     * Returns all registered users formatted with "(online)" or "(offline)", online users first.
     */
    public List<String> buildUserStatusList(Set<String> onlineUsers) {
        List<String> online = new ArrayList<>();
        List<String> offline = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();

        String sql = "SELECT username FROM users ORDER BY username ASC";
        try (Connection conn = DriverManager.getConnection(dbUrl(), user, password);
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                String u = rs.getString("username");
                seen.add(u);
                if (onlineUsers.contains(u)) {
                    online.add(u + " (online)");
                } else {
                    offline.add(u + " (offline)");
                }
            }
        } catch (Exception e) {
            System.err.println("Database error listing users: " + e.getMessage());
        }

        for (String u : onlineUsers) {
            if (!seen.contains(u)) {
                online.add(u + " (online)");
            }
        }
        online.addAll(offline);
        return online;
    }

    public void saveMessage(String sender, String recipient, String content) {
        if (sender == null || recipient == null || content == null) return;
        String sql = "INSERT INTO messages (sender, recipient, content) VALUES (?, ?, ?)";
        try (Connection conn = DriverManager.getConnection(dbUrl(), user, password);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, sender);
            ps.setString(2, recipient);
            ps.setString(3, content);
            ps.executeUpdate();
        } catch (Exception e) {
            System.err.println("Database error saving message: " + e.getMessage());
        }
    }

    public List<Message> getChatHistory(String userA, String userB) {
        List<Message> history = new ArrayList<>();
        if (userA == null || userB == null) return history;
        String sql = "SELECT sender, recipient, content FROM messages " +
                     "WHERE (sender = ? AND recipient = ?) OR (sender = ? AND recipient = ?) " +
                     "ORDER BY id ASC";
        try (Connection conn = DriverManager.getConnection(dbUrl(), user, password);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, userA);
            ps.setString(2, userB);
            ps.setString(3, userB);
            ps.setString(4, userA);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Message m = new Message();
                    m.sender = rs.getString("sender");
                    m.recipient = rs.getString("recipient");
                    m.content = rs.getString("content");
                    history.add(m);
                }
            }
        } catch (Exception e) {
            System.err.println("Database error loading chat history: " + e.getMessage());
        }
        return history;
    }

    public boolean clearChatHistory(String userA, String userB) {
        if (userA == null || userB == null) return false;
        String sql = "DELETE FROM messages WHERE (sender = ? AND recipient = ?) OR (sender = ? AND recipient = ?)";
        try (Connection conn = DriverManager.getConnection(dbUrl(), user, password);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, userA);
            ps.setString(2, userB);
            ps.setString(3, userB);
            ps.setString(4, userA);
            ps.executeUpdate();
            return true;
        } catch (Exception e) {
            System.err.println("Database error clearing chat history: " + e.getMessage());
            return false;
        }
    }
}
