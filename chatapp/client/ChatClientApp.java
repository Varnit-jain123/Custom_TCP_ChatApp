package chatapp.client;

import chatapp.core.*;
import chatapp.shared.CryptoUtil;
import chatapp.shared.Protocol;
import chatapp.shared.Message;
import com.google.gson.Gson;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.util.*;

public class ChatClientApp implements Application {
    private Client client;
    private boolean connected = false;
    private String username;
    private String pendingLoginJobId;
    private String pendingRegisterJobId;
    private Set<String> pendingHistoryJobIds = Collections.synchronizedSet(new HashSet<>());
    private String pendingRegisterUser;
    private String pendingRegisterPass;
    private Gson gson = new Gson();

    // UI Elements
    private JFrame loginFrame;
    private JFrame mainFrame;
    private JButton btnLogin;
    private JTextField txtLoginHost;
    private JTextField txtLoginUser;
    private JPasswordField txtLoginPass;
    private JDialog registerDialog;
    private JButton btnCreateAccount;
    private DefaultListModel<String> onlineListModel = new DefaultListModel<>();
    private JList<String> onlineList;
    private JPanel chatCardPanel;
    private CardLayout cardLayout;
    private HashMap<String, ChatPanel> chatPanels = new HashMap<>();

    private static final String DEFAULT_SERVER_HOST = "localhost";
    private String serverHost = DEFAULT_SERVER_HOST;

    public ChatClientApp() {
        serverHost = loadServerHostFromConfig();
        showLoginUI();
    }

    private String loadServerHostFromConfig() {
        try {
            java.io.File configFile = new java.io.File("config.properties");
            if (configFile.exists()) {
                java.util.Properties props = new java.util.Properties();
                try (java.io.FileInputStream fis = new java.io.FileInputStream(configFile)) {
                    props.load(fis);
                    String host = props.getProperty("server.host");
                    if (host != null && !host.trim().isEmpty()) {
                        return host.trim();
                    }
                }
            }
        } catch (Exception ignored) {}
        return DEFAULT_SERVER_HOST;
    }

    private void ensureConnected() throws Exception {
        String host = txtLoginHost.getText().trim();
        if (host.isEmpty()) host = DEFAULT_SERVER_HOST;
        if (client == null || !serverHost.equals(host)) {
            serverHost = host;
            client = new Client(this, serverHost, 5050, 4040);
            connected = false;
        }
        if (!connected) {
            try {
                client.connect();
                connected = true;
            } catch (Exception connectEx) {
                if (DEFAULT_SERVER_HOST.equalsIgnoreCase(serverHost)) {
                    throw connectEx;
                }
                serverHost = DEFAULT_SERVER_HOST;
                txtLoginHost.setText(serverHost);
                client = new Client(this, serverHost, 5050, 4040);
                client.connect();
                connected = true;
            }
        }
    }

    private void showLoginUI() {
        loginFrame = new JFrame("Chat Login");
        loginFrame.setSize(360, 240);
        loginFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        loginFrame.setLayout(new GridLayout(4, 2, 5, 5));

        loginFrame.add(new JLabel("  Server Host/IP:"));
        txtLoginHost = new JTextField(serverHost);
        loginFrame.add(txtLoginHost);

        loginFrame.add(new JLabel("  Username:"));
        txtLoginUser = new JTextField();
        loginFrame.add(txtLoginUser);

        loginFrame.add(new JLabel("  Password:"));
        txtLoginPass = new JPasswordField();
        loginFrame.add(txtLoginPass);

        JButton btnRegister = new JButton("Register");
        btnLogin = new JButton("Login");
        loginFrame.add(btnRegister);
        loginFrame.add(btnLogin);

        btnRegister.addActionListener(e -> showRegisterDialog());

        btnLogin.addActionListener(e -> {
            try {
                ensureConnected();
                this.username = txtLoginUser.getText().trim();
                String pass = new String(txtLoginPass.getPassword());

                Message m = new Message();
                m.type = Protocol.LOGIN;
                m.sender = this.username;
                m.password = pass;

                String payload = gson.toJson(m);
                pendingLoginJobId = client.sendData(payload.getBytes());
                btnLogin.setEnabled(false);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(loginFrame, "Connection Failed: " + ex.getMessage());
                btnLogin.setEnabled(true);
                connected = false;
                client = null;
            }
        });

        loginFrame.setLocationRelativeTo(null);
        loginFrame.setVisible(true);
    }

