package chatapp.shared;

public class Protocol {
    public static final String LOGIN = "LOGIN"; // LOGIN#user#pass
    public static final String LOGIN_SUCCESS = "LOGIN_SUCCESS"; // LOGIN_SUCCESS#
    public static final String LOGIN_FAIL = "LOGIN_FAIL"; // LOGIN_FAIL#reason
    public static final String REGISTER = "REGISTER"; // REGISTER#user#pass
    public static final String REGISTER_SUCCESS = "REGISTER_SUCCESS"; // REGISTER_SUCCESS#
    public static final String REGISTER_FAIL = "REGISTER_FAIL"; // REGISTER_FAIL#reason
    public static final String ONLINE_USERS = "ONLINE_USERS"; // ONLINE_USERS#user1,user2...
    public static final String CHAT = "CHAT"; // CHAT#toUser#msg OR CHAT#fromUser#msg
    public static final String GET_HISTORY = "GET_HISTORY";
    public static final String CHAT_HISTORY = "CHAT_HISTORY";
    public static final String CLEAR_CHAT = "CLEAR_CHAT";
    public static final String CLEAR_CHAT_SUCCESS = "CLEAR_CHAT_SUCCESS";
    public static final String FILE = "FILE";
}
