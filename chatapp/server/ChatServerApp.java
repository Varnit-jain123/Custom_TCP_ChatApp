package chatapp.server;

import chatapp.core.*;
import chatapp.shared.CryptoUtil;
import chatapp.shared.Protocol;
import chatapp.shared.Message;
import com.google.gson.Gson;
import javax.swing.*;
import java.awt.*;
import java.io.*;
import java.util.*;

public class ChatServerApp extends JFrame implements Application {
    private Server server;
    private UserStore userStore = new UserStore();
    private HashSet<String> onlineUsers = new HashSet<>();
    private HashMap<String, String> connectionIdToUsername = new HashMap<>();
    private HashMap<String, String> usernameToConnectionId = new HashMap<>();
    private DefaultListModel<String> listModel = new DefaultListModel<>();
    private Gson gson = new Gson();

    public ChatServerApp() {
        super("Chat Server");
        userStore.init();
        setupUI();
        server = new Server(this);
        server.start();
        System.out.println("Server started.");
    }

    private void setupUI() {
        setSize(300, 400);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        JLabel lblTitle = new JLabel("Server Active - Online Users", SwingConstants.CENTER);
        lblTitle.setFont(new Font("Arial", Font.BOLD, 14));
        lblTitle.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        add(lblTitle, BorderLayout.NORTH);

        JList<String> userList = new JList<>(listModel);
        JScrollPane scrollPane = new JScrollPane(userList);
        add(scrollPane, BorderLayout.CENTER);

        JButton btnShutdown = new JButton("Shutdown Server");
        btnShutdown.addActionListener(e -> System.exit(0));
        add(btnShutdown, BorderLayout.SOUTH);

        setVisible(true);
    }

    private void updateOnlineList() {
        SwingUtilities.invokeLater(() -> {
            listModel.clear();
            for (String user : onlineUsers) {
                listModel.addElement(user);
            }
        });
    }

    private void broadcastOnlineUsers() {
        Message m = new Message();
        m.type = Protocol.ONLINE_USERS;
        m.userList = userStore.buildUserStatusList(onlineUsers);
        byte[] data = gson.toJson(m).getBytes();
        for (String cid : connectionIdToUsername.keySet()) {
            server.sendData(cid, data);
        }
    }

    @Override
    public byte[] onRequestBytes(String id, byte[] bytes) {
        try {
            String req = new String(bytes);
            Message msg = gson.fromJson(req, Message.class);

            if (msg.type.equals(Protocol.LOGIN)) {
                String user = msg.sender;
                String pass = msg.password;
                Message response = new Message();

                if (userStore.authenticate(user, pass)) {
                    if (onlineUsers.contains(user)) {
                        response.type = Protocol.LOGIN_FAIL;
                        response.content = "Already logged in";
                        return gson.toJson(response).getBytes();
                    }
                    onlineUsers.add(user);
                    connectionIdToUsername.put(id, user);
                    usernameToConnectionId.put(user, id);
                    updateOnlineList();
                    broadcastOnlineUsers();

                    response.type = Protocol.LOGIN_SUCCESS;
                    return gson.toJson(response).getBytes();
                } else {
                    response.type = Protocol.LOGIN_FAIL;
                    response.content = "Invalid credentials";
                    return gson.toJson(response).getBytes();
                }
            } else if (msg.type.equals(Protocol.REGISTER)) {
                Message response = new Message();
                String err = userStore.registerUser(msg.sender, msg.password);
                if (err == null) {
                    response.type = Protocol.REGISTER_SUCCESS;
                    response.content = "Account created successfully";
                    broadcastOnlineUsers();
                } else {
                    response.type = Protocol.REGISTER_FAIL;
                    response.content = err;
                }
                return gson.toJson(response).getBytes();
            } else if (msg.type.equals(Protocol.GET_HISTORY)) {
                String currentUser = connectionIdToUsername.get(id);
                Message response = new Message();
                response.type = Protocol.CHAT_HISTORY;
                response.recipient = msg.recipient;
                response.history = userStore.getChatHistory(currentUser, msg.recipient);
                return gson.toJson(response).getBytes();
            } else if (msg.type.equals(Protocol.CLEAR_CHAT)) {
                String currentUser = connectionIdToUsername.get(id);
                userStore.clearChatHistory(currentUser, msg.recipient);
                Message response = new Message();
                response.type = Protocol.CLEAR_CHAT_SUCCESS;
                response.recipient = msg.recipient;
                return gson.toJson(response).getBytes();
            } else if (msg.type.equals(Protocol.CHAT)) {
                String sender = connectionIdToUsername.get(id);
                String toUser = msg.recipient;
                if (sender != null && toUser != null && msg.content != null) {
                    userStore.saveMessage(sender, toUser, msg.content);
                    String toCid = usernameToConnectionId.get(toUser);
                    if (toCid != null) {
                        msg.sender = sender; // Ensure correct sender
                        String payload = gson.toJson(msg);
                        server.sendData(toCid, payload.getBytes());
                    }
                }
            } else if (msg.type.equals(Protocol.FILE)) {
                String sender = connectionIdToUsername.get(id);
                String toUser = msg.recipient;
                if (sender != null && toUser != null && msg.fileName != null && msg.fileData != null) {
                    String safeName = new File(msg.fileName).getName();
                    userStore.saveMessage(sender, toUser, CryptoUtil.encrypt("[Sent file: " + safeName + "]"));
                    String toCid = usernameToConnectionId.get(toUser);
                    if (toCid != null) {
                        msg.sender = sender;
                        msg.fileName = safeName;
                        server.sendData(toCid, gson.toJson(msg).getBytes());
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return new byte[0];
    }

    @Override
    public void onResponseBytes(String id, byte[] bytes) {
    }

    @Override
    public void onConnected(String id) {
    }

    @Override
    public synchronized void onDisconnected(String id) {
        String user = connectionIdToUsername.get(id);
        if (user != null) {
            onlineUsers.remove(user);
            connectionIdToUsername.remove(id);
            usernameToConnectionId.remove(user);
            updateOnlineList();
            broadcastOnlineUsers();
        }
    }

    public static void main(String[] args) {
        new ChatServerApp();
    }
}