    private void showRegisterDialog() {
        registerDialog = new JDialog(loginFrame, "New User Registration", true);
        registerDialog.setSize(340, 220);
        registerDialog.setLayout(new GridLayout(4, 2, 5, 5));

        registerDialog.add(new JLabel("  New Username:"));
        JTextField txtNewUser = new JTextField();
        registerDialog.add(txtNewUser);

        registerDialog.add(new JLabel("  Password:"));
        JPasswordField txtNewPass = new JPasswordField();
        registerDialog.add(txtNewPass);

        registerDialog.add(new JLabel("  Confirm Password:"));
        JPasswordField txtConfirmPass = new JPasswordField();
        registerDialog.add(txtConfirmPass);

        JButton btnCancel = new JButton("Cancel");
        btnCreateAccount = new JButton("Create Account");
        registerDialog.add(btnCancel);
        registerDialog.add(btnCreateAccount);

        btnCancel.addActionListener(e -> registerDialog.dispose());

        btnCreateAccount.addActionListener(e -> {
            String newUser = txtNewUser.getText().trim();
            String newPass = new String(txtNewPass.getPassword());
            String confirmPass = new String(txtConfirmPass.getPassword());

            if (newUser.isEmpty() || newPass.isEmpty()) {
                JOptionPane.showMessageDialog(registerDialog, "Username and password are required.");
                return;
            }
            if (!newPass.equals(confirmPass)) {
                JOptionPane.showMessageDialog(registerDialog, "Passwords do not match.");
                return;
            }

            try {
                ensureConnected();
                Message m = new Message();
                m.type = Protocol.REGISTER;
                m.sender = newUser;
                m.password = newPass;

                pendingRegisterUser = newUser;
                pendingRegisterPass = newPass;
                pendingRegisterJobId = client.sendData(gson.toJson(m).getBytes());
                btnCreateAccount.setEnabled(false);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(registerDialog, "Connection Failed: " + ex.getMessage());
                btnCreateAccount.setEnabled(true);
                connected = false;
                client = null;
            }
        });

        registerDialog.setLocationRelativeTo(loginFrame);
        registerDialog.setVisible(true);
    }

    private void showMainUI() {
        mainFrame = new JFrame("Chat - " + username);
        mainFrame.setSize(800, 500);
        mainFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        mainFrame.setLayout(new BorderLayout());

        JPanel sidebarPanel = new JPanel(new BorderLayout());
        sidebarPanel.setPreferredSize(new Dimension(200, 0));

        JLabel lblOnline = new JLabel("Users", SwingConstants.CENTER);
        lblOnline.setFont(new Font("Arial", Font.BOLD, 14));
        lblOnline.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
        sidebarPanel.add(lblOnline, BorderLayout.NORTH);

        onlineList = new JList<>(onlineListModel);
        onlineList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        sidebarPanel.add(new JScrollPane(onlineList), BorderLayout.CENTER);

        onlineList.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent evt) {
                if (evt.getClickCount() == 2) {
                    String selectedUser = onlineList.getSelectedValue();
                    if (selectedUser != null) {
                        openChatView(extractUsername(selectedUser));
                    }
                }
            }
        });

        cardLayout = new CardLayout();
        chatCardPanel = new JPanel(cardLayout);

        JPanel defaultPanel = new JPanel(new GridBagLayout());
        JLabel lblDefault = new JLabel("Double click a user on the right to start chatting!");
        lblDefault.setForeground(Color.GRAY);
        defaultPanel.add(lblDefault);
        chatCardPanel.add(defaultPanel, "DEFAULT");

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, chatCardPanel, sidebarPanel);
        splitPane.setResizeWeight(1.0);
        mainFrame.add(splitPane, BorderLayout.CENTER);

        mainFrame.setLocationRelativeTo(null);
        mainFrame.setVisible(true);
    }

    private String extractUsername(String listEntry) {
        return listEntry.replace(" (online)", "").replace(" (offline)", "").trim();
    }

    private void requestChatHistory(String remoteUser) {
        if (client == null || !connected) return;
        Message m = new Message();
        m.type = Protocol.GET_HISTORY;
        m.recipient = remoteUser;
        String jobId = client.sendData(gson.toJson(m).getBytes());
        if (jobId != null) {
            pendingHistoryJobIds.add(jobId);
        }
    }

    private void openChatView(String remoteUser) {
        if (!chatPanels.containsKey(remoteUser)) {
            ChatPanel cp = new ChatPanel(remoteUser);
            chatPanels.put(remoteUser, cp);
            chatCardPanel.add(cp, remoteUser);
            requestChatHistory(remoteUser);
        }
        cardLayout.show(chatCardPanel, remoteUser);
    }

    @Override
    public byte[] onRequestBytes(String id, byte[] bytes) {
        try {
            String req = new String(bytes);
            Message msg = gson.fromJson(req, Message.class);

            if (msg.type.equals(Protocol.ONLINE_USERS)) {
                SwingUtilities.invokeLater(() -> {
                    onlineListModel.clear();
                    if (msg.userList != null) {
                        for (String u : msg.userList) {
                            String clean = extractUsername(u);
                            if (!clean.equals(username) && !clean.isEmpty()) {
                                onlineListModel.addElement(u);
                            }
                        }
                    }
                });
            } else if (msg.type.equals(Protocol.CHAT)) {
                String fromUser = msg.sender;
                String text = CryptoUtil.decrypt(msg.content);
                SwingUtilities.invokeLater(() -> {
                    if (!chatPanels.containsKey(fromUser)) {
                        ChatPanel cp = new ChatPanel(fromUser);
                        chatPanels.put(fromUser, cp);
                        chatCardPanel.add(cp, fromUser);
                        requestChatHistory(fromUser);
                    } else {
                        chatPanels.get(fromUser).appendMessage(fromUser, text);
                    }
                    cardLayout.show(chatCardPanel, fromUser);
                });
            } else if (msg.type.equals(Protocol.FILE)) {
                String fromUser = msg.sender;
                String safeName = new java.io.File(msg.fileName).getName();
                String decryptedB64 = CryptoUtil.decrypt(msg.fileData);
                byte[] fileBytes = Base64.getDecoder().decode(decryptedB64);

                SwingUtilities.invokeLater(() -> {
                    if (!chatPanels.containsKey(fromUser)) {
                        ChatPanel cp = new ChatPanel(fromUser);
                        chatPanels.put(fromUser, cp);
                        chatCardPanel.add(cp, fromUser);
                    }
                    chatPanels.get(fromUser).addReceivedFile(safeName, fileBytes);
                    cardLayout.show(chatCardPanel, fromUser);
                });
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return new byte[0];
    }

    @Override
    public void onResponseBytes(String id, byte[] bytes) {
        if (id.equals(pendingLoginJobId)) {
            try {
                String response = new String(bytes);
                Message msg = gson.fromJson(response, Message.class);
                SwingUtilities.invokeLater(() -> {
                    if (msg == null) {
                        JOptionPane.showMessageDialog(loginFrame, "Error: Received empty response from server.");
                        return;
                    }
                    if (msg.type.equals(Protocol.LOGIN_SUCCESS)) {
                        loginFrame.setVisible(false);
                        showMainUI();
                    } else {
                        btnLogin.setEnabled(true);
                        JOptionPane.showMessageDialog(loginFrame, "Login failed: " + msg.content);
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
            }
            pendingLoginJobId = null;
        } else if (id.equals(pendingRegisterJobId)) {
            try {
                String response = new String(bytes);
                Message msg = gson.fromJson(response, Message.class);
                SwingUtilities.invokeLater(() -> {
                    if (btnCreateAccount != null) btnCreateAccount.setEnabled(true);
                    if (msg == null) {
                        JOptionPane.showMessageDialog(registerDialog, "Error: Received empty response from server.");
                        return;
                    }
                    if (msg.type.equals(Protocol.REGISTER_SUCCESS)) {
                        if (registerDialog != null) registerDialog.dispose();
                        txtLoginUser.setText(pendingRegisterUser);
                        txtLoginPass.setText(pendingRegisterPass);
                        JOptionPane.showMessageDialog(loginFrame, "Account created! You can now click Login.");
                    } else {
                        JOptionPane.showMessageDialog(registerDialog, "Registration failed: " + msg.content);
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
            }
            pendingRegisterJobId = null;
        } else if (pendingHistoryJobIds.remove(id)) {
            try {
                String response = new String(bytes);
                Message msg = gson.fromJson(response, Message.class);
                if (msg != null && Protocol.CHAT_HISTORY.equals(msg.type) && msg.recipient != null) {
                    SwingUtilities.invokeLater(() -> {
                        ChatPanel cp = chatPanels.get(msg.recipient);
                        if (cp != null) {
                            cp.setHistory(msg.history);
                        }
                    });
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    @Override
    public void onConnected(String id) {
    }

    @Override
    public void onDisconnected(String id) {
        System.out.println("Disconnected from server.");
        connected = false;
        client = null;
        SwingUtilities.invokeLater(() -> {
            if (mainFrame != null) {
                JOptionPane.showMessageDialog(mainFrame, "Lost connection to server.");
                System.exit(0);
            }
        });
    }

    static class ReceivedFile {
        final String fileName;
        final byte[] data;

        ReceivedFile(String fileName, byte[] data) {
            this.fileName = fileName;
            this.data = data;
        }

        @Override
        public String toString() {
            long sizeKb = Math.max(1, data.length / 1024);
            return fileName + " (" + sizeKb + " KB)";
        }
    }

    class ChatPanel extends JPanel {
        private String remoteUser;
        private JTextArea txtHistory;
        private JTextField txtMessage;
        private JButton btnSaveFile;
        private java.util.List<ReceivedFile> receivedFiles = new ArrayList<>();

        public ChatPanel(String remoteUser) {
            this.remoteUser = remoteUser;
            setLayout(new BorderLayout());

            JPanel headerPanel = new JPanel(new BorderLayout());
            headerPanel.setBackground(new Color(230, 230, 230));
            headerPanel.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));

            JLabel lblHeader = new JLabel("Chatting with " + remoteUser);
            lblHeader.setFont(new Font("Arial", Font.BOLD, 14));
            headerPanel.add(lblHeader, BorderLayout.WEST);

            JPanel headerButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
            headerButtons.setOpaque(false);
            btnSaveFile = new JButton("Save File");
            btnSaveFile.setEnabled(false);
            btnSaveFile.addActionListener(e -> saveReceivedFile());
            JButton btnClear = new JButton("Clear Chat");
            btnClear.addActionListener(e -> clearChat());
            headerButtons.add(btnSaveFile);
            headerButtons.add(btnClear);
            headerPanel.add(headerButtons, BorderLayout.EAST);

            add(headerPanel, BorderLayout.NORTH);

            txtHistory = new JTextArea();
            txtHistory.setEditable(false);
            txtHistory.setLineWrap(true);
            txtHistory.setWrapStyleWord(true);
            add(new JScrollPane(txtHistory), BorderLayout.CENTER);

            JPanel bottomPanel = new JPanel(new BorderLayout(5, 5));
            bottomPanel.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
            JButton btnAttach = new JButton("Attach");
            txtMessage = new JTextField();
            JButton btnSend = new JButton("Send");
            bottomPanel.add(btnAttach, BorderLayout.WEST);
            bottomPanel.add(txtMessage, BorderLayout.CENTER);
            bottomPanel.add(btnSend, BorderLayout.EAST);
            add(bottomPanel, BorderLayout.SOUTH);

            btnAttach.addActionListener(e -> attachFile());
            ActionListener sendAction = e -> sendMessage();
            btnSend.addActionListener(sendAction);
            txtMessage.addActionListener(sendAction);
        }

        private void attachFile() {
            JFileChooser chooser = new JFileChooser();
            if (chooser.showOpenDialog(mainFrame) != JFileChooser.APPROVE_OPTION) {
                return;
            }
            java.io.File file = chooser.getSelectedFile();
            long maxBytes = 5L * 1024 * 1024;
            if (file.length() > maxBytes) {
                JOptionPane.showMessageDialog(mainFrame, "File size must be 5 MB or less.");
                return;
            }
            try {
                byte[] bytes = java.nio.file.Files.readAllBytes(file.toPath());
                String encoded = Base64.getEncoder().encodeToString(bytes);

                Message m = new Message();
                m.type = Protocol.FILE;
                m.recipient = remoteUser;
                m.fileName = file.getName();
                m.fileData = CryptoUtil.encrypt(encoded);

                client.sendData(gson.toJson(m).getBytes());
                long sizeKb = Math.max(1, file.length() / 1024);
                appendMessage("Me", "[Sent file: " + file.getName() + " (" + sizeKb + " KB)]");
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(mainFrame, "Failed to send file: " + ex.getMessage());
            }
        }

        private void clearChat() {
            int confirm = JOptionPane.showConfirmDialog(
                mainFrame,
                "Clear all chat history with " + remoteUser + "?",
                "Clear Chat",
                JOptionPane.YES_NO_OPTION
            );
            if (confirm == JOptionPane.YES_OPTION) {
                txtHistory.setText("");
                Message m = new Message();
                m.type = Protocol.CLEAR_CHAT;
                m.recipient = remoteUser;
                client.sendData(gson.toJson(m).getBytes());
            }
        }

        private void sendMessage() {
            String text = txtMessage.getText().trim();
            if (!text.isEmpty()) {
                appendMessage("Me", text);

                Message m = new Message();
                m.type = Protocol.CHAT;
                m.recipient = remoteUser;
                m.content = CryptoUtil.encrypt(text);

                String payload = gson.toJson(m);
                client.sendData(payload.getBytes());
                txtMessage.setText("");
            }
        }

        public void addReceivedFile(String fileName, byte[] data) {
            ReceivedFile rf = new ReceivedFile(fileName, data);
            receivedFiles.add(rf);
            btnSaveFile.setText("Save File (" + receivedFiles.size() + ")");
            btnSaveFile.setEnabled(true);
            appendMessage(remoteUser, "[Received file: " + rf + " - Click 'Save File' to download]");
        }

        private void saveReceivedFile() {
            if (receivedFiles.isEmpty()) return;
            ReceivedFile selected = receivedFiles.get(receivedFiles.size() - 1);
            if (receivedFiles.size() > 1) {
                Object choice = JOptionPane.showInputDialog(
                    mainFrame,
                    "Select a file to save:",
                    "Save Received File",
                    JOptionPane.PLAIN_MESSAGE,
                    null,
                    receivedFiles.toArray(),
                    selected
                );
                if (choice == null) return;
                selected = (ReceivedFile) choice;
            }

            JFileChooser chooser = new JFileChooser();
            chooser.setSelectedFile(new java.io.File(selected.fileName));
            if (chooser.showSaveDialog(mainFrame) != JFileChooser.APPROVE_OPTION) {
                return;
            }
            java.io.File dest = chooser.getSelectedFile();
            try {
                java.nio.file.Files.write(dest.toPath(), selected.data);
                JOptionPane.showMessageDialog(mainFrame, "Saved to: " + dest.getAbsolutePath());
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(mainFrame, "Failed to save file: " + ex.getMessage());
            }
        }

        public void appendMessage(String sender, String msg) {
            txtHistory.append(sender + ": " + msg + "\n");
            txtHistory.setCaretPosition(txtHistory.getDocument().getLength());
        }

        public void setHistory(java.util.List<Message> history) {
            txtHistory.setText("");
            if (history == null) return;
            for (Message m : history) {
                String label = username.equals(m.sender) ? "Me" : m.sender;
                txtHistory.append(label + ": " + CryptoUtil.decrypt(m.content) + "\n");
            }
            txtHistory.setCaretPosition(txtHistory.getDocument().getLength());
        }
    }

    public static void main(String[] args) {
        new ChatClientApp();
    }
}
